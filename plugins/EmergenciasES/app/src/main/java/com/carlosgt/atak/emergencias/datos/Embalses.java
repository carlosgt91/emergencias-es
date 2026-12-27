package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Embalses del boletín hidrológico semanal del Ministerio (MITECO): cuánto tiene cada uno y
 * cuánto ha cambiado en la semana. Es una foto semanal, no un aforo en tiempo real.
 */
public final class Embalses {

    public static final String URL = "https://services-eu1.arcgis.com/RvnYk1PBUJ9rrAuT/arcgis/"
            + "rest/services/Embalses_Mapa/FeatureServer/0/query?where=1%3D1&outFields="
            + "embalse_nombre,ambito_nombre,agua_total,agua_actual,Porcentaje_Reserva,"
            + "Variacion_Porcentaje,fecha&outSR=4326&f=geojson";

    static final int CASI_LLENO = 0xFFFF8C00, MEDIO = 0xFF1E88E5, BAJO = 0xFFBCAAA4,
            SIN_DATO = 0xFF9E9E9E;

    private Embalses() {
    }

    static List<Rasgo> leer(String geojson) throws JSONException {
        final JSONArray fs = new JSONObject(geojson).getJSONArray("features");
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < fs.length(); i++) {
            final JSONObject f = fs.getJSONObject(i);
            final JSONObject g = f.optJSONObject("geometry"), p = f.optJSONObject("properties");
            final JSONArray c = g == null ? null : g.optJSONArray("coordinates");
            if (c == null || p == null)
                continue;
            final String nombre = p.optString("embalse_nombre").trim();
            final String cuenca = p.optString("ambito_nombre").trim();
            final Rasgo r = Rasgo.punto("emb-" + cuenca + "-" + nombre,
                    c.getDouble(1), c.getDouble(0));
            final double pct = p.optDouble("Porcentaje_Reserva");
            r.valor = pct;
            r.tiempoMs = p.optLong("fecha");
            r.color = Double.isNaN(pct) ? SIN_DATO : pct >= 90 ? CASI_LLENO
                    : pct >= 40 ? MEDIO : BAJO;
            r.titulo = "Embalse " + nombre
                    + (Double.isNaN(pct) ? "" : String.format(Locale.US, " %.0f %%", pct));
            final double variacion = p.optDouble("Variacion_Porcentaje");
            r.detalle = "Cuenca: " + cuenca + "\n"
                    + String.format(Locale.US, "Agua: %.0f de %.0f hm³\n",
                            p.optDouble("agua_actual"), p.optDouble("agua_total"))
                    + (Double.isNaN(variacion) ? "" : String.format(Locale.US,
                            "En la semana: %+.1f puntos\n", variacion))
                    + "Boletín del " + Lectores.horaLocal(r.tiempoMs).split(" ")[0]
                    + " (semanal).\nFuente: MITECO, Boletín Hidrológico.";
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("el boletín no devolvió embalses");
        return out;
    }
}
