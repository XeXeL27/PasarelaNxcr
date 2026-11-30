package bo.nexacreon.gateway.notify;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, UUID> {

    List<WebhookDelivery> findTop25ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(WebhookStatus status,
                                                                                                Instant now);

    List<WebhookDelivery> findTop30ByMerchantIdOrderByCreatedAtDesc(String merchantId);

    Optional<WebhookDelivery> findByIdAndMerchantId(UUID id, String merchantId);
}
