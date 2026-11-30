package bo.nexacreon.gateway.payment;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param commissionRate comision de Nexacreon por pago, como fraccion (0.01 = 1%)
 */
@ConfigurationProperties(prefix = "nexacreon")
public record NexacreonProperties(@DefaultValue("0.01") BigDecimal commissionRate) {
}
