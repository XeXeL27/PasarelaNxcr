package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class IdSequenceTest {

    @Test
    void randomNoRepiteYQuedaEnElRango() {
        var seq = new SimBank.IdSequence("QR", SimProperties.IdMode.RANDOM, 1, 500);
        Set<Long> vistos = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            long id = seq.next();
            assertThat(id).isBetween(1L, 500L);
            assertThat(vistos.add(id)).as("repetido: %s", id).isTrue();
        }
    }

    @Test
    void randomFallaCuandoSeAgotaElRango() {
        var seq = new SimBank.IdSequence("QR", SimProperties.IdMode.RANDOM, 1, 3);
        seq.next();
        seq.next();
        seq.next();
        assertThatThrownBy(seq::next).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sequentialEmpiezaEnElMinimo() {
        var seq = new SimBank.IdSequence("QR", SimProperties.IdMode.SEQUENTIAL, 100001, 100002);
        assertThat(seq.next()).isEqualTo(100001);
        assertThat(seq.next()).isEqualTo(100002);
        assertThatThrownBy(seq::next).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rangoInvalidoSeRechaza() {
        assertThatThrownBy(() -> new SimProperties.Ids(SimProperties.IdMode.RANDOM, 10, 5, 1, 2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void liberarUnNumeroPermiteVolverAEntregarlo() {
        var seq = new SimBank.IdSequence("QR", SimProperties.IdMode.RANDOM, 1, 1);
        assertThat(seq.next()).isEqualTo(1);
        assertThatThrownBy(seq::next).isInstanceOf(IllegalStateException.class);
        seq.release(1);
        assertThat(seq.next()).isEqualTo(1);
    }
}
