package bo.nexacreon.gateway.provider.bank;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import bo.nexacreon.gateway.NexacreonGatewayApplication;

/** El ambiente del banco no tiene valor por defecto: sin el la pasarela no arranca. */
class BankEnvironmentRequiredTest {

    @Test
    void sinAmbienteDefinidoLaPasarelaNoArranca() {
        SpringApplicationBuilder app = new SpringApplicationBuilder(NexacreonGatewayApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0", "spring.main.banner-mode=off");

        // Como argumento de linea de comandos: gana sobre el ambiente SIMULATOR de la configuracion de tests.
        assertThatThrownBy(() -> app.run("--nexacreon.bank.environment="))
                .hasStackTraceContaining("Falta BANK_ENVIRONMENT: use SIMULATOR, TEST o PROD");
    }

    @Test
    void elConstructorDePropiedadesExigeElAmbiente() {
        assertThatThrownBy(() -> new BankProperties(null, null, null, null, null, null, null, "1", 1, null, "X"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Falta BANK_ENVIRONMENT: use SIMULATOR, TEST o PROD");
    }
}
