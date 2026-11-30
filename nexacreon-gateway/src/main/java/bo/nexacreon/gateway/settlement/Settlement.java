package bo.nexacreon.gateway.settlement;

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
import jakarta.persistence.Version;

/**
 * Liquidacion: agrupa cobros pagados de un comercio (una moneda, un destino del dinero)
 * y registra la transferencia que salda la cuenta entre Nexacreon y el comercio.
 */
@Entity
@Table(name = "settlements")
public class Settlement {

    @Id
    private UUID id;

    /** Numero correlativo legible (LIQ-000123). */
    @Column(nullable = false, unique = true)
    private Long number;

    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SettlementType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SettlementStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "payments_count", nullable = false)
    private int paymentsCount;

    @Column(name = "gross_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal grossAmount;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal commission;

    @Column(name = "net_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal netAmount;

    /** Lo que se transfiere: el neto (PAYOUT) o la comision (COMMISSION_CHARGE). */
    @Column(name = "amount_due", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountDue;

    /** Cobros pagados hasta este dia (inclusive). */
    @Column(name = "cutoff_date", nullable = false)
    private LocalDate cutoffDate;

    @Column(name = "first_paid_at")
    private Instant firstPaidAt;

    @Column(name = "last_paid_at")
    private Instant lastPaidAt;

    // ---- copia de la cuenta del comercio al momento de liquidar (PAYOUT)
    @Column(name = "bank_name", length = 60)
    private String bankName;

    @Column(name = "bank_account_type", length = 20)
    private String bankAccountType;

    @Column(name = "bank_account_number", length = 20)
    private String bankAccountNumber;

    @Column(name = "bank_account_holder", length = 120)
    private String bankAccountHolder;

    @Column(name = "bank_holder_document", length = 20)
    private String bankHolderDocument;

    @Column(name = "transfer_reference", length = 100)
    private String transferReference;

    @Column(length = 200)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by", length = 50)
    private String createdBy;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by", length = 50)
    private String completedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Version
    private Long version;

    protected Settlement() {
    }

    Settlement(long number, String merchantId, SettlementType type, String currency, LocalDate cutoffDate,
               String createdBy, Instant now) {
        this.id = UUID.randomUUID();
        this.number = number;
        this.merchantId = merchantId;
        this.type = type;
        this.status = SettlementStatus.PENDING;
        this.currency = currency;
        this.cutoffDate = cutoffDate;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.grossAmount = BigDecimal.ZERO;
        this.commission = BigDecimal.ZERO;
        this.netAmount = BigDecimal.ZERO;
        this.amountDue = BigDecimal.ZERO;
    }

    void totals(int count, BigDecimal gross, BigDecimal commission, BigDecimal net, Instant firstPaidAt, Instant lastPaidAt) {
        this.paymentsCount = count;
        this.grossAmount = gross;
        this.commission = commission;
        this.netAmount = net;
        this.amountDue = type == SettlementType.PAYOUT ? net : commission;
        this.firstPaidAt = firstPaidAt;
        this.lastPaidAt = lastPaidAt;
    }

    void bankSnapshot(String bankName, String accountType, String accountNumber, String holder, String holderDocument) {
        this.bankName = bankName;
        this.bankAccountType = accountType;
        this.bankAccountNumber = accountNumber;
        this.bankAccountHolder = holder;
        this.bankHolderDocument = holderDocument;
    }

    void complete(String transferReference, String notes, String by, Instant now) {
        this.status = SettlementStatus.COMPLETED;
        this.transferReference = transferReference;
        this.notes = notes;
        this.completedBy = by;
        this.completedAt = now;
    }

    void cancel(String notes, Instant now) {
        this.status = SettlementStatus.CANCELLED;
        this.notes = notes;
        this.cancelledAt = now;
    }

    public String code() { return "LIQ-%06d".formatted(number); }

    public UUID getId() { return id; }
    public Long getNumber() { return number; }
    public String getMerchantId() { return merchantId; }
    public SettlementType getType() { return type; }
    public SettlementStatus getStatus() { return status; }
    public String getCurrency() { return currency; }
    public int getPaymentsCount() { return paymentsCount; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public BigDecimal getCommission() { return commission; }
    public BigDecimal getNetAmount() { return netAmount; }
    public BigDecimal getAmountDue() { return amountDue; }
    public LocalDate getCutoffDate() { return cutoffDate; }
    public Instant getFirstPaidAt() { return firstPaidAt; }
    public Instant getLastPaidAt() { return lastPaidAt; }
    public String getBankName() { return bankName; }
    public String getBankAccountType() { return bankAccountType; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public String getBankAccountHolder() { return bankAccountHolder; }
    public String getBankHolderDocument() { return bankHolderDocument; }
    public String getTransferReference() { return transferReference; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCompletedAt() { return completedAt; }
    public String getCompletedBy() { return completedBy; }
    public Instant getCancelledAt() { return cancelledAt; }
}
