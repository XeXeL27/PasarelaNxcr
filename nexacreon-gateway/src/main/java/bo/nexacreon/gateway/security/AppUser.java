package bo.nexacreon.gateway.security;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Usuario del panel. */
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    /** Solo para usuarios de comercio. */
    @Column(name = "merchant_id", length = 64)
    private String merchantId;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /**
     * Version de las sesiones: va dentro de cada JWT y solo valen los tokens con la version
     * actual. Sube al cambiar o restablecer la contrasena y al deshabilitar el usuario, y con eso
     * se cierran todas sus sesiones abiertas. Null (usuarios anteriores a este campo) = 0.
     */
    @Column(name = "session_version")
    private Integer sessionVersion;

    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, String fullName, UserRole role, String merchantId, Instant now) {
        this.id = UUID.randomUUID();
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.merchantId = merchantId;
        this.active = true;
        this.createdAt = now;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        revokeSessions();
    }

    public void setActive(boolean active) {
        this.active = active;
        if (!active) {
            revokeSessions();
        }
    }

    /** Cierra todas las sesiones abiertas de este usuario. */
    public void revokeSessions() {
        this.sessionVersion = getSessionVersion() + 1;
    }

    public int getSessionVersion() {
        return sessionVersion == null ? 0 : sessionVersion;
    }

    public void setFullName(String fullName) { this.fullName = fullName; }
    public void loggedIn(Instant now) { this.lastLoginAt = now; }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public UserRole getRole() { return role; }
    public String getMerchantId() { return merchantId; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastLoginAt() { return lastLoginAt; }
}
