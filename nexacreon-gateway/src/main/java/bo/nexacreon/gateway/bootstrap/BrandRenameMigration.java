package bo.nexacreon.gateway.bootstrap;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * El sistema se llamaba "Nexora". Las bases creadas con ese nombre guardan el destino del dinero
 * como 'NEXORA' y Hibernate creo una restriccion CHECK que solo acepta ese valor (ddl-auto=update
 * no la actualiza). Esta migracion, idempotente, deja la base con 'NEXACREON':
 *   1. quita la restriccion vieja de payments.funds_destination;
 *   2. pasa los cobros 'NEXORA' a 'NEXACREON' y vuelve a crear la restriccion con el valor nuevo;
 *   3. renombra al administrador inicial si conserva el nombre por defecto anterior.
 */
@Component
public class BrandRenameMigration {

    private static final Logger log = LoggerFactory.getLogger(BrandRenameMigration.class);
    private static final String OLD = "NEXO" + "RA";          // separado para que no lo cambie un reemplazo masivo
    private static final String NEW = "NEXACREON";

    private final JdbcTemplate jdbc;

    public BrandRenameMigration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void run() {
        // H2 (tests, modo por defecto) es siempre una base nueva en memoria: no hay nada que migrar.
        if (isPostgres()) {
            List<String> stale = jdbc.queryForList("""
                    select conname from pg_constraint
                    where conrelid = 'payments'::regclass and contype = 'c'
                      and pg_get_constraintdef(oid) like '%funds_destination%'
                      and pg_get_constraintdef(oid) like ?
                    """, String.class, "%'" + OLD + "'%");
            // Orden: quitar la restriccion vieja, pasar los datos, poner la nueva.
            for (String name : stale) {
                jdbc.execute("alter table payments drop constraint \"" + name + "\"");
            }
            int payments = jdbc.update("update payments set funds_destination = ? where funds_destination = ?", NEW, OLD);
            if (payments > 0) {
                log.info("{} cobros pasaron del destino {} a {}", payments, OLD, NEW);
            }
            for (String name : stale) {
                jdbc.execute("alter table payments add constraint \"" + name
                        + "\" check (funds_destination in ('" + NEW + "', 'MERCHANT'))");
                log.info("Restriccion {} actualizada a {}", name, NEW);
            }
        }
        jdbc.update("update app_users set full_name = ? where full_name = ?",
                "ADMINISTRADOR " + NEW, "ADMINISTRADOR " + OLD);
    }

    private boolean isPostgres() {
        // Por el driver y no por version(): H2 en MODE=PostgreSQL tambien dice "PostgreSQL".
        String product = jdbc.execute((java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        return product != null && product.toLowerCase().contains("postgres");
    }
}
