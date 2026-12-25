package com.carlosgt.atak.emergencias.datos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Muestras reales del 20-12-2026, recortadas a unas pocas estaciones. */
public class RiosTest {

    /** 2026-12-20 10:40 UTC, 11:40 en la Península. */
    private static final long AHORA = 1797763200000L;

    /** El mismo día, 15:30 en la Península. */
    private static final long TARDE = AHORA + 230 * 60_000L;

    private static byte[] r(String nombre) throws Exception {
        return LectoresTest.recurso(nombre);
    }

    private static Rasgo de(List<Rasgo> l, String id) {
        for (Rasgo r : l)
            if (r.id.equals(id))
                return r;
        throw new AssertionError("falta " + id);
    }

    @Test
    public void cantabrico() throws Exception {
        final List<Rasgo> l = Rios.cantabrico(LectoresTest.texto("chc_nivel.html"),
                LectoresTest.texto("chc_caudal.html"), AHORA);
        assertEquals(6, l.size());
        final Rasgo eo = de(l, "chc-1424");
        assertEquals("Eo en Ribera de Piquín", eo.titulo);
        assertEquals(0, eo.valor, 0);
        assertEquals(Rios.VERDE, eo.color);
        assertEquals(43.2, eo.lat[0], 0.1);
        assertEquals(-7.2, eo.lon[0], 0.1);
        assertTrue(eo.detalle, eo.detalle.contains("Caudal: 12,6 m³/s\n"
                + "Umbrales: amarillo 2,10 m, naranja 2,60 m, rojo 3,50 m"));
        assertTrue(eo.detalle, eo.detalle.contains("Cantábrico (CHC)"));
        assertTrue("hora peninsular", AHORA - eo.tiempoMs >= 0 && AHORA - eo.tiempoMs < 15 * 60_000L);
        assertFalse(eo.detalle, eo.detalle.contains("antigua"));
    }

    /** El color es el que da la propia CHC; con un solo umbral publicado también. */
    @Test
    public void cantabricoUmbrales() throws Exception {
        final List<Rasgo> l = Rios.cantabrico(LectoresTest.texto("chc_nivel.html"), "", AHORA);
        final Rasgo negro = de(l, "chc-1397");
        assertEquals("Negro en Paladeperre · nivel amarillo", negro.titulo);
        assertEquals(Lectores.AMARILLO, negro.color);
        assertTrue(negro.detalle, negro.detalle.contains("amarillo 2,50 m, naranja n/d, rojo n/d"));
        assertTrue(negro.detalle, negro.detalle.contains("Caudal: sin dato"));
        assertEquals(1, de(l, "chc-1377").valor, 0);
        final Rasgo orio = de(l, "chc-1394");
        assertEquals(Rios.GRIS, orio.color);
        assertTrue(orio.detalle, orio.detalle.contains("la CHC no los publica"));
        // seis horas después, la que calla en normal deja de darse por buena
        final List<Rasgo> tarde = Rios.cantabrico(LectoresTest.texto("chc_nivel.html"), "",
                AHORA + 7 * 3600_000L);
        assertTrue(Double.isNaN(de(tarde, "chc-1424").valor));
        assertEquals(1, de(tarde, "chc-1397").valor, 0);
    }

    @Test
    public void segura() throws Exception {
        final List<Rasgo> l = Rios.segura(LectoresTest.texto("chs_cauces.json"));
        assertEquals(5, l.size());
        final Rasgo r = de(l, "chs-01A01A1");
        assertEquals("Río Segura - Contraparada", r.titulo);
        assertEquals(0, r.valor, 0);
        assertEquals(38.00947, r.lat[0], 1e-4);
        assertTrue(r.detalle, r.detalle.startsWith("Nivel: 0,46 m\nCaudal: 7,6 m³/s\n"
                + "Umbrales: amarillo 1,15 m, naranja 1,58 m, rojo 2,18 m\nDesborda a 4,53 m\n"
                + "Municipio: Molina de Segura (Murcia)"));
        assertTrue(r.detalle, r.detalle.contains("no publica la hora"));
        // sin nivel («-») y canal sin umbrales: no se sabe
        assertEquals(Rios.GRIS, de(l, "chs-04A01A1").color);
        assertEquals(Rios.GRIS, de(l, "chs-02C01C1").color);
        final Rasgo rojo = de(Rios.segura(LectoresTest.texto("chs_cauces.json")
                .replace("\"0,46\"", "\"2,18\"")), "chs-01A01A1");
        assertEquals(3, rojo.valor, 0);
    }

