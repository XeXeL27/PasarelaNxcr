package bo.nexacreon.gateway.common;

import java.util.Map;

/**
 * Regla de negocio incumplida (responde 422). Puede indicar el campo del formulario
 * que la provoco para que el panel lo marque en rojo.
 */
public class BusinessRuleException extends RuntimeException {

    private final Map<String, String> fields;

    public BusinessRuleException(String message) {
        super(message);
        this.fields = Map.of();
    }

    public BusinessRuleException(String field, String message) {
        super(message);
        this.fields = Map.of(field, message);
    }

    public Map<String, String> getFields() {
        return fields;
    }
}
