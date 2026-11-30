package bo.nexacreon.gateway.simulator;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/** Estado en memoria del banco simulado: tokens emitidos y QR generados. */
@Component
@ConditionalOnSimulator
public class SimBank {

    /** Estados que devuelve el banco en statusId. */
    public static final int PENDING = 1;
    public static final int PAID = 2;
    public static final int EXPIRED = 3;
    public static final int ERROR = 4;

    /** Largo maximo de la glosa y de los datos adicionales de un QR. */
    public static final int MAX_TEXT = 500;
    /** QR que se guardan en memoria: al pasar el tope se borran los mas viejos. */
    static final int MAX_QRS = 10_000;
    /** Tokens guardados: al pasar el tope se borran los mas viejos. */
    static final int MAX_TOKENS = 10_000;
    /** Largo maximo de accountId, authorizationId y destinationAccountId. */
    public static final int MAX_ID_TEXT = 100;

    public static final class SimQr {
        public final long id;
        public final String currency;
        public final BigDecimal amount;
        public final String gloss;
        public final String additionalData;
        public final boolean singleUse;
        public final LocalDate expirationDate;
        public final String destinationAccountId;
        public final String imageBase64;
        /** Cliente del banco que genero el QR: a su cuenta va el dinero. */
        public final String accountId;
        public volatile int statusId = PENDING;
        public volatile boolean cancelled;
        public volatile String voucherId;
        public volatile LocalDateTime paidAt;

        SimQr(long id, String accountId, String currency, BigDecimal amount, String gloss, String additionalData,
              boolean singleUse, LocalDate expirationDate, String destinationAccountId, String imageBase64) {
            this.accountId = accountId;
            this.id = id;
            this.currency = currency;
            this.amount = amount;
            this.gloss = gloss;
            this.additionalData = additionalData;
            this.singleUse = singleUse;
            this.expirationDate = expirationDate;
            this.destinationAccountId = destinationAccountId;
            this.imageBase64 = imageBase64;
        }
    }

    private record Token(String accountId, Instant expiresAt) {
    }

    private final Map<String, Token> tokens = new ConcurrentHashMap<>();
    private final Map<Long, SimQr> qrs = new ConcurrentHashMap<>();
    /** Ids de los QR en orden de creacion, para borrar los mas viejos. */
    private final Deque<Long> qrOrder = new ConcurrentLinkedDeque<>();
    private final IdSequence qrIds;
    private final IdSequence voucherIds;
    private final SimProperties props;
    private final Clock clock;
    private final int maxQrs;
    private final int maxTokens;

    @Autowired
    public SimBank(SimProperties props, Clock clock) {
        this(props, clock, MAX_QRS, MAX_TOKENS);
    }

    /** Los topes se pueden bajar para probarlos. */
    SimBank(SimProperties props, Clock clock, int maxQrs, int maxTokens) {
        this.props = props;
        this.clock = clock;
        this.maxQrs = maxQrs;
        this.maxTokens = maxTokens;
        SimProperties.Ids ids = props.ids();
        this.qrIds = new IdSequence("QR", ids.mode(), ids.qrMin(), ids.qrMax());
        this.voucherIds = new IdSequence("comprobante", ids.mode(), ids.voucherMin(), ids.voucherMax());
    }

    /** Solo para tests que no levantan Spring. */
    SimBank(SimProperties props) {
        this(props, Clock.systemDefaultZone());
    }

    // ---------------------------------------------------------------- tokens

    public Optional<String> issueToken(String accountId, String authorizationId) {
        if ((accountId != null && accountId.length() > MAX_ID_TEXT)
                || (authorizationId != null && authorizationId.length() > MAX_ID_TEXT)) {
            return Optional.empty();
        }
        boolean nexacreon = props.accountId().equals(accountId) && props.authorizationId().equals(authorizationId);
        boolean other = props.acceptAnyCredentials() && accountId != null && !accountId.isBlank()
                && authorizationId != null && !authorizationId.isBlank();
        if (!nexacreon && !other) {
            return Optional.empty();
        }
        String token = "SIM." + UUID.randomUUID();
        Instant now = Instant.now(clock);
        tokens.values().removeIf(t -> !now.isBefore(t.expiresAt()));
        while (tokens.size() >= maxTokens) {
            // Todos duran lo mismo: el que vence antes es el mas viejo.
            tokens.entrySet().stream().min(java.util.Map.Entry.comparingByValue(
                            java.util.Comparator.comparing(Token::expiresAt)))
                    .ifPresentOrElse(e -> tokens.remove(e.getKey()), tokens::clear);
        }
        tokens.put(token, new Token(accountId, now.plus(props.tokenTtl())));
        return Optional.of(token);
    }

    public boolean isValidToken(String token) {
        return accountOf(token).isPresent();
    }

    /** Cliente del banco dueno del token, si el token sigue vigente. */
    public Optional<String> accountOf(String token) {
        Token t = token == null ? null : tokens.get(token);
        return t != null && Instant.now(clock).isBefore(t.expiresAt()) ? Optional.of(t.accountId()) : Optional.empty();
    }

    /** Tokens guardados (vigentes o vencidos que todavia no se purgaron). */
    int tokenCount() {
        return tokens.size();
    }

