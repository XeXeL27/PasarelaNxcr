package bo.nexacreon.gateway.merchant;

/**
 * ACTIVE: opera normal. SUSPENDED: no puede crear cobros, si ver su historial.
 * INACTIVE: dado de baja (borrado logico); no entra al panel ni a la API.
 */
public enum MerchantStatus {
    ACTIVE,
    SUSPENDED,
    INACTIVE
}
