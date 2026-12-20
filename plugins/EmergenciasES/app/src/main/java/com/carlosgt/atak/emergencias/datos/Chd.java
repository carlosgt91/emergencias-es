package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nivel y caudal de los ríos de la cuenca del Duero, del portal de datos abiertos de la
 * Confederación Hidrográfica del Duero (CHD): una estación por registro, con sus tres
 * umbrales de nivel. Coordenadas UTM ETRS89 (equivale a WGS 84), horas en UTC y «n/d»
 * donde no hay dato (comprobado el 19-12-2026 contra el visor SIRCA de la CHD).
 */
public final class Chd {

    public static final String URL = "https://datos.chduero.es/dataset/"
            + "3bc3143d-bd3a-4344-870a-2a9f0b3494db/resource/"
            + "ae2e72f4-9bb7-4933-b10b-71fdd71ec4b4/download/estado_aforos.json";

    static final int VERDE = 0xFF2E9E4F, GRIS = 0xFF9E9E9E;
    /** Una lectura más vieja que esto ya no dice cómo está el río. */
    static final long ANTIGUA_MS = 6 * 3600_000L;
    private static final String[] NIVELES = {"normal", "amarillo", "naranja", "rojo"};

    private Chd() {
    }

    /**
     * {@link Rasgo#valor}: 0 normal, 1-3 umbral superado, NaN si no se puede saber (sin
     * nivel, sin umbrales o lectura antigua). Una estación que se calla con el umbral
     * superado conserva su color: puede habérsela llevado la crecida.
     */
    public static List<Rasgo> rios(String json, long ahoraMs) throws JSONException {
        final JSONArray a = new JSONArray(json);
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            final JSONObject e = a.optJSONObject(i);
            if (e == null)
                continue;
            final double x = num(e, "utm_x"), y = num(e, "utm_y"), huso = num(e, "utm_huso");
            if (Double.isNaN(x) || Double.isNaN(y) || !(huso >= 28 && huso <= 31))
                continue;
            final double[] p = Utm.aGeo((int) huso, true, x, y);
            final Rasgo r = Rasgo.punto("chd-" + e.optString("codigo", String.valueOf(i)), p[0], p[1]);
            final double h = num(e, "h_m"), q = num(e, "q_m3s");
            final double[] umbral = {
                    num(e, "umbral_h_amarillo_m"), num(e, "umbral_h_naranja_m"),
                    num(e, "umbral_h_rojo_m")
            };
            r.tiempoMs = Lectores.fechaUtc("yyyy-MM-dd HH:mm:ss", e.optString("actualizacion"));
            final boolean antigua = r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > ANTIGUA_MS;
            final int nivel = nivel(h, umbral);
            r.valor = nivel < 0 || (nivel == 0 && antigua) ? Double.NaN : nivel;
            r.color = Double.isNaN(r.valor) ? GRIS : nivel == 3 ? Lectores.ROJO
                    : nivel == 2 ? Lectores.NARANJA : nivel == 1 ? Lectores.AMARILLO : VERDE;

            final String sitio = e.optString("punto_control", "Estación");
            r.titulo = sitio + (nivel > 0 ? " · nivel " + NIVELES[nivel] : "");
            final StringBuilder b = new StringBuilder();
            b.append("Nivel: ").append(Double.isNaN(h) ? "sin dato" : coma(h, 2) + " m");
            if (nivel > 0)
                b.append(" (supera el umbral ").append(NIVELES[nivel]).append(')');
            b.append("\nCaudal: ").append(Double.isNaN(q) ? "sin dato" : coma(q, 1) + " m³/s");
            b.append("\nUmbrales: ");
            if (nivel < 0 && (Double.isNaN(umbral[0]) && Double.isNaN(umbral[1]) && Double.isNaN(umbral[2])))
                b.append("la CHD no los publica para esta estación");
            else
                b.append("amarillo ").append(metros(umbral[0])).append(", naranja ")
                        .append(metros(umbral[1])).append(", rojo ").append(metros(umbral[2]));
            b.append("\nMunicipio: ").append(articulo(e.optString("municipio")))
                    .append(" (").append(e.optString("provincia")).append(')');
            b.append("\nMedido: ").append(r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora");
            if (antigua)
                b.append(" ⚠ lectura antigua");
            b.append("\nDato provisional, sin validar. Fuente: Confederación Hidrográfica del Duero (CHD).");
            r.detalle = b.toString();
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHD no devolvió estaciones");
        return out;
    }

    /** 0-3, o -1 si falta el nivel o no hay ningún umbral con que compararlo. */
    static int nivel(double h, double[] umbral) {
        if (Double.isNaN(h))
            return -1;
        boolean alguno = false;
        int n = 0;
        for (int i = 0; i < umbral.length; i++) {
            if (Double.isNaN(umbral[i]))
                continue;
            alguno = true;
            if (h >= umbral[i])
                n = i + 1;
        }
        return alguno ? n : -1;
    }

    /** «Royo, El» → «El Royo». */
    static String articulo(String municipio) {
        final int c = municipio.lastIndexOf(", ");
        return c < 0 ? municipio : municipio.substring(c + 2) + " " + municipio.substring(0, c);
    }

    private static double num(JSONObject e, String campo) {
        try {
            return Double.parseDouble(e.optString(campo).trim());
        } catch (NumberFormatException ex) {
            return Double.NaN; // «n/d»
        }
    }

    private static String metros(double v) {
        return Double.isNaN(v) ? "n/d" : coma(v, 2) + " m";
    }

    private static String coma(double v, int decimales) {
        return String.format(Locale.US, "%." + decimales + "f", v).replace('.', ',');
    }
}
