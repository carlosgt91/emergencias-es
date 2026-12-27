package com.carlosgt.atak.emergencias.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.cert.CertificateExpiredException;
import javax.net.ssl.SSLHandshakeException;
import org.junit.After;
import org.junit.Test;

public class RedTest {

    @After
    public void sinRelay() {
        Red.relay("");
    }

    @Test
    public void servidorDeLaListaPorHttps() throws Exception {
        final URL u = Red.permitida(new URL("https://WWW.IGN.ES/web/ign?x=1"));
        assertEquals("https://www.ign.es/web/ign?x=1", u.toString());
    }

    @Test
    public void todasLasCapasEstanEnLaLista() throws Exception {
        for (com.carlosgt.atak.emergencias.datos.Fuente f
                : com.carlosgt.atak.emergencias.datos.Fuente.values())
            for (String u : f.urls("k"))
                Red.permitida(new URL(u));
    }

    @Test
    public void redireccionDeCopernicusAS3() throws Exception {
        Red.permitida(new URL("https://rapidmapping.s3.amazonaws.com/EMSR1/p.zip"));
    }

    @Test
    public void servidorFueraDeLaLista() {
        rechaza("https://evil.example/x");
        rechaza("https://www.ign.es.evil.example/x");
        rechaza("https://metadata.internal/latest/meta-data");
    }

    @Test
    public void httpSoloAlRelay() throws Exception {
        rechaza("http://www.ign.es/x");
        rechaza("http://relay.local:8080/v1/x");
        Red.relay("http://relay.local:8080");
        assertEquals("http://relay.local:8080/v1/x",
                Red.permitida(new URL("http://relay.local:8080/v1/x")).toString());
        // same host, other port: not the relay
        rechaza("http://relay.local:9090/v1/x");
    }

    @Test
    public void mensajesLegibles() {
        assertEquals("certificado del servidor no válido o caducado", Red.explicar(
                new SSLHandshakeException("java.security.cert.CertPathValidatorException: x")));
        assertEquals("certificado del servidor no válido o caducado", Red.explicar(
                new IOException("envoltorio", new CertificateExpiredException("x"))));
        assertEquals("sin conexión o servidor desconocido",
                Red.explicar(new UnknownHostException("www.ign.es")));
        assertEquals("HTTP 503", Red.explicar(new IOException("HTTP 503")));
    }

    private static void rechaza(String url) {
        try {
            Red.permitida(new URL(url));
            fail("debía rechazar " + url);
        } catch (IOException esperado) {
            // ok
        }
    }
}
