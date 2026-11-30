package bo.nexacreon.gateway.settlement;

/** PENDING: falta la transferencia. COMPLETED: transferencia registrada. CANCELLED: anulada, sus cobros quedan libres. */
public enum SettlementStatus {
    PENDING,
    COMPLETED,
    CANCELLED
}
