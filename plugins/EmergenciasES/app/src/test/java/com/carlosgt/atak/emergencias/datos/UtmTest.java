package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UtmTest {

    /** Reference values from pyproj (EPSG:326zz). */
    @Test
    public void comoPyproj() {
        check(40.4168, -3.7038, 30, 440290.458, 4474257.382); // Madrid
        check(28.4636, -16.2518, 28, 377445.279, 3149197.589); // Santa Cruz de Tenerife
        check(41.3874, 2.1686, 31, 430488.680, 4582097.035); // Barcelona
        check(38.99, -0.17, 30, 745110.122, 4319477.267); // Gandia
    }

    private static void check(double lat, double lon, int zona, double e, double n) {
        final Utm.Punto p = Utm.desde(lat, lon);
        assertEquals(zona, p.zona);
        assertEquals(e, p.este, 0.01);
        assertEquals(n, p.northing, 0.01);
        final double[] g = Utm.aGeo(p.zona, p.norte, p.este, p.northing);
        assertEquals(lat, g[0], 1e-8);
        assertEquals(lon, g[1], 1e-8);
    }

    /** As ATAK shows them (emulator, 11-11-2026). */
    @Test
    public void mgrsComoAtak() {
        assertEquals("30S YJ 45110 19477", Utm.mgrs(38.99, -0.17, 5));
        assertEquals("30S YJ 25635 72219", Utm.mgrs(39.47, -0.377, 5)); // pyproj (ATAK showed the emulator GPS, rounded)
        assertEquals("30S YJ 451 194", Utm.mgrs(38.99, -0.17, 3));
    }

    @Test
    public void mgrsOtrasZonas() {
        // Madrid 30T VK, Barcelona 31T DF, Tenerife 28R CS (zone sets 1-3 and odd/even rows)
        assertEquals("30T VK", Utm.mgrs(40.4168, -3.7038, 5).substring(0, 6));
        assertEquals("31T DF", Utm.mgrs(41.3874, 2.1686, 5).substring(0, 6));
        assertEquals("28R CS", Utm.mgrs(28.4636, -16.2518, 5).substring(0, 6));
    }

    @Test
    public void otraZonaForzada() {
        // a grid keeps its centre's zone: a point just over the line still converts back
        final Utm.Punto p = Utm.desde(39.0, 0.2, 30);
        final double[] g = Utm.aGeo(30, true, p.este, p.northing);
        assertEquals(39.0, g[0], 1e-8);
        assertEquals(0.2, g[1], 1e-8);
    }
}
