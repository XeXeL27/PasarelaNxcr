package bo.nexacreon.gateway.api;

import java.math.BigDecimal;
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
import bo.nexacreon.gateway.api.dto.MerchantResponse;
import bo.nexacreon.gateway.api.dto.PaymentResponse;
import bo.nexacreon.gateway.api.dto.SettlementResponse;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.payment.PaymentService;
import bo.nexacreon.gateway.payment.PaymentStatus;
import bo.nexacreon.gateway.provider.bank.BankEnvironment;
import bo.nexacreon.gateway.provider.bank.BankProperties;
import bo.nexacreon.gateway.security.Actor;
import bo.nexacreon.gateway.settlement.SettlementService;
import jakarta.validation.Valid;

/**
 * Panel: lo que ven admin y comercios. Un comercio siempre queda limitado a lo suyo
 * (se ignora el merchantId que mande); el admin puede filtrar por comercio o ver todo.
 */
@RestController
@RequestMapping("/api/panel")
public class PanelController {

    private final PaymentService payments;
    private final SettlementService settlements;
    private final MerchantService merchants;
    private final BankProperties bank;

    public PanelController(PaymentService payments, SettlementService settlements, MerchantService merchants,
                           BankProperties bank) {
        this.payments = payments;
        this.settlements = settlements;
        this.merchants = merchants;
        this.bank = bank;
    }

    public record SystemInfo(BankEnvironment bankEnvironment, boolean simulator, BigDecimal defaultCommissionPercent) {
    }

    @GetMapping("/system")
    public SystemInfo system() {
        return new SystemInfo(bank.environment(), bank.environment() == BankEnvironment.SIMULATOR,
                merchants.defaultCommissionPercent());
    }

    @GetMapping("/summary")
    public List<PaymentService.CurrencySummary> summary(
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate t = to == null ? LocalDate.now() : to;
        LocalDate f = from == null ? t.withDayOfMonth(1) : from;
        return payments.summary(Actor.current().scopeMerchant(merchantId), f, t);
    }

    // ------------------------------------------------------------------ cobros

    @GetMapping("/payments")
    public List<PaymentResponse> list(@RequestParam(required = false) String merchantId,
                                      @RequestParam(required = false) PaymentStatus status,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return payments.list(new PaymentService.PaymentFilter(Actor.current().scopeMerchant(merchantId), status, from, to, null))
                .stream().map(p -> PaymentResponse.of(p, false)).toList();
    }

    @PostMapping("/payments/qr")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse create(@Valid @RequestBody CreateQrPaymentRequest req) {
        String merchantId = Actor.current().requireMerchant(req.merchantId());
        return PaymentResponse.of(payments.createQrPayment(merchantId, new PaymentService.CreateQrPayment(
                req.externalReference(), req.amount(), req.currency(), req.description(), req.expiresInMinutes(), null)), true);
    }

    @GetMapping("/payments/{id}")
    public PaymentResponse get(@PathVariable UUID id,
                               @RequestParam(defaultValue = "false") boolean refresh,
                               @RequestParam(defaultValue = "false") boolean includeQr) {
        return PaymentResponse.of(payments.get(id, Actor.current().scopeMerchant(null), refresh), includeQr);
    }

    @PostMapping("/payments/{id}/cancel")
    public PaymentResponse cancel(@PathVariable UUID id) {
        return PaymentResponse.of(payments.cancel(id, Actor.current().scopeMerchant(null)), false);
    }

    // ------------------------------------------------------------------ liquidaciones

    @GetMapping("/settlements")
    public List<SettlementResponse> settlements(@RequestParam(required = false) String merchantId) {
        return settlements.list(Actor.current().scopeMerchant(merchantId)).stream()
                .map(s -> SettlementResponse.of(s, null)).toList();
    }

    @GetMapping("/settlements/{id}")
    public SettlementResponse settlement(@PathVariable UUID id) {
        var s = settlements.get(id, Actor.current().scopeMerchant(null));
        return SettlementResponse.of(s, settlements.payments(s).stream().map(p -> PaymentResponse.of(p, false)).toList());
    }

    // ------------------------------------------------------------------ mi comercio (usuario de comercio)

    @GetMapping("/merchant")
    public MerchantResponse myMerchant() {
        return MerchantResponse.of(merchants.get(Actor.current().requireMerchant(null)));
    }

    @PostMapping("/merchant/api-key")
    public MerchantService.NewApiKey regenerateMyApiKey() {
        return merchants.regenerateApiKey(Actor.current().requireMerchant(null));
    }
}
