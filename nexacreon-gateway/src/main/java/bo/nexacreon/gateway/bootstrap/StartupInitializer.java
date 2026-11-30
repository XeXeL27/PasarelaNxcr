package bo.nexacreon.gateway.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.payment.PaymentRepository;
import bo.nexacreon.gateway.provider.bank.BankEnvironment;
import bo.nexacreon.gateway.provider.bank.BankProperties;
import bo.nexacreon.gateway.security.AdminProperties;
import bo.nexacreon.gateway.security.SecurityProperties;
import bo.nexacreon.gateway.security.UserService;

/**
 * Al arrancar:
 *   0. migra los datos guardados con el nombre anterior del sistema (BrandRenameMigration) y los
 *      nombres anteriores de las credenciales y del codigo del proveedor (BankRenameMigration);
 *   1. crea el administrador inicial (nexacreon.admin.*) si no hay ninguno;
 *   2. registra como comercio cada merchant_id de cobros antiguos que no tenga ficha;
 *   3. completa funds_destination en cobros anteriores a ese campo (fueron a la cuenta de Nexacreon);
 *   4. solo con el simulador: crea el comercio de prueba TIENDA 2 (cobra en su propia cuenta del banco) y
 *      corrige la direccion de aviso de las tiendas de prueba si la pasarela cambio de puerto.
 */
@Component
public class StartupInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupInitializer.class);

    private final UserService users;
    private final MerchantService merchants;
    private final PaymentRepository payments;
    private final AdminProperties admin;
    private final SecurityProperties security;
    private final BrandRenameMigration rename;
    private final BankRenameMigration bankRename;
    private final BankProperties bank;
    private final Environment env;

    public StartupInitializer(UserService users, MerchantService merchants, PaymentRepository payments,
                              AdminProperties admin, SecurityProperties security,
                              BrandRenameMigration rename, BankRenameMigration bankRename, BankProperties bank,
                              Environment env) {
        this.users = users;
        this.merchants = merchants;
        this.payments = payments;
        this.admin = admin;
        this.security = security;
        this.rename = rename;
        this.bankRename = bankRename;
        this.bank = bank;
        this.env = env;
    }

    /** Comercio de prueba con el simulador (los tests lo apagan para empezar con la base vacia). */
    @Value("${nexacreon.demo-data:true}")
    private boolean demoData;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (security.usingDevSecret()) {
            log.warn("nexacreon.security.secret no esta definido: se usa una clave de DESARROLLO. "
                    + "Definir NEXACREON_SECRET antes de produccion.");
        }
        rename.run();
        bankRename.run();
        users.ensureInitialAdmin(admin);
        payments.findDistinctMerchantIds().forEach(merchants::ensureLegacy);
        int filled = payments.fillMissingFundsDestination();
        if (filled > 0) {
            log.info("{} cobros antiguos marcados con destino NEXACREON", filled);
        }
        if (bank.environment() == BankEnvironment.SIMULATOR) {
            String hooksBase = hooksBaseUrl();
            if (demoData) {
                merchants.ensureDemoDirectMerchant(hooksBase);
            }
            merchants.repointLocalSimulatorHooks(hooksBase);
        }
    }

    /**
     * Direccion de esta pasarela vista desde ella misma, con el puerto real en que arranco
     * (local.server.port; sin servidor real, como en los tests con MockMvc, el configurado).
     */
    private String hooksBaseUrl() {
        String port = env.getProperty("local.server.port");
        if (port == null || port.isBlank()) {
            port = env.getProperty("server.port", "8080");
        }
        String ctx = env.getProperty("server.servlet.context-path", "").trim();
        if (ctx.endsWith("/")) {
            ctx = ctx.substring(0, ctx.length() - 1);
        }
        return "http://localhost:" + port + ctx;
    }
}
