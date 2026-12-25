package com.carlosgt.atak.emergencias.datos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Una capa ya traducida por el servidor de la unidad (relay, {@code /v1/capa/<id>}) y su
 * entrada en el catálogo ({@code /v1/capas}). Es GeoJSON con «titulo», «detalle», «nivel»
 * (0 a 3, o nulo si no se sabe), «color» opcional y «hora» en milisegundos. El servidor
 * puede añadir capas y cuencas sin tocar el plugin; aquí solo se pintan.
 *
 * <p>La antigüedad de una lectura se calcula aquí y no en el servidor: un dato guardado que
 * se mira sin conexión tiene que verse viejo.
 */
public final class Capa {

    /** Lo más que se acepta de un catálogo, para que no llene el panel. */
    static final int MAX_CAPAS = 40;

    public final String id, titulo, pie;
    /** La fuente del plugin que esta capa reemplaza, o "". */
    public final String sustituye;
    public final int minutos;
    /** Se puede filtrar por nivel, como los ríos. */
    public final boolean porNivel;
    public final int[] colores;
    public final String[] textos;

    private Capa(JSONObject o) throws JSONException {
        id = o.getString("id");
        titulo = o.getString("titulo").trim();
        // el id acaba en una dirección y en un nombre de fichero
        if (!id.matches("[a-z0-9_]{1,40}") || titulo.isEmpty() || titulo.length() > 80)
            throw new JSONException("capa no válida");
        pie = o.optString("pie");
        sustituye = o.optString("sustituye");
        minutos = Math.max(1, Math.min(1440, o.optInt("minutos", 15)));
        porNivel = "nivel".equals(o.optString("filtro"));
        final JSONArray l = o.optJSONArray("leyenda");
        final int n = l == null ? 0 : Math.min(12, l.length());
        colores = new int[n];
        textos = new String[n];
        for (int i = 0; i < n; i++) {
            final JSONArray x = l.getJSONArray(i);
            colores[i] = color(x.getString(0), Rios.GRIS);
            textos[i] = x.getString(1);
        }
    }

    /** Las capas del catálogo; una mal descrita se salta. */
    public static List<Capa> catalogo(String json) throws JSONException {
        final JSONArray a = new JSONObject(json).getJSONArray("capas");
        final List<Capa> out = new ArrayList<>();
        for (int i = 0; i < a.length() && out.size() < MAX_CAPAS; i++) {
            try {
                final Capa c = new Capa(a.getJSONObject(i));
                boolean repetida = false;
                for (Capa otra : out)
                    repetida |= otra.id.equals(c.id) || otra.titulo.equals(c.titulo);
                if (!repetida)
                    out.add(c);
            } catch (JSONException e) {
                // las demás siguen valiendo
            }
        }
        return out;
    }

    /** Reconoce una capa del servidor guardada donde antes iba el dato de una cuenca. */
    static boolean es(byte[] datos) {
        return datos.length > 0 && datos[0] == '{';
    }

    /** Lo que el servidor no ha podido actualizar, para el panel; "" si está todo. */
    public static String sinActualizar(String json) {
        final StringBuilder b = new StringBuilder();
        try {
            final JSONArray a = new JSONObject(json).optJSONArray("sin_actualizar");
            for (int i = 0; a != null && i < a.length(); i++)
                b.append(i == 0 ? "" : ", ").append(a.optString(i));
        } catch (JSONException e) {
            return "";
        }
        return b.toString();
    }

    public static List<Rasgo> leer(String json, long ahoraMs) throws JSONException {
        final JSONObject capa = new JSONObject(json);
        final JSONArray a = capa.getJSONArray("features");
        final long caduca = capa.optLong("caduca_min", 0) * 60_000L;
        final List<Rasgo> out = new ArrayList<>();
        for (int i = 0; i < a.length() && out.size() < Lectores.MAXIMO; i++) {
            final JSONObject f = a.optJSONObject(i);
            if (f == null)
                continue;
            try {
                final int desde = out.size();
                geometria(out, f.optString("id", String.valueOf(i)), f.getJSONObject("geometry"));
                for (Rasgo r : out.subList(desde, out.size()))
                    rellenar(r, f.getJSONObject("properties"), caduca, ahoraMs);
            } catch (JSONException e) {
                // uno mal formado no tapa los demás
            }
        }
        return out;
    }

    private static void geometria(List<Rasgo> out, String id, JSONObject g) throws JSONException {
        final String tipo = g.getString("type");
        final JSONArray c = g.getJSONArray("coordinates");
        if (tipo.startsWith("Multi")) {
            for (int i = 0; i < c.length(); i++)
                out.add(simple(id + "-" + i, tipo.substring(5), c.getJSONArray(i)));
        } else {
            out.add(simple(id, tipo, c));
        }
    }

    private static Rasgo simple(String id, String tipo, JSONArray c) throws JSONException {
        if ("Point".equals(tipo)) {
            final double[][] p = vertices(new JSONArray().put(c), 1);
            return Rasgo.punto(id, p[0][0], p[1][0]);
        }
        if ("LineString".equals(tipo)) {
            final double[][] p = vertices(c, 2);
            return Rasgo.linea(id, p[0], p[1]);
        }
        if (!"Polygon".equals(tipo))
            throw new JSONException("geometría " + tipo);
        final double[][] p = vertices(c.getJSONArray(0), 4); // GeoJSON repite el primero al final
        final int n = p[0].length - 1;
        return Rasgo.poligono(id, Arrays.copyOf(p[0], n), Arrays.copyOf(p[1], n));
    }

    /** Latitudes y longitudes; lanza si sobran, faltan o no están en el mundo. */
    private static double[][] vertices(JSONArray c, int minimo) throws JSONException {
        final int n = c.length();
        if (n < minimo)
            throw new JSONException("faltan vértices");
        final double[][] p = new double[2][n];
        for (int i = 0; i < n; i++) {
            p[0][i] = c.getJSONArray(i).getDouble(1);
            p[1][i] = c.getJSONArray(i).getDouble(0);
            if (!(Math.abs(p[0][i]) <= 90 && Math.abs(p[1][i]) <= 180))
                throw new JSONException("coordenadas imposibles");
        }
        return p;
    }

    private static void rellenar(Rasgo r, JSONObject p, long caduca, long ahoraMs) {
        r.tiempoMs = p.optLong("hora", 0);
        final boolean antigua = caduca > 0 && r.tiempoMs > 0 && ahoraMs - r.tiempoMs > caduca;
        final int nivel = p.isNull("nivel") ? -1 : Math.min(3, p.optInt("nivel", -1));
        // una lectura vieja no dice que el río esté normal; con el umbral superado, se deja
        r.valor = nivel < 0 || (nivel == 0 && antigua) ? Double.NaN : nivel;
        r.color = color(p.optString("color"), Double.isNaN(r.valor) ? Rios.GRIS
                : nivel == 3 ? Lectores.ROJO : nivel == 2 ? Lectores.NARANJA
                : nivel == 1 ? Lectores.AMARILLO : Rios.VERDE);
        r.titulo = p.optString("titulo");
        r.detalle = p.optString("detalle")
                .replace("{hora}", Lectores.horaLocal(r.tiempoMs))
                .replace("{antigua}", antigua ? " ⚠ lectura antigua" : "");
    }

    /** «#RRGGBB», o el otro si no lo es. */
    private static int color(String s, int otro) {
        return s.matches("#[0-9A-Fa-f]{6}") ? 0xFF000000 | Integer.parseInt(s.substring(1), 16)
                : otro;
    }
}
