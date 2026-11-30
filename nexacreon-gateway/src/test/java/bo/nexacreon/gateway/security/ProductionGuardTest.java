package bo.nexacreon.gateway.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import bo.nexacreon.gateway.provider.bnb.BnbEnvironment;
import bo.nexacreon.gateway.provider.bnb.BnbProperties;

class ProductionGuardTest {

    private static final String GOOD = "a".repeat(48);

    private static BnbProperties bnb(BnbEnvironment env, String url) {
        return new BnbProperties(env, url, "acc", "auth", Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofMinutes(45), "1", 1, null, "X-Nexacreon-Webhook-Secret");
    }

    private static SecurityProperties secret(String s) {
        return new SecurityProperties(s, Duration.ofHours(2));
    }

    @Test
    void elSimuladorArrancaAunqueFalteElSecreto() {
        assertThatCode(() -> new ProductionGuard(secret(null), bnb(BnbEnvironment.SIMULATOR, null))).doesNotThrowAnyException();
    }

    @Test
    void conElBancoRealExigeUnSecretoPropioYLargo() {
        assertThatThrownBy(() -> new ProductionGuard(secret(null), bnb(BnbEnvironment.TEST, null)))
                .hasMessageContaining("no esta definido");
        assertThatThrownBy(() -> new ProductionGuard(secret("CAMBIAR"), bnb(BnbEnvironment.PROD, null)))
                .hasMessageContaining("valor de ejemplo");
        assertThatThrownBy(() -> new ProductionGuard(secret("corto-123"), bnb(BnbEnvironment.PROD, null)))
                .hasMessageContaining("demasiado corto");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bnb(BnbEnvironment.PROD, null))).doesNotThrowAnyException();
    }

    @Test
    void enProduccionLaUrlDelBancoDebeSerHttps() {
        assertThatThrownBy(() -> new ProductionGuard(secret(GOOD), bnb(BnbEnvironment.PROD, "http://marketapi.bnb.com.bo")))
                .hasMessageContaining("HTTPS");
        assertThatCode(() -> new ProductionGuard(secret(GOOD), bnb(BnbEnvironment.TEST, null))).doesNotThrowAnyException();
    }
}