    /** El Miño-Sil publica en ISO-8859-1 y con los umbrales del rojo al amarillo. */
    @Test
    public void minoSil() throws Exception {
        final byte[] n = new byte[0];
        final List<Rasgo> l = Rios.leer(Arrays.asList(n, n, n, n, r("chms_resumen.html")), TARDE);
        assertEquals("los dos sensores de Cela son una estación", 4, l.size());
        final Rasgo azumara = de(l, "chms-A002");
        assertEquals("RIO AZÚMARA EN REGUNTILLE", azumara.titulo);
        assertEquals(Rios.VERDE, azumara.color);
        assertEquals(43.1717, azumara.lat[0], 1e-4);
        assertEquals(-7.3742, azumara.lon[0], 1e-4);
        assertEquals(30 * 60_000L, TARDE - azumara.tiempoMs);
        assertTrue(azumara.detalle, azumara.detalle.startsWith("Nivel: 0,48 m\nCaudal: sin dato\n"
                + "Umbrales: amarillo 1,20 m, naranja 1,50 m, rojo 2,50 m\n"
                + "Municipio: Castro de Rei (Lugo)"));
        assertEquals("RIO LABRADA EN FRAGA · nivel amarillo", de(l, "chms-N033").titulo);
        final String alto = new String(r("chms_resumen.html"), "ISO-8859-1");
        assertTrue(alto.contains("0,88"));
        assertEquals("manda el peor brazo", 3, de(Rios.minoSil(alto.replace("0,88", "3,10"),
                TARDE), "chms-A004").valor, 0);
        assertEquals("manda el peor brazo", 3, de(Rios.minoSil(alto.replace("0,77", "3,10"),
                TARDE), "chms-A004").valor, 0);
    }

    @Test
    public void hidrosur() throws Exception {
        final String html = LectoresTest.texto("hidrosur_rios.html");
        final List<Rasgo> l = Rios.hidrosur(html, TARDE);
        assertEquals("sin Darrical ni la fila repetida de Serón", 6, l.size());
        final Rasgo h = de(l, "hs-009R02");
        assertEquals("RÍO HOZGARGANTA (JIMENA)", h.titulo);
        assertEquals(0, h.valor, 0);
        assertEquals(30 * 60_000L, TARDE - h.tiempoMs);
        assertTrue(h.detalle, h.detalle.startsWith("Nivel: 0,47 m\nCaudal: 4,4 m³/s\n"
                + "Umbrales: amarillo 2,00 m, naranja 3,00 m, rojo 4,00 m"));
        final Rasgo piedras = de(l, "hs-307R02"); // caudal -1 y sin umbrales
        assertEquals(Rios.GRIS, piedras.color);
        assertTrue(piedras.detalle, piedras.detalle.contains("Caudal: sin dato"));
        assertEquals(2, de(Rios.hidrosur(html.replace("0,47", "3,20"), TARDE),
                "hs-009R02").valor, 0);
        assertTrue(Double.isNaN(de(Rios.hidrosur(html, TARDE + 7 * 3600_000L),
                "hs-009R02").valor));
    }

    /** Sin cifras de umbral: el aviso es el color de fondo de la lectura. */
    @Test
    public void guadalquivir() throws Exception {
        final String html = LectoresTest.texto("chg_aforos.html");
        final List<Rasgo> l = Rios.guadalquivir(html, TARDE);
        assertEquals(5, l.size());
        final Rasgo villar = de(l, "chg-I15");
        assertEquals(Rios.VERDE, villar.color);
        assertTrue(villar.detalle, villar.detalle.startsWith("Nivel: 0,32 m\nCaudal: 2,76 m³/s\n"
                + "Aviso de la CHG: ninguno\nMunicipio: Écija (Sevilla)\nMedido: "));
        assertEquals("gris: fuera de servicio", Rios.GRIS, de(l, "chg-A66").color);
        final String naranja = html.replace("<span style=\"\">2,76",
                "<span style=\"background-color:Orange\">2,76");
        final Rasgo aviso = de(Rios.guadalquivir(naranja, TARDE), "chg-I15");
        assertEquals(2, aviso.valor, 0);
        assertTrue(aviso.titulo, aviso.titulo.endsWith(" · nivel naranja"));
        assertTrue(aviso.detalle, aviso.detalle.contains("naranja, vigilancia"));
        final String raro = html.replace("<span style=\"\">",
                "<span style=\"background-color:#123456\">");
        assertEquals("un color nuevo no se da por normal", Rios.GRIS,
                de(Rios.guadalquivir(raro, TARDE), "chg-I15").color);
    }

