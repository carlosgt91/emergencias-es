package com.carlosgt.atak.emergencias.aemet;

import com.carlosgt.atak.emergencias.net.Red;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.Charset;

/**
 * AEMET OpenData, the two-step way it works: the first call (with the user's own key)
 * answers {estado, descripcion, datos, metadatos}, and "datos" is a short-lived URL that
 * holds the actual data. That second document is served in ISO-8859-15, not UTF-8.
 *
 * <p>With a unit relay, it is asked first and answers with the unit's key; the operator's
 * own key, if any, is the fallback and is only ever sent to opendata.aemet.es. Plain Java,
 * no ATAK types.
 */
public final class AemetClient {

    public static final String BASE = "https://opendata.aemet.es/opendata/api/";

    /** The key is missing or AEMET refused it: the pane says so in words. */
    public static class KeyProblem extends IOException {
        public KeyProblem(String m) {
            super(m);
        }
    }

    private final String apiKey, relay, token;

    public AemetClient(String apiKey) {
        this(apiKey, "", "");
    }

    /** @param relay base address of the unit relay, or "" to ask AEMET directly. */
    public AemetClient(String apiKey, String relay, String token) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.relay = relay;
        this.token = token;
    }

    /** The relay did not answer: goes on with the own key, or says what is wrong. */
    private void withoutRelay(IOException e) throws IOException {
        if (hasKey())
            return;
        if ("HTTP 404".equals(e.getMessage()))
            throw new KeyProblem("the relay has no AEMET key");
        throw new IOException("servidor de la unidad: " + Red.explicar(e));
    }

    public boolean hasKey() {
        return !apiKey.isEmpty();
    }

    /** The data document behind one endpoint, decoded. Worker thread only. */
    public String get(String path) throws IOException {
        return get(path, 4 * 1024 * 1024);
    }

    public String get(String path, int maxBytes) throws IOException {
        return decode(getBytes(path, maxBytes));
    }

    /** The data document behind one endpoint, streamed to a file (big documents). */
    public void toFile(String path, File dest, long maxBytes) throws IOException {
        if (!relay.isEmpty()) {
            try {
                Red.aArchivo(relay + "/v1/aemet/" + path, dest, maxBytes, token, true);
                return;
            } catch (IOException e) {
                withoutRelay(e);
            }
        }
        Red.aArchivo(dataUrl(path), dest, maxBytes);
    }

    /** The data document behind one endpoint, as AEMET sent it (a tar for the warnings). */
    public byte[] getBytes(String path, int maxBytes) throws IOException {
        if (!relay.isEmpty()) {
            try {
                return Red.get(relay + "/v1/aemet/" + path, maxBytes, token);
            } catch (IOException e) {
                withoutRelay(e);
            }
        }
        return Red.get(dataUrl(path), maxBytes);
    }

    /** Asks AEMET for an endpoint and returns the one-off URL of its data document. */
    private String dataUrl(String path) throws IOException {
        if (!hasKey())
            throw new KeyProblem("no AEMET key");
        final String url = BASE + path + (path.contains("?") ? "&" : "?") + "api_key="
                + URLEncoder.encode(apiKey, "UTF-8");
        final byte[] first;
        try {
            first = Red.get(url);
        } catch (IOException e) {
            final String m = String.valueOf(e.getMessage());
            if (m.contains("401") || m.contains("403"))
                throw new KeyProblem("AEMET refused the key");
            throw e;
        }
        if (first.length == 0)
            throw new KeyProblem("AEMET answered nothing (key not valid?)");
        final JSONObject head;
        try {
            head = new JSONObject(decode(first));
        } catch (Exception e) {
            throw new IOException("AEMET answer not readable");
        }
        final int estado = head.optInt("estado", 0);
        if (estado == 401)
            throw new KeyProblem(head.optString("descripcion", "AEMET refused the key"));
        if (estado != 200)
            throw new IOException("AEMET " + estado + ": " + head.optString("descripcion", ""));
        final String datos = head.optString("datos", "");
        if (datos.isEmpty())
            throw new IOException("AEMET gave no data URL");
        return datos;
    }

    /**
     * AEMET declares ISO-8859-15 for the data documents. Valid UTF-8 is taken as UTF-8
     * (some endpoints have switched), anything else as ISO-8859-15.
     */
    static String decode(byte[] b) {
        final java.nio.charset.CharsetDecoder d = Charset.forName("UTF-8").newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
        try {
            return d.decode(java.nio.ByteBuffer.wrap(b)).toString();
        } catch (java.nio.charset.CharacterCodingException notUtf8) {
            return new String(b, Charset.forName("ISO-8859-15"));
        }
    }
}
