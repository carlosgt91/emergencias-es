package com.carlosgt.atak.emergencias.datos;

import com.carlosgt.atak.emergencias.aemet.AemetAlerts;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Every data layer: where it comes from, how often, and how it is read. The relay
 * (relay/relay.py) mirrors the same ids and parts: /v1/{id}_{part}, so the plugin reads
 * the same bytes either way. Keep both lists in step.
 */
public enum Fuente {

    FOCOS_EFFIS("effis_focos", "Focos activos (EFFIS)", 30, false),
    PERIMETROS_EFFIS("effis_perimetros", "Áreas quemadas 30 días (EFFIS)", 180, false),
    FOCOS_FIRMS("firms", "Focos NASA FIRMS", 30, true),
    SISMOS("ign_sismos", "Sismos IGN (10 días)", 10, false),
    COPERNICUS("copernicus", "Activaciones Copernicus EMS", 60, false),
    AVISOS("aemet_avisos", "Avisos AEMET", 15, true),
    DGT("dgt", "Carreteras cortadas y peligros", 10, false),
    /** The id keeps the name of the first basin: settings and relays already use it. */
    RIOS("chd_aforos", "Nivel de los ríos", 15, false),
    EMBALSES("miteco_embalses", "Embalses (boletín semanal)", 720, false);

    /** Peninsula + Balearics, and the Canaries, lon/lat (WFS 1.1.0 MapServer, FIRMS). */
    static final String[] CAJAS = {
            "-10,35.5,5,44", "-18.5,27.5,-13,29.5"
    };
    static final String EFFIS = "https://maps.effis.emergency.copernicus.eu/";
    static final String FIRMS = "https://firms.modaps.eosdis.nasa.gov/api/area/csv/";
    static final String[] SENSORES_FIRMS = {
            "VIIRS_NOAA20_NRT", "VIIRS_NOAA21_NRT", "VIIRS_SNPP_NRT"
    };
    public static final String AEMET_AVISOS = "avisos_cap/ultimoelaborado/area/esp";

    public final String id, titulo;
    public final int minutos;
    /** Needs a personal key when read directly (not through the relay). */
    public final boolean clave;

    Fuente(String id, String titulo, int minutos, boolean clave) {
        this.id = id;
        this.titulo = titulo;
        this.minutos = minutos;
        this.clave = clave;
    }

    /**
     * Direct URLs, one per part. Empty for AEMET (two-step API, see AemetClient) and for
     * FIRMS without a key.
     */
    public List<String> urls(String claveFirms) {
        final List<String> u = new ArrayList<>();
        switch (this) {
            case FOCOS_EFFIS:
                for (String c : CAJAS)
                    u.add(EFFIS + "gwis?service=WFS&version=1.1.0&request=GetFeature"
                            + "&typename=ms:all.hs.today.points"
                            + "&outputFormat=application/json;%20subtype=geojson&bbox=" + c);
                break;
            case PERIMETROS_EFFIS:
                for (String c : CAJAS)
                    u.add(EFFIS + "effis?service=WFS&version=1.1.0&request=GetFeature"
                            + "&typename=ms:modis.ba.poly.month"
                            + "&outputFormat=application/json;%20subtype=geojson&bbox=" + c);
                break;
            case FOCOS_FIRMS:
                if (claveFirms == null || claveFirms.trim().isEmpty())
                    break;
                for (String s : SENSORES_FIRMS)
                    for (String c : CAJAS)
                        u.add(FIRMS + claveFirms.trim() + "/" + s + "/" + c + "/1");
                break;
            case SISMOS:
                u.add("https://www.ign.es/web/resources/sismologia/tproximos/terremotos.js");
                break;
            case COPERNICUS:
                u.add("https://rapidmapping.emergency.copernicus.eu/backend/dashboard-api/"
                        + "public-activations-info/?country=Spain&limit=100");
                break;
            case AVISOS:
                break;
            case DGT:
                Collections.addAll(u, Dgt.URLS);
                break;
            case RIOS:
                Collections.addAll(u, Rios.URLS);
                break;
            case EMBALSES:
                u.add(Embalses.URL);
                break;
        }
        return u;
    }

