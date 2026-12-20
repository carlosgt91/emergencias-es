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
 * harden).
 *
 * <p>Cataluña and the Basque Country publish their own files on the same server, in the
 * older DATEX II 1.0: {@link Datex1} reads their records into the same JSON.
 */
public final class Dgt {

    /** One file per traffic authority; part n of the layer is the file n. */
    public static final String[] URLS = {
            "https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml",
            "https://nap.dgt.es/datex2/sct/SituationPublication/all/content.xml",
            "https://nap.dgt.es/datex2/dt-gv/SituationPublication/all/content.xml"
    };
    public static final String[] ZONAS = {"resto de España", "Cataluña", "País Vasco"};
    private static final String[] PREFIJOS = {"dgt-", "sct-", "pv-"};
    private static final String[] FUENTES = {
            "DGT", "Servei Català de Trànsit", "Trafikoa (Gobierno Vasco)"
    };

    static final int ROJO = 0xFFE53935, AZUL = 0xFF1E88E5, NARANJA = 0xFFFB8C00,
            AMARILLO = 0xFFFDD835, MARRON = 0xFF8D6E63;

    private static final Pattern INICIO = Pattern.compile("<(\\w+:)?situationRecord[\\s>]");
    private static final String FIN = "situationRecord>";

    private Dgt() {
    }

    // ------------------------------------------------------------ filtering

