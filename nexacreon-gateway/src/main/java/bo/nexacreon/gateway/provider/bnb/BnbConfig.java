package bo.nexacreon.gateway.provider.bnb;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class BnbConfig {

    private static final Logger log = LoggerFactory.getLogger(BnbConfig.class);

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    RestClient bnbRestClient(RestClient.Builder builder, BnbProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.connectTimeout());
        factory.setReadTimeout(props.readTimeout());

        log.info("Conector BNB: ambiente={} url={}", props.environment(), props.resolvedBaseUrl());
        if (props.environment() == BnbEnvironment.PROD) {
            log.warn("Conector BNB en PRODUCCION: los QR generados cobran dinero real");
        }

        return builder
                .baseUrl(props.resolvedBaseUrl())
                .requestFactory(factory)
                .build();
    }

    @Bean
    BnbQrProvider bnbQrProvider(RestClient bnbRestClient, BnbProperties props, ObjectMapper mapper, Clock clock) {
        return new BnbQrProvider(bnbRestClient, props, mapper, clock);
    }
}
