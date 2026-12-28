package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.drawing.mapItems.DrawingShape;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.util.AttachmentManager;
import com.atakmap.android.user.PlacePointTool;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.carlosgt.atak.emergencias.datos.Utm;

import java.io.File;
import java.io.IOException;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Incident reports and the progress of search sectors. A report is an ordinary ATAK point and
 * a sector an ordinary drawing: any terminal sees them, and a photo is attached with ATAK's
 * own attachments button.
 */
public final class Parte {

    private static final String PREFIJO_SECTOR = "Sector ";

    private Parte() {
    }

    public static void nuevo(final MapView mv) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final RadioGroup tipos = opciones(c, l, ParteModelo.TIPOS, 0);
        final EditText nota = Insarag.campo(l, c, "Qué pasa (sin datos personales)",
                InputType.TYPE_CLASS_TEXT);
        final TextView pie = new TextView(c);
        pie.setText("Se coloca en la cruz y se envía a todos. Para añadir una foto, toque el "
                + "parte y use el clip de adjuntos de ATAK.");
        pie.setAlpha(0.7f);
        l.addView(pie);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Parte de incidencia")
                .setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final int t = elegido(tipos);
                        crear(mv, ParteModelo.TIPOS[t], nota.getText().toString());
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    private static void crear(MapView mv, String tipo, String nota) {
        colocar(mv, tipo, ParteModelo.nuevo(tipo, nota, hora(), mv.getDeviceCallsign()));
    }

    private static void colocar(MapView mv, String tipo, String texto) {
        final String hora = hora();
        final String titulo = "PARTE " + tipo + " " + hora.substring(hora.length() - 5);
        final Marker m = new PlacePointTool.MarkerCreator(mv.getCenterPoint())
                .setUid(UUID.randomUUID().toString())
                .setType("b-m-p-s-m")
                .setCallsign(titulo)
                .setColor(ParteModelo.COLORES[0])
                .showCotDetails(false)
                .placePoint();
        if (m == null) {
            aviso(mv, "No se pudo crear el parte");
            return;
        }
        m.setMetaString("remarks", texto);
        guardar(mv, m);
        aviso(mv, titulo + " creado");
    }

    public static void methane(final MapView mv) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final int texto = InputType.TYPE_CLASS_TEXT, numero = InputType.TYPE_CLASS_NUMBER;
        final RadioGroup m = opciones(c, l, ParteModelo.DECLARACION, 0);
        final EditText tipo = Insarag.campo(l, c, "T · Tipo de incidente", texto);
        final EditText riesgos = Insarag.campo(l, c, "H · Riesgos en la zona", texto);
        final EditText accesos = Insarag.campo(l, c, "A · Accesos y zona de aterrizaje", texto);
        final EditText[] bajas = {
                Insarag.campo(l, c, "N · P1 (inmediatos)", numero),
                Insarag.campo(l, c, "N · P2 (diferibles)", numero),
                Insarag.campo(l, c, "N · P3 (leves)", numero),
                Insarag.campo(l, c, "N · Fallecidos", numero)};
        final EditText servicios = Insarag.campo(l, c, "E · Servicios presentes y necesarios",
                texto);
        final TextView pie = new TextView(c);
        pie.setText("El lugar exacto es la cruz. Se envía a todos; sin datos personales.");
        pie.setAlpha(0.7f);
        l.addView(pie);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle("Aviso METHANE")
                .setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final String[] n = new String[bajas.length];
                        for (int i = 0; i < n.length; i++)
                            n[i] = bajas[i].getText().toString();
                        final String lugar = String.format(Locale.US, "%.5f, %.5f",
                                mv.getCenterPoint().get().getLatitude(),
                                mv.getCenterPoint().get().getLongitude());
                        colocar(mv, "METHANE", ParteModelo.methane(elegido(m), lugar,
                                tipo.getText().toString(), riesgos.getText().toString(),
                                accesos.getText().toString(), n,
                                servicios.getText().toString(), hora(), mv.getDeviceCallsign()));
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    /** Every report on the map, the ones received too; pick one and set its state. */
    public static void cambiar(final MapView mv) {
        elegir(mv, new Elegido() {
            @Override
            public void con(MapItem it, String nombre) {
                editar(mv, it, nombre, ParteModelo.ESTADOS, ParteModelo.COLORES,
                        "Unidad que lo atiende");
            }
        });
    }

