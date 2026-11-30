package bo.nexacreon.gateway.simulator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Imita las rutas de la API QR del banco, bajo /sim/bank:
 *   /sim/bank/ClientAuthentication.API/api/v1/auth/token
 *   /sim/bank/QRSimple.API/api/v1/main/getQRWithImageAsync
 *   /sim/bank/QRSimple.API/api/v1/main/getQRStatusAsync
 *   /sim/bank/QRSimple.API/api/v1/main/CancelQRByIdAsync
 *
 * No pide sesion de la pasarela: autentica con su propio token (ver SimulatorSecurityConfig).
 */
@RestController
@RequestMapping("/sim/bank")
@ConditionalOnSimulator
public class SimulatedBankController {

    private static final String QR_NOT_FOUND = "QR no encontrado";

    private final SimBank bank;
    private final Clock clock;

    public SimulatedBankController(SimBank bank, Clock clock) {
        this.bank = bank;
        this.clock = clock;
    }

    @PostMapping("/ClientAuthentication.API/api/v1/auth/token")
    public ResponseEntity<Map<String, Object>> token(@RequestBody Map<String, Object> body) {
        return bank.issueToken(str(body, "accountId"), str(body, "authorizationId"))
                .map(t -> ResponseEntity.ok(Map.<String, Object>of("success", true, "message", t)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "Credenciales invalidas")));
    }

    @PostMapping("/QRSimple.API/api/v1/main/getQRWithImageAsync")
    public ResponseEntity<Map<String, Object>> generate(@RequestHeader(value = "Authorization", required = false) String auth,
                                                        @RequestBody Map<String, Object> body) {
        if (!authorized(auth)) {
            return unauthorized();
        }
        String currency = str(body, "currency").toUpperCase();
        String gloss = str(body, "gloss");
        BigDecimal amount;
        LocalDate expiration;
        try {
            String rawAmount = str(body, "amount");
            if (rawAmount.length() > 40) {
                return fail("Monto o fecha de expiracion invalidos");
            }
            amount = new BigDecimal(rawAmount);
            expiration = LocalDate.parse(str(body, "expirationDate"));
        } catch (Exception e) {
            return fail("Monto o fecha de expiracion invalidos");
        }
        // Antes de cualquier toPlainString: un exponente enorme (1E999999999) armaria un texto gigante.
        if (amount.scale() > 2 || (long) amount.precision() - amount.scale() > 12) {
            return fail("El monto admite hasta 12 enteros y 2 decimales");
        }
        if (amount.signum() <= 0) {
            return fail("El monto debe ser mayor a cero");
        }
        if (!currency.equals("BOB") && !currency.equals("USD")) {
            return fail("Moneda invalida");
        }
        if (gloss.isBlank()) {
            return fail("La glosa es obligatoria");
        }
        if (gloss.length() > SimBank.MAX_TEXT || str(body, "additionalData").length() > SimBank.MAX_TEXT) {
            return fail("La glosa y los datos adicionales admiten hasta " + SimBank.MAX_TEXT + " caracteres");
        }
        if (expiration.isBefore(LocalDate.now(clock))) {
            return fail("La fecha de expiracion ya paso");
        }
        if (str(body, "destinationAccountId").length() > SimBank.MAX_ID_TEXT) {
            return fail("La cuenta destino admite hasta " + SimBank.MAX_ID_TEXT + " caracteres");
        }
        boolean singleUse = !"false".equalsIgnoreCase(str(body, "singleUse"));

        String account = bank.accountOf(auth.substring(7).trim()).orElse("");
        SimBank.SimQr qr = bank.createQr(account, currency, amount, gloss, str(body, "additionalData"), singleUse,
                expiration, str(body, "destinationAccountId"));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("id", qr.id);
        res.put("qr", qr.imageBase64);
        res.put("success", true);
        res.put("message", "");
        return ResponseEntity.ok(res);
    }

    @PostMapping("/QRSimple.API/api/v1/main/getQRStatusAsync")
    public ResponseEntity<Map<String, Object>> status(@RequestHeader(value = "Authorization", required = false) String auth,
                                                      @RequestBody Map<String, Object> body) {
        if (!authorized(auth)) {
            return unauthorized();
        }
        Long id = qrId(body);
        if (id == null) {
            return fail("qrId invalido");
        }
        return ownedQr(auth, id)
                .map(qr -> {
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("id", qr.id);
                    res.put("statusId", qr.statusId);
                    res.put("voucherId", qr.voucherId == null ? "" : qr.voucherId);
                    res.put("expirationDate", qr.expirationDate.toString());
                    res.put("success", true);
                    res.put("message", qr.cancelled ? "QR anulado" : "");
                    return ResponseEntity.ok(res);
                })
                .orElseGet(() -> fail(QR_NOT_FOUND));
    }

    @PostMapping("/QRSimple.API/api/v1/main/CancelQRByIdAsync")
    public ResponseEntity<Map<String, Object>> cancel(@RequestHeader(value = "Authorization", required = false) String auth,
                                                      @RequestBody Map<String, Object> body) {
        if (!authorized(auth)) {
            return unauthorized();
        }
        Long id = qrId(body);
        if (id == null) {
            return fail("qrId invalido");
        }
        if (ownedQr(auth, id).isEmpty()) {
            return fail(QR_NOT_FOUND);
        }
        try {
            bank.cancel(id);
            return ResponseEntity.ok(Map.of("success", true, "message", "QR anulado"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return fail(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- utilidades

    /**
     * El QR solo existe para la cuenta que lo genero: con el token de otra cuenta la respuesta es la
     * misma que si el QR no existiera (no se revela que existe).
     */
    private Optional<SimBank.SimQr> ownedQr(String auth, long id) {
        String account = bank.accountOf(auth.substring(7).trim()).orElse("");
        return bank.find(id).filter(qr -> qr.accountId.equals(account));
    }

    private boolean authorized(String header) {
        return header != null && header.startsWith("Bearer ") && bank.isValidToken(header.substring(7).trim());
    }

    private static ResponseEntity<Map<String, Object>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("success", false, "message", "Token invalido o vencido"));
    }

    /** Errores de negocio: el simulador responde 200 con success=false. */
    private static ResponseEntity<Map<String, Object>> fail(String message) {
        return ResponseEntity.ok(Map.of("success", false, "message", message));
    }

    private static Long qrId(Map<String, Object> body) {
        try {
            return Long.parseLong(str(body, "qrId"));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
}
