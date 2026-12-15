package com.carlosgt.atak.emergencias.mapa;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Base64;

import com.atakmap.android.maps.DefaultMapGroup;
import com.atakmap.android.maps.MapGroup;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.maps.Polyline;
import com.atakmap.android.maps.Shape;
import com.atakmap.coremap.maps.assets.Icon;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.map.layer.feature.Feature;
import com.carlosgt.atak.emergencias.datos.Rasgo;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws {@link Rasgo}s into one map group per layer, under a root group "Emergencias ES"
 * that the Overlay Manager shows. Everything here runs on the main thread.
 *
 * <p>These items are reference data from public services: never sent as CoT, never
 * archived, not editable. What the operator creates (INSARAG marks, sectors,
 * perimeters) goes through ATAK's own user groups instead, so it is shared normally.
 */
public final class Pintor {

    public static final String META = "emergencias_es";
    public static final String META_DETALLE = "emergencias_detalle";

    private final MapView mapView;
    private final MapGroup raiz;
    private final Map<String, MapGroup> grupos = new HashMap<>();
    private final Map<Integer, String> iconos = new HashMap<>();
    /** Latest paint request per layer: a newer one (or emptying the layer) cancels batches still queued. */
    private final Map<String, Integer> turnos = new HashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** Main-thread time one batch may take; the rest goes to the next message. */
    private static final long LOTE_MS = 8;
    /** The root group in ATAK's Overlay Manager, with a visibility box per layer. */
    private com.atakmap.android.overlay.DefaultMapGroupOverlay overlay;

    public Pintor(MapView mapView) {
        this(mapView, null);
    }

    /** @param icono icon of the plugin for the Overlay Manager (android.resource URI), or null */
    public Pintor(MapView mapView, String icono) {
        this.mapView = mapView;
        MapGroup g = mapView.getRootGroup().findMapGroup("Emergencias ES");
        if (g == null) {
            g = new DefaultMapGroup("Emergencias ES");
            g.setMetaBoolean("addToObjList", true);
            mapView.getRootGroup().addGroup(g);
        }
        raiz = g;
        // Without this the layers are drawn but missing from the Overlay Manager, so the
        // operator cannot hide one from ATAK's own list (seen 13-11).
        overlay = icono == null ? new com.atakmap.android.overlay.DefaultMapGroupOverlay(mapView, raiz)
                : new com.atakmap.android.overlay.DefaultMapGroupOverlay(mapView, raiz, icono);
        mapView.getMapOverlayManager().addOtherOverlay(overlay);
    }

    /** Shows or hides a layer (the Overlay Manager box follows). */
    public void visible(String nombre, boolean v) {
        grupo(nombre).setVisible(v);
    }

    public MapGroup grupo(String nombre) {
        MapGroup g = grupos.get(nombre);
        if (g == null) {
            g = raiz.findMapGroup(nombre);
            if (g == null) {
                g = new DefaultMapGroup(nombre);
                g.setMetaBoolean("addToObjList", true);
                raiz.addGroup(g);
            }
            grupos.put(nombre, g);
        }
        return g;
    }

    /**
     * Replaces the whole content of a layer. Items are added in batches of at most
     * {@link #LOTE_MS} ms each, so a big layer (a Copernicus product has thousands of
     * polygons) no longer blocks the main thread for seconds: that was the ANR at start
     * with Copernicus downloaded (18-11).
     */
    public void pintar(final String nombre, List<Rasgo> rasgos) {
        final MapGroup g = grupo(nombre);
        final int turno = nuevoTurno(nombre);
        g.clearItems();
        final List<Rasgo> lista = new ArrayList<>(rasgos);
        ui.post(new Runnable() {
            private int i;

            @Override
            public void run() {
                final Integer actual = turnos.get(nombre);
                if (actual == null || actual != turno)
                    return; // replaced, emptied or removed meanwhile
                final long fin = SystemClock.uptimeMillis() + LOTE_MS;
                while (i < lista.size()) {
                    g.addItem(item(lista.get(i++)));
                    if (SystemClock.uptimeMillis() >= fin)
                        break;
                }
                if (i < lista.size())
                    ui.post(this);
            }
        });
    }

    private int nuevoTurno(String nombre) {
        final Integer t = turnos.get(nombre);
        final int n = t == null ? 1 : t + 1;
        turnos.put(nombre, n);
        return n;
    }

    public void vaciar(String nombre) {
        nuevoTurno(nombre);
        grupo(nombre).clearItems();
    }

    public void quitarGrupo(String nombre) {
        turnos.remove(nombre);
        final MapGroup g = grupos.remove(nombre);
        if (g != null) {
            g.clearItems();
            raiz.removeGroup(g);
        }
    }

    /** Removes everything this plugin drew (plugin unloading). */
    public void quitarTodo() {
        turnos.clear();
        ui.removeCallbacksAndMessages(null);
        if (overlay != null) {
            mapView.getMapOverlayManager().removeOverlay(overlay);
            overlay = null;
        }
        raiz.clearItems();
        raiz.clearGroups();
        grupos.clear();
        mapView.getRootGroup().removeGroup(raiz);
    }

    MapItem item(Rasgo r) {
        final MapItem it;
        if (r.poligono) {
            final GeoPoint[] pts = new GeoPoint[r.lat.length];
            for (int i = 0; i < pts.length; i++)
                pts[i] = new GeoPoint(r.lat[i], r.lon[i]);
            final Polyline pl = new Polyline("emergencias-" + r.id);
            pl.setPoints(pts);
            int estilo = pl.getStyle() | Shape.STYLE_STROKE_MASK;
            if (!r.linea)
                estilo |= Polyline.STYLE_CLOSED_MASK;
            if (r.relleno)
                estilo |= Shape.STYLE_FILLED_MASK;
            pl.setStyle(estilo);
            pl.setStrokeColor(r.color);
            pl.setFillColor(r.relleno ? (r.color & 0x00FFFFFF) | 0x40000000 : 0);
            pl.setStrokeWeight(r.linea ? 3.0 : 2.0);
            pl.setAltitudeMode(Feature.AltitudeMode.ClampToGround);
            pl.setTitle(r.titulo);
            it = pl;
        } else {
            final Marker m = new Marker(new GeoPoint(r.lat[0], r.lon[0]), "emergencias-" + r.id);
            m.setType("emergencias-punto");
            m.setTitle(r.titulo);
            m.setIcon(new Icon.Builder().setImageUri(0, icono(r.color)).setSize(24, 24).build());
            m.setShowLabel(false);
            it = m;
        }
        it.setClickable(true);
        it.setMetaBoolean(META, true);
        it.setMetaString(META_DETALLE, r.detalle);
        it.setMetaString("remarks", r.detalle);
        it.setMetaBoolean("archive", false);
        it.setMetaBoolean("nevercot", true);
        it.setMetaBoolean("editable", false);
        it.setMetaBoolean("movable", false);
        it.setMetaBoolean("removable", false);
        // no radial menu (it offers delete): a tap opens our detail dialog instead
        it.setMetaBoolean("ignoreMenu", true);
        return it;
    }

    /** A filled circle with a white rim, as a base64 PNG, one per colour. */
    private String icono(int color) {
        String u = iconos.get(color);
        if (u != null)
            return u;
        final Bitmap b = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(b);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawCircle(16, 16, 15, p);
        p.setColor(color | 0xFF000000);
        c.drawCircle(16, 16, 12, p);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        u = "base64://" + Base64.encodeToString(out.toByteArray(),
                Base64.NO_WRAP | Base64.URL_SAFE);
        iconos.put(color, u);
        return u;
    }
}
