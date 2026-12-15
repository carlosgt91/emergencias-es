package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ZonaModeloTest {

    @Test
    public void tituloIdaYVuelta() {
        final ZonaModelo.Zona z = new ZonaModelo.Zona();
        z.tipo = ZonaModelo.Tipo.EVACUACION;
        z.nombre = "Barrio La Torre";
        z.unidad = "BIEM III";
        assertEquals("EVACUACIÓN · Barrio La Torre · ACTIVA · BIEM III", z.titulo());
        final ZonaModelo.Zona r = ZonaModelo.leer(z.titulo());
        assertEquals(ZonaModelo.Tipo.EVACUACION, r.tipo);
        assertEquals("Barrio La Torre", r.nombre);
        assertEquals(ZonaModelo.Estado.ACTIVA, r.estado);
        assertEquals("BIEM III", r.unidad);

        z.unidad = "";
        z.estado = ZonaModelo.Estado.LEVANTADA;
        assertEquals("EVACUACIÓN · Barrio La Torre · LEVANTADA", z.titulo());
        assertEquals("", ZonaModelo.leer(z.titulo()).unidad);
    }

    @Test
    public void tituloSinTildesOMinusculasTambienSeLee() {
        final ZonaModelo.Zona r = ZonaModelo.leer("exclusion · Puente norte · activa");
        assertEquals(ZonaModelo.Tipo.EXCLUSION, r.tipo);
        assertEquals(ZonaModelo.Tipo.LOGISTICA, ZonaModelo.leer("LOGISTICA · PMA Sur · ACTIVA").tipo);
    }

    @Test
    public void noEsZona() {
        assertNull(ZonaModelo.leer(null));
        assertNull(ZonaModelo.leer("Polígono 1"));
        assertNull(ZonaModelo.leer("RIO · x · ACTIVA"));
        assertNull(ZonaModelo.leer("TRABAJO ·  · ACTIVA"));
        assertNull(ZonaModelo.leer("TRABAJO · x · CERRADA"));
    }

    @Test
    public void elSeparadorDentroDeUnCampoNoRompeElTitulo() {
        final ZonaModelo.Zona z = new ZonaModelo.Zona();
        z.tipo = ZonaModelo.Tipo.TRABAJO;
        z.nombre = "Sector A · norte";
        final ZonaModelo.Zona r = ZonaModelo.leer(z.titulo());
        assertEquals("Sector A - norte", r.nombre);
    }

    @Test
    public void colores() {
        final ZonaModelo.Zona z = new ZonaModelo.Zona();
        z.tipo = ZonaModelo.Tipo.EXCLUSION;
        assertEquals(0xFFE00000, z.colorTrazo());
        assertEquals(0x40E00000, z.colorRelleno());
        z.estado = ZonaModelo.Estado.LEVANTADA;
        assertEquals(ZonaModelo.COLOR_LEVANTADA, z.colorTrazo());
        assertEquals(0, z.colorRelleno());
    }

    @Test
    public void superficieDeUnCuadradoDeUnKilometro() {
        // ~1 km x 1 km cerca de Valencia: 100 ha (el error de usar el huso del primer punto es mínimo)
        final double lat0 = 39.47, lon0 = -0.38;
        final double dLat = 1000 / 111_000.0, dLon = 1000 / (111_320.0 * Math.cos(Math.toRadians(lat0)));
        final double[] la = {lat0, lat0, lat0 + dLat, lat0 + dLat};
        final double[] lo = {lon0, lon0 + dLon, lon0 + dLon, lon0};
        assertEquals(100.0, ZonaModelo.hectareas(la, lo), 1.5);
        assertEquals(0.0, ZonaModelo.hectareas(new double[] {1, 2}, new double[] {1, 2}), 0);
        assertEquals(Math.PI, ZonaModelo.hectareasCirculo(100), 1e-9);
    }

    @Test
    public void centroNoCuentaDosVecesElPuntoDeCierre() {
        final double[] c = ZonaModelo.centro(new double[] {0, 0, 2, 2, 0}, new double[] {0, 2, 2, 0, 0});
        assertEquals(1.0, c[0], 1e-12);
        assertEquals(1.0, c[1], 1e-12);
    }

    @Test
    public void kmlLeeExterioresYNombres() {
        final String kml = "<kml><Document><Placemark><name><![CDATA[Zona & 1]]></name><Polygon><outerBoundaryIs>"
                + "<LinearRing><coordinates>-0.4,39.4,0 -0.3,39.4,0 -0.3,39.5,0 -0.4,39.4,0</coordinates></LinearRing>"
                + "</outerBoundaryIs><innerBoundaryIs><LinearRing><coordinates>1,1 2,2 3,3 1,1</coordinates>"
                + "</LinearRing></innerBoundaryIs></Polygon></Placemark>"
                + "<Placemark><name>Punto</name><Point><coordinates>-0.4,39.4</coordinates></Point></Placemark>"
                + "</Document></kml>";
        final List<ZonaModelo.Area> a = ZonaModelo.kmlAreas(kml);
        assertEquals(1, a.size());
        assertEquals("Zona & 1", a.get(0).nombre);
        assertEquals(3, a.get(0).lat.length);   // anillo abierto: ATAK lo cierra
        assertEquals(39.5, a.get(0).lat[2], 1e-12);
        assertEquals(-0.3, a.get(0).lon[2], 1e-12);
    }

    @Test
    public void geojsonPoligonoYMultipoligono() throws Exception {
        final String gj = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"type\":\"Feature\",\"properties\":{\"nombre\":\"Evac 1\"},\"geometry\":{\"type\":\"Polygon\","
                + "\"coordinates\":[[[-0.4,39.4],[-0.3,39.4],[-0.3,39.5],[-0.4,39.4]]]}},"
                + "{\"type\":\"Feature\",\"properties\":{\"name\":\"M\"},\"geometry\":{\"type\":\"MultiPolygon\","
                + "\"coordinates\":[[[[0,0],[1,0],[1,1],[0,0]]],[[[2,2],[3,2],[3,3],[2,2]]]]}},"
                + "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[0,0]}}]}";
        final List<ZonaModelo.Area> a = ZonaModelo.geojsonAreas(gj);
        assertEquals(3, a.size());
        assertEquals("Evac 1", a.get(0).nombre);
        assertEquals("M", a.get(1).nombre);
        assertEquals("M (2)", a.get(2).nombre);
    }

    @Test
    public void parteCsvYKml() {
        final ZonaModelo.Fila f = new ZonaModelo.Fila();
        f.zona = ZonaModelo.leer("TRABAJO · =SUMA(A1) · ACTIVA · BIEM; III");
        f.lat = new double[] {39.4, 39.4, 39.5};
        f.lon = new double[] {-0.4, -0.3, -0.3};
        f.latCentro = 39.43;
        f.lonCentro = -0.33;
        f.hectareas = 12.345;
        final ZonaModelo.Fila p = new ZonaModelo.Fila();
        p.zona = ZonaModelo.leer("LOGÍSTICA · PMA Norte · ACTIVA");
        p.latCentro = 39.5;
        p.lonCentro = -0.35;
        final String csv = ZonaModelo.csv(Arrays.asList(f, p));
        final String[] l = csv.split("\n");
        assertEquals(3, l.length);
        assertTrue(l[1].startsWith("TRABAJO;'=SUMA(A1);ACTIVA;BIEM, III;12.35;30S"));
        assertTrue(l[2].contains(";0.00;"));
        final String kml = ZonaModelo.kml("Parte <1>", Arrays.asList(f, p));
        assertTrue(kml.contains("<name>Parte &lt;1&gt;</name>"));
        assertTrue(kml.contains("<Polygon>"));
        assertTrue(kml.contains("<Point><coordinates>-0.3500000,39.5000000,0</coordinates></Point>"));
        assertTrue(kml.contains("<color>ff1e88e5".replace("ff1e88e5", "ffe5881e")));   // ABGR del azul de trabajo
    }
}
