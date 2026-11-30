package bo.nexacreon.gateway.provider.bnb;

/**
 * Rutas de la API QR del BNB.
 *
 * Tomadas de una integracion de codigo abierto existente (paquete Laravel
 * 4n7h0ny07/QR-del-Banco-Nacional-de-Bolivia-BNB-), no de documentacion oficial.
 * Cuando el BNB entregue su documentacion, verificar estas rutas contra ella.
 */
public final class BnbPaths {

    public static final String AUTH_TOKEN = "/ClientAuthentication.API/api/v1/auth/token";
    public static final String GENERATE_QR = "/QRSimple.API/api/v1/main/getQRWithImageAsync";
    public static final String QR_STATUS = "/QRSimple.API/api/v1/main/getQRStatusAsync";
    public static final String CANCEL_QR = "/QRSimple.API/api/v1/main/CancelQRByIdAsync";

    private BnbPaths() {
    }
}
