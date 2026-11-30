package bo.nexacreon.gateway.provider;

/** Error al hablar con un banco o procesador. */
public class ProviderException extends RuntimeException {

    private final String providerCode;
    private final int httpStatus;

    public ProviderException(String providerCode, int httpStatus, String message) {
        super(message);
        this.providerCode = providerCode;
        this.httpStatus = httpStatus;
    }

    public ProviderException(String providerCode, String message, Throwable cause) {
        super(message, cause);
        this.providerCode = providerCode;
        this.httpStatus = 0;
    }

    public String getProviderCode() {
        return providerCode;
    }

    /** Codigo HTTP que respondio el banco; 0 si no hubo respuesta (timeout, red). */
    public int getHttpStatus() {
        return httpStatus;
    }
}
