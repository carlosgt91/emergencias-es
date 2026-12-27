package com.carlosgt.atak.emergencias.net;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLException;

/**
 * HTTP GET with timeouts and a size cap, nothing else (a URL ending in "#post=form" sends
 * that form instead, for the services that only answer to POST). Only the servers in
 * {@link #SERVIDORES} over https, plus the unit relay set in the preferences (the only
 * one allowed over plain http). Every hop of a redirect is checked against the same
 * list, and the host used to connect is always the one from the list, never the one
 * that came in the URL. Plain Java, no ATAK types, worker thread only.
 */
public final class Red {

    public static final int MAX_POR_DEFECTO = 16 * 1024 * 1024;
    private static final String AGENTE = "EmergenciasES-ATAK/0.1.1";

    /** Every server the plugin talks to, besides the relay. */
    static final String[] SERVIDORES = {
            "maps.effis.emergency.copernicus.eu",
            "firms.modaps.eosdis.nasa.gov",
            "www.ign.es",
            "rapidmapping.emergency.copernicus.eu",
            // Copernicus EMS product downloads redirect here
            "rapidmapping.s3.amazonaws.com",
            "opendata.aemet.es",
            "nap.dgt.es",
            "datos.chduero.es",
            "visor.saichcantabrico.es",
            "saihweb.chsegura.es",
            "saih.chminosil.es",
            "www.redhidrosurmedioambiente.es",
            "www.chguadalquivir.es",
            "siraguadiana.com",
            "aplicacions.aca.gencat.cat",
            "www.saihebro.com",
            "servicios.idee.es",
            "services-eu1.arcgis.com",
            "static.lauegi.report",
            "overpass-api.de",
            "overpass.private.coffee",
            "overpass.kumi.systems",
    };

    /** Host and port of the configured relay, or null when there is none. */
    private static volatile String relayHost;
    private static volatile int relayPuerto = -1;

    private Red() {
    }

    /** Called with the relay base URL from the preferences ("" for none). */
    public static void relay(String base) {
        try {
            if (base == null || base.isEmpty()) {
                relayHost = null;
                return;
            }
            final URL u = new URL(base);
            relayPuerto = u.getPort();
            relayHost = u.getHost().toLowerCase(Locale.ROOT);
        } catch (IOException e) {
            relayHost = null;
        }
    }

    /** The relay token goes to the relay only, also after a redirect to another allowed host. */
    static boolean esRelay(URL u) {
        final String r = relayHost;
        return r != null && r.equalsIgnoreCase(u.getHost()) && u.getPort() == relayPuerto;
    }

    /**
     * The URL to connect to, rebuilt with the host taken from the allow list, or an
     * exception when the host is not on it. Plain http only to the relay.
     */
    static URL permitida(URL u) throws IOException {
        final String proto = u.getProtocol();
        final String host = u.getHost().toLowerCase(Locale.ROOT);
        for (String s : SERVIDORES) {
            if (s.equals(host)) {
                if (!"https".equals(proto))
                    throw new IOException("solo https: " + s);
                return new URL("https", s, u.getPort(), u.getFile());
            }
        }
        final String r = relayHost;
        if (r != null && r.equals(host) && u.getPort() == relayPuerto
                && ("https".equals(proto) || "http".equals(proto)))
            return new URL(proto, r, relayPuerto, u.getFile());
        throw new IOException("servidor no permitido: " + host);
    }

