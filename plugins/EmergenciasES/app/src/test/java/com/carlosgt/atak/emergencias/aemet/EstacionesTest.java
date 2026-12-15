package com.carlosgt.atak.emergencias.aemet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class EstacionesTest {

    @Test
    public void coordenadasDelInventario() {
        assertEquals(39.8233, AemetWeather.dms("394924N"), 1e-3);
        assertEquals(2.8858, AemetWeather.dms("025309E"), 1e-3);
        assertEquals(-0.1377, AemetWeather.dms("000816W"), 1e-3);
        assertEquals(-17.89, AemetWeather.dms("175324W"), 1e-2);
        assertTrue(Double.isNaN(AemetWeather.dms("")));
        assertTrue(Double.isNaN(AemetWeather.dms("39N")));
    }

    @Test
    public void estacionesMasCercanasPrimero() throws Exception {
        final String inv = "[{\"indicativo\":\"LEJOS\",\"latitud\":\"394924N\",\"longitud\":\"025309E\"},"
                + "{\"indicativo\":\"8058Y\",\"latitud\":\"385701N\",\"longitud\":\"000816W\"},"
                + "{\"indicativo\":\"8057C\",\"latitud\":\"385900N\",\"longitud\":\"001000W\"},"
                + "{\"indicativo\":\"MAL\",\"latitud\":\"x\",\"longitud\":\"y\"}]";
        final List<String> ids = new ArrayList<>();
        final List<double[]> donde = new ArrayList<>();
        AemetWeather.nearestStations(inv, 38.95, -0.137, 3, ids, donde);
        assertEquals(2, ids.size()); // LEJOS is in Mallorca, >60 km
        assertEquals("8058Y", ids.get(0));
        assertEquals("8057C", ids.get(1));
    }

    @Test
    public void decodificaUtf8ELatin() throws Exception {
        assertEquals("Gandía", AemetClient.decode("Gandía".getBytes("UTF-8")));
        assertEquals("Gandía", AemetClient.decode("Gandía".getBytes("ISO-8859-15")));
    }
}
