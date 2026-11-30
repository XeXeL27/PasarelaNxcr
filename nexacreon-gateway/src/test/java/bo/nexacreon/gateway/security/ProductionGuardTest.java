package bo.nexacreon.gateway.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import bo.nexacreon.gateway.provider.bank.BankEnvironment;
import bo.nexacreon.gateway.provider.bank.BankProperties;

class ProductionGuardTest {

    private static final String GOOD = "a".repeat(48);
    private static final String TEST_URL = "https://banco.example";
    private static final String PROD_URL = "https://banco.example";

    private static BankProperties bank(BankEnvironment env, String url) {
        return new BankProperties(env, url, "acc", "auth", Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofMinutes(45), "1", 1, null, "X-Nexacreon-Webhook-Secret");
    }

    private static SecurityProperties secret(String s) {
        return new SecurityProperties(s, Duration.ofHours(2));
    }

    @Test
    void elSimuladorArrancaAunqueFalteElSecreto() {
        assertThatCode(() -> new ProductionGuard(secret(null), bank(BankEnvironment.SIMULATOR, null), false)).doesNotThrowAnyException();
    }

    @Test
    void conElBancoRealExigeUnSecretoPropioYLargo() {
        assertThatThrownBy(() -> new ProductionGuard(secret(null), bank(BankEnvironment.TEST, TEST_URL), false))
                .hasMessageContaining("no esta definido");
        assertThatThrownBy(() -> new ProductionGuard(secret("CAMBIAR"), bank(BankEnvironment.PROD, PROD_URL), false))
                .hasMessageContaining("valor de ejemplo");
        assertThatThrownBy(() -> new ProductionGuard(secret("corto-123"), bank(BankEnvironment.PROD, PROD_URL), false))
                .hasMessageContaining("demasiado corto");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.PROD, PROD_URL), false)).doesNotThrowAnyException();
    }

    @Test
    void enProduccionLaUrlDelBancoDebeSerHttps() {
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.PROD, "http://banco.example"), false))
                .hasMessageContaining("HTTPS");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.TEST, TEST_URL), false)).doesNotThrowAnyException();
    }

    @Test
    void enTestOProdLaUrlDelBancoEsObligatoria() {
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.TEST, null), false))
                .hasMessageContaining("falta BANK_BASE_URL para el ambiente TEST");
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.PROD, "  "), false))
                .hasMessageContaining("falta BANK_BASE_URL para el ambiente PROD");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.TEST, "http://banco.example"), false))
                .doesNotThrowAnyException();
    }

    private static BankProperties bankWithCredentials(BankEnvironment env, String account, String authorization) {
        return new BankProperties(env, "https://banco.example", account, authorization, Duration.ofSeconds(5),
                Duration.ofSeconds(30), Duration.ofMinutes(45), "1", 1, null, "X-Nexacreon-Webhook-Secret");
    }

    @Test
    void enProduccionNoArrancaConLasCredencialesPublicasDelSimuladorONiSinCredenciales() {
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD),
                bankWithCredentials(BankEnvironment.PROD, "nexacreon-sim-account", "otra"), false))
                .hasMessageContaining("publicas del simulador");
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD),
                bankWithCredentials(BankEnvironment.PROD, "propia", "nexacreon-sim-secret"), false))
                .hasMessageContaining("publicas del simulador");
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bankWithCredentials(BankEnvironment.PROD, "", null), false))
                .hasMessageContaining("faltan las credenciales de Nexacreon");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bankWithCredentials(BankEnvironment.PROD, "propia", "clave"), false))
                .doesNotThrowAnyException();
    }

    @Test
    void enTestLasCredencialesPublicasOFaltantesSoloAvisan() {
        assertThatCode(() -> new ProductionGuard(secret(GOOD),
                bankWithCredentials(BankEnvironment.TEST, "nexacreon-sim-account", "nexacreon-sim-secret"), false))
                .doesNotThrowAnyException();
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bankWithCredentials(BankEnvironment.TEST, null, null), false))
                .doesNotThrowAnyException();
    }

    @Test
    void conElBancoRealNoArrancaSiElSimuladorEstaActivo() {
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.TEST, TEST_URL), true))
                .hasMessageContaining("el simulador de cobros esta activo en ambiente TEST");
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bank(BankEnvironment.PROD, PROD_URL), true))
                .hasMessageContaining("el simulador de cobros esta activo en ambiente PROD");
        assertThatCode(() -> new ProductionGuard(secret(null), bank(BankEnvironment.SIMULATOR, null), true))
                .doesNotThrowAnyException();
    }
}
