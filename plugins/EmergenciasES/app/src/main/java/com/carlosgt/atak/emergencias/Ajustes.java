package com.carlosgt.atak.emergencias;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.atakmap.coremap.filesystem.FileSystemUtils;
import com.carlosgt.atak.emergencias.datos.Capa;
import com.carlosgt.atak.emergencias.datos.Fuente;

import java.io.File;

/**
 * The operator's settings, kept in ATAK's own preferences (the Tool Preferences screen
 * writes them there), and where the plugin keeps its files.
 */
public final class Ajustes {

    public static final String CLAVE_FIRMS = "emergencias_firms_key";
    public static final String CLAVE_AEMET = "emergencias_aemet_key";
    public static final String CLAVE_EBRO = "emergencias_ebro_key";
    public static final String RELAY_URL = "emergencias_relay_url";
    public static final String RELAY_TOKEN = "emergencias_relay_token";
    private static final String ACTIVA = "emergencias_activa_";

    private final SharedPreferences p;

    public Ajustes(Context atakContext) {
        p = PreferenceManager.getDefaultSharedPreferences(atakContext);
    }

    public String claveFirms() {
        return p.getString(CLAVE_FIRMS, "").trim();
    }

    public String claveAemet() {
        return p.getString(CLAVE_AEMET, "").trim();
    }

    public String claveEbro() {
        return p.getString(CLAVE_EBRO, "").trim();
    }

    /** Relay base URL without trailing slash, or "" for direct access. */
    public String relay() {
        String u = p.getString(RELAY_URL, "").trim();
        while (u.endsWith("/"))
            u = u.substring(0, u.length() - 1);
        if (!u.isEmpty() && !u.startsWith("http://") && !u.startsWith("https://"))
            u = "http://" + u;
        // the relay is the only server outside the fixed list
        com.carlosgt.atak.emergencias.net.Red.relay(u);
        return u;
    }

    public String tokenRelay() {
        return p.getString(RELAY_TOKEN, "").trim();
    }

    public boolean activa(Fuente f) {
        // FIRMS starts off: it needs a key. Everything else starts on.
        return p.getBoolean(ACTIVA + f.id, f != Fuente.FOCOS_FIRMS);
    }

    public void activa(Fuente f, boolean on) {
        p.edit().putBoolean(ACTIVA + f.id, on).apply();
    }

    // ------------------------------------------- capas del servidor de la unidad

    private static final String SERVIDOR = "emergencias_srv_";

    /** Apagada hasta que la encienda el operador. */
    public boolean activa(Capa c) {
        return p.getBoolean(SERVIDOR + "activa_" + c.id, false);
    }

    public void activa(Capa c, boolean on) {
        p.edit().putBoolean(SERVIDOR + "activa_" + c.id, on).apply();
    }

    /** Nivel más bajo que se dibuja; 0, todo. */
    public int nivelMinimo(Capa c) {
        return p.getInt(SERVIDOR + "nivel_" + c.id, 0);
    }

    public void nivelMinimo(Capa c, int n) {
        p.edit().putInt(SERVIDOR + "nivel_" + c.id, n).apply();
    }

    /** De qué servidor es el catálogo guardado. */
    public String servidorCatalogo() {
        return p.getString(SERVIDOR + "catalogo_de", "");
    }

    public void servidorCatalogo(String relay) {
        p.edit().putString(SERVIDOR + "catalogo_de", relay).apply();
    }

    private static final String FILTRO_AVISO = "emergencias_filtro_aviso_min";
    private static final String FILTRO_FOCOS = "emergencias_filtro_focos_horas";
    private static final String FILTRO_SISMO = "emergencias_filtro_sismo_mag";
    private static final String FILTRO_RIO = "emergencias_filtro_rio_min";

    public com.carlosgt.atak.emergencias.datos.Filtros filtros() {
        final com.carlosgt.atak.emergencias.datos.Filtros x = new com.carlosgt.atak.emergencias.datos.Filtros();
        x.avisoMin = p.getInt(FILTRO_AVISO, x.avisoMin);
        x.focosHoras = p.getInt(FILTRO_FOCOS, x.focosHoras);
        x.sismoMag = p.getFloat(FILTRO_SISMO, (float) x.sismoMag);
        x.rioMin = p.getInt(FILTRO_RIO, x.rioMin);
        return x;
    }

    public void filtros(com.carlosgt.atak.emergencias.datos.Filtros x) {
        p.edit().putInt(FILTRO_AVISO, x.avisoMin).putInt(FILTRO_FOCOS, x.focosHoras)
                .putFloat(FILTRO_SISMO, (float) x.sismoMag)
                .putInt(FILTRO_RIO, x.rioMin).apply();
    }

    public void registrar(SharedPreferences.OnSharedPreferenceChangeListener l) {
        p.registerOnSharedPreferenceChangeListener(l);
    }

    public void anular(SharedPreferences.OnSharedPreferenceChangeListener l) {
        p.unregisterOnSharedPreferenceChangeListener(l);
    }

    /** atak/tools/emergencias/{sub}, created if missing. */
    public static File carpeta(String sub) {
        final File d = new File(FileSystemUtils.getItem("tools"), "emergencias/" + sub);
        if (!d.isDirectory())
            d.mkdirs();
        return d;
    }
}
