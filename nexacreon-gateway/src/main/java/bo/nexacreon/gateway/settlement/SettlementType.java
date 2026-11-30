package bo.nexacreon.gateway.settlement;

/**
 * PAYOUT:            Nexacreon recaudo y le transfiere el neto al comercio.
 * COMMISSION_CHARGE: el dinero llego directo al comercio; el comercio le paga la comision a Nexacreon.
 */
public enum SettlementType {
    PAYOUT,
    COMMISSION_CHARGE
}
