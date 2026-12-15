package com.carlosgt.atak.emergencias.plugin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.preference.Preference;

import com.atakmap.android.preference.PluginPreferenceFragment;
import com.atakmap.android.util.PdfHelper;
import com.atakmap.coremap.filesystem.FileSystemUtils;

/** Pantalla de Emergencias ES en las preferencias de herramientas de ATAK: claves, equipo, relay y manual. */
public class PreferenciasFragment extends PluginPreferenceFragment
        implements Preference.OnPreferenceClickListener {

    // Android vuelve a crear la pantalla con el constructor vacío: el contexto tiene que sobrevivir fuera.
    private static Context contexto;

    public PreferenciasFragment() {
        this(contexto);
    }

    @SuppressLint("ValidFragment")
    public PreferenciasFragment(Context contextoPlugin) {
        super(contextoPlugin, R.xml.preferences);
        contexto = contextoPlugin;
    }

    @Override
    public void onCreate(Bundle estado) {
        super.onCreate(estado);
        Preference manual = findPreference("manual");
        if (manual != null)
            manual.setOnPreferenceClickListener(this);
    }

    @Override
    public boolean onPreferenceClick(Preference preferencia) {
        String destino = FileSystemUtils.getItem("tools/emergencias/Manual Emergencias ES.pdf").getPath();
        PdfHelper.extractAndShow(contexto, getActivity(), "usermanual.pdf", instalado(), destino, true);
        return true;
    }

    /** Fecha de instalación: al cambiar, ATAK vuelve a extraer el manual en vez de abrir el de la versión anterior. */
    private static long instalado() {
        try {
            return contexto.getPackageManager().getPackageInfo(contexto.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return System.currentTimeMillis();
        }
    }

    @Override
    public String getSubTitle() {
        return getSubTitle("Tool Preferences", contexto.getString(R.string.app_name));
    }
}
