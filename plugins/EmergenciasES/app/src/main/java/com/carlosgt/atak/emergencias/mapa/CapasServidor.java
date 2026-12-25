package com.carlosgt.atak.emergencias.mapa;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.datos.Capa;
import com.carlosgt.atak.emergencias.datos.Fuente;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.net.Red;

import org.json.JSONException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Las capas que ofrece el servidor de la unidad en su catálogo ({@link Capa}), además de las
 * propias del plugin. Empiezan apagadas: las enciende el operador. El catálogo y el último
 * dato de cada una se guardan, para que sigan en el mapa sin conexión.
 */
public final class CapasServidor {

    private static final String TAG = "EmergenciasES";
    private static final long CATALOGO_MS = 10 * 60_000L;
    private static final int MAX = 16 * 1024 * 1024;

    private final Pintor pintor;
    private final Ajustes ajustes;
    private final ExecutorService trabajo;
    private final Runnable avisar;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Map<String, Servicio.Estado> estados = new ConcurrentHashMap<>();
    private final Map<String, List<Rasgo>> ultimos = new ConcurrentHashMap<>();
    private volatile List<Capa> catalogo = Collections.emptyList();
    /** De qué servidor es el catálogo, y cuándo se pidió por última vez. */
    private volatile String servidor = "";
    private volatile long catalogoMs;
    private volatile boolean pidiendo, parado;

    CapasServidor(Pintor pintor, Ajustes ajustes, ExecutorService trabajo, Runnable avisar) {
        this.pintor = pintor;
        this.ajustes = ajustes;
        this.trabajo = trabajo;
        this.avisar = avisar;
    }

    /** Las que se enseñan en el panel: las que no reemplazan a una capa del plugin. */
    public List<Capa> lista() {
        final List<Capa> out = new ArrayList<>();
        for (Capa c : catalogo)
            if (c.sustituye.isEmpty())
                out.add(c);
        return out;
    }

    /** La descripción que da el servidor de una capa del plugin, o null. */
    public Capa deFuente(Fuente f) {
        for (Capa c : catalogo)
            if (c.sustituye.equals(f.id))
                return c;
        return null;
    }

    public Servicio.Estado estado(Capa c) {
        Servicio.Estado e = estados.get(c.id);
        if (e == null) {
            e = new Servicio.Estado();
            estados.put(c.id, e);
        }
        return e;
    }

    /** Hilo de trabajo: lo guardado del servidor configurado, antes de preguntar nada. */
    void desdeDisco() {
        servidor = ajustes.relay();
        if (servidor.isEmpty() || !servidor.equals(ajustes.servidorCatalogo()))
            return;
        try {
            catalogo = validas(leer(fichero("catalogo")));
            for (Capa c : lista())
                if (ajustes.activa(c))
                    deDisco(c);
            avisar.run();
        } catch (IOException | JSONException e) {
            Log.w(TAG, "catálogo guardado: " + e);
        }
    }

    void parar() {
        parado = true;
    }

    /** Cada minuto, o al pulsar «Actualizar»: el catálogo y las capas encendidas que toquen. */
    void revisar(final boolean forzar) {
        final String relay = ajustes.relay();
        final long ahora = System.currentTimeMillis();
        if (!relay.equals(servidor)) {
            servidor = relay;
            catalogoMs = 0;
            cambiar(Collections.<Capa>emptyList());
        }
        if (relay.isEmpty())
            return;
        if (!pidiendo && (forzar || ahora - catalogoMs >= CATALOGO_MS)) {
            pidiendo = true;
            catalogoMs = ahora;
            trabajo.execute(new Runnable() {
                @Override
                public void run() {
                    pedirCatalogo(relay);
                }
            });
        }
        for (final Capa c : lista()) {
            final Servicio.Estado e = estado(c);
            if (!ajustes.activa(c) || e.descargando
                    || (!forzar && ahora - e.intentoMs < c.minutos * 60_000L))
                continue;
            e.descargando = true;
            avisar.run();
            trabajo.execute(new Runnable() {
                @Override
                public void run() {
                    descargar(c, relay);
                }
            });
        }
    }

    private void pedirCatalogo(String relay) {
        try {
            final byte[] datos = Red.get(relay + "/v1/capas", 1024 * 1024, ajustes.tokenRelay());
            final List<Capa> nuevo = validas(datos);
            if (parado || !relay.equals(servidor))
                return;
            guardar(fichero("catalogo"), datos);
            ajustes.servidorCatalogo(relay);
            cambiar(nuevo);
            revisar(false); // las que ya estaban encendidas, sin esperar al minuto siguiente
        } catch (IOException e) {
            // 404: un relay anterior, sin catálogo. Si no contesta, vale el último.
            if ("HTTP 404".equals(e.getMessage()))
                cambiar(Collections.<Capa>emptyList());
            Log.w(TAG, "catálogo: " + e);
        } catch (JSONException e) {
            Log.w(TAG, "catálogo ilegible: " + e);
        } finally {
            pidiendo = false;
        }
    }

