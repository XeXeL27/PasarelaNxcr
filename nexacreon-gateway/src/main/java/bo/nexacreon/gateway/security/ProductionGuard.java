package bo.nexacreon.gateway.security;

import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import bo.nexacreon.gateway.provider.bnb.BnbEnvironment;
import bo.nexacreon.gateway.provider.bnb.BnbProperties;

/**
 * Revisa la configuracion al arrancar y NO deja levantar la pasarela contra el banco real
 * (TEST o PROD) con una configuracion insegura:
 *
 *   - nexacreon.security.secret vacio, de ejemplo o corto: con la clave de desarrollo (que esta en el
 *     codigo) cualquiera podria fabricarse una sesion de administrador y descifrar las credenciales
 *     BNB de los comercios. Se exigen al menos 32 caracteres.
 *   - PROD sin HTTPS hacia el banco: las credenciales viajarian en texto plano.
 *
 * Lo que no se puede exigir (porque depende de como el BNB autentique su webhook) solo se avisa.
 * En SIMULATOR solo se avisa, para poder probar sin configurar nada.
 */
@Component
public class ProductionGuard {

    private static final Logger log = LoggerFactory.getLogger(ProductionGuard.class);

    static final int MIN_SECRET_LENGTH = 32;
    private static final Set<String> PLACEHOLDERS = Set.of("cambiar", "changeme", "secret", "secreto");

    public ProductionGuard(SecurityProperties security, BnbProperties bnb) {
        BnbEnvironment env = bnb.environment();
        boolean realBank = env != BnbEnvironment.SIMULATOR;
        String secret = security.secret() == null ? "" : security.secret().trim();

        String secretProblem = null;
        if (secret.isEmpty()) {
            secretProblem = "no esta definido (NEXACREON_SECRET)";
        } else if (PLACEHOLDERS.contains(secret.toLowerCase(Locale.ROOT))) {
            secretProblem = "tiene el valor de ejemplo";
        } else if (secret.length() < MIN_SECRET_LENGTH) {
            secretProblem = "es demasiado corto (minimo " + MIN_SECRET_LENGTH + " caracteres)";
        }
        if (secretProblem != null) {
            String msg = "nexacreon.security.secret " + secretProblem
                    + ". Generar uno con: python3 -c 'import secrets;print(secrets.token_urlsafe(48))'";
            if (realBank) {
                throw new IllegalStateException("Arranque bloqueado en ambiente " + env + ": " + msg);
            }
            log.warn("{} (se tolera solo con el simulador)", msg);
        }

        String url = bnb.resolvedBaseUrl();
        if (realBank && !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
            if (env == BnbEnvironment.PROD) {
                throw new IllegalStateException("Arranque bloqueado: la URL del BNB en PROD debe ser HTTPS (" + url + ")");
            }
            log.warn("La URL del BNB de {} no usa HTTPS ({}): las credenciales viajan sin cifrar. "
                    + "Confirmar con el banco si tiene una URL https y definir BNB_BASE_URL.", env, url);
        }

        if (realBank && (bnb.webhookSecret() == null || bnb.webhookSecret().isBlank())) {
            log.warn("BNB_WEBHOOK_SECRET no esta definido: el webhook acepta avisos de cualquiera. No pueden marcar "
                    + "pagos como pagados (siempre se confirma con el banco), pero conviene acordar con el BNB como "
                    + "autentica sus avisos (secreto, firma o lista de IPs).");
        }
    }
}
