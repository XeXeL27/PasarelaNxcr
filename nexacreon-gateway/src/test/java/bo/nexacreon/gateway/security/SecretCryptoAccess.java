package bo.nexacreon.gateway.security;

/** Solo para tests: la clave con la que firma los JWT la pasarela cuando corre con el secreto de desarrollo. */
public final class SecretCryptoAccess {

    private SecretCryptoAccess() {
    }

    public static byte[] jwtKey() {
        return SecretCrypto.derive("jwt:", SecurityProperties.DEV_SECRET);
    }
}
