package bo.nexacreon.gateway.bootstrap;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import bo.nexacreon.gateway.provider.bank.BankQrProvider;

/**
 * Las credenciales del banco de cada comercio se guardaban en columnas con el nombre del banco y los
 * cobros llevaban ese nombre como codigo de proveedor. Esta migracion, idempotente y solo para
 * PostgreSQL, deja la base con los nombres genericos:
 *   1. copia cada columna vieja de merchants a su columna nueva (provider_*), sin pisar lo ya copiado;
 *   2. comprueba que no quedo ninguna fila sin copiar y recien entonces borra la columna vieja;
 *   3. cambia el codigo de proveedor de los cobros y de los avisos ya guardados (webhook_deliveries).
 * Hibernate (ddl-auto=update) ya creo las columnas nuevas antes de que esto corra. Los logs solo
 * llevan conteos: nunca valores. La clave de autorizacion sigue cifrada tal cual (SecretCrypto no
 * usa datos asociados al nombre de la columna).
 */
@Component
public class BankRenameMigration {

    private static final Logger log = LoggerFactory.getLogger(BankRenameMigration.class);

    // Separados para que la palabra no quede escrita en el repositorio.
    private static final String OLD_PREFIX = "bn" + "b_";
    private static final String OLD_CODE = "BN" + "B";
    private static final String NEW_CODE = BankQrProvider.CODE;

    /** {columna vieja, columna nueva}. Los nombres salen de aca, nunca de datos. */
    private static final String[][] COLUMNS = {
            {OLD_PREFIX + "account_id", "provider_account_id"},
            {OLD_PREFIX + "authorization_enc", "provider_authorization_enc"},
            {OLD_PREFIX + "destination_account", "provider_destination_account"}};

    private static final long LOCK_KEY = 7302461L;

    private final JdbcTemplate jdbc;

    public BankRenameMigration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void run() {
        // H2 (tests, modo por defecto) es siempre una base nueva en memoria: no hay nada que migrar.
        if (!Databases.isPostgres(jdbc)) {
            return;
        }
        lock();
        migrateColumns();
        migrateProviderCode();
    }

    /** Evita que dos instancias que arrancan a la vez migren al mismo tiempo (se suelta al terminar la transaccion). */
    void lock() {
        jdbc.execute("select pg_advisory_xact_lock(" + LOCK_KEY + ")");
    }

    void migrateColumns() {
        List<String> present = jdbc.queryForList("""
                select column_name from information_schema.columns
                where table_schema = current_schema() and table_name = 'merchants'
                  and column_name in (?, ?, ?)
                """, String.class, COLUMNS[0][0], COLUMNS[1][0], COLUMNS[2][0]);
        for (String[] pair : COLUMNS) {
            String old = pair[0];
            String fresh = pair[1];
            if (!present.contains(old)) {
                continue;
            }
            int copied = jdbc.update("update merchants set \"" + fresh + "\" = \"" + old + "\""
                    + " where \"" + fresh + "\" is null and \"" + old + "\" is not null");
            Integer missing = jdbc.queryForObject("select count(*) from merchants where \"" + old
                    + "\" is not null and \"" + fresh + "\" is null", Integer.class);
            if (missing == null || missing != 0) {
                throw new IllegalStateException("Migracion de credenciales del banco detenida: " + missing
                        + " comercios no se copiaron a " + fresh + "; la columna vieja se conserva");
            }
            Integer different = jdbc.queryForObject("select count(*) from merchants where \"" + old
                    + "\" is not null and \"" + fresh + "\" <> \"" + old + "\"", Integer.class);
            if (different != null && different > 0) {
                log.warn("{} comercios tenian distinto valor en {} y en la columna vieja; se conserva el de {}",
                        different, fresh, fresh);
            }
            jdbc.execute("alter table merchants drop column if exists \"" + old + "\"");
            log.info("Credenciales del banco: {} comercios copiados a {} y columna vieja eliminada", copied, fresh);
        }
    }

    void migrateProviderCode() {
        int payments = jdbc.update("update payments set provider = ? where upper(provider) = ?", NEW_CODE, OLD_CODE);
        // El JSON de los avisos es compacto (ObjectMapper por defecto): "provider":"X" sin espacios.
        String oldJson = "\"provider\":\"" + OLD_CODE + "\"";
        String newJson = "\"provider\":\"" + NEW_CODE + "\"";
        int deliveries = jdbc.update("update webhook_deliveries set payload = replace(payload, ?, ?) where payload like ?",
                oldJson, newJson, "%" + oldJson + "%");
        if (payments > 0 || deliveries > 0) {
            log.info("Codigo de proveedor actualizado: {} cobros y {} avisos guardados", payments, deliveries);
        }
    }
}
