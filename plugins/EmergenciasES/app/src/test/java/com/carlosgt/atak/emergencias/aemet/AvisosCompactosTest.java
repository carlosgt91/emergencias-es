package com.carlosgt.atak.emergencias.aemet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** La capa de avisos ya no guarda el tar: lo recorre fichero a fichero y se queda con un JSON. */
public class AvisosCompactosTest {

    @Test
    public void recorrerVisitaCadaFicheroUnaVezYEnOrden() throws Exception {
        final List<byte[]> vistos = new ArrayList<>();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("avisos_muestra.tar.gz")) {
            AemetAlerts.recorrer(in, new AemetAlerts.Visitante() {
                @Override
                public void entrada(byte[] e) {
                    vistos.add(e);
                }
            });
        }
        final List<byte[]> todos = AemetAlerts.entries(TarTest.recurso("avisos_muestra.tar"));
        assertEquals(todos.size(), vistos.size());
        for (int i = 0; i < todos.size(); i++)
            assertArrayEquals(todos.get(i), vistos.get(i));
    }

    @Test
    public void jsonIdaYVueltaYDescartaLosCaducados() throws Exception {
        final AemetAlerts.Alert a = new AemetAlerts.Alert();
        a.id = "2.49.0.0.724.0.ES.1";
        a.level = "naranja";
        a.phenomenon = "Lluvias \"fuertes\"";
        a.headline = "Aviso naranja";
        a.description = "Acumulados de 120 mm\nen 12 h";
        a.area = "Litoral sur de Valencia";
        a.onsetMs = 1_000L;
        a.expiresMs = 50_000L;
        a.polygons.addAll(Arrays.asList("39.0,-0.4 39.1,-0.4 39.1,-0.3 39.0,-0.4", "38,-1 38.1,-1 38,-0.9"));
        final AemetAlerts.Alert b = new AemetAlerts.Alert();
        b.id = "viejo";
        b.level = "amarillo";
        b.expiresMs = 2_000L;

        final byte[] json = AemetAlerts.aJson(Arrays.asList(a, b));
        assertEquals('[', json[0]);   // así distingue Fuente el JSON de una caché antigua con el tar

        final List<AemetAlerts.Alert> vuelta = AemetAlerts.deJson(json, 10_000L);
        assertEquals(1, vuelta.size());   // el amarillo caducó a los 2 s
        final AemetAlerts.Alert r = vuelta.get(0);
        assertEquals(a.id, r.id);
        assertEquals(a.level, r.level);
        assertEquals(3 - 1, r.rank());
        assertEquals(a.phenomenon, r.phenomenon);
        assertEquals(a.description, r.description);
        assertEquals(a.area, r.area);
        assertEquals(a.onsetMs, r.onsetMs);
        assertEquals(a.expiresMs, r.expiresMs);
        assertEquals(a.polygons, r.polygons);
        assertEquals(2, AemetAlerts.deJson(json, 1_500L).size());   // antes de caducar, los dos
    }
}
