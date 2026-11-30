package bo.nexacreon.gateway.merchant;

/**
 * Duracion de los QR. Al vencer, el cobro pendiente se anula en el banco y queda VENCIDO.
 * El maximo es un dia: un QR no queda cobrable mas de 24 horas.
 */
public final class QrLifetime {

    public static final int MIN_MINUTES = 5;
    public static final int MAX_MINUTES = 24 * 60;

    private QrLifetime() {
    }

    /** Duracion de un cobro: la pedida (acotada a un dia) o la del comercio. */
    public static int effective(Integer requestedMinutes, Merchant merchant) {
        int m = requestedMinutes == null ? merchant.getQrLifetimeMinutes() : requestedMinutes;
        return Math.max(1, Math.min(MAX_MINUTES, m));
    }
}
