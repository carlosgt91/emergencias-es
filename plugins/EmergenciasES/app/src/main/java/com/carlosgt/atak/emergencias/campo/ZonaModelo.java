package com.carlosgt.atak.emergencias.campo;

import com.carlosgt.atak.emergencias.datos.Utm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zones of work, evacuation, exclusion and logistics: everything that does not touch ATAK
 * (title format, area, centre, the report, files to import), so it runs on a desktop JVM.
 *
 * <p>A zone is an ordinary ATAK drawing or point. What travels in its CoT to every device
 * (with or without this plugin) is the title, the colours and the notes, so the type, the
 * state and the unit live in the title: «EVACUACIÓN · Barrio La Torre · ACTIVA · BIEM III».
 */
public final class ZonaModelo {

    private ZonaModelo() {
    }

    public enum Tipo {
        TRABAJO("TRABAJO", 0xFF1E88E5),
        EVACUACION("EVACUACIÓN", 0xFFFF8C00),
        EXCLUSION("EXCLUSIÓN", 0xFFE00000),
        LOGISTICA("LOGÍSTICA", 0xFF2E9D32);

        public final String rotulo;
        public final int color;

        Tipo(String rotulo, int color) {
            this.rotulo = rotulo;
            this.color = color;
        }

        static Tipo de(String s) {
            final String t = normal(s);
            for (Tipo x : values())
                if (normal(x.rotulo).equals(t) || x.name().equals(t))
                    return x;
            return null;
        }
    }

    public enum Estado {
        ACTIVA, LEVANTADA;

        static Estado de(String s) {
            final String t = normal(s);
            for (Estado x : values())
                if (x.name().equals(t))
                    return x;
            return null;
        }
    }

    /** A lifted zone keeps its outline, in grey, so the record stays on the map. */
    public static final int COLOR_LEVANTADA = 0xFF8A8A8A;

    /** Kinds of logistic point (the title says which). */
    public static final String[] LOGISTICA = {"Punto de reunión", "PMA", "Helisuperficie",
            "Zona de apoyo logístico"};

    static final String SEP = " · ";

    public static final class Zona {
        public Tipo tipo;
        public String nombre = "";
        public Estado estado = Estado.ACTIVA;
        public String unidad = "";

        public String titulo() {
            final StringBuilder b = new StringBuilder(tipo.rotulo).append(SEP)
                    .append(limpio(nombre)).append(SEP).append(estado.name());
            if (!unidad.trim().isEmpty())
                b.append(SEP).append(limpio(unidad));
            return b.toString();
        }

        public int colorTrazo() {
            return estado == Estado.LEVANTADA ? COLOR_LEVANTADA : tipo.color;
        }

        /** Translucent fill; a lifted zone has none. */
        public int colorRelleno() {
            return estado == Estado.LEVANTADA ? 0x00000000 : (tipo.color & 0x00FFFFFF) | 0x40000000;
        }
    }

    /** The zone a title describes, or null if it is not one of ours. */
    public static Zona leer(String titulo) {
        if (titulo == null)
            return null;
        final String[] p = titulo.split(Pattern.quote(SEP), -1);
        if (p.length < 3 || p.length > 4)
            return null;
        final Zona z = new Zona();
        z.tipo = Tipo.de(p[0]);
        z.estado = Estado.de(p[2]);
        if (z.tipo == null || z.estado == null || p[1].trim().isEmpty())
            return null;
        z.nombre = p[1].trim();
        z.unidad = p.length == 4 ? p[3].trim() : "";
        return z;
    }

    /** No separator inside a field, or the title could not be read back. */
    static String limpio(String s) {
        return (s == null ? "" : s).replace(SEP.trim(), "-").replaceAll("\\s+", " ").trim();
    }

