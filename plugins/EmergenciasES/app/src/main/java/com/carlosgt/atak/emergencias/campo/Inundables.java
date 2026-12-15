package com.carlosgt.atak.emergencias.campo;

import android.graphics.PointF;
import android.util.Log;

import com.atakmap.android.importfiles.task.ImportFileTask;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.maps.coords.GeoPointMetaData;
import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.net.Red;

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
 * Flood-hazard zones (SNCZI, MITECO) for the area on screen, through the IDEE INSPIRE
 * WMS, saved as a KMZ ground overlay and imported into ATAK, so it stays available
 * offline and can be sent like any other overlay.
 *
 * <p>Use: free, citing the Ministerio para la Transición Ecológica y el Reto Demográfico
 * (the service's own AccessConstraints).
 */
public final class Inundables {

    static final String WMS = "https://servicios.idee.es/wms-inspire/riesgos-naturales/inundaciones";

    /** One return period, as the WMS names it. */
    public enum Periodo {
        T10("NZ.Flood.FluvialT10", "Fluvial T=10 años (alta probabilidad)"),
        T100("NZ.Flood.FluvialT100", "Fluvial T=100 años (media)"),
        T500("NZ.Flood.FluvialT500", "Fluvial T=500 años (baja)"),
        MARINA_T100("NZ.Flood.MarinaT100", "Marina T=100 años"),
        MARINA_T500("NZ.Flood.MarinaT500", "Marina T=500 años");

        public final String capa, titulo;

        Periodo(String capa, String titulo) {
            this.capa = capa;
            this.titulo = titulo;
        }
    }

    /** Largest side of the requested image: about 2 m/px for a 4 km wide view. */
    static final int PIXELES = 2048;

    private Inundables() {
    }

    /** Builds the GetMap URL for a lat/lon box (WMS 1.3.0, EPSG:4326 = lat,lon order). */
    static String url(Periodo p, double sur, double oeste, double norte, double este,
            int ancho, int alto) {
        return String.format(Locale.US, "%s?SERVICE=WMS&VERSION=1.3.0&REQUEST=GetMap"
                + "&LAYERS=%s&STYLES=&CRS=EPSG:4326&BBOX=%.6f,%.6f,%.6f,%.6f"
                + "&WIDTH=%d&HEIGHT=%d&FORMAT=image/png&TRANSPARENT=TRUE",
                WMS, p.capa, sur, oeste, norte, este, ancho, alto);
    }

    /** Image size keeping the box's ground aspect ratio. */
    static int[] tamano(double sur, double oeste, double norte, double este) {
        final double alto = norte - sur;
        final double ancho = (este - oeste) * Math.cos(Math.toRadians((norte + sur) / 2));
        if (ancho >= alto)
            return new int[] {
                    PIXELES, Math.max(64, (int) Math.round(PIXELES * alto / ancho))
            };
        return new int[] {
                Math.max(64, (int) Math.round(PIXELES * ancho / alto)), PIXELES
        };
    }

    static String kml(String nombre, double sur, double oeste, double norte, double este) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<kml xmlns=\"http://www.opengis.net/kml/2.2\"><GroundOverlay>"
                + "<name>" + nombre + "</name>"
                + "<description>Zonas inundables (SNCZI). Fuente: Ministerio para la Transición "
                + "Ecológica y el Reto Demográfico, servicio INSPIRE de IDEE.</description>"
                + "<color>b3ffffff</color>"
                + "<Icon><href>inundables.png</href></Icon>"
                + String.format(Locale.US, "<LatLonBox><north>%.6f</north><south>%.6f</south>"
                        + "<east>%.6f</east><west>%.6f</west></LatLonBox>", norte, sur, este, oeste)
                + "</GroundOverlay></kml>\n";
    }

    /**
     * South, west, north, east of what the screen shows. UI thread. getMinLatitude() and
     * friends are the projection's limits (the whole globe), not the view's.
     */
    public static double[] vista(MapView mapView) throws IOException {
        final int w = mapView.getWidth(), h = mapView.getHeight();
        final PointF[] esquinas = {
                new PointF(0, 0), new PointF(w, 0), new PointF(w, h), new PointF(0, h)
        };
        double sur = 90, norte = -90, oeste = 180, este = -180;
        for (PointF e : esquinas) {
            final GeoPointMetaData g = mapView.inverse(e.x, e.y,
                    MapView.InverseMode.RayCast);
            if (g == null || g.get() == null || !g.get().isValid())
                throw new IOException("se ve el horizonte: pon el mapa en vertical y acerca más");
            sur = Math.min(sur, g.get().getLatitude());
            norte = Math.max(norte, g.get().getLatitude());
            oeste = Math.min(oeste, g.get().getLongitude());
            este = Math.max(este, g.get().getLongitude());
        }
        if (norte - sur > 1.5 || este - oeste > 2)
            throw new IOException("acerca más el mapa (como mucho unos 150 km de lado)");
        return new double[] {
                sur, oeste, norte, este
        };
    }

    /**
     * Downloads the box given by {@link #vista} and imports it. Worker thread only (the
     * import itself is an AsyncTask ATAK runs). Returns the KMZ written.
     */
    public static File descargar(final MapView mapView, Periodo p, double[] caja)
            throws IOException {
        final double sur = caja[0], oeste = caja[1], norte = caja[2], este = caja[3];
        final int[] t = tamano(sur, oeste, norte, este);
        final byte[] png = Red.get(url(p, sur, oeste, norte, este, t[0], t[1]), 32 * 1024 * 1024);
        if (png.length < 8 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G')
            throw new IOException("el servicio no devolvió una imagen");
        final String sello = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        final String nombre = "Inundables " + p.name() + " " + sello;
        final File kmz = new File(Ajustes.carpeta("inundables"), "inundables-" + p.name() + "-"
                + sello + ".kmz");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(kmz))) {
            z.putNextEntry(new ZipEntry("doc.kml"));
            z.write(kml(nombre, sur, oeste, norte, este).getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("inundables.png"));
            z.write(png);
            z.closeEntry();
        }
        mapView.post(new Runnable() {
            @Override
            public void run() {
                try {
                    final ImportFileTask task = new ImportFileTask(mapView.getContext(), null);
                    task.addFlag(ImportFileTask.FlagValidateExt | ImportFileTask.FlagCopyFile);
                    task.execute(kmz.getAbsolutePath());
                } catch (RuntimeException e) {
                    Log.w("EmergenciasES", "import inundables: " + e);
                }
            }
        });
        return kmz;
    }
}
