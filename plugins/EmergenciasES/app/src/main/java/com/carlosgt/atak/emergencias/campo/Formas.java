package com.carlosgt.atak.emergencias.campo;

import com.atakmap.android.drawing.mapItems.DrawingShape;
import com.atakmap.android.maps.MapGroup;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.coremap.maps.coords.GeoPointMetaData;
import com.atakmap.map.layer.feature.Feature;

import java.util.UUID;

/**
 * Closed shapes created as if the operator had drawn them: they land in ATAK's own
 * "Drawing Objects", persist, can be edited, and are sent as normal CoT.
 */
public final class Formas {

    private Formas() {
    }

    public static DrawingShape poligono(MapView mapView, double[] lat, double[] lon, String titulo,
            String notas, int color, boolean relleno) {
        MapGroup dibujo = mapView.getRootGroup().findMapGroup("Drawing Objects");
        if (dibujo == null)
            dibujo = mapView.getRootGroup();
        final GeoPointMetaData[] pts = new GeoPointMetaData[lat.length];
        for (int i = 0; i < pts.length; i++)
            pts[i] = GeoPointMetaData.wrap(new GeoPoint(lat[i], lon[i]));
        final DrawingShape ds = new DrawingShape(mapView, dibujo, UUID.randomUUID().toString());
        ds.setPoints(pts);
        ds.setClosed(true);
        ds.setTitle(titulo);
        ds.setStrokeColor(color);
        ds.setFillColor(relleno ? (color & 0x00FFFFFF) | 0x40000000 : 0x00000000);
        ds.setStrokeWeight(3.0);
        ds.setAltitudeMode(Feature.AltitudeMode.ClampToGround);
        ds.setMetaString("remarks", notas);
        ds.setMetaBoolean("archive", true);
        ds.setMetaBoolean("editable", true);
        ds.setMetaString("entry", "user");
        dibujo.addItem(ds);
        ds.persist(mapView.getMapEventDispatcher(), null, Formas.class);
        return ds;
    }
}
