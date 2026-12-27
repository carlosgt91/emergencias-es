package com.carlosgt.atak.emergencias.datos;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EmbalsesTest {

    @Test
    public void leeElBoletin() throws Exception {
        final List<Rasgo> r = Embalses.leer("{\"features\":["
                + "{\"geometry\":{\"type\":\"Point\",\"coordinates\":[-5.8,36.7]},\"properties\":{"
                + "\"embalse_nombre\":\"Arcos\",\"ambito_nombre\":\"Guadalete-Barbate\","
                + "\"agua_total\":14,\"agua_actual\":14,\"Porcentaje_Reserva\":100,"
                + "\"Variacion_Porcentaje\":7.14,\"fecha\":1797897600000}},"
                + "{\"geometry\":null,\"properties\":{}}]}");
        assertEquals(1, r.size());
        assertEquals("Embalse Arcos 100 %", r.get(0).titulo);
        assertEquals(36.7, r.get(0).lat[0], 1e-9);
        assertEquals(Embalses.CASI_LLENO, r.get(0).color);
        assertTrue(r.get(0).detalle.contains("+7.1 puntos"));
    }

    @Test(expected = org.json.JSONException.class)
    public void unaRespuestaVaciaNoSustituyeALosDatos() throws Exception {
        Embalses.leer("{\"features\":[]}");
    }
}
