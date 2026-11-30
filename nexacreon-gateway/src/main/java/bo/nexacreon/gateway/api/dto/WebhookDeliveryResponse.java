package bo.nexacreon.gateway.api.dto;

import java.time.Instant;
import java.util.UUID;

import bo.nexacreon.gateway.notify.WebhookDelivery;
import bo.nexacreon.gateway.notify.WebhookStatus;

/** Un aviso enviado (o por enviar) al sistema del comercio, para el panel. */
public record WebhookDeliveryResponse(
        UUID id,
        String event,
        UUID paymentId,
        WebhookStatus status,
        int attempts,
        Integer lastStatusCode,
        String lastError,
        Instant createdAt,
        Instant lastAttemptAt,
        Instant nextAttemptAt,
        Instant deliveredAt,
        String payload) {

    public static WebhookDeliveryResponse of(WebhookDelivery d) {
        return new WebhookDeliveryResponse(d.getId(), d.getEvent(), d.getPaymentId(), d.getStatus(), d.getAttempts(),
                d.getLastStatusCode(), d.getLastError(), d.getCreatedAt(), d.getLastAttemptAt(), d.getNextAttemptAt(),
                d.getDeliveredAt(), d.getPayload());
    }
}
