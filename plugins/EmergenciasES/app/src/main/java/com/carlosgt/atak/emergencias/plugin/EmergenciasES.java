package com.carlosgt.atak.emergencias.plugin;

import android.app.AlertDialog;
import android.content.Context;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import com.atak.plugins.impl.PluginContextProvider;
import com.atakmap.android.maps.MapEvent;
import com.atakmap.android.maps.MapEventDispatcher;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.carlosgt.atak.emergencias.Ajustes;
import com.carlosgt.atak.emergencias.campo.ProductosCopernicus;
import com.carlosgt.atak.emergencias.campo.Recorrido;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.mapa.Pintor;
import com.carlosgt.atak.emergencias.mapa.Servicio;
import com.carlosgt.atak.emergencias.ui.Panel;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import gov.tak.api.plugin.IPlugin;
import gov.tak.api.plugin.IServiceController;
import gov.tak.api.ui.IHostUIService;
import gov.tak.api.ui.Pane;
import gov.tak.api.ui.PaneBuilder;
import gov.tak.api.ui.ToolbarItem;
import gov.tak.api.ui.ToolbarItemAdapter;
import gov.tak.platform.marshal.MarshalManager;

/**
 * Plugin lifecycle. Everything that must keep running (layer refresh, perimeter
 * recording) belongs to this object, not to the pane.
 */
public class EmergenciasES implements IPlugin {

    private static final String TAG = "EmergenciasES";
    private static final String PREFS_KEY = "emergencias_es_prefs";

    private final IServiceController serviceController;
    private Context pluginContext;
    private final IHostUIService uiService;
    private final ToolbarItem toolbarItem;
    private Pane pane;
    private Panel panel;

    private MapView mapView;
    private Ajustes ajustes;
    private Pintor pintor;
    private Servicio servicio;
    private Recorrido recorrido;
    private ExecutorService trabajo;

    private final MapEventDispatcher.MapEventDispatchListener alPulsar =
            new MapEventDispatcher.MapEventDispatchListener() {
                @Override
                public void onMapEvent(MapEvent event) {
                    final MapItem it = event.getItem();
                    if (MapEvent.ITEM_REMOVED.equals(event.getType())) {
                        if (it != null)
                            com.carlosgt.atak.emergencias.campo.Buscadas.alBorrar(mapView, it);
                        return;
                    }
                    if (it == null || !it.getMetaBoolean(Pintor.META, false))
                        return;
                    detalle(it.getTitle(), it.getMetaString(Pintor.META_DETALLE, ""));
                }
            };

    public EmergenciasES(IServiceController serviceController) {
        this.serviceController = serviceController;
        final PluginContextProvider ctxProvider = serviceController
                .getService(PluginContextProvider.class);
        if (ctxProvider != null) {
            pluginContext = ctxProvider.getPluginContext();
            pluginContext.setTheme(R.style.ATAKPluginTheme);
        }
        uiService = serviceController.getService(IHostUIService.class);
        toolbarItem = new ToolbarItem.Builder(
                pluginContext.getString(R.string.app_name),
                MarshalManager.marshal(
                        pluginContext.getResources().getDrawable(R.drawable.ic_toolbar),
                        android.graphics.drawable.Drawable.class,
                        gov.tak.api.commons.graphics.Bitmap.class))
                .setListener(new ToolbarItemAdapter() {
                    @Override
                    public void onClick(ToolbarItem item) {
                        mostrarPanel();
                    }
                }).setIdentifier(pluginContext.getPackageName())
                .build();
    }

