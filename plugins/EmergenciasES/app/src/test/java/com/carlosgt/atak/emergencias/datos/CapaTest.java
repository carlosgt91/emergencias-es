package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONException;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** La capa del servidor (relay/rios.py la escribe con test_rios.py) frente al lector propio. */
public class CapaTest {

    private static final long AHORA = 1797763200000L;
    /** En el orden de Rios.URLS. Con -Drios.partes=carpeta se comparan descargas enteras. */
    private static final String[] PARTES = {
            "chd_aforos.json", "chc_nivel.html", "chc_caudal.html", "chs_cauces.json",
            "chms_resumen.html", "hidrosur_rios.html", "chg_aforos.html", null, null, null,
            "chgn_niveles.json", "aca_rios.json"
    };

    private static void comparar(List<byte[]> partes, String capa, long ahora) throws Exception {
        final Map<String, Rasgo> servidor = new HashMap<>();
        for (Rasgo r : Capa.leer(capa, ahora))
            servidor.put(r.id, r);
        final List<Rasgo> propio = Rios.leer(partes, ahora);
        for (Rasgo r : propio) {
            final Rasgo s = servidor.remove(r.id);
            assertTrue("falta " + r.id, s != null);
            assertEquals(r.id, r.titulo, s.titulo);
            assertEquals(r.id, r.detalle, s.detalle);
            assertEquals(r.id, r.valor, s.valor, 0);
            assertEquals(r.id, r.color, s.color);
            assertEquals(r.id, r.tiempoMs, s.tiempoMs);
            assertEquals(r.id, r.lat[0], s.lat[0], 1e-6);
            assertEquals(r.id, r.lon[0], s.lon[0], 1e-6);
        }
        assertTrue("sobran " + servidor.keySet(), servidor.isEmpty());
        System.out.println(propio.size() + " estaciones iguales");
    }

    /** Recién leídas, unas horas después y al día siguiente: el plugin ve lo mismo. */
    @Test
    public void conServidorYSinElSeVeLoMismo() throws Exception {
        final List<byte[]> partes = new ArrayList<>();
        for (String f : PARTES)
            partes.add(f == null ? new byte[0] : LectoresTest.recurso(f));
        final String capa = LectoresTest.texto("capa_rios.json");
        for (int horas : new int[] {0, 4, 7, 24})
            comparar(partes, capa, AHORA + horas * 3600_000L);
        assertEquals("Guadalquivir (Córdoba), Guadalquivir (Granada), Guadalquivir (Jaén)",
                Capa.sinActualizar(capa));
    }

    @Test
    public void descargasEnteras() throws Exception {
        final String carpeta = System.getenv("RIOS_PARTES");
        org.junit.Assume.assumeTrue(carpeta != null);
        final List<byte[]> partes = new ArrayList<>();
        for (int i = 0; i < Rios.URLS.length; i++)
            partes.add(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get(carpeta, "chd_aforos_" + i)));
        final String capa = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get(carpeta, "capa_rios.json")), "UTF-8");
        final long ahora = System.currentTimeMillis();
        for (int horas : new int[] {0, 12})
            comparar(partes, capa, ahora + horas * 3600_000L);
    }

    /** Guardada en la caché, la capa del servidor se reconoce sin conexión. */
    @Test
    public void laCacheGuardaLaCapa() throws Exception {
        final List<Rasgo> l = Rios.leer(Arrays.asList(LectoresTest.recurso("capa_rios.json")),
                AHORA);
        assertEquals(Capa.leer(LectoresTest.texto("capa_rios.json"), AHORA).size(), l.size());
    }

    @Test
    public void catalogo() throws Exception {
        final List<Capa> l = Capa.catalogo("{\"capas\":["
                + "{\"id\":\"nieve\",\"titulo\":\"Nieve\",\"minutos\":0,\"filtro\":\"nivel\","
                + "\"leyenda\":[[\"#102030\",\"poca\"]],\"pie\":\"p\",\"nuevo\":1},"
                + "{\"id\":\"../x\",\"titulo\":\"Mala\"},{\"titulo\":\"Sin id\"},"
                + "{\"id\":\"nieve\",\"titulo\":\"Repetida\"},7]}");
        assertEquals(1, l.size());
        assertEquals("nieve", l.get(0).id);
        assertEquals(1, l.get(0).minutos);
        assertTrue(l.get(0).porNivel);
        assertEquals(0xFF102030, l.get(0).colores[0]);
        assertEquals("", l.get(0).sustituye);
        try {
            Capa.catalogo("<html>");
            fail();
        } catch (JSONException esperado) {
        }
    }

    @Test
    public void lineasZonasYDatosRotos() throws Exception {
        final String p = ",\"properties\":{\"titulo\":\"T\",\"nivel\":2}}";
        final List<Rasgo> l = Capa.leer("{\"features\":["
                + "{\"id\":\"z\",\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":"
                + "[[[[0,40],[1,40],[1,41],[0,40]]],[[[2,40],[3,40],[3,41],[2,40]]]]}" + p + ","
                + "{\"id\":\"l\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":"
                + "[[0,40],[1,41]]},\"properties\":{\"color\":\"#0000FF\"}},"
                + "{\"id\":\"m\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[0,400]}" + p + ","
                + "{\"id\":\"n\",\"geometry\":null" + p + ",null]}", AHORA);
        assertEquals(3, l.size());
        assertEquals("z-1", l.get(1).id);
        assertEquals(3, l.get(1).lat.length);
        assertEquals(Lectores.NARANJA, l.get(1).color);
        assertTrue(l.get(2).linea);
        assertEquals(0xFF0000FF, l.get(2).color);
    }
}
