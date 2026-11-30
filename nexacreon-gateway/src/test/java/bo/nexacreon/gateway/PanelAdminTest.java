package bo.nexacreon.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.provider.ProviderQrState;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeStatus;
import bo.nexacreon.gateway.provider.bank.BankQrProvider;

/** Login, permisos por rol, ABM de comercios, modo directo y liquidaciones. */
@SpringBootTest(properties = {"nexacreon.admin.username=admin", "nexacreon.admin.password=admin-test-1"})
@AutoConfigureMockMvc
class PanelAdminTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    MerchantRepository merchantRepository;

    @MockitoBean
    BankQrProvider bank;

    String admin;

    @BeforeEach
    void setUp() throws Exception {
        when(bank.code()).thenReturn(BankQrProvider.CODE);
        admin = login("admin", "admin-test-1");
    }

    // ------------------------------------------------------------------ utilidades

    private String login(String user, String pass) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, pass)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    private JsonNode call(MockHttpServletRequestBuilder b, String token, String body, int expected) throws Exception {
        var req = auth(b, token);
        if (body != null) {
            req.content(body);
        }
        var response = mvc.perform(req).andReturn().getResponse();
        String res = response.getContentAsString();
        assertThat(response.getStatus()).as("HTTP de %s; respuesta: %s", b, res).isEqualTo(expected);
        return res.isEmpty() ? null : json.readTree(res);
    }

    /** Crea un comercio por la API; NIT unico por test. */
    private JsonNode createMerchant(String name, String mode, boolean withBank) throws Exception {
        int n = SEQ.incrementAndGet();
        String bank = withBank ? """
                ,"bankAccount":{"bankName":"BANCO UNION","accountType":"CAJA_AHORRO","accountNumber":"1000000%d",
                  "holderName":"%s","holderDocument":"456789%d","currency":"BOB"}""".formatted(n, name, n) : "";
        return call(post("/api/admin/merchants"), admin, """
                {"profile":{"tradeName":"%s","legalName":"%s S.R.L.","taxId":"99000%d","contactName":"ANA PEREZ",
                  "email":"ana%d@tienda.bo","phone":"7000000%d","commissionPercent":2.00,"settlementMode":"%s"}%s}
                """.formatted(name, name, n, n, n, mode, bank), 201);
    }

    private JsonNode createPayment(String token, String merchantId, String ref, String qrId) throws Exception {
        when(bank.createQr(any(), any())).thenReturn(new QrCharge(qrId, "PNG", LocalDate.now().plusDays(1)));
        return call(post("/api/panel/payments/qr"), token, """
                {"merchantId":"%s","externalReference":"%s","amount":100.00,"description":"Pedido"}
                """.formatted(merchantId == null ? "" : merchantId, ref), 201);
    }

    private void pay(String qrId) throws Exception {
        when(bank.getStatus(any(), eq(qrId))).thenReturn(new QrChargeStatus(qrId, ProviderQrState.PAID, 2, "V-" + qrId, null));
        mvc.perform(post("/webhooks/bank").contentType(MediaType.APPLICATION_JSON).content("{\"QRId\":\"" + qrId + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
    }

    // ------------------------------------------------------------------ login y permisos

    @Test
    void loginIncorrectoResponde401ConMensaje() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"otra\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Usuario o contrasena incorrectos"));
    }

    @Test
    void panelSinTokenResponde401() throws Exception {
        mvc.perform(get("/api/panel/payments")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        mvc.perform(get("/api/panel/payments").header("Authorization", "Bearer basura"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioDeComercioNoEntraAAdminYSoloVeLoSuyo() throws Exception {
        JsonNode a = createMerchant("TIENDA ALFA", "COLLECTED", true);
        JsonNode b = createMerchant("TIENDA BETA", "COLLECTED", true);
        String idA = a.get("id").asText();
        String idB = b.get("id").asText();
        String userA = "alfa" + SEQ.incrementAndGet();
        call(post("/api/admin/merchants/" + idA + "/users"), admin,
                "{\"username\":\"" + userA + "\",\"fullName\":\"ANA PEREZ\",\"password\":\"clave-alfa-1\"}", 201);
        String tokenA = login(userA, "clave-alfa-1");

        call(get("/api/admin/merchants"), tokenA, null, 403);

        JsonNode pb = createPayment(admin, idB, "ref-b", "81001");
        // Aunque pida el comercio B, un usuario de A crea en A
        JsonNode pa = createPayment(tokenA, idB, "ref-a", "81002");
        assertThat(pa.get("merchantId").asText()).isEqualTo(idA);

        call(get("/api/panel/payments/" + pb.get("id").asText()), tokenA, null, 404);
        JsonNode list = call(get("/api/panel/payments?merchantId=" + idB), tokenA, null, 200);
        list.forEach(p -> assertThat(p.get("merchantId").asText()).isEqualTo(idA));

        JsonNode me = call(get("/api/auth/me"), tokenA, null, 200);
        assertThat(me.get("merchantName").asText()).isEqualTo("TIENDA ALFA");
    }

    @Test
    void cambioDeContrasena() throws Exception {
        JsonNode m = createMerchant("TIENDA GAMA", "COLLECTED", false);
        String user = "gama" + SEQ.incrementAndGet();
        call(post("/api/admin/merchants/" + m.get("id").asText() + "/users"), admin,
                "{\"username\":\"" + user + "\",\"fullName\":\"LUIS ROJAS\",\"password\":\"clave-gama-1\"}", 201);
        String token = login(user, "clave-gama-1");

        JsonNode bad = call(post("/api/auth/password"), token,
                "{\"currentPassword\":\"mala\",\"newPassword\":\"clave-gama-2\"}", 422);
        assertThat(bad.get("fields").get("currentPassword").asText()).isNotEmpty();

        JsonNode fresh = call(post("/api/auth/password"), token,
                "{\"currentPassword\":\"clave-gama-1\",\"newPassword\":\"clave-gama-2\"}", 200);
        // La sesion con la que se cambio queda cerrada; la nueva que devuelve sigue funcionando.
        call(get("/api/auth/me"), token, null, 401);
        call(get("/api/auth/me"), fresh.get("token").asText(), null, 200);
        login(user, "clave-gama-2");
    }

    // ------------------------------------------------------------------ seguridad

    private String createMerchantUser(String merchantName, String pass) throws Exception {
        JsonNode m = createMerchant(merchantName, "COLLECTED", false);
        String user = "usuario" + SEQ.incrementAndGet();
        JsonNode created = call(post("/api/admin/merchants/" + m.get("id").asText() + "/users"), admin,
                "{\"username\":\"" + user + "\",\"fullName\":\"LUIS ROJAS\",\"password\":\"" + pass + "\"}", 201);
        return user + ":" + created.get("id").asText();
    }

    @Test
    void deshabilitarOCambiarClaveCierraLasSesionesAbiertas() throws Exception {
        String[] u = createMerchantUser("TIENDA SIGMA", "clave-sigma-1").split(":");
        String token = login(u[0], "clave-sigma-1");
        call(get("/api/panel/payments"), token, null, 200);

        call(post("/api/admin/users/" + u[1] + "/password"), admin, "{\"password\":\"clave-sigma-2\"}", 200);
        call(get("/api/panel/payments"), token, null, 401);

        token = login(u[0], "clave-sigma-2");
        call(post("/api/admin/users/" + u[1] + "/disable"), admin, null, 200);
        call(get("/api/panel/payments"), token, null, 401);
        call(post("/api/auth/refresh"), token, null, 401);
    }

    @Test
    void bajaDelComercioCierraLasSesionesDeSusUsuarios() throws Exception {
        JsonNode m = createMerchant("TIENDA TAU", "COLLECTED", false);
        String user = "tau" + SEQ.incrementAndGet();
        call(post("/api/admin/merchants/" + m.get("id").asText() + "/users"), admin,
                "{\"username\":\"" + user + "\",\"fullName\":\"LUIS ROJAS\",\"password\":\"clave-tau-1\"}", 201);
        String token = login(user, "clave-tau-1");
        call(post("/api/admin/merchants/" + m.get("id").asText() + "/deactivate"), admin, null, 200);
        call(get("/api/panel/payments"), token, null, 401);
    }

    @Test
    void cincoIntentosFallidosBloqueanAlUsuario() throws Exception {
        String user = createMerchantUser("TIENDA OMEGA", "clave-omega-1").split(":")[0];
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).with(r -> {
                        r.setRemoteAddr("10.9.8." + SEQ.incrementAndGet() % 250);
                        return r;
                    })
                    .content("{\"username\":\"" + user + "\",\"password\":\"mala-" + i + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        // Bloqueado: ni la contrasena correcta entra mientras dura el bloqueo.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"clave-omega-1\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("TOO_MANY_ATTEMPTS"));
    }

    @Test
    void referenciaRepetidaConOtroMontoSeRechaza() throws Exception {
        JsonNode m = createMerchant("TIENDA RHO", "COLLECTED", false);
        String id = m.get("id").asText();
        createPayment(admin, id, "orden-rho-1", "RHO-1");
        // Mismo pedido, mismos datos: devuelve el mismo cobro (reintento seguro).
        createPayment(admin, id, "orden-rho-1", "RHO-1");
        JsonNode err = call(post("/api/panel/payments/qr"), admin, """
                {"merchantId":"%s","externalReference":"orden-rho-1","amount":250.00,"description":"Pedido"}
                """.formatted(id), 422);
        assertThat(err.get("fields").get("externalReference").asText()).contains("100.00");
    }

    @Test
    void lasRespuestasTraenCabecerasDeSeguridad() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getHeader("Content-Security-Policy"))
                        .contains("script-src 'self'").contains("frame-ancestors 'none'"))
                .andExpect(r -> assertThat(r.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY"))
                .andExpect(r -> assertThat(r.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff"));
    }

    @Test
    void tokenFirmadoConLaClaveDeDesarrolloPeroDeOtroEmisorSeRechaza() throws Exception {
        // Un token con firma valida pero emitido por otro sistema (iss distinto) no entra.
        var key = new javax.crypto.spec.SecretKeySpec(bo.nexacreon.gateway.security.SecretCryptoAccess.jwtKey(), "HmacSHA256");
        var encoder = new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(
                new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key));
        var now = java.time.Instant.now();
        String forged = encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(
                        org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
                org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("otro").subject("admin")
                        .issuedAt(now).expiresAt(now.plusSeconds(600)).claim("role", "ADMIN").claim("sv", 0).build()))
                .getTokenValue();
        call(get("/api/admin/merchants"), forged, null, 401);
    }

    // ------------------------------------------------------------------ comercios

    @Test
    void altaValidaCamposYNitUnico() throws Exception {
        JsonNode err = call(post("/api/admin/merchants"), admin, """
                {"profile":{"tradeName":"tienda minuscula","legalName":"","taxId":"12a","contactName":"ANA 2",
                  "email":"no es correo","phone":"12","commissionPercent":50,"settlementMode":"COLLECTED"}}
                """, 400);
        assertThat(err.get("fields").has("tradeName")).isTrue();
        assertThat(err.get("fields").has("taxId")).isTrue();
        assertThat(err.get("fields").has("email")).isTrue();
        assertThat(err.get("fields").has("commissionPercent")).isTrue();

        JsonNode m = createMerchant("TIENDA DELTA", "COLLECTED", false);
        JsonNode dup = call(post("/api/admin/merchants"), admin, """
                {"profile":{"tradeName":"OTRA","legalName":"OTRA","taxId":"%s","contactName":"ANA PEREZ",
                  "email":"x@y.bo","phone":"70000000","commissionPercent":1,"settlementMode":"COLLECTED"}}
                """.formatted(m.get("taxId").asText()), 422);
        assertThat(dup.get("fields").get("taxId").asText()).contains("TIENDA DELTA");
    }

    @Test
    void comercioSuspendidoNoGeneraCobros() throws Exception {
        JsonNode m = createMerchant("TIENDA EPSILON", "COLLECTED", false);
        String id = m.get("id").asText();
        call(post("/api/admin/merchants/" + id + "/suspend"), admin, null, 200);
        when(bank.createQr(any(), any())).thenReturn(new QrCharge("1", "PNG", LocalDate.now()));
        call(post("/api/panel/payments/qr"), admin,
                "{\"merchantId\":\"" + id + "\",\"externalReference\":\"r\",\"amount\":10,\"description\":\"x\"}", 422);
    }

    @Test
    void modoDirectoUsaLasCredencialesDelComercioYNoLasDevuelve() throws Exception {
        JsonNode m = createMerchant("TIENDA ZETA", "DIRECT", false);
        String id = m.get("id").asText();

        // Sin credenciales no puede cobrar
        when(bank.createQr(any(), any())).thenReturn(new QrCharge("82000", "PNG", LocalDate.now()));
        call(post("/api/panel/payments/qr"), admin,
                "{\"merchantId\":\"" + id + "\",\"externalReference\":\"r0\",\"amount\":10,\"description\":\"x\"}", 422);

        JsonNode saved = call(put("/api/admin/merchants/" + id + "/bank-credentials"), admin,
                "{\"accountId\":\"zeta-bank\",\"authorizationId\":\"clave-secreta-zeta\",\"destinationAccountId\":\"2\"}", 200);
        assertThat(saved.get("bankCredentials").get("configured").asBoolean()).isTrue();
        assertThat(saved.toString()).doesNotContain("clave-secreta-zeta");
        assertThat(merchantRepository.findById(id).orElseThrow().hasProviderCredentials()).isTrue();

        JsonNode p = createPayment(admin, id, "r1", "82001");
        assertThat(p.get("fundsDestination").asText()).isEqualTo("MERCHANT");
        assertThat(p.get("commission").decimalValue()).isEqualByComparingTo("2.00");
        verify(bank).createQr(argThat(c -> c != null && c.accountId().equals("zeta-bank")
                && c.authorizationId().equals("clave-secreta-zeta") && c.destinationAccountId().equals("2")), any());

        // Cambiar el accountId sin reenviar la clave conserva la clave guardada
        call(put("/api/admin/merchants/" + id + "/bank-credentials"), admin,
                "{\"accountId\":\"zeta-bank-2\",\"authorizationId\":\"\",\"destinationAccountId\":\"1\"}", 200);
        pay("82001");
        verify(bank).getStatus(argThat(c -> c != null && c.accountId().equals("zeta-bank-2")
                && c.authorizationId().equals("clave-secreta-zeta")), eq("82001"));
    }

    @Test
    void modoRecaudadoUsaLasCredencialesDeNexacreon() throws Exception {
        JsonNode m = createMerchant("TIENDA ETA", "COLLECTED", false);
        JsonNode p = createPayment(admin, m.get("id").asText(), "r1", "83001");
        assertThat(p.get("fundsDestination").asText()).isEqualTo("NEXACREON");
        verify(bank).createQr(isNull(), any());
    }

    // ------------------------------------------------------------------ liquidaciones

    @Test
    void liquidacionDePagoAlComercioYCobroDeComision() throws Exception {
        JsonNode m = createMerchant("TIENDA THETA", "COLLECTED", false);
        String id = m.get("id").asText();
        createPayment(admin, id, "t1", "84001");
        createPayment(admin, id, "t2", "84002");
        createPayment(admin, id, "t3", "84003"); // queda pendiente, no entra
        pay("84001");
        pay("84002");

        // Sin cuenta bancaria no se puede liquidar lo recaudado
        call(post("/api/admin/settlements"), admin, "{\"merchantId\":\"" + id + "\"}", 422);
        call(put("/api/admin/merchants/" + id + "/bank-account"), admin, """
                {"bankName":"BANCO BISA","accountType":"CUENTA_CORRIENTE","accountNumber":"55500011",
                 "holderName":"TIENDA THETA S.R.L.","holderDocument":"990011","currency":"BOB"}""", 200);

        JsonNode created = call(post("/api/admin/settlements"), admin, "{\"merchantId\":\"" + id + "\"}", 201);
        assertThat(created).hasSize(1);
        JsonNode s = created.get(0);
        assertThat(s.get("type").asText()).isEqualTo("PAYOUT");
        assertThat(s.get("paymentsCount").asInt()).isEqualTo(2);
        assertThat(s.get("grossAmount").decimalValue()).isEqualByComparingTo("200.00");
        assertThat(s.get("commission").decimalValue()).isEqualByComparingTo("4.00");
        assertThat(s.get("amountDue").decimalValue()).isEqualByComparingTo("196.00");
        assertThat(s.get("bankAccountNumber").asText()).isEqualTo("55500011");
        assertThat(s.get("code").asText()).startsWith("LIQ-");

        // Ya no quedan cobros por liquidar
        call(post("/api/admin/settlements"), admin, "{\"merchantId\":\"" + id + "\"}", 422);

        String sid = s.get("id").asText();
        JsonNode detail = call(get("/api/panel/settlements/" + sid), admin, null, 200);
        assertThat(detail.get("payments")).hasSize(2);

        // Anular libera los cobros; volver a generar los toma de nuevo
        call(post("/api/admin/settlements/" + sid + "/cancel"), admin, "{}", 200);
        JsonNode again = call(post("/api/admin/settlements"), admin, "{\"merchantId\":\"" + id + "\"}", 201);
        String sid2 = again.get(0).get("id").asText();

        call(post("/api/admin/settlements/" + sid2 + "/complete"), admin, "{\"transferReference\":\"\"}", 400);
        JsonNode done = call(post("/api/admin/settlements/" + sid2 + "/complete"), admin,
                "{\"transferReference\":\"TRF-778899\"}", 200);
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        call(post("/api/admin/settlements/" + sid2 + "/cancel"), admin, "{}", 422);

        JsonNode summary = call(get("/api/panel/summary?merchantId=" + id), admin, null, 200);
        assertThat(summary.get(0).get("paidCount").asInt()).isEqualTo(2);
        assertThat(summary.get(0).get("pendingCount").asInt()).isEqualTo(1);
        assertThat(summary.get(0).get("unsettledPayout").decimalValue()).isEqualByComparingTo("0");
    }

    @Test
    void modoDirectoGeneraCobroDeComision() throws Exception {
        JsonNode m = createMerchant("TIENDA IOTA", "DIRECT", false);
        String id = m.get("id").asText();
        call(put("/api/admin/merchants/" + id + "/bank-credentials"), admin,
                "{\"accountId\":\"iota\",\"authorizationId\":\"k\",\"destinationAccountId\":\"1\"}", 200);
        createPayment(admin, id, "i1", "85001");
        pay("85001");

        // Modo directo: no hace falta cuenta bancaria, se cobra la comision
        JsonNode s = call(post("/api/admin/settlements"), admin, "{\"merchantId\":\"" + id + "\"}", 201).get(0);
        assertThat(s.get("type").asText()).isEqualTo("COMMISSION_CHARGE");
        assertThat(s.get("amountDue").decimalValue()).isEqualByComparingTo("2.00");
    }

    @Test
    void bajaLogicaOcultaElComercio() throws Exception {
        JsonNode m = createMerchant("TIENDA KAPPA", "COLLECTED", false);
        String id = m.get("id").asText();
        call(post("/api/admin/merchants/" + id + "/deactivate"), admin, null, 200);
        call(get("/api/admin/merchants/" + id), admin, null, 404);
        JsonNode list = call(get("/api/admin/merchants"), admin, null, 200);
        list.forEach(x -> assertThat(x.get("id").asText()).isNotEqualTo(id));
        assertThat(merchantRepository.findById(id)).isPresent();
    }

    @Test
    void liquidacionInexistenteResponde404() throws Exception {
        call(get("/api/panel/settlements/" + UUID.randomUUID()), admin, null, 404);
    }
}
