package bo.nexacreon.gateway.api;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.ObjectMapper;

import bo.nexacreon.gateway.provider.bnb.BnbEnvironment;
import bo.nexacreon.gateway.provider.bnb.BnbProperties;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Pasa al simulador BNB los controles de prueba del panel (/sim/...), para que el panel use un
 * solo puerto. Solo existe con nexacreon.bnb.environment=SIMULATOR y solo para las rutas de
 * control conocidas. Permisos en SecurityConfig: pagar un QR, cualquier usuario con sesion;
 * el resto, ADMIN.
 */
@RestController
public class SimulatorProxyController {

    private static final Pattern ALLOWED =
            Pattern.compile("^/sim/(qr|qr/\\d{1,19}/(pay|expire|resend-webhook)|tokens/revoke|merchant-hooks)$");

    private final BnbProperties bnb;
    private final ObjectMapper mapper;
    private final RestClient http;

    public SimulatorProxyController(BnbProperties bnb, ObjectMapper mapper) {
        this.bnb = bnb;
        this.mapper = mapper;
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @RequestMapping(path = "/sim/**", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> forward(HttpServletRequest request, @RequestBody(required = false) String body)
            throws IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (bnb.environment() != BnbEnvironment.SIMULATOR || !ALLOWED.matcher(path).matches()) {
            return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Ruta del simulador no disponible");
        }
        try {
            RestClient.RequestBodySpec req = http.method(HttpMethod.valueOf(request.getMethod()))
                    .uri(bnb.resolvedBaseUrl() + path)
                    .contentType(MediaType.APPLICATION_JSON);
            if (body != null && !body.isBlank()) {
                req.body(body);
            }
            return req.exchange((rq, rs) -> ResponseEntity.status(rs.getStatusCode())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new String(rs.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
        } catch (RestClientException e) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "SIMULATOR_DOWN",
                    "El simulador BNB no responde en " + bnb.resolvedBaseUrl());
        }
    }

    private ResponseEntity<String> error(HttpStatus status, String code, String message) throws IOException {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body(mapper.writeValueAsString(Map.of("error", code, "message", message)));
    }
}
