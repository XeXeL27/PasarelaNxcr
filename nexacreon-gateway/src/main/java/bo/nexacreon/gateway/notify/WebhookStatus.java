package bo.nexacreon.gateway.notify;

/** PENDING: por enviar o esperando reintento. DELIVERED: el comercio respondio 2xx. FAILED: se agotaron los reintentos. */
public enum WebhookStatus {
    PENDING,
    DELIVERED,
    FAILED
}
