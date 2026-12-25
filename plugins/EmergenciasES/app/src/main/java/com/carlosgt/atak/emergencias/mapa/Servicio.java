package com.carlosgt.atak.emergencias.mapa;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.aemet.AemetClient;
import com.carlosgt.atak.emergencias.datos.Capa;
import com.carlosgt.atak.emergencias.datos.Dgt;
import com.carlosgt.atak.emergencias.datos.Fuente;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.datos.Rios;
import com.carlosgt.atak.emergencias.net.Red;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Keeps every active layer fresh for the life of the plugin (not of a pane or a tool).
 *
 * <p>Offline first: at start each layer is drawn from what is on disk, then refreshed
 * when due. A failed download keeps the last good data on the map and says how old it
 * is. With a relay configured, every part is read from it; if it does not answer, the
 * layers this device can read on its own are read directly, and the panel says so.
 */
public final class Servicio {

    private static final String TAG = "EmergenciasES";

    /** What the panel shows for one layer. */
    public static final class Estado {
        public long datosMs; // when the data on the map was downloaded, 0 = never
        public long intentoMs; // last attempt
        public int elementos; // drawn, after the layer's filter
        public int total; // downloaded
        public String error;
        public String aviso; // what is missing from data that did arrive
        public boolean descargando;
        public boolean recortado;
    }

    private final Pintor pintor;
    private final Ajustes ajustes;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService reloj = Executors.newSingleThreadScheduledExecutor(
            new com.carlosgt.atak.emergencias.net.Hilos("reloj"));
    private final ExecutorService trabajo = Executors.newFixedThreadPool(2,
            new com.carlosgt.atak.emergencias.net.Hilos("fuentes"));
    private final Map<Fuente, Estado> estados = new EnumMap<>(Fuente.class);
    /** Last data of each layer, unfiltered: a filter change redraws without downloading. */
    private final Map<Fuente, List<Rasgo>> ultimos = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<Runnable> oyentes = new CopyOnWriteArrayList<>();
    private volatile boolean parado;
    /** Parts of a layer that did not answer last time, by name. */
    private final Map<Fuente, String> fallosPartes =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** Layers read directly last time because the relay failed, and why. */
    private final Map<Fuente, String> sinRelay =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final CapasServidor capas;

    public Servicio(Pintor pintor, Ajustes ajustes) {
        this.pintor = pintor;
        this.ajustes = ajustes;
        for (Fuente f : Fuente.values())
            estados.put(f, new Estado());
        capas = new CapasServidor(pintor, ajustes, trabajo, new Runnable() {
            @Override
            public void run() {
                avisar();
            }
        });
    }

    /** The layers of the unit's server, besides the plugin's own. */
    public CapasServidor capas() {
        return capas;
    }

