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

    /** 2026-12-15 20:10 in Spain, when the Cataluña and Basque Country samples were taken. */
    private static final long AHORA = 1797361800000L;

    private static List<Rasgo> leer(String recurso, int origen) throws Exception {
        return Dgt.rasgos(new String(Dgt.filtrar(LectoresTest.texto(recurso), origen),
                StandardCharsets.UTF_8), AHORA);
    }

    private static Rasgo con(List<Rasgo> l, String texto) {
        for (Rasgo r : l)
            if (r.titulo.contains(texto))
                return r;
        throw new AssertionError("falta " + texto);
    }

    @Test
    public void filtraComoLaReferencia() throws Exception {
        // 9 records: lane closures for works and a stuck vehicle are left out (as the
        // Python reference over the same sample: 6 kept)
        final String xml = LectoresTest.texto("dgt_muestra.xml");
        final JSONArray a = new JSONArray(new String(Dgt.filtrar(xml, 0), StandardCharsets.UTF_8));
        assertEquals(6, a.length());
        final List<Rasgo> r = Dgt.rasgos(a.toString(), AHORA);
        // one of the 6 is 60 km long: its two ends
        assertEquals(7, r.size());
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
            assertEquals(new String(Dgt.filtrar(xml, 0), StandardCharsets.UTF_8),
                    new String(Dgt.filtrar(f, 0), StandardCharsets.UTF_8));
        } finally {
            f.delete();
        }
    }

    /** A-5 km 4 to 407 was a straight line of 326 km across the map. */
    @Test
    public void tramoLargoPorSusExtremos() throws Exception {
        final String rec = "<sit:situationRecord id=\"1\"><causeType>poorEnvironment</causeType>"
                + "<roadName>A-5</roadName><to><latitude>%s</latitude><longitude>%s</longitude>"
                + "<kilometerPoint>%s</kilometerPoint></to><from><latitude>40.40801</latitude>"
                + "<longitude>-3.744106</longitude><kilometerPoint>4.0</kilometerPoint></from>"
                + "</sit:situationRecord>";
        final List<Rasgo> l = Dgt.rasgos(new JSONArray().put(Dgt.registro(String.format(rec,
                "38.885223", "-7.0267754", "407.0"))).toString(), AHORA);
        assertEquals(2, l.size());
        assertTrue(!l.get(0).linea && !l.get(1).linea && !l.get(0).id.equals(l.get(1).id));
        assertEquals(38.885223, l.get(1).lat[0], 1e-6);
        assertTrue(l.get(1).detalle, l.get(1).detalle.contains("del km 4.0 al 407.0"));
        final List<Rasgo> c = Dgt.rasgos(new JSONArray().put(Dgt.registro(String.format(rec,
                "40.39", "-3.77", "7.0"))).toString(), AHORA);
        assertEquals(1, c.size());
        assertTrue(c.get(0).linea && !c.get(0).detalle.contains("Tramo largo"));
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

    @Test
    public void cataluna() throws Exception {
        final List<Rasgo> l = leer("sct_muestra.xml", 1);
        // two closures, the fog and (if it carries coordinates) the accident; never the
        // lane closure nor the broken-down vehicle
        int cortes = 0;
        for (Rasgo r : l) {
            assertTrue(r.id, r.id.startsWith("sct-"));
            assertTrue(r.detalle, r.detalle.contains("Servei Català de Trànsit"));
            assertTrue(r.lat[0] > 40.4 && r.lat[0] < 43 && r.lon[0] > 0 && r.lon[0] < 3.4);
            if (r.titulo.startsWith("Calzada cortada · "))
                cortes++;
        }
        assertEquals(2, cortes);
        assertEquals(1, Dgt.sinSituar(java.util.Collections.singletonList(
                Dgt.filtrar(LectoresTest.texto("sct_muestra.xml"), 1)), AHORA));
    }

    @Test
    public void paisVasco() throws Exception {
        final List<Rasgo> l = leer("pv_muestra.xml", 2);
        final Rasgo obra = con(l, "Cortada · GI-3281");
        assertTrue(obra.detalle, obra.detalle.contains("Motivo: REHABILITACION DE FIRME"));
        assertTrue(obra.detalle, obra.detalle.contains("Hasta (previsto): 18/12\n"));
        assertTrue(obra.detalle, obra.detalle.contains("Trafikoa"));
        assertEquals(Dgt.ROJO, obra.color);
        con(l, "Cortada · BI-626");
        // its end is "today at 00:00": the whole day
        con(l, "Cortada · GI-3454");
        for (Rasgo r : l) {
            assertTrue(r.id, r.id.startsWith("pv-"));
            // announced for tomorrow and for the 19th
            assertTrue(r.titulo, !r.titulo.contains("GI-2132") && !r.titulo.contains("BI-2704"));
        }
    }

    @Test
    public void vigencia() throws Exception {
        final org.json.JSONObject j = new org.json.JSONObject().put("inicio", "2026-12-14T08:00:00+01:00");
        assertTrue(Dgt.vigente(j, AHORA));
        assertTrue(!Dgt.vigente(j.put("fin", "2026-12-15T17:00:00+01:00"), AHORA));
        assertTrue(Dgt.vigente(j.put("fin", "2026-12-15T19:00:00+01:00"), AHORA));
        assertTrue(Dgt.vigente(j.put("fin", "2026-12-15T00:00:00.000+01:00"), AHORA));
        assertTrue(!Dgt.vigente(j.put("inicio", "2026-12-16T00:00:00.000+01:00"), AHORA));
    }

    @Test
    public void kilometroYTextoDesconocido() {
        assertEquals("2.2", Datex1.km("2154.0"));
        assertEquals("23", Datex1.km("23000.0"));
        assertEquals("", Datex1.km(""));
        assertEquals("accidente", Dgt.es("rearCollision", "accident"));
        assertEquals("incidencia", Dgt.es("algoNuevo", "otraCosa"));
        assertEquals("ambos", Dgt.sentido("both"));
        assertEquals("Girona", Dgt.sentido("Girona"));
    }
}
