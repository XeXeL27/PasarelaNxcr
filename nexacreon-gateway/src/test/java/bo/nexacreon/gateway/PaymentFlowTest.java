package bo.nexacreon.gateway;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.provider.ProviderQrState;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeStatus;
import bo.nexacreon.gateway.provider.bank.BankQrProvider;

/** Flujo completo del gateway con el banco reemplazado por un mock. */
@SpringBootTest(properties = "nexacreon.bank.webhook-secret=s3creto")
@AutoConfigureMockMvc
class PaymentFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    MerchantService merchants;

    @MockitoBean
    BankQrProvider bank;

    /** API key de la tienda de prueba (se regenera antes de cada test). */
    String apiKey;

    @BeforeEach
    void setUp() {
        when(bank.code()).thenReturn(BankQrProvider.CODE);
        merchants.ensureLegacy("tienda-1");
        merchants.ensureLegacy("tienda-2");
        apiKey = merchants.regenerateApiKey("tienda-1").apiKey();
    }

    private JsonNode createPayment(String ref, String qrId) throws Exception {
        when(bank.createQr(any(), any())).thenReturn(new QrCharge(qrId, "BASE64PNG", LocalDate.now().plusDays(1)));
        String body = mvc.perform(post("/api/v1/payments/qr")
                        .header("X-Api-Key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"externalReference":"%s","amount":150.00,"description":"Pedido %s"}
                                """.formatted(ref, ref)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private org.springframework.test.web.servlet.ResultActions webhook(String qrId, String secret) throws Exception {
        return mvc.perform(post("/webhooks/bank")
                .header("X-Nexacreon-Webhook-Secret", secret)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"QRId\":\"" + qrId + "\",\"VoucherId\":\"V-1\",\"originName\":\"JUAN PEREZ\"}"));
    }

    @Test
    void creaCobroConComisionDel1Porciento() throws Exception {
        JsonNode p = createPayment("orden-1", "1001");

        org.assertj.core.api.Assertions.assertThat(p.get("status").asText()).isEqualTo("PENDING");
        org.assertj.core.api.Assertions.assertThat(p.get("amount").decimalValue()).isEqualByComparingTo("150.00");
        org.assertj.core.api.Assertions.assertThat(p.get("commission").decimalValue()).isEqualByComparingTo("1.50");
        org.assertj.core.api.Assertions.assertThat(p.get("netAmount").decimalValue()).isEqualByComparingTo("148.50");
        org.assertj.core.api.Assertions.assertThat(p.get("qrImageBase64").asText()).isEqualTo("BASE64PNG");
    }

    @Test
    void mismaReferenciaNoGeneraOtroQr() throws Exception {
        JsonNode a = createPayment("orden-dup", "2001");
        JsonNode b = createPayment("orden-dup", "2002");

        org.assertj.core.api.Assertions.assertThat(b.get("id").asText()).isEqualTo(a.get("id").asText());
        verify(bank, times(1)).createQr(any(), any());
    }

    @Test
    void webhookSoloMarcaPagadoSiElBancoLoConfirma() throws Exception {
        JsonNode p = createPayment("orden-3", "3001");

        // El banco todavia dice pendiente: el webhook no alcanza para marcar pagado
        when(bank.getStatus(any(), eq("3001"))).thenReturn(new QrChargeStatus("3001", ProviderQrState.PENDING, 1, null, null));
        webhook("3001", "s3creto").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));

        // Ahora el banco confirma el pago
        when(bank.getStatus(any(), eq("3001"))).thenReturn(new QrChargeStatus("3001", ProviderQrState.PAID, 2, "V-999", null));
        webhook("3001", "s3creto").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        // Webhook repetido: no vuelve a consultar al banco
        webhook("3001", "s3creto").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        verify(bank, times(2)).getStatus(any(), eq("3001"));

        mvc.perform(get("/api/v1/payments/" + p.get("id").asText()).header("X-Api-Key", apiKey))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.voucherId").value("V-999"))
                .andExpect(jsonPath("$.paidAt").isNotEmpty());
    }

    @Test
    void webhookConSecretoInvalidoSeRechaza() throws Exception {
        createPayment("orden-4", "4001");
        webhook("4001", "otro").andExpect(status().isUnauthorized());
        verify(bank, never()).getStatus(any(), eq("4001"));
    }

    @Test
    void otroComercioNoPuedeVerElPago() throws Exception {
        JsonNode p = createPayment("orden-5", "5001");
        String otherKey = merchants.regenerateApiKey("tienda-2").apiKey();
        mvc.perform(get("/api/v1/payments/" + p.get("id").asText()).header("X-Api-Key", otherKey))
                .andExpect(status().isNotFound());
    }

    @Test
    void sinApiKeyOConClaveInvalidaResponde401() throws Exception {
        mvc.perform(get("/api/v1/payments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/payments").header("X-Api-Key", "nxc_falsa")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void laClaveAnteriorDejaDeFuncionarAlRegenerar() throws Exception {
        String old = apiKey;
        merchants.regenerateApiKey("tienda-1");
        mvc.perform(get("/api/v1/payments").header("X-Api-Key", old)).andExpect(status().isUnauthorized());
    }

    @Test
    void listaSoloLosCobrosDelComercio() throws Exception {
        createPayment("orden-lista", "7001");
        String otherKey = merchants.regenerateApiKey("tienda-2").apiKey();
        mvc.perform(get("/api/v1/payments").header("X-Api-Key", otherKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.externalReference == 'orden-lista')]").isEmpty());
        mvc.perform(get("/api/v1/payments").header("X-Api-Key", apiKey))
                .andExpect(jsonPath("$[?(@.externalReference == 'orden-lista')]").isNotEmpty());
    }

    @Test
    void anularConsultaAntesAlBanco() throws Exception {
        JsonNode p = createPayment("orden-6", "6001");
        when(bank.getStatus(any(), eq("6001"))).thenReturn(new QrChargeStatus("6001", ProviderQrState.PENDING, 1, null, null));

        mvc.perform(post("/api/v1/payments/" + p.get("id").asText() + "/cancel").header("X-Api-Key", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        verify(bank).cancel(any(), eq("6001"));
    }

    @Test
    void validaElRequest() throws Exception {
        mvc.perform(post("/api/v1/payments/qr")
                        .header("X-Api-Key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"externalReference\":\"x\",\"amount\":-5,\"description\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.amount").isNotEmpty())
                .andExpect(jsonPath("$.fields.description").isNotEmpty());
    }
}
