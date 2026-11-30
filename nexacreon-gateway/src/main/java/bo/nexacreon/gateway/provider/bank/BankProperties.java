package bo.nexacreon.gateway.provider.bank;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del conector del banco (prefijo nexacreon.bank).
 *
 * @param environment          SIMULATOR, TEST o PROD; es obligatorio (variable BANK_ENVIRONMENT)
 * @param baseUrl              URL del banco; obligatoria con TEST o PROD. Con SIMULATOR se deja vacia
 *                             (el conector usa el simulador integrado)
 * @param accountId            credencial entregada por el banco
 * @param authorizationId      credencial entregada por el banco
 * @param connectTimeout       tiempo maximo para conectar
 * @param readTimeout          tiempo maximo de espera de respuesta
 * @param tokenTtl             cuanto tiempo se reutiliza un token antes de pedir otro
 * @param destinationAccountId cuenta destino en el banco: "1" o "2" (segun el banco, por moneda)
 * @param defaultExpiresInDays vigencia por defecto del QR, en dias
 * @param webhookSecret        secreto compartido opcional para el webhook
 * @param webhookSecretHeader  cabecera donde llega ese secreto
 */
@ConfigurationProperties(prefix = "nexacreon.bank")
public record BankProperties(
        BankEnvironment environment,
        String baseUrl,
        String accountId,
        String authorizationId,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("30s") Duration readTimeout,
        @DefaultValue("45m") Duration tokenTtl,
        @DefaultValue("1") String destinationAccountId,
        @DefaultValue("1") int defaultExpiresInDays,
        String webhookSecret,
        @DefaultValue("X-Nexacreon-Webhook-Secret") String webhookSecretHeader) {

    public BankProperties {
        if (environment == null) {
            throw new IllegalStateException("Falta BANK_ENVIRONMENT: use SIMULATOR, TEST o PROD");
        }
    }

    /** La URL configurada sin barra final; vacia si no hay (los ambientes no traen URL propia). */
    public String resolvedBaseUrl() {
        if (baseUrl != null && !baseUrl.isBlank()) {
            String url = baseUrl.trim();
            return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        }
        return "";
    }

    public boolean hasCredentials() {
        return accountId != null && !accountId.isBlank()
                && authorizationId != null && !authorizationId.isBlank();
    }
}
