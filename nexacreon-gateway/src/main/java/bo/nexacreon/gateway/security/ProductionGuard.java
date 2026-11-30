package bo.nexacreon.gateway.security;

import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import bo.nexacreon.gateway.provider.bank.BankEnvironment;
import bo.nexacreon.gateway.provider.bank.BankProperties;
import bo.nexacreon.gateway.simulator.SimBank;

/**
 * Revisa la configuracion al arrancar y NO deja levantar la pasarela contra el banco real
 * (TEST o PROD) con una configuracion insegura:
 *
 *   - nexacreon.security.secret vacio, de ejemplo o corto: con la clave de desarrollo (que esta en el
 *     codigo) cualquiera podria fabricarse una sesion de administrador y descifrar las credenciales
 *     del banco de los comercios. Se exigen al menos 32 caracteres.
 *   - TEST o PROD sin URL del banco (BANK_BASE_URL): los ambientes no traen URL propia.
 *   - PROD sin HTTPS hacia el banco: las credenciales viajarian en texto plano.
 *   - PROD con las credenciales publicas del simulador o sin credenciales de Nexacreon (en TEST solo se
 *     avisa: un comercio que cobra siempre en su propia cuenta puede no necesitarlas).
 *   - El simulador de cobros activo junto con el banco real: tendria un banco falso con rutas
 *     publicas (/sim/bank) en un despliegue de verdad.
 *
 * Lo que no se puede exigir (porque depende de como el banco autentique su webhook) solo se avisa.
 * En SIMULATOR solo se avisa, para poder probar sin configurar nada.
 */
@Component
public class ProductionGuard {

    private static final Logger log = LoggerFactory.getLogger(ProductionGuard.class);

    static final int MIN_SECRET_LENGTH = 32;
    /** Credenciales publicas del simulador (estan en el repositorio): no sirven con un banco real. */
    private static final String SIMULATOR_ACCOUNT_ID = "nexacreon-sim-account";
    private static final String SIMULATOR_AUTHORIZATION_ID = "nexacreon-sim-secret";
    private static final Set<String> PLACEHOLDERS = Set.of("cambiar", "changeme", "secret", "secreto");

    @Autowired
    public ProductionGuard(SecurityProperties security, BankProperties bank, ObjectProvider<SimBank> simulator) {
        this(security, bank, simulator.getIfAvailable() != null);
    }

    /** Para tests: indica directamente si el simulador de cobros esta activo. */
    ProductionGuard(SecurityProperties security, BankProperties bank, boolean simulatorActive) {
        BankEnvironment env = bank.environment();
        boolean realBank = env.isRealBank();
        if (realBank && simulatorActive) {
            throw new IllegalStateException(
                    "Arranque bloqueado: el simulador de cobros esta activo en ambiente " + env);
        }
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

        String url = bank.resolvedBaseUrl();
        if (realBank && url.isEmpty()) {
            throw new IllegalStateException("Arranque bloqueado: falta BANK_BASE_URL para el ambiente " + env);
        }
        if (realBank && !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
            if (env == BankEnvironment.PROD) {
                throw new IllegalStateException("Arranque bloqueado: la URL del banco en PROD debe ser HTTPS (" + url + ")");
            }
            log.warn("La URL del banco de {} no usa HTTPS ({}): las credenciales viajan sin cifrar. "
                    + "Confirmar con el banco si tiene una URL https y definir BANK_BASE_URL.", env, url);
        }

        if (realBank) {
            String credentialsProblem = null;
            if (!bank.hasCredentials()) {
                credentialsProblem = "faltan las credenciales de Nexacreon en el banco (BANK_ACCOUNT_ID / BANK_AUTHORIZATION_ID)";
            } else if (SIMULATOR_ACCOUNT_ID.equals(bank.accountId()) || SIMULATOR_AUTHORIZATION_ID.equals(bank.authorizationId())) {
                credentialsProblem = "las credenciales del banco son las publicas del simulador";
            }
            if (credentialsProblem != null) {
                if (env == BankEnvironment.PROD) {
                    throw new IllegalStateException("Arranque bloqueado en ambiente PROD: " + credentialsProblem);
                }
                log.warn("Ambiente {}: {}. Solo sirve si todos los comercios cobran en su propia cuenta.", env,
                        credentialsProblem);
            }
        }

        if (realBank && (bank.webhookSecret() == null || bank.webhookSecret().isBlank())) {
            log.warn("BANK_WEBHOOK_SECRET no esta definido: el webhook acepta avisos de cualquiera. No pueden marcar "
                    + "pagos como pagados (siempre se confirma con el banco), pero conviene acordar con el banco como "
                    + "autentica sus avisos (secreto, firma o lista de IPs).");
        }
    }
}