    private static String normal(String s) {
        if (s == null)
            return "";
        return java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    // ------------------------------------------------------------ geometry

    /** Area of a closed ring in hectares, on the UTM zone of its first point. */
    public static double hectareas(double[] lat, double[] lon) {
        final int n = lat.length;
        if (n < 3)
            return 0;
        final int zona = Utm.zona(lat[0], lon[0]);
        double s = 0;
        Utm.Punto prev = Utm.desde(lat[n - 1], lon[n - 1], zona);
        for (int i = 0; i < n; i++) {
            final Utm.Punto p = Utm.desde(lat[i], lon[i], zona);
            s += prev.este * p.northing - p.este * prev.northing;
            prev = p;
        }
        return Math.abs(s) / 2.0 / 10_000.0;
    }

    public static double hectareasCirculo(double radioM) {
        return Math.PI * radioM * radioM / 10_000.0;
    }

    /** Centre of a ring (mean of its vertices, the closing repeat not counted twice). */
    public static double[] centro(double[] lat, double[] lon) {
        int n = lat.length;
        if (n > 1 && lat[0] == lat[n - 1] && lon[0] == lon[n - 1])
            n--;
        double a = 0, b = 0;
        for (int i = 0; i < n; i++) {
            a += lat[i];
            b += lon[i];
        }
        return n == 0 ? new double[] {0, 0} : new double[] {a / n, b / n};
    }

    // ------------------------------------------------------------ the report

    /** One line of the report. Points have no ring and area 0. */
    public static final class Fila {
        public Zona zona;
        public double[] lat = new double[0], lon = new double[0];
        public double latCentro, lonCentro, hectareas;
        public String notas = "";
    }

    public static String csv(List<Fila> filas) {
        final StringBuilder b = new StringBuilder(
                "tipo;nombre;estado;unidad;superficie_ha;centro_mgrs;centro_lat;centro_lon\n");
        for (Fila f : filas) {
            b.append(f.zona.tipo.rotulo).append(';').append(celda(f.zona.nombre)).append(';')
                    .append(f.zona.estado.name()).append(';').append(celda(f.zona.unidad)).append(';')
                    .append(String.format(Locale.US, "%.2f", f.hectareas)).append(';')
                    .append(Utm.mgrs(f.latCentro, f.lonCentro, 5)).append(';')
                    .append(String.format(Locale.US, "%.6f;%.6f", f.latCentro, f.lonCentro))
                    .append('\n');
        }
        return b.toString();
    }

    /** A spreadsheet must not run a free text as a formula; ';' would split the row. */
    private static String celda(String s) {
        String t = (s == null ? "" : s).replace(';', ',').replace('\n', ' ');
        if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0)
            t = "'" + t;
        return t;
    }

