package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.valves.RemoteIpValve;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import bo.nexacreon.gateway.NexacreonGatewayApplication;

/** Con cabeceras de proxy creidas, la comprobacion de "misma maquina" se podria falsificar: no arranca. */
class SimulatorStartupCheckTest {

    private SpringApplicationBuilder app() {
        return new SpringApplicationBuilder(NexacreonGatewayApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0", "spring.main.banner-mode=off");
    }

    @Test
    void conForwardHeadersFrameworkElSimuladorNoArranca() {
        assertThatThrownBy(() -> app().run("--server.forward-headers-strategy=framework"))
                .hasStackTraceContaining("server.forward-headers-strategy=framework");
        assertThatThrownBy(() -> app().run("--server.forward-headers-strategy=native"))
                .hasStackTraceContaining("server.forward-headers-strategy=native");
    }

    @Test
    void conLaCabeceraDeIpRemotaDeTomcatElSimuladorNoArranca() {
        assertThatThrownBy(() -> app().run("--server.tomcat.remoteip.remote-ip-header=x-forwarded-for"))
                .hasStackTraceContaining("server.tomcat.remoteip.remote-ip-header");
    }

    @Test
    void arranqueBloqueadoConProtocolHeaderDeTomcat() {
        assertThatThrownBy(() -> app().run("--server.tomcat.remoteip.protocol-header=X-Forwarded-Proto"))
                .hasStackTraceContaining("server.tomcat.remoteip.protocol-header");
    }

    @Test
    void arranqueBloqueadoEnPlataformaNubeSinEstrategiaExplicita() {
        assertThatThrownBy(() -> app().run("--spring.main.cloud-platform=kubernetes"))
                .hasStackTraceContaining("KUBERNETES")
                .hasStackTraceContaining("cabeceras de proxy");
    }

    @Test
    void enPlataformaNubeConLaEstrategiaNoneExplicitaElArranquePasa() {
        // Quien define NONE a proposito asume que no hay proxy delante: se respeta.
        org.springframework.context.ConfigurableApplicationContext context = app()
                .run("--spring.main.cloud-platform=kubernetes", "--server.forward-headers-strategy=none");
        context.close();
    }

    @Test
    void conUnRemoteIpValveEnTomcatElArranqueSeBloquea() {
        Tomcat tomcat = new Tomcat();
        SimulatorStartupCheck.checkNoRemoteIpValve(tomcat); // sin valvula: no pasa nada

        tomcat.getEngine().getPipeline().addValve(new RemoteIpValve());

        assertThatThrownBy(() -> SimulatorStartupCheck.checkNoRemoteIpValve(tomcat))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RemoteIpValve");
    }
}
