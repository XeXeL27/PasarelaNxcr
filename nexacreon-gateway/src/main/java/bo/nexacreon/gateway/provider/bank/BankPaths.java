package bo.nexacreon.gateway.provider.bank;

/**
 * Rutas de la API QR del banco.
 *
 * Tomadas de una integracion de codigo abierto (un paquete Laravel publico para la API QR del
 * banco), no de documentacion oficial. Cuando el banco entregue su documentacion, verificar estas
 * rutas contra ella.
 */
public final class BankPaths {

    public static final String AUTH_TOKEN = "/ClientAuthentication.API/api/v1/auth/token";
    public static final String GENERATE_QR = "/QRSimple.API/api/v1/main/getQRWithImageAsync";
    public static final String QR_STATUS = "/QRSimple.API/api/v1/main/getQRStatusAsync";
    public static final String CANCEL_QR = "/QRSimple.API/api/v1/main/CancelQRByIdAsync";

    private BankPaths() {
    }
}
