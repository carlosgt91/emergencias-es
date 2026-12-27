package com.carlosgt.atak.emergencias.datos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What each layer shows of what it downloaded, so the map does not fill with noise
 *. Changing a filter redraws from the last data, without downloading.
 * Defaults: AEMET orange and red only, fires of the last 24 h, every earthquake, rivers
 * only above a threshold.
 */
public final class Filtros {

    /** Lowest warning level drawn: 1 yellow, 2 orange, 3 red. */
    public int avisoMin = 2;
    /** Fires younger than this, in hours; 0 = all. */
    public int focosHoras = 24;
    /** Smallest magnitude drawn; 0 = all. */
    public double sismoMag = 0;
    /** Lowest river level drawn: 0 every station, 1 yellow, 2 orange, 3 red. */
    public int rioMin = 1;

    public static final int[] HORAS = {6, 12, 24, 48, 0};
    public static final double[] MAGNITUDES = {0, 2, 3, 4, -1};

    /** The layers that have a filter. */
    public static boolean tiene(Fuente f) {
        return f == Fuente.AVISOS || f == Fuente.SISMOS || f == Fuente.RIOS || esFocos(f);
    }

    static boolean esFocos(Fuente f) {
        return f == Fuente.FOCOS_EFFIS || f == Fuente.FOCOS_FIRMS;
    }

    public List<Rasgo> aplicar(Fuente f, List<Rasgo> todos, long ahoraMs) {
        if (!tiene(f))
            return todos;
        final List<Rasgo> out = new ArrayList<>(todos.size());
        for (Rasgo r : todos)
            if (pasa(f, r, ahoraMs))
                out.add(r);
        return out;
    }

    boolean pasa(Fuente f, Rasgo r, long ahoraMs) {
        if (f == Fuente.AVISOS)
            return Double.isNaN(r.valor) || r.valor >= avisoMin;
        if (f == Fuente.SISMOS)
            return sismoMag < 0 ? r.titulo.contains(Lectores.SENTIDO)
                    : sismoMag == 0 || (!Double.isNaN(r.valor) && r.valor >= sismoMag);
        if (f == Fuente.RIOS)
            return rioMin <= 0 || r.valor >= rioMin;
        if (esFocos(f))
            // a fire with no time is kept: hiding it would hide a real detection
            return focosHoras <= 0 || r.tiempoMs <= 0 || ahoraMs - r.tiempoMs <= focosHoras * 3600_000L;
        return true;
    }

    /** One line for the layer row: what is being shown. */
    public String resumen(Fuente f) {
        if (f == Fuente.AVISOS)
            return avisoMin >= 3 ? "solo rojo" : avisoMin == 2 ? "naranja y rojo" : "todos los niveles";
        if (f == Fuente.SISMOS)
            return sismoMag < 0 ? "solo los sentidos" : sismoMag == 0 ? "todas las magnitudes" : String.format(Locale.US, "M ≥ %.0f", sismoMag);
        if (f == Fuente.RIOS)
            return rioMin <= 0 ? "todas las estaciones" : rioMin == 1 ? "sobre el umbral amarillo"
                    : rioMin == 2 ? "naranja y rojo" : "solo rojo";
        if (esFocos(f))
            return focosHoras <= 0 ? "todas las horas" : "últimas " + focosHoras + " h";
        return "";
    }
}
