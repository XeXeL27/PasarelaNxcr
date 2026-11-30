package bo.nexacreon.gateway.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import bo.nexacreon.gateway.common.BusinessRuleException;

/** Las direcciones de aviso no pueden apuntar a la red interna (SSRF). */
class WebhookUrlPolicyTest {

    private final WebhookUrlPolicy prod = new WebhookUrlPolicy(false);
    private final WebhookUrlPolicy sim = new WebhookUrlPolicy(true);

    @Test
    void enProduccionSoloHttpsYDireccionesPublicas() {
        assertThat(prod.normalize("  https://93.184.216.34/avisos  ")).isEqualTo("https://93.184.216.34/avisos");
        assertThat(prod.normalize("")).isNull();
        for (String bad : new String[] {
                "http://93.184.216.34/avisos",          // sin https
                "https://localhost/avisos",
                "https://127.0.0.1/avisos",
                "https://10.1.2.3/avisos",
                "https://192.168.0.10/avisos",
                "https://172.20.0.1/avisos",
                "https://169.254.169.254/latest/meta-data", // metadatos de la nube
                "https://100.64.0.1/avisos",
                "https://[::1]/avisos",
                "https://[fd00::1]/avisos",
                "https://usuario:clave@93.184.216.34/avisos",
                "ftp://93.184.216.34/avisos",
                "no es una url"}) {
            assertThatThrownBy(() -> prod.normalize(bad)).as(bad).isInstanceOf(BusinessRuleException.class);
        }
    }

    @Test
    void conElSimuladorSePermiteLocalhost() {
        assertThat(sim.normalize("http://localhost:8090/sim/merchant-hooks/tienda-2"))
                .isEqualTo("http://localhost:8090/sim/merchant-hooks/tienda-2");
    }

    @Test
    void laFirmaDependeDelSecretoDelMomentoYDelCuerpo() {
        String a = WebhookSigner.sign("whsec_a", 1000, "{\"x\":1}");
        assertThat(a).startsWith("v1=").hasSize(3 + 64);
        assertThat(WebhookSigner.sign("whsec_b", 1000, "{\"x\":1}")).isNotEqualTo(a);
        assertThat(WebhookSigner.sign("whsec_a", 1001, "{\"x\":1}")).isNotEqualTo(a);
        assertThat(WebhookSigner.sign("whsec_a", 1000, "{\"x\":2}")).isNotEqualTo(a);
    }
}
