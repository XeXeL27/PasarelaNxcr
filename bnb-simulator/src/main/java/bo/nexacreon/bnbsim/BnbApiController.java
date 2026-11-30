package bo.nexacreon.bnbsim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Imita las rutas de la API QR del BNB:
 *   /ClientAuthentication.API/api/v1/auth/token
 *   /QRSimple.API/api/v1/main/getQRWithImageAsync
 *   /QRSimple.API/api/v1/main/getQRStatusAsync
 *   /QRSimple.API/api/v1/main/CancelQRByIdAsync
 */
@RestController
public class BnbApiController {

    private final SimBank bank;

    public BnbApiController(SimBank bank) {
        this.bank = bank;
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
            amount = new BigDecimal(str(body, "amount"));
            expiration = LocalDate.parse(str(body, "expirationDate"));
        } catch (Exception e) {
            return fail("Monto o fecha de expiracion invalidos");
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
        if (expiration.isBefore(LocalDate.now())) {
            return fail("La fecha de expiracion ya paso");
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
        return bank.find(id)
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
                .orElseGet(() -> fail("QR no encontrado"));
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
        try {
            bank.cancel(id);
            return ResponseEntity.ok(Map.of("success", true, "message", "QR anulado"));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return fail(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- utilidades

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
