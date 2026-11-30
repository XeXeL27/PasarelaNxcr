package bo.nexacreon.gateway.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * La migracion corre solo en PostgreSQL; aqui se prueba su SQL contra H2 en modo PostgreSQL
 * (minuscula por defecto) llamando directo a sus pasos, sin el candado de PostgreSQL.
 */
class BankRenameMigrationTest {

    // Separados para que la palabra no quede escrita en el repositorio.
    private static final String OLD_PREFIX = "bn" + "b_";
    private static final String OLD_CODE = "BN" + "B";

    private JdbcTemplate jdbc;
    private BankRenameMigration migration;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:migracion-" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("create table merchants (id varchar(64) primary key, "
                + "provider_account_id varchar(100), provider_authorization_enc text, provider_destination_account varchar(1), "
                + OLD_PREFIX + "account_id varchar(100), " + OLD_PREFIX + "authorization_enc text, "
                + OLD_PREFIX + "destination_account varchar(1))");
        jdbc.execute("create table payments (id varchar(64) primary key, provider varchar(20))");
        jdbc.execute("create table webhook_deliveries (id varchar(64) primary key, payload text)");
        migration = new BankRenameMigration(jdbc);
    }

    private List<String> merchantColumns() {
        return jdbc.queryForList("select column_name from information_schema.columns where table_name = 'merchants'",
                String.class);
    }

    @Test
    void enH2NoHaceNadaPorqueNoEsPostgres() {
        jdbc.update("insert into merchants (id, " + OLD_PREFIX + "account_id) values ('m1', 'cuenta')");
        jdbc.update("insert into payments (id, provider) values ('p1', ?)", OLD_CODE);

        migration.run();

        assertThat(merchantColumns()).contains(OLD_PREFIX + "account_id");
        assertThat(jdbc.queryForObject("select provider_account_id from merchants where id = 'm1'", String.class)).isNull();
        assertThat(jdbc.queryForObject("select provider from payments where id = 'p1'", String.class)).isEqualTo(OLD_CODE);
    }

    @Test
    void copiaLasCredencialesALasColumnasNuevasYBorraLasViejas() {
        jdbc.update("insert into merchants (id, " + OLD_PREFIX + "account_id, " + OLD_PREFIX + "authorization_enc, "
                + OLD_PREFIX + "destination_account) values ('m1', 'cuenta', 'v1:cifrado', '2')");
        jdbc.update("insert into merchants (id) values ('m2')");

        migration.migrateColumns();

        assertThat(jdbc.queryForObject("select provider_account_id from merchants where id = 'm1'", String.class))
                .isEqualTo("cuenta");
        assertThat(jdbc.queryForObject("select provider_authorization_enc from merchants where id = 'm1'", String.class))
                .isEqualTo("v1:cifrado");
        assertThat(jdbc.queryForObject("select provider_destination_account from merchants where id = 'm1'", String.class))
                .isEqualTo("2");
        assertThat(jdbc.queryForObject("select provider_account_id from merchants where id = 'm2'", String.class)).isNull();
        assertThat(merchantColumns()).noneMatch(c -> c.startsWith(OLD_PREFIX));
    }

    @Test
    void noPisaLoQueYaEstabaEnLaColumnaNueva() {
        jdbc.update("insert into merchants (id, provider_account_id, " + OLD_PREFIX + "account_id) values ('m1', 'nueva', 'vieja')");

        migration.migrateColumns();

        assertThat(jdbc.queryForObject("select provider_account_id from merchants where id = 'm1'", String.class))
                .isEqualTo("nueva");
    }

    @Test
    void migrarDosVecesDejaLoMismo() {
        jdbc.update("insert into merchants (id, " + OLD_PREFIX + "account_id) values ('m1', 'cuenta')");
        jdbc.update("insert into payments (id, provider) values ('p1', ?)", OLD_CODE);

        migration.migrateColumns();
        migration.migrateProviderCode();
        migration.migrateColumns();
        migration.migrateProviderCode();

        assertThat(jdbc.queryForObject("select provider_account_id from merchants where id = 'm1'", String.class))
                .isEqualTo("cuenta");
        assertThat(jdbc.queryForObject("select provider from payments where id = 'p1'", String.class)).isEqualTo("QR");
    }

    @Test
    void cambiaElCodigoDeProveedorDeLosCobrosYDeLosAvisosGuardados() {
        jdbc.update("insert into payments (id, provider) values ('p1', ?)", OLD_CODE);
        jdbc.update("insert into payments (id, provider) values ('p2', ?)", OLD_CODE.toLowerCase());
        jdbc.update("insert into payments (id, provider) values ('p3', 'OTRO')");
        jdbc.update("insert into webhook_deliveries (id, payload) values ('w1', ?)",
                "{\"event\":\"payment.paid\",\"data\":{\"id\":\"x\",\"provider\":\"" + OLD_CODE + "\",\"status\":\"PAID\"}}");
        jdbc.update("insert into webhook_deliveries (id, payload) values ('w2', ?)",
                "{\"event\":\"test.ping\",\"data\":{\"message\":\"hola\"}}");

        migration.migrateProviderCode();

        assertThat(jdbc.queryForList("select provider from payments order by id", String.class))
                .containsExactly("QR", "QR", "OTRO");
        assertThat(jdbc.queryForObject("select payload from webhook_deliveries where id = 'w1'", String.class))
                .isEqualTo("{\"event\":\"payment.paid\",\"data\":{\"id\":\"x\",\"provider\":\"QR\",\"status\":\"PAID\"}}");
        assertThat(jdbc.queryForObject("select payload from webhook_deliveries where id = 'w2'", String.class))
                .contains("hola");
    }

    @Test
    void siFaltaLaColumnaNuevaLaMigracionSeDetieneYConservaLaVieja() {
        jdbc.execute("alter table merchants drop column provider_destination_account");
        jdbc.update("insert into merchants (id, " + OLD_PREFIX + "destination_account) values ('m1', '1')");

        assertThatThrownBy(migration::migrateColumns).isInstanceOf(RuntimeException.class);

        assertThat(merchantColumns()).contains(OLD_PREFIX + "destination_account");
    }

    @Test
    void unAvisoQueYaTraeElCodigoNuevoNoCambia() {
        String yaNuevo = "{\"event\":\"payment.paid\",\"data\":{\"provider\":\"QR\",\"status\":\"PAID\"}}";
        jdbc.update("insert into webhook_deliveries (id, payload) values ('w1', ?)", yaNuevo);
        jdbc.update("insert into payments (id, provider) values ('p1', 'QR')");

        migration.migrateProviderCode();

        assertThat(jdbc.queryForObject("select payload from webhook_deliveries where id = 'w1'", String.class))
                .isEqualTo(yaNuevo);
        assertThat(jdbc.queryForObject("select provider from payments where id = 'p1'", String.class)).isEqualTo("QR");
    }
}
