package bo.nexacreon.gateway.merchant;

/**
 * A donde va el dinero de los cobros del comercio.
 *
 * DIRECT:    los QR se generan con las credenciales del banco del propio comercio; el banco le
 *            deposita a el. Nexacreon le cobra la comision aparte.
 * COLLECTED: los QR se generan con la cuenta de Nexacreon; Nexacreon recauda y le transfiere el
 *            neto (monto - comision) en una liquidacion.
 */
public enum SettlementMode {
    DIRECT,
    COLLECTED
}
