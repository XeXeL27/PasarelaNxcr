package bo.nexacreon.gateway.merchant;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Comercio cliente de Nexacreon. Su id es un codigo corto y estable (ej. "tienda-1")
 * que se guarda en cada cobro.
 */
@Entity
@Table(name = "merchants")
public class Merchant {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "trade_name", nullable = false, length = 100)
    private String tradeName;

    @Column(name = "legal_name", length = 150)
    private String legalName;

    /** NIT. */
    @Column(name = "tax_id", length = 15, unique = true)
    private String taxId;

    @Column(name = "contact_name", length = 100)
    private String contactName;

    @Column(length = 120)
    private String email;

    @Column(length = 15)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MerchantStatus status;

    /** Comision como fraccion: 0.0100 = 1%. */
    @Column(name = "commission_rate", nullable = false, precision = 6, scale = 4)
    private BigDecimal commissionRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "settlement_mode", nullable = false, length = 20)
    private SettlementMode settlementMode;

    @Embedded
    private BankAccount bankAccount;

    // ---- credenciales propias del banco (solo modo DIRECT)
    @Column(name = "provider_account_id", length = 100)
    private String providerAccountId;

    /** Cifrado con SecretCrypto; nunca sale por la API. */
    @Column(name = "provider_authorization_enc", columnDefinition = "text")
    private String providerAuthorizationEncrypted;

    @Column(name = "provider_destination_account", length = 1)
    private String providerDestinationAccountId;

    // ---- API key de la tienda (solo el hash)
    @Column(name = "api_key_hash", length = 64, unique = true)
    private String apiKeyHash;

    @Column(name = "api_key_prefix", length = 20)
    private String apiKeyPrefix;

    @Column(name = "api_key_created_at")
    private Instant apiKeyCreatedAt;

    // ---- integracion con el sistema del comercio
    /** Cuanto dura un QR antes de anularse solo (minutos, maximo un dia). Null = un dia. */
    @Column(name = "qr_lifetime_minutes")
    private Integer qrLifetimeMinutes;

    /** A donde se avisa cuando cambia el estado de un cobro. Null = sin aviso automatico. */
    @Column(name = "webhook_url", length = 500)
    private String webhookUrl;

    /** Secreto con el que se firman los avisos; cifrado con SecretCrypto, nunca sale por la API. */
    @Column(name = "webhook_secret_enc", columnDefinition = "text")
    private String webhookSecretEncrypted;

    @Column(name = "webhook_secret_created_at")
    private Instant webhookSecretCreatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected Merchant() {
    }

    public Merchant(String id, String tradeName, BigDecimal commissionRate, SettlementMode mode, Instant now) {
        this.id = id;
        this.tradeName = tradeName;
        this.commissionRate = commissionRate;
        this.settlementMode = mode;
        this.status = MerchantStatus.ACTIVE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void updateProfile(String tradeName, String legalName, String taxId, String contactName, String email, String phone,
                       BigDecimal commissionRate, SettlementMode mode, Instant now) {
        this.tradeName = tradeName;
        this.legalName = legalName;
        this.taxId = taxId;
        this.contactName = contactName;
        this.email = email;
        this.phone = phone;
        this.commissionRate = commissionRate;
        this.settlementMode = mode;
        this.updatedAt = now;
    }

    void updateBankAccount(BankAccount account, Instant now) {
        this.bankAccount = account;
        this.updatedAt = now;
    }

    void updateProviderCredentials(String accountId, String authorizationEncrypted, String destinationAccountId, Instant now) {
        this.providerAccountId = accountId;
        this.providerAuthorizationEncrypted = authorizationEncrypted;
        this.providerDestinationAccountId = destinationAccountId;
        this.updatedAt = now;
    }

    void setStatus(MerchantStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    void setApiKey(String hash, String prefix, Instant now) {
        this.apiKeyHash = hash;
        this.apiKeyPrefix = prefix;
        this.apiKeyCreatedAt = now;
        this.updatedAt = now;
    }

    void updateIntegration(int qrLifetimeMinutes, String webhookUrl, Instant now) {
        this.qrLifetimeMinutes = qrLifetimeMinutes;
        this.webhookUrl = webhookUrl;
        this.updatedAt = now;
    }

    /** Cambia solo la direccion de aviso (la usa el arranque para corregir el puerto de las tiendas de prueba). */
    void repointWebhookUrl(String webhookUrl, Instant now) {
        this.webhookUrl = webhookUrl;
        this.updatedAt = now;
    }

    void setQrLifetimeMinutes(int minutes, Instant now) {
        this.qrLifetimeMinutes = minutes;
        this.updatedAt = now;
    }

    void setWebhookSecret(String encrypted, Instant now) {
        this.webhookSecretEncrypted = encrypted;
        this.webhookSecretCreatedAt = now;
        this.updatedAt = now;
    }

    public boolean hasProviderCredentials() {
        return providerAccountId != null && providerAuthorizationEncrypted != null;
    }

    public boolean hasBankAccount() {
        return bankAccount != null && bankAccount.isComplete();
    }

    public String getId() { return id; }
    public String getTradeName() { return tradeName; }
    public String getLegalName() { return legalName; }
    public String getTaxId() { return taxId; }
    public String getContactName() { return contactName; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public MerchantStatus getStatus() { return status; }
    public BigDecimal getCommissionRate() { return commissionRate; }
    public SettlementMode getSettlementMode() { return settlementMode; }
    public BankAccount getBankAccount() { return hasBankAccount() ? bankAccount : null; }
    public String getProviderAccountId() { return providerAccountId; }
    String getProviderAuthorizationEncrypted() { return providerAuthorizationEncrypted; }
    public String getProviderDestinationAccountId() { return providerDestinationAccountId; }
    public String getApiKeyPrefix() { return apiKeyPrefix; }
    public Instant getApiKeyCreatedAt() { return apiKeyCreatedAt; }
    public int getQrLifetimeMinutes() {
        return qrLifetimeMinutes == null ? QrLifetime.MAX_MINUTES : qrLifetimeMinutes;
    }
    public String getWebhookUrl() { return webhookUrl; }
    public boolean hasWebhookSecret() { return webhookSecretEncrypted != null; }
    String getWebhookSecretEncrypted() { return webhookSecretEncrypted; }
    public Instant getWebhookSecretCreatedAt() { return webhookSecretCreatedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
