package bo.nexacreon.gateway.provider.bnb;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del conector BNB (prefijo nexacreon.bnb).
 *
 * @param environment          SIMULATOR, TEST o PROD
 * @param baseUrl              opcional; si se define, reemplaza la URL del ambiente
 * @param accountId            credencial entregada por el BNB
 * @param authorizationId      credencial entregada por el BNB
 * @param connectTimeout       tiempo maximo para conectar
 * @param readTimeout          tiempo maximo de espera de respuesta
 * @param tokenTtl             cuanto tiempo se reutiliza un token antes de pedir otro
 * @param destinationAccountId cuenta destino en el BNB: "1" o "2" (segun el banco, por moneda)
 * @param defaultExpiresInDays vigencia por defecto del QR, en dias
 * @param webhookSecret        secreto compartido opcional para el webhook
 * @param webhookSecretHeader  cabecera donde llega ese secreto
 */
@ConfigurationProperties(prefix = "nexacreon.bnb")
public record BnbProperties(
        @DefaultValue("SIMULATOR") BnbEnvironment environment,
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

    public String resolvedBaseUrl() {
        if (baseUrl != null && !baseUrl.isBlank()) {
            return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        }
        return environment.defaultBaseUrl();
    }

    public boolean hasCredentials() {
        return accountId != null && !accountId.isBlank()
                && authorizationId != null && !authorizationId.isBlank();
    }
}
