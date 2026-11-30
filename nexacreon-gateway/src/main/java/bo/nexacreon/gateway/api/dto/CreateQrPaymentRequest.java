package bo.nexacreon.gateway.api.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** merchantId solo lo usa el admin desde el panel; para un comercio se ignora. */
public record CreateQrPaymentRequest(
        @Size(max = 64) String merchantId,
        @NotBlank(message = "Ingrese la referencia") @Size(max = 100) String externalReference,
        @NotNull(message = "Ingrese el monto") @DecimalMin(value = "0.10", message = "El monto minimo es 0.10")
        @DecimalMax(value = "100000.00", message = "El monto maximo es 100000.00")
        @Digits(integer = 12, fraction = 2, message = "Maximo 2 decimales") BigDecimal amount,
        @Pattern(regexp = "BOB|USD", message = "Moneda BOB o USD") String currency,
        @NotBlank(message = "Ingrese la descripcion") @Size(max = 60) String description,
        /** Minutos hasta que el QR se anula solo; sin valor = lo configurado para el comercio. Maximo un dia. */
        @Min(value = 1, message = "Minimo 1 minuto")
        @Max(value = 1440, message = "Maximo 1 dia (1440 minutos)") Integer expiresInMinutes) {
}
