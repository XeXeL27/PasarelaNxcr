package bo.nexacreon.gateway.payment;

/** Estado de un pago dentro de Nexacreon. PAID, EXPIRED, CANCELLED y FAILED son finales. */
public enum PaymentStatus {
    PENDING,
    PAID,
    EXPIRED,
    CANCELLED,
    FAILED;

    public boolean isFinal() {
        return this != PENDING;
    }
}
