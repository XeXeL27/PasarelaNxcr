package bo.nexacreon.bnbsim;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"sim.webhook-url=", "sim.accept-any-credentials=false"})
@AutoConfigureMockMvc
class BnbSimulatorTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String token() throws Exception {
        String body = mvc.perform(post("/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"nexacreon-sim-account\",\"authorizationId\":\"nexacreon-sim-secret\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("message").asText();
    }

    @Test
    void flujoCompleto() throws Exception {
        String token = token();
        String created = mvc.perform(post("/QRSimple.API/api/v1/main/getQRWithImageAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"BOB","gloss":"Prueba","amount":10.00,"singleUse":true,
                                 "expirationDate":"%s","additionalData":"x","destinationAccountId":"1"}
                                """.formatted(LocalDate.now().plusDays(1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.qr").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();

        mvc.perform(post("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":" + id + "}"))
                .andExpect(jsonPath("$.statusId").value(1));

        mvc.perform(post("/sim/qr/" + id + "/pay")).andExpect(status().isOk());

        mvc.perform(post("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":" + id + "}"))
                .andExpect(jsonPath("$.statusId").value(2))
                .andExpect(jsonPath("$.voucherId").isNotEmpty());

        // QR de uso unico: segundo pago rechazado
        mvc.perform(post("/sim/qr/" + id + "/pay")).andExpect(status().isConflict());
    }

    @Test
    void sinTokenResponde401() throws Exception {
        mvc.perform(post("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":1}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void credencialesIncorrectasResponde401() throws Exception {
        mvc.perform(post("/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"x\",\"authorizationId\":\"y\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }
}
