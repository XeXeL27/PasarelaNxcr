package bo.nexacreon.gateway.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import bo.nexacreon.gateway.payment.FundsDestination;
import bo.nexacreon.gateway.payment.Payment;
import bo.nexacreon.gateway.payment.PaymentStatus;

public record PaymentResponse(
        UUID id,
        String merchantId,
        String externalReference,
        PaymentStatus status,
        BigDecimal amount,
        String currency,
        BigDecimal commission,
        BigDecimal netAmount,
        String description,
        String provider,
        String providerQrId,
        String qrImageBase64,
        LocalDate expiresOn,
        Instant expiresAt,
        String voucherId,
        FundsDestination fundsDestination,
        UUID settlementId,
        Instant createdAt,
        Instant paidAt) {

    public static PaymentResponse of(Payment p, boolean includeQr) {
        return new PaymentResponse(p.getId(), p.getMerchantId(), p.getExternalReference(), p.getStatus(), p.getAmount(),
                p.getCurrency(), p.getCommission(), p.getNetAmount(), p.getDescription(), p.getProvider(),
                p.getProviderQrId(), includeQr ? p.getQrImageBase64() : null, p.getExpiresOn(), p.getExpiresAt(),
                p.getVoucherId(), p.getFundsDestination(), p.getSettlementId(), p.getCreatedAt(), p.getPaidAt());
    }
}