    private static void elegir(final MapView mv, final Elegido despues) {
        final List<MapItem> partes = new ArrayList<>();
        for (MapItem it : mv.getRootGroup().getItemsRecursive())
            if (it instanceof Marker && ParteModelo.esParte(it.getMetaString("remarks", "")))
                partes.add(it);
        if (partes.isEmpty()) {
            aviso(mv, "No hay partes en el mapa");
            return;
        }
        final String[] nombres = new String[partes.size()];
        for (int i = 0; i < nombres.length; i++) {
            final MapItem it = partes.get(i);
            nombres[i] = it.getMetaString("callsign", it.getTitle()) + " · "
                    + ParteModelo.ESTADOS[ParteModelo.estado(it.getMetaString("remarks", ""),
                            ParteModelo.ESTADOS)];
        }
        new AlertDialog.Builder(mv.getContext()).setTitle("Elegir parte")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        despues.con(partes.get(i), nombres[i]);
                    }
                }).setNegativeButton("Cancelar", null).show();
    }

    /** A stamped copy of every photo attached to the chosen report. */
    public static void sellarFotos(final MapView mv) {
        elegir(mv, new Elegido() {
            @Override
            public void con(MapItem it, String nombre) {
                sellar(mv, (Marker) it);
            }
        });
    }

    private static void sellar(final MapView mv, final Marker m) {
        final File[] todos = new File(AttachmentManager.getFolderPath(m.getUID())).listFiles();
        final List<File> fotos = new ArrayList<>();
        if (todos != null)
            for (File f : todos)
                if (SelloFoto.esFoto(f) && !SelloFoto.destino(f).exists())
                    fotos.add(f);
        if (fotos.isEmpty()) {
            aviso(mv, "No hay fotos sin sellar en este parte");
            return;
        }
        final GeoPoint p = m.getPoint();
        final String titulo = m.getMetaString("callsign", "PARTE");
        final String donde = String.format(Locale.US, "Parte en %s · %.5f %.5f",
                Utm.mgrs(p.getLatitude(), p.getLongitude(), 5), p.getLatitude(), p.getLongitude());
        new Thread(new Runnable() {
            @Override
            public void run() {
                int hechas = 0;
                for (File f : fotos) {
                    try {
                        SelloFoto.sellar(f, new String[] {titulo, donde, "Foto "
                                + new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
                                        .format(new Date(SelloFoto.cuando(f)))});
                        hechas++;
                    } catch (IOException | OutOfMemoryError e) {
                        Log.w("EmergenciasES", "no se pudo sellar " + f.getName() + ": " + e);
                    }
                }
                final String t = "Fotos selladas: " + hechas + " de " + fotos.size()
                        + ". Están en los adjuntos del parte";
                mv.post(new Runnable() {
                    @Override
                    public void run() {
                        aviso(mv, t);
                    }
                });
            }
        }).start();
    }

    private interface Elegido {
        void con(MapItem it, String nombre);
    }

    /** The sector of the grid under the crosshair, and how the whole search stands. */
    public static void sectorEnLaCruz(final MapView mv) {
        final GeoPoint p = mv.getCenterPoint().get();
        final int[] cuenta = new int[ParteModelo.ESTADOS_SECTOR.length];
        DrawingShape aqui = null;
        for (MapItem it : mv.getRootGroup().getItemsRecursive()) {
            if (!(it instanceof DrawingShape))
                continue;
            final String r = it.getMetaString("remarks", "");
            if (!r.startsWith(PREFIJO_SECTOR))
                continue;
            cuenta[ParteModelo.estado(r, ParteModelo.ESTADOS_SECTOR)]++;
            final GeoPoint[] v = ((DrawingShape) it).getPoints();
            final double[] la = new double[v.length], lo = new double[v.length];
            for (int i = 0; i < v.length; i++) {
                la[i] = v[i].getLatitude();
                lo[i] = v[i].getLongitude();
            }
            if (ParteModelo.dentro(p.getLatitude(), p.getLongitude(), la, lo))
                aqui = (DrawingShape) it;
        }
        final String resumen = String.format(Locale.US, "Pend. %d · en curso %d · revis. %d",
                cuenta[0], cuenta[1], cuenta[2]);
        if (aqui == null) {
            aviso(mv, cuenta[0] + cuenta[1] + cuenta[2] == 0
                    ? "No hay sectores: cree antes una cuadrícula"
                    : "Fuera de sector. " + resumen);
            return;
        }
        editar(mv, aqui, aqui.getTitle() + "\n" + resumen, ParteModelo.ESTADOS_SECTOR,
                ParteModelo.COLORES_SECTOR, "Equipo asignado");
    }

    private static void editar(final MapView mv, final MapItem it, String titulo,
            final String[] estados, final int[] colores, String pistaEquipo) {
        final Context c = mv.getContext();
        final LinearLayout l = caja(c);
        final int actual = ParteModelo.estado(it.getMetaString("remarks", ""), estados);
        final RadioGroup grupo = opciones(c, l, estados, actual);
        final EditText equipo = Insarag.campo(l, c, pistaEquipo, InputType.TYPE_CLASS_TEXT);
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle(titulo).setView(scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar y enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final int nuevo = elegido(grupo);
                        final String eq = equipo.getText().toString().trim();
                        if (nuevo == actual && eq.isEmpty())
                            return;
                        final String historia = hora() + " " + mv.getDeviceCallsign() + ": "
                                + estados[nuevo].toLowerCase(Locale.ROOT)
                                + (eq.isEmpty() ? "" : ", " + eq);
                        it.setMetaString("remarks", ParteModelo.cambiar(
                                it.getMetaString("remarks", ""), estados[nuevo], historia));
                        if (it instanceof Marker)
                            ((Marker) it).setColor(colores[nuevo]);
                        else if (it instanceof DrawingShape)
                            ((DrawingShape) it).setStrokeColor(colores[nuevo]);
                        guardar(mv, it);
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    private static void guardar(MapView mv, MapItem it) {
        it.persist(mv.getMapEventDispatcher(), null, Parte.class);
        Compartir.aTodos(it);
    }

    private static String hora() {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date());
    }

    static LinearLayout caja(Context c) {
        final LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        final int pad = (int) (12 * c.getResources().getDisplayMetrics().density);
        l.setPadding(pad, pad / 2, pad, 0);
        return l;
    }

    static RadioGroup opciones(Context c, LinearLayout l, String[] textos, int marcada) {
        final RadioGroup g = new RadioGroup(c);
        for (int i = 0; i < textos.length; i++) {
            final RadioButton rb = new RadioButton(c);
            rb.setId(View.generateViewId());
            rb.setText(textos[i]);
            g.addView(rb);
            if (i == marcada)
                g.check(rb.getId());
        }
        l.addView(g);
        return g;
    }

    static int elegido(RadioGroup g) {
        return Math.max(0, g.indexOfChild(g.findViewById(g.getCheckedRadioButtonId())));
    }

    static ScrollView scroll(Context c, LinearLayout l) {
        final ScrollView sv = new ScrollView(c);
        sv.addView(l);
        return sv;
    }

    private static void aviso(MapView mv, String t) {
        Toast.makeText(mv.getContext(), t, Toast.LENGTH_LONG).show();
    }
}
