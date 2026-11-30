package bo.nexacreon.gateway.settlement;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SettlementRepository extends JpaRepository<Settlement, java.util.UUID> {

    List<Settlement> findAllByOrderByNumberDesc();

    List<Settlement> findByMerchantIdOrderByNumberDesc(String merchantId);

    @Query("select coalesce(max(s.number), 0) from Settlement s")
    long maxNumber();
}
