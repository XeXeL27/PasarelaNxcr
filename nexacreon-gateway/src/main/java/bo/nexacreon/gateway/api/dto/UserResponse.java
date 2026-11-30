package bo.nexacreon.gateway.api.dto;

import java.time.Instant;
import java.util.UUID;

import bo.nexacreon.gateway.security.AppUser;
import bo.nexacreon.gateway.security.UserRole;

public record UserResponse(UUID id, String username, String fullName, UserRole role, String merchantId, boolean active,
                           Instant createdAt, Instant lastLoginAt) {

    public static UserResponse of(AppUser u) {
        return new UserResponse(u.getId(), u.getUsername(), u.getFullName(), u.getRole(), u.getMerchantId(),
                u.isActive(), u.getCreatedAt(), u.getLastLoginAt());
    }
}
