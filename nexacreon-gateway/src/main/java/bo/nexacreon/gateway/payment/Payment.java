package bo.nexacreon.gateway.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

@Entity
@Table(name = "payments", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payment_provider_qr", columnNames = {"provider", "provider_qr_id"}),
        @UniqueConstraint(name = "uk_payment_merchant_ref", columnNames = {"merchant_id", "external_reference"})
})
public class Payment {

    @Id
    private UUID id;

    /** Comercio dueno del cobro. */
    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    /** Id de la orden en el sistema del comercio; evita cobros duplicados. */
    @Column(name = "external_reference", nullable = false, length = 100)
    private String externalReference;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    /** Comision de Nexacreon (amount * tasa). */
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal commission;

    /** Lo que se le debe liquidar al comercio (amount - commission). */
    @Column(name = "net_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal netAmount;

    @Column(nullable = false, length = 200)
    private String description;

    @Column(nullable = false, length = 20)
    private String provider;

    @Column(name = "provider_qr_id", length = 64)
    private String providerQrId;

    @Column(name = "qr_image", columnDefinition = "text")
    private String qrImageBase64;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "provider_status_id")
    private Integer providerStatusId;

    @Column(name = "voucher_id", length = 100)
    private String voucherId;

    /** Fecha de vencimiento que se le paso al banco (el banco solo acepta fecha, sin hora). */
    @Column(name = "expires_on")
    private LocalDate expiresOn;

    /** Momento exacto en que la pasarela anula el QR si sigue pendiente (maximo un dia). */
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Cuenta a la que fue el dinero. Null en cobros anteriores a este campo = NEXACREON. */
    @Enumerated(EnumType.STRING)
    @Column(name = "funds_destination", length = 20)
    private FundsDestination fundsDestination;

    /** Liquidacion en la que se incluyo el cobro (null = todavia no liquidado). */
    @Column(name = "settlement_id")
    private UUID settlementId;

    /** Bloqueo optimista: si el webhook y una consulta llegan a la vez, solo uno gana. */
    @Version
    private Long version;

    protected Payment() {
    }

    public Payment(String merchantId, String externalReference, BigDecimal amount, String currency,
                   BigDecimal commission, String description, String provider, FundsDestination fundsDestination,
                   Instant now) {
        this.id = UUID.randomUUID();
        this.merchantId = merchantId;
        this.externalReference = externalReference;
        this.amount = amount;
        this.currency = currency;
        this.commission = commission;
        this.netAmount = amount.subtract(commission);
        this.description = description;
        this.provider = provider;
        this.fundsDestination = fundsDestination;
        this.status = PaymentStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void attachQr(String providerQrId, String qrImageBase64, LocalDate expiresOn, Instant expiresAt, Instant now) {
        this.providerQrId = providerQrId;
        this.qrImageBase64 = qrImageBase64;
        this.expiresOn = expiresOn;
        this.expiresAt = expiresAt;
        this.updatedAt = now;
    }

    void markPaid(String voucherId, Integer providerStatusId, Instant now) {
        this.status = PaymentStatus.PAID;
        this.voucherId = voucherId;
        this.providerStatusId = providerStatusId;
        this.paidAt = now;
        this.updatedAt = now;
    }

    void markStatus(PaymentStatus status, Integer providerStatusId, Instant now) {
        this.status = status;
        this.providerStatusId = providerStatusId;
        this.updatedAt = now;
    }

    public void assignSettlement(UUID settlementId, Instant now) {
        this.settlementId = settlementId;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public String getExternalReference() { return externalReference; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public BigDecimal getCommission() { return commission; }
    public BigDecimal getNetAmount() { return netAmount; }
    public String getDescription() { return description; }
    public String getProvider() { return provider; }
    public String getProviderQrId() { return providerQrId; }
    public String getQrImageBase64() { return qrImageBase64; }
    public PaymentStatus getStatus() { return status; }
    public Integer getProviderStatusId() { return providerStatusId; }
    public String getVoucherId() { return voucherId; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPaidAt() { return paidAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public FundsDestination getFundsDestination() {
        return fundsDestination == null ? FundsDestination.NEXACREON : fundsDestination;
    }
    public UUID getSettlementId() { return settlementId; }
}
