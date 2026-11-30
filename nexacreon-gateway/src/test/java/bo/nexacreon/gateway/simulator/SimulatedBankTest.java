package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** El banco simulado dentro de la pasarela: rutas /sim/bank/**, controles /sim/** y permisos. */
@SpringBootTest(properties = {"nexacreon.simulator.webhook-url=", "nexacreon.simulator.accept-any-credentials=false",
        "nexacreon.admin.username=admin", "nexacreon.admin.password=admin-test-1"})
@AutoConfigureMockMvc
class SimulatedBankTest {

    private static final String BANK = "/sim/bank";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    /** Clave interna de este arranque: sin ella el banco simulado no atiende a nadie. */
    @Value("${nexacreon.simulator.internal-key}")
    String simKey;

    @Autowired
    ObjectMapper json;

    private MockHttpServletRequestBuilder bankPost(String path) {
        return post(BANK + path).header(SimulatorRequestMatchers.KEY_HEADER, simKey);
    }

    private String bankToken() throws Exception {
        String body = mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"nexacreon-sim-account\",\"authorizationId\":\"nexacreon-sim-secret\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("message").asText();
    }

    private String login(String user, String pass) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, pass)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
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
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.qr").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).get("id").asLong();
    }

    private void expectStatus(String token, long id, int statusId) throws Exception {
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":" + id + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusId").value(statusId));
    }

    @Test
    void flujoCompletoDelBancoSimulado() throws Exception {
        String token = bankToken();
        long id = createQr(token);
        expectStatus(token, id, 1);

        String admin = login("admin", "admin-test-1");
        mvc.perform(post("/sim/qr/" + id + "/pay").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());

        expectStatus(token, id, 2);
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":" + id + "}"))
                .andExpect(jsonPath("$.voucherId").isNotEmpty());

        // QR de uso unico: segundo pago rechazado
        mvc.perform(post("/sim/qr/" + id + "/pay").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void sinTokenResponde401() throws Exception {
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":1}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void credencialesIncorrectasResponde401() throws Exception {
        mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"x\",\"authorizationId\":\"y\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void elBancoSimuladoAceptaSuTokenAunqueNoSeaUnJwt() throws Exception {
        String token = bankToken();
        assertThat(token).startsWith("SIM.");
        // Si la cadena de la pasarela lo intentara leer como JWT responderia 401 con este token.
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRStatusAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void pagarUnQrDelSimuladorExigeSesion() throws Exception {
        mvc.perform(post("/sim/qr/1/pay")).andExpect(status().isUnauthorized());
        mvc.perform(post("/sim/qr/1/pay").header("Authorization", "Bearer " + bankToken()))
                .andExpect(status().isUnauthorized());
    }

    /** Crea un comercio con un usuario y devuelve su token de sesion. */
    private String merchantToken(String admin) throws Exception {
        int n = SEQ.incrementAndGet();
        String merchantBody = """
                {"profile":{"tradeName":"TIENDA SIM %d","legalName":"TIENDA SIM %d S.R.L.","taxId":"98200%d",
                  "contactName":"ANA PEREZ","email":"sim%d@tienda.bo","phone":"7100000%d","commissionPercent":2.00,
                  "settlementMode":"COLLECTED"}}
                """.formatted(n, n, n, n, n);
        String created = mvc.perform(post("/api/admin/merchants").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(merchantBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String merchantId = json.readTree(created).get("id").asText();
        String user = "sim" + n + "usuario";
        mvc.perform(post("/api/admin/merchants/" + merchantId + "/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"fullName\":\"LUIS ROJAS\",\"password\":\"clave-sim-1\"}"))
                .andExpect(status().isCreated());
        return login(user, "clave-sim-1");
    }

    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    @Test
    void losControlesDelSimuladorSonSoloDelAdministrador() throws Exception {
        String admin = login("admin", "admin-test-1");
        String merchant = merchantToken(admin);

        mvc.perform(get("/sim/qr").header("Authorization", "Bearer " + merchant)).andExpect(status().isForbidden());
        mvc.perform(post("/sim/tokens/revoke").header("Authorization", "Bearer " + merchant))
                .andExpect(status().isForbidden());
        JsonNode list = json.readTree(mvc.perform(get("/sim/qr").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(list.isArray()).isTrue();
    }

    @Test
    void unComercioPuedePagarUnQrDelSimulador() throws Exception {
        long id = createQr(bankToken());
        String merchant = merchantToken(login("admin", "admin-test-1"));

        mvc.perform(post("/sim/qr/" + id + "/pay").header("Authorization", "Bearer " + merchant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusId").value(2));
    }

    @Test
    void elReceptorDeAvisosDePruebaNoPideSesion() throws Exception {
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON).content("{\"a\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
        // Ver los avisos recibidos si exige sesion de administrador
        mvc.perform(get("/sim/merchant-hooks")).andExpect(status().isUnauthorized());
        String admin = login("admin", "admin-test-1");
        mvc.perform(get("/sim/merchant-hooks").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
    }

    @Test
    void elBancoSimuladoRechazaPeticionesQueNoVienenDeLaMismaMaquina() throws Exception {
        String credentials = "{\"accountId\":\"nexacreon-sim-account\",\"authorizationId\":\"nexacreon-sim-secret\"}";
        String tokenPath = "/ClientAuthentication.API/api/v1/auth/token";

        // Aun con la clave interna correcta, el origen tiene que ser la misma maquina.
        mvc.perform(bankPost(tokenPath).with(from("203.0.113.5")).contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        // Detras de un proxy el origen que se ve es el del proxy: las cabeceras de reenvio tambien se rechazan.
        mvc.perform(bankPost(tokenPath).header("X-Forwarded-For", "203.0.113.5")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        mvc.perform(bankPost(tokenPath).header("Forwarded", "for=203.0.113.5")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        for (String header : new String[] {"X-Real-IP", "X-Forwarded-Host", "X-Forwarded-Proto", "Via"}) {
            mvc.perform(bankPost(tokenPath).header(header, "valor")
                            .contentType(MediaType.APPLICATION_JSON).content(credentials))
                    .andExpect(status().isForbidden());
        }
        // Las formas de loopback que usa Tomcat si pasan
        mvc.perform(bankPost(tokenPath).with(from("0:0:0:0:0:0:0:1")).contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk());
        mvc.perform(bankPost(tokenPath).with(from("::1")).contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk());
    }

    @Test
    void elBancoSimuladoRechazaPeticionesSinLaClaveInterna() throws Exception {
        String credentials = "{\"accountId\":\"nexacreon-sim-account\",\"authorizationId\":\"nexacreon-sim-secret\"}";
        String path = BANK + "/ClientAuthentication.API/api/v1/auth/token";

        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header(SimulatorRequestMatchers.KEY_HEADER, "otra-clave")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header(SimulatorRequestMatchers.KEY_HEADER, "")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
    }

    @Test
    void elBancoSimuladoRechazaHostAjeno() throws Exception {
        String credentials = "{\"accountId\":\"nexacreon-sim-account\",\"authorizationId\":\"nexacreon-sim-secret\"}";
        // DNS rebinding: la peticion llega del navegador de la misma maquina pero con el nombre de otro sitio.
        mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token")
                        .with(request -> {
                            request.setServerName("sitio-ajeno.example");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token")
                        .with(request -> {
                            request.setServerName("[::1]");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk());
    }

    @Test
    void unMontoConExponenteEnormeSeRechazaSinColgarElSimulador() throws Exception {
        String token = bankToken();
        for (String amount : new String[] {"\"1E999999999\"", "\"1e-999999999\"", "\"1234567890123\"", "\"10.123\""}) {
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () ->
                    mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRWithImageAsync")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"currency":"BOB","gloss":"Prueba","amount":%s,"singleUse":true,
                                             "expirationDate":"%s","additionalData":"x","destinationAccountId":"1"}
                                            """.formatted(amount, LocalDate.now().plusDays(1))))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.success").value(false)));
        }
        createQr(token); // un monto normal sigue funcionando
    }

    @Test
    void lasCredencialesYLaCuentaDestinoDemasiadoLargasSeRechazan() throws Exception {
        mvc.perform(bankPost("/ClientAuthentication.API/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + "a".repeat(101) + "\",\"authorizationId\":\"nexacreon-sim-secret\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRWithImageAsync")
                        .header("Authorization", "Bearer " + bankToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"BOB","gloss":"Prueba","amount":10.00,"singleUse":true,
                                 "expirationDate":"%s","additionalData":"x","destinationAccountId":"%s"}
                                """.formatted(LocalDate.now().plusDays(1), "9".repeat(101))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void elReceptorDeAvisosDePruebaRechazaPeticionesDeOtraMaquina() throws Exception {
        mvc.perform(post("/sim/merchant-hooks/x").with(from("203.0.113.5"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/sim/merchant-hooks/x").header("X-Forwarded-For", "203.0.113.5")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/sim/merchant-hooks/x").header("Forwarded", "for=203.0.113.5")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void elReceptorDeAvisosDePruebaExigeJsonYHostLocal() throws Exception {
        // Sin Content-Type JSON (lo unico que un navegador puede mandar entre sitios sin preflight)
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/sim/merchant-hooks/x").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(request -> {
                            request.setServerName("sitio-ajeno.example");
                            return request;
                        }))
                .andExpect(status().isForbidden());
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header("X-Real-IP", "203.0.113.5"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unAvisoDeMasDe64KbSeRechazaConPayloadTooLarge() throws Exception {
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON)
                        .content("a".repeat(64 * 1024 + 1)))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(post("/sim/merchant-hooks/x").contentType(MediaType.APPLICATION_JSON)
                        .content("a".repeat(64 * 1024)))
                .andExpect(status().isOk());
    }

    @Test
    void unaGlosaDeMasDe500CaracteresSeRechazaComoErrorDelBanco() throws Exception {
        String token = bankToken();
        mvc.perform(bankPost("/QRSimple.API/api/v1/main/getQRWithImageAsync")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currency":"BOB","gloss":"%s","amount":10.00,"singleUse":true,
                                 "expirationDate":"%s","additionalData":"x","destinationAccountId":"1"}
                                """.formatted("g".repeat(501), LocalDate.now().plusDays(1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
    }
}
