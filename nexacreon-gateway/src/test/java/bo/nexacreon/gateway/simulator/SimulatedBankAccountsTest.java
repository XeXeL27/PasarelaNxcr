package bo.nexacreon.gateway.simulator;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Con credenciales de comercios aceptadas (el defecto), cada cuenta solo ve y anula sus propios QR. */
@SpringBootTest(properties = {"nexacreon.simulator.webhook-url=", "nexacreon.simulator.accept-any-credentials=true"})
@AutoConfigureMockMvc
class SimulatedBankAccountsTest {

    private static final String BANK = "/sim/bank";

    @Autowired
    MockMvc mvc;

    @Value("${nexacreon.simulator.internal-key}")
    String simKey;

    @Autowired
    ObjectMapper json;

    private MockHttpServletRequestBuilder bankPost(String path) {
        return post(BANK + path).header(SimulatorRequestMatchers.KEY_HEADER, simKey);
    }

    private String token(String account) throws Exception {
        String body = mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + account + "\",\"authorizationId\":\"clave\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("message").asText();
    }

    private long createQr(String token) throws Exception {
        String created = mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRWithImageAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"BOB","gloss":"Prueba","amount":10.00,"singleUse":true,
                                 "expirationDate":"%s","additionalData":"x","destinationAccountId":"1"}
                                """.formatted(LocalDate.now().plusDays(1))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).get("id").asLong();
    }

    private void expectNotFound(String path, String token, String body) throws Exception {
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/" + path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("QR no encontrado"));
    }

    @Test
    void unTokenDeOtraCuentaNoPuedeAnularNiConsultarElQr() throws Exception {
        String duena = token("cuenta-duena");
        String otra = token("cuenta-ajena");
        long id = createQr(duena);
        String body = "{\"qrId\":" + id + "}";

        // Misma respuesta que para un QR que no existe: no se revela que existe
        expectNotFound("getQRStatusAsync", otra, body);
        expectNotFound("CancelQRByIdAsync", otra, body);
        expectNotFound("getQRStatusAsync", otra, "{\"qrId\":1}");

        // La duena si lo ve, y el intento de la otra cuenta no lo anulo
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + duena)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.statusId").value(1));
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/CancelQRByIdAsync")
                        .header("Authorization", "Bearer " + duena)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.success").value(true));
    }
}
