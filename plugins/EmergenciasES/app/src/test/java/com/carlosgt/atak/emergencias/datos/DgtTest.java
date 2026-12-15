package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class DgtTest {

    @Test
    public void filtraComoLaReferencia() throws Exception {
        // 9 records: lane closures for works and a stuck vehicle are left out (as the
        // Python reference over the same sample: 6 kept)
        final String xml = LectoresTest.texto("dgt_muestra.xml");
        final JSONArray a = new JSONArray(new String(Dgt.filtrar(xml), StandardCharsets.UTF_8));
        assertEquals(6, a.length());
        final List<Rasgo> r = Dgt.rasgos(a.toString());
        assertEquals(6, r.size());
        boolean cortada = false, inundacion = false, desprendimiento = false;
        for (Rasgo x : r) {
            assertTrue(x.detalle.contains("Fuente: DGT"));
            if (x.titulo.startsWith("Cortada") || x.titulo.startsWith("Calzada cortada"))
                cortada = true;
            if (x.color == Dgt.AZUL)
                inundacion = true;
            if (x.color == Dgt.MARRON)
                desprendimiento = true;
            assertTrue(x.lat[0] > 27 && x.lat[0] < 44.5);
        }
        assertTrue(cortada && inundacion && desprendimiento);
    }

    @Test
    public void desdeArchivoIgualQueDesdeTexto() throws Exception {
        final String xml = LectoresTest.texto("dgt_muestra.xml");
        final File f = File.createTempFile("dgt", ".xml");
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        try {
            assertEquals(new String(Dgt.filtrar(xml), StandardCharsets.UTF_8),
                    new String(Dgt.filtrar(f), StandardCharsets.UTF_8));
        } finally {
            f.delete();
        }
    }

    @Test
    public void clases() {
        assertEquals("cortada", Dgt.clase("roadClosed", "roadMaintenance", "roadworks"));
        assertNull(Dgt.clase("laneClosures", "roadMaintenance", "roadworks"));
        assertEquals("inundacion", Dgt.clase("", "environmentalObstruction", "flooding"));
        assertEquals("cortada-inundacion", Dgt.clase("roadClosed", "environmentalObstruction", "flooding"));
        assertNull(Dgt.clase("", "vehicleObstruction", "vehicleStuck"));
        assertEquals("peligro", Dgt.clase("", "vehicleObstruction", "vehicleOnFire"));
        assertEquals("meteo", Dgt.clase("", "poorEnvironment", "rain"));
    }
}
