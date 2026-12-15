package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.drawing.mapItems.DrawingCircle;
import com.atakmap.android.drawing.mapItems.DrawingShape;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.maps.Shape;
import com.atakmap.android.user.PlacePointTool;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.coremap.maps.coords.GeoPointMetaData;
import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.campo.ZonaModelo.Estado;
import com.carlosgt.atak.emergencias.campo.ZonaModelo.Tipo;
import com.carlosgt.atak.emergencias.campo.ZonaModelo.Zona;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Zones of work, evacuation, exclusion and logistics on the map.
 *
 * <p>The outline is drawn with ATAK's own drawing tools (polygon, circle, rectangle) and then
 * made a zone here, so there is no second drawing tool to learn. A zone is still an ordinary
 * ATAK drawing: it persists, can be edited and travels as normal CoT. Type, state and unit go
 * in the title (see {@link ZonaModelo}), the history in the notes.
 */
public final class Zonas {

    /** Same point type as the plugin's other points (INSARAG, sought persons). */
    static final String TIPO_PUNTO = "b-m-p-s-m";

    private Zonas() {
    }

    public static File carpeta() {
        return Ajustes.carpeta("zonas");
    }

    // ------------------------------------------------------------ what is on the map

    /** Drawings and points whose title is a zone (sent by anyone). */
    static List<MapItem> enMapa(MapView mv) {
        final List<MapItem> out = new ArrayList<>();
        for (MapItem it : mv.getRootGroup().getItemsRecursive())
            if ((it instanceof Shape || TIPO_PUNTO.equals(it.getType()))
                    && ZonaModelo.leer(titulo(it)) != null)
                out.add(it);
        return out;
    }

    /** Closed drawings that are not zones yet: what «Convertir dibujo» offers. */
    static List<Shape> dibujosLibres(MapView mv) {
        final List<Shape> out = new ArrayList<>();
        for (MapItem it : mv.getRootGroup().getItemsRecursive()) {
            if (!(it instanceof Shape) || ZonaModelo.leer(titulo(it)) != null)
                continue;
            if (it instanceof DrawingShape && !((DrawingShape) it).isClosed())
                continue;   // an open line has no area
            if (it instanceof DrawingShape || it instanceof DrawingCircle
                    || it instanceof com.atakmap.android.drawing.mapItems.DrawingRectangle)
                out.add((Shape) it);
        }
        return out;
    }

    static String titulo(MapItem it) {
        final String t = it.getTitle();
        return t == null || t.isEmpty() ? it.getMetaString("callsign", "") : t;
    }

