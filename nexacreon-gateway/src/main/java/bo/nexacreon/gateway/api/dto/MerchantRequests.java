package bo.nexacreon.gateway.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import bo.nexacreon.gateway.merchant.QrLifetime;

import java.math.BigDecimal;

import bo.nexacreon.gateway.common.Patterns;
import bo.nexacreon.gateway.merchant.BankAccountType;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.merchant.SettlementMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Requests del ABM de comercios. Los largos coinciden con las columnas de la base. */
public final class MerchantRequests {

    private MerchantRequests() {
    }

    public record Profile(
            @NotBlank(message = "Ingrese el nombre comercial") @Size(max = 100)
            @Pattern(regexp = Patterns.BUSINESS_NAME, message = "Solo letras, numeros y . , & -") String tradeName,
            @NotBlank(message = "Ingrese la razon social") @Size(max = 150)
            @Pattern(regexp = Patterns.BUSINESS_NAME, message = "Solo letras, numeros y . , & -") String legalName,
            @NotBlank(message = "Ingrese el NIT") @Size(min = 5, max = 15, message = "Entre 5 y 15 digitos")
            @Pattern(regexp = Patterns.DIGITS, message = "Solo digitos") String taxId,
            @NotBlank(message = "Ingrese el nombre del contacto") @Size(max = 100)
            @Pattern(regexp = Patterns.PERSON_NAME, message = "Solo letras") String contactName,
            @NotBlank(message = "Ingrese el correo") @Size(max = 120) @Email(message = "Correo no valido")
            @Pattern(regexp = Patterns.NO_SPACES, message = "Sin espacios") String email,
            @NotBlank(message = "Ingrese el telefono") @Size(min = 7, max = 15, message = "Entre 7 y 15 digitos")
            @Pattern(regexp = Patterns.DIGITS, message = "Solo digitos") String phone,
            @NotNull(message = "Ingrese la comision") @DecimalMin(value = "0.00") @DecimalMax(value = "20.00", message = "Maximo 20%")
            @Digits(integer = 2, fraction = 2) BigDecimal commissionPercent,
            @NotNull(message = "Elija el modo de liquidacion") SettlementMode settlementMode,
            @Min(value = QrLifetime.MIN_MINUTES, message = "Minimo 5 minutos")
            @Max(value = QrLifetime.MAX_MINUTES, message = "Maximo 1 dia") Integer qrLifetimeMinutes) {

        public MerchantService.ProfileData toData() {
            return new MerchantService.ProfileData(tradeName, legalName, taxId, contactName, email, phone,
                    commissionPercent, settlementMode, qrLifetimeMinutes);
        }
    }

    /** Integracion con el sistema del comercio: duracion de los QR y direccion de aviso (vacia = sin aviso). */
    public record Integration(
            @NotNull(message = "Elija la duracion del QR")
            @Min(value = QrLifetime.MIN_MINUTES, message = "Minimo 5 minutos")
            @Max(value = QrLifetime.MAX_MINUTES, message = "Maximo 1 dia") Integer qrLifetimeMinutes,
            @Size(max = 500, message = "Maximo 500 caracteres") String webhookUrl) {
    }

    public record Bank(
            @NotBlank(message = "Elija el banco") @Size(max = 60) String bankName,
            @NotNull(message = "Elija el tipo de cuenta") BankAccountType accountType,
            @NotBlank(message = "Ingrese el numero de cuenta") @Size(min = 6, max = 20, message = "Entre 6 y 20 digitos")
            @Pattern(regexp = Patterns.DIGITS, message = "Solo digitos") String accountNumber,
            @NotBlank(message = "Ingrese el titular") @Size(max = 120)
            @Pattern(regexp = Patterns.BUSINESS_NAME, message = "Solo letras, numeros y . , & -") String holderName,
            @NotBlank(message = "Ingrese el documento del titular") @Size(max = 20)
            @Pattern(regexp = Patterns.DOCUMENT, message = "CI o NIT, con complemento opcional (1234567-1B)") String holderDocument,
            @NotBlank(message = "Elija la moneda") @Pattern(regexp = "BOB|USD") String currency) {

        public MerchantService.BankAccountData toData() {
            return new MerchantService.BankAccountData(bankName, accountType, accountNumber, holderName, holderDocument,
                    currency);
        }
    }

    /** Alta: datos generales y, opcionalmente, la cuenta bancaria. */
    public record Create(@Valid @NotNull Profile profile, @Valid Bank bankAccount) {
    }

    public record BankCredentials(
            @NotBlank(message = "Ingrese el accountId del banco") @Size(max = 100)
            @Pattern(regexp = Patterns.NO_SPACES, message = "Sin espacios") String accountId,
            @Size(max = 200) String authorizationId,
            @NotBlank @Pattern(regexp = "1|2", message = "Cuenta destino 1 o 2") String destinationAccountId) {
    }

    public record NewUser(
            @NotBlank(message = "Ingrese el usuario") @Pattern(regexp = Patterns.USERNAME,
                    message = "De 4 a 50: letras sin tilde, numeros, punto, guion y guion bajo") String username,
            @NotBlank(message = "Ingrese el nombre") @Size(max = 100)
            @Pattern(regexp = Patterns.PERSON_NAME, message = "Solo letras") String fullName,
            @NotBlank(message = "Ingrese la contrasena") @Size(min = 8, max = 72, message = "Entre 8 y 72 caracteres") String password) {
    }

    public record Password(
            @NotBlank(message = "Ingrese la contrasena") @Size(min = 8, max = 72, message = "Entre 8 y 72 caracteres") String password) {
    }
}
