package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.TestSocketUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Prueba de punta a punta con un puerto real: el conector de verdad (sin mocks) le habla por HTTP al
 * banco simulado que corre dentro de la misma pasarela, y el simulador avisa su webhook a la misma pasarela.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"nexacreon.admin.username=admin", "nexacreon.admin.password=admin-test-1"})
class SimulatorEndToEndTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final int PORT = TestSocketUtils.findAvailableTcpPort();

    @DynamicPropertySource
    static void puerto(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> PORT);
        registry.add("nexacreon.simulator.webhook-url", () -> "http://localhost:" + PORT + "/webhooks/bank");
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    ObjectMapper json;

    private JsonNode call(HttpMethod method, String path, String token, String body, int expected) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        ResponseEntity<String> res = http.exchange("http://localhost:" + PORT + path, method,
                new HttpEntity<>(body, headers), String.class);
        assertThat(res.getStatusCode().value()).as("%s %s -> %s", method, path, res.getBody()).isEqualTo(expected);
        return res.getBody() == null || res.getBody().isEmpty() ? null : json.readTree(res.getBody());
    }

    /** Crea un comercio y un cobro QR por el panel; devuelve {admin, paymentId, qrId}. */
    private String[] nuevoCobro() throws Exception {
        String admin = call(HttpMethod.POST, "/api/auth/login", null,
                "{\"username\":\"admin\",\"password\":\"admin-test-1\"}", 200).get("token").asText();
        int n = 700 + SEQ.incrementAndGet();
        String merchantId = call(HttpMethod.POST, "/api/admin/merchants", admin, """
                {"profile":{"tradeName":"TIENDA E2E %d","legalName":"TIENDA E2E %d S.R.L.","taxId":"97000%d",
                  "contactName":"ANA PEREZ","email":"e2e%d@tienda.bo","phone":"7200000%d","commissionPercent":1.00,
                  "settlementMode":"COLLECTED"}}
                """.formatted(n, n, n, n, n), 201).get("id").asText();
        JsonNode payment = call(HttpMethod.POST, "/api/panel/payments/qr", admin, """
                {"merchantId":"%s","externalReference":"e2e-%d","amount":25.00,"description":"Pedido"}
                """.formatted(merchantId, n), 201);
        assertThat(payment.get("status").asText()).isEqualTo("PENDING");
        assertThat(payment.get("providerQrId").asText()).isNotEmpty();
        return new String[] {admin, payment.get("id").asText(), payment.get("providerQrId").asText()};
    }

    @Test
    void cobroPagadoEnElSimuladorIntegradoQuedaPagadoTrasConsultarAlBanco() throws Exception {
        String[] c = nuevoCobro();

        // Sin avisar: el cobro sigue pendiente hasta que la pasarela consulta al banco simulado por HTTP.
        call(HttpMethod.POST, "/sim/qr/" + c[2] + "/pay", c[0], "{\"sendWebhook\":false}", 200);
        assertThat(call(HttpMethod.GET, "/api/panel/payments/" + c[1], c[0], null, 200).get("status").asText())
                .isEqualTo("PENDING");

        JsonNode consultado = call(HttpMethod.GET, "/api/panel/payments/" + c[1] + "?refresh=true", c[0], null, 200);
        assertThat(consultado.get("status").asText()).isEqualTo("PAID");
        assertThat(consultado.get("voucherId").asText()).isNotEmpty();
    }

    @Test
    void elAvisoDelSimuladorLlegaPorHttpALaMismaPasarela() throws Exception {
        String[] c = nuevoCobro();

        JsonNode pago = call(HttpMethod.POST, "/sim/qr/" + c[2] + "/pay", c[0], null, 200);
        assertThat(pago.get("webhook").asText()).startsWith("200 ").contains("PAID");

        assertThat(call(HttpMethod.GET, "/api/panel/payments/" + c[1], c[0], null, 200).get("status").asText())
                .isEqualTo("PAID");
    }
}
