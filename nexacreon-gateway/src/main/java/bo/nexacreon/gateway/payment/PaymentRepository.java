package bo.nexacreon.gateway.payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, UUID>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByProviderAndProviderQrId(String provider, String providerQrId);

    Optional<Payment> findByMerchantIdAndExternalReference(String merchantId, String externalReference);

    Optional<Payment> findByIdAndMerchantId(UUID id, String merchantId);

    List<Payment> findBySettlementIdOrderByPaidAtAsc(UUID settlementId);

    /** Cobros pagados de un comercio que todavia no entraron en ninguna liquidacion. */
    @Query("""
            select p from Payment p
            where p.merchantId = :merchantId and p.status = bo.nexacreon.gateway.payment.PaymentStatus.PAID
              and p.settlementId is null and p.paidAt < :before
            order by p.paidAt asc""")
    List<Payment> findUnsettled(@Param("merchantId") String merchantId, @Param("before") Instant before);

    /** Cobros pendientes cuyo QR ya vencio (los anula PaymentExpiryJob). */
    @Query("""
            select p.id from Payment p
            where p.status = bo.nexacreon.gateway.payment.PaymentStatus.PENDING
              and p.expiresAt is not null and p.expiresAt <= :now
            order by p.expiresAt asc""")
    List<UUID> findDueForExpiry(@Param("now") Instant now, org.springframework.data.domain.Pageable page);

    @Query("select distinct p.merchantId from Payment p")
    List<String> findDistinctMerchantIds();

    /** Totales por moneda y estado, para el resumen del panel. */
    @Query("""
            select p.currency, p.status, count(p), sum(p.amount), sum(p.commission), sum(p.netAmount)
            from Payment p
            where (:merchantId is null or p.merchantId = :merchantId)
              and p.createdAt >= :from and p.createdAt < :to
            group by p.currency, p.status""")
    List<Object[]> totals(@Param("merchantId") String merchantId, @Param("from") Instant from, @Param("to") Instant to);

    /** Pagados sin liquidar, por moneda y destino del dinero (sin limite de fechas). */
    @Query("""
            select p.currency, p.fundsDestination, count(p), sum(p.commission), sum(p.netAmount)
            from Payment p
            where (:merchantId is null or p.merchantId = :merchantId)
              and p.status = bo.nexacreon.gateway.payment.PaymentStatus.PAID and p.settlementId is null
            group by p.currency, p.fundsDestination""")
    List<Object[]> unsettledTotals(@Param("merchantId") String merchantId);

    /** Cobros anteriores a funds_destination: su dinero fue a la cuenta de Nexacreon. */
    @Modifying
    @Query("update Payment p set p.fundsDestination = bo.nexacreon.gateway.payment.FundsDestination.NEXACREON where p.fundsDestination is null")
    int fillMissingFundsDestination();
}