    /** A short, readable reason for a failed download, for the panel. */
    public static String explicar(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnknownHostException)
                return "sin conexión o servidor desconocido";
            if (t instanceof SocketTimeoutException)
                return "el servidor no responde";
            if (t instanceof CertificateException || t instanceof SSLException)
                return "certificado del servidor no válido o caducado";
        }
        final String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    public static byte[] get(String url) throws IOException {
        return get(url, MAX_POR_DEFECTO, null);
    }

    public static byte[] get(String url, int max) throws IOException {
        return get(url, max, null);
    }

    /**
     * Options can follow the URL: "#post=" a form to send, "#json=" a JSON body to send,
     * "#cookie=" a fixed cookie some sites ask for (the language) and "#sesion=" the guest
     * session of a public viewer ({@link Invitado}).
     *
     * @param token sent as "Authorization: Bearer" when not empty (relay only).
     */
    public static byte[] get(String url, int max, String token) throws IOException {
        final String json = opcion(url, "json");
        final String cuerpo = json != null ? json : opcion(url, "post");
        final String cookie = opcion(url, "cookie");
        final String sesion = opcion(url, "sesion");
        final String[] invitado = sesion == null ? null : Invitado.cabecera(sesion);
        final int almohadilla = url.indexOf('#');
        String actual = almohadilla < 0 ? url : url.substring(0, almohadilla);
        for (int saltos = 0; saltos < 5; saltos++) {
            final URL u = permitida(new URL(actual));
            final String p = u.getProtocol();
            final HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", AGENTE);
            c.setRequestProperty("Accept-Encoding", "gzip");
            if (token != null && !token.isEmpty() && esRelay(u))
                c.setRequestProperty("Authorization", "Bearer " + token);
            if (cookie != null && saltos == 0)
                c.setRequestProperty("Cookie", cookie);
            if (invitado != null && saltos == 0)
                c.setRequestProperty(invitado[0], invitado[1]);
            if (json != null && saltos == 0)
                c.setRequestProperty("Content-Type", "application/json");
            try {
                if (cuerpo != null && saltos == 0) {
                    c.setDoOutput(true); // POST, a form unless it says otherwise
                    try (java.io.OutputStream out = c.getOutputStream()) {
                        out.write(cuerpo.getBytes("UTF-8"));
                    }
                }
                final int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    final String loc = c.getHeaderField("Location");
                    if (loc == null)
                        throw new IOException("HTTP " + code + " sin destino");
                    final URL sig = new URL(u, loc);
                    // never downgrade an https request (e.g. S3 product links)
                    if ("https".equals(p) && !"https".equals(sig.getProtocol()))
                        throw new IOException("redirección insegura");
                    actual = sig.toString();
                    continue;
                }
                if (code != 200)
                    throw new IOException("HTTP " + code);
                InputStream in = c.getInputStream();
                if ("gzip".equalsIgnoreCase(c.getContentEncoding()))
                    in = new GZIPInputStream(in);
                try (InputStream cerrar = in) {
                    return leer(cerrar, max);
                }
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("demasiadas redirecciones");
    }

    /** The value of "#name=" after the URL, up to the next "#", or null. */
    static String opcion(String url, String nombre) {
        final int i = url.indexOf('#' + nombre + '=');
        if (i < 0)
            return null;
        final int desde = i + nombre.length() + 2, hasta = url.indexOf('#', desde);
        return hasta < 0 ? url.substring(desde) : url.substring(desde, hasta);
    }

    /** Downloads to a file (large products), atomically, with the same rules as get(). */
    public static void aArchivo(String url, File destino, long max) throws IOException {
        aArchivo(url, destino, max, null, false);
    }

    /**
     * Streams a URL to a file. {@code httpLocal} allows plain http, for the unit relay on
     * the local network only; {@code token} goes as "Authorization: Bearer".
     */
    public static void aArchivo(String url, File destino, long max, String token,
            boolean httpLocal) throws IOException {
        String actual = url;
        for (int saltos = 0; saltos < 5; saltos++) {
            final URL u = permitida(new URL(actual));
            final String proto = u.getProtocol();
            if (!"https".equals(proto) && !(httpLocal && saltos == 0))
                throw new IOException("solo https");
            final HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", AGENTE);
            if (token != null && !token.isEmpty() && esRelay(u))
                c.setRequestProperty("Authorization", "Bearer " + token);
            try {
                final int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    final String loc = c.getHeaderField("Location");
                    if (loc == null)
                        throw new IOException("HTTP " + code + " sin destino");
                    actual = new URL(u, loc).toString();
                    continue;
                }
                if (code != 200)
                    throw new IOException("HTTP " + code);
                final File tmp = new File(destino.getPath() + ".tmp");
                long total = 0;
                try (InputStream in = c.getInputStream();
                        java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                    final byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > max) {
                            out.close();
                            tmp.delete();
                            throw new IOException("archivo mayor de " + (max >> 20) + " MB");
                        }
                        out.write(buf, 0, n);
                    }
                }
                if (!tmp.renameTo(destino))
                    throw new IOException("no se pudo guardar " + destino.getName());
                return;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("demasiadas redirecciones");
    }

    public static byte[] leer(InputStream in, int max) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (out.size() + n > max)
                throw new IOException("respuesta mayor de " + (max / (1024 * 1024)) + " MB");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** A gzip file on disk, inflated. */
    public static byte[] leerGz(File f) throws IOException {
        try (InputStream in = new GZIPInputStream(new FileInputStream(f))) {
            return leer(in, 64 * 1024 * 1024);
        }
    }
}
