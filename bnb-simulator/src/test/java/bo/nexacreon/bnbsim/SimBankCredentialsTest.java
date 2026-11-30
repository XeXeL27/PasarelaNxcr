package bo.nexacreon.bnbsim;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class SimBankCredentialsTest {

    private static SimBank bank(boolean acceptAny) {
        return new SimBank(new SimProperties("nexacreon", "secreto", Duration.ofMinutes(5), "", "", "X",
                new SimProperties.Ids(SimProperties.IdMode.RANDOM, 1, 1000, 1, 1000), acceptAny));
    }

    @Test
    void aceptaCredencialesDeComerciosYRecuerdaLaCuentaDelQr() {
        SimBank bank = bank(true);
        String token = bank.issueToken("comercio-x", "clave-x").orElseThrow();
        assertThat(bank.accountOf(token)).contains("comercio-x");

        SimBank.SimQr qr = bank.createQr(bank.accountOf(token).orElseThrow(), "BOB", BigDecimal.TEN, "g", "", true,
                LocalDate.now().plusDays(1), "1");
        assertThat(qr.accountId).isEqualTo("comercio-x");

        assertThat(bank.issueToken("", "clave")).isEmpty();
    }

    @Test
    void sinAcceptAnySoloAceptaLaCuentaDeNexacreon() {
        SimBank bank = bank(false);
        assertThat(bank.issueToken("comercio-x", "clave-x")).isEmpty();
        assertThat(bank.issueToken("nexacreon", "secreto")).isPresent();
    }
}
