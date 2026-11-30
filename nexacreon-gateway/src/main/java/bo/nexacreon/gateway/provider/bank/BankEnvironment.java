package bo.nexacreon.gateway.provider.bank;

/**
 * Ambientes del banco. Pasar del simulador a las pruebas reales y a produccion es solo cambiar
 * nexacreon.bank.environment (variable BANK_ENVIRONMENT). Ningun ambiente trae URL propia: con el
 * simulador la pasarela se habla a si misma, y con el banco real la URL la entrega el banco y se
 * configura en nexacreon.bank.base-url (BANK_BASE_URL).
 */
public enum BankEnvironment {

    /** Simulador de cobros integrado en esta misma pasarela. */
    SIMULATOR,

    /** Ambiente de pruebas del banco. Requiere credenciales y URL entregadas por el banco. */
    TEST,

    /** Produccion. Dinero real. */
    PROD;

    /** true con TEST o PROD: se habla con el banco de verdad. */
    public boolean isRealBank() {
        return this != SIMULATOR;
    }
}
