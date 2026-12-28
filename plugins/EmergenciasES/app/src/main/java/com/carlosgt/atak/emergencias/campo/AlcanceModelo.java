package com.carlosgt.atak.emergencias.campo;

/**
 * Hasta qué distancia una cámara da píxeles suficientes para detectar, reconocer o identificar
 * (criterios de Johnson). Es el tope geométrico: con niebla, poco contraste o vídeo comprimido
 * se ve bastante menos.
 */
final class AlcanceModelo {

    static final String[] CAMARAS = {"Térmica 640×512, campo 32°", "Térmica 320×256, campo 34°",
            "Visible 1920 px, campo 75°", "Visible con zoom 1920 px, campo 15°"};
    private static final int[] PIXELES = {640, 320, 1920, 1920};
    private static final double[] CAMPO = {32, 34, 75, 15};

    static final String[] OBJETIVOS = {"Persona", "Vehículo"};
    /** Dimensión crítica en metros. */
    private static final double[] TAMANO = {0.75, 2.3};

    static final String[] TAREAS = {"Detecta", "Reconoce", "Identifica"};
    /** Pares de líneas sobre el objetivo, para acertar una de cada dos veces. */
    private static final double[] PARES = {1, 4, 6.4};

    private AlcanceModelo() {
    }

    /** Metros para detectar, reconocer e identificar. */
    static double[] metros(int camara, int objetivo) {
        final double focal = PIXELES[camara] / (2 * Math.tan(Math.toRadians(CAMPO[camara] / 2)));
        final double[] r = new double[PARES.length];
        for (int i = 0; i < r.length; i++)
            r[i] = TAMANO[objetivo] * focal / (2 * PARES[i]);
        return r;
    }
}
