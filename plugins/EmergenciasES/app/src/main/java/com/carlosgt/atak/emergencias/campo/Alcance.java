package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.cot.event.CotDetail;
import com.atakmap.coremap.cot.event.CotEvent;
import com.atakmap.coremap.cot.event.CotPoint;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.coremap.maps.time.CoordinatedTime;

import java.util.Locale;

/** Tres anillos en la cruz, solo en este terminal: para planear dónde poner el dron o el puesto. */
public final class Alcance {

    private static final int[] COLORES = {0xFFFFD000, 0xFFFF8C00, 0xFFFF0000};

    private Alcance() {
    }

    public static void elegir(final MapView mv) {
        final Context c = mv.getContext();
        final LinearLayout l = Parte.caja(c);
        final RadioGroup camara = Parte.opciones(c, l, AlcanceModelo.CAMARAS, 0);
        final TextView que = new TextView(c);
        que.setText("Qué se busca");
        l.addView(que);
        final RadioGroup objetivo = Parte.opciones(c, l, AlcanceModelo.OBJETIVOS, 0);
        final TextView pie = new TextView(c);
        pie.setText("Distancia máxima por píxeles, con buen tiempo. En la práctica, menos.");
        pie.setAlpha(0.7f);
        l.addView(pie);
        new AlertDialog.Builder(c).setTitle("Alcance de la cámara")
                .setView(Parte.scroll(c, l))
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Dibujar en la cruz", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        dibujar(mv, Parte.elegido(camara), Parte.elegido(objetivo));
                    }
                }).show();
    }

    private static void dibujar(MapView mv, int camara, int objetivo) {
        final GeoPoint p = mv.getCenterPoint().get();
        final double[] m = AlcanceModelo.metros(camara, objetivo);
        final StringBuilder resumen = new StringBuilder();
        for (int i = 0; i < m.length; i++) {
            final String nombre = String.format(Locale.US, "%s %.0f m",
                    AlcanceModelo.TAREAS[i], m[i]);
            resumen.append(i == 0 ? "" : " · ").append(nombre);
            CotMapComponent.getInternalDispatcher().dispatch(circulo(i, p, m[i], nombre,
                    COLORES[i]));
        }
        Toast.makeText(mv.getContext(), resumen, Toast.LENGTH_LONG).show();
    }

    /** Mismo identificador cada vez: los anillos nuevos sustituyen a los anteriores. */
    private static CotEvent circulo(int i, GeoPoint centro, double radio, String nombre,
            int color) {
        final CotEvent e = new CotEvent();
        final CoordinatedTime ahora = new CoordinatedTime();
        e.setUID("emergencias-alcance-camara-" + i);
        e.setType("u-d-c-c");
        e.setHow("h-e");
        e.setTime(ahora);
        e.setStart(ahora);
        e.setStale(ahora.addDays(1));
        e.setPoint(new CotPoint(centro.getLatitude(), centro.getLongitude(), CotPoint.UNKNOWN,
                CotPoint.UNKNOWN, CotPoint.UNKNOWN));
        final CotDetail detalle = new CotDetail("detail");
        final CotDetail forma = new CotDetail("shape");
        final CotDetail elipse = new CotDetail("ellipse");
        elipse.setAttribute("major", String.valueOf(radio));
        elipse.setAttribute("minor", String.valueOf(radio));
        elipse.setAttribute("angle", "360");
        forma.addChild(elipse);
        detalle.addChild(forma);
        detalle.addChild(valor("strokeColor", String.valueOf(color)));
        detalle.addChild(valor("strokeWeight", "3.0"));
        detalle.addChild(valor("fillColor", "0"));
        final CotDetail contacto = new CotDetail("contact");
        contacto.setAttribute("callsign", nombre);
        detalle.addChild(contacto);
        e.setDetail(detalle);
        return e;
    }

    private static CotDetail valor(String nombre, String v) {
        final CotDetail d = new CotDetail(nombre);
        d.setAttribute("value", v);
        return d;
    }
}
