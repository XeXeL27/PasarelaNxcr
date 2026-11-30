package bo.nexacreon.gateway.merchant;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantRepository extends JpaRepository<Merchant, String> {

    Optional<Merchant> findByApiKeyHash(String apiKeyHash);

    Optional<Merchant> findByTaxId(String taxId);

    List<Merchant> findByStatusNotOrderByTradeNameAsc(MerchantStatus status);

    List<Merchant> findByWebhookUrlStartingWith(String prefix);
}