    /** Fuera las que se llaman como una del plugin: compartirían grupo en el mapa. */
    private static List<Capa> validas(byte[] json) throws IOException, JSONException {
        final List<Capa> out = new ArrayList<>();
        for (Capa c : Capa.catalogo(new String(json, "UTF-8"))) {
            boolean choca = false;
            for (Fuente f : Fuente.values())
                choca |= c.sustituye.isEmpty() && f.titulo.equals(c.titulo);
            if (!choca)
                out.add(c);
        }
        return out;
    }

    private void cambiar(List<Capa> nuevo) {
        final Set<String> quedan = new HashSet<>();
        for (Capa c : nuevo)
            quedan.add(c.id + '\n' + c.titulo);
        for (final Capa c : lista()) {
            if (quedan.contains(c.id + '\n' + c.titulo))
                continue;
            ultimos.remove(c.id);
            estados.remove(c.id);
            fichero(c.id).delete();
            principal.post(new Runnable() {
                @Override
                public void run() {
                    if (!parado)
                        pintor.quitarGrupo(c.titulo);
                }
            });
        }
        catalogo = nuevo;
        avisar.run();
    }

    public void activar(final Capa c, boolean on) {
        ajustes.activa(c, on);
        if (on) {
            trabajo.execute(new Runnable() {
                @Override
                public void run() {
                    deDisco(c);
                    revisar(false);
                }
            });
        } else {
            ultimos.remove(c.id);
            estados.remove(c.id);
            principal.post(new Runnable() {
                @Override
                public void run() {
                    pintor.vaciar(c.titulo);
                }
            });
            avisar.run();
        }
    }

    /** Ha cambiado el filtro: se pinta otra vez lo último, sin descargar. */
    public void redibujar(Capa c) {
        final List<Rasgo> r = ultimos.get(c.id);
        if (r != null && ajustes.activa(c)) {
            dibujar(c, r);
            avisar.run();
        }
    }

    private void descargar(Capa c, String relay) {
        final Servicio.Estado e = estado(c);
        e.intentoMs = System.currentTimeMillis();
        try {
            final byte[] datos = Red.get(relay + "/v1/capa/" + c.id, MAX, ajustes.tokenRelay());
            poner(c, e, datos, System.currentTimeMillis());
            guardar(fichero(c.id), datos);
            e.error = null;
        } catch (IOException | JSONException ex) {
            Log.w(TAG, "capa " + c.id + ": " + ex);
            e.error = ex instanceof JSONException ? "el servidor ha dado datos ilegibles"
                    : Red.explicar(ex);
        } finally {
            e.descargando = false;
            avisar.run();
        }
    }

    private void deDisco(Capa c) {
        final File f = fichero(c.id);
        if (!f.isFile())
            return;
        try {
            poner(c, estado(c), leer(f), f.lastModified());
            avisar.run();
        } catch (IOException | JSONException e) {
            Log.w(TAG, "capa guardada " + c.id + ": " + e);
        }
    }

    private void poner(Capa c, Servicio.Estado e, byte[] datos, long fecha)
            throws IOException, JSONException {
        final String json = new String(datos, "UTF-8");
        final List<Rasgo> r = Capa.leer(json, System.currentTimeMillis());
        for (Rasgo x : r) // sin chocar con los de otra capa
            x.id = "srv-" + c.id + "-" + x.id;
        final String faltan = Capa.sinActualizar(json);
        e.aviso = faltan.isEmpty() ? null : "sin actualizar: " + faltan;
        e.datosMs = fecha;
        dibujar(c, r);
    }

    private void dibujar(final Capa c, List<Rasgo> todos) {
        ultimos.put(c.id, todos);
        final int minimo = c.porNivel ? ajustes.nivelMinimo(c) : 0;
        final List<Rasgo> ver = new ArrayList<>();
        for (Rasgo r : todos)
            if (minimo <= 0 || r.valor >= minimo)
                ver.add(r);
        final Servicio.Estado e = estado(c);
        e.total = todos.size();
        e.elementos = ver.size();
        e.recortado = todos.size() >= com.carlosgt.atak.emergencias.datos.Lectores.MAXIMO;
        principal.post(new Runnable() {
            @Override
            public void run() {
                if (!parado && ajustes.activa(c))
                    pintor.pintar(c.titulo, ver);
            }
        });
    }

    private static File fichero(String id) {
        return new File(Ajustes.carpeta("cache"), "servidor-" + id + ".json");
    }

    private static byte[] leer(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return Red.leer(in, MAX);
        }
    }

    private static void guardar(File f, byte[] datos) {
        final File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(datos);
        } catch (IOException e) {
            Log.w(TAG, "guardar " + f.getName() + ": " + e);
            return;
        }
        if (!tmp.renameTo(f))
            Log.w(TAG, "no se pudo guardar " + f.getName());
    }
}
