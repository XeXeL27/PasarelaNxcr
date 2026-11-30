package bo.nexacreon.gateway.security;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.common.BusinessRuleException;
import bo.nexacreon.gateway.common.NotFoundException;
import bo.nexacreon.gateway.common.Texts;
import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.merchant.MerchantStatus;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final AppUserRepository repository;
    private final MerchantRepository merchants;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final Clock clock;
    private final LoginThrottle throttle;

    /**
     * Hash de una contrasena cualquiera: cuando el usuario no existe se compara contra este, para
     * que la respuesta tarde lo mismo y no se pueda averiguar que usuarios existen por el tiempo.
     */
    private final String dummyHash;

    public UserService(AppUserRepository repository, MerchantRepository merchants, PasswordEncoder encoder,
                       JwtService jwt, Clock clock, LoginThrottle throttle) {
        this.repository = repository;
        this.merchants = merchants;
        this.encoder = encoder;
        this.jwt = jwt;
        this.clock = clock;
        this.throttle = throttle;
        this.dummyHash = encoder.encode("nexacreon-usuario-inexistente");
    }

    public record Session(String token, Instant expiresAt, AppUser user, Merchant merchant) {
    }

    /** Excepcion de login: siempre el mismo mensaje, no se revela si el usuario existe. */
    public static class BadCredentialsException extends RuntimeException {
        public BadCredentialsException(String message) {
            super(message);
        }
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, LoginThrottle.TooManyAttemptsException.class})
    public Session login(String username, String password, String ip) {
        String name = Texts.lower(username) == null ? "" : Texts.lower(username);
        throttle.check(name, ip);
        var found = repository.findByUsername(name);
        boolean ok = encoder.matches(password == null ? "" : password,
                found.map(AppUser::getPasswordHash).orElse(dummyHash));
        if (found.isEmpty() || !ok) {
            throttle.failed(name, ip);
            log.warn("Ingreso fallido al panel: usuario '{}' desde {}", name, ip);
            throw new BadCredentialsException("Usuario o contrasena incorrectos");
        }
        AppUser u = found.get();
        Merchant m = checkCanEnter(u);
        throttle.succeeded(name);
        u.loggedIn(Instant.now(clock));
        var t = jwt.issue(u);
        log.info("Ingreso al panel: {} ({})", u.getUsername(), u.getRole());
        return new Session(t.token(), t.expiresAt(), u, m);
    }

    /** Token nuevo para seguir conectado; vuelve a comprobar que el usuario siga habilitado. */
    @Transactional(readOnly = true)
    public Session refresh(String username) {
        AppUser u = byUsername(username);
        Merchant m = checkCanEnter(u);
        var t = jwt.issue(u);
        return new Session(t.token(), t.expiresAt(), u, m);
    }

    @Transactional(readOnly = true)
    public Session me(String username) {
        AppUser u = byUsername(username);
        return new Session(null, null, u, u.getMerchantId() == null ? null : merchants.findById(u.getMerchantId()).orElse(null));
    }

    /**
     * Cambia la contrasena propia. Cierra las demas sesiones del usuario y devuelve una sesion
     * nueva para que quien hizo el cambio siga conectado.
     */
    @Transactional
    public Session changePassword(String username, String current, String next) {
        AppUser u = byUsername(username);
        if (!encoder.matches(current == null ? "" : current, u.getPasswordHash())) {
            throw new BusinessRuleException("currentPassword", "La contrasena actual no es correcta");
        }
        if (encoder.matches(next, u.getPasswordHash())) {
            throw new BusinessRuleException("newPassword", "La contrasena nueva debe ser distinta de la actual");
        }
        u.changePassword(encoder.encode(next));
        log.info("Contrasena cambiada: {} (se cerraron sus otras sesiones)", username);
        Merchant m = checkCanEnter(u);
        var t = jwt.issue(u);
        return new Session(t.token(), t.expiresAt(), u, m);
    }

    /**
     * La sesion de un token sigue valiendo? Se revisa en cada peticion del panel: usuario
     * existente y habilitado, su comercio no dado de baja, y el token emitido despues del ultimo
     * cambio de contrasena o deshabilitacion (misma version de sesion).
     */
    @Transactional(readOnly = true)
    public boolean sessionStillValid(String username, int sessionVersion) {
        AppUser u = repository.findByUsername(username == null ? "" : username).orElse(null);
        if (u == null || !u.isActive() || u.getSessionVersion() != sessionVersion) {
            return false;
        }
        if (u.getRole() != UserRole.MERCHANT) {
            return true;
        }
        return u.getMerchantId() != null && merchants.findById(u.getMerchantId())
                .filter(m -> m.getStatus() != MerchantStatus.INACTIVE)
                .isPresent();
    }

    // ------------------------------------------------------------------ administracion

    @Transactional(readOnly = true)
    public List<AppUser> usersOfMerchant(String merchantId) {
        return repository.findByMerchantIdOrderByCreatedAtAsc(merchantId);
    }

    @Transactional
    public AppUser createMerchantUser(String merchantId, String username, String fullName, String password) {
        if (!merchants.existsById(merchantId)) {
            throw new NotFoundException("Comercio no encontrado: " + merchantId);
        }
        return create(username, fullName, password, UserRole.MERCHANT, merchantId);
    }

    @Transactional
    public AppUser create(String username, String fullName, String password, UserRole role, String merchantId) {
        String u = Texts.lower(username);
        if (repository.existsByUsername(u)) {
            throw new BusinessRuleException("username", "Ese nombre de usuario ya esta en uso");
        }
        AppUser user = repository.save(new AppUser(u, encoder.encode(password), Texts.upper(fullName), role,
                merchantId, Instant.now(clock)));
        log.info("Usuario creado: {} ({}{})", u, role, merchantId == null ? "" : ", comercio " + merchantId);
        return user;
    }

    @Transactional
    public AppUser setActive(UUID id, boolean active, String byUsername) {
        AppUser u = repository.findById(id).orElseThrow(() -> new NotFoundException("Usuario no encontrado"));
        if (!active && u.getUsername().equals(byUsername)) {
            throw new BusinessRuleException("No puede deshabilitar su propio usuario");
        }
        u.setActive(active);
        log.info("Usuario {} {} por {}", u.getUsername(), active ? "habilitado" : "deshabilitado (sesiones cerradas)", byUsername);
        return u;
    }

    @Transactional
    public AppUser resetPassword(UUID id, String password) {
        AppUser u = repository.findById(id).orElseThrow(() -> new NotFoundException("Usuario no encontrado"));
        u.changePassword(encoder.encode(password));
        log.info("Contrasena restablecida por un administrador: {}", u.getUsername());
        return u;
    }

    /** Crea el administrador inicial si todavia no hay ninguno. */
    @Transactional
    public void ensureInitialAdmin(AdminProperties admin) {
        if (repository.existsByRole(UserRole.ADMIN)) {
            return;
        }
        if (admin.username() == null || admin.username().isBlank() || admin.password() == null || admin.password().isBlank()) {
            log.warn("No hay administradores y faltan nexacreon.admin.username / nexacreon.admin.password: nadie podra entrar al panel");
            return;
        }
        create(admin.username(), admin.fullName(), admin.password(), UserRole.ADMIN, null);
        log.info("Administrador inicial creado: {}", Texts.lower(admin.username()));
    }

    private AppUser byUsername(String username) {
        return repository.findByUsername(username).orElseThrow(() -> new BadCredentialsException("Sesion no valida"));
    }

    private Merchant checkCanEnter(AppUser u) {
        if (!u.isActive()) {
            throw new BadCredentialsException("El usuario esta deshabilitado");
        }
        if (u.getRole() != UserRole.MERCHANT) {
            return null;
        }
        Merchant m = merchants.findById(u.getMerchantId()).orElse(null);
        if (m == null || m.getStatus() == MerchantStatus.INACTIVE) {
            throw new BadCredentialsException("El comercio del usuario fue dado de baja");
        }
        return m;
    }
}
