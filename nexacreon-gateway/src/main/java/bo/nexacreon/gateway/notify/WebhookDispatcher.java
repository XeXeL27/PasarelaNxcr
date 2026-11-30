package bo.nexacreon.gateway.notify;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.merchant.MerchantService;

/**
 * Envia los avisos pendientes. Cada aviso va firmado (ver WebhookSigner) con estas cabeceras:
 *   X-Nexacreon-Event, X-Nexacreon-Delivery (id del aviso, para descartar repetidos),
 *   X-Nexacreon-Timestamp, X-Nexacreon-Signature.
 * Respuesta 2xx = entregado. Cualquier otra cosa se reintenta con esperas crecientes
 * (30 s, 2 min, 10 min, 30 min, 1 h, 3 h, 6 h, 12 h); despues del ultimo queda FAILED y se
 * puede reintentar a mano desde el panel. No sigue redirecciones.
 *
 * La peticion HTTP se hace fuera de cualquier transaccion: un comercio lento no bloquea la base.
 */
@Service
public class WebhookDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WebhookDispatcher.class);

    static final List<Duration> BACKOFF = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(10),
            Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(3), Duration.ofHours(6), Duration.ofHours(12));
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String USER_AGENT = "Nexacreon-Webhooks/1.0";

    private final WebhookDeliveryRepository deliveries;
    private final MerchantRepository merchants;
    private final MerchantService merchantService;
    private final WebhookUrlPolicy urlPolicy;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final HttpClient http;

    public WebhookDispatcher(WebhookDeliveryRepository deliveries, MerchantRepository merchants,
                             MerchantService merchantService, WebhookUrlPolicy urlPolicy, TransactionTemplate tx,
                             Clock clock) {
        this.deliveries = deliveries;
        this.merchants = merchants;
        this.merchantService = merchantService;
        this.urlPolicy = urlPolicy;
        this.tx = tx;
        this.clock = clock;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** Cada 5 segundos envia lo que toca. Solo corre con nexacreon.jobs.enabled=true. */
    @Scheduled(fixedDelayString = "${nexacreon.webhooks.poll-ms:5000}", initialDelayString = "${nexacreon.webhooks.poll-ms:5000}")
    public void dispatchDue() {
        List<UUID> due = tx.execute(s -> deliveries
                .findTop25ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(WebhookStatus.PENDING, Instant.now(clock))
                .stream().map(WebhookDelivery::getId).toList());
        if (due != null) {
            due.forEach(this::deliver);
        }
    }

    /** Intenta enviar un aviso ahora y guarda el resultado. */
    public WebhookDelivery deliver(UUID id) {
        Attempt a = tx.execute(s -> {
            WebhookDelivery d = deliveries.findById(id).orElse(null);
            if (d == null || d.getStatus() != WebhookStatus.PENDING) {
                return null;
            }
            Merchant m = merchants.findById(d.getMerchantId()).orElse(null);
            String url = m == null ? null : m.getWebhookUrl();
            String secret = m == null ? null : merchantService.webhookSecretFor(m);
            return new Attempt(d.getId(), d.getEvent(), d.getPayload(), url, secret);
        });
        if (a == null) {
            return deliveries.findById(id).orElse(null);
        }
        Result r = send(a);
        return tx.execute(s -> {
            WebhookDelivery d = deliveries.findById(id).orElseThrow();
            Instant now = Instant.now(clock);
            if (r.ok()) {
                d.delivered(r.status(), now);
                log.info("Aviso {} {} entregado a {} (HTTP {})", d.getEvent(), d.getId(), d.getMerchantId(), r.status());
            } else {
                Instant next = r.retry() && d.getAttempts() < BACKOFF.size() ? now.plus(BACKOFF.get(d.getAttempts())) : null;
                d.failed(r.status(), r.error(), now, next);
                log.warn("Aviso {} {} a {} fallo (intento {}): {}{}", d.getEvent(), d.getId(), d.getMerchantId(),
                        d.getAttempts(), r.error(), next == null ? " - sin mas reintentos" : " - reintento " + next);
            }
            return d;
        });
    }

    private record Attempt(UUID id, String event, String payload, String url, String secret) {
    }

    private record Result(boolean ok, Integer status, String error, boolean retry) {
        static Result ok(int status) {
            return new Result(true, status, null, false);
        }

        static Result fail(Integer status, String error) {
            return new Result(false, status, error, true);
        }

        static Result giveUp(String error) {
            return new Result(false, null, error, false);
        }
    }

    private Result send(Attempt a) {
        if (a.url() == null) {
            return Result.giveUp("El comercio ya no tiene direccion de aviso");
        }
        if (a.secret() == null) {
            return Result.giveUp("El comercio no tiene secreto de firma");
        }
        URI uri;
        try {
            uri = URI.create(a.url());
            urlPolicy.checkBeforeSend(uri);
        } catch (WebhookUrlPolicy.BlockedAddressException e) {
            return Result.giveUp(e.getMessage());
        } catch (UnknownHostException e) {
            return Result.fail(null, "No se encontro el dominio " + e.getMessage());
        } catch (IllegalArgumentException e) {
            return Result.giveUp("Direccion invalida");
        }
        long timestamp = Instant.now(clock).getEpochSecond();
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", USER_AGENT)
                .header("X-Nexacreon-Event", a.event())
                .header("X-Nexacreon-Delivery", a.id().toString())
                .header("X-Nexacreon-Timestamp", String.valueOf(timestamp))
                .header("X-Nexacreon-Signature", WebhookSigner.sign(a.secret(), timestamp, a.payload()))
                .POST(HttpRequest.BodyPublishers.ofString(a.payload(), StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            String snippet;
            try (InputStream in = res.body()) {
                snippet = new String(in.readNBytes(200), StandardCharsets.UTF_8).replaceAll("\\s+", " ").trim();
            }
            int code = res.statusCode();
            if (code >= 200 && code < 300) {
                return Result.ok(code);
            }
            return Result.fail(code, "HTTP " + code + (snippet.isEmpty() ? "" : ": " + snippet));
        } catch (java.net.http.HttpTimeoutException e) {
            return Result.fail(null, "Sin respuesta en " + TIMEOUT.toSeconds() + " s");
        } catch (IOException e) {
            return Result.fail(null, "No se pudo conectar: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.fail(null, "Envio interrumpido");
        }
    }
}
