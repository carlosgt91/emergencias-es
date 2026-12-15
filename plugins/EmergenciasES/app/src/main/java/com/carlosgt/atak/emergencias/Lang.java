package com.carlosgt.atak.emergencias;

/**
 * Spanish or English for text built in code. Always Spanish: the plugin is for Spanish
 * units and the rest of its interface is Spanish; a device left in English must not
 * mix languages. The English strings stay for a later translation.
 */
public final class Lang {

    private Lang() {
    }

    public static boolean es() {
        return true;
    }

    /** Locale for dates and numbers in built text. */
    public static final java.util.Locale LOCALE = new java.util.Locale("es", "ES");

    public static String t(String es, String en) {
        return es() ? es : en;
    }
}
