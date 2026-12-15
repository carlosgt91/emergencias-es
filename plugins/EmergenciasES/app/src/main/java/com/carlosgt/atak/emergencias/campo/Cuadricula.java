package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.drawing.mapItems.DrawingShape;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.datos.Utm;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A sector grid (GRG) centred on the map: rows A, B, C… from north, columns 1, 2, 3…
 * from west, each cell a shape named "Sector B3" that is shared and edited like any
 * drawing. Laid out in UTM so the cells are squares of the map sheet's grid; aligned,
 * their corners fall on MGRS lines (multiples of the side), the references a pilot or
 * another team reads off any map. Optionally saved as a KMZ for other systems.
 */
public final class Cuadricula {

    static final int MAX_CELDAS = 400;
    /** Longest stretch of work on the main thread while drawing the sectors. */
    private static final long LOTE_MS = 12;

    private Cuadricula() {
    }

    /** "A".."Z", then "AA".. */
    static String fila(int i) {
        final StringBuilder b = new StringBuilder();
        int n = i;
        do {
            b.insert(0, (char) ('A' + n % 26));
            n = n / 26 - 1;
        } while (n >= 0);
        return b.toString();
    }

    /** As {@link #celdas(double, double, int, int, double, boolean)}, centred, not snapped. */
    static double[][][][] celdas(double lat0, double lon0, int filas, int columnas, double lado) {
        return celdas(lat0, lon0, filas, columnas, lado, false);
    }

    /**
     * Corners of every cell: [fila][columna][vertex][lat|lon], north-west first,
     * clockwise, in the UTM zone of the centre. With {@code alinear} the north-west
     * corner is snapped to the MGRS lines (multiples of {@code lado}) nearest to where a
     * centred grid would start.
     */
    static double[][][][] celdas(double lat0, double lon0, int filas, int columnas, double lado,
            boolean alinear) {
        final Utm.Punto c = Utm.desde(lat0, lon0);
        double oeste = c.este - columnas * lado / 2, norte = c.northing + filas * lado / 2;
        if (alinear) {
            oeste = Math.round(oeste / lado) * lado;
            norte = Math.round(norte / lado) * lado;
        }
        final double[][][][] out = new double[filas][columnas][4][];
        for (int f = 0; f < filas; f++) {
            for (int k = 0; k < columnas; k++) {
                final double n = norte - f * lado, s = n - lado;
                final double o = oeste + k * lado, e = o + lado;
                out[f][k][0] = Utm.aGeo(c.zona, c.norte, o, n);
                out[f][k][1] = Utm.aGeo(c.zona, c.norte, e, n);
                out[f][k][2] = Utm.aGeo(c.zona, c.norte, e, s);
                out[f][k][3] = Utm.aGeo(c.zona, c.norte, o, s);
            }
        }
        return out;
    }

    /** MGRS of a cell's south-west corner at the precision its side needs. */
    static String referencia(double[][] celda, double lado) {
        final int dig = lado >= 1000 ? 2 : lado >= 100 ? 3 : 4;
        // nudge inside the cell so an aligned corner is not read as the neighbour's
        final double lat = celda[3][0] + (celda[0][0] - celda[3][0]) * 1e-4;
        final double lon = celda[3][1] + (celda[2][1] - celda[3][1]) * 1e-4;
        return Utm.mgrs(lat, lon, dig);
    }

