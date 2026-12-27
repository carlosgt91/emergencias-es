package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Turns what each source sends into {@link Rasgo}s. Plain Java (org.json and the JDK XML
 * parser exist both on Android and on the JVM), so every reader is unit-tested.
 */
public final class Lectores {

    /** Never draw more than this from one source: the panel says when it cuts. */
    public static final int MAXIMO = 3000;

    static final int ROJO = 0xFFFF2020, NARANJA = 0xFFFF8C00, AMARILLO = 0xFFFFD700,
            MARRON = 0xFF8B4513, AZUL = 0xFF1E90FF, MORADO = 0xFFB040FF;

    private Lectores() {
    }

    /** Colour by age: red under 6 h, orange under 24 h, yellow older. */
    static int colorPorEdad(long tiempoMs, long ahoraMs) {
        if (tiempoMs <= 0)
            return AMARILLO;
        final long h = (ahoraMs - tiempoMs) / 3600000L;
        return h < 6 ? ROJO : h < 24 ? NARANJA : AMARILLO;
    }

    static long fechaUtc(String patron, String texto) {
        try {
            final SimpleDateFormat f = new SimpleDateFormat(patron, Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            final Date d = f.parse(texto.trim());
            return d == null ? 0 : d.getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    public static String horaLocal(long ms) {
        if (ms <= 0)
            return "?";
        final SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(new Date(ms));
    }

    // ---------------------------------------------------------------- NASA FIRMS

    /**
     * FIRMS area API CSV (VIIRS or MODIS). Columns are found by name: latitude, longitude,
     * acq_date, acq_time (HHMM UTC), satellite, instrument, confidence, frp.
     */
    public static List<Rasgo> firms(String csv, long ahoraMs) {
        final List<Rasgo> out = new ArrayList<>();
        final String[] lineas = csv.trim().split("\r?\n");
        final Map<String, Integer> col = new HashMap<>();
        final String[] cab = lineas[0].split(",");
        for (int i = 0; i < cab.length; i++)
            col.put(cab[i].trim().toLowerCase(Locale.ROOT), i);
        if (!col.containsKey("latitude") || !col.containsKey("longitude"))
            throw new IllegalArgumentException(
                    "FIRMS no devolvió un CSV de focos: " + lineas[0].trim());
        for (int k = 1; k < lineas.length && out.size() < MAXIMO; k++) {
            final String[] c = lineas[k].split(",", -1);
            try {
                final double lat = Double.parseDouble(c[col.get("latitude")]);
                final double lon = Double.parseDouble(c[col.get("longitude")]);
                final String fecha = campo(c, col, "acq_date");
                String hora = campo(c, col, "acq_time");
                while (hora.length() < 4)
                    hora = "0" + hora;
                final long t = fechaUtc("yyyy-MM-dd HHmm", fecha + " " + hora);
                final Rasgo r = Rasgo.punto("firms-" + lat + "," + lon + "@" + t, lat, lon);
                r.tiempoMs = t;
                r.color = colorPorEdad(t, ahoraMs);
                final String inst = campo(c, col, "instrument");
                r.titulo = "Foco " + (inst.isEmpty() ? "FIRMS" : inst);
                r.detalle = "Detección por satélite (NASA FIRMS)\n"
                        + "Hora: " + horaLocal(t) + "\n"
                        + "Satélite: " + campo(c, col, "satellite") + " " + inst + "\n"
                        + "Confianza: " + confianza(campo(c, col, "confidence")) + "\n"
                        + "Potencia radiativa: " + campo(c, col, "frp") + " MW\n"
                        + "La posición tiene un error de unos 375 m (VIIRS) o 1 km (MODIS).";
                out.add(r);
            } catch (RuntimeException fila) {
                // one broken row does not hide the rest
            }
        }
        return out;
    }

    private static String campo(String[] c, Map<String, Integer> col, String nombre) {
        final Integer i = col.get(nombre);
        return i == null || i >= c.length ? "" : c[i].trim();
    }

    private static String confianza(String v) {
        switch (v.toLowerCase(Locale.ROOT)) {
            case "l":
            case "low":
                return "baja";
            case "n":
            case "nominal":
                return "normal";
            case "h":
            case "high":
                return "alta";
            default:
                return v.isEmpty() ? "?" : v + " %";
        }
    }

    // ---------------------------------------------------------------- GeoJSON

    /** Called for every feature read, to give it a title, text and colour. */
    public interface Estilo {
        void aplicar(Rasgo r, JSONObject propiedades);
    }

    /**
     * Points, lines and polygons of a GeoJSON FeatureCollection, lon/lat order (RFC 7946).
     * MultiPolygons become one Rasgo per part; holes are ignored.
     */
    public static List<Rasgo> geojson(String json, String prefijo, Estilo estilo)
            throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        final JSONArray fs = new JSONObject(json).optJSONArray("features");
        if (fs == null)
            return out;
        for (int i = 0; i < fs.length() && out.size() < MAXIMO; i++)
            entidad(out, fs.optJSONObject(i), prefijo + "-" + i, estilo);
        return out;
    }

    /**
     * The same as {@link #geojson(String, String, Estilo)}, read from a file one feature at a
     * time ({@link Entidades}): never the whole layer in memory.
     */
    public static List<Rasgo> geojson(java.io.File archivo, final String prefijo, final Estilo estilo)
            throws java.io.IOException {
        final List<Rasgo> out = new ArrayList<>();
        try (java.io.Reader in = new java.io.BufferedReader(new java.io.InputStreamReader(
                new java.io.FileInputStream(archivo), java.nio.charset.StandardCharsets.UTF_8))) {
            Entidades.leer(in, new Entidades.Oyente() {
                @Override
                public boolean entidad(String json, int i) {
                    try {
                        Lectores.entidad(out, new JSONObject(json), prefijo + "-" + i, estilo);
                    } catch (JSONException malformada) {
                        // skip it, like a malformed geometry
                    }
                    return out.size() < MAXIMO;
                }
            });
        }
        return out;
    }

    /** One GeoJSON feature into out (one Rasgo per part of a multi-geometry). */
    private static void entidad(List<Rasgo> out, JSONObject f, String id, Estilo estilo) {
        if (f == null)
            return;
        final JSONObject g = f.optJSONObject("geometry");
        JSONObject props = f.optJSONObject("properties");
        if (props == null)
            props = new JSONObject();
        if (g == null)
            return;
        final String tipo = g.optString("type");
        final JSONArray co = g.optJSONArray("coordinates");
        if (co == null)
            return;
        try {
            if ("Point".equals(tipo)) {
                meter(out, Rasgo.punto(id, co.getDouble(1), co.getDouble(0)), estilo, props);
            } else if ("Polygon".equals(tipo)) {
                meter(out, anillo(id, co.getJSONArray(0)), estilo, props);
            } else if ("LineString".equals(tipo)) {
                final Rasgo r = linea(id, co);
                meter(out, r, estilo, props);
            } else if ("MultiLineString".equals(tipo)) {
                for (int p = 0; p < co.length() && out.size() < MAXIMO; p++) {
                    final Rasgo r = linea(id + "." + p, co.getJSONArray(p));
                    meter(out, r, estilo, props);
                }
            } else if ("MultiPolygon".equals(tipo)) {
                for (int p = 0; p < co.length() && out.size() < MAXIMO; p++) {
                    meter(out, anillo(id + "." + p, co.getJSONArray(p).getJSONArray(0)), estilo,
                            props);
                }
            }
        } catch (JSONException | RuntimeException rasgo) {
            // malformed geometry: skip it
        }
    }

    private static void meter(List<Rasgo> out, Rasgo r, Estilo estilo, JSONObject props) {
        if (r == null)
            return;
        estilo.aplicar(r, props);
        if (!r.descartar)
            out.add(r);
    }

    private static Rasgo linea(String id, JSONArray pts) throws JSONException {
        final int n = pts.length();
        if (n < 2)
            return null;
        final double[] la = new double[n], lo = new double[n];
        for (int i = 0; i < n; i++) {
            final JSONArray p = pts.getJSONArray(i);
            lo[i] = p.getDouble(0);
            la[i] = p.getDouble(1);
        }
        return Rasgo.linea(id, la, lo);
    }

    private static Rasgo anillo(String id, JSONArray ring) throws JSONException {
        int n = ring.length();
        if (n > 1) {
            final JSONArray a = ring.getJSONArray(0), b = ring.getJSONArray(n - 1);
            if (a.getDouble(0) == b.getDouble(0) && a.getDouble(1) == b.getDouble(1))
                n--; // closed ring: ATAK closes it itself
        }
        if (n < 3)
            return null;
        final double[] la = new double[n], lo = new double[n];
        for (int i = 0; i < n; i++) {
            final JSONArray p = ring.getJSONArray(i);
            lo[i] = p.getDouble(0);
            la[i] = p.getDouble(1);
        }
        return Rasgo.poligono(id, la, lo);
    }

    /** EFFIS/GWIS active fires today (VIIRS, MODIS, Sentinel-3). */
    public static List<Rasgo> effisFocos(String json, final long ahoraMs)
            throws JSONException {
        return geojson(json, "gwis", new Estilo() {
            @Override
            public void aplicar(Rasgo r, JSONObject p) {
                final long t = fechaUtc("yyyy-MM-dd HH:mm:ss", p.optString("acq_at"));
                r.tiempoMs = t;
                r.color = colorPorEdad(t, ahoraMs);
                r.titulo = "Foco (EFFIS)";
                r.detalle = "Foco activo por satélite (Copernicus EFFIS)\n"
                        + "Hora: " + horaLocal(t) + "\n"
                        + "Fuente: Unión Europea, Copernicus EMS – EFFIS (JRC).";
            }
        });
    }

    /**
     * EFFIS burnt areas of the last 30 days (MODIS/VIIRS mapped), Spain only: the
     * boxes also catch Portugal, France and North Africa.
     */
    public static List<Rasgo> effisPerimetros(String json) throws JSONException {
        final List<Rasgo> todos = geojson(json, "effis", new Estilo() {
            @Override
            public void aplicar(Rasgo r, JSONObject p) {
                final long t = fechaUtc("yyyy-MM-dd HH:mm:ss", p.optString("FIREDATE"));
                final String ha = p.optString("AREA_HA", "");
                r.tiempoMs = t;
                r.color = MARRON;
                r.titulo = "Área quemada " + (ha.isEmpty()
                        ? String.format(Locale.US, "%.0f", r.hectareas()) : ha) + " ha";
                r.detalle = "Área quemada cartografiada por satélite (Copernicus EFFIS)\n"
                        + "Municipio: " + p.optString("COMMUNE", "?") + " ("
                        + p.optString("PROVINCE", "?") + ")\n"
                        + "Inicio detectado: " + horaLocal(t) + "\n"
                        + "Superficie: " + (ha.isEmpty() ? "?" : ha) + " ha\n"
                        + "Fuente: Unión Europea, Copernicus EMS – EFFIS (JRC).";
                r.pais = p.optString("COUNTRY", "");
            }
        });
        final List<Rasgo> out = new ArrayList<>();
        for (Rasgo r : todos)
            if (r.pais.isEmpty() || "ES".equals(r.pais))
                out.add(r);
        return out;
    }

    // ---------------------------------------------------------------- Copernicus EMS

    /** One activation of the Rapid Mapping service. */
    public static final class Activacion {
        public String codigo = "", nombre = "", categoria = "";
        public long eventoMs, activacionMs;
        public boolean cerrada;
        public int productos;
        public double lat = Double.NaN, lon = Double.NaN;
    }

    private static final Pattern PUNTO_WKT = Pattern
            .compile("POINT\\s*\\(\\s*(-?[0-9.]+)\\s+(-?[0-9.]+)\\s*\\)");

    public static List<Activacion> activaciones(String json) throws JSONException {
        final List<Activacion> out = new ArrayList<>();
        final JSONArray rs = new JSONObject(json).optJSONArray("results");
        if (rs == null)
            return out;
        for (int i = 0; i < rs.length(); i++) {
            final JSONObject o = rs.optJSONObject(i);
            if (o == null)
                continue;
            final Activacion a = new Activacion();
            a.codigo = o.optString("code");
            a.nombre = o.optString("name");
            a.categoria = o.optString("category");
            a.cerrada = o.optBoolean("closed");
            a.productos = o.optInt("n_products");
            a.eventoMs = fechaUtc("yyyy-MM-dd'T'HH:mm:ss", cortar(o.optString("eventTime")));
            a.activacionMs = fechaUtc("yyyy-MM-dd'T'HH:mm:ss",
                    cortar(o.optString("activationTime")));
            final Matcher m = PUNTO_WKT.matcher(o.optString("centroid"));
            if (m.find()) {
                a.lon = Double.parseDouble(m.group(1));
                a.lat = Double.parseDouble(m.group(2));
            }
            if (!a.codigo.isEmpty())
                out.add(a);
        }
        return out;
    }

    private static String cortar(String s) {
        return s.length() > 19 ? s.substring(0, 19) : s;
    }

    /** Markers for the activations of the last {@code dias} days (and any still open). */
    public static List<Rasgo> copernicus(String json, long ahoraMs, int dias)
            throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        for (Activacion a : activaciones(json)) {
            if (Double.isNaN(a.lat))
                continue;
            if (a.cerrada && ahoraMs - a.activacionMs > dias * 86400000L)
                continue;
            final Rasgo r = Rasgo.punto("cems-" + a.codigo, a.lat, a.lon);
            r.tiempoMs = a.activacionMs;
            r.color = "Flood".equalsIgnoreCase(a.categoria) ? AZUL
                    : "Wildfire".equalsIgnoreCase(a.categoria) ? ROJO : MORADO;
            r.titulo = a.codigo + " " + categoria(a.categoria);
            r.detalle = a.nombre + "\n"
                    + "Activación: " + horaLocal(a.activacionMs)
                    + (a.cerrada ? " (cerrada)" : " (abierta)") + "\n"
                    + "Productos: " + a.productos + "\n"
                    + "Los mapas se descargan desde el panel (Copernicus).\n"
                    + "Fuente: Copernicus Emergency Management Service.";
            out.add(r);
        }
        return out;
    }

    public static String categoria(String c) {
        switch (c.toLowerCase(Locale.ROOT)) {
            case "flood":
                return "Inundación";
            case "wildfire":
                return "Incendio";
            case "earthquake":
                return "Terremoto";
            case "storm":
                return "Tormenta";
            case "industrial accident":
                return "Accidente industrial";
            case "mass movement":
                return "Deslizamiento";
            default:
                return c;
        }
    }

    private static final Pattern ANILLO_WKT = Pattern.compile("\\(\\(([^()]+)\\)");

    /** Outer rings of a WKT POLYGON / MULTIPOLYGON (lon lat order), as Rasgos. */
    public static List<Rasgo> wkt(String wkt, String prefijo) {
        final List<Rasgo> out = new ArrayList<>();
        final Matcher m = ANILLO_WKT.matcher(wkt);
        int k = 0;
        while (m.find()) {
            final String[] pts = m.group(1).split(",");
            int n = pts.length;
            final double[] la = new double[n], lo = new double[n];
            int j = 0;
            for (String p : pts) {
                final String[] xy = p.trim().split("\\s+");
                if (xy.length < 2)
                    continue;
                try {
                    lo[j] = Double.parseDouble(xy[0]);
                    la[j] = Double.parseDouble(xy[1]);
                    j++;
                } catch (NumberFormatException ignored) {
                }
            }
            if (j > 1 && la[0] == la[j - 1] && lo[0] == lo[j - 1])
                j--;
            if (j >= 3)
                out.add(Rasgo.poligono(prefijo + "-" + (k++), java.util.Arrays.copyOf(la, j),
                        java.util.Arrays.copyOf(lo, j)));
        }
        return out;
    }

    /** One product of an activation detail: what to download. */
    public static final class Producto {
        public String aoi = "", tipo = "", nombreAoi = "";
        public boolean seguimiento;
    }

    /** AOI extents and products of public-activations/?code=EMSR… */
    public static List<Rasgo> aois(String detalle, String codigo, List<Producto> productos)
            throws JSONException {
        final List<Rasgo> out = new ArrayList<>();
        JSONObject o = new JSONObject(detalle);
        final JSONArray rs = o.optJSONArray("results");
        if (rs != null && rs.length() > 0)
            o = rs.getJSONObject(0);
        final JSONArray aois = o.optJSONArray("aois");
        if (aois == null)
            return out;
        for (int i = 0; i < aois.length(); i++) {
            final JSONObject a = aois.getJSONObject(i);
            final int num = a.optInt("number", i + 1);
            final String nom = a.optString("name");
            for (Rasgo r : wkt(a.optString("extent"), codigo + "-aoi" + num)) {
                r.color = MORADO;
                r.relleno = false;
                r.titulo = String.format(Locale.US, "%s AOI%02d %s", codigo, num, nom);
                r.detalle = "Zona de interés de la activación " + codigo + "\n" + nom
                        + "\nFuente: Copernicus Emergency Management Service.";
                out.add(r);
            }
            final JSONArray ps = a.optJSONArray("products");
            if (ps == null || productos == null)
                continue;
            for (int k = 0; k < ps.length(); k++) {
                final JSONObject p = ps.getJSONObject(k);
                final Producto pr = new Producto();
                pr.aoi = String.format(Locale.US, "AOI%02d", num);
                pr.nombreAoi = nom;
                pr.tipo = p.optString("type");
                pr.seguimiento = p.optBoolean("monitoring");
                if (!pr.tipo.isEmpty())
                    productos.add(pr);
            }
        }
        return out;
    }

    /** Layers of a product zip worth drawing, by file-name fragment. */
    static final String[] CAPAS_PRODUCTO = {
            "observedEvent", "modelledEvent", "floodTrace", "floodDepth", "builtUp",
            "transportation", "facilities"
    };

    public static boolean capaDeProducto(String nombre) {
        if (!nombre.endsWith(".json"))
            return false;
        for (String c : CAPAS_PRODUCTO)
            if (nombre.contains(c))
                return true;
        return false;
    }

    /** One GeoJSON layer of a Copernicus product. */
    public static List<Rasgo> productoCopernicus(String json, String prefijo)
            throws JSONException {
        return geojson(json, prefijo, ESTILO_PRODUCTO);
    }

    /** The same, from the file on disk, one feature at a time (layers can be tens of MB). */
    public static List<Rasgo> productoCopernicus(java.io.File archivo, String prefijo)
            throws java.io.IOException {
        return geojson(archivo, prefijo, ESTILO_PRODUCTO);
    }

    private static final Estilo ESTILO_PRODUCTO = new Estilo() {
            @Override
            public void aplicar(Rasgo r, JSONObject p) {
                final String desc = p.optString("obj_desc", p.optString("obj_type", ""));
                final String valor = p.optString("value", p.optString("notation", ""));
                final String dano = p.optString("damage_gra", p.optString("damage_gr", ""));
                final String d = dano.toLowerCase(Locale.ROOT);
                r.titulo = (desc + " " + valor).trim();
                if (r.titulo.isEmpty())
                    r.titulo = p.optString("simplified", "");
                if (!dano.isEmpty())
                    r.titulo = (r.titulo + " · " + dano).trim();
                final String t = r.titulo.toLowerCase(Locale.ROOT);
                if (d.startsWith("no visible") || d.startsWith("not affected")) {
                    r.descartar = true; // thousands of intact roads and buildings: noise
                    return;
                }
                r.color = d.contains("destroyed") ? ROJO
                        : d.startsWith("damaged") ? NARANJA
                                : d.contains("possibly") ? AMARILLO
                                        : t.contains("flood") || t.contains("inund") ? AZUL
                                                : t.contains("burn") || t.contains("fire") ? ROJO
                                                        : MORADO;
                final StringBuilder b = new StringBuilder();
                final Iterator<String> it = p.keys();
                while (it.hasNext()) {
                    final String k = it.next();
                    final String v = p.optString(k);
                    if (!v.isEmpty() && !"null".equals(v))
                        b.append(k).append(": ").append(v).append('\n');
                }
                b.append("Fuente: Copernicus Emergency Management Service.");
                r.detalle = b.toString();
            }
        };

    // ---------------------------------------------------------------- IGN

    private static final Pattern MAGNITUD = Pattern.compile("magnitud\\s+([0-9.]+)");
    private static final Pattern LUGAR = Pattern.compile(" en (.+?) en la fecha");

    private static final String FICHA_IGN = "https://www.ign.es/web/ign/portal/sis-catalogo-terremotos/"
            + "-/catalogo-terremotos/detailTerremoto?evid=";

    /**
     * Los terremotos de los últimos diez días tal como los carga el mapa del IGN
     * (terremotos.js: {@code var dias10 = GeoJSON}): todos, con profundidad y, si se han
     * sentido, la intensidad. El RSS solo trae unos pocos.
     */
    private static List<Rasgo> sismosDelMapa(String js) throws org.json.JSONException {
        final Matcher m = Pattern.compile("var\\s+dias10\\s*=\\s*").matcher(js);
        if (!m.find())
            throw new org.json.JSONException("el IGN no devolvió terremotos");
        final org.json.JSONArray fs = new org.json.JSONObject(
                new org.json.JSONTokener(js.substring(m.end()))).getJSONArray("features");
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < fs.length() && out.size() < MAXIMO; i++) {
            final org.json.JSONObject x = fs.getJSONObject(i);
            final org.json.JSONObject p = x.optJSONObject("properties");
            final org.json.JSONObject g = x.optJSONObject("geometry");
            final org.json.JSONArray c = g == null ? null : g.optJSONArray("coordinates");
            if (p == null || c == null)
                continue;
            final Rasgo r = Rasgo.punto("ign-" + p.optString("evid"), c.getDouble(1),
                    c.getDouble(0));
            r.tiempoMs = fechaUtc("yyyy-MM-dd HH:mm:ss", p.optString("fecha"));
            r.valor = p.optDouble("mag");
            final String intensidad = p.optString("intensidad").trim();
            final boolean sentido = !intensidad.isEmpty();
            r.color = Double.isNaN(r.valor) ? AMARILLO : r.valor >= 4.5 ? ROJO
                    : r.valor >= 3.5 ? NARANJA : AMARILLO;
            r.titulo = (Double.isNaN(r.valor) ? "Sismo" : String.format(Locale.US, "Sismo M%.1f",
                    r.valor)) + (sentido ? SENTIDO + intensidad + ")" : "");
            r.detalle = p.optString("loc") + "\nProfundidad: " + p.optString("depth") + " km\n"
                    + "Fecha: " + p.optString("fecha") + " UTC\n"
                    + "Ficha: " + FICHA_IGN + p.optString("evid") + "\n"
                    + "Fuente: Instituto Geográfico Nacional.";
            out.add(r);
        }
        if (out.isEmpty())
            throw new org.json.JSONException("el IGN no devolvió terremotos");
        return out;
    }

