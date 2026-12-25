package com.carlosgt.atak.emergencias.net;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/**
 * Sesión de invitado de los visores públicos que la piden: la misma que reciben de su
 * servidor todos los que abren la página, sin cuenta ni datos de nadie. Se pide una por
 * descarga y no se guarda.
 */
final class Invitado {

    private Invitado() {
    }

    /** Nombre y valor de la cabecera que acompaña a la consulta. */
    static String[] cabecera(String visor) throws IOException {
        try {
            if ("sira".equals(visor)) // Confederación Hidrográfica del Guadiana
                return new String[] {"AUTHJWT", new JSONObject(new String(Red.get(
                        "https://siraguadiana.com/backend/security/getProfile#json="
                                + "{\"COD_USUARIO\":\"public\",\"ORIGIN\":\"db\","
                                + "\"APP\":\"VISOR\",\"CASTICKET\":null}"), "UTF-8"))
                        .getString("sesionId")};
            if ("aetr".equals(visor)) // Agència Catalana de l'Aigua
                return new String[] {"Authorization", "Bearer " + new JSONObject(new String(Red.get(
                        "https://api.aetr.aca.gencat.cat/Authorization/public#json="
                                + "{\"username\":\"public\",\"dni\":\"public\","
                                + "\"platform\":\"AETR-VISHID\"}"), "UTF-8"))
                        .getString("accessToken")};
        } catch (JSONException e) {
            throw new IOException("el visor no dio sesión de invitado");
        }
        throw new IOException("visor desconocido: " + visor);
    }
}
