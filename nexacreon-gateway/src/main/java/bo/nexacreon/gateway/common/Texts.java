package bo.nexacreon.gateway.common;

import java.util.Locale;

/** Normalizacion de textos antes de guardar. */
public final class Texts {

    private Texts() {
    }

    /** Recorta, colapsa espacios dobles y pasa a MAYUSCULAS. Null queda null. */
    public static String upper(String s) {
        String t = clean(s);
        return t == null ? null : t.toUpperCase(Locale.of("es", "BO"));
    }

    /** Recorta y colapsa espacios dobles; cadena vacia pasa a null. */
    public static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    public static String lower(String s) {
        String t = clean(s);
        return t == null ? null : t.toLowerCase(Locale.ROOT);
    }
}
