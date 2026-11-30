package bo.nexacreon.gateway.provider;

/** Estado de un QR normalizado, independiente del banco. */
public enum ProviderQrState {
    PENDING,
    PAID,
    EXPIRED,
    ERROR,
    UNKNOWN
}
