package bo.nexacreon.gateway.merchant;

import bo.nexacreon.gateway.notify.WebhookSigner;
import bo.nexacreon.gateway.notify.WebhookUrlPolicy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.common.Texts;
import bo.nexacreon.gateway.payment.NexacreonProperties;
import bo.nexacreon.gateway.provider.ProviderCredentials;
import bo.nexacreon.gateway.security.ApiKeys;
import bo.nexacreon.gateway.security.SecretCrypto;

@Service
public class MerchantService {

    private static final Logger log = LoggerFactory.getLogger(MerchantService.class);

    private final MerchantRepository repository;
    private final SecretCrypto crypto;
    private final NexacreonProperties props;
    private final Clock clock;

    private final WebhookUrlPolicy urlPolicy;

    public MerchantService(MerchantRepository repository, SecretCrypto crypto, NexacreonProperties props, Clock clock,
                           WebhookUrlPolicy urlPolicy) {
        this.repository = repository;
        this.crypto = crypto;
        this.props = props;
        this.clock = clock;
        this.urlPolicy = urlPolicy;
    }

    /** Datos generales del comercio. commissionPercent en por ciento (1.50 = 1,5%). */
    public record ProfileData(
            String tradeName, String legalName, String taxId, String contactName, String email, String phone,
            BigDecimal commissionPercent, SettlementMode settlementMode, Integer qrLifetimeMinutes) {
    }

    public record BankAccountData(
            String bankName, BankAccountType accountType, String accountNumber, String holderName,
            String holderDocument, String currency) {
    }

    /** authorizationId null o vacio = conservar la que ya estaba guardada. */
    public record ProviderCredentialsData(String accountId, String authorizationId, String destinationAccountId) {
    }

    public record NewApiKey(String apiKey, String prefix, Instant createdAt) {
    }

    /** Secreto de firma recien generado: es la unica vez que se ve completo. */
    public record NewWebhookSecret(String secret, Instant createdAt) {
    }

    /** Resultado de guardar la integracion; webhookSecret viene solo si se genero uno nuevo. */
    public record IntegrationResult(Merchant merchant, NewWebhookSecret webhookSecret) {
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<Merchant> list() {
        return repository.findByStatusNotOrderByTradeNameAsc(MerchantStatus.INACTIVE);
    }

    @Transactional(readOnly = true)
    public Merchant get(String id) {
        return repository.findById(id)
                .filter(m -> m.getStatus() != MerchantStatus.INACTIVE)
                .orElseThrow(() -> new NotFoundException("Comercio no encontrado: " + id));
    }

    /** Comercio que puede crear cobros ahora mismo. */
    @Transactional(readOnly = true)
    public Merchant requireOperational(String id) {
        Merchant m = get(id);
        if (m.getStatus() == MerchantStatus.SUSPENDED) {
            throw new BusinessRuleException("El comercio esta suspendido y no puede generar cobros");
        }
        if (m.getSettlementMode() == SettlementMode.DIRECT && !m.hasProviderCredentials()) {
            throw new BusinessRuleException(
                    "El comercio cobra en su propia cuenta del banco pero todavia no tiene credenciales configuradas");
        }
        return m;
    }

    /** Credenciales para hablar con el banco en nombre del comercio (descifradas). */
    public ProviderCredentials credentialsFor(Merchant m) {
        if (!m.hasProviderCredentials()) {
            throw new BusinessRuleException("El comercio " + m.getId() + " no tiene credenciales del banco");
        }
        return new ProviderCredentials(m.getProviderAccountId(), crypto.decrypt(m.getProviderAuthorizationEncrypted()),
                m.getProviderDestinationAccountId() == null ? "1" : m.getProviderDestinationAccountId());
    }

    /** Secreto para firmar los avisos al comercio (descifrado); null si no tiene. */
    public String webhookSecretFor(Merchant m) {
        return m.hasWebhookSecret() ? crypto.decrypt(m.getWebhookSecretEncrypted()) : null;
    }

    // ------------------------------------------------------------------ altas y cambios

    @Transactional
    public Merchant create(ProfileData data, BankAccountData bank) {
        Instant now = Instant.now(clock);
        String tradeName = Texts.upper(data.tradeName());
        checkTaxIdFree(data.taxId(), null);

        Merchant m = new Merchant(uniqueId(tradeName), tradeName, rate(data.commissionPercent()),
                data.settlementMode(), now);
        applyProfile(m, data, now);
        m.setQrLifetimeMinutes(lifetime(data.qrLifetimeMinutes(), QrLifetime.MAX_MINUTES), now);
        if (bank != null) {
            m.updateBankAccount(toAccount(bank), now);
        }
        log.info("Comercio creado id={} nombre={} modo={}", m.getId(), m.getTradeName(), m.getSettlementMode());
        return repository.save(m);
    }

