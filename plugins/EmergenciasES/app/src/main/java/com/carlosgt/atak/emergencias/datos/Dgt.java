package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DGT road incidents (DATEX II v3, national access point) reduced to what matters in an
 * emergency: closed roads and carriageways for any cause, and hazards on the road
 * (flooding, rockfalls, avalanches, damaged surface, accidents, objects, vehicles on
 * fire, smoke, adverse weather). Lane closures for roadworks are left out: hundreds of
 * them, noise for a convoy.
 *
 * <p>The feed is ~4 MB. It is read from a file record by record, never whole, so it
 * cannot run ATAK out of memory; what is kept is a small JSON list. No XML parser:
 * the records are flat machine output, read with patterns (no DOCTYPE or entities to
 * harden). Cataluña and the Basque Country publish their own feeds; not covered.
 */
public final class Dgt {

    public static final String URL =
            "https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml";

    static final int ROJO = 0xFFE53935, AZUL = 0xFF1E88E5, NARANJA = 0xFFFB8C00,
            AMARILLO = 0xFFFDD835, MARRON = 0xFF8D6E63;

    private static final Pattern INICIO = Pattern.compile("<(\\w+:)?situationRecord[\\s>]");
    private static final String FIN = "situationRecord>";

    private Dgt() {
    }

    // ------------------------------------------------------------ filtering

