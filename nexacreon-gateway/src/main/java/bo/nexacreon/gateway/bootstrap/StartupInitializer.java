package bo.nexacreon.gateway.bootstrap;

import org.springframework.beans.factory.annotation.Value;
import bo.nexacreon.gateway.provider.bnb.BnbEnvironment;
import bo.nexacreon.gateway.provider.bnb.BnbProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.payment.PaymentRepository;
import bo.nexacreon.gateway.security.AdminProperties;
import bo.nexacreon.gateway.security.SecurityProperties;
import bo.nexacreon.gateway.security.UserService;

/**
 * Al arrancar:
 *   0. migra los datos guardados con el nombre anterior del sistema (BrandRenameMigration);
 *   1. crea el administrador inicial (nexacreon.admin.*) si no hay ninguno;
 *   2. registra como comercio cada merchant_id de cobros antiguos que no tenga ficha;
 *   3. completa funds_destination en cobros anteriores a ese campo (fueron a la cuenta de Nexacreon);
 *   4. solo con el simulador: crea el comercio de prueba TIENDA 2 (cobra en su propia cuenta BNB).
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
    private final BnbProperties bnb;

    public StartupInitializer(UserService users, MerchantService merchants, PaymentRepository payments,
                              AdminProperties admin, SecurityProperties security,
                              BrandRenameMigration rename, BnbProperties bnb) {
        this.users = users;
        this.merchants = merchants;
        this.payments = payments;
        this.admin = admin;
        this.security = security;
        this.rename = rename;
        this.bnb = bnb;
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
        users.ensureInitialAdmin(admin);
        payments.findDistinctMerchantIds().forEach(merchants::ensureLegacy);
        int filled = payments.fillMissingFundsDestination();
        if (filled > 0) {
            log.info("{} cobros antiguos marcados con destino NEXACREON", filled);
        }
        if (bnb.environment() == BnbEnvironment.SIMULATOR && demoData) {
            merchants.ensureDemoDirectMerchant(bnb.resolvedBaseUrl());
        }
    }
}
