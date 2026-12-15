package com.carlosgt.atak.emergencias.campo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.user.PlacePointTool;
import com.atakmap.coremap.maps.coords.GeoPointMetaData;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/**
 * A worksite / structure mark in the spirit of the INSARAG marking system (Guidelines
 * Vol. II Manual B and Vol. III Annex B26): team, ASR level, date, hazards and victims.
 * It becomes a normal ATAK point at the map centre, with the marking in its remarks, so
 * every ATAK on the network sees it, with or without this plugin.
 *
 * <p>The exact field layout is to be validated with the UME before it is relied on.
 */
public final class Insarag {

    static final String[] ASR = {
            "ASR1 · Evaluación de área amplia",
            "ASR2 · Evaluación de sector",
            "ASR3 · Búsqueda y rescate rápidos",
            "ASR4 · Búsqueda y rescate completos",
            "ASR5 · Cobertura total, búsqueda y recuperación"
    };
    private static final String PREF_EQUIPO = "emergencias_insarag_equipo";

    private Insarag() {
    }

    /** The text written on the structure, as it goes into the marker's remarks. */
    static String marcaje(String equipo, int asr, long ms, String peligros, int vivos,
            int fallecidos, int pendientes, boolean terminado) {
        final String fecha = new SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(new Date(ms));
        final StringBuilder b = new StringBuilder();
        b.append("INSARAG · ").append(equipo.isEmpty() ? "?" : equipo).append('\n');
        b.append(ASR[asr]).append('\n');
        b.append("Fecha: ").append(fecha).append('\n');
        b.append("Peligros: ").append(peligros.isEmpty() ? "ninguno indicado" : peligros).append('\n');
        b.append(String.format(Locale.US, "Víctimas: L-%d  D-%d  pendientes %d", vivos, fallecidos,
                pendientes)).append('\n');
        b.append("Estado: ").append(terminado ? "TERMINADO" : "EN CURSO");
        return b.toString();
    }

    static int color(boolean terminado, String peligros, int pendientes) {
        if (!peligros.isEmpty())
            return Color.RED;
        if (pendientes > 0)
            return 0xFFFF8C00;
        return terminado ? Color.GREEN : Color.YELLOW;
    }

    public static void abrir(final MapView mapView) {
        final Context c = mapView.getContext();
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(c);
        final LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        final int pad = (int) (12 * c.getResources().getDisplayMetrics().density);
        l.setPadding(pad, pad / 2, pad, 0);

        final EditText sitio = campo(l, c, "Lugar de trabajo (p. ej. A-1)", InputType.TYPE_CLASS_TEXT);
        final EditText equipo = campo(l, c, "Equipo", InputType.TYPE_CLASS_TEXT);
        equipo.setText(prefs.getString(PREF_EQUIPO, "ESP-UME"));
        final TextView tAsr = new TextView(c);
        tAsr.setText("Nivel de evaluación");
        l.addView(tAsr);
        final RadioGroup asr = new RadioGroup(c);
        for (int i = 0; i < ASR.length; i++) {
            final RadioButton rb = new RadioButton(c);
            rb.setId(View.generateViewId());
            rb.setText(ASR[i]);
            rb.setTag(i);
            asr.addView(rb);
            if (i == 2)
                rb.setChecked(true);
        }
        l.addView(asr);
        final EditText peligros = campo(l, c, "Peligros (gas, eléctrico, estructura…)",
                InputType.TYPE_CLASS_TEXT);
        final EditText vivos = campo(l, c, "Víctimas vivas rescatadas (L)", InputType.TYPE_CLASS_NUMBER);
        final EditText muertos = campo(l, c, "Fallecidos recuperados (D)", InputType.TYPE_CLASS_NUMBER);
        final EditText pend = campo(l, c, "Víctimas pendientes conocidas", InputType.TYPE_CLASS_NUMBER);
        final CheckBox terminado = new CheckBox(c);
        terminado.setText("Trabajo terminado en esta estructura");
        l.addView(terminado);
        final CheckBox compartir = new CheckBox(c);
        compartir.setText("Enviar a todos al crearla");
        compartir.setChecked(true);
        l.addView(compartir);
        final TextView nota = new TextView(c);
        nota.setText("Se coloca en el centro del mapa (la cruz). Se edita y se envía como "
                + "cualquier punto de ATAK.");
        nota.setAlpha(0.7f);
        l.addView(nota);
        final ScrollView sv = new ScrollView(c);
        sv.addView(l);

        final AlertDialog dlg = new AlertDialog.Builder(c)
                .setTitle("Marca INSARAG")
                .setView(sv)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        final String eq = equipo.getText().toString().trim();
                        prefs.edit().putString(PREF_EQUIPO, eq).apply();
                        int nivel = 2;
                        final View sel = asr.findViewById(asr.getCheckedRadioButtonId());
                        if (sel != null && sel.getTag() instanceof Integer)
                            nivel = (Integer) sel.getTag();
                        final String pel = peligros.getText().toString().trim();
                        final int p = numero(pend);
                        final boolean fin = terminado.isChecked();
                        final String texto = marcaje(eq, nivel, System.currentTimeMillis(), pel,
                                numero(vivos), numero(muertos), p, fin);
                        String id = sitio.getText().toString().trim();
                        if (id.isEmpty())
                            id = "sin nombre";
                        crear(mapView, "INSARAG " + id, texto, color(fin, pel, p),
                                compartir.isChecked());
                    }
                }).show();
        ajustarAlTeclado(dlg);
    }

    static void crear(MapView mapView, String titulo, String texto, int color, boolean compartir) {
        final GeoPointMetaData centro = mapView.getCenterPoint();
        final Marker m = new PlacePointTool.MarkerCreator(centro)
                .setUid(UUID.randomUUID().toString())
                .setType("b-m-p-s-m")
                .setCallsign(titulo)
                .setColor(color)
                .showCotDetails(false)
                .placePoint();
        if (m == null) {
            Toast.makeText(mapView.getContext(), "No se pudo crear la marca", Toast.LENGTH_LONG).show();
            return;
        }
        m.setMetaString("remarks", texto);
        m.persist(mapView.getMapEventDispatcher(), null, Insarag.class);
        if (compartir)
            Compartir.aTodos(m);
        Toast.makeText(mapView.getContext(), titulo + " creada", Toast.LENGTH_SHORT).show();
    }

    /** The dialog shrinks above the keyboard, so the fields and buttons stay reachable. */
    static void ajustarAlTeclado(AlertDialog dlg) {
        if (dlg.getWindow() != null)
            dlg.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** A labelled field: the label stays visible when the field is pre-filled. */
    static EditText campo(LinearLayout l, Context c, String pista, int tipo) {
        final TextView etiqueta = new TextView(c);
        etiqueta.setText(pista);
        etiqueta.setTextSize(12);
        etiqueta.setAlpha(0.7f);
        etiqueta.setPadding(0, (int) (6 * c.getResources().getDisplayMetrics().density), 0, 0);
        l.addView(etiqueta);
        final EditText e = new EditText(c);
        e.setHint(pista);
        e.setInputType(tipo);
        e.setSingleLine(true);
        // in landscape the keyboard would otherwise cover the whole dialog
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
                | android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        l.addView(e);
        return e;
    }

    static int numero(EditText e) {
        try {
            return Math.max(0, Integer.parseInt(e.getText().toString().trim()));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