    public void arrancar() {
        trabajo.execute(new Runnable() {
            @Override
            public void run() {
                capas.desdeDisco();
                for (Fuente f : Fuente.values())
                    if (ajustes.activa(f))
                        desdeDisco(f);
            }
        });
        reloj.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                revisar(false);
            }
        }, 5, 60, TimeUnit.SECONDS);
    }

    public void parar() {
        parado = true;
        capas.parar();
        reloj.shutdownNow();
        trabajo.shutdownNow();
    }

    public Estado estado(Fuente f) {
        return estados.get(f);
    }

    public void escuchar(Runnable r) {
        oyentes.add(r);
    }

    public void dejar(Runnable r) {
        oyentes.remove(r);
    }

    private void avisar() {
        principal.post(new Runnable() {
            @Override
            public void run() {
                for (Runnable r : oyentes)
                    r.run();
            }
        });
    }

    /** Downloads every active layer that is due (or all of them, when forced). */
    public void revisar(final boolean forzar) {
        capas.revisar(forzar);
        final long ahora = System.currentTimeMillis();
        for (final Fuente f : Fuente.values()) {
            if (!ajustes.activa(f))
                continue;
            final Estado e = estados.get(f);
            if (e.descargando)
                continue;
            if (!forzar && ahora - e.intentoMs < f.minutos * 60000L)
                continue;
            e.descargando = true;
            avisar();
            trabajo.execute(new Runnable() {
                @Override
                public void run() {
                    descargar(f);
                }
            });
        }
    }

    public void activar(final Fuente f, boolean on) {
        ajustes.activa(f, on);
        if (on) {
            trabajo.execute(new Runnable() {
                @Override
                public void run() {
                    desdeDisco(f);
                    revisar(false);
                }
            });
        } else {
            principal.post(new Runnable() {
                @Override
                public void run() {
                    pintor.vaciar(f.titulo);
                }
            });
            final Estado e = estados.get(f);
            e.elementos = 0;
            e.total = 0;
            ultimos.remove(f);
            avisar();
        }
    }

    /** A filter changed: draw the last data again with it (no download). */
    public void redibujar(final Fuente f) {
        final List<Rasgo> r = ultimos.get(f);
        if (r != null && ajustes.activa(f)) {
            dibujar(f, r);
            avisar();
        }
    }

    private void descargar(Fuente f) {
        final Estado e = estados.get(f);
        e.intentoMs = System.currentTimeMillis();
        try {
            final List<byte[]> partes = bajar(f);
            final List<Rasgo> rasgos = f.leer(partes, System.currentTimeMillis());
            guardar(f, partes);
            e.datosMs = System.currentTimeMillis();
            e.error = null;
            e.aviso = aviso(f, partes);
            dibujar(f, rasgos);
        } catch (Exception ex) {
            Log.w(TAG, f.id + ": " + ex);
            e.error = describir(ex);
        } finally {
            e.descargando = false;
            avisar();
        }
    }

    static String describir(Exception ex) {
        if (ex instanceof AemetClient.KeyProblem)
            return "falta la clave de AEMET o no es válida";
        return com.carlosgt.atak.emergencias.net.Red.explicar(ex);
    }

    private List<byte[]> bajar(Fuente f) throws Exception {
        final List<byte[]> partes = new ArrayList<>();
        final String relay = ajustes.relay();
        sinRelay.remove(f);
        if (f == Fuente.DGT)
            return porPartes(f, Dgt.ZONAS);
        if (f == Fuente.RIOS) {
            final byte[] capa = relay.isEmpty() ? null : riosDelServidor(relay);
            if (capa == null)
                return porPartes(f, Rios.ZONAS);
            partes.add(capa);
            return partes;
        }
        if (f == Fuente.AVISOS) {
            // 3-4 MB of CAP files: to a file and read from there one file at a time, never
            // whole in memory (as one byte[] it could run ATAK out of memory)
            final File tar = new File(com.carlosgt.atak.emergencias.Ajustes.carpeta("cache"),
                    "avisos_bruto.tar");
            try {
                boolean hecho = false;
                if (!relay.isEmpty()) {
                    try {
                        Red.aArchivo(relay + "/v1/" + f.id + "_0", tar, 64L << 20,
                                ajustes.tokenRelay(), true);
                        hecho = true;
                    } catch (IOException e) {
                        seguirSinRelay(f, e);
                    }
                }
                if (!hecho)
                    new AemetClient(ajustes.claveAemet()).toFile(Fuente.AEMET_AVISOS, tar,
                            32L << 20);
                partes.add(com.carlosgt.atak.emergencias.aemet.AemetAlerts.aJson(
                        com.carlosgt.atak.emergencias.aemet.AemetAlerts.activos(tar,
                                System.currentTimeMillis())));
                return partes;
            } finally {
                tar.delete();
            }
        }
        if (!relay.isEmpty()) {
            try {
                for (int i = 0; i < f.partes(); i++)
                    partes.add(Red.get(relay + "/v1/" + f.id + "_" + i, 64 * 1024 * 1024,
                            ajustes.tokenRelay()));
                return partes;
            } catch (IOException e) {
                seguirSinRelay(f, e);
                partes.clear();
            }
        }
        final List<String> urls = f.urls(ajustes.claveFirms());
        if (urls.isEmpty())
            throw new IOException("falta la clave de NASA FIRMS (Preferencias)");
        try {
            for (String u : urls)
                partes.add(Red.get(u));
        } catch (IOException e) {
            // what FIRMS answers to a wrong MAP_KEY
            if (f == Fuente.FOCOS_FIRMS && "HTTP 400".equals(e.getMessage()))
                throw new IOException("NASA FIRMS no acepta la clave (Preferencias)");
            throw e;
        }
        return partes;
    }

    /**
     * The relay did not serve a layer: returns when this device can read it directly, or
     * throws the same problem. A 404 (no key for it there, or a relay from before that
     * layer) is not worth telling; anything else shows in the panel.
     */
    private void seguirSinRelay(Fuente f, IOException e) throws IOException {
        if ("HTTP 404".equals(e.getMessage()))
            return;
        if (f.clave && (f == Fuente.FOCOS_FIRMS ? ajustes.claveFirms() : ajustes.claveAemet())
                .isEmpty())
            throw e;
        Log.w(TAG, f.id + ", relay: " + e);
        sinRelay.put(f, Red.explicar(e));
    }

    /** Every basin already read by the server, or null to read them one by one here. */
    private byte[] riosDelServidor(String relay) throws IOException {
        try {
            final byte[] datos = Red.get(relay + "/v1/capa/rios", Red.MAX_POR_DEFECTO,
                    ajustes.tokenRelay());
            final String json = new String(datos, "UTF-8");
            if (Capa.leer(json, System.currentTimeMillis()).isEmpty())
                throw new IOException("sin estaciones");
            fallosPartes.put(Fuente.RIOS, Capa.sinActualizar(json));
            return datos;
        } catch (org.json.JSONException e) {
            seguirSinRelay(Fuente.RIOS, new IOException("datos ilegibles"));
        } catch (IOException e) {
            seguirSinRelay(Fuente.RIOS, e);
        }
        return null;
    }

    /**
     * The roads (DGT, Cataluña, Basque Country) and the rivers (one service per basin). A
     * part that fails keeps its last data and is named in the panel; the layer only fails
     * when none of them answers.
     */
    private List<byte[]> porPartes(Fuente f, String[] zonas) throws Exception {
        final List<byte[]> partes = new ArrayList<>();
        final StringBuilder fallos = new StringBuilder();
        Exception primero = null;
        int bien = 0;
        for (int i = 0; i < zonas.length; i++) {
            try {
                final byte[] parte = f == Fuente.DGT ? carretera(i) : rio(i);
                if (parte == null) { // a basin that needs a key nobody here has
                    partes.add(new byte[0]);
                    continue;
                }
                partes.add(parte);
                bien++;
            } catch (Exception e) {
                Log.w(TAG, f.id + ", " + zonas[i] + ": " + e);
                if (primero == null)
                    primero = e;
                final File a = archivo(f, i);
                byte[] anterior = (f == Fuente.DGT ? "[]" : "").getBytes("UTF-8");
                if (a.isFile())
                    try (InputStream in = new FileInputStream(a)) {
                        anterior = Red.leer(in, 64 * 1024 * 1024);
                    }
                // part 0 may hold the server's layer: the basins read here would be lost
                if (f == Fuente.RIOS && anterior.length > 0 && anterior[0] == '{' && i == 0)
                    anterior = new byte[0];
                partes.add(anterior);
                fallos.append(fallos.length() == 0 ? "" : ", ").append(zonas[i]);
            }
        }
        if (bien == 0)
            throw primero;
        fallosPartes.put(f, fallos.toString());
        return partes;
    }

    private byte[] rio(int i) throws Exception {
        final String relay = ajustes.relay();
        byte[] datos = null;
        if (!relay.isEmpty() && !sinRelay.containsKey(Fuente.RIOS)) {
            try {
                datos = Red.get(relay + "/v1/" + Fuente.RIOS.id + "_" + i, Red.MAX_POR_DEFECTO,
                        ajustes.tokenRelay());
            } catch (IOException e) {
                seguirSinRelay(Fuente.RIOS, e);
            }
        }
        if (datos == null && i == Rios.EBRO) {
            datos = ebro();
            if (datos == null)
                return null;
        }
        if (datos == null)
            datos = Red.get(Rios.URLS[i]);
        Rios.comprobar(i, datos, System.currentTimeMillis());
        return datos;
    }

    /** The Ebro read with this device's own key, its calls joined; null without a key. */
    private byte[] ebro() throws Exception {
        final org.json.JSONArray todo = new org.json.JSONArray();
        for (String u : Rios.urlsEbro(ajustes.claveEbro())) {
            final org.json.JSONArray tanda;
            try {
                tanda = new org.json.JSONArray(new String(Red.get(u), "UTF-8"));
            } catch (org.json.JSONException noSonDatos) {
                // the message of the parser quotes what it read, and that may hold the key
                throw new IOException("el SAIH Ebro no acepta la clave o no da datos");
            }
            for (int i = 0; i < tanda.length(); i++)
                todo.put(tanda.get(i));
        }
        return todo.length() == 0 ? null : todo.toString().getBytes("UTF-8");
    }

    private byte[] carretera(int i) throws Exception {
        // up to 4 MB of XML: to a file and filtered from there, never whole in memory
        final File xml = new File(Ajustes.carpeta("cache"), "dgt_bruto_" + i + ".xml");
        final String relay = ajustes.relay();
        try {
            boolean hecho = false;
            if (!relay.isEmpty() && !sinRelay.containsKey(Fuente.DGT)) {
                try {
                    Red.aArchivo(relay + "/v1/dgt_" + i, xml, 64L << 20, ajustes.tokenRelay(), true);
                    hecho = true;
                } catch (IOException e) {
                    seguirSinRelay(Fuente.DGT, e);
                }
            }
            if (!hecho)
                Red.aArchivo(Dgt.URLS[i], xml, 64L << 20);
            return Dgt.filtrar(xml, i);
        } finally {
            xml.delete();
        }
    }

    /** What a layer of several services lacks, for the panel; null when nothing is missing. */
    private String aviso(Fuente f, List<byte[]> partes) {
        final int n = f == Fuente.DGT ? Dgt.sinSituar(partes, System.currentTimeMillis()) : 0;
        final String sin = n == 0 ? "" : n == 1 ? "1 corte sin coordenadas, fuera del mapa"
                : n + " cortes sin coordenadas, fuera del mapa";
        final String fallos = fallosPartes.get(f);
        final String mal = fallos == null || fallos.isEmpty() ? "" : "sin actualizar: " + fallos;
        final String porque = sinRelay.get(f);
        final String directo = porque == null ? "" : "servidor: " + porque + "; lectura directa";
        final StringBuilder b = new StringBuilder();
        for (String s : new String[] {directo, mal, sin})
            if (!s.isEmpty())
                b.append(b.length() == 0 ? "" : " · ").append(s);
        return b.length() == 0 ? null : b.toString();
    }

    private void dibujar(final Fuente f, List<Rasgo> rasgos) {
        final Estado e = estados.get(f);
        ultimos.put(f, new ArrayList<>(rasgos));
        final List<Rasgo> copia = ajustes.filtros().aplicar(f, rasgos, System.currentTimeMillis());
        e.total = rasgos.size();
        e.elementos = copia.size();
        e.recortado = rasgos.size() >= com.carlosgt.atak.emergencias.datos.Lectores.MAXIMO;
        principal.post(new Runnable() {
            @Override
            public void run() {
                if (!parado && ajustes.activa(f))
                    pintor.pintar(f.titulo, copia);
            }
        });
    }

    // ------------------------------------------------------------ disk cache

    private static File archivo(Fuente f, int i) {
        return new File(Ajustes.carpeta("cache"), f.id + "_" + i + ".bin");
    }

    private void guardar(Fuente f, List<byte[]> partes) {
        try {
            for (int i = 0; i < partes.size(); i++) {
                final File dst = archivo(f, i);
                final File tmp = new File(dst.getPath() + ".tmp");
                try (OutputStream out = new FileOutputStream(tmp)) {
                    out.write(partes.get(i));
                }
                if (!tmp.renameTo(dst))
                    throw new IOException("no se pudo guardar " + dst);
            }
            // a source with fewer parts than before must not reload stale extras
            for (int i = partes.size(); archivo(f, i).exists(); i++)
                archivo(f, i).delete();
        } catch (IOException ex) {
            Log.w(TAG, "caché " + f.id + ": " + ex);
        }
    }

    private void desdeDisco(Fuente f) {
        final List<byte[]> partes = new ArrayList<>();
        long fecha = 0;
        for (int i = 0;; i++) {
            final File a = archivo(f, i);
            if (!a.isFile())
                break;
            try (InputStream in = new FileInputStream(a)) {
                partes.add(Red.leer(in, 64 * 1024 * 1024));
                fecha = Math.max(fecha, a.lastModified());
            } catch (IOException ex) {
                return;
            }
        }
        if (partes.isEmpty())
            return;
        try {
            final List<Rasgo> rasgos = f.leer(partes, System.currentTimeMillis());
            estados.get(f).datosMs = fecha;
            estados.get(f).aviso = aviso(f, partes);
            dibujar(f, rasgos);
            avisar();
        } catch (Exception ex) {
            Log.w(TAG, "caché ilegible " + f.id + ": " + ex);
        }
    }
}
