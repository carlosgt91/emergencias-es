package com.carlosgt.atak.emergencias.datos;

/**
 * One thing to draw: a point or a closed polygon (outer ring only), with what the
 * operator reads when tapping it. Plain Java, no ATAK types, so the parsers can be
 * tested on the JVM.
 */
public final class Rasgo {

    /** Unique on the map; {@link Fuente#leer} tells the parts of a layer apart. */
    public String id;
    public final boolean poligono;
    /** Open polyline (roads, rivers): drawn without closing or filling. */
    public boolean linea;
    /** False for outlines that must not hide what is under them (AOIs). */
    public boolean relleno = true;
    /** Set by a style to leave the feature out (e.g. "no visible damage"). */
    public boolean descartar;
    /** Vertices, WGS 84. One vertex for a point. */
    public double[] lat, lon;
    public String titulo = "";
    public String detalle = "";
    /** ISO 3166 alpha-2 when the source gives it (used to keep Spain only). */
    public String pais = "";
    /** ARGB. */
    public int color = 0xFFFF0000;
    /** When the thing was observed or issued, 0 if unknown. */
    public long tiempoMs;
    /** Severity the layer filters on: earthquake magnitude, warning level (1-3). NaN if none. */
    public double valor = Double.NaN;

    private Rasgo(String id, boolean poligono, double[] lat, double[] lon) {
        this.id = id;
        this.poligono = poligono;
        this.lat = lat;
        this.lon = lon;
    }

    public static Rasgo punto(String id, double lat, double lon) {
        return new Rasgo(id, false, new double[] {
                lat
        }, new double[] {
                lon
        });
    }

    public static Rasgo poligono(String id, double[] lat, double[] lon) {
        if (lat.length != lon.length || lat.length < 3)
            throw new IllegalArgumentException("polígono con menos de 3 vértices");
        return new Rasgo(id, true, lat, lon);
    }

    public static Rasgo linea(String id, double[] lat, double[] lon) {
        if (lat.length != lon.length || lat.length < 2)
            throw new IllegalArgumentException("línea con menos de 2 vértices");
        final Rasgo r = new Rasgo(id, true, lat, lon);
        r.linea = true;
        r.relleno = false;
        return r;
    }

    /** Drops the vertices that move the outline less than tol metres. */
    public void simplificar(double tol) {
        if (!poligono)
            return;
        final double[][] s = Geo.simplificar(lat, lon, tol, !linea);
        lat = s[0];
        lon = s[1];
    }

    public double latCentro() {
        double s = 0;
        for (double v : lat)
            s += v;
        return s / lat.length;
    }

    public double lonCentro() {
        double s = 0;
        for (double v : lon)
            s += v;
        return s / lon.length;
    }

    /** Area in hectares (local equirectangular projection; fine below ~100 km). */
    public double hectareas() {
        return Geo.areaM2(lat, lon) / 10000.0;
    }
}
