package bo.nexacreon.gateway.settlement;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.common.Texts;
import bo.nexacreon.gateway.merchant.BankAccount;
import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.payment.FundsDestination;
import bo.nexacreon.gateway.payment.Payment;
import bo.nexacreon.gateway.payment.PaymentRepository;

@Service
public class SettlementService {

    private static final Logger log = LoggerFactory.getLogger(SettlementService.class);

    private final SettlementRepository repository;
    private final PaymentRepository payments;
    private final MerchantService merchants;
    private final Clock clock;

    public SettlementService(SettlementRepository repository, PaymentRepository payments, MerchantService merchants,
                             Clock clock) {
        this.repository = repository;
        this.payments = payments;
        this.merchants = merchants;
        this.clock = clock;
    }

    /** @param merchantId null = todas (solo admin) */
    @Transactional(readOnly = true)
    public List<Settlement> list(String merchantId) {
        return merchantId == null ? repository.findAllByOrderByNumberDesc()
                : repository.findByMerchantIdOrderByNumberDesc(merchantId);
    }

    @Transactional(readOnly = true)
    public Settlement get(UUID id, String merchantId) {
        return repository.findById(id)
                .filter(s -> merchantId == null || s.getMerchantId().equals(merchantId))
                .orElseThrow(() -> new NotFoundException("Liquidacion no encontrada: " + id));
    }

    @Transactional(readOnly = true)
    public List<Payment> payments(Settlement s) {
        return payments.findBySettlementIdOrderByPaidAtAsc(s.getId());
    }

    /**
     * Agrupa los cobros pagados y sin liquidar del comercio hasta la fecha de corte (inclusive).
     * Sale una liquidacion por cada combinacion de moneda y destino del dinero.
     */
    @Transactional
    public List<Settlement> generate(String merchantId, LocalDate cutoff, String createdBy) {
        Merchant merchant = merchants.get(merchantId);
        LocalDate today = LocalDate.now(clock);
        LocalDate effectiveCutoff = cutoff == null || cutoff.isAfter(today) ? today : cutoff;
        Instant before = effectiveCutoff.plusDays(1).atStartOfDay(clock.getZone()).toInstant();

        List<Payment> pending = payments.findUnsettled(merchantId, before);
        if (pending.isEmpty()) {
            throw new BusinessRuleException("No hay cobros pagados pendientes de liquidar hasta el " + effectiveCutoff);
        }

        Map<String, List<Payment>> groups = new LinkedHashMap<>();
        for (Payment p : pending) {
            groups.computeIfAbsent(p.getCurrency() + "|" + p.getFundsDestination(), k -> new ArrayList<>()).add(p);
        }
        boolean needsBank = pending.stream().anyMatch(p -> p.getFundsDestination() == FundsDestination.NEXACREON);
        if (needsBank && !merchant.hasBankAccount()) {
            throw new BusinessRuleException(
                    "Registre la cuenta bancaria del comercio antes de liquidar: hay cobros recaudados por Nexacreon");
        }

        Instant now = Instant.now(clock);
        long number = repository.maxNumber();
        List<Settlement> created = new ArrayList<>();
        for (List<Payment> group : groups.values()) {
            Payment first = group.get(0);
            SettlementType type = first.getFundsDestination() == FundsDestination.MERCHANT
                    ? SettlementType.COMMISSION_CHARGE : SettlementType.PAYOUT;
            Settlement s = new Settlement(++number, merchantId, type, first.getCurrency(), effectiveCutoff, createdBy, now);

            BigDecimal gross = BigDecimal.ZERO, commission = BigDecimal.ZERO, net = BigDecimal.ZERO;
            for (Payment p : group) {
                gross = gross.add(p.getAmount());
                commission = commission.add(p.getCommission());
                net = net.add(p.getNetAmount());
                p.assignSettlement(s.getId(), now);
            }
            s.totals(group.size(), gross, commission, net, first.getPaidAt(), group.get(group.size() - 1).getPaidAt());
            if (type == SettlementType.PAYOUT) {
                BankAccount b = merchant.getBankAccount();
                s.bankSnapshot(b.getBankName(), b.getAccountType().name(), b.getAccountNumber(), b.getHolderName(),
                        b.getHolderDocument());
            }
            created.add(repository.save(s));
            log.info("Liquidacion {} creada comercio={} tipo={} cobros={} a transferir={} {}",
                    s.code(), merchantId, type, group.size(), s.getAmountDue(), s.getCurrency());
        }
        return created;
    }

    /** Registra la transferencia que salda la liquidacion. */
    @Transactional
    public Settlement complete(UUID id, String transferReference, String notes, String by) {
        Settlement s = get(id, null);
        if (s.getStatus() != SettlementStatus.PENDING) {
            throw new BusinessRuleException("La liquidacion ya esta " + label(s.getStatus()));
        }
        String ref = Texts.clean(transferReference);
        if (ref == null) {
            throw new BusinessRuleException("transferReference", "Ingrese el numero de la transferencia");
        }
        s.complete(ref, Texts.clean(notes), by, Instant.now(clock));
        log.info("Liquidacion {} completada por {} ref={}", s.code(), by, ref);
        return s;
    }

    /** Anula una liquidacion pendiente; sus cobros vuelven a quedar por liquidar. */
    @Transactional
    public Settlement cancel(UUID id, String notes) {
        Settlement s = get(id, null);
        if (s.getStatus() != SettlementStatus.PENDING) {
            throw new BusinessRuleException("Solo se anula una liquidacion pendiente; esta ya esta " + label(s.getStatus()));
        }
        Instant now = Instant.now(clock);
        payments.findBySettlementIdOrderByPaidAtAsc(id).forEach(p -> p.assignSettlement(null, now));
        s.cancel(Texts.clean(notes), now);
        log.info("Liquidacion {} anulada", s.code());
        return s;
    }

    private static String label(SettlementStatus st) {
        return switch (st) {
            case PENDING -> "pendiente";
            case COMPLETED -> "completada";
            case CANCELLED -> "anulada";
        };
    }
}
