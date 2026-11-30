package bo.nexacreon.gateway.notify;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.provider.bank.BankEnvironment;
import bo.nexacreon.gateway.provider.bank.BankProperties;

/**
 * Que URL se acepta para los avisos. Como la pasarela hace la peticion desde adentro de la red,
 * una URL maliciosa podria usarla para llegar a servicios internos (SSRF). Por eso:
 *   - solo https (los avisos llevan datos del cobro);
 *   - sin usuario:contrasena en la URL;
 *   - el host no puede ser ni resolver a una direccion interna (localhost, 10.x, 192.168.x,
 *     172.16-31.x, 169.254.x de metadatos de la nube, 100.64.x, fc00::/7...). Se revisa al guardar
 *     y otra vez antes de cada envio, por si el DNS cambio.
 * Con el simulador (BANK_ENVIRONMENT=SIMULATOR) se permiten http y localhost, para probar en la
 * misma maquina.
 */
@Component
public class WebhookUrlPolicy {

    public static final int MAX_LENGTH = 500;

    private final boolean allowLocal;

    @Autowired
    public WebhookUrlPolicy(BankProperties bank) {
        this(bank.environment() == BankEnvironment.SIMULATOR);
    }

    WebhookUrlPolicy(boolean allowLocal) {
        this.allowLocal = allowLocal;
    }

    public boolean allowsLocal() {
        return allowLocal;
    }

    /** Valida y normaliza la URL que carga el comercio. Vacia = sin aviso (null). */
    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String url = raw.trim();
        if (url.length() > MAX_LENGTH) {
            throw invalid("Maximo " + MAX_LENGTH + " caracteres");
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw invalid("No es una direccion valida");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(allowLocal && scheme.equals("http"))) {
            throw invalid(allowLocal ? "Debe empezar con https:// (o http:// en pruebas)" : "Debe empezar con https://");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw invalid("Falta el dominio");
        }
        if (uri.getRawUserInfo() != null) {
            throw invalid("No incluya usuario ni contrasena en la direccion");
        }
        if (uri.getRawFragment() != null) {
            throw invalid("No incluya # en la direccion");
        }
        try {
            checkHost(uri.getHost());
        } catch (BlockedAddressException e) {
            throw invalid(e.getMessage());
        } catch (UnknownHostException e) {
            throw invalid("No se encontro el dominio " + uri.getHost());
        }
        return url;
    }

    /** Antes de cada envio: el host tiene que seguir resolviendo a direcciones publicas. */
    public void checkBeforeSend(URI uri) throws BlockedAddressException, UnknownHostException {
        checkHost(uri.getHost());
    }

    private void checkHost(String host) throws BlockedAddressException, UnknownHostException {
        if (allowLocal) {
            return;
        }
        String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (h.equalsIgnoreCase("localhost") || h.toLowerCase(Locale.ROOT).endsWith(".localhost")) {
            throw new BlockedAddressException("No se permiten direcciones internas");
        }
        for (InetAddress a : InetAddress.getAllByName(h)) {
            if (isInternal(a)) {
                throw new BlockedAddressException("No se permiten direcciones internas (" + a.getHostAddress() + ")");
            }
        }
    }

    static boolean isInternal(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int o0 = b[0] & 0xff;
            int o1 = b[1] & 0xff;
            return o0 == 0                                   // 0.0.0.0/8
                    || (o0 == 100 && o1 >= 64 && o1 <= 127)  // 100.64.0.0/10 (CGNAT)
                    || (o0 == 192 && o1 == 0 && (b[2] & 0xff) == 0) // 192.0.0.0/24
                    || (o0 == 198 && (o1 == 18 || o1 == 19)) // 198.18.0.0/15
                    || o0 >= 240;                            // reservadas y broadcast
        }
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) == 0xfc; // fc00::/7 (direcciones unicas locales)
        }
        return false;
    }

    private static BusinessRuleException invalid(String message) {
        return new BusinessRuleException("webhookUrl", message);
    }

    /** La direccion apunta a la red interna. */
    public static class BlockedAddressException extends Exception {
        public BlockedAddressException(String message) {
            super(message);
        }
    }
}