    /** The kept incidents of the file of one authority (index in URLS), as compact JSON. */
    public static byte[] filtrar(File xml, int origen) throws IOException {
        final JSONArray out = new JSONArray();
        try (Reader r = new InputStreamReader(new FileInputStream(xml), StandardCharsets.UTF_8)) {
            final char[] buf = new char[65536];
            final StringBuilder b = new StringBuilder();
            int n;
            while ((n = r.read(buf)) > 0) {
                b.append(buf, 0, n);
                procesar(b, out, origen);
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Same, from text (tests). */
    static byte[] filtrar(String xml, int origen) {
        final JSONArray out = new JSONArray();
        final StringBuilder b = new StringBuilder(xml);
        procesar(b, out, origen);
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Takes every complete record off the front of the buffer. */
    private static void procesar(StringBuilder b, JSONArray out, int origen) {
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
            final String rec = b.substring(ini, fin + FIN.length());
            final JSONObject j = origen == 0 ? registro(rec) : Datex1.registro(rec);
            if (j != null) {
                try {
                    out.put(j.put("origen", origen));
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
            }
            b.delete(0, fin + FIN.length());
        }
    }

    static String tag(String rec, String nombre) {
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

    /** The kilometre post of one end of a stretch, "" when not given (DATEX II 1.0). */
    private static String kmDe(String rec, String nombre) {
        final Matcher m = Pattern.compile("<(?:\\w+:)?" + nombre + "[\\s>]").matcher(rec);
        return m.find() ? tag(rec.substring(m.end()), "kilometerPoint") : "";
    }

    /**
     * The source gives only the two ends of a stretch. Joined by a straight line, one of a few
     * km follows the road well enough; "A-5, km 4 to 407" crossed half of Spain away from it.
     * Longer than this, the two ends are drawn as points.
     */
    static final double LINEA_MAX_KM = 5;

    private static double distanciaKm(double lat1, double lon1, double lat2, double lon2) {
        return Math.hypot(lat2 - lat1, (lon2 - lon1) * Math.cos(Math.toRadians((lat1 + lat2) / 2)))
                * 111.2;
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
        try {
            final JSONObject j = new JSONObject();
            j.put("id", atributoId(rec));
            j.put("clase", tipo);
            j.put("gestion", gestion);
            j.put("causa", causa);
            j.put("detalle", detalle);
            j.put("via", tag(rec, "roadName"));
            j.put("km", tag(rec, "kilometerPoint"));
            j.put("municipio", tag(rec, "municipality"));
            j.put("provincia", tag(rec, "province"));
            j.put("inicio", tag(rec, "overallStartTime"));
            j.put("fin", tag(rec, "overallEndTime"));
            j.put("calzada", tag(rec, "carriageway"));
            j.put("sentido", tag(rec, "tpegDirectionRoad"));
            ponerPuntos(j, rec);
            return j;
        } catch (JSONException e) {
            return null;
        }
    }

    static String atributoId(String rec) {
        final Matcher id = Pattern.compile("\\sid=\"([^\"]+)\"").matcher(rec);
        return id.find() ? id.group(1) : "";
    }

    /** Its ends, or its only point. Some records carry none: kept, to be counted. */
    static void ponerPuntos(JSONObject j, String rec) throws JSONException {
        double[] a = punto(rec, "from");
        double[] z = punto(rec, "to");
        if (a == null)
            a = punto(rec, "pointCoordinates");
        if (a == null && z != null) {
            a = z;
            z = null;
        }
        if (a == null)
            return;
        j.put("lat1", a[0]);
        j.put("lon1", a[1]);
        if (z != null && (z[0] != a[0] || z[1] != a[1])) {
            j.put("lat2", z[0]);
            j.put("lon2", z[1]);
            j.put("km1", kmDe(rec, "from"));
            j.put("km2", kmDe(rec, "to"));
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
        TEXTO.put("denseFog", "niebla densa");
        TEXTO.put("roadMaintenance", "obras");
        TEXTO.put("obstruction", "obstáculo en la vía");
        TEXTO.put("environmentalObstruction", "obstáculo natural en la vía");
        TEXTO.put("infrastructureDamageObstruction", "daños en la vía");
        TEXTO.put("vehicleObstruction", "vehículo en la vía");
        TEXTO.put("poorEnvironment", "mal tiempo");
        TEXTO.put("publicEvent", "evento");
        TEXTO.put("bicycleRace", "carrera ciclista");
        TEXTO.put("athleticsMeeting", "prueba deportiva");
        TEXTO.put("motorSportRaceMeeting", "carrera de motor");
    }

    /** The detail in Spanish; one we do not know falls back to its cause, never to the code. */
    static String es(String detalle, String causa) {
        final String t = TEXTO.get(detalle);
        if (t != null)
            return t;
        final String c = TEXTO.get(causa);
        return c != null ? c : "incidencia";
    }

    static long hora(String iso) {
        final long t = Lectores.fechaUtc("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", iso);
        return t > 0 ? t : Lectores.fechaUtc("yyyy-MM-dd'T'HH:mm:ssXXX", iso);
    }

    /**
     * In force now. An end at midnight means that whole day, and an end equal to the start
     * says nothing about when it finishes: both last one more day. Any other end is a
     * forecast: two hours of margin, since hiding a live closure is the worse mistake.
     */
    static boolean vigente(JSONObject j, long ahoraMs) {
        final long ini = hora(j.optString("inicio"));
        if (ini > ahoraMs)
            return false;
        long fin = hora(j.optString("fin"));
        if (fin <= 0)
            return true;
        if (fin <= ini || j.optString("fin").contains("T00:00:00"))
            fin += 24 * 3600_000L;
        else
            fin += 2 * 3600_000L;
        return fin > ahoraMs;
    }

    /** Closures in force that come without coordinates, so are not on the map. */
    public static int sinSituar(List<byte[]> partes, long ahoraMs) {
        int n = 0;
        for (byte[] p : partes) {
            try {
                final JSONArray a = new JSONArray(new String(p, StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) {
                    final JSONObject j = a.getJSONObject(i);
                    if (!j.has("lat1") && j.optString("clase").startsWith("cortada")
                            && vigente(j, ahoraMs))
                        n++;
                }
            } catch (JSONException e) {
                // an unreadable part is already reported by leer()
            }
        }
        return n;
    }

    /** The DGT gives the direction as a code; the others, as a place name, left as it is. */
    static String sentido(String s) {
        switch (s) {
            case "both":
                return "ambos";
            case "positive":
                return "kilometraje creciente";
            case "negative":
                return "kilometraje decreciente";
            default:
                return s;
        }
    }

    /** The compact JSON back to things to draw. */
    public static List<Rasgo> rasgos(String json, long ahoraMs) throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        final JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            final JSONObject j = a.getJSONObject(i);
            if (!j.has("lat1") || !vigente(j, ahoraMs))
                continue;
            final String clase = j.optString("clase");
            final int origen = Math.max(0, Math.min(j.optInt("origen"), PREFIJOS.length - 1));
            final Rasgo r;
            final String id = PREFIJOS[origen] + j.optString("id", String.valueOf(i));
            final boolean largo = j.has("lat2") && distanciaKm(j.getDouble("lat1"),
                    j.getDouble("lon1"), j.getDouble("lat2"), j.getDouble("lon2")) > LINEA_MAX_KM;
            if (j.has("lat2") && !largo)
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
                    : cap(es(j.optString("detalle"), j.optString("causa")));
            r.titulo = que + (via.isEmpty() ? "" : " · " + via) + (km.isEmpty() ? "" : " km " + km);
            final StringBuilder b = new StringBuilder();
            if (TEXTO.containsKey(j.optString("gestion")))
                b.append(cap(TEXTO.get(j.optString("gestion")))).append('\n');
            if (!j.optString("detalle").isEmpty())
                b.append("Causa: ").append(es(j.optString("detalle"), j.optString("causa"))).append('\n');
            if (!j.optString("motivo").isEmpty())
                b.append("Motivo: ").append(j.optString("motivo").replaceAll("\\s+", " ")).append('\n');
            if (!via.isEmpty())
                b.append("Vía: ").append(via).append(km.isEmpty() ? "" : ", km " + km).append('\n');
            if (largo) {
                final String k1 = j.optString("km1"), k2 = j.optString("km2");
                b.append("Tramo largo")
                        .append(k1.isEmpty() || k2.isEmpty() ? "" : ", del km " + k1 + " al " + k2)
                        .append(": se marcan sus dos extremos; la fuente no da el trazado.\n");
            }
            final String lugar = (j.optString("municipio") + ", " + j.optString("provincia"))
                    .replaceAll("^, |, $", "");
            if (!lugar.isEmpty())
                b.append(lugar).append('\n');
            if (!j.optString("sentido").isEmpty())
                b.append("Sentido: ").append(sentido(j.optString("sentido"))).append('\n');
            final long t = hora(j.optString("inicio"));
            if (t > 0) {
                r.tiempoMs = t;
                b.append("Desde: ").append(Lectores.horaLocal(t)).append('\n');
            }
            final long fin = hora(j.optString("fin"));
            if (fin > t)
                b.append("Hasta (previsto): ").append(j.optString("fin").contains("T00:00:00")
                        ? Lectores.horaLocal(fin).substring(0, 5) : Lectores.horaLocal(fin)).append('\n');
            b.append("Fuente: ").append(FUENTES[origen])
                    .append(", punto de acceso nacional de tráfico.");
            r.detalle = b.toString();
            out.add(r);
            if (largo) {
                final Rasgo f = Rasgo.punto(id + "-fin", j.getDouble("lat2"), j.getDouble("lon2"));
                f.color = r.color;
                f.titulo = r.titulo;
                f.detalle = r.detalle;
                f.tiempoMs = r.tiempoMs;
                out.add(f);
            }
        }
        return out;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