    /** El semáforo coincide con el que calcula el propio SIRA (campo «AH»). */
    @Test
    public void guadiana() throws Exception {
        final List<Rasgo> l = Rios.guadiana(LectoresTest.texto("chgn_niveles.json"), TARDE);
        assertEquals(4, l.size());
        assertEquals("Badén de Bótoa · nivel rojo", porTitulo(l, "Badén de Bótoa").titulo);
        assertEquals(2, porTitulo(l, "Badén Guadajira").valor, 0);
        final Rasgo azuer = porTitulo(l, "Azuer aguas");
        assertEquals(0, azuer.valor, 0);
        assertTrue(azuer.detalle, azuer.detalle.contains("amarillo 0,84 m"));
        assertTrue("hora en UTC", TARDE - azuer.tiempoMs >= 0
                && TARDE - azuer.tiempoMs < 30 * 60_000L);
        assertEquals(Rios.GRIS, porTitulo(l, "Tortillo").color);
    }

    private static Rasgo porTitulo(List<Rasgo> l, String inicio) {
        for (Rasgo r : l)
            if (r.titulo.startsWith(inicio))
                return r;
        throw new AssertionError("falta " + inicio);
    }

    /** Sin umbrales publicados: gris, y en la ficha cuánto ha cambiado el nivel. */
    @Test
    public void cataluna() throws Exception {
        final String json = LectoresTest.texto("aca_rios.json");
        final List<Rasgo> l = Rios.cataluna(json, TARDE);
        assertEquals(2, l.size());
        final Rasgo r = de(l, "aca-01982d59-ab5c-713e-82fa-65f5b4944ba9");
        assertEquals(Rios.GRIS, r.color);
        assertTrue(r.detalle, r.detalle.startsWith("Nivel: 0,34 m\nCambio del nivel: 0,00 m en 1 h, "));
        assertTrue(r.detalle, r.detalle.contains("la ACA no los publica"));
        assertEquals(5 * 60_000L, TARDE - r.tiempoMs);
        assertTrue(r.detalle, r.detalle.contains(" m en 12 h\nCaudal: 1,8 m³/s"));
        final Rasgo crecida = de(Rios.cataluna(json.replace("\"33.806\"", "\"153.8\""), TARDE), r.id);
        assertTrue(crecida.detalle, crecida.detalle.startsWith(
                "Nivel: 1,54 m\nCambio del nivel: +1,20 m en 1 h"));
    }

