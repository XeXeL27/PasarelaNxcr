package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Con el banco real (TEST o PROD) el simulador de cobros no existe: ni beans ni rutas. */
@SpringBootTest(properties = {"nexacreon.bank.environment=TEST", "nexacreon.bank.base-url=https://banco.example",
        "nexacreon.security.secret=0123456789abcdef0123456789abcdef0123456789abcdef",
        "nexacreon.admin.username=admin", "nexacreon.admin.password=admin-test-1"})
@AutoConfigureMockMvc
class SimulatorDisabledTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    ApplicationContext context;

    private String adminToken() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin-test-1\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    @Test
    void conElBancoRealNoExistenLosComponentesDelSimulador() {
        assertThat(context.getBeanNamesForType(SimBank.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SimProperties.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SimulatedBankController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SimControlController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(MerchantHookController.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SimulatorSecurityConfig.class)).isEmpty();
        assertThat(context.containsBean("simulatedBankChain")).isFalse();
    }

    @Test
    void conElBancoRealNoExistenLasRutasDelSimulador() throws Exception {
        String admin = adminToken();
        mvc.perform(get("/sim/qr").header("Authorization", "Bearer " + admin)).andExpect(status().isNotFound());
        mvc.perform(post("/sim/merchant-hooks/x").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        // Sin la cadena del simulador, el receptor de avisos tampoco queda abierto: pide sesion de administrador.
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        // El banco simulado tampoco responde: sin sesion de la pasarela se rechaza, y con ella no hay ruta.
        mvc.perform(post("/sim/bank/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"x\",\"authorizationId\":\"y\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/sim/bank/ClientAuthentication.API/api/v1/auth/token")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"x\",\"authorizationId\":\"y\"}"))
                .andExpect(status().isNotFound());
    }
}
