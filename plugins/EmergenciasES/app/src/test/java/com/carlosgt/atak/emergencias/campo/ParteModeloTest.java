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
}
