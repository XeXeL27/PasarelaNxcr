package bo.nexacreon.gateway.provider.bnb;

/**
 * Ambientes del BNB. Cambiar de simulador a pruebas reales a produccion es solo
 * cambiar nexacreon.bnb.environment en la configuracion.
 */
public enum BnbEnvironment {

    /** Simulador local de este mismo proyecto (modulo bnb-simulator). */
    SIMULATOR("http://localhost:8090"),

    /** Ambiente de pruebas del BNB. Requiere credenciales entregadas por el banco. */
    TEST("http://test.bnb.com.bo"),

    /** Produccion. Dinero real. */
    PROD("https://marketapi.bnb.com.bo");

    private final String defaultBaseUrl;

    BnbEnvironment(String defaultBaseUrl) {
        this.defaultBaseUrl = defaultBaseUrl;
    }

    public String defaultBaseUrl() {
        return defaultBaseUrl;
    }
}
