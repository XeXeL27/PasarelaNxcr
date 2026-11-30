package bo.nexacreon.gateway.provider;

/**
 * Estado de un QR segun el banco.
 *
 * @param providerQrId identificador del QR en el banco
 * @param state        estado normalizado para Nexacreon
 * @param rawStatusId  codigo de estado original del banco (para auditoria)
 * @param voucherId    comprobante del pago, si ya fue pagado
 * @param message      mensaje del banco, si lo hay
 */
public record QrChargeStatus(
        String providerQrId,
        ProviderQrState state,
        Integer rawStatusId,
        String voucherId,
        String message) {
}
