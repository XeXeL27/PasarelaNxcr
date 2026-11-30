package bo.nexacreon.gateway.provider.bank;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;

import bo.nexacreon.gateway.provider.PaymentProvider;
import bo.nexacreon.gateway.provider.ProviderCredentials;
import bo.nexacreon.gateway.provider.ProviderException;
import bo.nexacreon.gateway.provider.ProviderQrState;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeRequest;
import bo.nexacreon.gateway.provider.QrChargeStatus;

/**
 * Conector a la API QR Simple del banco.
 *
 * Flujo del banco:
 *   1. POST auth/token con accountId + authorizationId  -> token (campo "message")
 *   2. POST getQRWithImageAsync con Bearer token         -> id del QR + imagen Base64
 *   3. POST getQRStatusAsync                             -> statusId (1 pendiente, 2 pagado, 3 vencido, 4 error)
 *   4. POST CancelQRByIdAsync                            -> anula el QR
 *   5. El banco llama a nuestro webhook cuando el QR se paga (ver BankWebhookController)
 *
 * Trabaja con varias credenciales a la vez: las de Nexacreon (configuracion) y las de cada
 * comercio que cobra en su propia cuenta. Se guarda un token por cada juego de credenciales.
 *
 * Las respuestas se leen como JSON generico y los nombres de campo se buscan sin
 * distinguir mayusculas, porque el contrato exacto todavia no esta confirmado con
 * documentacion oficial del banco.
 */
public class BankQrProvider implements PaymentProvider {

    public static final String CODE = "QR";