    /** The kept incidents of a DATEX II file, as compact JSON. */
    public static byte[] filtrar(File xml) throws IOException {
        final JSONArray out = new JSONArray();
        try (Reader r = new InputStreamReader(new FileInputStream(xml), StandardCharsets.UTF_8)) {
            final char[] buf = new char[65536];
            final StringBuilder b = new StringBuilder();
            int n;
            while ((n = r.read(buf)) > 0) {
                b.append(buf, 0, n);
                procesar(b, out);
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Same, from text (tests). */
    static byte[] filtrar(String xml) {
        final JSONArray out = new JSONArray();
        final StringBuilder b = new StringBuilder(xml);
        procesar(b, out);
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Takes every complete record off the front of the buffer. */
    private static void procesar(StringBuilder b, JSONArray out) {
        while (true) {
            final Matcher m = INICIO.matcher(b);
            if (!m.find()) {
                // keep only a tail that could hold the start of the next opening tag
                if (b.length() > 64)
                    b.delete(0, b.length() - 64);
                return;
            }
            final int ini = m.start();
            final int fin = b.indexOf(FIN, m.end());
            if (fin < 0) {
                if (ini > 0)
                    b.delete(0, ini);
                if (b.length() > 2_000_000) // a broken file must not grow without end
                    b.setLength(0);
                return;
            }
            final JSONObject j = registro(b.substring(ini, fin + FIN.length()));
            if (j != null)
                out.put(j);
            b.delete(0, fin + FIN.length());
        }
    }

    private static String tag(String rec, String nombre) {
        final Matcher m = Pattern.compile("<(?:\\w+:)?" + nombre + ">([^<]*)</").matcher(rec);
        return m.find() ? Lectores.desescapar(m.group(1).trim()) : "";
    }

    /** The first latitude/longitude after an element opens ("from", "to"…). */
    private static double[] punto(String rec, String nombre) {
        final Matcher m = Pattern.compile("<(?:\\w+:)?" + nombre + "[\\s>]").matcher(rec);
        if (!m.find())
            return null;
        final String resto = rec.substring(m.end());
        final String la = tag(resto, "latitude"), lo = tag(resto, "longitude");
        try {
            return new double[] {
                    Double.parseDouble(la), Double.parseDouble(lo)
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final Pattern DETALLE =
            Pattern.compile("<(?:\\w+:)?(\\w+Type)>([^<]+)</");

    /** One record kept as JSON, or null when it is not for us. */
    static JSONObject registro(String rec) {
        final String gestion = tag(rec, "roadOrCarriagewayOrLaneManagementType");
        final String causa = tag(rec, "causeType");
        String detalle = "";
        final int d = rec.indexOf("detailedCauseType");
        if (d >= 0) {
            final Matcher m = DETALLE.matcher(rec.substring(d + 17));
            if (m.find())
                detalle = m.group(2).trim();
        }
        final String tipo = clase(gestion, causa, detalle);
        if (tipo == null)
            return null;
        double[] a = punto(rec, "from");
        double[] z = punto(rec, "to");
        if (a == null)
            a = punto(rec, "pointCoordinates");
        if (a == null && z != null) {
            a = z;
            z = null;
        }
        if (a == null)
            return null;
        try {
            final JSONObject j = new JSONObject();
            final Matcher id = Pattern.compile("\\sid=\"([^\"]+)\"").matcher(rec);
            j.put("id", id.find() ? id.group(1) : "");
            j.put("clase", tipo);
            j.put("gestion", gestion);
            j.put("causa", causa);
            j.put("detalle", detalle);
            j.put("via", tag(rec, "roadName"));
            j.put("km", tag(rec, "kilometerPoint"));
            j.put("municipio", tag(rec, "municipality"));
            j.put("provincia", tag(rec, "province"));
            j.put("inicio", tag(rec, "overallStartTime"));
            j.put("calzada", tag(rec, "carriageway"));
            j.put("sentido", tag(rec, "tpegDirectionRoad"));
            j.put("lat1", a[0]);
            j.put("lon1", a[1]);
            if (z != null && (z[0] != a[0] || z[1] != a[1])) {
                j.put("lat2", z[0]);
                j.put("lon2", z[1]);
            }
            return j;
        } catch (JSONException e) {
            return null;
        }
    }

    /** "cortada", "inundacion", "desprendimiento", "peligro", "meteo", or null. */
    static String clase(String gestion, String causa, String detalle) {
        final boolean corte = "roadClosed".equals(gestion) || "carriagewayClosures".equals(gestion);
        if ("flooding".equals(detalle))
            return corte ? "cortada-inundacion" : "inundacion";
        if ("rockfalls".equals(detalle) || "avalanches".equals(detalle)
                || "landslips".equals(detalle) || "mudSlide".equals(detalle))
            return corte ? "cortada-desprendimiento" : "desprendimiento";
        if (corte)
            return "cortada";
        switch (causa) {
            case "environmentalObstruction":
            case "infrastructureDamageObstruction":
            case "accident":
            case "obstruction":
                return "peligro";
            case "vehicleObstruction":
                return "vehicleOnFire".equals(detalle) ? "peligro" : null;
            case "poorEnvironment":
                return "meteo";
            default:
                return null;
        }
    }

    // ------------------------------------------------------------ drawing

    private static final Map<String, String> TEXTO = new HashMap<>();
    static {
        TEXTO.put("roadClosed", "carretera cortada");
        TEXTO.put("carriagewayClosures", "calzada cortada");
        TEXTO.put("laneClosures", "carriles cortados");
        TEXTO.put("singleAlternateLineTraffic", "paso alternativo");
        TEXTO.put("roadworks", "obras");
        TEXTO.put("flooding", "inundación");
        TEXTO.put("rockfalls", "desprendimiento de rocas");
        TEXTO.put("avalanches", "alud");
        TEXTO.put("landslips", "deslizamiento");
        TEXTO.put("mudSlide", "corriente de barro");
        TEXTO.put("damagedRoadSurface", "calzada dañada");
        TEXTO.put("accident", "accidente");
        TEXTO.put("objectOnTheRoad", "objeto en la vía");
        TEXTO.put("spillageOnTheRoad", "derrame en la vía");
        TEXTO.put("vehicleOnFire", "vehículo ardiendo");
        TEXTO.put("smokeHazard", "humo");
        TEXTO.put("rain", "lluvia");
        TEXTO.put("strongWinds", "viento fuerte");
        TEXTO.put("fog", "niebla");
        TEXTO.put("visibilityReduced", "visibilidad reducida");
        TEXTO.put("badWeather", "mal tiempo");
        TEXTO.put("snowfall", "nieve");
        TEXTO.put("ice", "hielo");
    }

    static String es(String v) {
        final String t = TEXTO.get(v);
        return t != null ? t : v;
    }

    /** The compact JSON back to things to draw. */
    public static List<Rasgo> rasgos(String json) throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        final JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            final JSONObject j = a.getJSONObject(i);
            final String clase = j.optString("clase");
            final Rasgo r;
            final String id = "dgt-" + j.optString("id", String.valueOf(i));
            if (j.has("lat2"))
                r = Rasgo.linea(id, new double[] {
                        j.getDouble("lat1"), j.getDouble("lat2")
                }, new double[] {
                        j.getDouble("lon1"), j.getDouble("lon2")
                });
            else
                r = Rasgo.punto(id, j.getDouble("lat1"), j.getDouble("lon1"));
            r.color = clase.endsWith("inundacion") ? AZUL
                    : clase.endsWith("desprendimiento") ? MARRON
                            : clase.startsWith("cortada") ? ROJO
                                    : "meteo".equals(clase) ? AMARILLO : NARANJA;
            final String via = j.optString("via");
            final String km = j.optString("km");
            final String que = clase.startsWith("cortada")
                    ? (j.optString("gestion").equals("roadClosed") ? "Cortada" : "Calzada cortada")
                    : cap(es(j.optString("detalle").isEmpty() ? j.optString("causa")
                            : j.optString("detalle")));
            r.titulo = que + (via.isEmpty() ? "" : " · " + via) + (km.isEmpty() ? "" : " km " + km);
            final StringBuilder b = new StringBuilder();
            if (!j.optString("gestion").isEmpty())
                b.append(cap(es(j.optString("gestion")))).append('\n');
            if (!j.optString("detalle").isEmpty())
                b.append("Causa: ").append(es(j.optString("detalle"))).append('\n');
            if (!via.isEmpty())
                b.append("Vía: ").append(via).append(km.isEmpty() ? "" : ", km " + km).append('\n');
            final String lugar = (j.optString("municipio") + ", " + j.optString("provincia"))
                    .replaceAll("^, |, $", "");
            if (!lugar.isEmpty())
                b.append(lugar).append('\n');
            if (!j.optString("sentido").isEmpty())
                b.append("Sentido: ").append(j.optString("sentido")).append('\n');
            final long t = Lectores.fechaUtc("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", j.optString("inicio"));
            if (t > 0) {
                r.tiempoMs = t;
                b.append("Desde: ").append(Lectores.horaLocal(t)).append('\n');
            }
            b.append("Fuente: DGT (punto de acceso nacional, DATEX II). Cataluña y País Vasco "
                    + "publican aparte.");
            r.detalle = b.toString();
            out.add(r);
        }
        return out;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
