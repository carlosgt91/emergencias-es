package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class CopernicusTest {

    @Test
    public void wktPoligonoYMulti() {
        List<Rasgo> r = Lectores.wkt("POLYGON ((0 38, 1 38, 1 39, 0 38), (0.2 38.2, 0.3 38.2, 0.3 38.3, 0.2 38.2))", "a");
        assertEquals(1, r.size()); // hole ignored
        assertEquals(3, r.get(0).lat.length);
        assertEquals(38.0, r.get(0).lat[0], 0);
        assertEquals(0.0, r.get(0).lon[0], 0);
        r = Lectores.wkt("MULTIPOLYGON (((0 38, 1 38, 1 39, 0 38)), ((2 40, 3 40, 3 41, 2 40)))", "b");
        assertEquals(2, r.size());
    }

    @Test
    public void detalleConAoisYProductos() throws Exception {
        final List<Lectores.Producto> ps = new ArrayList<>();
        final List<Rasgo> r = Lectores.aois(LectoresTest.texto("cems_detalle.json"), "EMSR935", ps);
        assertEquals(2, r.size());
        assertTrue(r.get(0).titulo.startsWith("EMSR935 AOI01 Moraira"));
        assertTrue(r.get(0).latCentro() > 38 && r.get(0).latCentro() < 39.5);
        assertEquals(2, ps.size());
        assertEquals("AOI01", ps.get(0).aoi);
        assertEquals("DEL", ps.get(0).tipo);
        assertEquals("AOI02", ps.get(1).aoi);
        assertEquals("GRA", ps.get(1).tipo);
    }

    @Test
    public void productoConDanosYLineas() throws Exception {
        final String json = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[-0.1,39.0],[-0.11,39.01],[-0.12,39.0]]},"
                + "\"properties\":{\"obj_type\":\"211-Roads\",\"simplified\":\"Local roads\",\"damage_gra\":\"Damaged\"}},"
                + "{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[-0.1,39.0],[-0.11,39.01]]},"
                + "\"properties\":{\"simplified\":\"Local roads\",\"damage_gra\":\"No visible damage\"}},"
                + "{\"geometry\":{\"type\":\"Point\",\"coordinates\":[-0.1,39.0]},"
                + "\"properties\":{\"simplified\":\"Residential\",\"damage_gra\":\"Possibly damaged\"}},"
                + "{\"geometry\":{\"type\":\"MultiLineString\",\"coordinates\":[[[0,39],[0.1,39]],[[0.2,39],[0.3,39]]]},"
                + "\"properties\":{\"damage_gra\":\"Destroyed\"}}]}";
        final List<Rasgo> r = Lectores.productoCopernicus(json, "t");
        assertEquals(4, r.size()); // the undamaged road is left out
        assertTrue(r.get(0).linea);
        assertFalse(r.get(0).relleno);
        assertEquals(3, r.get(0).lat.length);
        assertEquals(Lectores.NARANJA, r.get(0).color);
        assertTrue(r.get(0).titulo.endsWith("Damaged"));
        assertEquals(Lectores.AMARILLO, r.get(1).color);
        assertFalse(r.get(1).poligono);
        assertEquals(Lectores.ROJO, r.get(2).color);
        assertTrue(r.get(3).linea);
    }

    @Test
    public void aoiSinRelleno() throws Exception {
        final List<Rasgo> r = Lectores.aois(LectoresTest.texto("cems_detalle.json"), "EMSR935", null);
        assertFalse(r.get(0).relleno);
    }

    /** A pixel staircase becomes its outline; a small square and a short line stay. */
    @Test
    public void simplificarDentroDeLaTolerancia() {
        final int n = 200;
        final double[] la = new double[2 * n + 1], lo = new double[2 * n + 1];
        double norte = 0, este = 0;
        for (int i = 0; i < 2 * n; i++) { // steps of 10 m, diagonal
            final double[] p = Geo.desplazar(39, -0.4, norte, este);
            la[i] = p[0];
            lo[i] = p[1];
            if (i % 2 == 0)
                norte += 10;
            else
                este += 10;
        }
        final double[] esquina = Geo.desplazar(39, -0.4, 0, este);
        la[2 * n] = esquina[0];
        lo[2 * n] = esquina[1];
        final Rasgo r = Rasgo.poligono("e", la, lo);
        final double antes = r.hectareas();
        r.simplificar(8);
        assertTrue("" + r.lat.length, r.lat.length <= 6);
        assertEquals(antes, r.hectareas(), antes * 0.02);

        final double[] c = Geo.desplazar(39, -0.4, 10, 10);
        final Rasgo q = Rasgo.poligono("q", new double[] {39, 39, c[0], c[0]},
                new double[] {-0.4, c[1], c[1], -0.4});
        q.simplificar(5);
        assertEquals(4, q.lat.length);
        q.simplificar(80); // would collapse: left as it was
        assertEquals(4, q.lat.length);
        final Rasgo l = Rasgo.linea("l", new double[] {39, 39.1}, new double[] {-0.4, -0.4});
        l.simplificar(80);
        assertEquals(2, l.lat.length);
    }
}