    /** The grid as KML: one placemark per cell, outlined, named "B3". */
    static String kml(String titulo, double[][][][] cel, double lado) {
        final StringBuilder b = new StringBuilder();
        b.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><name>")
                .append(xml(titulo)).append("</name>")
                .append("<Style id=\"s\"><LineStyle><color>ffffff00</color><width>3</width>")
                .append("</LineStyle><PolyStyle><fill>0</fill></PolyStyle></Style>");
        for (int f = 0; f < cel.length; f++) {
            for (int k = 0; k < cel[f].length; k++) {
                final String id = fila(f) + (k + 1);
                b.append("<Placemark><name>").append(id).append("</name><description>")
                        .append(xml(String.format(Locale.US, "Sector %s · lado %.0f m · SO %s", id,
                                lado, referencia(cel[f][k], lado))))
                        .append("</description><styleUrl>#s</styleUrl><Polygon><outerBoundaryIs>")
                        .append("<LinearRing><coordinates>");
                for (int v = 0; v <= 4; v++) {
                    final double[] p = cel[f][k][v % 4];
                    b.append(String.format(Locale.US, "%.7f,%.7f,0 ", p[1], p[0]));
                }
                b.append("</coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>");
            }
        }
        return b.append("</Document></kml>\n").toString();
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static File guardarKmz(String titulo, double[][][][] cel, double lado) throws IOException {
        final String sello = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        final String base = (titulo.replaceAll("[^A-Za-z0-9_-]+", "_") + "-" + sello)
                .replaceAll("^_+", "");
        final File f = new File(Ajustes.carpeta("cuadriculas"), base + ".kmz");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            z.putNextEntry(new ZipEntry("doc.kml"));
            z.write(kml(titulo, cel, lado).getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        return f;
    }

    public static void abrir(final MapView mapView) {
        final Context c = mapView.getContext();
        final LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        final int pad = (int) (12 * c.getResources().getDisplayMetrics().density);
        l.setPadding(pad, pad / 2, pad, 0);
        final EditText filas = Insarag.campo(l, c, "Filas (A, B, C…)", InputType.TYPE_CLASS_NUMBER);
        filas.setText("4");
        final EditText cols = Insarag.campo(l, c, "Columnas (1, 2, 3…)", InputType.TYPE_CLASS_NUMBER);
        cols.setText("4");
        final EditText lado = Insarag.campo(l, c, "Lado de cada sector, en metros",
                InputType.TYPE_CLASS_NUMBER);
        lado.setText("500");
        final EditText nombre = Insarag.campo(l, c, "Nombre (opcional, p. ej. Zona Norte)",
                InputType.TYPE_CLASS_TEXT);
        final CheckBox alinear = new CheckBox(c);
        alinear.setText("Alinear con la cuadrícula MGRS");
        alinear.setChecked(true);
        l.addView(alinear);
        final CheckBox compartir = new CheckBox(c);
        compartir.setText("Enviar a todos al crearla");
        compartir.setChecked(true);
        l.addView(compartir);
        final CheckBox kmz = new CheckBox(c);
        kmz.setText("Guardar también como KMZ");
        kmz.setChecked(true);
        l.addView(kmz);
        final TextView nota = new TextView(c);
        nota.setText("Centrada en la cruz del mapa, sobre la cuadrícula UTM de la carta.");
        nota.setAlpha(0.7f);
        l.addView(nota);

        // scrollable: on a phone in landscape the check boxes fall below the buttons
        final android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(l);
        final AlertDialog dlg = new AlertDialog.Builder(c)
                .setTitle("Cuadrícula de sectores")
                .setView(sv)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final int nf = Insarag.numero(filas), nc = Insarag.numero(cols);
                        final int m = Insarag.numero(lado);
                        if (nf < 1 || nc < 1 || m < 10) {
                            Toast.makeText(c, "Filas, columnas y lado (≥ 10 m) son obligatorios",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (nf * nc > MAX_CELDAS) {
                            Toast.makeText(c, "Como mucho " + MAX_CELDAS + " sectores",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        crear(mapView, nf, nc, m, nombre.getText().toString().trim(),
                                alinear.isChecked(), compartir.isChecked(), kmz.isChecked());
                    }
                }).show();
        Insarag.ajustarAlTeclado(dlg);
    }

    static void crear(final MapView mapView, final int nf, final int nc, final double lado,
            String nombre, boolean alinear, final boolean compartir, boolean kmz) {
        final GeoPoint centro = mapView.getCenterPoint().get();
        final double[][][][] cel = celdas(centro.getLatitude(), centro.getLongitude(), nf, nc,
                lado, alinear);
        final String prefijo = nombre.isEmpty() ? "Sector " : nombre + " ";
        String m = (nf * nc) + " sectores creados";
        if (kmz) {
            try {
                final File f = guardarKmz(nombre.isEmpty() ? "Cuadricula" : nombre, cel, lado);
                m += ". KMZ: " + f.getAbsolutePath();
            } catch (IOException e) {
                m += ". No se pudo guardar el KMZ: " + e.getMessage();
            }
        }
        final String msg = m;
        // A few at a time: each one is saved and sent, and 400 in a row froze the screen.
        mapView.post(new Runnable() {
            private int i;

            @Override
            public void run() {
                final long fin = SystemClock.uptimeMillis() + LOTE_MS;
                while (i < nf * nc && SystemClock.uptimeMillis() < fin) {
                    sector(mapView, cel[i / nc][i % nc], prefijo, fila(i / nc) + (i % nc + 1),
                            nf, nc, lado, compartir);
                    i++;
                }
                if (i < nf * nc)
                    mapView.postDelayed(this, 1);
                else
                    Toast.makeText(mapView.getContext(), msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static void sector(MapView mapView, double[][] celda, String prefijo, String id,
            int nf, int nc, double lado, boolean compartir) {
        final double[] la = new double[4], lo = new double[4];
        for (int v = 0; v < 4; v++) {
            la[v] = celda[v][0];
            lo[v] = celda[v][1];
        }
        final DrawingShape ds = Formas.poligono(mapView, la, lo, prefijo + id,
                String.format(Locale.US, "Sector %s de %dx%d, lado %.0f m%nEsquina SO: %s",
                        id, nf, nc, lado, referencia(celda, lado)),
                Color.CYAN, false);
        if (compartir)
            Compartir.aTodos(ds);
    }
}
