package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ChdTest {

    /** 2026-12-19 09:16 UTC, cuando se tomó la muestra (recortada a 5 de 187 estaciones). */
    private static final long AHORA = 1797671760000L;

    private static List<Rasgo> muestra(String de, String a) throws Exception {
        return Chd.rios(LectoresTest.texto("chd_aforos.json").replace(de, a), AHORA);
    }

    @Test
    public void estacionNormal() throws Exception {
        final List<Rasgo> l = muestra("", "");
        assertEquals(5, l.size());
        final Rasgo r = l.get(0);
        assertEquals("chd-2000", r.id);
        assertEquals("Revinuesa en Vinuesa", r.titulo);
        // la posición de la misma estación en el visor SIRCA de la CHD
        assertEquals(41.911260, r.lat[0], 1e-5);
        assertEquals(-2.757610, r.lon[0], 1e-5);
        assertEquals(0, r.valor, 0);
        assertEquals(Chd.VERDE, r.color);
        assertEquals(AHORA - 16 * 60_000L, r.tiempoMs);   // 09:00 UTC
        assertTrue(r.detalle, r.detalle.contains("Nivel: 0,42 m\nCaudal: 5,7 m³/s\n"
                + "Umbrales: amarillo 0,75 m, naranja 0,95 m, rojo 1,05 m"));
        assertTrue(r.detalle, r.detalle.contains("Dato provisional"));
        assertTrue(l.get(1).detalle, l.get(1).detalle.contains("Municipio: El Royo (Soria)"));
    }

    @Test
    public void umbrales() throws Exception {
        final double[] u = {0.75, 0.95, 1.05};
        assertEquals(0, Chd.nivel(0.74, u));
        assertEquals(1, Chd.nivel(0.75, u));
        assertEquals(2, Chd.nivel(1.04, u));
        assertEquals(3, Chd.nivel(1.05, u));
        assertEquals(-1, Chd.nivel(Double.NaN, u));
        assertEquals(-1, Chd.nivel(1, new double[] {Double.NaN, Double.NaN, Double.NaN}));
        final Rasgo r = muestra("\"0.42\"", "\"1.00\"").get(0);
        assertEquals(2, r.valor, 0);
        assertEquals(Lectores.NARANJA, r.color);
        assertEquals("Revinuesa en Vinuesa · nivel naranja", r.titulo);
    }

    @Test
    public void lecturaAntiguaYSinDato() throws Exception {
        final List<Rasgo> l = muestra("", "");
        // la 2005 lleva más de 8 h callada, la cuarta no da nivel y la quinta no tiene umbrales
        for (int i = 2; i < 5; i++) {
            assertTrue(l.get(i).titulo, Double.isNaN(l.get(i).valor));
            assertEquals(Chd.GRIS, l.get(i).color);
        }
        assertTrue(l.get(2).detalle, l.get(2).detalle.contains("lectura antigua"));
        assertTrue(l.get(3).detalle, l.get(3).detalle.contains("Nivel: sin dato"));
        assertTrue(l.get(4).detalle, l.get(4).detalle.contains("no los publica"));
        // callada con el umbral superado: sigue en rojo, avisando de que es antigua
        final Rasgo r = muestra("\"0.97\"", "\"9.00\"").get(2);
        assertEquals(3, r.valor, 0);
        assertEquals(Lectores.ROJO, r.color);
        assertTrue(r.detalle, r.detalle.contains("lectura antigua"));
    }

    @Test
    public void filtro() throws Exception {
        final Filtros f = new Filtros();
        final List<Rasgo> l = muestra("\"0.42\"", "\"0.80\"");
        assertEquals(1, f.aplicar(Fuente.RIOS, l, AHORA).size());
        assertEquals("sobre el umbral amarillo", f.resumen(Fuente.RIOS));
        f.rioMin = 2;
        assertEquals(0, f.aplicar(Fuente.RIOS, l, AHORA).size());
        f.rioMin = 0;
        assertEquals(5, f.aplicar(Fuente.RIOS, l, AHORA).size());
    }

    @Test
    public void capa() throws Exception {
        assertEquals(Fuente.RIOS, Fuente.porId("chd_aforos"));
        assertEquals(Collections.singletonList(Chd.URL), Fuente.RIOS.urls(""));
        assertEquals(5, Fuente.RIOS.leer(Arrays.asList(LectoresTest.recurso("chd_aforos.json")), AHORA).size());
    }

    @Test(expected = Exception.class)
    public void respuestaVacia() throws Exception {
        Chd.rios("[]", AHORA);
    }
}
