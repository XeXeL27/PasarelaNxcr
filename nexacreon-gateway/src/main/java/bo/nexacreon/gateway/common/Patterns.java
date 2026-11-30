package bo.nexacreon.gateway.common;

/**
 * Reglas de texto compartidas por la API y el panel (el panel filtra con las mismas
 * expresiones al escribir). Nombres en MAYUSCULAS, con tildes y Ñ.
 */
public final class Patterns {

    /** Solo letras (con tildes y Ñ) y espacios simples. */
    public static final String PERSON_NAME = "^[A-ZÁÉÍÓÚÜÑ]+( [A-ZÁÉÍÓÚÜÑ]+)*$";

    /** Razon social o nombre comercial: letras, numeros, espacios y . , & - */
    public static final String BUSINESS_NAME = "^[A-ZÁÉÍÓÚÜÑ0-9.,&-]+( [A-ZÁÉÍÓÚÜÑ0-9.,&-]+)*$";

    public static final String DIGITS = "^[0-9]+$";

    /** Documento de identidad con complemento opcional: 1234567, 1234567-1B */
    public static final String DOCUMENT = "^[0-9]{4,15}(-[0-9A-Z]{1,3})?$";

    /** Usuario: letras sin tilde, numeros, punto, guion y guion bajo. */
    public static final String USERNAME = "^[a-z0-9._-]{4,50}$";

    /** Credenciales del banco: sin espacios. */
    public static final String NO_SPACES = "^\\S+$";

    private Patterns() {
    }
}
