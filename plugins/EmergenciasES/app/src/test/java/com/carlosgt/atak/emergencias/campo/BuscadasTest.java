package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class BuscadasTest {

    @Test
    public void csvConPuntoYComaYComaDecimal() {
        final String t = "﻿Nombre;Ref;Latitud;Longitud;Radio_m;Hora;Fuente;Notas\n"
                + "Ana García;B-001;39,4012;-0,4213;150;29/10 21:40;112 AML;\"en coche; vio subir el agua\"\n"
                + "Sin posición;B-002;;;;;;\n"
                + "\n"
                + "Luis;B-003;39.38;-0.43;;;familia;\n";
        final List<Buscadas.Persona> ps = Buscadas.csv(t);
        assertEquals(2, ps.size());
        assertEquals("Ana García", ps.get(0).nombre);
        assertEquals(39.4012, ps.get(0).lat, 1e-9);
        assertEquals(-0.4213, ps.get(0).lon, 1e-9);
        assertEquals(150, ps.get(0).radio, 0);
        assertEquals("en coche; vio subir el agua", ps.get(0).notas);
        assertEquals(0, ps.get(1).radio, 0);
    }

    @Test
    public void csvConComasEnIngles() {
        final List<Buscadas.Persona> ps = Buscadas.csv("name,id,lat,lon,accuracy\nX,7,39.1,-0.2,30\n");
        assertEquals(1, ps.size());
        assertEquals("7", ps.get(0).ref);
        assertEquals(30, ps.get(0).radio, 0);
    }

    @Test
    public void geojson() throws Exception {
        final String g = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"geometry\":{\"type\":\"Point\",\"coordinates\":[-0.42,39.40]},"
                + "\"properties\":{\"ref\":\"B-9\",\"precision\":80,\"fuente\":\"operadora\"}},"
                + "{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[0,0],[1,1]]},\"properties\":{}}]}";
        final List<Buscadas.Persona> ps = Buscadas.geojson(g);
        assertEquals(1, ps.size());
        assertEquals(39.40, ps.get(0).lat, 1e-9);
        assertEquals(80, ps.get(0).radio, 0);
    }

    @Test
    public void nombresYEstados() {
        final Buscadas.Persona p = new Buscadas.Persona();
        p.nombre = "Ana García";
        p.ref = "B-001";
        p.radio = 150;
        assertEquals("Buscada · B-001", Buscadas.callsign(Buscadas.Estado.BUSCADA, p, true));
        assertEquals("Buscada · Ana García (B-001)", Buscadas.callsign(Buscadas.Estado.BUSCADA, p, false));
        assertFalse(Buscadas.notas(p, true).contains("Ana"));
        assertTrue(Buscadas.notas(p, false).contains("Nombre: Ana García"));
        assertTrue(Buscadas.notas(p, true).contains("Incertidumbre: 150 m"));
        assertEquals(Buscadas.Estado.LOCALIZADA, Buscadas.Estado.de("Localizada · B-001"));
        assertNull(Buscadas.Estado.de("Sector B3"));
        assertNull(Buscadas.Estado.de(null));
    }
}
