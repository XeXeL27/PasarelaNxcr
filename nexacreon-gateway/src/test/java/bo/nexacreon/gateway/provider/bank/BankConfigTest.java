package bo.nexacreon.gateway.provider.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class BankConfigTest {

    private static BankProperties props(BankEnvironment env, String url) {
        return new BankProperties(env, url, "acc", "auth", Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofMinutes(45), "1", 1, null, "X-Nexacreon-Webhook-Secret");
    }

    @Test
    void conElSimuladorElConectorLeHablaALaMismaPasarela() {
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, null), 8080, ""))
                .isEqualTo("http://localhost:8080/sim/bank");
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, ""), 8085, null))
                .isEqualTo("http://localhost:8085/sim/bank");
    }

    @Test
    void laRutaBaseDeLaAplicacionSeRespetaConOSinBarraFinal() {
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, null), 8080, "/pasarela"))
                .isEqualTo("http://localhost:8080/pasarela/sim/bank");
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, null), 8080, "/pasarela/"))
                .isEqualTo("http://localhost:8080/pasarela/sim/bank");
    }

    @Test
    void conElSimuladorIntegradoElPuertoNoPuedeSerCero() {
        assertThatThrownBy(() -> BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, null), 0, ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("server.port no puede ser 0");
        // Con el banco real el puerto de la pasarela no interviene
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.TEST, "https://banco.example/"), 0, ""))
                .isEqualTo("https://banco.example");
    }

    @Test
    void unaUrlConfiguradaConElSimuladorReemplazaAlSimuladorIntegrado() {
        assertThat(BankConfig.baseUrlFor(props(BankEnvironment.SIMULATOR, "http://otro.example:9000/"), 8080, ""))
                .isEqualTo("http://otro.example:9000");
    }
}
