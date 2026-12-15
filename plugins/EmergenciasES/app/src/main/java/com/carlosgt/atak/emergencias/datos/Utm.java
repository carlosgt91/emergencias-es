package com.carlosgt.atak.emergencias.datos;

import java.util.Locale;

/**
 * UTM and MGRS on WGS 84 (Krüger series, sub-millimetre within a zone). Own code rather
 * than ATAK internals: it is testable on the JVM and does not move with obfuscation.
 * Used to lay sector grids on the MGRS lines a map sheet, a helicopter and every other
 * team use.
 */
public final class Utm {

    private static final double A = 6378137.0, F = 1 / 298.257223563, K0 = 0.9996;
    private static final double N = F / (2 - F);
    private static final double AA = A / (1 + N) * (1 + N * N / 4 + N * N * N * N / 64);
    private static final double[] ALFA = {
            N / 2 - 2 * N * N / 3 + 5 * N * N * N / 16,
            13 * N * N / 48 - 3 * N * N * N / 5,
            61 * N * N * N / 240
    };
    private static final double[] BETA = {
            N / 2 - 2 * N * N / 3 + 37 * N * N * N / 96,
            N * N / 48 + N * N * N / 15,
            17 * N * N * N / 480
    };
    private static final double[] DELTA = {
            2 * N - 2 * N * N / 3 - 2 * N * N * N,
            7 * N * N / 3 - 8 * N * N * N / 5,
            56 * N * N * N / 15
    };

    /** Zone, hemisphere and coordinates of a point. */
    public static final class Punto {
        public final int zona;
        public final boolean norte;
        public final double este, northing;

        Punto(int zona, boolean norte, double este, double northing) {
            this.zona = zona;
            this.norte = norte;
            this.este = este;
            this.northing = northing;
        }
    }

    private Utm() {
    }

    /** The standard zone for a point (with the Norway and Svalbard exceptions). */
    public static int zona(double lat, double lon) {
        int z = (int) Math.floor((lon + 180) / 6) + 1;
        if (z > 60)
            z = 60;
        if (lat >= 56 && lat < 64 && lon >= 3 && lon < 12)
            z = 32;
        if (lat >= 72 && lat < 84) {
            if (lon >= 0 && lon < 9)
                z = 31;
            else if (lon >= 9 && lon < 21)
                z = 33;
            else if (lon >= 21 && lon < 33)
                z = 35;
            else if (lon >= 33 && lon < 42)
                z = 37;
        }
        return z;
    }

    public static Punto desde(double lat, double lon) {
        return desde(lat, lon, zona(lat, lon));
    }

    /** In a given zone (a grid keeps its centre's zone even across a boundary). */
    public static Punto desde(double lat, double lon, int zona) {
        final double lon0 = Math.toRadians((zona - 1) * 6 - 180 + 3);
        final double fi = Math.toRadians(lat), l = Math.toRadians(lon) - lon0;
        final double e = 2 * Math.sqrt(N) / (1 + N);
        final double t = Math.sinh(atanh(Math.sin(fi)) - e * atanh(e * Math.sin(fi)));
        final double xi = Math.atan2(t, Math.cos(l));
        final double eta = atanh(Math.sin(l) / Math.sqrt(1 + t * t));
        double x = eta, y = xi;
        for (int j = 1; j <= 3; j++) {
            x += ALFA[j - 1] * Math.cos(2 * j * xi) * Math.sinh(2 * j * eta);
            y += ALFA[j - 1] * Math.sin(2 * j * xi) * Math.cosh(2 * j * eta);
        }
        final double este = 500000 + K0 * AA * x;
        double nn = K0 * AA * y;
        if (lat < 0)
            nn += 10000000;
        return new Punto(zona, lat >= 0, este, nn);
    }

    /** Latitude and longitude of a UTM coordinate. */
    public static double[] aGeo(int zona, boolean norte, double este, double northing) {
        final double xi = (norte ? northing : northing - 10000000) / (K0 * AA);
        final double eta = (este - 500000) / (K0 * AA);
        double xp = xi, ep = eta;
        for (int j = 1; j <= 3; j++) {
            xp -= BETA[j - 1] * Math.sin(2 * j * xi) * Math.cosh(2 * j * eta);
            ep -= BETA[j - 1] * Math.cos(2 * j * xi) * Math.sinh(2 * j * eta);
        }
        final double chi = Math.asin(Math.sin(xp) / Math.cosh(ep));
        double fi = chi;
        for (int j = 1; j <= 3; j++)
            fi += DELTA[j - 1] * Math.sin(2 * j * chi);
        final double lon0 = (zona - 1) * 6 - 180 + 3;
        return new double[] {
                Math.toDegrees(fi), lon0 + Math.toDegrees(Math.atan2(Math.sinh(ep), Math.cos(xp)))
        };
    }

    private static final String BANDAS = "CDEFGHJKLMNPQRSTUVWX";
    private static final String[] COLUMNAS = {
            "ABCDEFGH", "JKLMNPQR", "STUVWXYZ"
    };
    private static final String FILAS = "ABCDEFGHJKLMNPQRSTUV";

    /** Latitude band letter (C..X; X spans 72-84). */
    static char banda(double lat) {
        final int i = (int) Math.floor((Math.max(-80, Math.min(lat, 83.999)) + 80) / 8);
        return BANDAS.charAt(Math.min(i, BANDAS.length() - 1));
    }

    /** MGRS reference, e.g. "30S YJ 45110 19477" with 5 digits (1 m). Not polar. */
    public static String mgrs(double lat, double lon, int digitos) {
        final Punto p = desde(lat, lon);
        return mgrs(p, banda(lat), digitos);
    }

    static String mgrs(Punto p, char banda, int digitos) {
        final int col = (int) Math.floor(p.este / 100000);
        final int fil = (int) Math.floor(p.northing / 100000) % 20;
        final String set = COLUMNAS[(p.zona - 1) % 3];
        final char c1 = set.charAt((col - 1 + 8) % 8);
        final char c2 = FILAS.charAt((fil + (p.zona % 2 == 0 ? 5 : 0)) % 20);
        final double div = Math.pow(10, 5 - digitos);
        final long e = (long) Math.floor((p.este % 100000) / div);
        final long n = (long) Math.floor((p.northing % 100000) / div);
        final String fmt = "%0" + digitos + "d";
        return String.format(Locale.US, "%d%c %c%c " + fmt + " " + fmt, p.zona, banda, c1, c2, e,
                n);
    }

    private static double atanh(double x) {
        return 0.5 * Math.log((1 + x) / (1 - x));
    }
}
