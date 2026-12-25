package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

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

    private Chd() {
    }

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
            r.tiempoMs = Lectores.fechaUtc("yyyy-MM-dd HH:mm:ss", e.optString("actualizacion"));
            Rios.rellenar(r, e.optString("punto_control", "Estación"), num(e, "h_m"),
                    num(e, "q_m3s"), new double[] {
                            num(e, "umbral_h_amarillo_m"), num(e, "umbral_h_naranja_m"),
                            num(e, "umbral_h_rojo_m")
                    }, Double.NaN, r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > Rios.ANTIGUA_MS,
                    articulo(e.optString("municipio")) + " (" + e.optString("provincia") + ")",
                    r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora",
                    "la CHD", "Confederación Hidrográfica del Duero (CHD)");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHD no devolvió estaciones");
        return out;
    }

    /** «Royo, El» → «El Royo». */
    static String articulo(String municipio) {
        final int c = municipio.lastIndexOf(", ");
        return c < 0 ? municipio : municipio.substring(c + 2) + " " + municipio.substring(0, c);
    }

    private static double num(JSONObject e, String campo) {
        return Rios.num(e.optString(campo)); // «n/d»
    }
}
