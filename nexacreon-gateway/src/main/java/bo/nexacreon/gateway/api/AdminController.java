package bo.nexacreon.gateway.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import bo.nexacreon.gateway.api.dto.MerchantRequests;
import bo.nexacreon.gateway.api.dto.MerchantResponse;
import bo.nexacreon.gateway.api.dto.SettlementResponse;
import bo.nexacreon.gateway.api.dto.UserResponse;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.merchant.MerchantStatus;
import bo.nexacreon.gateway.security.Actor;
import bo.nexacreon.gateway.security.UserService;
import bo.nexacreon.gateway.settlement.SettlementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Solo ADMIN: comercios, sus accesos y las liquidaciones. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final MerchantService merchants;
    private final UserService users;
    private final SettlementService settlements;

    public AdminController(MerchantService merchants, UserService users, SettlementService settlements) {
        this.merchants = merchants;
        this.users = users;
        this.settlements = settlements;
    }

    // ------------------------------------------------------------------ comercios

    @GetMapping("/merchants")
    public List<MerchantResponse> list() {
        return merchants.list().stream().map(MerchantResponse::of).toList();
    }

    @GetMapping("/merchants/{id}")
    public MerchantResponse get(@PathVariable String id) {
        return MerchantResponse.of(merchants.get(id));
    }

    @PostMapping("/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    public MerchantResponse create(@Valid @RequestBody MerchantRequests.Create req) {
        return MerchantResponse.of(merchants.create(req.profile().toData(),
                req.bankAccount() == null ? null : req.bankAccount().toData()));
    }

    @PutMapping("/merchants/{id}")
    public MerchantResponse update(@PathVariable String id, @Valid @RequestBody MerchantRequests.Profile req) {
        return MerchantResponse.of(merchants.updateProfile(id, req.toData()));
    }

    @PutMapping("/merchants/{id}/bank-account")
    public MerchantResponse bank(@PathVariable String id, @Valid @RequestBody MerchantRequests.Bank req) {
        return MerchantResponse.of(merchants.updateBankAccount(id, req.toData()));
    }

    @PutMapping("/merchants/{id}/bank-credentials")
    public MerchantResponse bankCredentials(@PathVariable String id, @Valid @RequestBody MerchantRequests.BankCredentials req) {
        return MerchantResponse.of(merchants.updateProviderCredentials(id, new MerchantService.ProviderCredentialsData(
                req.accountId(), req.authorizationId(), req.destinationAccountId())));
    }

    @PostMapping("/merchants/{id}/suspend")
    public MerchantResponse suspend(@PathVariable String id) {
        return MerchantResponse.of(merchants.setStatus(id, MerchantStatus.SUSPENDED));
    }

    @PostMapping("/merchants/{id}/activate")
    public MerchantResponse activate(@PathVariable String id) {
        return MerchantResponse.of(merchants.setStatus(id, MerchantStatus.ACTIVE));
    }

    /** Baja logica: el comercio y sus cobros se conservan, pero ya no opera ni aparece en listas. */
    @PostMapping("/merchants/{id}/deactivate")
    public MerchantResponse deactivate(@PathVariable String id) {
        return MerchantResponse.of(merchants.setStatus(id, MerchantStatus.INACTIVE));
    }

    @PostMapping("/merchants/{id}/api-key")
    public MerchantService.NewApiKey apiKey(@PathVariable String id) {
        return merchants.regenerateApiKey(id);
    }

    // ------------------------------------------------------------------ usuarios de comercio

    @GetMapping("/merchants/{id}/users")
    public List<UserResponse> users(@PathVariable String id) {
        merchants.get(id);
        return users.usersOfMerchant(id).stream().map(UserResponse::of).toList();
    }

    @PostMapping("/merchants/{id}/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createUser(@PathVariable String id, @Valid @RequestBody MerchantRequests.NewUser req) {
        merchants.get(id);
        return UserResponse.of(users.createMerchantUser(id, req.username(), req.fullName(), req.password()));
    }

    @PostMapping("/users/{id}/enable")
    public UserResponse enable(@PathVariable UUID id) {
        return UserResponse.of(users.setActive(id, true, Actor.current().username()));
    }

    @PostMapping("/users/{id}/disable")
    public UserResponse disable(@PathVariable UUID id) {
        return UserResponse.of(users.setActive(id, false, Actor.current().username()));
    }

    @PostMapping("/users/{id}/password")
    public UserResponse resetPassword(@PathVariable UUID id, @Valid @RequestBody MerchantRequests.Password req) {
        return UserResponse.of(users.resetPassword(id, req.password()));
    }

    // ------------------------------------------------------------------ liquidaciones

    public record GenerateSettlement(@NotBlank(message = "Elija el comercio") String merchantId, LocalDate cutoffDate) {
    }

    public record CompleteSettlement(@NotBlank(message = "Ingrese el numero de la transferencia") @Size(max = 100) String transferReference,
                                     @Size(max = 200) String notes) {
    }

    public record CancelSettlement(@Size(max = 200) String notes) {
    }

    @PostMapping("/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    public List<SettlementResponse> generate(@Valid @RequestBody GenerateSettlement req) {
        return settlements.generate(req.merchantId(), req.cutoffDate(), Actor.current().username()).stream()
                .map(s -> SettlementResponse.of(s, null)).toList();
    }

    @PostMapping("/settlements/{id}/complete")
    public SettlementResponse complete(@PathVariable UUID id, @Valid @RequestBody CompleteSettlement req) {
        return SettlementResponse.of(settlements.complete(id, req.transferReference(), req.notes(),
                Actor.current().username()), null);
    }

    @PostMapping("/settlements/{id}/cancel")
    public SettlementResponse cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) CancelSettlement req) {
        return SettlementResponse.of(settlements.cancel(id, req == null ? null : req.notes()), null);
    }
}
