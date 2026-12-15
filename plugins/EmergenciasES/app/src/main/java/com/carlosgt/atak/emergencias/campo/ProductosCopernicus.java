package com.carlosgt.atak.emergencias.campo;

import android.util.Log;

import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.datos.Lectores;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.net.Red;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Maps of one Copernicus EMS activation: AOI outlines and the vector layers of every
 * product (flood/fire extent, damage grading), kept on disk so they stay on the map
 * offline and after a restart. Worker thread only, no ATAK types.
 */
public final class ProductosCopernicus {

    static final String API = "https://rapidmapping.emergency.copernicus.eu/backend/";
    static final long MAX_ZIP = 200L * 1024 * 1024;

    /** Progress for the panel. */
    public interface Progreso {
        void paso(String texto);
    }

    private ProductosCopernicus() {
    }

    static File carpeta(String codigo) {
        return Ajustes.carpeta("copernicus/" + codigo);
    }

    /** Activations already on disk. */
    public static List<String> descargadas() {
        final List<String> out = new ArrayList<>();
        final File[] ds = Ajustes.carpeta("copernicus").listFiles();
        if (ds != null)
            for (File d : ds)
                if (d.isDirectory() && new File(d, "detalle.json").isFile())
                    out.add(d.getName());
        java.util.Collections.sort(out);
        return out;
    }

    public static void borrar(String codigo) {
        final File d = carpeta(codigo);
        final File[] fs = d.listFiles();
        if (fs != null)
            for (File f : fs)
                f.delete();
        d.delete();
    }

    /** Downloads the detail and every product it can; returns what to draw. */
    public static List<Rasgo> descargar(String codigo, Progreso p) throws Exception {
        if (!codigo.matches("EMSR[0-9]{1,5}"))
            throw new IOException("código de activación no válido: " + codigo);
        final File dir = carpeta(codigo);
        p.paso("Leyendo " + codigo + "…");
        final byte[] det = Red.get(API + "dashboard-api/public-activations/?code=" + codigo);
        escribir(new File(dir, "detalle.json"), det);
        final List<Lectores.Producto> productos = new ArrayList<>();
        Lectores.aois(new String(det, StandardCharsets.UTF_8), codigo, productos);
        int hechos = 0, fallos = 0;
        for (Lectores.Producto pr : productos) {
            if (pr.seguimiento)
                continue; // monitoring products use another naming; not handled yet
            p.paso(String.format(Locale.US, "Descargando %s %s %s (%d/%d)…", codigo, pr.aoi,
                    pr.tipo, hechos + fallos + 1, productos.size()));
            try {
                producto(codigo, pr, dir);
                hechos++;
            } catch (Exception e) {
                Log.w("EmergenciasES", codigo + " " + pr.aoi + " " + pr.tipo + ": " + e);
                fallos++;
            }
        }
        if (hechos == 0 && !productos.isEmpty())
            p.paso("No se pudo descargar ningún producto de " + codigo + " (solo zonas de interés)");
        return leer(codigo);
    }

    /** Tries v1..v4 of the product's vector package and extracts the drawable layers. */
    static void producto(String codigo, Lectores.Producto pr, File dir) throws Exception {
        IOException ultimo = null;
        for (int v = 1; v <= 4; v++) {
            final String nombre = String.format(Locale.US, "%s_%s_%s_PRODUCT_v%d.zip", codigo,
                    pr.aoi, pr.tipo, v);
            final String url = API + codigo + "/" + pr.aoi + "/" + pr.tipo + "_PRODUCT/" + nombre;
            final File zip = new File(dir, "descarga.zip");
            try {
                Red.aArchivo(url, zip, MAX_ZIP);
            } catch (IOException e) {
                ultimo = e;
                if (String.valueOf(e.getMessage()).contains("HTTP 4"))
                    break; // v1 missing means the product is not published as a package
                continue;
            }
            try {
                extraer(zip, dir);
            } finally {
                zip.delete();
            }
            // v1 is drawn; later versions (corrections) are not looked for yet
            ultimo = null;
            break;
        }
        if (ultimo != null)
            throw ultimo;
    }

