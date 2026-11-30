package bo.nexacreon.gateway.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Frena la adivinacion de contrasenas del panel. Cuenta los ingresos fallidos por usuario y por
 * direccion IP dentro de una ventana de 15 minutos:
 *   - 5 fallos para un mismo usuario  -> ese usuario queda bloqueado 15 minutos;
 *   - 20 fallos desde una misma IP    -> esa IP queda bloqueada 15 minutos (prueba muchos usuarios).
 * Un ingreso correcto limpia el contador del usuario. Mientras dura el bloqueo no se revisa la
 * contrasena (ni siquiera la correcta), asi que no sirve seguir probando.
 *
 * Vive en memoria: alcanza para una sola instancia de la pasarela. Con varias instancias detras
 * de un balanceador habria que llevarlo a una base compartida (Redis o la base de datos).
 */
@Component
public class LoginThrottle {

    private static final Logger log = LoggerFactory.getLogger(LoginThrottle.class);

    static final int MAX_PER_USER = 5;
    static final int MAX_PER_IP = 20;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final Duration LOCK = Duration.ofMinutes(15);
    private static final int MAX_ENTRIES = 50_000;

    /** Demasiados intentos: responde 429. */
    public static class TooManyAttemptsException extends RuntimeException {
        private final long retryAfterSeconds;

        public TooManyAttemptsException(long retryAfterSeconds) {
            super("Demasiados intentos fallidos. Espere " + Math.max(1, (retryAfterSeconds + 59) / 60)
                    + " minuto(s) e intente de nuevo.");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    private static final class Counter {
        Instant windowStart;
        int failures;
        Instant lockedUntil;

        Counter(Instant now) {
            this.windowStart = now;
        }
    }

    private final Map<String, Counter> counters = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Lanza TooManyAttemptsException si el usuario o la IP estan bloqueados. */
    public void check(String username, String ip) {
        Instant now = Instant.now(clock);
        long wait = Math.max(remaining(userKey(username), now), remaining(ipKey(ip), now));
        if (wait > 0) {
            throw new TooManyAttemptsException(wait);
        }
    }

    public void failed(String username, String ip) {
        Instant now = Instant.now(clock);
        prune(now);
        if (register(userKey(username), MAX_PER_USER, now)) {
            log.warn("Usuario {} bloqueado {} min por intentos fallidos (ultima IP {})", username, LOCK.toMinutes(), ip);
        }
        if (register(ipKey(ip), MAX_PER_IP, now)) {
            log.warn("IP {} bloqueada {} min por intentos fallidos", ip, LOCK.toMinutes());
        }
    }

    public void succeeded(String username) {
        counters.remove(userKey(username));
    }

    private long remaining(String key, Instant now) {
        Counter c = counters.get(key);
        if (c == null || c.lockedUntil == null || !c.lockedUntil.isAfter(now)) {
            return 0;
        }
        return Duration.between(now, c.lockedUntil).toSeconds() + 1;
    }

    /** @return true si con este fallo la clave quedo bloqueada */
    private boolean register(String key, int max, Instant now) {
        boolean[] locked = {false};
        counters.compute(key, (k, c) -> {
            if (c == null || now.isAfter(c.windowStart.plus(WINDOW))) {
                c = new Counter(now);
            }
            c.failures++;
            if (c.failures >= max && (c.lockedUntil == null || !c.lockedUntil.isAfter(now))) {
                c.lockedUntil = now.plus(LOCK);
                c.failures = 0;
                c.windowStart = now;
                locked[0] = true;
            }
            return c;
        });
        return locked[0];
    }

    /** Evita que el mapa crezca sin limite (por ejemplo, con miles de usuarios inventados). */
    private void prune(Instant now) {
        if (counters.size() < MAX_ENTRIES) {
            return;
        }
        counters.entrySet().removeIf(e -> {
            Counter c = e.getValue();
            boolean lockOver = c.lockedUntil == null || !c.lockedUntil.isAfter(now);
            return lockOver && now.isAfter(c.windowStart.plus(WINDOW));
        });
    }

    private static String userKey(String username) {
        return "u:" + (username == null ? "" : username.trim().toLowerCase());
    }

    private static String ipKey(String ip) {
        return "ip:" + (ip == null ? "" : ip);
    }
}
