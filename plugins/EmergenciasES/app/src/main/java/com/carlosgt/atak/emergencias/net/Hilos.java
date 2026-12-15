package com.carlosgt.atak.emergencias.net;

import android.util.Log;

import java.util.concurrent.ThreadFactory;

/**
 * Threads for the plugin's background work. An error escaping a task (an
 * OutOfMemoryError while parsing a big download, say) ends that thread only: without
 * this, ATAK's default handler would take the whole app down.
 */
public final class Hilos implements ThreadFactory {

    private final String nombre;
    private int n;

    public Hilos(String nombre) {
        this.nombre = nombre;
    }

    @Override
    public synchronized Thread newThread(final Runnable r) {
        // Caught inside the thread's own run(): an UncaughtExceptionHandler alone is not
        // enough, ATAK's crash reporter (ACRA) kills the app right after it (AeroZona,
        // 2026-11-13, emulator). The executor has already replaced this worker.
        final Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    r.run();
                } catch (Throwable e) {
                    try {
                        Log.e("EmergenciasES", "error en " + Thread.currentThread().getName() + ": " + e);
                    } catch (Throwable ignorado) {
                        // sin memoria ni para el log
                    }
                }
            }
        }, "EmergenciasES-" + nombre + "-" + (++n));
        t.setDaemon(true);
        t.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread th, Throwable e) {
                Log.e("EmergenciasES", "error en " + th.getName() + ": " + e, e);
            }
        });
        return t;
    }
}