    int qrCount() {
        return qrs.size();
    }

    /** Invalida todos los tokens: sirve para probar que el cliente renueva tras un 401. */
    public int revokeAllTokens() {
        int n = tokens.size();
        tokens.clear();
        return n;
    }

    // ---------------------------------------------------------------- QR

    public SimQr createQr(String accountId, String currency, BigDecimal amount, String gloss, String additionalData,
                          boolean singleUse, LocalDate expirationDate, String destinationAccountId) {
        long id = qrIds.next();
        String payload = "SIMULADOR-COBROS|" + id + "|" + amount.toPlainString() + "|" + currency + "|" + gloss;
        SimQr qr = new SimQr(id, accountId, currency, amount, gloss, additionalData, singleUse, expirationDate,
                destinationAccountId, pngBase64(payload));
        qrs.put(id, qr);
        qrOrder.addLast(id);
        while (qrs.size() > maxQrs) {
            Long oldest = qrOrder.pollFirst();
            if (oldest == null) {
                break;
            }
            SimQr evicted = qrs.remove(oldest);
            qrIds.release(oldest);
            if (evicted != null && evicted.voucherId != null) {
                voucherIds.release(Long.parseLong(evicted.voucherId));
            }
        }
        return qr;
    }

    public Optional<SimQr> find(long id) {
        SimQr qr = qrs.get(id);
        if (qr != null && qr.statusId == PENDING && !qr.cancelled
                && qr.expirationDate.isBefore(LocalDate.now(clock))) {
            qr.statusId = EXPIRED;
        }
        return Optional.ofNullable(qr);
    }

    public List<SimQr> all() {
        return new ArrayList<>(qrs.values());
    }

    /** Simula que alguien escanea y paga el QR desde su app. */
    public SimQr pay(long id) {
        SimQr qr = find(id).orElseThrow(() -> new IllegalArgumentException("QR no existe: " + id));
        if (qr.cancelled) {
            throw new IllegalStateException("QR anulado");
        }
        if (qr.statusId == EXPIRED) {
            throw new IllegalStateException("QR vencido");
        }
        if (qr.statusId == PAID && qr.singleUse) {
            throw new IllegalStateException("QR de uso unico ya pagado");
        }
        qr.statusId = PAID;
        qr.voucherId = String.valueOf(voucherIds.next());
        qr.paidAt = LocalDateTime.now(clock);
        return qr;
    }

    public SimQr expire(long id) {
        SimQr qr = find(id).orElseThrow(() -> new IllegalArgumentException("QR no existe: " + id));
        if (qr.statusId == PENDING) {
            qr.statusId = EXPIRED;
        }
        return qr;
    }

    public SimQr cancel(long id) {
        SimQr qr = find(id).orElseThrow(() -> new IllegalArgumentException("QR no existe: " + id));
        if (qr.statusId == PAID) {
            throw new IllegalStateException("No se puede anular un QR pagado");
        }
        qr.cancelled = true;
        // El banco no documenta publicamente un statusId de "anulado"; se reporta como error.
        qr.statusId = ERROR;
        return qr;
    }

    private static String pngBase64(String content) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 300, 300);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar la imagen QR", e);
        }
    }

    /**
     * Entrega numeros que no se repiten mientras el simulador esta encendido.
     * En modo RANDOM ademas evita chocar con numeros de ejecuciones anteriores
     * (guardados en la base de la pasarela), salvo una coincidencia muy improbable.
     */
    static final class IdSequence {
        private static final int MAX_ATTEMPTS = 1000;

        private final String name;
        private final SimProperties.IdMode mode;
        private final long min;
        private final long max;
        private final AtomicLong sequential;
        private final Set<Long> used = ConcurrentHashMap.newKeySet();

        IdSequence(String name, SimProperties.IdMode mode, long min, long max) {
            this.name = name;
            this.mode = mode;
            this.min = min;
            this.max = max;
            this.sequential = new AtomicLong(min);
        }

        /** Libera un numero que ya no esta en uso (su QR se borro), para que el registro no crezca sin limite. */
        void release(long id) {
            used.remove(id);
        }

        long next() {
            if (mode == SimProperties.IdMode.SEQUENTIAL) {
                long id = sequential.getAndIncrement();
                if (id > max) {
                    throw new IllegalStateException("Se agotaron los numeros de " + name + " (max " + max + ")");
                }
                used.add(id);
                return id;
            }
            for (int i = 0; i < MAX_ATTEMPTS; i++) {
                long id = ThreadLocalRandom.current().nextLong(min, max + 1);
                if (used.add(id)) {
                    return id;
                }
            }
            // Rango casi lleno: al azar ya casi no se acierta a uno libre. Se recorre el rango desde
            // un punto al azar (solo pasa con rangos chicos; con los de produccion no se llega aqui).
            long size = max - min + 1;
            long start = ThreadLocalRandom.current().nextLong(size);
            for (long k = 0; k < size; k++) {
                long id = min + (start + k) % size;
                if (used.add(id)) {
                    return id;
                }
            }
            throw new IllegalStateException("Se agotaron los numeros de " + name + " (" + min + ".." + max + ")");
        }
    }
}
