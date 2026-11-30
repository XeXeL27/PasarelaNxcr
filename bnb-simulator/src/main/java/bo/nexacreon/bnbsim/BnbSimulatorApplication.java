package bo.nexacreon.bnbsim;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Simulador local de la API QR del BNB. NO es el banco: sirve para desarrollar
 * Nexacreon sin credenciales reales. Imita las mismas rutas y formatos JSON.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BnbSimulatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(BnbSimulatorApplication.class, args);
    }
}
