package bo.nexacreon.gateway.provider;

import java.time.LocalDate;

/**
 * QR ya generado por el banco.
 *
 * @param providerQrId   identificador del QR en el banco
 * @param qrImageBase64  imagen PNG del QR en Base64, lista para mostrar
 * @param expiresOn      fecha de vencimiento enviada al banco
 */
public record QrCharge(String providerQrId, String qrImageBase64, LocalDate expiresOn) {
}
