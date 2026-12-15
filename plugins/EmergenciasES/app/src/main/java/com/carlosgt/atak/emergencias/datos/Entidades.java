package com.carlosgt.atak.emergencias.datos;

import java.io.IOException;
import java.io.Reader;

/**
 * The features of a GeoJSON FeatureCollection, one at a time, without the whole file in memory.
 *
 * <p>A Copernicus EMS layer can be tens of MB. Read as a String and then as one JSONObject it took
 * three copies of the file at once (bytes, UTF-16 text and the parsed tree), enough to run ATAK
 * out of memory. This walks the characters, finds the top-level {@code "features"} array and hands
 * over the text of one feature at a time; the caller parses just that one with org.json.
 * Pure Java, so it runs in the JVM tests.
 */
public final class Entidades {

    /** Receives each feature's JSON text; returns false to stop reading. */
    public interface Oyente {
        boolean entidad(String json, int indice);
    }

    /** A single feature larger than this is skipped, not held. */
    static final int MAX_ENTIDAD = 8 << 20;

    private Entidades() {
    }

    /** @return how many features were handed over. */
    public static int leer(Reader in, Oyente oyente) throws IOException {
        final char[] buf = new char[16 * 1024];
        int profundidad = 0;
        boolean enCadena = false, escape = false;
        final StringBuilder cadena = new StringBuilder();
        String ultimaClave = null;
        boolean enFeatures = false;
        int nivelFeatures = -1;
        StringBuilder actual = null;
        boolean descartar = false;
        int indice = 0, entregadas = 0;

        int n;
        while ((n = in.read(buf)) != -1) {
            for (int k = 0; k < n; k++) {
                final char c = buf[k];
                if (actual != null && !descartar) {
                    if (actual.length() >= MAX_ENTIDAD) {
                        descartar = true;
                        actual.setLength(0);
                    } else {
                        actual.append(c);
                    }
                }
                if (enCadena) {
                    if (escape) {
                        escape = false;
                        if (profundidad == 1)
                            cadena.append(c);
                    } else if (c == '\\') {
                        escape = true;
                    } else if (c == '"') {
                        enCadena = false;
                        if (profundidad == 1)
                            ultimaClave = cadena.toString();
                    } else if (profundidad == 1 && cadena.length() < 64) {
                        cadena.append(c);
                    }
                    continue;
                }
                switch (c) {
                    case '"':
                        enCadena = true;
                        cadena.setLength(0);
                        break;
                    case '{':
                        if (enFeatures && profundidad == nivelFeatures && actual == null) {
                            actual = new StringBuilder(4096);
                            actual.append(c);
                            descartar = false;
                        }
                        profundidad++;
                        break;
                    case '[':
                        if (!enFeatures && profundidad == 1 && "features".equals(ultimaClave)) {
                            enFeatures = true;
                            nivelFeatures = profundidad + 1;
                        }
                        profundidad++;
                        break;
                    case '}':
                    case ']':
                        profundidad--;
                        if (actual != null && profundidad == nivelFeatures) {
                            if (!descartar) {
                                entregadas++;
                                if (!oyente.entidad(actual.toString(), indice))
                                    return entregadas;
                            }
                            indice++;
                            actual = null;
                        } else if (enFeatures && profundidad < nivelFeatures) {
                            enFeatures = false;
                        }
                        break;
                    case ',':
                    case ':':
                        break;
                    default:
                        if (profundidad == 1 && !Character.isWhitespace(c))
                            ultimaClave = null;
                        break;
                }
                if (profundidad == 1 && c == ',')
                    ultimaClave = null;
            }
        }
        return entregadas;
    }
}
