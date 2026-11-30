package bo.nexacreon.gateway.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class SimulatorEnvironmentPostProcessorTest {

    private static final String KEY = SimulatorEnvironmentPostProcessor.INTERNAL_KEY;

    private final SimulatorEnvironmentPostProcessor processor = new SimulatorEnvironmentPostProcessor();

    @Test
    void conElSimuladorGeneraUnaClaveAleatoriaDe32BytesYCompletaLasCredencialesVacias() {
        MockEnvironment a = new MockEnvironment().withProperty("nexacreon.bank.environment", "SIMULATOR")
                .withProperty("nexacreon.bank.account-id", "")
                .withProperty("nexacreon.simulator.account-id", "cuenta-sim")
                .withProperty("nexacreon.simulator.authorization-id", "clave-sim");
        MockEnvironment b = new MockEnvironment().withProperty("nexacreon.bank.environment", "SIMULATOR");

        processor.postProcessEnvironment(a, null);
        processor.postProcessEnvironment(b, null);

        assertThat(a.getProperty(KEY)).matches("[0-9a-f]{64}");
        assertThat(a.getProperty(KEY)).isNotEqualTo(b.getProperty(KEY));
        assertThat(a.getProperty("nexacreon.bank.account-id")).isEqualTo("cuenta-sim");
        assertThat(a.getProperty("nexacreon.bank.authorization-id")).isEqualTo("clave-sim");
    }

    @Test
    void noPisaLasCredencialesNiLaClaveYaConfiguradas() {
        MockEnvironment env = new MockEnvironment().withProperty("nexacreon.bank.environment", "SIMULATOR")
                .withProperty("nexacreon.bank.account-id", "propia")
                .withProperty(KEY, "fija");

        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("nexacreon.bank.account-id")).isEqualTo("propia");
        assertThat(env.getProperty(KEY)).isEqualTo("fija");
    }

    @Test
    void conElBancoRealONingunAmbienteNoHaceNada() {
        MockEnvironment test = new MockEnvironment().withProperty("nexacreon.bank.environment", "TEST");
        MockEnvironment none = new MockEnvironment().withProperty("nexacreon.bank.environment", "");

        processor.postProcessEnvironment(test, null);
        processor.postProcessEnvironment(none, null);

        assertThat(test.getProperty(KEY)).isNull();
        assertThat(test.getProperty("nexacreon.bank.account-id")).isNull();
        assertThat(none.getProperty(KEY)).isNull();
    }
}