    @Transactional
    public Merchant updateProfile(String id, ProfileData data) {
        Merchant m = get(id);
        checkTaxIdFree(data.taxId(), id);
        Instant now = Instant.now(clock);
        applyProfile(m, data, now);
        if (data.qrLifetimeMinutes() != null) {
            m.setQrLifetimeMinutes(lifetime(data.qrLifetimeMinutes(), m.getQrLifetimeMinutes()), now);
        }
        return m;
    }

    @Transactional
    public Merchant updateBankAccount(String id, BankAccountData bank) {
        Merchant m = get(id);
        m.updateBankAccount(toAccount(bank), Instant.now(clock));
        return m;
    }

    @Transactional
    public Merchant updateProviderCredentials(String id, ProviderCredentialsData data) {
        Merchant m = get(id);
        String encrypted;
        if (data.authorizationId() == null || data.authorizationId().isBlank()) {
            if (!m.hasProviderCredentials()) {
                throw new BusinessRuleException("authorizationId", "Ingrese la clave de autorizacion del banco");
            }
            encrypted = m.getProviderAuthorizationEncrypted();
        } else {
            encrypted = crypto.encrypt(data.authorizationId().trim());
        }
        String dest = "2".equals(data.destinationAccountId()) ? "2" : "1";
        m.updateProviderCredentials(data.accountId().trim(), encrypted, dest, Instant.now(clock));
        log.info("Credenciales del banco actualizadas para comercio {} (cuenta {})", id, data.accountId());
        return m;
    }

    @Transactional
    public Merchant setStatus(String id, MerchantStatus status) {
        Merchant m = get(id);
        m.setStatus(status, Instant.now(clock));
        log.info("Comercio {} pasa a {}", id, status);
        return m;
    }

    /** Genera una API key nueva; la anterior deja de funcionar al instante. */
    @Transactional
    public NewApiKey regenerateApiKey(String id) {
        Merchant m = get(id);
        String key = ApiKeys.generate();
        Instant now = Instant.now(clock);
        m.setApiKey(ApiKeys.hash(key), ApiKeys.displayPrefix(key), now);
        log.info("API key regenerada para comercio {} ({}...)", id, m.getApiKeyPrefix());
        return new NewApiKey(key, m.getApiKeyPrefix(), now);
    }

    /**
     * Duracion de los QR y direccion de los avisos. Si se carga una direccion y el comercio
     * todavia no tiene secreto de firma, se genera uno y se devuelve (unica vez que se ve).
     */
    @Transactional
    public IntegrationResult updateIntegration(String id, int qrLifetimeMinutes, String webhookUrl) {
        Merchant m = get(id);
        String url = urlPolicy.normalize(webhookUrl);
        Instant now = Instant.now(clock);
        m.updateIntegration(lifetime(qrLifetimeMinutes, m.getQrLifetimeMinutes()), url, now);
        NewWebhookSecret secret = null;
        if (url != null && !m.hasWebhookSecret()) {
            secret = newWebhookSecret(m, now);
        }
        log.info("Integracion de {}: QR {} min, aviso {}", id, m.getQrLifetimeMinutes(), url == null ? "desactivado" : url);
        return new IntegrationResult(m, secret);
    }

    /** Genera un secreto de firma nuevo; el anterior deja de valer al instante. */
    @Transactional
    public NewWebhookSecret regenerateWebhookSecret(String id) {
        Merchant m = get(id);
        NewWebhookSecret s = newWebhookSecret(m, Instant.now(clock));
        log.info("Secreto de avisos regenerado para comercio {}", id);
        return s;
    }

    private NewWebhookSecret newWebhookSecret(Merchant m, Instant now) {
        String secret = WebhookSigner.newSecret();
        m.setWebhookSecret(crypto.encrypt(secret), now);
        return new NewWebhookSecret(secret, now);
    }

    /**
     * Comercio de prueba para el simulador: TIENDA 2 cobra en su propia cuenta del banco (modo DIRECT),
     * con QR de 30 minutos y avisos al receptor de prueba del simulador, que corre en la misma pasarela
     * (hooksBaseUrl es la direccion de esta pasarela, ej. http://localhost:8080). Solo se crea si no existe.
     */
    @Transactional
    public void ensureDemoDirectMerchant(String hooksBaseUrl) {
        if (repository.existsById(DEMO_DIRECT_ID)) {
            return;
        }
        Instant now = Instant.now(clock);
        Merchant m = new Merchant(DEMO_DIRECT_ID, "TIENDA 2", props.commissionRate().setScale(4),
                SettlementMode.DIRECT, now);
        m.updateProfile("TIENDA 2", "TIENDA 2 S.R.L.", repository.findByTaxId("2000002").isPresent() ? null : "2000002",
                "MARIA LOPEZ", "contacto@tienda2.bo", "70000002", m.getCommissionRate(), SettlementMode.DIRECT, now);
        // El simulador acepta cualquier credencial: estas representan la cuenta propia de la tienda en el banco.
        m.updateProviderCredentials("tienda2-sim-account", crypto.encrypt("tienda2-sim-secret"), "1", now);
        m.updateIntegration(30, hooksBaseUrl + "/sim/merchant-hooks/" + DEMO_DIRECT_ID, now);
        newWebhookSecret(m, now);
        repository.save(m);
        log.info("Comercio de prueba {} creado (cobra en su propia cuenta del banco, QR de 30 min, avisos al simulador)",
                DEMO_DIRECT_ID);
    }

