package bo.nexacreon.gateway.provider;

/**
 * Credenciales con las que se habla con el banco. null en los metodos del proveedor
 * significa "las de Nexacreon" (configuracion); un comercio en modo DIRECT usa las suyas.
 *
 * @param accountId            usuario de la API del banco
 * @param authorizationId      clave de la API del banco
 * @param destinationAccountId cuenta destino dentro de ese cliente del banco ("1" o "2")
 */
public record ProviderCredentials(String accountId, String authorizationId, String destinationAccountId) {

    @Override
    public String toString() {
        return "ProviderCredentials[accountId=" + accountId + ", authorizationId=***]";
    }
}
