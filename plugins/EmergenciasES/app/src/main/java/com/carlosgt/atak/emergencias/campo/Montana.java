package com.carlosgt.atak.emergencias.campo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Montaña: la predicción por macizos de AEMET y el boletín de aludes del Val d'Aran (formato
 * CAAML), pasados a texto. Java sin ATAK, para probarlo en la JVM.
 */
public final class Montana {

    /** Código de AEMET y nombre. */
    public static final String[][] MACIZOS = {
            {"peu1", "Picos de Europa"}, {"nav1", "Pirineo navarro"}, {"arn1", "Pirineo aragonés"},
            {"cat1", "Pirineo catalán"}, {"rio1", "Ibérica riojana"}, {"arn2", "Ibérica aragonesa"},
            {"mad2", "Guadarrama y Somosierra"}, {"gre1", "Gredos"}, {"nev1", "Sierra Nevada"},
    };

    public static final String ARAN =
            "https://static.lauegi.report/albina_files/latest/ES-CT-L_es_CAAMLv6.json";

    private static final String[][] PELIGRO = {
            {"low", "Débil (1)"}, {"moderate", "Limitado (2)"}, {"considerable", "Notable (3)"},
            {"high", "Fuerte (4)"}, {"very_high", "Muy fuerte (5)"},
    };

    private Montana() {
    }

    public static String ruta(int macizo, int dia) {
        return "prediccion/especifica/monta%C3%B1a/pasada/area/" + MACIZOS[macizo][0]
                + "/dia/" + dia;
    }

    /** Cielo, nieve, viento, isoceros y temperaturas en las cumbres, en texto llano. */
    public static String prediccion(String json) throws JSONException {
        final JSONArray secciones = new JSONArray(json).getJSONObject(0).getJSONArray("seccion");
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < secciones.length(); i++) {
            final JSONObject s = secciones.getJSONObject(i);
            final JSONArray apartados = s.optJSONArray("apartado");
            for (int k = 0; apartados != null && k < apartados.length(); k++) {
                final JSONObject a = apartados.getJSONObject(k);
                if (!a.optString("texto").isEmpty())
                    b.append(a.optString("cabecera")).append(": ")
                            .append(a.optString("texto")).append('\n');
            }
            final JSONArray lugares = s.optJSONArray("lugar");
            for (int k = 0; lugares != null && k < lugares.length(); k++) {
                final JSONObject l = lugares.getJSONObject(k);
                b.append(l.optString("nombre")).append(" (").append(l.optString("altitud"))
                        .append("): ").append(l.optString("minima")).append(" / ")
                        .append(l.optString("maxima")).append(" °C, sensación ")
                        .append(l.optString("stminima")).append(" / ")
                        .append(l.optString("stmaxima")).append('\n');
            }
        }
        if (b.length() == 0)
            throw new JSONException("AEMET no dio predicción para ese macizo");
        return b.toString().trim();
    }

    private static final String MESES =
            "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre";
    // Cada área lo encabeza a su manera: "Elaborado el día 4 de mayo de 2026" o "Día 26 de...".
    private static final Pattern FECHA = Pattern.compile(
            "\\bd\\S{1,2}a\\s+(\\d{1,2})\\s+de\\s+(\\p{L}+)\\s+de\\s+(\\d{4})", Pattern.CASE_INSENSITIVE);

    /**
     * El boletín nivológico de AEMET, solo si es de estos días: la API abierta sigue dando el
     * último publicado aunque tenga meses, y uno viejo no sirve para decidir nada.
     */
    public static String nivologico(String texto, long ahoraMs) {
        final Matcher m = FECHA.matcher(texto);
        if (m.find()) {
            final int mes = Arrays.asList(MESES.split(" ")).indexOf(m.group(2).toLowerCase(Locale.ROOT));
            if (mes >= 0) {
                final GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
                c.clear();
                c.set(Integer.parseInt(m.group(3)), mes, Integer.parseInt(m.group(1)));
                if ((ahoraMs - c.getTimeInMillis()) / 86_400_000L <= 3)
                    return texto;
                return "No hay boletín de aludes vigente.\n\nEl último que publica AEMET es del "
                        + m.group(1) + " de " + m.group(2) + " de " + m.group(3) + ".";
            }
        }
        return "⚠ No se reconoce la fecha del boletín: compruébela antes de usarlo.\n\n" + texto;
    }

    /** El boletín CAAML vigente: validez, grado de peligro y lo que destaca. */
    public static String aran(String json, long ahoraMs) throws JSONException {
        final JSONObject x = new JSONObject(json).getJSONArray("bulletins").getJSONObject(0);
        final JSONObject validez = x.getJSONObject("validTime");
        final long desde = utc(validez.optString("startTime"));
        final long hasta = utc(validez.optString("endTime"));
        if (hasta > 0 && ahoraMs > hasta) // uno caducado no sirve para decidir nada
            return "No hay boletín de aludes vigente.\n\nEl último de Lauegi caducó el "
                    + local(hasta) + ".";
        final StringBuilder b = new StringBuilder();
        b.append("Válido del ").append(local(desde)).append(" al ").append(local(hasta)).append('\n');
        final JSONArray grados = x.optJSONArray("dangerRatings");
        for (int i = 0; grados != null && i < grados.length(); i++) {
            final JSONObject g = grados.getJSONObject(i);
            String nombre = g.optString("mainValue");
            for (String[] p : PELIGRO)
                if (p[0].equals(nombre))
                    nombre = p[1];
            final JSONObject cota = g.optJSONObject("elevation");
            b.append("Peligro: ").append(nombre);
            if (cota != null && cota.has("lowerBound"))
                b.append(", por encima de ").append(cota.optString("lowerBound"));
            if (cota != null && cota.has("upperBound"))
                b.append(", por debajo de ").append(cota.optString("upperBound"));
            b.append('\n');
        }
        b.append('\n').append(limpio(x.optString("highlights")));
        final JSONObject actividad = x.optJSONObject("avalancheActivity");
        if (actividad != null)
            b.append("\n\n").append(limpio(actividad.optString("highlights")))
                    .append("\n\n").append(limpio(actividad.optString("comment")));
        return b.append("\n\nFuente: Lauegi, Conselh Generau d'Aran.").toString();
    }

    private static String limpio(String s) {
        return s.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", "").trim();
    }

    private static long utc(String s) {
        final SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            return f.parse(s).getTime();
        } catch (java.text.ParseException e) {
            return 0;
        }
    }

    private static String local(long ms) {
        return ms <= 0 ? "?" : new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(ms));
    }
}
