package bo.nexacreon.gateway.simulator;

import org.apache.catalina.Container;
import org.apache.catalina.Valve;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.valves.RemoteIpValve;
import org.springframework.boot.cloud.CloudPlatform;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * El simulador confia en la direccion de origen y en las cabeceras de la peticion para saber que
 * viene de la misma maquina. Si la pasarela esta configurada para creer en cabeceras de proxy
 * (X-Forwarded-For y similares) esa comprobacion se podria falsificar: el arranque se bloquea.
 *
 * Se revisa de dos maneras: las propiedades que activan esa confianza (server.forward-headers-strategy,
 * server.tomcat.remoteip.*, o una plataforma de nube que la activa sola) y, ya con el servidor
 * levantado, que Tomcat no tenga ningun RemoteIpValve, venga de donde venga.
 */
@Component
@ConditionalOnSimulator
public class SimulatorStartupCheck {

    private static final String STRATEGY = "server.forward-headers-strategy";

    public SimulatorStartupCheck(Environment env) {
        String strategy = env.getProperty(STRATEGY, "").trim();
        if (!strategy.isEmpty() && !"NONE".equalsIgnoreCase(strategy)) {
            throw blocked(STRATEGY + "=" + strategy + " (las cabeceras de proxy se podrian falsificar)");
        }
        if (strategy.isEmpty()) {
            // Sin estrategia definida, Spring Boot la deduce: en Kubernetes, Cloud Foundry, etc. usa NATIVE.
            CloudPlatform platform = CloudPlatform.getActive(env);
            if (platform != null && platform.isUsingForwardHeaders()) {
                throw blocked("la plataforma " + platform + " activa sola las cabeceras de proxy; defina "
                        + STRATEGY + "=NONE solo si de verdad no hay proxy delante");
            }
        }
        for (String property : new String[] {"server.tomcat.remoteip.remote-ip-header",
                "server.tomcat.remoteip.protocol-header"}) {
            String value = env.getProperty(property, "").trim();
            if (!value.isEmpty()) {
                throw blocked(property + "=" + value);
            }
        }
    }

    /** Con el servidor ya levantado: ningun RemoteIpValve, aunque lo haya agregado otro codigo. */
    @EventListener
    void alLevantarseElServidor(WebServerInitializedEvent event) {
        if (event.getWebServer() instanceof TomcatWebServer tomcat) {
            checkNoRemoteIpValve(tomcat.getTomcat());
        }
    }

    static void checkNoRemoteIpValve(Tomcat tomcat) {
        checkContainer(tomcat.getEngine());
    }

    private static void checkContainer(Container container) {
        for (Valve valve : container.getPipeline().getValves()) {
            if (valve instanceof RemoteIpValve) {
                throw blocked("Tomcat tiene un RemoteIpValve que cree en las cabeceras de proxy");
            }
        }
        for (Container child : container.findChildren()) {
            checkContainer(child);
        }
    }

    private static IllegalStateException blocked(String reason) {
        return new IllegalStateException("Arranque bloqueado: el simulador de cobros no se puede usar con " + reason
                + ". Quite esa configuracion o use un banco real (BANK_ENVIRONMENT=TEST o PROD).");
    }
}
