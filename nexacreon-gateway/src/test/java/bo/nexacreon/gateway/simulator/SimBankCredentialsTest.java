package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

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

    /** Reloj que se mueve a mano. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static SimProperties props() {
        return new SimProperties("nexacreon", "secreto", Duration.ofMinutes(5), "", "", "X",
                new SimProperties.Ids(SimProperties.IdMode.RANDOM, 1, 1000, 1, 1000), true);
    }

    @Test
    void losTokensVencidosSeBorranAlEmitirOtros() {
        MutableClock clock = new MutableClock();
        SimBank bank = new SimBank(props(), clock);
        String viejo = bank.issueToken("a", "x").orElseThrow();
        bank.issueToken("b", "x").orElseThrow();
        assertThat(bank.tokenCount()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(6));
        assertThat(bank.isValidToken(viejo)).isFalse();
        assertThat(bank.tokenCount()).isEqualTo(2); // vencidos pero todavia guardados

        String nuevo = bank.issueToken("c", "x").orElseThrow();
        assertThat(bank.tokenCount()).isEqualTo(1);
        assertThat(bank.isValidToken(nuevo)).isTrue();
    }

    @Test
    void alPasarElTopeDeQrSeBorranLosMasViejos() {
        SimBank bank = new SimBank(props(), Clock.systemDefaultZone(), 3, 100);
        long[] ids = new long[5];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = bank.createQr("a", "BOB", BigDecimal.TEN, "g", "", true, LocalDate.now().plusDays(1), "1").id;
        }
        assertThat(bank.qrCount()).isEqualTo(3);
        assertThat(bank.find(ids[0])).isEmpty();
        assertThat(bank.find(ids[1])).isEmpty();
        assertThat(bank.find(ids[4])).isPresent();
    }

    @Test
    void alPasarElTopeDeTokensSeBorranLosMasViejos() {
        MutableClock clock = new MutableClock();
        SimBank bank = new SimBank(props(), clock, 100, 3);
        String primero = bank.issueToken("a", "x").orElseThrow();
        clock.advance(Duration.ofSeconds(1));
        String segundo = bank.issueToken("b", "x").orElseThrow();
        clock.advance(Duration.ofSeconds(1));
        bank.issueToken("c", "x").orElseThrow();
        clock.advance(Duration.ofSeconds(1));
        String ultimo = bank.issueToken("d", "x").orElseThrow();

        assertThat(bank.tokenCount()).isEqualTo(3);
        assertThat(bank.isValidToken(primero)).isFalse();
        assertThat(bank.isValidToken(segundo)).isTrue();
        assertThat(bank.isValidToken(ultimo)).isTrue();
    }

    @Test
    void unaCredencialDeMasDe100CaracteresNoEmiteToken() {
        SimBank bank = new SimBank(props());
        assertThat(bank.issueToken("a".repeat(101), "x")).isEmpty();
        assertThat(bank.issueToken("a", "x".repeat(101))).isEmpty();
        assertThat(bank.issueToken("a".repeat(100), "x".repeat(100))).isPresent();
    }
}
