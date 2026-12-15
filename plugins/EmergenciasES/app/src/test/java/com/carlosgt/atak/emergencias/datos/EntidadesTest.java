package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.carlosgt.atak.emergencias.campo.ProductosCopernicusAcceso;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Lectura por entidades de las capas de Copernicus: igual resultado, sin la capa entera en memoria. */
public class EntidadesTest {

    private static List<String> entidades(String json) throws Exception {
        final List<String> out = new ArrayList<>();
        Entidades.leer(new StringReader(json), new Entidades.Oyente() {
            @Override
            public boolean entidad(String j, int i) {
                out.add(j);
                return true;
            }
        });
        return out;
    }

    private static File archivo(String json) throws Exception {
        final File f = File.createTempFile("capa", ".json");
        f.deleteOnExit();
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return f;
    }

    private static void mismosRasgos(List<Rasgo> a, List<Rasgo> b) {
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i).id, b.get(i).id);
            assertEquals(a.get(i).titulo, b.get(i).titulo);
            assertEquals(a.get(i).color, b.get(i).color);
            assertEquals(a.get(i).detalle, b.get(i).detalle);
            assertArrayEquals(a.get(i).lat, b.get(i).lat, 0);
            assertArrayEquals(a.get(i).lon, b.get(i).lon, 0);
        }
    }

    @Test
    public void separaLasEntidadesSinConfundirseConCadenas() throws Exception {
        final String json = "{\"name\":\"x { [ \\\" features\",\"crs\":{\"features\":[{\"no\":1}]},"
                + "\"features\" : [ {\"a\":\"}{][\",\"b\":[1,2]}, {\"c\":{\"d\":\"\\\\\"}} ],"
                + "\"bbox\":[0,0,1,1]}";
        final List<String> e = entidades(json);
        assertEquals(2, e.size());
        assertEquals("{\"a\":\"}{][\",\"b\":[1,2]}", e.get(0));
        assertEquals("{\"c\":{\"d\":\"\\\\\"}}", e.get(1));
    }

    @Test
    public void sinFeaturesNoEntregaNada() throws Exception {
        assertTrue(entidades("{\"type\":\"FeatureCollection\"}").isEmpty());
        assertTrue(entidades("[]").isEmpty());
    }

    @Test
    public void paraCuandoElOyenteLoPide() throws Exception {
        final int[] n = {0};
        Entidades.leer(new StringReader("{\"features\":[{},{},{},{}]}"), new Entidades.Oyente() {
            @Override
            public boolean entidad(String j, int i) {
                return ++n[0] < 2;
            }
        });
        assertEquals(2, n[0]);
    }

    @Test
    public void ficheroRealIgualQueDesdeTexto() throws Exception {
        final String json = LectoresTest.texto("cems_observed.json");
        mismosRasgos(Lectores.productoCopernicus(json, "p"),
                Lectores.productoCopernicus(archivo(json), "p"));
    }

    @Test
    public void productoConDanosDesdeFichero() throws Exception {
        final String json = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[-0.1,39.0],[-0.11,39.01],[-0.12,39.0]]},"
                + "\"properties\":{\"obj_type\":\"211-Roads\",\"simplified\":\"Local roads\",\"damage_gra\":\"Damaged\"}},"
                + "{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[-0.1,39.0],[-0.11,39.01]]},"
                + "\"properties\":{\"simplified\":\"Local roads\",\"damage_gra\":\"No visible damage\"}},"
                + "{\"geometry\":{\"type\":\"MultiLineString\",\"coordinates\":[[[0,39],[0.1,39]],[[0.2,39],[0.3,39]]]},"
                + "\"properties\":{\"damage_gra\":\"Destroyed\"}}]}";
        final List<Rasgo> desdeFichero = Lectores.productoCopernicus(archivo(json), "t");
        assertEquals(3, desdeFichero.size());
        mismosRasgos(Lectores.productoCopernicus(json, "t"), desdeFichero);
    }

    @Test
    public void entidadRotaSeSaltaYSigue() throws Exception {
        final String json = "{\"features\":[{\"geometry\":{\"type\":\"Point\",\"coordinates\":[1,40]},"
                + "\"properties\":{\"value\":\"a\"}},{\"geometry\":{\"type\":\"Point\",\"coordinates\":[1,]}},"
                + "{\"geometry\":{\"type\":\"Point\",\"coordinates\":[2,41]},\"properties\":{\"value\":\"b\"}}]}";
        final List<Rasgo> r = Lectores.productoCopernicus(archivo(json), "x");
        assertEquals(2, r.size());
        assertEquals(41.0, r.get(1).lat[0], 0);
    }

    @Test
    public void copiaDelZipConTope() throws Exception {
        final File d = File.createTempFile("capa", ".json");
        d.delete();
        d.deleteOnExit();
        ProductosCopernicusAcceso.copiar(new ByteArrayInputStream(new byte[1000]), d, 2000);
        assertEquals(1000, d.length());
        final File grande = File.createTempFile("grande", ".json");
        grande.delete();
        try {
            ProductosCopernicusAcceso.copiar(new ByteArrayInputStream(new byte[3000]), grande, 2000);
            assertTrue("debía fallar", false);
        } catch (java.io.IOException esperado) {
            assertFalse(grande.exists());
            assertFalse(new File(grande.getPath() + ".tmp").exists());
        }
    }
}
