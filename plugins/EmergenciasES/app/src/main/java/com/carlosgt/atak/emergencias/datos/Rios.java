package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nivel y caudal de los ríos, cuenca a cuenca: no hay un servicio nacional en tiempo real.
 * Duero ({@link Chd}), Cantábrico (tablas del visor SAI), Segura (visor SAIH), Miño-Sil
 * (tabla resumen), cuencas andaluzas de la Red Hidrosur (tabla resumen), Guadalquivir (una
 * página por zona), Guadiana (visor SIRA) y cuencas internas de Cataluña (visor AETR). Un
 * nivel se compara siempre con los umbrales que publica su organismo. El Guadalquivir no los
 * da en cifras, sino como color de cada lectura; Cataluña no los publica: se dice cuánto ha
 * cambiado el nivel.
 */
public final class Rios {

    private static final String CHC = "https://visor.saichcantabrico.es/wp-admin/admin-ajax.php";

    private static final String CHG = "https://www.chguadalquivir.es/saih/";

    /** Una por parte; las opciones tras «#» son las de {@code Red.get}. */
    public static final String[] URLS = {
            Chd.URL,
            CHC + "#post=action=tabla_nivel",
            CHC + "#post=action=tabla_caudal",
            "https://saihweb.chsegura.es/apps/iVisor/obtener_datos.php"
                    + "#post=action=consultar_cauces_topo",
            "https://saih.chminosil.es/index.php?url=/datos/resumen#cookie=lang=es",
            "https://www.redhidrosurmedioambiente.es/saih/resumen/rios",
            CHG + "AforosSE.aspx",
            CHG + "AforosCO.aspx",
            CHG + "AforosGR.aspx",
            CHG + "aforosJA.aspx",
            "https://siraguadiana.com/backend/Visor/resourceByID#sesion=sira"
                    + "#json={\"id\":\"NR\",\"type\":\"ficha_redes_control\"}",
            "https://api.aetr.aca.gencat.cat/timeline/01982d81-f758-70de-a3c3-ecd52cd6e55f"
                    + "#sesion=aetr",
            // only with a key of one's own: see urlsEbro
            "https://www.saihebro.com/datos/apiopendata",
    };
    public static final int EBRO = 12;
    /** Lo que admite la API del SAIH Ebro en una llamada (y deja hacer cinco por minuto). */
    private static final int TANDA_EBRO = 100;
    /** Cómo se nombra cada parte en el panel. */
    public static final String[] ZONAS = {
            "Duero", "Cantábrico", "caudales del Cantábrico", "Segura", "Miño-Sil",
            "Hidrosur (Andalucía)", "Guadalquivir (Sevilla)", "Guadalquivir (Córdoba)",
            "Guadalquivir (Granada)", "Guadalquivir (Jaén)", "Guadiana", "Cataluña", "Ebro"
    };

    static final int VERDE = 0xFF2E9E4F, GRIS = 0xFF9E9E9E;
    /** Una lectura más vieja que esto ya no dice cómo está el río. */
    static final long ANTIGUA_MS = 6 * 3600_000L;
    private static final String[] NIVELES = {"normal", "amarillo", "naranja", "rojo"};

    private static final Pattern FILA = Pattern.compile(
            "<tr[^>]*data-codigo=\"([^\"]+)\"[^>]*>(.*?)</tr>", Pattern.DOTALL);
    private static final Pattern CELDA = Pattern.compile("<td[^>]*>(.*?)</td>", Pattern.DOTALL);

    private Rios() {
    }

