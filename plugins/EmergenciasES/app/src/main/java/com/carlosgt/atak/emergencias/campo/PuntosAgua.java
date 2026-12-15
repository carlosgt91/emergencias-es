package com.carlosgt.atak.emergencias.campo;

import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.net.Red;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Water points and landing sites from OpenStreetMap for the area on screen: fire
 * hydrants, water tanks, suction points, fire ponds, fire stations, helipads and
 * emergency landing sites (the objects OpenFireMap shows). Each download is kept on
 * disk, so the points stay on the map offline and after a restart.
 *
 * <p>Data © OpenStreetMap contributors, ODbL. Coverage is what volunteers mapped: an
 * empty area means "not mapped", not "no hydrants".
 */
public final class PuntosAgua {

    /**
     * Public Overpass servers, tried in order: the main one is often at capacity
     * (HTTP 502/429/504), which is exactly when it is needed.
     */
    static final String[] OVERPASS = {
            "https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"
    };
    /** Largest box asked of the public Overpass server (~60 x 70 km in Spain). */
    static final double MAX_LAT = 0.6, MAX_LON = 0.8;
    public static final String GRUPO = "Puntos de agua (OSM)";

    static final int ROJO = 0xFFE53935, AZUL = 0xFF1E88E5, CIAN = 0xFF00ACC1,
            NARANJA = 0xFFFB8C00, VERDE = 0xFF43A047;

    private PuntosAgua() {
    }

    /** Overpass QL for a box (south, west, north, east). */
    static String consulta(double s, double w, double n, double e) {
        final String b = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", s, w, n, e);
        return "[out:json][timeout:60];("
                + "nwr[\"emergency\"~\"^(fire_hydrant|water_tank|suction_point|fire_water_pond"
                + "|landing_site)$\"]" + b + ";"
                + "nwr[\"amenity\"=\"fire_station\"]" + b + ";"
                + "nwr[\"aeroway\"~\"^(helipad|heliport)$\"]" + b + ";"
                + ");out center tags 5000;";
    }

    static String url(String servidor, double s, double w, double n, double e) {
        try {
            return servidor + "?data=" + URLEncoder.encode(consulta(s, w, n, e), "UTF-8");
        } catch (java.io.UnsupportedEncodingException imposible) {
            throw new IllegalStateException(imposible);
        }
    }

    static String urlRelay(String relay, double[] c) {
        return String.format(Locale.US, "%s/v1/puntosagua?bbox=%.5f,%.5f,%.5f,%.5f",
                relay.replaceAll("/+$", ""), c[0], c[1], c[2], c[3]);
    }

    static File carpeta() {
        return Ajustes.carpeta("puntosagua");
    }

    /** Downloads a box and stores it. Worker thread only. Returns what it found. */
    public static List<Rasgo> descargar(double[] caja) throws Exception {
        return descargar(caja, "", "");
    }

