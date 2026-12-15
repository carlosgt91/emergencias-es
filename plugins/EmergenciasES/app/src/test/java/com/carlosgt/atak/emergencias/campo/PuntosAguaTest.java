package com.carlosgt.atak.emergencias.campo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.carlosgt.atak.emergencias.datos.Rasgo;

import org.junit.Test;

import java.util.List;

public class PuntosAguaTest {

    @Test
    public void clasificaYDescribe() throws Exception {
        final String json = "{\"elements\":["
                + "{\"type\":\"node\",\"id\":1,\"lat\":38.97,\"lon\":-0.18,\"tags\":{\"emergency\":\"fire_hydrant\","
                + "\"fire_hydrant:type\":\"pillar\",\"fire_hydrant:diameter\":\"100\",\"ref\":\"H-12\"}},"
                + "{\"type\":\"way\",\"id\":2,\"center\":{\"lat\":38.96,\"lon\":-0.17},\"tags\":{\"emergency\":\"fire_water_pond\",\"water_volume\":\"500\"}},"
                + "{\"type\":\"node\",\"id\":3,\"lat\":38.95,\"lon\":-0.16,\"tags\":{\"aeroway\":\"helipad\",\"name\":\"Hospital\"}},"
                + "{\"type\":\"way\",\"id\":4,\"center\":{\"lat\":38.94,\"lon\":-0.15},\"tags\":{\"amenity\":\"fire_station\",\"name\":\"Parque de Gandia\"}},"
                + "{\"type\":\"node\",\"id\":5,\"lat\":38.93,\"lon\":-0.14,\"tags\":{\"amenity\":\"bench\"}},"
                + "{\"type\":\"way\",\"id\":6,\"tags\":{\"emergency\":\"water_tank\"}}"
                + "]}";
        final List<Rasgo> r = PuntosAgua.leer(json);
        assertEquals(4, r.size()); // bench and the tank without position left out
        assertEquals("Hidrante · H-12", r.get(0).titulo);
        assertEquals(PuntosAgua.ROJO, r.get(0).color);
        assertTrue(r.get(0).detalle.contains("Tipo: pillar"));
        assertTrue(r.get(0).detalle.contains("Diámetro (mm): 100"));
        assertTrue(r.get(0).detalle.contains("ODbL"));
        assertEquals(38.96, r.get(1).lat[0], 1e-9); // way: its centre
        assertTrue(r.get(1).detalle.contains("Volumen: 500"));
        assertEquals("Helisuperficie · Hospital", r.get(2).titulo);
        assertEquals(PuntosAgua.VERDE, r.get(2).color);
        assertEquals("Parque de bomberos · Parque de Gandia", r.get(3).titulo);
    }

    @Test
    public void consultaYServidores() {
        final String q = PuntosAgua.consulta(38.95, -0.2, 39.0, -0.15);
        assertTrue(q.contains("(38.95000,-0.20000,39.00000,-0.15000)"));
        assertTrue(q.contains("fire_hydrant") && q.contains("helipad") && q.contains("fire_station"));
        assertTrue(PuntosAgua.OVERPASS.length >= 2);
        assertTrue(PuntosAgua.url(PuntosAgua.OVERPASS[0], 1, 2, 3, 4).startsWith("https://"));
        assertEquals("http://relay.local:8080/v1/puntosagua?bbox=38.95000,-0.20000,39.00000,-0.15000",
                PuntosAgua.urlRelay("http://relay.local:8080/", new double[] {
                        38.95, -0.2, 39.0, -0.15
                }));
    }
}
