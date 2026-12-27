package com.carlosgt.atak.emergencias.campo;

import org.junit.Test;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class MontanaTest {

    @Test
    public void prediccionDeMacizo() throws Exception {
        final String t = Montana.prediccion("[{\"seccion\":[{\"apartado\":[{\"cabecera\":"
                + "\"Precipitaciones\",\"texto\":\"Cota de nieve 2000 m.\"}],\"lugar\":[]},"
                + "{\"lugar\":[{\"nombre\":\"Vega de Urriellu\",\"altitud\":\"1970 m\","
                + "\"minima\":2,\"maxima\":12,\"stminima\":-5,\"stmaxima\":12}]}]}]");
        assertTrue(t, t.startsWith("Precipitaciones: Cota de nieve 2000 m.\n"));
        assertTrue(t, t.contains("Vega de Urriellu (1970 m): 2 / 12 °C, sensación -5 / 12"));
    }

    @Test
    public void boletinDeAranAvisaSiHaCaducado() throws Exception {
        final String json = "{\"bulletins\":[{\"validTime\":{\"startTime\":"
                + "\"2026-12-22T16:00:00Z\",\"endTime\":\"2026-12-23T16:00:00Z\"},"
                + "\"dangerRatings\":[{\"mainValue\":\"considerable\"}],"
                + "\"highlights\":\"Prudencia.<br/> Viento\"}]}";
        final long dentro = 1797962400000L; // 22/12/2026 18:00 UTC
        final String t = Montana.aran(json, dentro);
        assertFalse(t, t.contains("CADUCADO"));
        assertTrue(t, t.contains("Peligro: Notable (3)\n"));
        assertTrue(t, t.contains("Prudencia.\n Viento"));
        final String caducado = Montana.aran(json, dentro + 3 * 86400_000L);
        assertTrue(caducado, caducado.startsWith("No hay boletín"));
        assertFalse(caducado, caducado.contains("Peligro:"));
    }

    @org.junit.Test
    public void elBoletinViejoAvisa() {
        final long diciembre = 1798279200000L; // 26-12-2026
        final String viejo = "Elaborado el día 4 de mayo de 2026\nFin de campaña";
        final String r = Montana.nivologico(viejo, diciembre);
        org.junit.Assert.assertTrue(r.startsWith("No hay boletín"));
        org.junit.Assert.assertFalse(r.contains("Fin de campaña"));
        final String hoy = "Elaborado el día 25 de diciembre de 2026\nx";
        org.junit.Assert.assertEquals(hoy, Montana.nivologico(hoy, diciembre));
        org.junit.Assert.assertTrue(Montana.nivologico("sin fecha", diciembre).startsWith("⚠"));
        // El de Navarra, tal como llega de AEMET
        final String navarra = "Información nivológica para Pirineo Navarro\n"
                + "Día 26 de diciembre de 2026 a las 16:18 hora oficial\n"
                + "Información válida hasta las 24 horas del domingo, día 27";
        org.junit.Assert.assertEquals(navarra, Montana.nivologico(navarra, diciembre));
    }
}
