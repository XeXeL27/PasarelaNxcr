package bo.nexacreon.gateway.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import bo.nexacreon.gateway.api.dto.CreateQrPaymentRequest;
import bo.nexacreon.gateway.api.dto.PaymentResponse;
import bo.nexacreon.gateway.payment.Payment;
import bo.nexacreon.gateway.payment.PaymentService;
import bo.nexacreon.gateway.payment.PaymentStatus;
import bo.nexacreon.gateway.security.Actor;
import jakarta.validation.Valid;

/**
 * API para la tienda del comercio. Se autentica con la cabecera X-Api-Key
 * (se genera en el panel); cada clave solo ve los cobros de su comercio.
 */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping("/qr")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse createQr(@Valid @RequestBody CreateQrPaymentRequest req) {
        Payment p = service.createQrPayment(Actor.current().merchantId(), new PaymentService.CreateQrPayment(
                req.externalReference(), req.amount(), req.currency(), req.description(), req.expiresInMinutes(), "BNB"));
        return PaymentResponse.of(p, true);
    }

    @GetMapping
    public List<PaymentResponse> list(@RequestParam(required = false) PaymentStatus status,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(new PaymentService.PaymentFilter(Actor.current().merchantId(), status, from, to, null))
                .stream().map(p -> PaymentResponse.of(p, false)).toList();
    }

    /** Estado de un pago. Con refresh=true consulta al banco si aun esta pendiente. */
    @GetMapping("/{id}")
    public PaymentResponse get(@PathVariable UUID id,
                               @RequestParam(defaultValue = "false") boolean refresh,
                               @RequestParam(defaultValue = "false") boolean includeQr) {
        return PaymentResponse.of(service.get(id, Actor.current().merchantId(), refresh), includeQr);
    }

    @PostMapping("/{id}/cancel")
    public PaymentResponse cancel(@PathVariable UUID id) {
        return PaymentResponse.of(service.cancel(id, Actor.current().merchantId()), false);
    }
}