    static final String SENTIDO = " · sentido (";

    /** Earthquakes in and around Spain: the IGN map data, or its RSS (an older relay). */
    public static List<Rasgo> sismos(byte[] xml, long ahoraMs) throws Exception {
        final String doc = new String(xml, Charset.forName("UTF-8"));
        if (doc.trim().startsWith("var "))
            return sismosDelMapa(doc);
        final Matcher items = ITEM.matcher(doc);
        final List<Rasgo> out = new ArrayList<>();
        while (items.find() && out.size() < MAXIMO) {
            final String it = items.group(1);
            try {
                final double lat = Double.parseDouble(texto(it, "geo:lat"));
                final double lon = Double.parseDouble(texto(it, "geo:long"));
                final String desc = texto(it, "description");
                final String titulo = texto(it, "title");
                final String fecha = titulo.replaceFirst("^.*?(\\d{2}/\\d{2}/\\d{4} \\d{1,2}:\\d{2}:\\d{2}).*$", "$1");
                final long t = fechaUtc("dd/MM/yyyy H:mm:ss", fecha);
                final Matcher mm = MAGNITUD.matcher(desc);
                final double mag = mm.find() ? Double.parseDouble(mm.group(1)) : Double.NaN;
                final Matcher ml = LUGAR.matcher(desc);
                final Rasgo r = Rasgo.punto("ign-" + texto(it, "guid").hashCode(), lat, lon);
                r.tiempoMs = t;
                r.valor = mag;
                r.color = Double.isNaN(mag) ? AMARILLO : mag >= 4.5 ? ROJO
                        : mag >= 3.5 ? NARANJA : AMARILLO;
                r.titulo = Double.isNaN(mag) ? "Sismo" : String.format(Locale.US, "Sismo M%.1f", mag);
                r.detalle = (ml.find() ? ml.group(1) + "\n" : "")
                        + "Fecha: " + fecha + " (según el IGN)\n"
                        + "Ficha: " + texto(it, "link") + "\n"
                        + "Fuente: Instituto Geográfico Nacional.";
                out.add(r);
            } catch (RuntimeException fila) {
                // skip an item without coordinates
            }
        }
        return out;
    }

