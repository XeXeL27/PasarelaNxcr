package bo.nexacreon.gateway.notify;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Un aviso al sistema del comercio. Se guarda en la misma transaccion que el cambio del cobro
 * (patron "outbox"): si la pasarela se reinicia, los avisos pendientes se siguen enviando.
 * El cuerpo se guarda tal cual se envia, asi cada reintento manda exactamente lo mismo.
 */
@Entity
@Table(name = "webhook_deliveries", indexes = {
        @Index(name = "ix_webhook_due", columnList = "status, next_attempt_at"),
        @Index(name = "ix_webhook_merchant", columnList = "merchant_id, created_at")
})
public class WebhookDelivery {

    @Id
    private UUID id;

    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    /** Cobro que origino el aviso (null en avisos de prueba). */
    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(nullable = false, length = 40)
    private String event;

    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WebhookStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_status_code")
    private Integer lastStatusCode;

    @Column(name = "last_error", length = 300)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Version
    private Long version;

    protected WebhookDelivery() {
    }

    public WebhookDelivery(UUID id, String merchantId, UUID paymentId, String event, String payload, Instant now) {
        this.id = id;
        this.merchantId = merchantId;
        this.paymentId = paymentId;
        this.event = event;
        this.payload = payload;
        this.status = WebhookStatus.PENDING;
        this.createdAt = now;
        this.nextAttemptAt = now;
    }

    void delivered(int statusCode, Instant now) {
        this.attempts++;
        this.status = WebhookStatus.DELIVERED;
        this.lastStatusCode = statusCode;
        this.lastError = null;
        this.lastAttemptAt = now;
        this.deliveredAt = now;
        this.nextAttemptAt = null;
    }

    /** Intento fallido: programa el siguiente o lo da por perdido. */
    void failed(Integer statusCode, String error, Instant now, Instant next) {
        this.attempts++;
        this.lastStatusCode = statusCode;
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 300));
        this.lastAttemptAt = now;
        this.nextAttemptAt = next;
        this.status = next == null ? WebhookStatus.FAILED : WebhookStatus.PENDING;
    }

    /** Reintento manual desde el panel: vuelve a la cola con los intentos en cero. */
    void retryNow(Instant now) {
        this.status = WebhookStatus.PENDING;
        this.attempts = 0;
        this.nextAttemptAt = now;
    }

    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public UUID getPaymentId() { return paymentId; }
    public String getEvent() { return event; }
    public String getPayload() { return payload; }
    public WebhookStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getLastAttemptAt() { return lastAttemptAt; }
    public Integer getLastStatusCode() { return lastStatusCode; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
}
