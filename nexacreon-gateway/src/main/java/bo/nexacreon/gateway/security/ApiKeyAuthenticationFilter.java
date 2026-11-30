package bo.nexacreon.gateway.security;

import java.io.IOException;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.merchant.MerchantStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Autentica la cabecera X-Api-Key de las tiendas. Solo actua si la cabecera viene;
 * una clave desconocida o de un comercio dado de baja responde 401 de inmediato.
 * No es un @Component a proposito: se registra solo dentro de la cadena de seguridad.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Api-Key";

    private final MerchantRepository merchants;
    private final JsonSecurityHandlers handlers;

    public ApiKeyAuthenticationFilter(MerchantRepository merchants, JsonSecurityHandlers handlers) {
        this.merchants = merchants;
        this.handlers = handlers;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String key = req.getHeader(HEADER);
        if (key == null || key.isBlank()) {
            chain.doFilter(req, res);
            return;
        }
        var merchant = merchants.findByApiKeyHash(ApiKeys.hash(key.trim()))
                .filter(m -> m.getStatus() != MerchantStatus.INACTIVE);
        if (merchant.isEmpty()) {
            handlers.write(res, 401, "UNAUTHORIZED", "API key invalida");
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(new ApiKeyAuthentication(merchant.get().getId()));
        chain.doFilter(req, res);
    }
}
