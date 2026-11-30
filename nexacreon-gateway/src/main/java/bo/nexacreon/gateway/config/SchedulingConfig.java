package bo.nexacreon.gateway.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Tareas periodicas: envio de avisos a los comercios y anulacion de QR vencidos.
 * Se apagan con nexacreon.jobs.enabled=false (los tests las llaman a mano).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "nexacreon.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