    /** Las partes en el orden de {@link #URLS}; una vacía es una cuenca sin datos todavía. */
    public static List<Rasgo> leer(List<byte[]> partes, long ahoraMs) throws Exception {
        if (!partes.isEmpty() && Capa.es(partes.get(0))) // ya traducida por el servidor
            return Capa.leer(new String(partes.get(0), "UTF-8"), ahoraMs);
        final List<Rasgo> out = new ArrayList<>();
        Exception primero = null;
        final String caudales = texto(partes, 2);
        for (int i = 0; i < partes.size(); i++) {
            final String s = texto(partes, i);
            if (s.isEmpty() || i == 2)
                continue;
            try {
                out.addAll(i == 0 ? Chd.rios(s, ahoraMs)
                        : i == 1 ? cantabrico(s, caudales, ahoraMs)
                        : i == 3 ? segura(s)
                        : i == 4 ? minoSil(s, ahoraMs)
                        : i == 5 ? hidrosur(s, ahoraMs)
                        : i == 10 ? guadiana(s, ahoraMs)
                        : i == 11 ? cataluna(s, ahoraMs)
                        : i == EBRO ? ebro(s, ahoraMs) : guadalquivir(s, ahoraMs));
            } catch (Exception e) {
                if (primero == null)
                    primero = e;
            }
        }
        if (out.isEmpty() && primero != null)
            throw primero;
        return out;
    }

    /** Lanza si lo descargado no son datos: una página de error no sustituye a los buenos. */
    public static void comprobar(int parte, byte[] datos, long ahoraMs) throws Exception {
        final List<byte[]> solo = new ArrayList<>();
        for (int i = 0; i < URLS.length; i++)
            solo.add(i == parte ? datos : new byte[0]);
        if (parte == 2 ? filas(texto(solo, 2)).isEmpty() : leer(solo, ahoraMs).isEmpty())
            throw new JSONException("respuesta sin estaciones");
    }

    private static String texto(List<byte[]> partes, int i) throws Exception {
        return i < partes.size()
                ? new String(partes.get(i), i == 4 ? "ISO-8859-1" : "UTF-8") : "";
    }

    // ------------------------------------------------------------ Cantábrico

    /** Tablas HTML: zona, código, río, estación, valor, tendencia, tres umbrales, hora. */
    static List<Rasgo> cantabrico(String niveles, String caudales, long ahoraMs)
            throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.cantabrico();
        final Map<String, String[]> q = new HashMap<>();
        for (String[] c : filas(caudales))
            q.put(c[1], c);
        final List<Rasgo> out = new ArrayList<>();
        for (String[] c : filas(niveles)) {
            final String[] d = donde.get(c[1]);
            if (d == null)
                continue;
            final String[] cq = q.get(c[1]);
            final Rasgo r = Rasgo.punto("chc-" + c[1], num(d[3]), num(d[4]));
            r.tiempoMs = hora(c[9]);
            rellenar(r, c[2] + " en " + c[3], num(c[4]), cq == null ? Double.NaN : num(cq[4]),
                    new double[] {num(c[6]), num(c[7]), num(c[8])}, Double.NaN,
                    r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > ANTIGUA_MS,
                    d[1] + " (" + d[2] + ")",
                    r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora",
                    "la CHC", "Confederación Hidrográfica del Cantábrico (CHC)");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHC no devolvió estaciones");
        return out;
    }

    private static List<String[]> filas(String html) {
        final List<String[]> out = new ArrayList<>();
        final Matcher f = FILA.matcher(html);
        while (f.find()) {
            final String[] c = celdas(f.group(2));
            if (c.length >= 10)
                out.add(c);
        }
        return out;
    }

    private static String[] celdas(String fila) {
        final List<String> c = new ArrayList<>();
        final Matcher m = CELDA.matcher(fila);
        while (m.find())
            c.add(limpio(m.group(1)));
        return c.toArray(new String[0]);
    }

    private static String limpio(String html) {
        final String s = html.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ")
                .replaceAll("&#0?39;", "'").replace("&quot;", "\"")
                // &Uacute; &ntilde; &uuml;: la letra y su tilde, que luego se juntan
                .replaceAll("&([A-Za-z])acute;", "$1\u0301")
                .replaceAll("&([A-Za-z])tilde;", "$1\u0303")
                .replaceAll("&([A-Za-z])uml;", "$1\u0308")
                .replace("&amp;", "&").replaceAll("\\s+", " ").trim();
        return Normalizer.normalize(s, Normalizer.Form.NFC);
    }

