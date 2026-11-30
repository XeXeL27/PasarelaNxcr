package bo.nexacreon.gateway.simulator;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuracion del simulador de cobros (prefijo nexacreon.simulator). Solo existe con el
 * simulador activo.
 *
 * @param accountId           credencial que el simulador acepta
 * @param authorizationId     credencial que el simulador acepta
 * @param tokenTtl            vigencia de los tokens emitidos
 * @param webhookUrl          URL a la que se notifica cada pago (vacio = no notificar)
 * @param webhookSecret       secreto que se envia en la cabecera del webhook (opcional)
 * @param webhookSecretHeader nombre de esa cabecera
 * @param ids                 como se generan los numeros de QR y de comprobante
 * @param acceptAnyCredentials true: acepta cualquier accountId/authorizationId no vacios, para
 *                            probar comercios con credenciales propias (modo directo)
 */
@ConditionalOnSimulator
@ConfigurationProperties(prefix = "nexacreon.simulator")
public record SimProperties(
        @DefaultValue("nexacreon-sim-account") String accountId,
        @DefaultValue("nexacreon-sim-secret") String authorizationId,
        @DefaultValue("60m") Duration tokenTtl,
        String webhookUrl,
        String webhookSecret,
        @DefaultValue("X-Nexacreon-Webhook-Secret") String webhookSecretHeader,
        @DefaultValue Ids ids,
        @DefaultValue("true") boolean acceptAnyCredentials) {

    /** RANDOM: numero al azar dentro del rango. SEQUENTIAL: empieza en el minimo y suma 1. */
    public enum IdMode { RANDOM, SEQUENTIAL }

    /**
     * Numeros que entrega el banco simulado.
     *
     * @param mode       RANDOM o SEQUENTIAL
     * @param qrMin      minimo para el id del QR
     * @param qrMax      maximo para el id del QR
     * @param voucherMin minimo para el numero de comprobante
     * @param voucherMax maximo para el numero de comprobante
     */
    public record Ids(
            @DefaultValue("RANDOM") IdMode mode,
            @DefaultValue("100000000") long qrMin,
            @DefaultValue("999999999") long qrMax,
            @DefaultValue("1000000000") long voucherMin,
            @DefaultValue("9999999999") long voucherMax) {

        public Ids {
            if (qrMin < 1 || qrMax < qrMin) {
                throw new IllegalArgumentException("nexacreon.simulator.ids: rango de QR invalido " + qrMin + ".." + qrMax);
            }
            if (voucherMin < 1 || voucherMax < voucherMin) {
                throw new IllegalArgumentException(
                        "nexacreon.simulator.ids: rango de comprobante invalido " + voucherMin + ".." + voucherMax);
            }
        }
    }
}
