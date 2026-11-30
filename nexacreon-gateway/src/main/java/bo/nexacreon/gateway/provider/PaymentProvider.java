package bo.nexacreon.gateway.provider;

/**
 * Contrato comun para cualquier banco o procesador que Nexacreon integre
 * (cada banco o procesador, ej. BCP, Red Enlace, ...). El resto del sistema solo conoce esta interfaz,
 * asi agregar un banco nuevo es escribir otra implementacion.
 *
 * En todos los metodos, credentials == null significa "con las credenciales de Nexacreon";
 * un comercio que cobra en su propia cuenta pasa las suyas.
 */
public interface PaymentProvider {

    /**
     * Codigo corto y estable del proveedor, se guarda en cada pago. Ej: "QR". Debe ser unico entre
     * los proveedores; un banco nuevo usa otro codigo.
     */
    String code();

    /** Genera un QR de cobro en el banco. */
    QrCharge createQr(ProviderCredentials credentials, QrChargeRequest request);

    /** Consulta en el banco el estado actual de un QR. */
    QrChargeStatus getStatus(ProviderCredentials credentials, String providerQrId);

    /** Anula un QR para que ya no se pueda pagar. */
    void cancel(ProviderCredentials credentials, String providerQrId);

    default QrCharge createQr(QrChargeRequest request) {
        return createQr(null, request);
    }

    default QrChargeStatus getStatus(String providerQrId) {
        return getStatus(null, providerQrId);
    }

    default void cancel(String providerQrId) {
        cancel(null, providerQrId);
    }
}
