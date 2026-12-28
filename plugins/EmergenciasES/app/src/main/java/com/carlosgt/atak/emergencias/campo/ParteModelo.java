package com.carlosgt.atak.emergencias.campo;

/**
 * Text of an incident report and of a search sector's progress. Both travel in the remarks of
 * an ordinary ATAK item, so a terminal without this plugin reads them. Plain Java, tested
 * without a device.
 */
final class ParteModelo {

    static final String[] TIPOS = {"Vía cortada", "Derrumbe", "Inundación", "Víctima",
            "Foco de incendio", "Infraestructura dañada", "Otro"};
    static final String[] ESTADOS = {"ABIERTO", "ATENDIDO", "CERRADO"};
    static final int[] COLORES = {0xFFFF0000, 0xFFFF8C00, 0xFF00C800};

    static final String[] ESTADOS_SECTOR = {"PENDIENTE", "EN CURSO", "REVISADO"};
    static final int[] COLORES_SECTOR = {0xFF00FFFF, 0xFFFFD000, 0xFF00C800};

    private static final String CABECERA = "PARTE · ";
    private static final String ESTADO = "Estado: ";

    private ParteModelo() {
    }

    static String nuevo(String tipo, String nota, String hora, String quien) {
        final String n = nota.trim();
        return CABECERA + tipo + "\n" + ESTADO + ESTADOS[0] + (n.isEmpty() ? "" : "\n" + n)
                + "\n" + hora + " " + quien + ": abierto";
    }

    static final String[] DECLARACION = {"Declarado", "En alerta", "No declarado"};

    /**
     * Aviso METHANE de incidente mayor. Salen siempre las siete letras, para que se vea lo que
     * falta. Empieza como cualquier parte: se le cambia el estado igual.
     *
     * @param bajas P1, P2, P3 y fallecidos; vacío si no se sabe
     */
    static String methane(int declaracion, String lugar, String tipo, String riesgos,
            String accesos, String[] bajas, String servicios, String hora, String quien) {
        return CABECERA + "METHANE\n" + ESTADO + ESTADOS[0]
                + "\nM (incidente mayor): " + DECLARACION[declaracion]
                + "\nE (lugar exacto): " + lugar
                + "\nT (tipo): " + dato(tipo)
                + "\nH (riesgos): " + dato(riesgos)
                + "\nA (accesos): " + dato(accesos)
                + "\nN (bajas): P1 " + dato(bajas[0]) + " · P2 " + dato(bajas[1])
                + " · P3 " + dato(bajas[2]) + " · fallecidos " + dato(bajas[3])
                + "\nE (servicios): " + dato(servicios)
                + "\n" + hora + " " + quien + ": abierto";
    }

    /** Una sola línea, para que lo escrito no suplante a otra letra ni a la línea de estado. */
    private static String dato(String s) {
        final String t = s.replace('\n', ' ').trim();
        return t.isEmpty() ? "sin dato" : t;
    }

    static boolean esParte(String remarks) {
        return remarks != null && remarks.startsWith(CABECERA);
    }

    /**
     * Index in {@code estados} of the first line that is exactly "Estado: X", the one
     * {@link #cambiar} rewrites; 0 if there is none. A note typed later cannot override it.
     */
    static int estado(String remarks, String[] estados) {
        if (remarks == null)
            return 0;
        for (String linea : remarks.split("\n")) {
            for (int i = 0; i < estados.length; i++)
                if (linea.equals(ESTADO + estados[i]))
                    return i;
        }
        return 0;
    }

    /** The remarks with the new state in its line (added if missing) and a history line. */
    static String cambiar(String remarks, String estado, String historia) {
        final StringBuilder b = new StringBuilder();
        boolean puesto = false;
        for (String linea : (remarks == null ? "" : remarks).split("\n")) {
            if (!puesto && linea.startsWith(ESTADO)) {
                linea = ESTADO + estado;
                puesto = true;
            }
            if (b.length() > 0)
                b.append('\n');
            b.append(linea);
        }
        if (!puesto)
            b.append(b.length() > 0 ? "\n" : "").append(ESTADO).append(estado);
        return b.append('\n').append(historia).toString();
    }

    /** Ray casting; the sectors are far too small for the earth's curve to matter. */
    static boolean dentro(double lat, double lon, double[] la, double[] lo) {
        boolean in = false;
        for (int i = 0, j = la.length - 1; i < la.length; j = i++) {
            if ((la[i] > lat) != (la[j] > lat)
                    && lon < (lo[j] - lo[i]) * (lat - la[i]) / (la[j] - la[i]) + lo[i])
                in = !in;
        }
        return in;
    }
}
