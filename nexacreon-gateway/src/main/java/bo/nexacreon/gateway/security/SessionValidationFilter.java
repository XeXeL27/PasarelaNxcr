package bo.nexacreon.gateway.security;

import java.io.IOException;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Un JWT bien firmado y sin vencer no alcanza: en cada peticion del panel se confirma contra la
 * base que la sesion siga valiendo (ver UserService.sessionStillValid). Asi, deshabilitar un
 * usuario, cambiarle la contrasena o dar de baja su comercio lo saca del panel al instante, y no
 * cuando vence el token.
 * No es un @Component a proposito: se registra solo dentro de la cadena de seguridad.
 */
public class SessionValidationFilter extends OncePerRequestFilter {

    private final UserService users;
    private final JsonSecurityHandlers handlers;

    public SessionValidationFilter(UserService users, JsonSecurityHandlers handlers) {
        this.users = users;
        this.handlers = handlers;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                && !users.sessionStillValid(jwt.getToken().getSubject(), sessionVersion(jwt))) {
            SecurityContextHolder.clearContext();
            handlers.write(res, 401, "UNAUTHORIZED", "La sesion fue cerrada. Vuelva a ingresar.");
            return;
        }
        chain.doFilter(req, res);
    }

    private static int sessionVersion(JwtAuthenticationToken jwt) {
        Object v = jwt.getToken().getClaims().get(JwtService.CLAIM_SESSION_VERSION);
        return v instanceof Number n ? n.intValue() : -1;
    }
}
