package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class LectoresTest {

    private static final long AHORA = Lectores.fechaUtc("yyyy-MM-dd HH:mm", "2026-11-10 12:00");

    static byte[] recurso(String nombre) throws Exception {
        try (InputStream in = LectoresTest.class.getClassLoader().getResourceAsStream(nombre)) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0)
                out.write(b, 0, n);
            return out.toByteArray();
        }
    }

    static String texto(String nombre) throws Exception {
        return new String(recurso(nombre), StandardCharsets.UTF_8);
    }

    @Test
    public void firmsViirs() {
        final String csv = "latitude,longitude,bright_ti4,scan,track,acq_date,acq_time,satellite,"
                + "instrument,confidence,version,bright_ti5,frp,daynight\n"
                + "39.5,-0.4,330.1,0.4,0.4,2026-11-10,935,N20,VIIRS,n,2.0NRT,290.2,5.3,D\n"
                + "roto,,,\n"
                + "28.1,-16.5,320.0,0.4,0.4,2026-11-09,0105,N,VIIRS,h,2.0NRT,280.0,2.1,N\n";
        final List<Rasgo> r = Lectores.firms(csv, AHORA);
        assertEquals(2, r.size());
        assertEquals(39.5, r.get(0).lat[0], 1e-9);
        assertEquals(-0.4, r.get(0).lon[0], 1e-9);
        assertEquals(Lectores.ROJO, r.get(0).color); // 2.5 h old
        assertEquals(Lectores.AMARILLO, r.get(1).color); // 35 h
        assertTrue(r.get(0).detalle.contains("normal"));
    }

    @Test
    public void firmsSinClaveDaError() {
        try {
            Lectores.firms("Invalid MAP_KEY.\n", AHORA);
            fail();
        } catch (IllegalArgumentException esperado) {
            assertTrue(esperado.getMessage().contains("Invalid"));
        }
    }

    @Test
    public void effisFocosLonLat() throws Exception {
        final List<Rasgo> r = Lectores.effisFocos(texto("effis_focos.json"), AHORA);
        assertFalse(r.isEmpty());
        for (Rasgo x : r) {
            assertFalse(x.poligono);
            // bbox pedido: lon -10..5, lat 35.5..44
            assertTrue(x.lat[0] >= 35 && x.lat[0] <= 44.5);
            assertTrue(x.lon[0] >= -10.5 && x.lon[0] <= 5.5);
        }
    }

    @Test
    public void effisPerimetrosSoloEspana() throws Exception {
        // fixture: 6 incendios ES y 2 PT de modis.ba.poly.month
        final List<Rasgo> r = Lectores.effisPerimetros(texto("effis_perimetros.json"));
        assertTrue(r.size() >= 6); // MultiPolygon puede dar más de uno por incendio
        for (Rasgo x : r) {
            assertEquals("ES", x.pais);
            assertTrue(x.poligono);
            assertTrue(x.tiempoMs > 0);
            assertTrue(x.titulo.matches("Área quemada [0-9]+ ha"));
            assertTrue(x.detalle.contains("Municipio: "));
            assertTrue(x.latCentro() > 35 && x.latCentro() < 44.5);
        }
    }

    @Test
    public void copernicus() throws Exception {
        final String json = texto("copernicus.json");
        final List<Lectores.Activacion> a = Lectores.activaciones(json);
        assertEquals(33, a.size());
        final Lectores.Activacion emsr935 = a.get(0);
        assertEquals("EMSR935", emsr935.codigo);
        assertEquals("Flood", emsr935.categoria);
        assertEquals(38.816, emsr935.lat, 0.01);
        assertEquals(0.023, emsr935.lon, 0.01);
        // 60 días antes del 10-11: entra EMSR935 (19-10), no las de hace años
        final List<Rasgo> r = Lectores.copernicus(json, AHORA, 60);
        assertTrue(r.size() >= 1 && r.size() < 33);
        assertTrue(r.get(0).titulo.startsWith("EMSR935 Inundación"));
    }

    @Test
    public void productoCopernicusMultiPoligono() throws Exception {
        final List<Rasgo> r = Lectores.productoCopernicus(texto("cems_observed.json"), "p");
        assertEquals(2, r.size());
        assertTrue(r.get(0).poligono);
        assertEquals(Lectores.AZUL, r.get(0).color); // Flood trace
        assertTrue(r.get(0).detalle.contains("Riverine flood"));
        assertTrue(Lectores.capaDeProducto("EMSR935_AOI01_DEL_PRODUCT_observedEventA_v1.json"));
        assertFalse(Lectores.capaDeProducto("EMSR935_AOI01_DEL_PRODUCT_imageFootprintA_v1.json"));
        assertFalse(Lectores.capaDeProducto("EMSR935_AOI01_DEL_PRODUCT_observedEventA_v1.shp"));
    }

    @Test
    public void sismosIgn() throws Exception {
        final List<Rasgo> r = Lectores.sismos(recurso("ign_sismos.xml"), AHORA);
        assertFalse(r.isEmpty());
        final Rasgo primero = r.get(0);
        assertEquals(36.366, primero.lat[0], 1e-6);
        assertEquals(-8.1553, primero.lon[0], 1e-6);
        assertEquals("Sismo M2.8", primero.titulo);
        assertTrue(primero.detalle.contains("GOLFO DE CÁDIZ"));
    }

    @Test
    public void xmlConDoctypeRechazado() {
        final String malo = "<?xml version=\"1.0\"?><!DOCTYPE r [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<rss><channel><item><title>&x;</title></item></channel></rss>";
        try {
            final List<Rasgo> r = Lectores.sismos(malo.getBytes(StandardCharsets.UTF_8), AHORA);
            assertTrue(r.isEmpty());
        } catch (Exception rechazado) {
            // también vale: el parser no admite DOCTYPE
        }
    }

    @Test
    public void geoArea() {
        // cuadrado de ~1 km de lado en Madrid: ~100 ha
        final double[] a = Geo.desplazar(40.4, -3.7, 0, 0);
        final double[] b = Geo.desplazar(40.4, -3.7, 0, 1000);
        final double[] c = Geo.desplazar(40.4, -3.7, 1000, 1000);
        final double[] d = Geo.desplazar(40.4, -3.7, 1000, 0);
        final double[] lat = {
                a[0], b[0], c[0], d[0]
        };
        final double[] lon = {
                a[1], b[1], c[1], d[1]
        };
        assertEquals(100.0, Geo.areaM2(lat, lon) / 10000, 0.5);
        assertEquals(4000.0, Geo.perimetro(lat, lon), 5);
        assertEquals(1000.0, Geo.distancia(a[0], a[1], b[0], b[1]), 1);
    }

    @Test
    public void partesDeFuentes() {
        assertEquals(2, Fuente.FOCOS_EFFIS.urls("").size());
        assertTrue(Fuente.FOCOS_FIRMS.urls("").isEmpty());
        assertEquals(Fuente.FOCOS_FIRMS.partes(), Fuente.FOCOS_FIRMS.urls("abc").size());
        for (Fuente f : Fuente.values())
            if (f != Fuente.AVISOS)
                assertEquals(f.name(), f.partes(), f.urls("k").size());
        assertEquals(Fuente.SISMOS, Fuente.porId("ign_sismos"));
        assertTrue(Arrays.asList(Fuente.values()).size() == 9); // + RIOS, EMBALSES
    }

    @Test
    public void sismosDelMapaDelIgn() throws Exception {
        final String js = "var dias3 = {\"features\":[]};\nvar dias10 = {\"features\":[{\"geometry\":"
                + "{\"coordinates\":[-16.34,28.1]},\"properties\":{\"evid\":\"es1\",\"mag\":\"2.7\","
                + "\"intensidad\":\"   IV   \",\"depth\":\"11\",\"fecha\":\"2026-12-22 16:32:36\","
                + "\"loc\":\"CANARIAS\"}}]};\nvar dias30 = {};";
        final java.util.List<Rasgo> r = Lectores.sismos(js.getBytes("UTF-8"), 0);
        assertEquals(1, r.size());
        assertEquals("Sismo M2.7 · sentido (IV)", r.get(0).titulo);
        assertEquals(28.1, r.get(0).lat[0], 1e-9);
        org.junit.Assert.assertTrue(r.get(0).detalle.contains("Profundidad: 11 km"));
    }

    @Test
    public void rssSinParserXml() throws Exception {
        assertEquals("a<b>&\"'é", Lectores.desescapar("a&lt;b&gt;&amp;&quot;&apos;&#233;"));
        assertEquals("&noexiste;", Lectores.desescapar("&noexiste;"));
        final String rss = "<?xml version=\"1.0\"?><!DOCTYPE r [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<rss><channel><item><title>-Info.terremoto: 09/11/2026 19:57:35</title>"
                + "<description>Se ha producido un terremoto de magnitud 2.8 en SANT JOAN &amp; X en la fecha 09/11/2026 19:57:35</description>"
                + "<link>http://x/?a=1&amp;b=&x;</link><guid>g1</guid>"
                + "<geo:lat>36.366</geo:lat><geo:long>-8.1553</geo:long></item>"
                + "<item><title>sin coordenadas</title></item></channel></rss>";
        final java.util.List<Rasgo> r = Lectores.sismos(rss.getBytes("UTF-8"), 0);
        assertEquals(1, r.size());
        assertEquals(36.366, r.get(0).lat[0], 1e-9);
        assertEquals("Sismo M2.8", r.get(0).titulo);
        org.junit.Assert.assertTrue(r.get(0).detalle.contains("SANT JOAN & X"));
        org.junit.Assert.assertTrue(r.get(0).detalle.contains("http://x/?a=1&b=&x;")); // entity not expanded
    }
}
