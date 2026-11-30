package bo.nexacreon.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import bo.nexacreon.gateway.bootstrap.StartupInitializer;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.notify.WebhookDispatcher;
import bo.nexacreon.gateway.notify.WebhookSigner;
import bo.nexacreon.gateway.payment.PaymentExpiryJob;
import bo.nexacreon.gateway.provider.ProviderQrState;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeStatus;
import bo.nexacreon.gateway.provider.bank.BankQrProvider;

/** Duracion de los QR, vencimiento automatico y avisos firmados al sistema del comercio. */
@SpringBootTest(properties = {"nexacreon.admin.username=admin", "nexacreon.admin.password=admin-test-1"})
@AutoConfigureMockMvc
class IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger(500);

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    WebhookDispatcher dispatcher;

    @Autowired
    PaymentExpiryJob expiryJob;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StartupInitializer initializer;

    @Autowired
    MerchantService merchants;

    @Value("${server.port}")
    int serverPort;

    @MockitoBean
    BankQrProvider bank;

    String admin;

    /** Hace de sistema del comercio: guarda lo que recibe y responde con el codigo indicado. */
    HttpServer receiver;
    final List<Map<String, String>> received = new CopyOnWriteArrayList<>();
    volatile int replyStatus = 200;

    @BeforeEach
    void setUp() throws Exception {
        when(bank.code()).thenReturn(BankQrProvider.CODE);
        admin = login();
        receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/hook", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(Map.of(
                    "body", body,
                    "event", String.valueOf(ex.getRequestHeaders().getFirst("X-Nexacreon-Event")),
                    "timestamp", String.valueOf(ex.getRequestHeaders().getFirst("X-Nexacreon-Timestamp")),
                    "signature", String.valueOf(ex.getRequestHeaders().getFirst("X-Nexacreon-Signature")),
                    "delivery", String.valueOf(ex.getRequestHeaders().getFirst("X-Nexacreon-Delivery"))));
            ex.sendResponseHeaders(replyStatus, -1);
            ex.close();
        });
        receiver.start();
    }

    @AfterEach
    void tearDown() {
        receiver.stop(0);
    }

    // ------------------------------------------------------------------ utilidades

    private String login() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin-test-1\"}")).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder b, String body, int expected) throws Exception {
        var req = b.header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            req.content(body);
        }
        var res = mvc.perform(req).andReturn().getResponse();
        assertThat(res.getStatus()).as("respuesta: %s", res.getContentAsString()).isEqualTo(expected);
        return res.getContentAsString().isEmpty() ? null : json.readTree(res.getContentAsString());
    }

    private String hookUrl() {
        return "http://127.0.0.1:" + receiver.getAddress().getPort() + "/hook";
    }

    /** Comercio con QR de qrMinutes y, si withHook, avisos al receptor. Devuelve {id, secret}. */
    private String[] merchant(int qrMinutes, boolean withHook) throws Exception {
        int n = SEQ.incrementAndGet();
        JsonNode m = call(post("/api/admin/merchants"), """
                {"profile":{"tradeName":"TIENDA INT %d","legalName":"TIENDA INT %d","taxId":"88000%d","contactName":"ANA PEREZ",
                  "email":"int%d@tienda.bo","phone":"7100000%d","commissionPercent":1.00,"settlementMode":"COLLECTED",
                  "qrLifetimeMinutes":%d}}
                """.formatted(n, n, n, n, n, qrMinutes), 201);
        String id = m.get("id").asText();
        assertThat(m.get("qrLifetimeMinutes").asInt()).isEqualTo(qrMinutes);
        if (!withHook) {
            return new String[] {id, null};
        }
        JsonNode r = call(put("/api/admin/merchants/" + id + "/integration"),
                "{\"qrLifetimeMinutes\":%d,\"webhookUrl\":\"%s\"}".formatted(qrMinutes, hookUrl()), 200);
        String secret = r.get("webhookSecret").get("secret").asText();
        assertThat(secret).startsWith("whsec_");
        assertThat(r.get("merchant").get("webhook").get("secretConfigured").asBoolean()).isTrue();
        return new String[] {id, secret};
    }

    private JsonNode createPayment(String merchantId, String qrId, String extra) throws Exception {
        when(bank.createQr(any(), any())).thenReturn(new QrCharge(qrId, "PNG", LocalDate.now().plusDays(1)));
        return call(post("/api/panel/payments/qr"), """
                {"merchantId":"%s","externalReference":"ref-%s","amount":80.00,"description":"Pedido"%s}
                """.formatted(merchantId, qrId, extra), 201);
    }

    // ------------------------------------------------------------------ duracion del QR

    @Test
    void elQrDuraLoConfiguradoParaElComercioYNuncaMasDeUnDia() throws Exception {
        String id = merchant(30, false)[0];
        Instant before = Instant.now();
        JsonNode p = createPayment(id, "INT-QR-1", "");
        Instant expiresAt = Instant.parse(p.get("expiresAt").asText());
        assertThat(Duration.between(before, expiresAt).toMinutes()).isBetween(29L, 30L);

        // Pedido por la API: se respeta si es menor a un dia
        JsonNode q = createPayment(id, "INT-QR-2", ",\"expiresInMinutes\":10");
        assertThat(Duration.between(before, Instant.parse(q.get("expiresAt").asText())).toMinutes()).isBetween(9L, 10L);

        // Mas de un dia: se rechaza
        call(post("/api/panel/payments/qr"), """
                {"merchantId":"%s","externalReference":"ref-largo","amount":80.00,"description":"Pedido","expiresInMinutes":2000}
                """.formatted(id), 400);
        JsonNode err = call(put("/api/admin/merchants/" + id + "/integration"), "{\"qrLifetimeMinutes\":1441}", 400);
        assertThat(err.get("fields").has("qrLifetimeMinutes")).isTrue();
        call(put("/api/admin/merchants/" + id + "/integration"), "{\"qrLifetimeMinutes\":3}", 400);
    }

    @Test
    void alVencerElQrSeAnulaEnElBancoYSeAvisa() throws Exception {
        String[] m = merchant(15, true);
        JsonNode p = createPayment(m[0], "INT-EXP-1", "");
        String paymentId = p.get("id").asText();
        jdbc.update("update payments set expires_at = ? where id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(5)),
                java.util.UUID.fromString(paymentId));
        when(bank.getStatus(any(), eq("INT-EXP-1"))).thenReturn(new QrChargeStatus("INT-EXP-1", ProviderQrState.PENDING, 1, null, null));

        expiryJob.run();

        verify(bank).cancel(any(), eq("INT-EXP-1"));
        JsonNode after = call(get("/api/panel/payments/" + paymentId), null, 200);
        assertThat(after.get("status").asText()).isEqualTo("EXPIRED");

        dispatcher.dispatchDue();
        assertThat(received).hasSize(1);
        assertThat(received.get(0).get("event")).isEqualTo("payment.expired");
    }

    @Test
    void siSePagoJustoAntesDeVencerQuedaPagadoYNoSeAnula() throws Exception {
        String id = merchant(15, false)[0];
        JsonNode p = createPayment(id, "INT-EXP-2", "");
        jdbc.update("update payments set expires_at = ? where id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(5)),
                java.util.UUID.fromString(p.get("id").asText()));
        when(bank.getStatus(any(), eq("INT-EXP-2"))).thenReturn(new QrChargeStatus("INT-EXP-2", ProviderQrState.PAID, 2, "V-9", null));

        expiryJob.run();

        verify(bank, never()).cancel(any(), eq("INT-EXP-2"));
        assertThat(call(get("/api/panel/payments/" + p.get("id").asText()), null, 200).get("status").asText()).isEqualTo("PAID");
    }

    // ------------------------------------------------------------------ avisos

    @Test
    void alPagarseLlegaUnAvisoFirmadoConElSecretoDelComercio() throws Exception {
        String[] m = merchant(60, true);
        JsonNode p = createPayment(m[0], "INT-PAY-1", "");
        when(bank.getStatus(any(), eq("INT-PAY-1"))).thenReturn(new QrChargeStatus("INT-PAY-1", ProviderQrState.PAID, 2, "V-1", null));
        mvc.perform(post("/webhooks/bank").contentType(MediaType.APPLICATION_JSON).content("{\"QRId\":\"INT-PAY-1\"}"));

        dispatcher.dispatchDue();

        assertThat(received).hasSize(1);
        Map<String, String> hook = received.get(0);
        assertThat(hook.get("event")).isEqualTo("payment.paid");
        // El comercio verifica la firma con su secreto
        String expected = WebhookSigner.sign(m[1], Long.parseLong(hook.get("timestamp")), hook.get("body"));
        assertThat(hook.get("signature")).isEqualTo(expected);
        JsonNode body = json.readTree(hook.get("body"));
        assertThat(body.get("event").asText()).isEqualTo("payment.paid");
        assertThat(body.get("id").asText()).isEqualTo(hook.get("delivery"));
        assertThat(body.get("data").get("id").asText()).isEqualTo(p.get("id").asText());
        assertThat(body.get("data").get("status").asText()).isEqualTo("PAID");
        assertThat(body.get("data").get("voucherId").asText()).isEqualTo("V-1");
        assertThat(body.get("data").has("qrImageBase64") && !body.get("data").get("qrImageBase64").isNull()).isFalse();

        JsonNode list = call(get("/api/admin/merchants/" + m[0] + "/webhook-deliveries"), null, 200);
        assertThat(list.get(0).get("status").asText()).isEqualTo("DELIVERED");
        assertThat(list.get(0).get("lastStatusCode").asInt()).isEqualTo(200);
    }

    @Test
    void siElComercioFallaSeReintentaMasTardeYSePuedeReintentarAMano() throws Exception {
        String[] m = merchant(60, true);
        replyStatus = 500;
        JsonNode d = call(post("/api/admin/merchants/" + m[0] + "/webhook-test"), null, 200);
        assertThat(d.get("status").asText()).isEqualTo("PENDING");
        assertThat(d.get("attempts").asInt()).isEqualTo(1);
        assertThat(d.get("lastStatusCode").asInt()).isEqualTo(500);
        Instant next = Instant.parse(d.get("nextAttemptAt").asText());
        assertThat(Duration.between(Instant.now(), next).toSeconds()).isBetween(20L, 31L);

        // No toca todavia: el despachador no lo reenvia
        dispatcher.dispatchDue();
        assertThat(received).hasSize(1);

        replyStatus = 204;
        JsonNode retried = call(post("/api/admin/merchants/" + m[0] + "/webhook-deliveries/" + d.get("id").asText() + "/retry"), null, 200);
        assertThat(retried.get("status").asText()).isEqualTo("DELIVERED");
        assertThat(received).hasSize(2);
        assertThat(received.get(1).get("event")).isEqualTo("test.ping");
        // El reintento manda exactamente el mismo aviso (mismo id) para que el comercio descarte repetidos
        assertThat(received.get(1).get("delivery")).isEqualTo(received.get(0).get("delivery"));
    }

    @Test
    void sinDireccionNoSeEncolanAvisos() throws Exception {
        String id = merchant(60, false)[0];
        JsonNode p = createPayment(id, "INT-NOHOOK", "");
        when(bank.getStatus(any(), eq("INT-NOHOOK"))).thenReturn(new QrChargeStatus("INT-NOHOOK", ProviderQrState.PAID, 2, "V", null));
        mvc.perform(post("/webhooks/bank").contentType(MediaType.APPLICATION_JSON).content("{\"QRId\":\"INT-NOHOOK\"}"));
        assertThat(call(get("/api/admin/merchants/" + id + "/webhook-deliveries"), null, 200)).isEmpty();
        assertThat(p.get("status").asText()).isEqualTo("PENDING");
    }

    @Test
    void unComercioSoloVeYConfiguraSuPropiaIntegracion() throws Exception {
        String[] a = merchant(60, true);
        String[] b = merchant(60, false);
        String user = "integra" + SEQ.incrementAndGet();
        call(post("/api/admin/merchants/" + b[0] + "/users"),
                "{\"username\":\"" + user + "\",\"fullName\":\"LUIS ROJAS\",\"password\":\"clave-integra-1\"}", 201);
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + user + "\",\"password\":\"clave-integra-1\"}")).andReturn().getResponse().getContentAsString();
        String token = json.readTree(body).get("token").asText();

        // Configura la suya
        var res = mvc.perform(put("/api/panel/merchant/integration").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"qrLifetimeMinutes\":45,\"webhookUrl\":\"" + hookUrl() + "\"}"))
                .andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(json.readTree(res.getContentAsString()).get("merchant").get("id").asText()).isEqualTo(b[0]);

        // No puede reintentar un aviso de otro comercio
        JsonNode other = call(post("/api/admin/merchants/" + a[0] + "/webhook-test"), null, 200);
        var forbidden = mvc.perform(post("/api/panel/merchant/webhook-deliveries/" + other.get("id").asText() + "/retry")
                .header("Authorization", "Bearer " + token)).andReturn().getResponse();
        assertThat(forbidden.getStatus()).isEqualTo(404);
        // Ni tocar la integracion de otro por la ruta de administrador
        var denied = mvc.perform(put("/api/admin/merchants/" + a[0] + "/integration").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"qrLifetimeMinutes\":45}")).andReturn().getResponse();
        assertThat(denied.getStatus()).isEqualTo(403);
    }

    @Test
    void secretoNuevoInvalidaElAnterior() throws Exception {
        String[] m = merchant(60, true);
        JsonNode s = call(post("/api/admin/merchants/" + m[0] + "/webhook-secret"), null, 200);
        String nuevo = s.get("secret").asText();
        assertThat(nuevo).isNotEqualTo(m[1]);
        call(post("/api/admin/merchants/" + m[0] + "/webhook-test"), null, 200);
        Map<String, String> hook = received.get(received.size() - 1);
        long ts = Long.parseLong(hook.get("timestamp"));
        assertThat(hook.get("signature")).isEqualTo(WebhookSigner.sign(nuevo, ts, hook.get("body")))
                .isNotEqualTo(WebhookSigner.sign(m[1], ts, hook.get("body")));
    }

    // ------------------------------------------------------------------ simulador integrado

    @Test
    void laTiendaDePruebaAvisaAlReceptorDeEstaMismaPasarela() {
        jdbc.update("delete from merchants where id = ?", "tienda-2");
        merchants.ensureDemoDirectMerchant("http://localhost:9999");

        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, "tienda-2"))
                .isEqualTo("http://localhost:9999/sim/merchant-hooks/tienda-2");
    }

    @Test
    void alCorregirElAvisoSeRespetaLaRutaBaseYNoSeTocaLoQueNoEsDelSimulador() throws Exception {
        String conRuta = merchant(30, false)[0];
        String ajeno = merchant(30, false)[0];
        call(put("/api/admin/merchants/" + conRuta + "/integration"),
                "{\"qrLifetimeMinutes\":30,\"webhookUrl\":\"http://localhost:9/otra/sim/merchant-hooks/tienda-y\"}", 200);
        call(put("/api/admin/merchants/" + ajeno + "/integration"),
                "{\"qrLifetimeMinutes\":30,\"webhookUrl\":\"http://localhost:9/sim/otra-cosa/tienda-z\"}", 200);

        merchants.repointLocalSimulatorHooks("http://localhost:8080/app");

        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, conRuta))
                .isEqualTo("http://localhost:8080/app/sim/merchant-hooks/tienda-y");
        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, ajeno))
                .isEqualTo("http://localhost:9/sim/otra-cosa/tienda-z");
    }

    @Test
    void alArrancarConOtroPuertoSeCorrigeElAvisoDeLasTiendasDePrueba() throws Exception {
        String viejo = merchant(30, false)[0];
        String otraTienda = merchant(30, true)[0];
        call(put("/api/admin/merchants/" + viejo + "/integration"),
                "{\"qrLifetimeMinutes\":30,\"webhookUrl\":\"http://localhost:9/sim/merchant-hooks/tienda-x\"}", 200);

        initializer.run(new DefaultApplicationArguments());

        String base = "http://localhost:" + serverPort + "/sim/merchant-hooks/";
        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, viejo))
                .isEqualTo(base + "tienda-x");
        // Un aviso a otro servidor no se toca
        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, otraTienda))
                .isEqualTo(hookUrl());
        // Repetir no cambia nada
        initializer.run(new DefaultApplicationArguments());
        assertThat(jdbc.queryForObject("select webhook_url from merchants where id = ?", String.class, viejo))
                .isEqualTo(base + "tienda-x");
    }
}