    public static String kml(String titulo, List<Fila> filas) {
        final StringBuilder b = new StringBuilder(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>")
                        .append("<name>").append(xml(titulo)).append("</name>");
        for (Fila f : filas) {
            final int c = f.zona.colorTrazo();
            final String abgr = String.format(Locale.US, "%02x%02x%02x%02x", 0xFF, c & 0xFF,
                    (c >> 8) & 0xFF, (c >> 16) & 0xFF);
            final String relleno = String.format(Locale.US, "%02x%s", f.zona.estado == Estado.LEVANTADA ? 0 : 0x40,
                    abgr.substring(2));
            b.append("<Placemark><name>").append(xml(f.zona.titulo())).append("</name><description>")
                    .append(xml(String.format(Locale.US, "%s · %.2f ha · centro %s%s", f.zona.estado.name(),
                            f.hectareas, Utm.mgrs(f.latCentro, f.lonCentro, 5),
                            f.notas.isEmpty() ? "" : "\n" + f.notas)))
                    .append("</description><Style><LineStyle><color>").append(abgr)
                    .append("</color><width>3</width></LineStyle><PolyStyle><color>").append(relleno)
                    .append("</color></PolyStyle></Style>");
            if (f.lat.length >= 3) {
                b.append("<Polygon><outerBoundaryIs><LinearRing><coordinates>");
                for (int i = 0; i < f.lat.length; i++)
                    b.append(String.format(Locale.US, "%.7f,%.7f,0 ", f.lon[i], f.lat[i]));
                if (f.lat[0] != f.lat[f.lat.length - 1] || f.lon[0] != f.lon[f.lon.length - 1])
                    b.append(String.format(Locale.US, "%.7f,%.7f,0", f.lon[0], f.lat[0]));
                b.append("</coordinates></LinearRing></outerBoundaryIs></Polygon>");
            } else {
                b.append(String.format(Locale.US, "<Point><coordinates>%.7f,%.7f,0</coordinates></Point>",
                        f.lonCentro, f.latCentro));
            }
            b.append("</Placemark>");
        }
        return b.append("</Document></kml>\n").toString();
    }

    static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ------------------------------------------------------------ files to import

    /** A ring and its name, read from a file the 112 or Civil Protection sends. */
    public static final class Area {
        public String nombre = "";
        public double[] lat, lon;
    }

    private static final Pattern PLACEMARK = Pattern.compile("<Placemark\\b.*?</Placemark>", Pattern.DOTALL);
    private static final Pattern NOMBRE = Pattern.compile("<name>\\s*(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?\\s*</name>",
            Pattern.DOTALL);
    private static final Pattern EXTERIOR = Pattern.compile(
            "<outerBoundaryIs>.*?<coordinates>(.*?)</coordinates>", Pattern.DOTALL);

    /** Outer rings of every polygon in a KML (holes are dropped: a zone is its outline). */
    public static List<Area> kmlAreas(String kml) {
        final List<Area> out = new ArrayList<>();
        final Matcher pm = PLACEMARK.matcher(kml);
        while (pm.find()) {
            final String p = pm.group();
            final Matcher nm = NOMBRE.matcher(p);
            final String nombre = nm.find() ? desescapar(nm.group(1).trim()) : "";
            final Matcher em = EXTERIOR.matcher(p);
            int k = 0;
            while (em.find()) {
                final Area a = anillo(em.group(1));
                if (a == null)
                    continue;
                a.nombre = k++ == 0 ? nombre : nombre + " (" + k + ")";
                out.add(a);
            }
        }
        return out;
    }

    private static Area anillo(String coords) {
        final String[] t = coords.trim().split("\\s+");
        final double[] la = new double[t.length], lo = new double[t.length];
        int n = 0;
        for (String c : t) {
            final String[] v = c.split(",");
            if (v.length < 2)
                continue;
            try {
                lo[n] = Double.parseDouble(v[0]);
                la[n] = Double.parseDouble(v[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (Math.abs(la[n]) <= 90 && Math.abs(lo[n]) <= 180)
                n++;
        }
        return cerrar(la, lo, n);
    }

    private static Area cerrar(double[] la, double[] lo, int n) {
        if (n > 1 && la[0] == la[n - 1] && lo[0] == lo[n - 1])
            n--;   // the ring is stored open; ATAK closes it
        if (n < 3)
            return null;
        final Area a = new Area();
        a.lat = java.util.Arrays.copyOf(la, n);
        a.lon = java.util.Arrays.copyOf(lo, n);
        return a;
    }

    private static String desescapar(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
    }

    private static final String[] CLAVES_NOMBRE = {"name", "nombre", "NOMBRE", "Name", "title", "titulo"};

    /** Outer rings of Polygon and MultiPolygon features of a GeoJSON (WGS 84). */
    public static List<Area> geojsonAreas(String texto) throws JSONException {
        final JSONObject root = new JSONObject(texto);
        final List<Area> out = new ArrayList<>();
        final JSONArray fs = "Feature".equals(root.optString("type"))
                ? new JSONArray().put(root) : root.optJSONArray("features");
        if (fs == null)
            return out;
        for (int i = 0; i < fs.length(); i++) {
            final JSONObject f = fs.optJSONObject(i);
            if (f == null)
                continue;
            final JSONObject g = f.optJSONObject("geometry");
            final JSONObject pr = f.optJSONObject("properties");
            String nombre = "";
            for (String k : CLAVES_NOMBRE)
                if (pr != null && !pr.optString(k).isEmpty()) {
                    nombre = pr.optString(k);
                    break;
                }
            if (g == null)
                continue;
            final List<JSONArray> polys = new ArrayList<>();
            if ("Polygon".equals(g.optString("type")))
                polys.add(g.optJSONArray("coordinates"));
            else if ("MultiPolygon".equals(g.optString("type"))) {
                final JSONArray m = g.optJSONArray("coordinates");
                for (int k = 0; m != null && k < m.length(); k++)
                    polys.add(m.optJSONArray(k));
            }
            int k = 0;
            for (JSONArray poly : polys) {
                final JSONArray ring = poly == null ? null : poly.optJSONArray(0);
                if (ring == null)
                    continue;
                final double[] la = new double[ring.length()], lo = new double[ring.length()];
                int n = 0;
                for (int j = 0; j < ring.length(); j++) {
                    final JSONArray p = ring.optJSONArray(j);
                    if (p == null || p.length() < 2)
                        continue;
                    lo[n] = p.optDouble(0, Double.NaN);
                    la[n] = p.optDouble(1, Double.NaN);
                    if (!Double.isNaN(la[n]) && !Double.isNaN(lo[n]) && Math.abs(la[n]) <= 90
                            && Math.abs(lo[n]) <= 180)
                        n++;
                }
                final Area a = cerrar(la, lo, n);
                if (a == null)
                    continue;
                a.nombre = k++ == 0 ? nombre : nombre + " (" + k + ")";
                out.add(a);
            }
        }
        return out;
    }
}
