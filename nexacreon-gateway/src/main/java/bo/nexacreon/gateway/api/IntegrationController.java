package bo.nexacreon.gateway.api;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import bo.nexacreon.gateway.api.dto.MerchantRequests;
import bo.nexacreon.gateway.api.dto.MerchantResponse;
import bo.nexacreon.gateway.api.dto.WebhookDeliveryResponse;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.notify.MerchantNotifier;
import bo.nexacreon.gateway.notify.WebhookDispatcher;
import bo.nexacreon.gateway.security.Actor;
import jakarta.validation.Valid;

/**
 * Integracion con el sistema del comercio: duracion de los QR, direccion de los avisos
 * automaticos, secreto de firma y avisos enviados.
 *   /api/admin/merchants/{id}/...   el administrador, sobre cualquier comercio
 *   /api/panel/merchant/...         el usuario de comercio, sobre el suyo
 */
@RestController
public class IntegrationController {

    /** Respuesta de guardar: el comercio y, si se genero, el secreto (unica vez que se ve). */
    public record IntegrationResponse(MerchantResponse merchant, MerchantService.NewWebhookSecret webhookSecret) {
    }

    private final MerchantService merchants;
    private final MerchantNotifier notifier;
    private final WebhookDispatcher dispatcher;

    public IntegrationController(MerchantService merchants, MerchantNotifier notifier, WebhookDispatcher dispatcher) {
        this.merchants = merchants;
        this.notifier = notifier;
        this.dispatcher = dispatcher;
    }

    // ------------------------------------------------------------------ administrador

    @PutMapping("/api/admin/merchants/{id}/integration")
    public IntegrationResponse adminSave(@PathVariable String id, @Valid @RequestBody MerchantRequests.Integration req) {
        return save(id, req);
    }

    @PostMapping("/api/admin/merchants/{id}/webhook-secret")
    public MerchantService.NewWebhookSecret adminSecret(@PathVariable String id) {
        return merchants.regenerateWebhookSecret(id);
    }

    @PostMapping("/api/admin/merchants/{id}/webhook-test")
    public WebhookDeliveryResponse adminTest(@PathVariable String id) {
        return test(merchants.get(id).getId());
    }

    @GetMapping("/api/admin/merchants/{id}/webhook-deliveries")
    public List<WebhookDeliveryResponse> adminDeliveries(@PathVariable String id) {
        return deliveries(merchants.get(id).getId());
    }

    @PostMapping("/api/admin/merchants/{id}/webhook-deliveries/{deliveryId}/retry")
    public WebhookDeliveryResponse adminRetry(@PathVariable String id, @PathVariable UUID deliveryId) {
        return retry(merchants.get(id).getId(), deliveryId);
    }

    // ------------------------------------------------------------------ usuario de comercio

    @PutMapping("/api/panel/merchant/integration")
    public IntegrationResponse mySave(@Valid @RequestBody MerchantRequests.Integration req) {
        return save(mine(), req);
    }

    @PostMapping("/api/panel/merchant/webhook-secret")
    public MerchantService.NewWebhookSecret mySecret() {
        return merchants.regenerateWebhookSecret(mine());
    }

    @PostMapping("/api/panel/merchant/webhook-test")
    public WebhookDeliveryResponse myTest() {
        return test(mine());
    }

    @GetMapping("/api/panel/merchant/webhook-deliveries")
    public List<WebhookDeliveryResponse> myDeliveries() {
        return deliveries(mine());
    }

    @PostMapping("/api/panel/merchant/webhook-deliveries/{deliveryId}/retry")
    public WebhookDeliveryResponse myRetry(@PathVariable UUID deliveryId) {
        return retry(mine(), deliveryId);
    }

    // ------------------------------------------------------------------ comun

    private static String mine() {
        return Actor.current().requireMerchant(null);
    }

    private IntegrationResponse save(String merchantId, MerchantRequests.Integration req) {
        var r = merchants.updateIntegration(merchantId, req.qrLifetimeMinutes(), req.webhookUrl());
        return new IntegrationResponse(MerchantResponse.of(r.merchant()), r.webhookSecret());
    }

    /** Encola un aviso de prueba y lo envia en el momento, para mostrar el resultado. */
    private WebhookDeliveryResponse test(String merchantId) {
        merchants.get(merchantId);
        var d = notifier.ping(merchantId);
        return WebhookDeliveryResponse.of(dispatcher.deliver(d.getId()));
    }

    private List<WebhookDeliveryResponse> deliveries(String merchantId) {
        return notifier.recent(merchantId).stream().map(WebhookDeliveryResponse::of).toList();
    }

    private WebhookDeliveryResponse retry(String merchantId, UUID deliveryId) {
        var d = notifier.retry(merchantId, deliveryId);
        return WebhookDeliveryResponse.of(dispatcher.deliver(d.getId()));
    }
}
