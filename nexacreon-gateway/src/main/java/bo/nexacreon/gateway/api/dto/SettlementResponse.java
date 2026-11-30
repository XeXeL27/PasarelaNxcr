package bo.nexacreon.gateway.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import bo.nexacreon.gateway.settlement.Settlement;
import bo.nexacreon.gateway.settlement.SettlementStatus;
import bo.nexacreon.gateway.settlement.SettlementType;

public record SettlementResponse(
        UUID id,
        String code,
        String merchantId,
        SettlementType type,
        SettlementStatus status,
        String currency,
        int paymentsCount,
        BigDecimal grossAmount,
        BigDecimal commission,
        BigDecimal netAmount,
        BigDecimal amountDue,
        LocalDate cutoffDate,
        Instant firstPaidAt,
        Instant lastPaidAt,
        String bankName,
        String bankAccountType,
        String bankAccountNumber,
        String bankAccountHolder,
        String bankHolderDocument,
        String transferReference,
        String notes,
        Instant createdAt,
        String createdBy,
        Instant completedAt,
        String completedBy,
        Instant cancelledAt,
        List<PaymentResponse> payments) {

    public static SettlementResponse of(Settlement s, List<PaymentResponse> payments) {
        return new SettlementResponse(s.getId(), s.code(), s.getMerchantId(), s.getType(), s.getStatus(), s.getCurrency(),
                s.getPaymentsCount(), s.getGrossAmount(), s.getCommission(), s.getNetAmount(), s.getAmountDue(),
                s.getCutoffDate(), s.getFirstPaidAt(), s.getLastPaidAt(), s.getBankName(), s.getBankAccountType(),
                s.getBankAccountNumber(), s.getBankAccountHolder(), s.getBankHolderDocument(), s.getTransferReference(),
                s.getNotes(), s.getCreatedAt(), s.getCreatedBy(), s.getCompletedAt(), s.getCompletedBy(),
                s.getCancelledAt(), payments);
    }
}
