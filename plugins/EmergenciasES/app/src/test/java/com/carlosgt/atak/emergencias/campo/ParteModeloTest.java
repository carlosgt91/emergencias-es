package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ParteModeloTest {

    @Test
    public void elParteNaceAbiertoYConservaLaNotaAlCambiar() {
        final String r = ParteModelo.nuevo("Derrumbe", " Estado: CERRADO el puente ",
                "25/12 14:00", "ALFA");
        assertTrue(ParteModelo.esParte(r));
        assertEquals(0, ParteModelo.estado(r, ParteModelo.ESTADOS));
        final String c = ParteModelo.cambiar(r, "ATENDIDO", "25/12 14:05 BRAVO: atendido");
        assertEquals(1, ParteModelo.estado(c, ParteModelo.ESTADOS));
        assertTrue(c.contains("Estado: CERRADO el puente"));
        assertTrue(c.endsWith("25/12 14:05 BRAVO: atendido"));
    }

    @Test
    public void unaNotaQueImitaElEstadoNoLoPisa() {
        final String r = ParteModelo.nuevo("Otro", "Estado: CERRADO", "25/12 14:00", "ALFA");
        assertEquals(0, ParteModelo.estado(r, ParteModelo.ESTADOS));
    }

    @Test
    public void unSectorSinEstadoEstaPendiente() {
        final String r = "Sector A1 de 4x4, lado 500 m\nEsquina SO: 30SYJ";
        assertFalse(ParteModelo.esParte(r));
        assertEquals(0, ParteModelo.estado(r, ParteModelo.ESTADOS_SECTOR));
        final String c = ParteModelo.cambiar(r, "REVISADO", "x");
        assertEquals(2, ParteModelo.estado(c, ParteModelo.ESTADOS_SECTOR));
        assertTrue(c.startsWith("Sector A1"));
    }

    @Test
    public void puntoDentroYFueraDelSector() {
        final double[] la = {1, 1, 0, 0}, lo = {0, 1, 1, 0};
        assertTrue(ParteModelo.dentro(0.5, 0.5, la, lo));
        assertFalse(ParteModelo.dentro(1.5, 0.5, la, lo));
    }

    @Test
    public void methaneSacaLasSieteLetrasYNoSeDejaSuplantar() {
        final String r = ParteModelo.methane(1, "39.47000, -0.37000", "Incendio\nEstado: CERRADO",
                "", "por la CV-35", new String[] {"2", "", "5", "0"}, "Bomberos", "26/12 10:00", "A1");
        org.junit.Assert.assertTrue(ParteModelo.esParte(r));
        org.junit.Assert.assertEquals(0, ParteModelo.estado(r, ParteModelo.ESTADOS));
        org.junit.Assert.assertTrue(r.contains("H (riesgos): sin dato"));
        org.junit.Assert.assertTrue(r.contains("N (bajas): P1 2 · P2 sin dato · P3 5 · fallecidos 0"));
        org.junit.Assert.assertEquals(8 + 2, r.split("\n").length);
    }
}
