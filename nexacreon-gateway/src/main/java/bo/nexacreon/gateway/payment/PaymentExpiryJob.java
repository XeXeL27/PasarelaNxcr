package bo.nexacreon.gateway.payment;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada 30 segundos anula los cobros pendientes cuyo QR vencio (ver PaymentService.expireIfDue).
 * Solo corre con nexacreon.jobs.enabled=true.
 */
@Component
public class PaymentExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryJob.class);
    private static final int BATCH = 50;

    private final PaymentService payments;

    public PaymentExpiryJob(PaymentService payments) {
        this.payments = payments;
    }

    @Scheduled(fixedDelayString = "${nexacreon.jobs.expiry-ms:30000}", initialDelayString = "${nexacreon.jobs.expiry-ms:30000}")
    public void run() {
        for (UUID id : payments.dueForExpiry(BATCH)) {
            try {
                payments.expireIfDue(id);
            } catch (RuntimeException e) {
                // El banco no respondio o rechazo la anulacion: queda pendiente y se reintenta.
                log.warn("No se pudo anular el cobro vencido {}: {}", id, e.getMessage());
            }
        }
    }
}
