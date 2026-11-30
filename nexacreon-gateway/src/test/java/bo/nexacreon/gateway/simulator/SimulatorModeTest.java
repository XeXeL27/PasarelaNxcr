package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.TestSocketUtils;

import bo.nexacreon.gateway.NexacreonGatewayApplication;

/** El ambiente se lee igual que lo lee Spring Boot para el enum: sin espacios y sin distinguir mayusculas. */
class SimulatorModeTest {

    private static boolean active(String value) {
        return SimulatorMode.isActive(new MockEnvironment().withProperty("nexacreon.bank.environment", value));
    }

    @Test
    void elAmbienteSeNormalizaComoElConversorDeEnumsDeBoot() {
        assertThat(active("SIMULATOR")).isTrue();
        assertThat(active(" SIMULATOR ")).isTrue();
        assertThat(active("simulator")).isTrue();
        assertThat(active("Simulator\t")).isTrue();
        assertThat(active("TEST")).isFalse();
        assertThat(active("PROD")).isFalse();
        assertThat(active("")).isFalse();
        assertThat(SimulatorMode.isActive(new MockEnvironment())).isFalse();
    }

    @Test
    void ambienteConEspaciosActivaSimuladorCompleto() {
        int port = TestSocketUtils.findAvailableTcpPort();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(NexacreonGatewayApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("spring.main.banner-mode=off")
                .run("--server.port=" + port, "--nexacreon.bank.environment= SIMULATOR ",
                        "--nexacreon.simulator.webhook-url=")) {
            assertThat(context.getBeanNamesForType(SimBank.class)).hasSize(1);
            assertThat(context.getBeanNamesForType(SimulatorStartupCheck.class)).hasSize(1);
            assertThat(context.getBeanNamesForType(SimulatorSecurityConfig.class)).hasSize(1);
            assertThat(context.containsBean("simulatedBankChain")).isTrue();
            // El post procesador tambien lo reconocio: genero la clave interna y completo las credenciales.
            assertThat(context.getEnvironment().getProperty(SimulatorEnvironmentPostProcessor.INTERNAL_KEY))
                    .matches("[0-9a-f]{64}");
            assertThat(context.getEnvironment().getProperty("nexacreon.bank.account-id")).isEqualTo("nexacreon-sim-account");
        }
    }
}
