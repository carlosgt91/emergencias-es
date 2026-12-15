package com.carlosgt.atak.emergencias.datos;

/** Small-area geodesy on a sphere: enough for sectors, perimeters and fire areas. */
public final class Geo {

    public static final double R = 6371008.8;

    private Geo() {
    }

    /** Great-circle distance in metres. */
    public static double distancia(double lat1, double lon1, double lat2, double lon2) {
        final double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        final double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        final double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** The point dNorte metres north and dEste metres east of (lat, lon). */
    public static double[] desplazar(double lat, double lon, double dNorte, double dEste) {
        final double nLat = lat + Math.toDegrees(dNorte / R);
        final double nLon = lon + Math.toDegrees(dEste / (R * Math.cos(Math.toRadians(lat))));
        return new double[] {
                nLat, nLon
        };
    }

    /** Polygon area in m², shoelace on a local projection centred on the polygon. */
    public static double areaM2(double[] lat, double[] lon) {
        final int n = lat.length;
        if (n < 3)
            return 0;
        double lat0 = 0, lon0 = 0;
        for (int i = 0; i < n; i++) {
            lat0 += lat[i];
            lon0 += lon[i];
        }
        lat0 /= n;
        lon0 /= n;
        final double kx = Math.toRadians(1) * R * Math.cos(Math.toRadians(lat0));
        final double ky = Math.toRadians(1) * R;
        double s = 0;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            final double xi = (lon[i] - lon0) * kx, yi = (lat[i] - lat0) * ky;
            final double xj = (lon[j] - lon0) * kx, yj = (lat[j] - lat0) * ky;
            s += xj * yi - xi * yj;
        }
        return Math.abs(s) / 2;
    }

    /**
     * Fewer vertices, none of the original further than {@code tol} metres from the new
     * outline (Douglas-Peucker). Returns {lat, lon}; the same arrays when nothing is gained.
     * {@code cerrado}: a ring without its first point repeated; it never drops below 3.
     */
    public static double[][] simplificar(double[] lat, double[] lon, double tol, boolean cerrado) {
        final int n = lat.length;
        final double[][] igual = {lat, lon};
        if (n <= (cerrado ? 3 : 2))
            return igual;
        final double ky = Math.toRadians(1) * R, kx = ky * Math.cos(Math.toRadians(lat[0]));
        final int m = cerrado ? n + 1 : n; // the closing side counts too
        final double[] x = new double[m], y = new double[m];
        for (int i = 0; i < m; i++) {
            x[i] = (lon[i % n] - lon[0]) * kx;
            y[i] = (lat[i % n] - lat[0]) * ky;
        }
        final boolean[] queda = new boolean[m];
        queda[0] = queda[m - 1] = true;
        final java.util.ArrayDeque<int[]> tramos = new java.util.ArrayDeque<>();
        tramos.push(new int[] {0, m - 1});
        while (!tramos.isEmpty()) {
            final int[] t = tramos.pop();
            final double dx = x[t[1]] - x[t[0]], dy = y[t[1]] - y[t[0]], l2 = dx * dx + dy * dy;
            double peor = tol * tol;
            int k = -1;
            for (int i = t[0] + 1; i < t[1]; i++) {
                final double px = x[i] - x[t[0]], py = y[i] - y[t[0]];
                final double u = l2 == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / l2));
                final double ex = px - u * dx, ey = py - u * dy, d2 = ex * ex + ey * ey;
                if (d2 > peor) {
                    peor = d2;
                    k = i;
                }
            }
            if (k > 0) {
                queda[k] = true;
                tramos.push(new int[] {t[0], k});
                tramos.push(new int[] {k, t[1]});
            }
        }
        int c = 0;
        for (int i = 0; i < n; i++)
            if (queda[i])
                c++;
        if (c == n || c < (cerrado ? 3 : 2))
            return igual;
        final double[][] out = new double[2][c];
        for (int i = 0, j = 0; i < n; i++)
            if (queda[i]) {
                out[0][j] = lat[i];
                out[1][j++] = lon[i];
            }
        return out;
    }

    /** Length of the closed ring in metres. */
    public static double perimetro(double[] lat, double[] lon) {
        double s = 0;
        for (int i = 0, j = lat.length - 1; i < lat.length; j = i++)
            s += distancia(lat[j], lon[j], lat[i], lon[i]);
        return s;
    }
}
