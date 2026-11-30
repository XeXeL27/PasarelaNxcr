package bo.nexacreon.gateway.security;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    Optional<AppUser> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByRole(UserRole role);

    List<AppUser> findByMerchantIdOrderByCreatedAtAsc(String merchantId);

    List<AppUser> findByRoleOrderByCreatedAtAsc(UserRole role);
}
