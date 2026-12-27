package com.carlosgt.atak.emergencias.campo;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * A copy of a report's photo with where and when written on it, so the picture still says
 * so once it leaves ATAK. The position is the report's, and the label says so.
 */
final class SelloFoto {

    static final String SUFIJO = "_sellada.jpg";
    private static final int LADO_MAX = 2048;

    private SelloFoto() {
    }

    static boolean esFoto(File f) {
        final String n = f.getName().toLowerCase(Locale.ROOT);
        return (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))
                && !n.endsWith(SUFIJO);
    }

    static File destino(File foto) {
        final String n = foto.getName();
        return new File(foto.getParentFile(), n.substring(0, n.lastIndexOf('.')) + SUFIJO);
    }

    static void sellar(File foto, String[] lineas) throws IOException {
        final BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(foto.getPath(), o);
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > LADO_MAX)
            o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeFile(foto.getPath(), o);
        if (b == null)
            throw new IOException("no se puede leer la foto");
        final int giro = giro(foto);
        final Matrix m = new Matrix();
        m.postRotate(giro);
        Bitmap out = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (!out.isMutable())
            out = out.copy(Bitmap.Config.ARGB_8888, true);

        final Canvas c = new Canvas(out);
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float alto = out.getWidth() / 32f;
        p.setTextSize(alto);
        for (String l : lineas) {
            final float ancho = p.measureText(l);
            if (ancho > out.getWidth() - alto) {
                alto *= (out.getWidth() - alto) / ancho;
                p.setTextSize(alto);
            }
        }
        final float arriba = out.getHeight() - alto * (lineas.length * 1.3f + 0.6f);
        p.setColor(0xB0000000);
        c.drawRect(0, arriba, out.getWidth(), out.getHeight(), p);
        p.setColor(Color.WHITE);
        for (int i = 0; i < lineas.length; i++)
            c.drawText(lineas[i], alto / 2, arriba + alto * (i * 1.3f + 1.3f), p);

        try (OutputStream os = new FileOutputStream(destino(foto))) {
            out.compress(Bitmap.CompressFormat.JPEG, 90, os);
        }
    }

    /** When the camera took it; the file's own date if the picture does not say. */
    static long cuando(File foto) {
        try {
            final String t = new ExifInterface(foto.getPath())
                    .getAttribute(ExifInterface.TAG_DATETIME);
            if (t != null) {
                final Date d = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(t);
                if (d != null)
                    return d.getTime();
            }
        } catch (IOException | ParseException ignored) {
            // no EXIF: fall through
        }
        return foto.lastModified();
    }

    private static int giro(File foto) {
        try {
            switch (new ExifInterface(foto.getPath()).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (IOException e) {
            return 0;
        }
    }
}