    public static final String DEMO_DIRECT_ID = "tienda-2";

    private static final Pattern LOCAL_SIMULATOR_HOOK = Pattern.compile("^http://localhost:\\d+(?:/[^/]+)*?/sim/merchant-hooks/(.+)$");

    /**
     * Las tiendas de prueba avisan al receptor del simulador, que ahora vive en esta pasarela: si la
     * pasarela arranca en otro puerto, la direccion guardada (http://localhost:PUERTO[/ruta]/sim/merchant-hooks/X)
     * quedaria apuntando a un puerto que ya no es. Reescribe solo la base de esas direcciones.
     *
     * @param hooksBaseUrl direccion de esta pasarela, sin barra final (ej. http://localhost:8080)
     * @return cuantos comercios se corrigieron
     */
    @Transactional
    public int repointLocalSimulatorHooks(String hooksBaseUrl) {
        String current = hooksBaseUrl + "/sim/merchant-hooks/";
        Instant now = Instant.now(clock);
        int fixed = 0;
        for (Merchant m : repository.findByWebhookUrlStartingWith("http://localhost:")) {
            String url = m.getWebhookUrl();
            Matcher match = url == null ? null : LOCAL_SIMULATOR_HOOK.matcher(url);
            if (match == null || !match.matches() || url.startsWith(current)) {
                continue;
            }
            m.repointWebhookUrl(current + match.group(1), now);
            fixed++;
        }
        if (fixed > 0) {
            log.info("{} comercios de prueba con la direccion de aviso corregida a {}", fixed, hooksBaseUrl);
        }
        return fixed;
    }

    /** Crea un comercio minimo para cobros antiguos que no tienen comercio registrado. */
    @Transactional
    public void ensureLegacy(String id) {
        if (repository.existsById(id)) {
            return;
        }
        Instant now = Instant.now(clock);
        Merchant m = new Merchant(id, Texts.upper(id.replace('-', ' ')), props.commissionRate().setScale(4),
                SettlementMode.COLLECTED, now);
        repository.save(m);
        log.info("Comercio {} creado a partir de cobros existentes; completar sus datos en el panel", id);
    }

    public BigDecimal defaultCommissionPercent() {
        return props.commissionRate().multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ utilidades

    private void applyProfile(Merchant m, ProfileData d, Instant now) {
        m.updateProfile(Texts.upper(d.tradeName()), Texts.upper(d.legalName()), Texts.clean(d.taxId()),
                Texts.upper(d.contactName()), Texts.lower(d.email()), Texts.clean(d.phone()),
                rate(d.commissionPercent()), d.settlementMode(), now);
    }

    private void checkTaxIdFree(String taxId, String exceptId) {
        String t = Texts.clean(taxId);
        if (t == null) {
            return;
        }
        repository.findByTaxId(t)
                .filter(other -> !other.getId().equals(exceptId))
                .ifPresent(other -> {
                    throw new BusinessRuleException("taxId", "Ya existe un comercio con ese NIT: " + other.getTradeName());
                });
    }

    private static int lifetime(Integer minutes, int fallback) {
        int m = minutes == null ? fallback : minutes;
        if (m < QrLifetime.MIN_MINUTES || m > QrLifetime.MAX_MINUTES) {
            throw new BusinessRuleException("qrLifetimeMinutes",
                    "Entre " + QrLifetime.MIN_MINUTES + " minutos y 1 dia (" + QrLifetime.MAX_MINUTES + " minutos)");
        }
        return m;
    }

    private BigDecimal rate(BigDecimal percent) {
        BigDecimal p = percent == null ? defaultCommissionPercent() : percent;
        return p.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
    }

    private static BankAccount toAccount(BankAccountData b) {
        return new BankAccount(Texts.upper(b.bankName()), b.accountType(), Texts.clean(b.accountNumber()),
                Texts.upper(b.holderName()), Texts.upper(b.holderDocument()), b.currency());
    }

    /** "MI TIENDA S.R.L." -> "mi-tienda-srl", con sufijo -2, -3... si ya existe. */
    private String uniqueId(String tradeName) {
        String base = Normalizer.normalize(tradeName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (base.isEmpty()) {
            base = "comercio";
        }
        if (base.length() > 50) {
            base = base.substring(0, 50).replaceAll("-+$", "");
        }
        String id = base;
        for (int i = 2; repository.existsById(id); i++) {
            id = base + "-" + i;
        }
        return id;
    }
}
