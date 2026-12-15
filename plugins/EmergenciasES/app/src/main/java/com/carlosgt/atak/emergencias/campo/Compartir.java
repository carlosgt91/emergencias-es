package com.carlosgt.atak.emergencias.campo;

import android.util.Log;

import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.android.importexport.CotEventFactory;
import com.atakmap.android.maps.MapItem;
import com.atakmap.coremap.cot.event.CotEvent;

/** Sends what the operator created to everyone on the network, as ATAK would. */
public final class Compartir {

    private Compartir() {
    }

    public static void aTodos(MapItem item) {
        try {
            final CotEvent ev = CotEventFactory.createCotEvent(item);
            if (ev != null && ev.isValid())
                CotMapComponent.getExternalDispatcher().dispatch(ev);
        } catch (RuntimeException e) {
            Log.w("EmergenciasES", "no se pudo compartir " + item.getUID() + ": " + e);
        }
    }
}
