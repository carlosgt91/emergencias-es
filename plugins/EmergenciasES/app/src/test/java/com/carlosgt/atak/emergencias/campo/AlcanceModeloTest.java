package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlcanceModeloTest {
    @Test
    public void termica640ConUnaPersona() {
        final double[] m = AlcanceModelo.metros(0, 0);
        assertEquals(418.5, m[0], 0.5); // 0,75 m × 1116 px de focal / 2
        assertEquals(m[0] / 4, m[1], 1e-9);
        assertEquals(m[0] / 6.4, m[2], 1e-9);
    }

    @Test
    public void masPixelesOMenosCampoLleganMasLejos() {
        assertTrue(AlcanceModelo.metros(3, 0)[0] > AlcanceModelo.metros(2, 0)[0]);
        assertTrue(AlcanceModelo.metros(0, 1)[0] > AlcanceModelo.metros(0, 0)[0]);
    }
}
