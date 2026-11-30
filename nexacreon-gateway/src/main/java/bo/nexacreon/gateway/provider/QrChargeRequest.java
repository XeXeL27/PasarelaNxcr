package bo.nexacreon.gateway.provider;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Datos para pedir un QR al banco.
 *
 * @param amount         monto a cobrar, en la moneda indicada
 * @param currency       "BOB" o "USD"
 * @param gloss          glosa que ve el pagador en su app
 * @param additionalData texto libre que el banco devuelve en la notificacion
 * @param expiresOn      ultimo dia en que el QR se puede pagar
 * @param singleUse      true = el QR se puede pagar una sola vez
 */
public record QrChargeRequest(
        BigDecimal amount,
        String currency,
        String gloss,
        String additionalData,
        LocalDate expiresOn,
        boolean singleUse) {
}
