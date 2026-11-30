package bo.nexacreon.gateway.payment;

import java.time.Duration;
import bo.nexacreon.gateway.merchant.QrLifetime;
import bo.nexacreon.gateway.notify.MerchantNotifier;
import bo.nexacreon.gateway.provider.ProviderQrState;

import bo.nexacreon.gateway.common.BusinessRuleException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.merchant.SettlementMode;
import bo.nexacreon.gateway.provider.PaymentProvider;
import bo.nexacreon.gateway.provider.ProviderCredentials;
import bo.nexacreon.gateway.provider.ProviderException;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeRequest;
import bo.nexacreon.gateway.provider.QrChargeStatus;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    /** Maximo de filas que devuelve un listado. */
    public static final int MAX_LIST = 2000;

    private final PaymentRepository repository;
    private final List<PaymentProvider> providers;
    private final MerchantService merchants;
    private final MerchantRepository merchantRepository;
    private final Clock clock;
    private final MerchantNotifier notifier;

    public PaymentService(PaymentRepository repository, List<PaymentProvider> providers,
                          MerchantService merchants, MerchantRepository merchantRepository, Clock clock,
                          MerchantNotifier notifier) {
        this.repository = repository;
        this.providers = List.copyOf(providers);
        this.merchants = merchants;
        this.merchantRepository = merchantRepository;
        this.clock = clock;
        this.notifier = notifier;
    }

    /** Filtros del listado. merchantId null = todos (solo admin). */
    public record PaymentFilter(String merchantId, PaymentStatus status, LocalDate from, LocalDate to,
                                UUID settlementId) {
    }

    /** Totales de una moneda. */
    public record CurrencySummary(String currency, long paidCount, BigDecimal paidAmount, BigDecimal commission,
                                  BigDecimal netAmount, long pendingCount, BigDecimal pendingAmount,
                                  long unsettledPayoutCount, BigDecimal unsettledPayout,
                                  long unsettledCommissionCount, BigDecimal unsettledCommission) {
    }

    /** Datos que manda el comercio para crear un cobro QR. */
    public record CreateQrPayment(
            String externalReference,
            BigDecimal amount,
            String currency,
            String description,
            Integer expiresInMinutes,
            String provider) {
    }

    /**
     * Crea un cobro QR. Si el comercio ya creo un cobro con la misma externalReference,
     * devuelve ese mismo cobro en vez de generar otro QR (idempotencia).
     */
    @Transactional
    public Payment createQrPayment(String merchantId, CreateQrPayment cmd) {
        var existing = repository.findByMerchantIdAndExternalReference(merchantId, cmd.externalReference());
        if (existing.isPresent()) {
            Payment prev = existing.get();
            String currency = cmd.currency() == null ? "BOB" : cmd.currency().toUpperCase();
            // Misma referencia con otro monto o moneda: no es un reintento sino un error del
            // sistema del comercio. Devolver el cobro anterior le haria cobrar un monto distinto.
            if (prev.getAmount().compareTo(cmd.amount()) != 0 || !prev.getCurrency().equals(currency)) {
                log.warn("Referencia repetida con otros datos merchant={} ref={} ({} {} -> {} {})", merchantId,
                        cmd.externalReference(), prev.getAmount(), prev.getCurrency(), cmd.amount(), currency);
                throw new BusinessRuleException("externalReference", "La referencia " + cmd.externalReference()
                        + " ya se uso para un cobro de " + prev.getAmount() + " " + prev.getCurrency()
                        + ". Use otra referencia para un cobro distinto.");
            }
            log.info("Cobro repetido merchant={} ref={}; se devuelve el existente", merchantId, cmd.externalReference());
            return prev;
        }

        Merchant merchant = merchants.requireOperational(merchantId);
        FundsDestination destination = merchant.getSettlementMode() == SettlementMode.DIRECT
                ? FundsDestination.MERCHANT : FundsDestination.NEXACREON;
        ProviderCredentials credentials = destination == FundsDestination.MERCHANT
                ? merchants.credentialsFor(merchant) : null;

        PaymentProvider provider = provider(cmd.provider());
        BigDecimal amount = cmd.amount().setScale(2, RoundingMode.HALF_UP);
        String currency = cmd.currency() == null ? "BOB" : cmd.currency().toUpperCase();
        Instant now = Instant.now(clock);

        Payment payment = new Payment(merchantId, cmd.externalReference(), amount, currency,
                commissionFor(amount, merchant.getCommissionRate()), cmd.description(), provider.code(),
                destination, now);

        // El QR dura lo configurado para el comercio (o lo pedido), nunca mas de un dia. Al banco
        // se le pasa la fecha (no acepta hora); la hora exacta la controla PaymentExpiryJob.
        Instant expiresAt = now.plus(Duration.ofMinutes(QrLifetime.effective(cmd.expiresInMinutes(), merchant)));
        LocalDate expiresOn = LocalDate.ofInstant(expiresAt, zone());

        // La glosa la ve el pagador; additionalData vuelve en la notificacion del banco
        // y nos sirve para ubicar el pago aunque falle la busqueda por id de QR.
        QrCharge qr = provider.createQr(credentials, new QrChargeRequest(
                amount, currency, cmd.description(), payment.getId().toString(), expiresOn, true));

        payment.attachQr(qr.providerQrId(), qr.qrImageBase64(), qr.expiresOn(), expiresAt, now);
        return repository.save(payment);
    }

    /** Comision redondeada a centavos. rate es fraccion (0.01 = 1%). */
    public static BigDecimal commissionFor(BigDecimal amount, BigDecimal rate) {
        return amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * @param merchantId comercio dueno; null = cualquiera (solo admin)
     */
    @Transactional
    public Payment get(UUID id, String merchantId, boolean refreshFromProvider) {
        Payment p = find(id, merchantId);
        if (refreshFromProvider && p.getStatus() == PaymentStatus.PENDING) {
            apply(p, provider(p.getProvider()).getStatus(credentialsFor(p), p.getProviderQrId()), null);
        }
        return p;
    }

    @Transactional
    public Payment cancel(UUID id, String merchantId) {
        Payment p = find(id, merchantId);
        if (p.getStatus() != PaymentStatus.PENDING) {
            throw new IllegalStateException("Solo se puede anular un pago pendiente; estado actual: " + p.getStatus());
        }
        PaymentProvider provider = provider(p.getProvider());
        ProviderCredentials credentials = credentialsFor(p);

        // Antes de anular, confirmar que no se pago justo ahora.
        QrChargeStatus status = provider.getStatus(credentials, p.getProviderQrId());
        apply(p, status, null);
        if (p.getStatus() != PaymentStatus.PENDING) {
            return p;
        }
        provider.cancel(credentials, p.getProviderQrId());
        p.markStatus(PaymentStatus.CANCELLED, status.rawStatusId(), Instant.now(clock));
        notifier.paymentChanged(p);
        return p;
    }

    /** Ids de cobros pendientes con el QR vencido, los mas viejos primero. */
    @Transactional(readOnly = true)
    public List<UUID> dueForExpiry(int limit) {
        return repository.findDueForExpiry(Instant.now(clock), PageRequest.of(0, limit));
    }

    /**
     * Anula un cobro cuyo QR vencio. Primero pregunta al banco (si se pago justo antes, queda
     * PAGADO); si sigue pendiente lo anula en el banco y lo marca VENCIDO. Si el banco no responde,
     * el cobro sigue pendiente y se reintenta en la proxima pasada: marcarlo vencido sin anularlo
     * en el banco permitiria que lo paguen y la pasarela no lo registre.
     *
     * @return el estado en que quedo el cobro
     */
    @Transactional
    public PaymentStatus expireIfDue(UUID id) {
        Payment p = repository.findById(id).orElse(null);
        Instant now = Instant.now(clock);
        if (p == null || p.getStatus() != PaymentStatus.PENDING || p.getExpiresAt() == null || p.getExpiresAt().isAfter(now)) {
            return p == null ? null : p.getStatus();
        }
        PaymentProvider provider = provider(p.getProvider());
        ProviderCredentials credentials = credentialsFor(p);
        QrChargeStatus status = provider.getStatus(credentials, p.getProviderQrId());
        apply(p, status, null);
        if (p.getStatus() != PaymentStatus.PENDING) {
            return p.getStatus();
        }
        provider.cancel(credentials, p.getProviderQrId());
        p.markStatus(PaymentStatus.EXPIRED, status.rawStatusId(), now);
        log.info("Cobro {} vencido: QR {} anulado en el banco (merchant={}, vencia {})",
                p.getId(), p.getProviderQrId(), p.getMerchantId(), p.getExpiresAt());
        notifier.paymentChanged(p);
        return p.getStatus();
    }

    /**
     * Procesa la notificacion de pago de un banco.
     *
     * No se confia en el contenido del webhook: siempre se consulta el estado real
     * al banco antes de marcar el pago como pagado. Asi, un webhook falso o repetido
     * no puede marcar como pagado algo que no lo esta.
     *
     * @return el pago actualizado
     */
    @Transactional
    public Payment handleProviderNotification(String providerCode, String providerQrId, String voucherHint) {
        Payment p = repository.findByProviderAndProviderQrId(providerCode, providerQrId)
                .orElseThrow(() -> new PaymentNotFoundException("QR desconocido: " + providerCode + "/" + providerQrId));

        if (p.getStatus() == PaymentStatus.PAID) {
            log.info("Notificacion repetida para pago {} (ya PAGADO); se ignora", p.getId());
            return p;
        }
        if (p.getStatus().isFinal()) {
            // Vencido o anulado para nosotros, pero el banco avisa un pago: se confirma igual, porque
            // si el banco dice que se pago, el dinero entro y hay que registrarlo.
            QrChargeStatus real = provider(providerCode).getStatus(credentialsFor(p), providerQrId);
            if (real.state() == ProviderQrState.PAID) {
                log.warn("El banco reporta PAGADO el cobro {} que estaba {}; se registra el pago", p.getId(), p.getStatus());
                apply(p, real, voucherHint);
            } else {
                log.info("Notificacion para pago {} ya {}; el banco reporta {}; se ignora", p.getId(), p.getStatus(), real.state());
            }
            return p;
        }

        QrChargeStatus status = provider(providerCode).getStatus(credentialsFor(p), providerQrId);
        apply(p, status, voucherHint);

        if (p.getStatus() != PaymentStatus.PAID) {
            log.warn("Webhook de pago para QR {} pero el banco reporta {}; el pago sigue {}",
                    providerQrId, status.state(), p.getStatus());
        }
        return p;
    }

    @Transactional(readOnly = true)
    public List<Payment> list(PaymentFilter f) {
        Specification<Payment> spec = (root, q, cb) -> cb.conjunction();
        if (f.merchantId() != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("merchantId"), f.merchantId()));
        }
        if (f.status() != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), f.status()));
        }
        if (f.settlementId() != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("settlementId"), f.settlementId()));
        }
        if (f.from() != null) {
            Instant from = startOfDay(f.from());
            spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (f.to() != null) {
            Instant to = startOfDay(f.to().plusDays(1));
            spec = spec.and((root, q, cb) -> cb.lessThan(root.get("createdAt"), to));
        }
        return repository.findAll(spec, PageRequest.of(0, MAX_LIST, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
    }

    /** Totales por moneda en el rango (los "por liquidar" no tienen limite de fechas). */
    @Transactional(readOnly = true)
    public List<CurrencySummary> summary(String merchantId, LocalDate from, LocalDate to) {
        var rows = repository.totals(merchantId, startOfDay(from), startOfDay(to.plusDays(1)));
        var unsettled = repository.unsettledTotals(merchantId);
        var currencies = new java.util.TreeSet<String>();
        rows.forEach(r -> currencies.add((String) r[0]));
        unsettled.forEach(r -> currencies.add((String) r[0]));

        List<CurrencySummary> out = new ArrayList<>();
        for (String cur : currencies) {
            long paidCount = 0, pendingCount = 0, payoutCount = 0, commissionCount = 0;
            BigDecimal paid = BigDecimal.ZERO, commission = BigDecimal.ZERO, net = BigDecimal.ZERO,
                    pending = BigDecimal.ZERO, payout = BigDecimal.ZERO, owed = BigDecimal.ZERO;
            for (Object[] r : rows) {
                if (!cur.equals(r[0])) {
                    continue;
                }
                if (r[1] == PaymentStatus.PAID) {
                    paidCount = (Long) r[2];
                    paid = (BigDecimal) r[3];
                    commission = (BigDecimal) r[4];
                    net = (BigDecimal) r[5];
                } else if (r[1] == PaymentStatus.PENDING) {
                    pendingCount = (Long) r[2];
                    pending = (BigDecimal) r[3];
                }
            }
            for (Object[] r : unsettled) {
                if (!cur.equals(r[0])) {
                    continue;
                }
                if (r[1] == FundsDestination.MERCHANT) {
                    commissionCount += (Long) r[2];
                    owed = owed.add((BigDecimal) r[3]);
                } else {
                    payoutCount += (Long) r[2];
                    payout = payout.add((BigDecimal) r[4]);
                }
            }
            out.add(new CurrencySummary(cur, paidCount, paid, commission, net, pendingCount, pending,
                    payoutCount, payout, commissionCount, owed));
        }
        return out;
    }

    private Instant startOfDay(LocalDate d) {
        return d.atStartOfDay(zone()).toInstant();
    }

    private ZoneId zone() {
        return clock.getZone() == null ? ZoneId.systemDefault() : clock.getZone();
    }

    private Payment find(UUID id, String merchantId) {
        return (merchantId == null ? repository.findById(id) : repository.findByIdAndMerchantId(id, merchantId))
                .orElseThrow(() -> new PaymentNotFoundException("Pago no encontrado: " + id));
    }

    /** Credenciales con las que se creo el QR del cobro. */
    private ProviderCredentials credentialsFor(Payment p) {
        if (p.getFundsDestination() != FundsDestination.MERCHANT) {
            return null;
        }
        Merchant m = merchantRepository.findById(p.getMerchantId())
                .orElseThrow(() -> new NotFoundException("Comercio del cobro no encontrado: " + p.getMerchantId()));
        return merchants.credentialsFor(m);
    }

    private void apply(Payment p, QrChargeStatus status, String voucherHint) {
        PaymentStatus before = p.getStatus();
        applyState(p, status, voucherHint);
        if (p.getStatus() != before) {
            notifier.paymentChanged(p);
        }
    }

    private void applyState(Payment p, QrChargeStatus status, String voucherHint) {
        Instant now = Instant.now(clock);
        switch (status.state()) {
            case PAID -> {
                String voucher = status.voucherId() != null ? status.voucherId() : voucherHint;
                p.markPaid(voucher, status.rawStatusId(), now);
                log.info("Pago {} PAGADO merchant={} monto={} {} comision={} neto={} voucher={}",
                        p.getId(), p.getMerchantId(), p.getAmount(), p.getCurrency(),
                        p.getCommission(), p.getNetAmount(), voucher);
            }
            case EXPIRED -> p.markStatus(PaymentStatus.EXPIRED, status.rawStatusId(), now);
            case ERROR -> p.markStatus(PaymentStatus.FAILED, status.rawStatusId(), now);
            case PENDING, UNKNOWN -> {
                // sin cambios
            }
        }
    }

    /** Sin codigo (null) se usa el unico proveedor configurado; con varios hay que indicar cual. */
    private PaymentProvider provider(String code) {
        if (code == null) {
            if (providers.size() == 1) {
                return providers.get(0);
            }
            throw new ProviderException("", 0, "Hay varios proveedores: indique cual");
        }
        return providers.stream()
                .filter(p -> code.equalsIgnoreCase(p.code()))
                .findFirst()
                .orElseThrow(() -> new ProviderException(code, 0, "Proveedor de pago no configurado: " + code));
    }
}
