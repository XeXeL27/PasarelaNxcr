package bo.nexacreon.gateway.common;

/** Registro inexistente o fuera del alcance del usuario (responde 404). */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