    /** «11:30 | 20-12-2026», hora peninsular. */
    private static long hora(String s) {
        return hora(s, "HH:mm '|' dd-MM-yyyy");
    }

    /** La hora que dice la página de cuándo se actualizó, o 0. */
    private static long horaPagina(String html, Pattern p, String formato) {
        final Matcher m = p.matcher(html);
        return m.find() ? hora(m.group(1), formato) : 0;
    }

    private static long hora(String s, String formato) {
        try {
            final SimpleDateFormat f = new SimpleDateFormat(formato, Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("Europe/Madrid"));
            return f.parse(s).getTime();
        } catch (java.text.ParseException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ Ebro

    /** Las llamadas que piden todas las estaciones con esta clave; ninguna sin clave. */
    public static List<String> urlsEbro(String clave) {
        final List<String> u = new ArrayList<>();
        final String k = clave == null ? "" : clave.trim();
        if (k.isEmpty())
            return u;
        final List<String> senales = new ArrayList<>();
        for (String[] e : EstacionesRio.ebro())
            for (int i = 4; i < 6; i++)
                if (!e[i].isEmpty())
                    senales.add(e[i]);
        for (int i = 0; i < senales.size(); i += TANDA_EBRO) {
            final StringBuilder b = new StringBuilder(URLS[EBRO]).append("?senal=");
            for (int j = i; j < Math.min(i + TANDA_EBRO, senales.size()); j++)
                b.append(j > i ? "," : "").append(senales.get(j));
            try {
                u.add(b.append("&inicio=&apikey=")
                        .append(java.net.URLEncoder.encode(k, "UTF-8")).toString());
            } catch (java.io.UnsupportedEncodingException imposible) {
                throw new AssertionError(imposible);
            }
        }
        return u;
    }

    /** La lista de señales de la API abierta del SAIH Ebro (las tandas unidas). */
    static List<Rasgo> ebro(String json, long ahoraMs) throws JSONException {
        final JSONArray a = new JSONArray(json);
        final Map<String, JSONObject> v = new HashMap<>();
        for (int i = 0; i < a.length(); i++) {
            final JSONObject x = a.optJSONObject(i);
            if (x != null)
                v.put(x.optString("senal"), x);
        }
        final List<Rasgo> out = new ArrayList<>();
        for (String[] e : EstacionesRio.ebro()) {
            final JSONObject n = v.get(e[4]), q = v.get(e[5]);
            if (n == null && q == null)
                continue;
            final Rasgo r = Rasgo.punto("che-" + e[0], num(e[2]), num(e[3]));
            r.tiempoMs = hora((n != null ? n : q).optString("fecha").replace('T', ' '),
                    "yyyy-MM-dd HH:mm:ss");
            rellenar(r, e[1], n == null ? Double.NaN : num(n.optString("valor")),
                    q == null ? Double.NaN : num(q.optString("valor")),
                    new double[] {Double.NaN, Double.NaN, Double.NaN}, Double.NaN,
                    r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > ANTIGUA_MS, "",
                    r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora",
                    "la CHE", "Confederación Hidrográfica del Ebro (CHE), SAIH Ebro");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHE no devolvió estaciones");
        return out;
    }

    // ---------------------------------------------------------------- Segura

    static List<Rasgo> segura(String json) throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.segura();
        final JSONArray a = new JSONArray(json);
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            final JSONObject e = a.optJSONObject(i);
            final String[] d = e == null ? null : donde.get(e.optString("CodPuntoMedicion"));
            if (d == null)
                continue;
            final Rasgo r = Rasgo.punto("chs-" + d[0], num(d[4]), num(d[5]));
            rellenar(r, d[1], num(e.optString("UltimoDatoNivel")),
                    num(e.optString("UltimoDatoCaudal")),
                    new double[] {num(d[6]), num(d[7]), num(d[8])}, num(d[9]), false,
                    d[2].isEmpty() ? "" : d[2] + " (" + d[3] + ")",
                    "la CHS no publica la hora de la lectura",
                    "la CHS", "Confederación Hidrográfica del Segura (CHS), CC BY-SA 4.0");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHS no devolvió estaciones");
        return out;
    }

    // -------------------------------------------------------------- Miño-Sil

    private static final Pattern TR = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL);

    /** Provincia, «código - sitio», umbrales rojo, naranja y amarillo, nivel, hora. */
    static List<Rasgo> minoSil(String html, long ahoraMs) throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.minoSil();
        final Map<String, Rasgo> out = new LinkedHashMap<>();
        final Matcher f = TR.matcher(html);
        while (f.find()) {
            final String[] c = celdas(f.group(1));
            final int raya = c.length < 7 ? -1 : c[1].indexOf(" - ");
            final String[] d = raya < 0 ? null : donde.get(c[1].substring(0, raya).trim());
            if (d == null)
                continue;
            final Rasgo r = Rasgo.punto("chms-" + d[0], num(d[3]), num(d[4]));
            r.tiempoMs = hora(c[6], "dd/MM/yyyy HH:mm");
            rellenar(r, c[1].substring(raya + 3), num(c[5]), Double.NaN,
                    new double[] {num(c[4]), num(c[3]), num(c[2])}, Double.NaN,
                    r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > ANTIGUA_MS,
                    d[1] + " (" + d[2] + ")",
                    r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora",
                    "la CHMS", "Confederación Hidrográfica del Miño-Sil (CHMS)");
            // dos sensores en el mismo sitio (los dos brazos del Miño en Cela): el peor
            final Rasgo otro = out.get(r.id);
            if (otro == null || r.valor > (Double.isNaN(otro.valor) ? -1 : otro.valor))
                out.put(r.id, r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHMS no devolvió estaciones");
        return new ArrayList<>(out.values());
    }

    // -------------------------------------------------------------- Hidrosur

    private static final Pattern GRAFICA = Pattern.compile("real/grafica/(\\w+)");
    private static final Pattern HORA_HIDROSUR = Pattern.compile(
            "Datos actualizados a:\\s*(?:<[^>]+>\\s*)*(\\d\\d-\\d\\d-\\d{4} \\d\\d:\\d\\d)");

    /** Número, nombre, nivel y caudal medios; la clave de la estación va en su gráfica. */
    static List<Rasgo> hidrosur(String html, long ahoraMs) throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.hidrosur();
        final long t = horaPagina(html, HORA_HIDROSUR, "dd-MM-yyyy HH:mm");
        final List<Rasgo> out = new ArrayList<>();
        final Matcher f = TR.matcher(html);
        while (f.find()) {
            final Matcher g = GRAFICA.matcher(f.group(1));
            final String[] d = g.find() ? donde.get(g.group(1)) : null;
            final String[] c = d == null ? null : celdas(f.group(1));
            if (c == null || c.length < 4)
                continue;
            final Rasgo r = Rasgo.punto("hs-" + d[0], num(d[3]), num(d[4]));
            r.tiempoMs = t;
            final double q = num(c[3]);
            rellenar(r, c[1].replaceAll("\\s*\\([A-Z]{2}\\)$", ""), num(c[2]),
                    q < 0 ? Double.NaN : q, // -1 es «sin dato»
                    new double[] {num(d[5]), num(d[6]), num(d[7])}, Double.NaN,
                    t <= 0 || ahoraMs - t > ANTIGUA_MS, d[1] + " (" + d[2] + ")",
                    t > 0 ? Lectores.horaLocal(t) : "sin hora",
                    "la Red Hidrosur", "Red Hidrosur, Junta de Andalucía");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("Hidrosur no devolvió estaciones");
        return out;
    }

    // ---------------------------------------------------------- Guadalquivir

    private static final Pattern TABLA = Pattern.compile(
            "<caption[^>]*>\\s*([A-Z]\\d\\d) .*?</table>", Pattern.DOTALL);
    private static final Pattern FONDO = Pattern.compile(
            "background-color:\\s*([#\\w]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HORA_CHG = Pattern.compile(
            "Actualizados:\\s*(?:<[^>]+>\\s*)*(\\d\\d?/\\d\\d?/\\d{4} \\d\\d?:\\d\\d)");

    /**
     * Una tabla por estación, con filas «Nivel» y «Caudal». El fondo de la lectura es el
     * aviso de la CHG: ninguno, amarillo (seguimiento), naranja (vigilancia), rojo
     * (desbordamiento) o gris (fuera de servicio).
     */
    static List<Rasgo> guadalquivir(String html, long ahoraMs) throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.guadalquivir();
        final long t = horaPagina(html, HORA_CHG, "dd/MM/yyyy HH:mm");
        final List<Rasgo> out = new ArrayList<>();
        final Matcher tabla = TABLA.matcher(html);
        while (tabla.find()) {
            final String[] d = donde.get(tabla.group(1));
            if (d == null)
                continue;
            String h = "", q = "";
            int nivel = -1;
            final Matcher f = TR.matcher(tabla.group());
            while (f.find()) {
                final String[] c = celdas(f.group(1));
                if (c.length < 3 || !c[2].matches("-?\\d.*"))
                    continue;
                if (c[0].equals("Nivel") && h.isEmpty())
                    h = c[2].replace("m.l.a", "m").replace("m.s.n.m", "m sobre el nivel del mar");
                else if (c[0].equals("Caudal") && q.isEmpty())
                    q = c[2];
                else
                    continue;
                nivel = Math.max(nivel, aviso(f.group(1)));
            }
            final boolean antigua = t <= 0 || ahoraMs - t > ANTIGUA_MS;
            final Rasgo r = Rasgo.punto("chg-" + d[0], num(d[4]), num(d[5]));
            r.tiempoMs = t;
            pintar(r, d[1], nivel, antigua);
            r.detalle = "Nivel: " + (h.isEmpty() ? "sin dato" : h)
                    + "\nCaudal: " + (q.isEmpty() ? "sin dato" : q)
                    + "\nAviso de la CHG: " + (nivel < 0 ? "no se sabe" : nivel == 0 ? "ninguno"
                            : nivel == 1 ? "amarillo, seguimiento"
                            : nivel == 2 ? "naranja, vigilancia" : "rojo, desbordamiento")
                    + pie(d[2] + " (" + d[3] + ")", t > 0 ? Lectores.horaLocal(t)
                            + " (hora de la página)" : "sin hora", antigua,
                            "Confederación Hidrográfica del Guadalquivir (CHG)");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHG no devolvió estaciones");
        return out;
    }

    /** 0-3 según el color de la última celda; -1 si es gris o un color desconocido. */
    static int aviso(String fila) {
        String color = "white";
        final Matcher m = FONDO.matcher(fila.substring(Math.max(0, fila.lastIndexOf("<td"))));
        while (m.find()) // el del texto, si lo hay, manda sobre el de la celda
            color = m.group(1).toLowerCase(Locale.ROOT);
        switch (color) {
            case "white":
            case "#ffffff":
            case "#fff":
            case "transparent":
                return 0;
            case "yellow":
            case "#ffff00":
            case "#ff0":
                return 1;
            case "orange":
            case "darkorange":
            case "#ffa500":
            case "#ff9900":
            case "#ff8c00":
                return 2;
            case "red":
            case "#ff0000":
            case "#f00":
                return 3;
            default:
                return -1;
        }
    }

    // -------------------------------------------------------------- Guadiana

    /** Nivel «NR1» en metros, umbrales «ah1» a «ah3» y hora en UTC. */
    static List<Rasgo> guadiana(String json, long ahoraMs) throws JSONException {
        final Map<String, String[]> donde = EstacionesRio.guadiana();
        final JSONArray a = new JSONObject(json).getJSONObject("ult_res").getJSONArray("valores");
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            final JSONObject e = a.optJSONObject(i);
            final String[] d = e == null ? null : donde.get(e.optString("cod_estacion"));
            if (d == null)
                continue;
            final Rasgo r = Rasgo.punto("chgn-" + d[0], num(d[3]), num(d[4]));
            r.tiempoMs = Lectores.fechaUtc("yyyy-MM-dd HH:mm:ss", e.optString("timestamp"));
            rellenar(r, e.optString("nombre", "Estación"), num(e.optString("NR1")),
                    num(e.optString("QR1")), new double[] {num(e.optString("ah1")),
                            num(e.optString("ah2")), num(e.optString("ah3"))}, Double.NaN,
                    r.tiempoMs <= 0 || ahoraMs - r.tiempoMs > ANTIGUA_MS,
                    d[1] + " (" + d[2] + ")",
                    r.tiempoMs > 0 ? Lectores.horaLocal(r.tiempoMs) : "sin hora",
                    "la CHGn", "Confederación Hidrográfica del Guadiana (CHGn)");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la CHGn no devolvió estaciones");
        return out;
    }

    // -------------------------------------------------------------- Cataluña

    private static final Pattern LECTURA = Pattern.compile("\\[\"([^\"]+)\",\"([^\"]+)\"\\]");

    /**
     * Últimas 22 h de cada estación, cada 5 a 15 minutos: 1,6 MB, así que se busca en el
     * texto en lugar de montar el JSON entero en memoria. Nivel en centímetros.
     */
    static List<Rasgo> cataluna(String json, long ahoraMs) throws JSONException {
        final int[] niveles = capa(json, "aca.sensor.river_level");
        final int[] caudales = capa(json, "aca.sensor.river_flow");
        final List<Rasgo> out = new ArrayList<>();
        for (String[] d : EstacionesRio.cataluna().values()) {
            final List<double[]> h = serie(json, niveles, d[0]), q = serie(json, caudales, d[0]);
            if (h.isEmpty() && q.isEmpty())
                continue;
            final double[] uh = ultima(h), uq = ultima(q);
            final Rasgo r = Rasgo.punto("aca-" + d[0], num(d[4]), num(d[5]));
            r.tiempoMs = (long) (h.isEmpty() ? uq[0] : uh[0]);
            final double nivel = uh[1] / 100;
            rellenar(r, d[1], nivel, uq[1],
                    new double[] {Double.NaN, Double.NaN, Double.NaN}, Double.NaN,
                    ahoraMs - r.tiempoMs > ANTIGUA_MS, d[2] + " (" + d[3] + ")",
                    Lectores.horaLocal(r.tiempoMs), "la ACA",
                    "Agència Catalana de l'Aigua (ACA)");
            if (!h.isEmpty())
                r.detalle = r.detalle.replaceFirst("\n", "\nCambio del nivel: "
                        + cambio(h, 3600_000L, "en 1 h") + ", "
                        + cambio(h, 12 * 3600_000L, "en 12 h") + "\n");
            out.add(r);
        }
        if (out.isEmpty())
            throw new JSONException("la ACA no devolvió estaciones");
        return out;
    }

    /** Dónde empieza y acaba una capa dentro del texto. */
    private static int[] capa(String json, String alias) {
        final int i = json.indexOf("\"alias\":\"" + alias + "\"");
        if (i < 0)
            return new int[] {0, 0};
        final int fin = json.indexOf("\"alias\":", i + 8);
        return new int[] {i, fin < 0 ? json.length() : fin};
    }

    /** Hora y valor de cada lectura, de la más antigua a la última. */
    private static List<double[]> serie(String json, int[] capa, String id) {
        final List<double[]> out = new ArrayList<>();
        final int i = json.indexOf("\"" + id + "\":[[", capa[0]);
        if (i < 0 || i >= capa[1])
            return out;
        final int fin = json.indexOf("]]", i);
        final SimpleDateFormat f = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss XXX", Locale.US);
        final Matcher m = LECTURA.matcher(json).region(i, fin < 0 ? capa[1] : fin + 1);
        while (m.find()) {
            final double v = num(m.group(2));
            try {
                if (!Double.isNaN(v))
                    out.add(new double[] {f.parse(m.group(1)).getTime(), v});
            } catch (java.text.ParseException e) {
                // una lectura sin hora no sirve
            }
        }
        return out;
    }

    private static double[] ultima(List<double[]> serie) {
        return serie.isEmpty() ? new double[] {0, Double.NaN} : serie.get(serie.size() - 1);
    }

    /** «+0,12 m en 1 h», con la lectura más cercana a ese tiempo atrás (hasta 20 min). */
    private static String cambio(List<double[]> serie, long atras, String cuando) {
        final double[] u = ultima(serie);
        double[] antes = null;
        for (double[] x : serie)
            if (antes == null || Math.abs(u[0] - atras - x[0]) < Math.abs(u[0] - atras - antes[0]))
                antes = x;
        if (antes == null || Math.abs(u[0] - atras - antes[0]) > 20 * 60_000L)
            return "sin dato " + cuando;
        final double d = (u[1] - antes[1]) / 100;
        return (d >= 0.005 ? "+" : "") + coma(Math.abs(d) < 0.005 ? 0 : d, 2) + " m " + cuando;
    }

    // ----------------------------------------------------------------- ficha

    /**
     * {@link Rasgo#valor}: 0 normal, 1-3 umbral superado, NaN si no se puede saber (sin
     * nivel, sin umbrales o lectura antigua). Una estación que se calla con el umbral
     * superado conserva su color: puede habérsela llevado la crecida.
     */
    private static void pintar(Rasgo r, String sitio, int nivel, boolean antigua) {
        r.valor = nivel < 0 || (nivel == 0 && antigua) ? Double.NaN : nivel;
        r.color = Double.isNaN(r.valor) ? GRIS : nivel == 3 ? Lectores.ROJO
                : nivel == 2 ? Lectores.NARANJA : nivel == 1 ? Lectores.AMARILLO : VERDE;
        r.titulo = sitio + (nivel > 0 ? " · nivel " + NIVELES[nivel] : "");
    }

    private static String pie(String municipio, String medido, boolean antigua,
            String organismo) {
        return (municipio.isEmpty() ? "" : "\nMunicipio: " + municipio)
                + "\nMedido: " + medido + (antigua ? " ⚠ lectura antigua" : "")
                + "\nDato provisional, sin validar. Fuente: " + organismo + '.';
    }

    static void rellenar(Rasgo r, String sitio, double h, double q, double[] umbral,
            double desborda, boolean antigua, String municipio, String medido, String corto,
            String organismo) {
        final int nivel = nivel(h, umbral);
        pintar(r, sitio, nivel, antigua);
        final StringBuilder b = new StringBuilder();
        b.append("Nivel: ").append(Double.isNaN(h) ? "sin dato" : coma(h, 2) + " m");
        if (nivel > 0)
            b.append(" (supera el umbral ").append(NIVELES[nivel]).append(')');
        b.append("\nCaudal: ").append(Double.isNaN(q) ? "sin dato" : coma(q, 1) + " m³/s");
        b.append("\nUmbrales: ");
        if (Double.isNaN(umbral[0]) && Double.isNaN(umbral[1]) && Double.isNaN(umbral[2]))
            b.append(corto).append(" no los publica para esta estación");
        else
            b.append("amarillo ").append(metros(umbral[0])).append(", naranja ")
                    .append(metros(umbral[1])).append(", rojo ").append(metros(umbral[2]));
        if (!Double.isNaN(desborda))
            b.append("\nDesborda a ").append(metros(desborda));
        b.append(pie(municipio, medido, antigua, organismo));
        r.detalle = b.toString();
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

    /** Un número con coma o punto decimal; NaN para «n/d», «-» o vacío. */
    static double num(String s) {
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private static String metros(double v) {
        return Double.isNaN(v) ? "n/d" : coma(v, 2) + " m";
    }

    private static String coma(double v, int decimales) {
        return String.format(Locale.US, "%." + decimales + "f", v).replace('.', ',');
    }
}