    /**
     * The IGN feed is flat RSS: items with simple text elements. Read with patterns
     * rather than an XML parser, so there is no DOCTYPE, entity or external-resource
     * handling to harden at all.
     */
    private static final Pattern ITEM = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);

    static String texto(String item, String tag) {
        final Matcher m = Pattern.compile("<" + Pattern.quote(tag) + ">(.*?)</"
                + Pattern.quote(tag) + ">", Pattern.DOTALL).matcher(item);
        if (!m.find())
            return "";
        String s = m.group(1).trim();
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>"))
            return s.substring(9, s.length() - 3).trim();
        return desescapar(s);
    }

    /** The five predefined XML entities and numeric references; nothing else. */
    static String desescapar(String s) {
        if (s.indexOf('&') < 0)
            return s;
        final StringBuilder b = new StringBuilder();
        final Matcher m = Pattern.compile("&(lt|gt|quot|apos|amp|#[0-9]{1,7}|#x[0-9a-fA-F]{1,6});")
                .matcher(s);
        int last = 0;
        while (m.find()) {
            b.append(s, last, m.start());
            final String e = m.group(1);
            switch (e) {
                case "lt": b.append('<'); break;
                case "gt": b.append('>'); break;
                case "quot": b.append('"'); break;
                case "apos": b.append('\''); break;
                case "amp": b.append('&'); break;
                default:
                    final int cp = e.startsWith("#x") ? Integer.parseInt(e.substring(2), 16)
                            : Integer.parseInt(e.substring(1));
                    if (Character.isValidCodePoint(cp))
                        b.appendCodePoint(cp);
            }
            last = m.end();
        }
        return b.append(s.substring(last)).toString();
    }
}
