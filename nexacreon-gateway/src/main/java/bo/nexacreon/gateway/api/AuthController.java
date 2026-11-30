package bo.nexacreon.gateway.api;

import jakarta.servlet.http.HttpServletRequest;

import java.time.Instant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import bo.nexacreon.gateway.security.Actor;
import bo.nexacreon.gateway.security.UserRole;
import bo.nexacreon.gateway.security.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ingreso al panel. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService users;

    public AuthController(UserService users) {
        this.users = users;
    }

    public record LoginRequest(@NotBlank(message = "Ingrese su usuario") @Size(max = 50) String username,
                               @NotBlank(message = "Ingrese su contrasena") @Size(max = 72) String password) {
    }

    public record PasswordChange(@NotBlank(message = "Ingrese la contrasena actual") String currentPassword,
                                 @NotBlank(message = "Ingrese la contrasena nueva")
                                 @Size(min = 8, max = 72, message = "Entre 8 y 72 caracteres") String newPassword) {
    }

    public record SessionUser(String username, String fullName, UserRole role, String merchantId, String merchantName) {
    }

    public record SessionResponse(String token, Instant expiresAt, SessionUser user) {
    }

    @PostMapping("/login")
    public SessionResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return response(users.login(req.username(), req.password(), http.getRemoteAddr()));
    }

    /** Renueva el token (boton "Seguir conectado"). */
    @PostMapping("/refresh")
    public SessionResponse refresh() {
        return response(users.refresh(Actor.current().username()));
    }

    @GetMapping("/me")
    public SessionUser me() {
        return response(users.me(Actor.current().username())).user();
    }

    /** Cambia la contrasena propia; cierra las otras sesiones y devuelve una nueva para seguir conectado. */
    @PostMapping("/password")
    public SessionResponse changePassword(@Valid @RequestBody PasswordChange req) {
        return response(users.changePassword(Actor.current().username(), req.currentPassword(), req.newPassword()));
    }

    private static SessionResponse response(UserService.Session s) {
        var u = s.user();
        return new SessionResponse(s.token(), s.expiresAt(), new SessionUser(u.getUsername(), u.getFullName(), u.getRole(),
                u.getMerchantId(), s.merchant() == null ? null : s.merchant().getTradeName()));
    }
}