    @Test
    public void tablasDeEstaciones() {
        assertEquals(100, EstacionesRio.guadiana().size());
        for (String[] c : EstacionesRio.guadiana().values()) {
            assertEquals(c[0], 5, c.length);
            assertTrue(c[0], Rios.num(c[3]) > 37.2 && Rios.num(c[3]) < 40.3);
            assertTrue(c[0], Rios.num(c[4]) > -7.6 && Rios.num(c[4]) < -2);
        }
        assertEquals(84, EstacionesRio.cataluna().size());
        for (String[] c : EstacionesRio.cataluna().values()) {
            assertEquals(c[0], 6, c.length);
            assertTrue(c[0], Rios.num(c[4]) > 40.5 && Rios.num(c[4]) < 42.9);
            assertTrue(c[0], Rios.num(c[5]) > 0.1 && Rios.num(c[5]) < 3.4);
        }
        assertEquals(76, EstacionesRio.minoSil().size());
        for (String[] c : EstacionesRio.minoSil().values()) {
            assertEquals(c[0], 5, c.length);
            assertTrue(c[0], Rios.num(c[3]) > 41.8 && Rios.num(c[3]) < 43.4);
            assertTrue(c[0], Rios.num(c[4]) > -8.9 && Rios.num(c[4]) < -6.2);
        }
        assertEquals(37, EstacionesRio.hidrosur().size());
        for (String[] c : EstacionesRio.hidrosur().values()) {
            assertEquals(c[0], 8, c.length);
            assertTrue(c[0], Rios.num(c[3]) > 36 && Rios.num(c[3]) < 38);
            assertTrue(c[0], Rios.num(c[4]) > -7.5 && Rios.num(c[4]) < -1.6);
            assertTrue(c[0], c[5].isEmpty() || (Rios.num(c[5]) < Rios.num(c[6])
                    && Rios.num(c[6]) < Rios.num(c[7])));
        }
        assertEquals(107, EstacionesRio.guadalquivir().size());
        for (String[] c : EstacionesRio.guadalquivir().values()) {
            assertEquals(c[0], 6, c.length);
            assertTrue(c[0], Rios.num(c[4]) > 36.5 && Rios.num(c[4]) < 39);
            assertTrue(c[0], Rios.num(c[5]) > -6.8 && Rios.num(c[5]) < -2.2);
        }
        for (String[] c : EstacionesRio.cantabrico().values()) {
            assertEquals(c[0], 5, c.length);
            assertTrue(c[0], Rios.num(c[3]) > 42.5 && Rios.num(c[3]) < 43.8);
            assertTrue(c[0], Rios.num(c[4]) > -7.8 && Rios.num(c[4]) < -1.3);
        }
        int con = 0;
        for (Map.Entry<String, String[]> e : EstacionesRio.segura().entrySet()) {
            final String[] c = e.getValue();
            assertEquals(c[0], 10, c.length);
            assertTrue(c[0], Rios.num(c[4]) > 37.2 && Rios.num(c[4]) < 38.8);
            assertTrue(c[0], Rios.num(c[5]) > -2.8 && Rios.num(c[5]) < -0.6);
            if (c[6].isEmpty())
                continue;
            con++;
            assertTrue(c[0], Rios.num(c[6]) < Rios.num(c[7]) && Rios.num(c[7]) < Rios.num(c[8])
                    && Rios.num(c[8]) <= Rios.num(c[9]));
        }
        assertEquals(91, con);
    }

    @Test
    public void unaCuencaCaidaNoTapaLasDemas() throws Exception {
        final byte[] nada = new byte[0], error = "<html>Error</html>".getBytes("UTF-8");
        assertEquals(5 + 6 + 5, Fuente.RIOS.leer(Arrays.asList(r("chd_aforos.json"),
                r("chc_nivel.html"), r("chc_caudal.html"), r("chs_cauces.json")), AHORA).size());
        assertEquals(5 + 5, Fuente.RIOS.leer(Arrays.asList(r("chd_aforos.json"),
                error, nada, r("chs_cauces.json")), AHORA).size());
        Rios.comprobar(1, r("chc_nivel.html"), AHORA);
        Rios.comprobar(2, r("chc_caudal.html"), AHORA);
        for (int i = 0; i < Rios.URLS.length; i++)
            for (byte[] mala : new byte[][] {error, nada, "[]".getBytes("UTF-8")})
                try {
                    Rios.comprobar(i, mala, AHORA);
                    fail("parte " + i + " aceptó una página de error");
                } catch (Exception esperado) {
                    // se conserva el último dato bueno
                }
        assertEquals(Rios.URLS.length, Rios.ZONAS.length);
        assertEquals(Rios.URLS.length, Fuente.RIOS.partes());
    }

    @Test
    public void ebroConClavePropia() throws Exception {
        assertTrue(Rios.urlsEbro("").isEmpty());
        final java.util.List<String> u = Rios.urlsEbro(" a_b-c ");
        assertEquals(5, u.size()); // la API deja cinco por minuto
        for (String x : u) {
            assertTrue(x, x.startsWith(Rios.URLS[Rios.EBRO] + "?senal=A"));
            assertTrue(x, x.endsWith("&inicio=&apikey=a_b-c"));
            assertTrue(x, x.split(",").length <= 100);
        }
        final String dos = "[{\"senal\":\"A002T17NRIO1\",\"fecha\":\"2026-12-22 11:15:00\",\"valor\":4.44},"
                + "{\"senal\":\"A002T65QRIO1\",\"fecha\":\"2026-12-22 11:15:00\",\"valor\":595}]";
        final java.util.List<Rasgo> l = Rios.ebro(dos, 1797934500000L);
        assertEquals(1, l.size());
        assertEquals("che-A002", l.get(0).id);
        assertEquals(1797934500000L, l.get(0).tiempoMs);
        assertTrue(Double.isNaN(l.get(0).valor)); // sin umbrales: en gris
        assertTrue(l.get(0).detalle, l.get(0).detalle.contains("Nivel: 4,44 m\nCaudal: 595,0 m³/s\n"));
    }
}
