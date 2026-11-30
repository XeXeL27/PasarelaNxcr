package bo.nexacreon.gateway.payment;

/**
 * A que cuenta del banco fue el dinero de un cobro (se fija al crearlo y no cambia,
 * aunque despues cambie el modo del comercio).
 *
 * NEXACREON:   cuenta de Nexacreon; se le debe el neto al comercio (liquidacion de pago).
 * MERCHANT: cuenta propia del comercio; el comercio le debe la comision a Nexacreon.
 */
public enum FundsDestination {
    NEXACREON,
    MERCHANT
}
