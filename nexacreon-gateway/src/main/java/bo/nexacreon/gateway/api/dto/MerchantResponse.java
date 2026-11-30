package bo.nexacreon.gateway.api.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

import bo.nexacreon.gateway.merchant.BankAccount;
import bo.nexacreon.gateway.merchant.BankAccountType;
import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantStatus;
import bo.nexacreon.gateway.merchant.SettlementMode;

/** Ficha del comercio. Nunca incluye la clave del banco ni la API key completa. */
public record MerchantResponse(
        String id,
        String tradeName,
        String legalName,
        String taxId,
        String contactName,
        String email,
        String phone,
        MerchantStatus status,
        BigDecimal commissionPercent,
        SettlementMode settlementMode,
        Bank bankAccount,
        BankCredentials bankCredentials,
        ApiKey apiKey,
        int qrLifetimeMinutes,
        Webhook webhook,
        Instant createdAt,
        Instant updatedAt) {

    public record Bank(String bankName, BankAccountType accountType, String accountNumber, String holderName,
                       String holderDocument, String currency) {
    }

    public record BankCredentials(boolean configured, String accountId, String destinationAccountId) {
    }

    public record ApiKey(boolean configured, String prefix, Instant createdAt) {
    }

    /** Aviso automatico: la direccion y si tiene secreto (el secreto nunca sale). */
    public record Webhook(String url, boolean secretConfigured, Instant secretCreatedAt) {
    }

    public static MerchantResponse of(Merchant m) {
        BankAccount b = m.getBankAccount();
        return new MerchantResponse(m.getId(), m.getTradeName(), m.getLegalName(), m.getTaxId(), m.getContactName(),
                m.getEmail(), m.getPhone(), m.getStatus(),
                m.getCommissionRate().multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP),
                m.getSettlementMode(),
                b == null ? null : new Bank(b.getBankName(), b.getAccountType(), b.getAccountNumber(), b.getHolderName(),
                        b.getHolderDocument(), b.getCurrency()),
                new BankCredentials(m.hasProviderCredentials(), m.getProviderAccountId(), m.getProviderDestinationAccountId()),
                new ApiKey(m.getApiKeyPrefix() != null, m.getApiKeyPrefix(), m.getApiKeyCreatedAt()),
                m.getQrLifetimeMinutes(),
                new Webhook(m.getWebhookUrl(), m.hasWebhookSecret(), m.getWebhookSecretCreatedAt()),
                m.getCreatedAt(), m.getUpdatedAt());
    }
}
