package bo.nexacreon.gateway.bootstrap;

import org.springframework.jdbc.core.JdbcTemplate;

/** Utilidades para las migraciones de datos de bootstrap. */
final class Databases {

    private Databases() {
    }

    /**
     * true si la base es PostgreSQL de verdad. Se mira el driver y no version(): H2 en MODE=PostgreSQL
     * tambien dice "PostgreSQL". H2 (tests y modo por defecto) es siempre una base nueva en memoria.
     */
    static boolean isPostgres(JdbcTemplate jdbc) {
        String product = jdbc.execute((java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        return product != null && product.toLowerCase().contains("postgres");
    }
}
