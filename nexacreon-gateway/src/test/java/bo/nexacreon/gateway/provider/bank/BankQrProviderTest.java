package bo.nexacreon.gateway.provider.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

import bo.nexacreon.gateway.provider.ProviderException;
import bo.nexacreon.gateway.provider.ProviderQrState;
import bo.nexacreon.gateway.provider.QrCharge;
import bo.nexacreon.gateway.provider.QrChargeRequest;
import bo.nexacreon.gateway.provider.QrChargeStatus;

class BankQrProviderTest {

    private static final String BASE = "http://banco.test";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-27T16:00:00Z"), ZoneId.of("America/La_Paz"));

    private MockRestServiceServer server;
    private BankQrProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient client = builder.baseUrl(BASE).build();
        BankProperties props = new BankProperties(BankEnvironment.TEST, BASE, "acc-1", "auth-1",
                Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMinutes(45), "1", 1, null,
                "X-Nexacreon-Webhook-Secret");
        provider = new BankQrProvider(client, props, new ObjectMapper(), CLOCK);
    }

    private void expectToken(String token) {
        server.expect(requestTo(BASE + BankPaths.AUTH_TOKEN))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"accountId\":\"acc-1\",\"authorizationId\":\"auth-1\"}"))
                .andRespond(withSuccess("{\"success\":true,\"message\":\"" + token + "\"}", MediaType.APPLICATION_JSON));
    }

    private static QrChargeRequest request(String gloss) {
        return new QrChargeRequest(new BigDecimal("100.5"), "bob", gloss, "ref-1", null, true);
    }

    @Test
    void generaQrConElFormatoDelBancoYReutilizaElToken() {
        expectToken("t1");
        server.expect(requestTo(BASE + BankPaths.GENERATE_QR))
                .andExpect(header("Authorization", "Bearer t1"))
                .andExpect(content().json("""
                        {"currency":"BOB","gloss":"Pedido 15","amount":100.50,"singleUse":true,
                         "expirationDate":"2026-11-28","additionalData":"ref-1","destinationAccountId":"1"}
                        """, true))
                .andRespond(withSuccess("{\"id\":123456,\"qr\":\"iVBORw0KGgo=\",\"success\":true,\"message\":\"\"}",
                        MediaType.APPLICATION_JSON));
        // Segunda llamada: NO debe pedir otro token
        server.expect(requestTo(BASE + BankPaths.QR_STATUS))
                .andExpect(header("Authorization", "Bearer t1"))
                .andExpect(content().json("{\"qrId\":123456}", true))
                .andRespond(withSuccess("{\"id\":123456,\"statusId\":1,\"success\":true}", MediaType.APPLICATION_JSON));

        QrCharge qr = provider.createQr(request("Pedido 15"));
        QrChargeStatus status = provider.getStatus(qr.providerQrId());

        assertThat(qr.providerQrId()).isEqualTo("123456");
        assertThat(qr.qrImageBase64()).isEqualTo("iVBORw0KGgo=");
        assertThat(qr.expiresOn()).hasToString("2026-11-28");
        assertThat(status.state()).isEqualTo(ProviderQrState.PENDING);
        server.verify();
    }

    @Test
    void siElBancoResponde401RenuevaElTokenYReintenta() {
        expectToken("viejo");
        server.expect(requestTo(BASE + BankPaths.QR_STATUS))
                .andExpect(header("Authorization", "Bearer viejo"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        expectToken("nuevo");
        server.expect(requestTo(BASE + BankPaths.QR_STATUS))
                .andExpect(header("Authorization", "Bearer nuevo"))
                .andRespond(withSuccess("{\"id\":9,\"statusId\":2,\"voucherId\":\"V-77\",\"success\":true}",
                        MediaType.APPLICATION_JSON));

        QrChargeStatus status = provider.getStatus("9");

        assertThat(status.state()).isEqualTo(ProviderQrState.PAID);
        assertThat(status.voucherId()).isEqualTo("V-77");
        assertThat(status.rawStatusId()).isEqualTo(2);
        server.verify();
    }

    @Test
    void reintentaEnMayusculasCuandoElBancoFallaConLaGlosa() {
        expectToken("t1");
        server.expect(requestTo(BASE + BankPaths.GENERATE_QR))
                .andExpect(content().json("{\"gloss\":\"Pedido niño\"}"))
                .andRespond(withSuccess("{\"success\":false,\"message\":\"Index was outside the bounds of the array.\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + BankPaths.GENERATE_QR))
                .andExpect(content().json("{\"gloss\":\"PEDIDO NIÑO\",\"additionalData\":\"REF-1\"}"))
                .andRespond(withSuccess("{\"id\":1,\"qr\":\"abc\",\"success\":true}", MediaType.APPLICATION_JSON));

        assertThat(provider.createQr(request("Pedido niño")).providerQrId()).isEqualTo("1");
        server.verify();
    }

    @Test
    void errorDeNegocioDelBancoLanzaProviderException() {
        expectToken("t1");
        server.expect(requestTo(BASE + BankPaths.CANCEL_QR))
                .andRespond(withSuccess("{\"success\":false,\"message\":\"QR ya pagado\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.cancel("5"))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("QR ya pagado");
    }

    @Test
    void credencialesInvalidasNoSeCachean() {
        server.expect(requestTo(BASE + BankPaths.AUTH_TOKEN))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"success\":false,\"message\":\"Credenciales invalidas\"}"));

        assertThatThrownBy(() -> provider.getStatus("1"))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("Credenciales invalidas");
    }

    @Test
    void mapeoDeEstados() {
        assertThat(BankQrProvider.mapState(1)).isEqualTo(ProviderQrState.PENDING);
        assertThat(BankQrProvider.mapState(2)).isEqualTo(ProviderQrState.PAID);
        assertThat(BankQrProvider.mapState(3)).isEqualTo(ProviderQrState.EXPIRED);
        assertThat(BankQrProvider.mapState(4)).isEqualTo(ProviderQrState.ERROR);
        assertThat(BankQrProvider.mapState(99)).isEqualTo(ProviderQrState.UNKNOWN);
        assertThat(BankQrProvider.mapState(null)).isEqualTo(ProviderQrState.UNKNOWN);
    }

    @Test
    void rechazaMontosYMonedasInvalidos() {
        assertThatThrownBy(() -> provider.createQr(new QrChargeRequest(BigDecimal.ZERO, "BOB", "x", null, null, true)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.createQr(new QrChargeRequest(BigDecimal.TEN, "EUR", "x", null, null, true)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
