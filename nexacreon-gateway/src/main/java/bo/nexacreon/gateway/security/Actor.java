package bo.nexacreon.gateway.security;

import org.springframework.security.access.AccessDeniedException;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import bo.nexacreon.gateway.common.NotFoundException;

/**
 * Quien hace la peticion: un usuario del panel (JWT) o la tienda de un comercio (API key).
 *
 * @param username   usuario del panel; null si entro con API key
 * @param role       ADMIN o MERCHANT (la API key cuenta como MERCHANT)
 * @param merchantId comercio del usuario; null para ADMIN
 */
public record Actor(String username, UserRole role, String merchantId) {

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    /**
     * Comercio sobre el que actua. Un comercio siempre actua sobre el suyo (se ignora lo
     * que pida); un admin actua sobre el que indique, o sobre todos si pasa null.
     */
    public String scopeMerchant(String requested) {
        if (isAdmin()) {
            return requested == null || requested.isBlank() ? null : requested;
        }
        // Un comercio sin comercio asociado no debe ver nada (null significaria "todos").
        if (merchantId == null || merchantId.isBlank()) {
            throw new AccessDeniedException("Usuario de comercio sin comercio asociado");
        }
        return merchantId;
    }

    /** Igual que scopeMerchant pero exige un comercio concreto (para crear cobros). */
    public String requireMerchant(String requested) {
        String m = scopeMerchant(requested);
        if (m == null) {
            throw new NotFoundException("Indique el comercio");
        }
        return m;
    }

    public static Actor current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof ApiKeyAuthentication k) {
            return new Actor(null, UserRole.MERCHANT, k.merchantId());
        }
        if (auth instanceof JwtAuthenticationToken jwt) {
            var t = jwt.getToken();
            return new Actor(t.getSubject(), UserRole.valueOf(t.getClaimAsString(JwtService.CLAIM_ROLE)),
                    t.getClaimAsString(JwtService.CLAIM_MERCHANT));
        }
        throw new IllegalStateException("Peticion sin autenticar");
    }
}
