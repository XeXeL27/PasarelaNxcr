package bo.nexacreon.gateway.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Seguridad del panel y de la API (prefijo nexacreon.security).
 *
 * @param secret     secreto del servidor: de el salen la clave que firma los JWT y la que
 *                   cifra las credenciales del banco de los comercios. Si se cambia, las sesiones
 *                   abiertas se cierran y las credenciales guardadas hay que volver a cargarlas.
 * @param sessionTtl vigencia del token del panel (se renueva mientras haya actividad)
 */
@ConfigurationProperties(prefix = "nexacreon.security")
public record SecurityProperties(
        String secret,
        @DefaultValue("2h") Duration sessionTtl) {

    /** Solo para desarrollo y tests; en produccion se exige NEXACREON_SECRET. */
    public static final String DEV_SECRET = "nexacreon-dev-secret-NO-USAR-EN-PRODUCCION";

    public String effectiveSecret() {
        return secret == null || secret.isBlank() ? DEV_SECRET : secret;
    }

    public boolean usingDevSecret() {
        return secret == null || secret.isBlank();
    }
}