    /**
     * As {@link #descargar(double[])}, asking the unit relay first when one is set: it
     * keeps all of Spain ready, so it answers even when Overpass is busy or the link is
     * a satellite one. Without the relay's data it falls back to Overpass.
     */
    public static List<Rasgo> descargar(double[] caja, String relay, String token)
            throws Exception {
        if (caja[2] - caja[0] > MAX_LAT || caja[3] - caja[1] > MAX_LON)
            throw new IOException("acerca más el mapa (como mucho unos 60 km de lado)");
        byte[] json = null;
        List<Rasgo> r = null;
        IOException ultimo = null;
        if (relay != null && !relay.isEmpty()) {
            try {
                json = Red.get(urlRelay(relay, caja), 32 * 1024 * 1024, token);
                r = leer(new String(json, StandardCharsets.UTF_8));
            } catch (IOException | JSONException e) {
                ultimo = new IOException("relay: " + Red.explicar(e), e);
                json = null;
                r = null;
            }
        }
        for (String servidor : OVERPASS) {
            if (r != null)
                break;
            try {
                json = Red.get(url(servidor, caja[0], caja[1], caja[2], caja[3]), 32 * 1024 * 1024);
                r = leer(new String(json, StandardCharsets.UTF_8)); // a busy page is not JSON
                break;
            } catch (IOException | JSONException e) {
                ultimo = new IOException("OpenStreetMap (Overpass) no responde: "
                        + Red.explicar(e), e);
            }
        }
        if (r == null)
            throw ultimo;
        final String sello = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        final File f = new File(carpeta(), "osm-" + sello + ".json");
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(json);
        }
        return r;
    }

    /** Everything downloaded so far (all areas), for the map at start. */
    public static List<Rasgo> guardados() {
        final List<Rasgo> out = new ArrayList<>();
        final File[] fs = carpeta().listFiles();
        if (fs == null)
            return out;
        for (File f : fs) {
            if (!f.getName().endsWith(".json"))
                continue;
            try (InputStream in = new FileInputStream(f)) {
                out.addAll(leer(new String(Red.leer(in, 32 * 1024 * 1024),
                        StandardCharsets.UTF_8)));
            } catch (Exception ignored) {
                // a damaged file is skipped, the others kept
            }
        }
        return out;
    }

    public static boolean hay() {
        final File[] fs = carpeta().listFiles();
        return fs != null && fs.length > 0;
    }

    public static void borrar() {
        final File[] fs = carpeta().listFiles();
        if (fs != null)
            for (File f : fs)
                f.delete();
    }

    /** The points of an Overpass JSON answer, classified and described. */
    static List<Rasgo> leer(String json) throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        final JSONArray els = new JSONObject(json).optJSONArray("elements");
        if (els == null)
            return out;
        for (int i = 0; i < els.length(); i++) {
            final JSONObject el = els.optJSONObject(i);
            if (el == null)
                continue;
            double lat = el.optDouble("lat", Double.NaN), lon = el.optDouble("lon", Double.NaN);
            final JSONObject c = el.optJSONObject("center");
            if (Double.isNaN(lat) && c != null) {
                lat = c.optDouble("lat", Double.NaN);
                lon = c.optDouble("lon", Double.NaN);
            }
            final JSONObject t = el.optJSONObject("tags");
            if (Double.isNaN(lat) || Double.isNaN(lon) || t == null)
                continue;
            final String[] tipo = tipo(t);
            if (tipo == null)
                continue;
            final Rasgo r = Rasgo.punto("osm-" + el.optString("type") + el.optLong("id"), lat, lon);
            r.color = Integer.parseInt(tipo[1]);
            final String nombre = t.optString("name", t.optString("ref", ""));
            r.titulo = nombre.isEmpty() ? tipo[0] : tipo[0] + " · " + nombre;
            r.detalle = detalle(tipo[0], t);
            out.add(r);
        }
        return out;
    }

    /** {title, colour} for the tags, or null when it is none of ours. */
    static String[] tipo(JSONObject t) {
        final String em = t.optString("emergency"), am = t.optString("amenity"),
                ae = t.optString("aeroway");
        switch (em) {
            case "fire_hydrant":
                return new String[] {
                        "Hidrante", String.valueOf(ROJO)
                };
            case "water_tank":
                return new String[] {
                        "Depósito de agua", String.valueOf(AZUL)
                };
            case "fire_water_pond":
                return new String[] {
                        "Balsa contra incendios", String.valueOf(AZUL)
                };
            case "suction_point":
                return new String[] {
                        "Punto de aspiración", String.valueOf(CIAN)
                };
            case "landing_site":
                return new String[] {
                        "Zona de aterrizaje de emergencia", String.valueOf(VERDE)
                };
            default:
                break;
        }
        if ("fire_station".equals(am))
            return new String[] {
                    "Parque de bomberos", String.valueOf(NARANJA)
            };
        if ("helipad".equals(ae) || "heliport".equals(ae))
            return new String[] {
                    "heliport".equals(ae) ? "Helipuerto" : "Helisuperficie", String.valueOf(VERDE)
            };
        return null;
    }

    /** The tags a crew needs, in Spanish, then the raw ones for the rest. */
    static String detalle(String tipo, JSONObject t) {
        final StringBuilder b = new StringBuilder(tipo).append('\n');
        linea(b, t, "fire_hydrant:type", "Tipo");
        linea(b, t, "fire_hydrant:diameter", "Diámetro (mm)");
        linea(b, t, "fire_hydrant:pressure", "Presión");
        linea(b, t, "couplings", "Racores");
        linea(b, t, "couplings:type", "Tipo de racor");
        linea(b, t, "water_tank:volume", "Volumen");
        linea(b, t, "water_volume", "Volumen");
        linea(b, t, "flow_rate", "Caudal");
        linea(b, t, "access", "Acceso");
        linea(b, t, "operator", "Titular");
        linea(b, t, "surface", "Superficie");
        linea(b, t, "description", "Descripción");
        linea(b, t, "note", "Nota");
        b.append("Etiquetas OSM:");
        final Iterator<String> it = t.keys();
        while (it.hasNext()) {
            final String k = it.next();
            b.append("\n  ").append(k).append('=').append(t.optString(k));
        }
        b.append("\nFuente: © colaboradores de OpenStreetMap (ODbL). Compruébelo sobre el terreno.");
        return b.toString();
    }

    private static void linea(StringBuilder b, JSONObject t, String k, String nombre) {
        final String v = t.optString(k, "");
        if (!v.isEmpty())
            b.append(nombre).append(": ").append(v).append('\n');
    }
}
