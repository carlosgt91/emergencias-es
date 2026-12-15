package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.carlosgt.atak.emergencias.datos.Geo;

import org.junit.Test;

public class CampoTest {

    @Test
    public void nombresDeFila() {
        assertEquals("A", Cuadricula.fila(0));
        assertEquals("Z", Cuadricula.fila(25));
        assertEquals("AA", Cuadricula.fila(26));
        assertEquals("AB", Cuadricula.fila(27));
    }

    @Test
    public void celdasCentradasYDelTamano() {
        final double[][][][] c = Cuadricula.celdas(40.0, -3.0, 2, 3, 500);
        // A1 es la del noroeste
        assertTrue(c[0][0][0][0] > 40.0 && c[0][0][0][1] < -3.0);
        // lado de 500 m de cuadrícula UTM; Geo.distancia es esférica (radio medio), que
        // a 40° en dirección E-O mide ~0,2 % menos que el elipsoide: tolerancia 0,5 %
        assertEquals(500, Geo.distancia(c[0][0][0][0], c[0][0][0][1], c[0][0][1][0], c[0][0][1][1]), 2.5);
        assertEquals(500, Geo.distancia(c[0][0][1][0], c[0][0][1][1], c[0][0][2][0], c[0][0][2][1]), 2.5);
        // la cuadrícula entera mide 1500 x 1000 m y está centrada
        assertEquals(1500, Geo.distancia(c[0][0][0][0], c[0][0][0][1], c[0][2][1][0], c[0][2][1][1]), 7.5);
        assertEquals(40.0, (c[0][0][0][0] + c[1][0][3][0]) / 2, 1e-6); // centred in UTM (~3 cm)
    }

    @Test
    public void inundablesUrlYTamano() {
        final String u = Inundables.url(Inundables.Periodo.T100, 39.3, -0.6, 39.6, -0.2, 2048, 1500);
        assertTrue(u.startsWith("https://servicios.idee.es/wms-inspire/riesgos-naturales/inundaciones?"));
        assertTrue(u.contains("LAYERS=NZ.Flood.FluvialT100"));
        assertTrue(u.contains("BBOX=39.300000,-0.600000,39.600000,-0.200000")); // lat,lon (1.3.0)
        final int[] t = Inundables.tamano(39.3, -0.6, 39.6, -0.2);
        assertEquals(2048, t[0]); // más ancho que alto en el terreno
        assertTrue(t[1] < 2048 && t[1] > 1000);
        assertTrue(Inundables.kml("x", 1, 2, 3, 4).contains("<north>3.000000</north>"));
    }

    @Test
    public void marcajeInsarag() {
        final String m = Insarag.marcaje("ESP-UME", 2, 0, "", 2, 1, 0, true);
        assertTrue(m.contains("ESP-UME"));
        assertTrue(m.contains("ASR3"));
        assertTrue(m.contains("L-2  D-1"));
        assertTrue(m.contains("TERMINADO"));
        assertEquals(0xFFFF0000, Insarag.color(false, "gas", 0));
        assertEquals(0xFFFF8C00, Insarag.color(false, "", 2));
    }

    @Test
    public void cuadriculaAlineadaConMgrs() {
        final double[][][][] c = Cuadricula.celdas(38.99, -0.17, 4, 4, 500, true);
        // every corner on a 500 m UTM line of the centre's zone (30)
        for (double[][][] fila : c)
            for (double[][] celda : fila)
                for (double[] v : celda) {
                    final com.carlosgt.atak.emergencias.datos.Utm.Punto p =
                            com.carlosgt.atak.emergencias.datos.Utm.desde(v[0], v[1], 30);
                    assertEquals(0, Math.IEEEremainder(p.este, 500), 0.01);
                    assertEquals(0, Math.IEEEremainder(p.northing, 500), 0.01);
                }
        // and still around the cross (within one side)
        final double latC = (c[0][0][0][0] + c[3][0][3][0]) / 2;
        assertEquals(38.99, latC, 0.005);
        // SW corner of A1 read at 100 m: YJ 440 205 -> 4-digit easting/northing grid of 500 m
        assertTrue(Cuadricula.referencia(c[0][0], 500).startsWith("30S YJ "));
    }

    @Test
    public void kmlDeLaCuadricula() {
        final double[][][][] c = Cuadricula.celdas(38.99, -0.17, 2, 3, 500, true);
        final String k = Cuadricula.kml("Zona <Norte> & Sur", c, 500);
        assertEquals(6, k.split("<Placemark>", -1).length - 1);
        assertTrue(k.contains("<name>B3</name>"));
        assertTrue(k.contains("Zona &lt;Norte&gt; &amp; Sur"));
        assertTrue(k.contains("Sector A1 · lado 500 m · SO 30S YJ"));
    }

    @Test
    public void nombreSeguroDeEntradaZip() {
        org.junit.Assert.assertEquals("capa_v1.json",
                ProductosCopernicus.nombreSeguro("EMSR1/../../capa_v1.json"));
        org.junit.Assert.assertEquals("a.json", ProductosCopernicus.nombreSeguro("..\\..\\a.json"));
        org.junit.Assert.assertNull(ProductosCopernicus.nombreSeguro("dir/.."));
        org.junit.Assert.assertNull(ProductosCopernicus.nombreSeguro("dir/"));
        org.junit.Assert.assertNull(ProductosCopernicus.nombreSeguro("x/na$me.json"));
    }
}
