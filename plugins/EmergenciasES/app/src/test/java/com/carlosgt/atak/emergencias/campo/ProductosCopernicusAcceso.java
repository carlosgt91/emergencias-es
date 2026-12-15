package com.carlosgt.atak.emergencias.campo;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** Acceso de las pruebas de otro paquete a la copia con tope de ProductosCopernicus. */
public final class ProductosCopernicusAcceso {
    private ProductosCopernicusAcceso() {
    }

    public static void copiar(InputStream in, File destino, long max) throws IOException {
        ProductosCopernicus.copiar(in, destino, max);
    }
}
