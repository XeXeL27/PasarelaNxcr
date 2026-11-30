package bo.nexacreon.gateway.notify;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Firma de los avisos. El comercio la verifica con su secreto:
 *
 *   firma = "v1=" + hex( HMAC-SHA256( secreto, timestamp + "." + cuerpo ) )
 *
 * timestamp va en la cabecera X-Nexacreon-Timestamp (segundos Unix) y la firma en
 * X-Nexacreon-Signature. Incluir el timestamp en la firma permite rechazar avisos viejos
 * reenviados por un tercero (se recomienda aceptar solo los de los ultimos 5 minutos).
 */
public final class WebhookSigner {

    public static final String SECRET_PREFIX = "whsec_";
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private WebhookSigner() {
    }

    public static String newSecret() {
        StringBuilder sb = new StringBuilder(SECRET_PREFIX);
        for (int i = 0; i < 40; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    public static String sign(String secret, long timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] sig = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return "v1=" + HexFormat.of().formatHex(sig);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
