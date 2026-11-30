package bo.nexacreon.gateway.api;

import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import bo.nexacreon.gateway.security.LoginThrottle;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.payment.PaymentNotFoundException;
import bo.nexacreon.gateway.provider.ProviderException;
import bo.nexacreon.gateway.security.UserService;

/**
 * Todos los errores salen con el mismo formato:
 *   {"error": "CODIGO", "message": "texto para mostrar", "fields": {"campo": "error del campo"}}
 * "fields" solo aparece cuando el error es de un campo del formulario.
 */
@RestControllerAdvice
public class ApiErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

    @ExceptionHandler(ProviderException.class)
    ResponseEntity<Map<String, Object>> provider(ProviderException e) {
        log.error("Error del proveedor {}: {}", e.getProviderCode(), e.getMessage());
        return error(HttpStatus.BAD_GATEWAY, "PROVIDER_ERROR", e.getMessage(), null);
    }

    @ExceptionHandler({PaymentNotFoundException.class, NotFoundException.class, NoResourceFoundException.class})
    ResponseEntity<Map<String, Object>> notFound(Exception e) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(f -> fields.putIfAbsent(leaf(f.getField()), f.getDefaultMessage()));
        String first = fields.isEmpty() ? "Datos invalidos" : fields.entrySet().iterator().next().getValue();
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                fields.size() > 1 ? "Revise los campos marcados" : first, fields);
    }

    @ExceptionHandler(BusinessRuleException.class)
    ResponseEntity<Map<String, Object>> rule(BusinessRuleException e) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_RULE", e.getMessage(),
                e.getFields().isEmpty() ? null : e.getFields());
    }

    @ExceptionHandler(UserService.BadCredentialsException.class)
    ResponseEntity<Map<String, Object>> badCredentials(UserService.BadCredentialsException e) {
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", e.getMessage(), null);
    }

    @ExceptionHandler(LoginThrottle.TooManyAttemptsException.class)
    ResponseEntity<Map<String, Object>> tooMany(LoginThrottle.TooManyAttemptsException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()))
                .body(body("TOO_MANY_ATTEMPTS", e.getMessage(), null));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, Object>> forbidden(AccessDeniedException e) {
        log.warn("Acceso denegado: {}", e.getMessage());
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "No tiene permiso para esta accion.", null);
    }

    @ExceptionHandler({IllegalArgumentException.class, MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> badRequest(Exception e) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", e.getMessage(), null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "El cuerpo de la peticion no es valido", null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, Object>> method(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", e.getMessage(), null);
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String, Object>> conflict(IllegalStateException e) {
        return error(HttpStatus.CONFLICT, "INVALID_STATE", e.getMessage(), null);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Map<String, Object>> concurrent(ObjectOptimisticLockingFailureException e) {
        return error(HttpStatus.CONFLICT, "CONCURRENT_UPDATE",
                "Otra persona modifico este registro al mismo tiempo. Vuelva a abrirlo e intente de nuevo.", null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> integrity(DataIntegrityViolationException e) {
        log.warn("Violacion de integridad: {}", e.getMostSpecificCause().getMessage());
        return error(HttpStatus.CONFLICT, "DUPLICATE", "Ya existe un registro con esos datos", null);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> unexpected(Exception e) {
        log.error("Error inesperado", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Ocurrio un error interno", null);
    }

    /** "profile.taxId" -> "taxId": el panel marca el campo por su nombre. */
    private static String leaf(String path) {
        int i = path.lastIndexOf('.');
        return i < 0 ? path : path.substring(i + 1);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message,
                                                             Map<String, String> fields) {
        return ResponseEntity.status(status).body(body(code, message, fields));
    }

    private static Map<String, Object> body(String code, String message, Map<String, String> fields) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", code);
        body.put("message", message == null ? "" : message);
        if (fields != null) {
            body.put("fields", fields);
        }
        return body;
    }
}