    private static String hora() {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date());
    }

    private static String quien(MapView mv) {
        return mv.getDeviceCallsign();
    }

    /** Title, colours and a line of history; then saved and sent to everyone. */
    static void aplicar(MapView mv, MapItem it, Zona z, String historia) {
        final String t = z.titulo();
        it.setTitle(t);
        it.setMetaString("callsign", t);
        final String previas = it.getMetaString("remarks", "");
        it.setMetaString("remarks", (previas.isEmpty() ? "" : previas + "\n") + hora() + " " + quien(mv)
                + ": " + historia);
        if (it instanceof Shape) {
            final Shape s = (Shape) it;
            s.setStrokeColor(z.colorTrazo());
            s.setFillColor(z.colorRelleno());
        } else if (it instanceof Marker) {
            ((Marker) it).setColor(z.colorTrazo());
        }
        it.persist(mv.getMapEventDispatcher(), null, Zonas.class);
        Compartir.aTodos(it);
    }

    // ------------------------------------------------------------ dialogs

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

    private static Spinner lista(LinearLayout l, Context c, String etiqueta, String[] valores, int elegido) {
        final TextView t = new TextView(c);
        t.setText(etiqueta);
        t.setTextSize(12);
        l.addView(t);
        final Spinner s = new Spinner(c);
        final ArrayAdapter<String> a = new ArrayAdapter<>(c, android.R.layout.simple_spinner_item, valores);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setSelection(Math.max(0, elegido));
        l.addView(s);
        return s;
    }

    private static String[] rotulos() {
        final String[] r = new String[Tipo.values().length];
        for (int i = 0; i < r.length; i++)
            r[i] = Tipo.values()[i].rotulo;
        return r;
    }

    private static void aviso(Context c, String t) {
        Toast.makeText(c, t, Toast.LENGTH_LONG).show();
    }

    /** A drawing made with ATAK's tools becomes a zone: type, name and unit. */
    public static void convertir(final MapView mv) {
        final Context c = mv.getContext();
        final List<Shape> ds = dibujosLibres(mv);
        if (ds.isEmpty()) {
            new AlertDialog.Builder(c).setTitle("Zona a partir de un dibujo")
                    .setMessage("Dibuje antes el contorno con las herramientas de dibujo de ATAK "
                            + "(polígono, círculo o rectángulo) y vuelva aquí.")
                    .setPositiveButton("Cerrar", null).show();
            return;
        }
        final String[] nombres = new String[ds.size()];
        for (int i = 0; i < nombres.length; i++) {
            final String t = titulo(ds.get(i));
            nombres[i] = t.isEmpty() ? "(sin nombre)" : t;
        }
        new AlertDialog.Builder(c).setTitle("¿Qué dibujo es la zona?")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        datos(mv, ds.get(i), titulo(ds.get(i)));
                    }
                }).setNegativeButton("Cancelar", null).show();
    }

    private static void datos(final MapView mv, final Shape s, String nombreInicial) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final Spinner tipo = lista(l, c, "Tipo", rotulos(), 0);
        final EditText nombre = Insarag.campo(l, c, "Nombre (p. ej. Barrio La Torre)", InputType.TYPE_CLASS_TEXT);
        nombre.setText(nombreInicial);
        final EditText unidad = Insarag.campo(l, c, "Unidad asignada (opcional)", InputType.TYPE_CLASS_TEXT);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Datos de la zona").setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final Zona z = new Zona();
                        z.tipo = Tipo.values()[tipo.getSelectedItemPosition()];
                        z.nombre = ZonaModelo.limpio(nombre.getText().toString());
                        z.unidad = ZonaModelo.limpio(unidad.getText().toString());
                        if (z.nombre.isEmpty()) {
                            aviso(c, "La zona necesita un nombre");
                            return;
                        }
                        aplicar(mv, s, z, "creada" + (z.unidad.isEmpty() ? "" : ", asignada a " + z.unidad));
                        aviso(c, z.titulo() + " enviada");
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    /** Assembly point, PMA, helipad or support area at the map centre. */
    public static void logisticaEnLaCruz(final MapView mv) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final Spinner clase = lista(l, c, "Clase", ZonaModelo.LOGISTICA, 0);
        final EditText nombre = Insarag.campo(l, c, "Nombre (p. ej. Norte)", InputType.TYPE_CLASS_TEXT);
        final EditText unidad = Insarag.campo(l, c, "Unidad responsable (opcional)", InputType.TYPE_CLASS_TEXT);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Punto logístico en la cruz").setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final Zona z = new Zona();
                        z.tipo = Tipo.LOGISTICA;
                        final String n = ZonaModelo.limpio(nombre.getText().toString());
                        z.nombre = ZonaModelo.LOGISTICA[clase.getSelectedItemPosition()] + (n.isEmpty() ? "" : " " + n);
                        z.unidad = ZonaModelo.limpio(unidad.getText().toString());
                        final GeoPoint g = mv.getCenterPoint().get();
                        final Marker m = new PlacePointTool.MarkerCreator(GeoPointMetaData.wrap(g))
                                .setUid(UUID.randomUUID().toString())
                                .setType(TIPO_PUNTO)
                                .setCallsign(z.titulo())
                                .setColor(z.colorTrazo())
                                .setAllowDuplicativeNames(true)
                                .showCotDetails(false)
                                .placePoint();
                        if (m != null)
                            aplicar(mv, m, z, "creado");
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    /** New state and/or unit for a zone already on the map. */
    public static void cambiar(final MapView mv) {
        final Context c = mv.getContext();
        final List<MapItem> zs = enMapa(mv);
        if (zs.isEmpty()) {
            aviso(c, "No hay zonas en el mapa");
            return;
        }
        final String[] nombres = new String[zs.size()];
        for (int i = 0; i < nombres.length; i++)
            nombres[i] = titulo(zs.get(i));
        new AlertDialog.Builder(c).setTitle("Elegir zona")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        editar(mv, zs.get(i));
                    }
                }).setNegativeButton("Cancelar", null).show();
    }

    private static void editar(final MapView mv, final MapItem it) {
        final Context c = mv.getContext();
        final Zona z = ZonaModelo.leer(titulo(it));
        if (z == null)
            return;
        final LinearLayout l = caja(c);
        final RadioGroup estados = new RadioGroup(c);
        for (Estado e : Estado.values()) {
            final RadioButton rb = new RadioButton(c);
            rb.setText(e == Estado.ACTIVA ? "Activa" : "Levantada");
            rb.setId(e.ordinal() + 1);
            estados.addView(rb);
        }
        estados.check(z.estado.ordinal() + 1);
        l.addView(estados);
        final EditText unidad = Insarag.campo(l, c, "Unidad asignada", InputType.TYPE_CLASS_TEXT);
        unidad.setText(z.unidad);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle(z.titulo()).setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final Estado nuevo = Estado.values()[Math.max(0, estados.getCheckedRadioButtonId() - 1)];
                        final String u = ZonaModelo.limpio(unidad.getText().toString());
                        final List<String> cambios = new ArrayList<>();
                        if (nuevo != z.estado)
                            cambios.add(nuevo == Estado.ACTIVA ? "activada de nuevo" : "levantada");
                        if (!u.equals(z.unidad))
                            cambios.add(u.isEmpty() ? "sin unidad asignada" : "asignada a " + u);
                        if (cambios.isEmpty())
                            return;
                        z.estado = nuevo;
                        z.unidad = u;
                        aplicar(mv, it, z, android.text.TextUtils.join(", ", cambios));
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    // ------------------------------------------------------------ import

    /** KML, KMZ or GeoJSON copied into the zones folder; one type for every area in it. */
    public static void importar(final MapView mv) {
        final Context c = mv.getContext();
        final File[] fs = carpeta().listFiles();
        final List<File> ok = new ArrayList<>();
        if (fs != null) {
            Arrays.sort(fs);
            for (File f : fs) {
                final String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.endsWith(".kml") || n.endsWith(".kmz") || n.endsWith(".geojson") || n.endsWith(".json"))
                    ok.add(f);
            }
        }
        if (ok.isEmpty()) {
            new AlertDialog.Builder(c).setTitle("Importar zonas")
                    .setMessage("Copie un archivo KML, KMZ o GeoJSON (el que mande el 112 o Protección "
                            + "Civil) en\n" + carpeta().getAbsolutePath()
                            + "\n\nSe importan los polígonos; el nombre de cada uno, si lo trae.")
                    .setPositiveButton("Cerrar", null).show();
            return;
        }
        final String[] nombres = new String[ok.size()];
        for (int i = 0; i < nombres.length; i++)
            nombres[i] = ok.get(i).getName();
        new AlertDialog.Builder(c).setTitle("Importar zonas")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        try {
                            confirmarImportacion(mv, ok.get(i).getName(), areas(ok.get(i)));
                        } catch (Exception e) {
                            aviso(c, "No se pudo leer: " + e.getMessage());
                        }
                    }
                }).show();
    }

    /** Polygons of a file. Files are small (a few zones); a KMZ is read up to 16 MB. */
    static List<ZonaModelo.Area> areas(File f) throws Exception {
        final String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".kmz")) {
            try (ZipInputStream z = new ZipInputStream(new FileInputStream(f))) {
                for (ZipEntry e; (e = z.getNextEntry()) != null; )
                    if (e.getName().toLowerCase(Locale.ROOT).endsWith(".kml"))
                        return ZonaModelo.kmlAreas(texto(z));
            }
            return new ArrayList<>();
        }
        try (InputStream in = new FileInputStream(f)) {
            final String t = texto(in);
            return n.endsWith(".kml") ? ZonaModelo.kmlAreas(t) : ZonaModelo.geojsonAreas(t);
        }
    }

    private static String texto(InputStream in) throws IOException {
        final ByteArrayOutputStream o = new ByteArrayOutputStream();
        final byte[] b = new byte[16384];
        for (int k; (k = in.read(b)) > 0; ) {
            o.write(b, 0, k);
            if (o.size() > 16 << 20)
                throw new IOException("archivo de más de 16 MB");
        }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void confirmarImportacion(final MapView mv, final String archivo,
            final List<ZonaModelo.Area> as) {
        final Context c = mv.getContext();
        if (as.isEmpty()) {
            aviso(c, archivo + ": ningún polígono válido");
            return;
        }
        final LinearLayout l = caja(c);
        final TextView t = new TextView(c);
        t.setText(as.size() + " polígonos en " + archivo + ".");
        l.addView(t);
        final Spinner tipo = lista(l, c, "Tipo de todas", rotulos(), 1);
        final EditText unidad = Insarag.campo(l, c, "Unidad asignada (opcional)", InputType.TYPE_CLASS_TEXT);
        final CheckBox enviar = new CheckBox(c);
        enviar.setText("Enviar a todos");
        enviar.setChecked(true);
        l.addView(enviar);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Importar zonas").setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Importar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final String base = archivo.replaceAll("\\.[^.]+$", "");
                        int k = 0;
                        for (ZonaModelo.Area a : as) {
                            final Zona z = new Zona();
                            z.tipo = Tipo.values()[tipo.getSelectedItemPosition()];
                            z.nombre = ZonaModelo.limpio(a.nombre.isEmpty() ? base + " " + (++k) : a.nombre);
                            z.unidad = ZonaModelo.limpio(unidad.getText().toString());
                            final DrawingShape s = Formas.poligono(mv, a.lat, a.lon, z.titulo(), "",
                                    z.colorTrazo(), true);
                            s.setFillColor(z.colorRelleno());
                            if (enviar.isChecked())
                                aplicar(mv, s, z, "importada de " + archivo);
                            else {
                                s.setMetaString("remarks", hora() + " " + quien(mv) + ": importada de " + archivo);
                                s.persist(mv.getMapEventDispatcher(), null, Zonas.class);
                            }
                        }
                        aviso(c, as.size() + " zonas en el mapa");
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    // ------------------------------------------------------------ report

    /** KMZ and CSV with every zone on the map: type, state, unit, area, MGRS of the centre. */
    public static void exportarParte(final MapView mv) {
        final Context c = mv.getContext();
        final List<ZonaModelo.Fila> filas = new ArrayList<>();
        for (MapItem it : enMapa(mv)) {
            final ZonaModelo.Fila f = new ZonaModelo.Fila();
            f.zona = ZonaModelo.leer(titulo(it));
            f.notas = it.getMetaString("remarks", "");
            if (it instanceof Shape) {
                final GeoPoint[] ps = ((Shape) it).getPoints();
                f.lat = new double[ps.length];
                f.lon = new double[ps.length];
                for (int i = 0; i < ps.length; i++) {
                    f.lat[i] = ps[i].getLatitude();
                    f.lon[i] = ps[i].getLongitude();
                }
                if (it instanceof DrawingCircle) {
                    final GeoPoint ce = ((DrawingCircle) it).getCenterPoint();
                    f.latCentro = ce.getLatitude();
                    f.lonCentro = ce.getLongitude();
                    f.hectareas = ZonaModelo.hectareasCirculo(((DrawingCircle) it).getRadius());
                } else {
                    final double[] ce = ZonaModelo.centro(f.lat, f.lon);
                    f.latCentro = ce[0];
                    f.lonCentro = ce[1];
                    f.hectareas = ZonaModelo.hectareas(f.lat, f.lon);
                }
            } else if (it instanceof Marker) {
                final GeoPoint g = ((Marker) it).getPoint();
                f.latCentro = g.getLatitude();
                f.lonCentro = g.getLongitude();
            }
            filas.add(f);
        }
        if (filas.isEmpty()) {
            aviso(c, "No hay zonas en el mapa");
            return;
        }
        final String sello = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        final String titulo = "Parte de zonas " + sello;
        try {
            final File kmz = new File(carpeta(), titulo + ".kmz");
            try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(kmz))) {
                z.putNextEntry(new ZipEntry("doc.kml"));
                z.write(ZonaModelo.kml(titulo, filas).getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
            final File csv = new File(carpeta(), titulo + ".csv");
            try (FileOutputStream o = new FileOutputStream(csv)) {
                o.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});   // Excel reads UTF-8 with BOM
                o.write(ZonaModelo.csv(filas).getBytes(StandardCharsets.UTF_8));
            }
            new AlertDialog.Builder(c).setTitle("Parte de zonas")
                    .setMessage(filas.size() + " zonas.\n\n" + kmz.getAbsolutePath() + "\n" + csv.getAbsolutePath())
                    .setPositiveButton("Cerrar", null).show();
        } catch (IOException e) {
            aviso(c, "No se pudo guardar el parte: " + e.getMessage());
        }
    }
}
