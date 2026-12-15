package com.carlosgt.atak.emergencias.aemet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;

public class TarTest {

    static byte[] recurso(String n) throws Exception {
        try (InputStream in = TarTest.class.getClassLoader().getResourceAsStream(n)) {
            final ByteArrayOutputStream o = new ByteArrayOutputStream();
            final byte[] b = new byte[8192];
            int k;
            while ((k = in.read(b)) > 0)
                o.write(b, 0, k);
            return o.toByteArray();
        }
    }

    @Test
    public void tarYTarGzPorFlujo() throws Exception {
        final List<byte[]> a = AemetAlerts.entries(recurso("avisos_muestra.tar"));
        assertEquals(3, a.size());
        final List<byte[]> b;
        try (InputStream in = TarTest.class.getClassLoader().getResourceAsStream("avisos_muestra.tar.gz")) {
            b = AemetAlerts.entries(in);
        }
        assertEquals(3, b.size());
        for (int i = 0; i < 3; i++)
            assertArrayEquals(a.get(i), b.get(i));
        assertEquals('<', a.get(0)[0]);
    }
}