    /** How many parts the relay serves for this source (its /v1/{id}_{n}). */
    public int partes() {
        switch (this) {
            case FOCOS_EFFIS:
            case PERIMETROS_EFFIS:
                return CAJAS.length;
            case FOCOS_FIRMS:
                return CAJAS.length * SENSORES_FIRMS.length;
            case DGT:
                return Dgt.URLS.length;
            case RIOS:
                return Rios.URLS.length;
            default:
                return 1;
        }
    }

    /** Reads every part; a part that fails to parse is reported, the others kept. */
    public List<Rasgo> leer(List<byte[]> partes, long ahoraMs) throws Exception {
        if (this == RIOS) // the flow of a basin comes in a part of its own
            return Rios.leer(partes, ahoraMs);
        final List<Rasgo> out = new ArrayList<>();
        Exception primero = null;
        for (int k = 0; k < partes.size(); k++) {
            try {
                final List<Rasgo> parte = leerParte(partes.get(k), ahoraMs);
                // Each part numbers its features from 0.
                if (k > 0 && (this == FOCOS_EFFIS || this == PERIMETROS_EFFIS))
                    for (Rasgo r : parte)
                        r.id = r.id + "-p" + k;
                out.addAll(parte);
            } catch (Exception e) {
                if (primero == null)
                    primero = e;
            }
        }
        if (out.isEmpty() && primero != null)
            throw primero;
        return out.size() > Lectores.MAXIMO ? out.subList(0, Lectores.MAXIMO) : out;
    }

    private List<Rasgo> leerParte(byte[] p, long ahoraMs) throws Exception {
        final String s = new String(p, Charset.forName("UTF-8"));
        switch (this) {
            case FOCOS_EFFIS:
                return Lectores.effisFocos(s, ahoraMs);
            case PERIMETROS_EFFIS:
                return Lectores.effisPerimetros(s);
            case FOCOS_FIRMS:
                return Lectores.firms(s, ahoraMs);
            case SISMOS:
                return Lectores.sismos(p, ahoraMs);
            case COPERNICUS:
                return Lectores.copernicus(s, ahoraMs, 60);
            case AVISOS:
                return avisos(p, ahoraMs);
            case DGT:
                return Dgt.rasgos(s, ahoraMs);
            case EMBALSES:
                return Embalses.leer(s);
            default:
                return Collections.emptyList();
        }
    }

    static List<Rasgo> avisos(byte[] tar, long ahoraMs) throws Exception {
        final List<Rasgo> out = new ArrayList<>();
        int n = 0;
        // 0.1.2+: the layer keeps the active warnings as JSON; a 0.1.1 cache still holds the tar
        final List<AemetAlerts.Alert> activos = tar.length > 0 && tar[0] == '['
                ? AemetAlerts.deJson(tar, ahoraMs) : AemetAlerts.activos(tar, ahoraMs);
        for (AemetAlerts.Alert a : activos) {
            for (String poly : a.polygons) {
                final String[] pts = poly.trim().split("\\s+");
                final double[] la = new double[pts.length], lo = new double[pts.length];
                int k = 0;
                for (String pt : pts) {
                    final int c = pt.indexOf(',');
                    if (c < 0)
                        continue;
                    try {
                        la[k] = Double.parseDouble(pt.substring(0, c));
                        lo[k] = Double.parseDouble(pt.substring(c + 1));
                        k++;
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (k > 1 && la[0] == la[k - 1] && lo[0] == lo[k - 1])
                    k--;
                if (k < 3)
                    continue;
                final Rasgo r = Rasgo.poligono("aemet-" + (n++),
                        Arrays.copyOf(la, k), Arrays.copyOf(lo, k));
                r.tiempoMs = a.onsetMs;
                r.valor = a.rank();
                r.color = a.rank() == 3 ? 0xFFE00000 : a.rank() == 2 ? 0xFFFF8C00 : 0xFFFFD700;
                r.titulo = "Aviso " + a.level + ": " + a.phenomenon;
                r.detalle = a.headline + "\n" + a.area + "\n"
                        + "Desde " + Lectores.horaLocal(a.onsetMs)
                        + " hasta " + Lectores.horaLocal(a.expiresMs) + "\n"
                        + (a.description.isEmpty() ? "" : a.description + "\n")
                        + "Fuente: AEMET.";
                out.add(r);
            }
        }
        return out;
    }

    public static Fuente porId(String id) {
        for (Fuente f : values())
            if (f.id.equals(id))
                return f;
        return null;
    }

    @Override
    public String toString() {
        return id.toLowerCase(Locale.ROOT);
    }
}