    private static final Logger log = LoggerFactory.getLogger(BankQrProvider.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    /** Error conocido del banco con ciertas glosas; se reintenta con el texto en mayusculas. */
    private static final String GLOSS_ARRAY_BOUNDS_ERROR = "index was outside the bounds of the array";

    private final RestClient http;
    private final BankProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;

    /** Token vigente por juego de credenciales (clave: accountId + authorizationId). */
    private final Map<String, CachedToken> tokens = new ConcurrentHashMap<>();
    private final ReentrantLock tokenLock = new ReentrantLock();

    private record CachedToken(String value, Instant expiresAt) {
    }

    public BankQrProvider(RestClient http, BankProperties props, ObjectMapper mapper, Clock clock) {
        this.http = Objects.requireNonNull(http);
        this.props = Objects.requireNonNull(props);
        this.mapper = Objects.requireNonNull(mapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public String code() {
        return CODE;
    }

    // ------------------------------------------------------------------ operaciones

    @Override
    public QrCharge createQr(ProviderCredentials credentials, QrChargeRequest request) {
        validate(request);
        ProviderCredentials creds = resolve(credentials);

        LocalDate expiresOn = request.expiresOn() != null
                ? request.expiresOn()
                : LocalDate.now(clock).plusDays(props.defaultExpiresInDays());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("currency", request.currency().toUpperCase(Locale.ROOT));
        body.put("gloss", request.gloss());
        body.put("amount", request.amount().setScale(2, RoundingMode.HALF_UP));
        body.put("singleUse", request.singleUse());
        body.put("expirationDate", expiresOn.format(DATE));
        body.put("additionalData", request.additionalData() == null ? "" : request.additionalData());
        body.put("destinationAccountId", normalizeDestinationAccount(creds.destinationAccountId()));

        BankResponse res = authorizedPost(creds, BankPaths.GENERATE_QR, body);

        if (!res.ok() && res.message().toLowerCase(Locale.ROOT).contains(GLOSS_ARRAY_BOUNDS_ERROR)) {
            log.warn("El banco rechazo la glosa ('{}'); reintentando en mayusculas", GLOSS_ARRAY_BOUNDS_ERROR);
            body.put("gloss", request.gloss().toUpperCase(Locale.ROOT));
            body.put("additionalData", String.valueOf(body.get("additionalData")).toUpperCase(Locale.ROOT));
            res = authorizedPost(creds, BankPaths.GENERATE_QR, body);
        }

        res.throwIfFailed("generar QR");

        String qrId = text(res.json(), "id");
        String image = text(res.json(), "qr");
        if (qrId.isEmpty() || image.isEmpty()) {
            throw new ProviderException(CODE, res.status(), "El banco respondio sin id o sin imagen de QR");
        }

        log.info("QR generado en el banco id={} monto={} {} cuenta={}", qrId, body.get("amount"), body.get("currency"),
                creds.accountId());
        return new QrCharge(qrId, image, expiresOn);
    }

    @Override
    public QrChargeStatus getStatus(ProviderCredentials credentials, String providerQrId) {
        BankResponse res = authorizedPost(resolve(credentials), BankPaths.QR_STATUS,
                Map.of("qrId", qrIdValue(providerQrId)));
        res.throwIfFailed("consultar estado del QR " + providerQrId);

        JsonNode json = res.json();
        Integer statusId = integer(json, "statusId", "statusQRCode");
        String id = text(json, "id");

        return new QrChargeStatus(
                id.isEmpty() ? providerQrId : id,
                mapState(statusId),
                statusId,
                emptyToNull(text(json, "voucherId")),
                emptyToNull(text(json, "message")));
    }

    @Override
    public void cancel(ProviderCredentials credentials, String providerQrId) {
        BankResponse res = authorizedPost(resolve(credentials), BankPaths.CANCEL_QR,
                Map.of("qrId", qrIdValue(providerQrId)));
        res.throwIfFailed("anular QR " + providerQrId);
        log.info("QR anulado en el banco id={}", providerQrId);
    }

    /** Traduce el statusId del banco al estado comun de Nexacreon. */
    static ProviderQrState mapState(Integer statusId) {
        if (statusId == null) {
            return ProviderQrState.UNKNOWN;
        }
        return switch (statusId) {
            case 1 -> ProviderQrState.PENDING;
            case 2 -> ProviderQrState.PAID;
            case 3 -> ProviderQrState.EXPIRED;
            case 4 -> ProviderQrState.ERROR;
            default -> ProviderQrState.UNKNOWN;
        };
    }

    // ------------------------------------------------------------------ token

    /** Credenciales de Nexacreon si no se pasan otras. */
    private ProviderCredentials resolve(ProviderCredentials credentials) {
        if (credentials != null) {
            return credentials;
        }
        if (!props.hasCredentials()) {
            throw new ProviderException(CODE, 0,
                    "Faltan credenciales del banco (nexacreon.bank.account-id / nexacreon.bank.authorization-id)");
        }
        return new ProviderCredentials(props.accountId(), props.authorizationId(), props.destinationAccountId());
    }

    /** Devuelve un token valido para esas credenciales, reutilizando el guardado mientras no venza. */
    String token(ProviderCredentials creds, boolean forceRefresh) {
        String key = creds.accountId() + "\u0000" + creds.authorizationId();
        CachedToken cached = tokens.get(key);
        if (!forceRefresh && cached != null && Instant.now(clock).isBefore(cached.expiresAt())) {
            return cached.value();
        }
        tokenLock.lock();
        try {
            // Otro hilo pudo haberlo renovado mientras esperabamos el lock.
            cached = tokens.get(key);
            if (!forceRefresh && cached != null && Instant.now(clock).isBefore(cached.expiresAt())) {
                return cached.value();
            }
            if (creds.accountId() == null || creds.accountId().isBlank()
                    || creds.authorizationId() == null || creds.authorizationId().isBlank()) {
                throw new ProviderException(CODE, 0, "Credenciales del banco incompletas");
            }

            BankResponse res = post(BankPaths.AUTH_TOKEN, null, Map.of(
                    "accountId", creds.accountId(),
                    "authorizationId", creds.authorizationId()));
            res.throwIfFailed("obtener token (cuenta " + creds.accountId() + ")");

            String token = text(res.json(), "message");
            if (token.isEmpty()) {
                throw new ProviderException(CODE, res.status(), "El banco devolvio un token vacio");
            }

            Instant expiresAt = Instant.now(clock).plus(props.tokenTtl());
            tokens.put(key, new CachedToken(token, expiresAt));
            log.debug("Token del banco renovado para cuenta {}, vence {}", creds.accountId(), expiresAt);
            return token;
        } finally {
            tokenLock.unlock();
        }
    }

    // ------------------------------------------------------------------ HTTP

    /** POST autenticado; si el banco responde 401, renueva el token y reintenta una vez. */
    private BankResponse authorizedPost(ProviderCredentials creds, String path, Object body) {
        BankResponse res = post(path, token(creds, false), body);
        if (res.status() == 401) {
            log.info("El banco respondio 401 en {}; renovando token y reintentando", path);
            res = post(path, token(creds, true), body);
        }
        return res;
    }

    private BankResponse post(String path, String bearerToken, Object body) {
        try {
            return http.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .headers(h -> {
                        if (bearerToken != null) {
                            h.setBearerAuth(bearerToken);
                        }
                    })
                    .body(body)
                    .exchange((req, resp) -> {
                        String raw = new String(resp.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                        return new BankResponse(resp.getStatusCode().value(), parse(raw), raw);
                    });
        } catch (ResourceAccessException e) {
            throw new ProviderException(CODE, "No se pudo conectar con el banco (" + path + "): " + e.getMessage(), e);
        }
    }

    private JsonNode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return NullNode.getInstance();
        }
        try {
            return mapper.readTree(raw);
        } catch (Exception e) {
            return NullNode.getInstance();
        }
    }

    /** Respuesta cruda del banco. */
    record BankResponse(int status, JsonNode json, String rawBody) {

        boolean ok() {
            return status >= 200 && status < 300 && bool(json, "success");
        }

        String message() {
            String m = text(json, "message");
            if (!m.isEmpty()) {
                return m;
            }
            return rawBody == null ? "" : rawBody.trim();
        }

        void throwIfFailed(String operation) {
            if (!ok()) {
                String m = message().isEmpty() ? "respuesta vacia del banco" : message();
                throw new ProviderException(CODE, status, "Error del banco al " + operation + " (HTTP " + status + "): " + m);
            }
        }
    }

    // ------------------------------------------------------------------ utilidades

    private static void validate(QrChargeRequest r) {
        if (r.amount() == null || r.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("El monto debe ser mayor a cero");
        }
        if (r.currency() == null || !(r.currency().equalsIgnoreCase("BOB") || r.currency().equalsIgnoreCase("USD"))) {
            throw new IllegalArgumentException("Moneda no soportada por el banco: " + r.currency());
        }
        if (r.gloss() == null || r.gloss().isBlank()) {
            throw new IllegalArgumentException("La glosa es obligatoria");
        }
    }

    private static String normalizeDestinationAccount(String value) {
        return "2".equals(value) ? "2" : "1";
    }

    /** El banco usa ids numericos; se envian como numero si lo son. */
    private static Object qrIdValue(String qrId) {
        if (qrId != null && qrId.matches("\\d{1,18}")) {
            return Long.parseLong(qrId);
        }
        return qrId;
    }

    private static JsonNode field(JsonNode node, String name) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode direct = node.get(name);
        if (direct != null) {
            return direct;
        }
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String n = names.next();
            if (n.equalsIgnoreCase(name)) {
                return node.get(n);
            }
        }
        return null;
    }

    static String text(JsonNode node, String name) {
        JsonNode f = field(node, name);
        return f == null || f.isNull() ? "" : f.asText("");
    }

    private static boolean bool(JsonNode node, String name) {
        JsonNode f = field(node, name);
        return f != null && (f.asBoolean(false) || "true".equalsIgnoreCase(f.asText()));
    }

    private static Integer integer(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode f = field(node, name);
            if (f != null && !f.isNull() && f.asText().matches("-?\\d+")) {
                return Integer.parseInt(f.asText());
            }
        }
        return null;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