    @Override
    public void onStart() {
        mapView = MapView.getMapView();
        ajustes = new Ajustes(mapView.getContext());
        pintor = new Pintor(mapView, "android.resource://" + contextoPlugin().getPackageName()
                + "/" + com.carlosgt.atak.emergencias.plugin.R.drawable.ic_launcher);
        trabajo = Executors.newSingleThreadExecutor(
                new com.carlosgt.atak.emergencias.net.Hilos("trabajo"));
        servicio = new Servicio(pintor, ajustes);
        servicio.arrancar();
        recorrido = new Recorrido(mapView, pintor.grupo("Recorrido"));
        mapView.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_CLICK, alPulsar);
        mapView.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_REMOVED, alPulsar);
        recargarCopernicus();
        recargarPuntosAgua();
        registrarPreferencias();
        if (uiService != null)
            uiService.addToolbarItem(toolbarItem);
    }

    @Override
    public void onStop() {
        if (uiService != null) {
            uiService.removeToolbarItem(toolbarItem);
            if (pane != null && uiService.isPaneVisible(pane))
                uiService.closePane(pane);
        }
        if (panel != null)
            panel.cerrar();
        anularPreferencias();
        if (mapView != null) {
            mapView.getMapEventDispatcher().removeMapEventListener(MapEvent.ITEM_CLICK, alPulsar);
            mapView.getMapEventDispatcher().removeMapEventListener(MapEvent.ITEM_REMOVED, alPulsar);
        }
        if (recorrido != null)
            recorrido.cancelar();
        if (servicio != null)
            servicio.parar();
        if (trabajo != null)
            trabajo.shutdownNow();
        if (pintor != null)
            pintor.quitarTodo();
    }

    public Context contextoPlugin() {
        return pluginContext;
    }

    public MapView mapa() {
        return mapView;
    }

    public Ajustes ajustes() {
        return ajustes;
    }

    public Pintor pintor() {
        return pintor;
    }

    public Servicio servicio() {
        return servicio;
    }

    public Recorrido recorrido() {
        return recorrido;
    }

    public ExecutorService trabajo() {
        return trabajo;
    }

    /** Water points downloaded earlier come back on the map at start (offline). */
    private void recargarPuntosAgua() {
        trabajo.execute(new Runnable() {
            @Override
            public void run() {
                final List<Rasgo> r = com.carlosgt.atak.emergencias.campo.PuntosAgua.guardados();
                if (r.isEmpty())
                    return;
                mapView.post(new Runnable() {
                    @Override
                    public void run() {
                        pintor.pintar(com.carlosgt.atak.emergencias.campo.PuntosAgua.GRUPO, r);
                    }
                });
            }
        });
    }

    /** Copernicus maps downloaded earlier come back on the map at start (offline). */
    private void recargarCopernicus() {
        trabajo.execute(new Runnable() {
            @Override
            public void run() {
                for (final String cod : ProductosCopernicus.descargadas()) {
                    try {
                        final List<Rasgo> r = ProductosCopernicus.leer(cod);
                        mapView.post(new Runnable() {
                            @Override
                            public void run() {
                                pintor.pintar("Copernicus " + cod, r);
                            }
                        });
                    } catch (Exception e) {
                        Log.w(TAG, "Copernicus " + cod + ": " + e);
                    }
                }
            }
        });
    }

    private void detalle(String titulo, String texto) {
        final TextView tv = new TextView(mapView.getContext());
        tv.setText(texto);
        tv.setTextIsSelectable(true);
        final int p = (int) (14 * mapView.getContext().getResources().getDisplayMetrics().density);
        tv.setPadding(p, p, p, p);
        final ScrollView sv = new ScrollView(mapView.getContext());
        sv.addView(tv);
        new AlertDialog.Builder(mapView.getContext())
                .setTitle(titulo)
                .setView(sv)
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void mostrarPanel() {
        if (pane == null) {
            panel = new Panel(this);
            pane = new PaneBuilder(panel.vista())
                    .setMetaValue(Pane.RELATIVE_LOCATION, Pane.Location.Default)
                    .setMetaValue(Pane.PREFERRED_WIDTH_RATIO, 0.4D)
                    .setMetaValue(Pane.PREFERRED_HEIGHT_RATIO, 0.5D)
                    .build();
        }
        if (!uiService.isPaneVisible(pane))
            uiService.showPane(pane, null);
    }

    private void registrarPreferencias() {
        try {
            com.atakmap.app.preferences.ToolsPreferenceFragment.register(
                    new com.atakmap.app.preferences.ToolsPreferenceFragment.ToolPreference(
                            pluginContext.getString(R.string.app_name),
                            pluginContext.getString(R.string.prefs_summary),
                            PREFS_KEY,
                            pluginContext.getResources().getDrawable(R.drawable.ic_toolbar),
                            new PreferenciasFragment(pluginContext)));
        } catch (LinkageError | RuntimeException noEnEstaVersion) {
            Log.w(TAG, "no se pudieron registrar las preferencias: " + noEnEstaVersion);
        }
    }

    private void anularPreferencias() {
        try {
            com.atakmap.app.preferences.ToolsPreferenceFragment.unregister(PREFS_KEY);
        } catch (LinkageError | RuntimeException noEnEstaVersion) {
            Log.w(TAG, "no se pudieron quitar las preferencias: " + noEnEstaVersion);
        }
    }
}