    static void extraer(File zip, File dir) throws IOException {
        final String raiz = dir.getCanonicalPath() + File.separator;
        try (ZipFile z = new ZipFile(zip)) {
            final Enumeration<? extends ZipEntry> es = z.entries();
            while (es.hasMoreElements()) {
                final ZipEntry e = es.nextElement();
                // basename only, cleaned: an entry name never chooses where we write
                final String base = nombreSeguro(e.getName());
                if (base == null || e.isDirectory() || !Lectores.capaDeProducto(base)
                        || e.getSize() > MAX_CAPA)
                    continue;
                final File destino = new File(dir, base);
                // and the result must still be inside the activation folder
                if (!destino.getCanonicalPath().startsWith(raiz))
                    continue;
                try (InputStream in = z.getInputStream(e)) {
                    copiar(in, destino, MAX_CAPA);
                } catch (IOException grande) {
                    // that layer only; the rest of the product is still drawn
                    Log.w("EmergenciasES", "capa omitida " + base + ": " + grande.getMessage());
                }
            }
        }
    }

    /** The last path element of a zip entry, with only safe characters, or null. */
    static String nombreSeguro(String entrada) {
        if (entrada == null)
            return null;
        final String base = entrada.substring(Math.max(entrada.lastIndexOf('/'),
                entrada.lastIndexOf('\\')) + 1);
        if (base.isEmpty() || base.equals(".") || base.equals("..")
                || !base.matches("[A-Za-z0-9._ -]{1,200}"))
            return null;
        return base;
    }

    /** Everything on disk for one activation, ready to draw. */
    public static List<Rasgo> leer(String codigo) throws Exception {
        final File dir = carpeta(codigo);
        final List<Rasgo> out = new ArrayList<>();
        final File det = new File(dir, "detalle.json");
        if (det.isFile())
            out.addAll(Lectores.aois(texto(det), codigo, null));
        final File[] fs = dir.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (!Lectores.capaDeProducto(f.getName()))
                    continue;
                try {
                    // one feature at a time: a layer can be tens of MB (ver Entidades)
                    final List<Rasgo> capa = Lectores.productoCopernicus(f, f.getName());
                    for (Rasgo r : capa)
                        r.simplificar(TOLERANCIA_M);
                    out.addAll(capa);
                } catch (Exception e) {
                    Log.w("EmergenciasES", "capa ilegible " + f.getName() + ": " + e);
                }
                if (out.size() >= Lectores.MAXIMO * 2)
                    break;
            }
        }
        ajustar(out, Math.min(MAX_VERTICES / 2, MAX_VERTICES / Math.max(1, descargadas().size())));
        return out;
    }

    /**
     * The outlines follow the satellite's pixels (10 m): EMSR935 has 489,000 vertices, ATAK
     * makes an object of each and the 192 MB heap ran out, again at every start. 5 m is
     * within the pixel and leaves a tenth.
     */
    static final double TOLERANCIA_M = 5;
    /** For all the activations on the device together. */
    static final int MAX_VERTICES = 120000;

    /** Coarser outlines, up to 80 m, until they fit: every feature stays on the map. */
    static void ajustar(List<Rasgo> rs, int max) {
        for (double tol = 2 * TOLERANCIA_M; tol <= 80 && vertices(rs) > max; tol *= 2)
            for (Rasgo r : rs)
                r.simplificar(tol);
    }

    static int vertices(List<Rasgo> rs) {
        int n = 0;
        for (Rasgo r : rs)
            n += r.lat.length;
        return n;
    }

    static String texto(File f) throws IOException {
        try (InputStream in = new java.io.FileInputStream(f)) {
            return new String(Red.leer(in, 64 << 20), StandardCharsets.UTF_8);
        }
    }

    /** A layer bigger than this is not kept (the zip header can say -1: counted while copying). */
    static final long MAX_CAPA = 64L << 20;

    /**
     * Straight to disk through a small buffer, never the whole entry in memory. Over max the
     * partial file is deleted and the layer skipped.
     */
    static void copiar(InputStream in, File destino, long max) throws IOException {
        final File tmp = new File(destino.getPath() + ".tmp");
        long total = 0;
        boolean ok = false;
        try (OutputStream out = new FileOutputStream(tmp)) {
            final byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > max)
                    throw new IOException("capa de más de " + (max >> 20) + " MB: " + destino.getName());
                out.write(buf, 0, n);
            }
            ok = true;
        } finally {
            if (!ok)
                tmp.delete();
        }
        if (!tmp.renameTo(destino)) {
            tmp.delete();
            throw new IOException("no se pudo guardar " + destino.getName());
        }
    }

    static void escribir(File f, byte[] b) throws IOException {
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(b);
        }
    }
}
