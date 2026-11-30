package bo.nexacreon.gateway.security;

import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Autenticacion de la tienda de un comercio con su API key. */
public class ApiKeyAuthentication extends AbstractAuthenticationToken {

    private final String merchantId;

    public ApiKeyAuthentication(String merchantId) {
        super(List.of(new SimpleGrantedAuthority("ROLE_API")));
        this.merchantId = merchantId;
        setAuthenticated(true);
    }

    public String merchantId() {
        return merchantId;
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return merchantId;
    }
}
