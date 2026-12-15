package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.drawing.mapItems.DrawingCircle;
import com.atakmap.android.maps.MapGroup;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.user.PlacePointTool;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.coremap.maps.coords.GeoPointMetaData;
import com.carlosgt.atak.emergencias.Ajustes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * People sought in a disaster area (not a single missing-person search, which is the
 * Guardia Civil's): last known positions with an uncertainty circle, from a CSV or
 * GeoJSON the coordinating authority provides (112, Guardia Civil, operator, a phone
 * localisation system) or placed by hand at the cross. Each one is a normal ATAK point
 * plus a circle, shared over CoT; its state (sought, found alive, deceased) changes
 * from any device with the plugin, because it is carried in the callsign.
 *
 * <p>Personal data: names can be kept off the network ("Ocultar nombres"), sending
 * only a reference.
 */
public final class Buscadas {

    public enum Estado {
        BUSCADA("Buscada", 0xFFE53935), LOCALIZADA("Localizada", 0xFF43A047),
        FALLECIDA("Fallecida", 0xFF757575);

        public final String rotulo;
        public final int color;

        Estado(String rotulo, int color) {
            this.rotulo = rotulo;
            this.color = color;
        }

        /** State from a callsign, or null when it is not one of ours. */
        static Estado de(String callsign) {
            if (callsign == null)
                return null;
            for (Estado e : values())
                if (callsign.startsWith(e.rotulo + " · "))
                    return e;
            return null;
        }
    }

    /** One person as read from a file or typed. */
    public static final class Persona {
        public String nombre = "", ref = "", fuente = "", notas = "", hora = "";
        public double lat = Double.NaN, lon = Double.NaN, radio;
    }

    static final String TIPO = "b-m-p-s-m";
    static final String SUFIJO_CIRCULO = "-radio";

    private Buscadas() {
    }

    // ------------------------------------------------------------------ reading

    private static final String[] C_NOMBRE = {"nombre", "name", "persona"};
    private static final String[] C_REF = {"ref", "id", "referencia", "codigo", "código"};
    private static final String[] C_LAT = {"lat", "latitud", "latitude", "y"};
    private static final String[] C_LON = {"lon", "lng", "long", "longitud", "longitude", "x"};
    private static final String[] C_RADIO = {"radio", "radio_m", "precision", "precisión",
            "accuracy", "incertidumbre", "error_m"};
    private static final String[] C_HORA = {"hora", "fecha", "time", "timestamp", "fecha_hora"};
    private static final String[] C_FUENTE = {"fuente", "source", "origen"};
    private static final String[] C_NOTAS = {"notas", "notes", "observaciones", "descripcion",
            "descripción"};

    /** A CSV with a header row; comma or semicolon; simple double quotes. */
    static List<Persona> csv(String texto) {
        final List<Persona> out = new ArrayList<>();
        final String[] lineas = texto.replace("\r", "").split("\n");
        int i = 0;
        while (i < lineas.length && lineas[i].trim().isEmpty())
            i++;
        if (i >= lineas.length)
            return out;
        String cab = lineas[i++];
        if (cab.startsWith("﻿"))
            cab = cab.substring(1);
        final char sep = cab.indexOf(';') >= 0 && cab.indexOf(',') < 0 ? ';' : ',';
        final List<String> h = new ArrayList<>();
        for (String c : campos(cab, sep))
            h.add(c.trim().toLowerCase(Locale.ROOT));
        for (; i < lineas.length; i++) {
            if (lineas[i].trim().isEmpty())
                continue;
            final List<String> v = campos(lineas[i], sep);
            final Persona p = new Persona();
            p.nombre = valor(h, v, C_NOMBRE);
            p.ref = valor(h, v, C_REF);
            p.lat = numero(valor(h, v, C_LAT));
            p.lon = numero(valor(h, v, C_LON));
            final double r = numero(valor(h, v, C_RADIO));
            p.radio = Double.isNaN(r) ? 0 : Math.max(0, r);
            p.hora = valor(h, v, C_HORA);
            p.fuente = valor(h, v, C_FUENTE);
            p.notas = valor(h, v, C_NOTAS);
            if (valida(p))
                out.add(p);
        }
        return out;
    }

    /** Points of a GeoJSON FeatureCollection, the same property names as the CSV. */
    static List<Persona> geojson(String texto) throws JSONException {
        final List<Persona> out = new ArrayList<>();
        final JSONArray fs = new JSONObject(texto).optJSONArray("features");
        if (fs == null)
            return out;
        for (int i = 0; i < fs.length(); i++) {
            final JSONObject f = fs.optJSONObject(i);
            final JSONObject g = f == null ? null : f.optJSONObject("geometry");
            if (g == null || !"Point".equals(g.optString("type")))
                continue;
            final JSONArray c = g.optJSONArray("coordinates");
            JSONObject pr = f.optJSONObject("properties");
            if (c == null || c.length() < 2)
                continue;
            if (pr == null)
                pr = new JSONObject();
            final Persona p = new Persona();
            p.lon = c.optDouble(0);
            p.lat = c.optDouble(1);
            p.nombre = prop(pr, C_NOMBRE);
            p.ref = prop(pr, C_REF);
            final double r = numero(prop(pr, C_RADIO));
            p.radio = Double.isNaN(r) ? 0 : Math.max(0, r);
            p.hora = prop(pr, C_HORA);
            p.fuente = prop(pr, C_FUENTE);
            p.notas = prop(pr, C_NOTAS);
            if (valida(p))
                out.add(p);
        }
        return out;
    }

    static List<Persona> leer(File f) throws IOException, JSONException {
        final String t;
        try (InputStream in = new FileInputStream(f)) {
            t = new String(com.carlosgt.atak.emergencias.net.Red.leer(in, 8 << 20),
                    StandardCharsets.UTF_8);
        }
        final String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".geojson") || n.endsWith(".json") ? geojson(t) : csv(t);
    }

    private static boolean valida(Persona p) {
        return !Double.isNaN(p.lat) && !Double.isNaN(p.lon) && Math.abs(p.lat) <= 90
                && Math.abs(p.lon) <= 180 && !(p.lat == 0 && p.lon == 0);
    }

    private static List<String> campos(String linea, char sep) {
        final List<String> out = new ArrayList<>();
        final StringBuilder b = new StringBuilder();
        boolean comillas = false;
        for (int i = 0; i < linea.length(); i++) {
            final char ch = linea.charAt(i);
            if (ch == '"') {
                if (comillas && i + 1 < linea.length() && linea.charAt(i + 1) == '"') {
                    b.append('"');
                    i++;
                } else {
                    comillas = !comillas;
                }
            } else if (ch == sep && !comillas) {
                out.add(b.toString().trim());
                b.setLength(0);
            } else {
                b.append(ch);
            }
        }
        out.add(b.toString().trim());
        return out;
    }

    private static String valor(List<String> h, List<String> v, String[] nombres) {
        for (String n : nombres) {
            final int i = h.indexOf(n);
            if (i >= 0 && i < v.size())
                return v.get(i);
        }
        return "";
    }

    private static String prop(JSONObject p, String[] nombres) {
        for (String n : nombres)
            if (p.has(n) && !p.isNull(n))
                return p.optString(n).trim();
        return "";
    }

    /** Decimal comma tolerated ("39,47"), for spreadsheets in Spanish. */
    static double numero(String s) {
        if (s == null || s.trim().isEmpty())
            return Double.NaN;
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    // ------------------------------------------------------------------ the map

    /** "Buscada · B-003" or "Buscada · Ana García (B-003)". */
    static String callsign(Estado e, Persona p, boolean ocultarNombre) {
        String quien = ocultarNombre || p.nombre.isEmpty() ? p.ref
                : p.ref.isEmpty() ? p.nombre : p.nombre + " (" + p.ref + ")";
        if (quien.isEmpty())
            quien = "sin identificar";
        return e.rotulo + " · " + quien;
    }

    static String notas(Persona p, boolean ocultarNombre) {
        final StringBuilder b = new StringBuilder("Persona buscada (catástrofe)\n");
        if (!ocultarNombre && !p.nombre.isEmpty())
            b.append("Nombre: ").append(p.nombre).append('\n');
        if (!p.ref.isEmpty())
            b.append("Referencia: ").append(p.ref).append('\n');
        b.append("Última posición conocida");
        if (!p.hora.isEmpty())
            b.append(": ").append(p.hora);
        b.append('\n');
        if (p.radio > 0)
            b.append(String.format(Locale.US, "Incertidumbre: %.0f m%n", p.radio));
        if (!p.fuente.isEmpty())
            b.append("Fuente: ").append(p.fuente).append('\n');
        if (!p.notas.isEmpty())
            b.append(p.notas).append('\n');
        return b.toString().trim();
    }

    /** Puts one person on the map (point + circle) and optionally sends it. */
    static void crear(MapView mv, Persona p, boolean ocultarNombre, boolean compartir) {
        final String uid = UUID.randomUUID().toString();
        final String titulo = callsign(Estado.BUSCADA, p, ocultarNombre);
        final Marker m = new PlacePointTool.MarkerCreator(
                GeoPointMetaData.wrap(new GeoPoint(p.lat, p.lon)))
                        .setUid(uid)
                        .setType(TIPO)
                        .setCallsign(titulo)
                        .setColor(Estado.BUSCADA.color)
                        .setAllowDuplicativeNames(true)
                        .showCotDetails(false)
                        .placePoint();
        if (m == null)
            return;
        m.setMetaString("remarks", notas(p, ocultarNombre));
        if (ocultarNombre && !p.nombre.isEmpty())
            nombres(mv).edit().putString(uid, p.nombre).apply();
        m.persist(mv.getMapEventDispatcher(), null, Buscadas.class);
        if (compartir)
            Compartir.aTodos(m);
        if (p.radio > 0) {
            final DrawingCircle c = circulo(mv, uid + SUFIJO_CIRCULO, p, titulo,
                    Estado.BUSCADA.color);
            if (c != null && compartir)
                Compartir.aTodos(c);
        }
    }

    private static DrawingCircle circulo(MapView mv, String uid, Persona p, String titulo,
            int color) {
        MapGroup dibujo = mv.getRootGroup().findMapGroup("Drawing Objects");
        if (dibujo == null)
            dibujo = mv.getRootGroup();
        final DrawingCircle c = new DrawingCircle(mv, uid);
        c.setCenterPoint(GeoPointMetaData.wrap(new GeoPoint(p.lat, p.lon)));
        c.setRadius(p.radio);
        c.setTitle(titulo + " (zona)");
        c.setStrokeColor(color);
        c.setFillColor((color & 0x00FFFFFF) | 0x30000000);
        c.setStrokeWeight(3.0);
        c.setCenterPointVisible(false);
        c.setMetaString("entry", "user");
        c.setMetaBoolean("archive", true);
        dibujo.addItem(c);
        c.persist(mv.getMapEventDispatcher(), null, Buscadas.class);
        return c;
    }

    /**
     * Names kept off the network, by point uid: on this device only, and gone with the
     * point. Not in the item itself, whose metadata ATAK neither shows nor saves.
     */
    private static SharedPreferences nombres(MapView mv) {
        return mv.getContext().getSharedPreferences("emergencias_nombres", Context.MODE_PRIVATE);
    }

    /** The callsign, plus the name when it was hidden from the others on this device. */
    static String conNombre(String callsign, String nombreLocal) {
        return nombreLocal == null || nombreLocal.isEmpty() ? callsign
                : callsign + " (" + nombreLocal + ", solo en este equipo)";
    }

    /**
     * A person deleted from the map takes the circle and the hidden name along. Looked at
     * a moment later, so a point that was only replaced (or ATAK closing) changes nothing.
     */
    public static void alBorrar(final MapView mv, MapItem it) {
        if (!(it instanceof Marker) || !TIPO.equals(it.getType())
                || Estado.de(it.getMetaString("callsign", it.getTitle())) == null)
            return;
        final String uid = it.getUID();
        mv.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mv.getRootGroup().deepFindUID(uid) != null)
                    return;
                final MapItem c = mv.getRootGroup().deepFindUID(uid + SUFIJO_CIRCULO);
                if (c != null)
                    c.removeFromGroup();
                nombres(mv).edit().remove(uid).apply();
            }
        }, 1000);
    }

    /** Every sought person on the map, sent by anyone. */
    static List<Marker> enMapa(MapView mv) {
        final List<Marker> out = new ArrayList<>();
        for (MapItem it : mv.getRootGroup().deepFindItems("type", TIPO))
            if (it instanceof Marker && Estado.de(((Marker) it).getMetaString("callsign",
                    it.getTitle())) != null)
                out.add((Marker) it);
        return out;
    }

    /** New state: callsign, colour (point and circle) and a line in the notes; sent. */
    static void cambiar(MapView mv, Marker m, Estado nuevo) {
        final String antes = m.getMetaString("callsign", m.getTitle());
        final Estado viejo = Estado.de(antes);
        if (viejo == null || viejo == nuevo)
            return;
        final String titulo = nuevo.rotulo + antes.substring(viejo.rotulo.length());
        m.setMetaString("callsign", titulo);
        m.setTitle(titulo);
        m.setColor(nuevo.color);
        final String hora = new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date());
        m.setMetaString("remarks", m.getMetaString("remarks", "") + "\n" + hora + ": "
                + nuevo.rotulo.toLowerCase(Locale.ROOT));
        m.persist(mv.getMapEventDispatcher(), null, Buscadas.class);
        Compartir.aTodos(m);
        final MapItem c = mv.getRootGroup().deepFindUID(m.getUID() + SUFIJO_CIRCULO);
        if (c instanceof DrawingCircle) {
            final DrawingCircle dc = (DrawingCircle) c;
            dc.setTitle(titulo + " (zona)");
            dc.setStrokeColor(nuevo.color);
            dc.setFillColor((nuevo.color & 0x00FFFFFF) | 0x30000000);
            dc.persist(mv.getMapEventDispatcher(), null, Buscadas.class);
            Compartir.aTodos(dc);
        }
    }

    // ------------------------------------------------------------------ dialogs

    public static File carpeta() {
        return Ajustes.carpeta("buscadas");
    }

    /** Lists the files in the folder and imports the one chosen. */
    public static void importar(final MapView mv) {
        final Context c = mv.getContext();
        final File[] fs = carpeta().listFiles();
        final List<File> ok = new ArrayList<>();
        if (fs != null) {
            Arrays.sort(fs);
            for (File f : fs) {
                final String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.endsWith(".csv") || n.endsWith(".geojson") || n.endsWith(".json"))
                    ok.add(f);
            }
        }
        if (ok.isEmpty()) {
            new AlertDialog.Builder(c).setTitle("Importar personas buscadas")
                    .setMessage("Copie un archivo CSV o GeoJSON en\n" + carpeta().getAbsolutePath()
                            + "\n\nColumnas: nombre, ref, lat, lon, radio (m), hora, fuente, "
                            + "notas. Separador coma o punto y coma.")
                    .setPositiveButton("Cerrar", null).show();
            return;
        }
        final String[] nombres = new String[ok.size()];
        for (int i = 0; i < nombres.length; i++)
            nombres[i] = ok.get(i).getName();
        new AlertDialog.Builder(c).setTitle("Importar personas buscadas")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        try {
                            confirmarImportacion(mv, ok.get(i).getName(), leer(ok.get(i)));
                        } catch (Exception e) {
                            Toast.makeText(c, "No se pudo leer: " + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                }).show();
    }

    private static void confirmarImportacion(final MapView mv, String archivo,
            final List<Persona> ps) {
        final Context c = mv.getContext();
        if (ps.isEmpty()) {
            Toast.makeText(c, archivo + ": ninguna fila con lat y lon válidas",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final LinearLayout l = caja(c);
        final TextView t = new TextView(c);
        t.setText(ps.size() + " personas en " + archivo + ".");
        l.addView(t);
        final CheckBox ocultar = casilla(l, c, "Ocultar nombres (enviar solo la referencia)", true);
        final CheckBox enviar = casilla(l, c, "Enviar a todos", true);
        new AlertDialog.Builder(c).setTitle("Importar personas buscadas").setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Importar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int n = 0;
                        for (Persona p : ps) {
                            if (p.ref.isEmpty())
                                p.ref = String.format(Locale.US, "B-%03d", ++n);
                            crear(mv, p, ocultar.isChecked(), enviar.isChecked());
                        }
                        Toast.makeText(c, ps.size() + " personas buscadas en el mapa",
                                Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    /** One person at the map centre, typed by hand. */
    public static void enLaCruz(final MapView mv) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final EditText ref = Insarag.campo(l, c, "Referencia (p. ej. B-012)", InputType.TYPE_CLASS_TEXT);
        final EditText nombre = Insarag.campo(l, c, "Nombre (opcional)", InputType.TYPE_CLASS_TEXT);
        final EditText radio = Insarag.campo(l, c, "Incertidumbre, en metros",
                InputType.TYPE_CLASS_NUMBER);
        radio.setText("200");
        final EditText hora = Insarag.campo(l, c, "Hora de la última posición", InputType.TYPE_CLASS_TEXT);
        final EditText fuente = Insarag.campo(l, c, "Fuente (112, familia, operadora…)",
                InputType.TYPE_CLASS_TEXT);
        final EditText notas = Insarag.campo(l, c, "Notas", InputType.TYPE_CLASS_TEXT);
        final CheckBox ocultar = casilla(l, c, "Ocultar el nombre (enviar solo la referencia)", true);
        final CheckBox enviar = casilla(l, c, "Enviar a todos", true);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Persona buscada en la cruz").setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final GeoPoint g = mv.getCenterPoint().get();
                        final Persona p = new Persona();
                        p.lat = g.getLatitude();
                        p.lon = g.getLongitude();
                        p.ref = ref.getText().toString().trim();
                        p.nombre = nombre.getText().toString().trim();
                        p.radio = Insarag.numero(radio);
                        p.hora = hora.getText().toString().trim();
                        p.fuente = fuente.getText().toString().trim();
                        p.notas = notas.getText().toString().trim();
                        crear(mv, p, ocultar.isChecked(), enviar.isChecked());
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    /** Pick a person, then a new state. */
    public static void cambiarEstado(final MapView mv) {
        final Context c = mv.getContext();
        final List<Marker> ms = enMapa(mv);
        if (ms.isEmpty()) {
            Toast.makeText(c, "No hay personas buscadas en el mapa", Toast.LENGTH_LONG).show();
            return;
        }
        final String[] nombres = new String[ms.size()];
        for (int i = 0; i < nombres.length; i++)
            nombres[i] = conNombre(ms.get(i).getMetaString("callsign", ms.get(i).getTitle()),
                    nombres(mv).getString(ms.get(i).getUID(), ""));
        new AlertDialog.Builder(c).setTitle("Cambiar estado")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, final int i) {
                        final Estado[] es = Estado.values();
                        final String[] r = new String[es.length];
                        for (int k = 0; k < es.length; k++)
                            r[k] = es[k].rotulo;
                        new AlertDialog.Builder(c).setTitle(nombres[i])
                                .setItems(r, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d2, int k) {
                                        cambiar(mv, ms.get(i), es[k]);
                                    }
                                }).show();
                    }
                }).show();
    }

    private static LinearLayout caja(Context c) {
        final LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        final int pad = (int) (12 * c.getResources().getDisplayMetrics().density);
        l.setPadding(pad, pad / 2, pad, 0);
        return l;
    }

    private static ScrollView scroll(Context c, LinearLayout l) {
        final ScrollView sv = new ScrollView(c);
        sv.addView(l);
        return sv;
    }

    private static CheckBox casilla(LinearLayout l, Context c, String texto, boolean marcada) {
        final CheckBox cb = new CheckBox(c);
        cb.setText(texto);
        cb.setChecked(marcada);
        l.addView(cb);
        return cb;
    }
}
