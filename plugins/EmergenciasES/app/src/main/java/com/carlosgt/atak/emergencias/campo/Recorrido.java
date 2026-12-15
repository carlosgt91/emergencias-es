package com.carlosgt.atak.emergencias.campo;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;

import com.atakmap.android.drawing.mapItems.DrawingShape;
import com.atakmap.android.maps.MapGroup;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.maps.Polyline;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.map.layer.feature.Feature;
import com.carlosgt.atak.emergencias.datos.Geo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Walks or drives a fire (or flood) edge and turns the track into a closed perimeter
 * with its area. Lives for the plugin's life, not inside a Tool: switching tools,
 * closing the pane or changing the base map does not stop it.
 */
public final class Recorrido {

    static final long CADA_MS = 3000;
    static final double MIN_METROS = 10;

    private final MapView mapView;
    private final MapGroup grupo;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<double[]> puntos = new ArrayList<>();
    private Polyline traza;
    private boolean activo;
    private long inicioMs;
    private Runnable alCambiar;

    public Recorrido(MapView mapView, MapGroup grupo) {
        this.mapView = mapView;
        this.grupo = grupo;
    }

    public void alCambiar(Runnable r) {
        alCambiar = r;
    }

    public boolean activo() {
        return activo;
    }

    public int puntos() {
        return puntos.size();
    }

    public double metros() {
        double s = 0;
        for (int i = 1; i < puntos.size(); i++)
            s += Geo.distancia(puntos.get(i - 1)[0], puntos.get(i - 1)[1], puntos.get(i)[0],
                    puntos.get(i)[1]);
        return s;
    }

    private final Runnable paso = new Runnable() {
        @Override
        public void run() {
            if (!activo)
                return;
            muestrear();
            h.postDelayed(this, CADA_MS);
        }
    };

    /** False when there is no own position yet (no GPS fix). */
    public boolean empezar() {
        if (activo)
            return true;
        if (posicion() == null)
            return false;
        puntos.clear();
        activo = true;
        inicioMs = System.currentTimeMillis();
        traza = new Polyline("emergencias-recorrido");
        traza.setStrokeColor(Color.RED);
        traza.setStrokeWeight(4.0);
        traza.setAltitudeMode(Feature.AltitudeMode.ClampToGround);
        traza.setTitle("Recorrido en curso");
        traza.setMetaBoolean("nevercot", true);
        traza.setMetaBoolean("archive", false);
        grupo.addItem(traza);
        h.post(paso);
        return true;
    }

    private GeoPoint posicion() {
        final Marker self = mapView.getSelfMarker();
        if (self == null || self.getGroup() == null)
            return null;
        final GeoPoint p = self.getPoint();
        if (p == null || !p.isValid() || (p.getLatitude() == 0 && p.getLongitude() == 0))
            return null;
        return p;
    }

    private void muestrear() {
        final GeoPoint p = posicion();
        if (p == null)
            return;
        if (!puntos.isEmpty()) {
            final double[] u = puntos.get(puntos.size() - 1);
            if (Geo.distancia(u[0], u[1], p.getLatitude(), p.getLongitude()) < MIN_METROS)
                return;
        }
        puntos.add(new double[] {
                p.getLatitude(), p.getLongitude()
        });
        final GeoPoint[] g = new GeoPoint[puntos.size()];
        for (int i = 0; i < g.length; i++)
            g[i] = new GeoPoint(puntos.get(i)[0], puntos.get(i)[1]);
        traza.setPoints(g);
        if (alCambiar != null)
            alCambiar.run();
    }

    /**
     * Closes the track into a perimeter. Returns null (and keeps recording) when there
     * are fewer than 3 points.
     */
    public DrawingShape terminar(boolean compartir) {
        if (puntos.size() < 3)
            return null;
        final double[] la = new double[puntos.size()], lo = new double[puntos.size()];
        for (int i = 0; i < la.length; i++) {
            la[i] = puntos.get(i)[0];
            lo[i] = puntos.get(i)[1];
        }
        final double ha = Geo.areaM2(la, lo) / 10000;
        final double km = Geo.perimetro(la, lo) / 1000;
        final String hora = new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(inicioMs));
        final DrawingShape ds = Formas.poligono(mapView, la, lo,
                String.format(Locale.US, "Perímetro %s (%.1f ha)", hora, ha),
                String.format(Locale.US, "Perímetro recorrido desde %s.%nSuperficie: %.2f ha%n"
                        + "Perímetro: %.2f km%nPuntos: %d", hora, ha, km, la.length),
                Color.RED, true);
        if (compartir)
            Compartir.aTodos(ds);
        cancelar();
        return ds;
    }

    public void cancelar() {
        activo = false;
        h.removeCallbacks(paso);
        if (traza != null) {
            grupo.removeItem(traza);
            traza = null;
        }
        puntos.clear();
        if (alCambiar != null)
            alCambiar.run();
    }
}
