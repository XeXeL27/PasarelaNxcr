package bo.nexacreon.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NexacreonGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(NexacreonGatewayApplication.class, args);
    }
}
