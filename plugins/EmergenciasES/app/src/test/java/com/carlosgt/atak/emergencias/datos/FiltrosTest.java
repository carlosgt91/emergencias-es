package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class FiltrosTest {

    private static Rasgo r(double valor, long t) {
        final Rasgo x = Rasgo.punto("x" + valor + t, 39, -0.4);
        x.valor = valor;
        x.tiempoMs = t;
        return x;
    }

    @Test
    public void porDefectoAvisosNaranjaYRojoYFocos24h() {
        final Filtros f = new Filtros();
        final List<Rasgo> av = Arrays.asList(r(1, 0), r(2, 0), r(3, 0), r(Double.NaN, 0));
        assertEquals(3, f.aplicar(Fuente.AVISOS, av, 0).size());   // fuera el amarillo
        final long ahora = 100L * 3600_000L;
        final List<Rasgo> fo = Arrays.asList(r(Double.NaN, ahora - 3600_000L),
                r(Double.NaN, ahora - 30 * 3600_000L), r(Double.NaN, 0));
        assertEquals(2, f.aplicar(Fuente.FOCOS_EFFIS, fo, ahora).size());   // el de hace 30 h fuera; sin hora se queda
        assertEquals(2, f.aplicar(Fuente.FOCOS_FIRMS, fo, ahora).size());
        assertEquals("naranja y rojo", f.resumen(Fuente.AVISOS));
        assertEquals("últimas 24 h", f.resumen(Fuente.FOCOS_EFFIS));
    }

    @Test
    public void sismosPorMagnitudYCapasSinFiltro() {
        final Filtros f = new Filtros();
        final List<Rasgo> s = Arrays.asList(r(1.5, 0), r(3.2, 0), r(Double.NaN, 0));
        assertEquals(3, f.aplicar(Fuente.SISMOS, s, 0).size());
        f.sismoMag = 3;
        assertEquals(1, f.aplicar(Fuente.SISMOS, s, 0).size());
        assertEquals("M ≥ 3", f.resumen(Fuente.SISMOS));
        f.focosHoras = 0;
        f.avisoMin = 1;
        assertEquals(s, f.aplicar(Fuente.DGT, s, 0));
        assertEquals(3, f.aplicar(Fuente.AVISOS, Arrays.asList(r(1, 0), r(2, 0), r(3, 0)), 0).size());
    }
}
