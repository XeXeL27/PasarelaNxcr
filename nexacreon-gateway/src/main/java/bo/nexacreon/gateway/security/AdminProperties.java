package bo.nexacreon.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Administrador inicial (prefijo nexacreon.admin). Se crea al arrancar solo si todavia
 * no existe ningun administrador; despues la contrasena se cambia desde el panel.
 */
@ConfigurationProperties(prefix = "nexacreon.admin")
public record AdminProperties(
        String username,
        String password,
        @DefaultValue("ADMINISTRADOR NEXACREON") String fullName) {
}
