package com.carlosgt.atak.emergencias.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.carlosgt.atak.emergencias.aemet.AemetClient;
import com.carlosgt.atak.emergencias.aemet.AemetWeather;
import com.carlosgt.atak.emergencias.campo.Cuadricula;
import com.carlosgt.atak.emergencias.campo.Inundables;
import com.carlosgt.atak.emergencias.campo.Insarag;
import com.carlosgt.atak.emergencias.campo.ProductosCopernicus;
import com.carlosgt.atak.emergencias.datos.Capa;
import com.carlosgt.atak.emergencias.campo.Montana;
import com.carlosgt.atak.emergencias.datos.Fuente;
import com.carlosgt.atak.emergencias.datos.Lectores;
import com.carlosgt.atak.emergencias.datos.Rasgo;
import com.carlosgt.atak.emergencias.mapa.Servicio;
import com.carlosgt.atak.emergencias.net.Red;
import com.carlosgt.atak.emergencias.plugin.EmergenciasES;
import com.carlosgt.atak.emergencias.plugin.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The plugin's pane: layers on/off with their state, field tools and Copernicus maps.
 * Views are built on the plugin context; every dialog on the MapView context.
 */
public final class Panel {

    private final EmergenciasES app;
    private final Context pc;
    private final MapView mv;
    private final LinearLayout raiz;
    private final ScrollView vista;
    private final Runnable refrescar = new Runnable() {
        @Override
        public void run() {
            construir();
        }
    };

    /** Tab on screen: 0 layers, 1 tools, 2 settings and products. Kept while the plugin lives. */
    private static int pestana;
    /** Layers whose filters and legend are unfolded. */
    private static final java.util.Set<String> abiertas = new java.util.HashSet<>();

    private final LinearLayout marco;
    private final LinearLayout pestanas;

    public Panel(EmergenciasES app) {
        this.app = app;
        this.pc = app.contextoPlugin();
        this.mv = app.mapa();
        marco = new LinearLayout(pc);
        marco.setOrientation(LinearLayout.VERTICAL);
        pestanas = new LinearLayout(pc);
        pestanas.setOrientation(LinearLayout.HORIZONTAL);
        marco.addView(pestanas);
        vista = new ScrollView(pc);
        raiz = new LinearLayout(pc);
        raiz.setOrientation(LinearLayout.VERTICAL);
        final int p = dp(6);
        raiz.setPadding(p, p, p, p);
        vista.addView(raiz);
        marco.addView(vista, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        app.servicio().escuchar(refrescar);
        app.recorrido().alCambiar(refrescar);
        construir();
    }

    public View vista() {
        return marco;
    }

    public void cerrar() {
        app.servicio().dejar(refrescar);
        app.recorrido().alCambiar(null);
    }

    private int dp(int v) {
        return (int) (v * pc.getResources().getDisplayMetrics().density);
    }

    private void cabecera(String t) {
        final TextView tv = new TextView(pc);
        tv.setText(t);
        tv.setAllCaps(true);
        tv.setTextSize(10);
        tv.setAlpha(0.6f);
        tv.setPadding(0, dp(10), 0, dp(2));
        raiz.addView(tv);
    }

    private TextView nota(String t) {
        return nota(raiz, t);
    }

    private TextView nota(LinearLayout donde, CharSequence t) {
        final TextView tv = new TextView(pc);
        tv.setText(t);
        tv.setTextSize(12);
        tv.setAlpha(0.75f);
        tv.setPadding(dp(4), 0, dp(4), dp(4));
        donde.addView(tv);
        return tv;
    }

    private Button boton(String t, View.OnClickListener l) {
        return boton(raiz, t, l, 0f);
    }

    private Button boton(LinearLayout donde, String t, View.OnClickListener l, float peso) {
        final Button b = new Button(pc, null, 0, R.style.BotonPanel);
        b.setText(t);
        b.setOnClickListener(l);
        final LinearLayout.LayoutParams lp = peso > 0
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, peso)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(1), dp(2), dp(1), dp(2));
        donde.addView(b, lp);
        return b;
    }

    private LinearLayout fila() {
        final LinearLayout l = new LinearLayout(pc);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(android.view.Gravity.CENTER_VERTICAL);
        raiz.addView(l);
        return l;
    }

    static String hace(long ms) {
        if (ms <= 0)
            return "sin datos";
        final long min = (System.currentTimeMillis() - ms) / 60000;
        if (min < 1)
            return "ahora";
        if (min < 60)
            return "hace " + min + " min";
        if (min < 48 * 60)
            return "hace " + (min / 60) + " h";
        return "hace " + (min / 1440) + " días";
    }

    void construir() {
        construirPestanas();
        raiz.removeAllViews();
        if (pestana == 0)
            capas();
        else if (pestana == 1)
            herramientas();
        else
            ajustesYProductos();
    }

    private void construirPestanas() {
        pestanas.removeAllViews();
        final String[] nombres = {"CAPAS", "HERRAMIENTAS", "AJUSTES"};
        for (int i = 0; i < nombres.length; i++) {
            final int n = i;
            final Button b = boton(pestanas, nombres[i], new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pestana = n;
                    vista.scrollTo(0, 0);
                    construir();
                }
            }, i == 1 ? 1.35f : 1f);
            b.setTextSize(12);
            b.setSingleLine(true);
            b.setAlpha(i == pestana ? 1f : 0.55f);
            b.setTextColor(i == pestana ? Color.rgb(120, 200, 255) : Color.WHITE);
        }
    }

    // ------------------------------------------------------------ tab: layers

    private void capas() {
        final LinearLayout todos = fila();
        boton(todos, "Activar todo", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (Fuente f : Fuente.values())
                    if (!app.ajustes().activa(f) && disponible(f))
                        app.servicio().activar(f, true);
                for (Capa c : app.servicio().capas().lista())
                    if (!app.ajustes().activa(c))
                        app.servicio().capas().activar(c, true);
                construir();
            }
        }, 1f);
        boton(todos, "Desactivar todo", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (Fuente f : Fuente.values())
                    if (app.ajustes().activa(f))
                        app.servicio().activar(f, false);
                for (Capa c : app.servicio().capas().lista())
                    if (app.ajustes().activa(c))
                        app.servicio().capas().activar(c, false);
                construir();
            }
        }, 1f);
        final LinearLayout act = fila();
        final String relay = app.ajustes().relay();
        nota(act, relay.isEmpty() ? "Directo a cada servicio" : "Relay " + relay)
                .setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        boton(act, "Actualizar", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                app.servicio().revisar(true);
            }
        }, 0.8f);
        for (Fuente f : Fuente.values())
            filaCapa(f);
        final java.util.List<Capa> delServidor = app.servicio().capas().lista();
        if (!delServidor.isEmpty())
            cabecera("Capas del servidor");
        for (Capa c : delServidor)
            filaCapa(c);
        nota("Las capas también salen en el Gestor de capas de ATAK (Emergencias ES), "
                + "con una casilla para ocultarlas sin dejar de actualizarlas.");
    }

    /** A layer that can work now: the ones needing a key need it, or the relay. */
    private boolean disponible(Fuente f) {
        if (!f.clave || !app.ajustes().relay().isEmpty())
            return true;
        return f == Fuente.FOCOS_FIRMS ? !app.ajustes().claveFirms().isEmpty()
                : !app.ajustes().claveAemet().isEmpty();
    }

    private void filaCapa(final Fuente f) {
        final com.carlosgt.atak.emergencias.datos.Filtros fx = app.ajustes().filtros();
        final String filtro = com.carlosgt.atak.emergencias.datos.Filtros.tiene(f)
                ? fx.resumen(f) : "";
        final LinearLayout det = filaCapa(f.titulo, f.id, app.ajustes().activa(f),
                app.servicio().estado(f), f.minutos, filtro, disponible(f), new Encender() {
                    @Override
                    public void poner(boolean on) {
                        app.servicio().activar(f, on);
                    }
                });
        if (det == null)
            return;
        filtros(det, f, fx);
        final Capa c = app.servicio().capas().deFuente(f);
        nota(det, c == null ? leyenda(f) : clave(c.colores, c.textos, c.pie));
        recortada(det, app.servicio().estado(f));
    }

    private static final String[] NIVELES = {
            "Todos", "Amarillo o más", "Naranja y rojo", "Solo rojo"
    };

    /** A layer of the unit's server: it brings its own name, colours and source. */
    private void filaCapa(final Capa c) {
        final com.carlosgt.atak.emergencias.mapa.CapasServidor s = app.servicio().capas();
        final int minimo = Math.max(0, Math.min(3, app.ajustes().nivelMinimo(c)));
        final LinearLayout det = filaCapa(c.titulo, "srv-" + c.id, app.ajustes().activa(c),
                s.estado(c), c.minutos, c.porNivel && minimo > 0 ? NIVELES[minimo].toLowerCase(
                        java.util.Locale.ROOT) : "", true, new Encender() {
                            @Override
                            public void poner(boolean on) {
                                s.activar(c, on);
                            }
                        });
        if (det == null)
            return;
        if (c.porNivel)
            opciones(det, NIVELES, minimo, new Elegir() {
                @Override
                public void elegir(int i) {
                    app.ajustes().nivelMinimo(c, i);
                    s.redibujar(c);
                }
            });
        nota(det, clave(c.colores, c.textos, c.pie));
        recortada(det, s.estado(c));
    }

    private void recortada(LinearLayout det, Servicio.Estado e) {
        if (e.recortado)
            nota(det, "Solo se dibujan " + Lectores.MAXIMO + ": acerca el mapa o filtra.");
    }

    private interface Encender {
        void poner(boolean on);
    }

    private interface Elegir {
        void elegir(int i);
    }

    /** The row of a layer. Returns where its filter and legend go, or null when folded. */
    private LinearLayout filaCapa(String titulo, final String id, boolean on, Servicio.Estado e,
            int minutos, String filtro, boolean disponible, final Encender encender) {
        final LinearLayout l = fila();
        l.setPadding(0, dp(4), 0, 0);
        final TextView nombre = new TextView(pc);
        nombre.setText(titulo);
        nombre.setTextSize(14);
        nombre.setTextColor(on ? Color.WHITE : Color.rgb(170, 170, 170));
        l.addView(nombre, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final android.widget.Switch sw = new android.widget.Switch(pc);
        sw.setShowText(false);   // the device theme writes «ACTIVADO» inside and eats the row
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                encender.poner(v);
                construir();
            }
        });
        l.addView(sw, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        final boolean abierta = abiertas.contains(id);
        final Button mas = boton(l, abierta ? "▴" : "▾", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!abiertas.remove(id))
                    abiertas.add(id);
                construir();
            }
        }, 0f);
        mas.setLayoutParams(new LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT));
        if (on) {
            final StringBuilder t = new StringBuilder();
            t.append(e.elementos);
            if (e.total > e.elementos)
                t.append(" de ").append(e.total);
            t.append(e.recortado ? "+" : "").append(" · ")
                    .append(e.descargando ? "descargando…" : hace(e.datosMs));
            if (e.datosMs > 0 && System.currentTimeMillis() - e.datosMs > 3L * minutos * 60000)
                t.append(" ⚠ antiguo");
            if (!filtro.isEmpty())
                t.append(" · ").append(filtro);
            nota(t.toString()).setPadding(dp(12), 0, dp(4), dp(2));
            if (e.error != null)
                nota("⚠ " + e.error).setTextColor(Color.rgb(255, 190, 90));
            else if (on && e.aviso != null)
                nota("⚠ " + e.aviso).setTextColor(Color.rgb(255, 190, 90));
        } else if (!disponible) {
            nota("Necesita clave (Ajustes → Preferencias de herramientas → Emergencias ES).")
                    .setPadding(dp(12), 0, dp(4), dp(2));
        }
        if (!abierta)
            return null;
        final LinearLayout det = new LinearLayout(pc);
        det.setOrientation(LinearLayout.VERTICAL);
        det.setPadding(dp(16), 0, dp(4), dp(6));
        raiz.addView(det);
        return det;
    }

    /** The filter of a layer as radio buttons; a change redraws without downloading. */
    private void filtros(LinearLayout det, final Fuente f, final com.carlosgt.atak.emergencias.datos.Filtros fx) {
        final String[] textos;
        final int elegido;
        if (f == Fuente.AVISOS) {
            textos = new String[] {"Todos", "Naranja y rojo", "Solo rojo"};
            elegido = Math.max(0, Math.min(2, fx.avisoMin - 1));
        } else if (f == Fuente.SISMOS) {
            textos = new String[] {"Todos", "M ≥ 2", "M ≥ 3", "M ≥ 4", "Sentidos"};
            int k = 0;
            for (int i = 0; i < com.carlosgt.atak.emergencias.datos.Filtros.MAGNITUDES.length; i++)
                if (com.carlosgt.atak.emergencias.datos.Filtros.MAGNITUDES[i] == fx.sismoMag)
                    k = i;
            elegido = k;
        } else if (f == Fuente.RIOS) {
            textos = new String[] {"Todas", "Amarillo o más", "Naranja y rojo", "Solo rojo"};
            elegido = Math.max(0, Math.min(3, fx.rioMin));
        } else if (f == Fuente.FOCOS_EFFIS || f == Fuente.FOCOS_FIRMS) {
            textos = new String[] {"6 h", "12 h", "24 h", "48 h", "Todo"};
            int k = 2;
            for (int i = 0; i < com.carlosgt.atak.emergencias.datos.Filtros.HORAS.length; i++)
                if (com.carlosgt.atak.emergencias.datos.Filtros.HORAS[i] == fx.focosHoras)
                    k = i;
            elegido = k;
        } else {
            return;
        }
        opciones(det, textos, elegido, new Elegir() {
            @Override
            public void elegir(int i) {
                final com.carlosgt.atak.emergencias.datos.Filtros n = app.ajustes().filtros();
                if (f == Fuente.AVISOS) {
                    n.avisoMin = i + 1;
                } else if (f == Fuente.SISMOS) {
                    n.sismoMag = com.carlosgt.atak.emergencias.datos.Filtros.MAGNITUDES[i];
                } else if (f == Fuente.RIOS) {
                    n.rioMin = i;
                } else {
                    n.focosHoras = com.carlosgt.atak.emergencias.datos.Filtros.HORAS[i];
                }
                app.ajustes().filtros(n);
                if (f == Fuente.FOCOS_EFFIS || f == Fuente.FOCOS_FIRMS) {
                    // one setting for both fire layers
                    app.servicio().redibujar(Fuente.FOCOS_EFFIS);
                    app.servicio().redibujar(Fuente.FOCOS_FIRMS);
                } else {
                    app.servicio().redibujar(f);
                }
            }
        });
    }

    private void opciones(LinearLayout det, String[] textos, int elegido, final Elegir e) {
        final android.widget.RadioGroup g = new android.widget.RadioGroup(pc);
        g.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < textos.length; i++) {
            final android.widget.RadioButton rb = new android.widget.RadioButton(pc);
            rb.setText(textos[i]);
            rb.setTextSize(12);
            rb.setId(i + 1);
            g.addView(rb);
        }
        g.check(elegido + 1);
        g.setOnCheckedChangeListener(new android.widget.RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.RadioGroup grupo, int id) {
                e.elegir(id - 1);
            }
        });
        final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(pc);
        hs.addView(g);
        det.addView(hs);
    }

    /** Colour key of a layer, the same colours the readers use. */
    private CharSequence leyenda(Fuente f) {
        switch (f) {
            case FOCOS_EFFIS:
            case FOCOS_FIRMS:
                return clave(new int[] {0xFFFF2020, 0xFFFF8C00, 0xFFFFD700},
                        new String[] {"menos de 6 h", "menos de 24 h", "más antiguo"},
                        "Detección por satélite: 1–3 h de retraso, no es el frente actual.");
            case PERIMETROS_EFFIS:
                return clave(new int[] {0xFF8B4513}, new String[] {"área quemada (30 días)"}, "");
            case SISMOS:
                return clave(new int[] {0xFFFFD700, 0xFFFF8C00, 0xFFFF2020},
                        new String[] {"M < 3,5", "M 3,5–4,5", "M ≥ 4,5"}, "");
            case COPERNICUS:
                return clave(new int[] {0xFF1E90FF, 0xFFFF2020, 0xFFB040FF},
                        new String[] {"inundación", "incendio", "otras"},
                        "Mapas de una activación: pestaña AJUSTES.");
            case AVISOS:
                return clave(new int[] {0xFFFFD700, 0xFFFF8C00, 0xFFE00000},
                        new String[] {"amarillo", "naranja", "rojo"}, "Fuente: AEMET.");
            case DGT:
                return clave(new int[] {0xFFE53935, 0xFF1E88E5, 0xFF8B4513, 0xFFFFD700, 0xFFFB8C00},
                        new String[] {"cortada", "inundación", "desprendimiento", "meteorología", "otros"},
                        "");
            case RIOS:
                return clave(new int[] {0xFF2E9E4F, 0xFFFFD700, 0xFFFF8C00, 0xFFFF2020, 0xFF9E9E9E},
                        new String[] {"normal", "amarillo", "naranja", "rojo", "sin dato o sin umbral"},
                        "Solo las cuencas del Duero, Cantábrico, Segura, Miño-Sil, Guadalquivir, "
                                + "Guadiana, las andaluzas de Hidrosur y las internas de "
                                + "Cataluña (sin umbrales: en gris). "
                                + (app.ajustes().claveEbro().isEmpty()
                                        ? "El Ebro sale si lo da el servidor o con tu clave del "
                                                + "SAIH Ebro (sin umbrales: en gris). Faltan "
                                        : "Ebro con tu clave (sin umbrales: en gris). Faltan ")
                                + "Júcar, Tajo y Baleares. Datos provisionales. "
                                + "Fuente: CHD, CHC, CHS, CHMS, CHG, CHGn, CHE, Red Hidrosur y ACA.");
            case EMBALSES:
                return clave(new int[] {0xFFFF8C00, 0xFF1E88E5, 0xFFBCAAA4},
                        new String[] {"90 % o más", "40–90 %", "menos del 40 %"},
                        "Dato semanal: no sirve para seguir una crecida. Fuente: MITECO.");
            default:
                return "";
        }
    }

    private static CharSequence clave(int[] colores, String[] textos, String pie) {
        final android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (int i = 0; i < colores.length; i++) {
            final int ini = b.length();
            b.append("● ");
            b.setSpan(new android.text.style.ForegroundColorSpan(colores[i]), ini, ini + 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.append(textos[i]).append(i + 1 < colores.length ? "   " : "");
        }
        if (!pie.isEmpty())
            b.append("\n").append(pie);
        return b;
    }

    // ------------------------------------------------------------ tab: tools

    private void herramientas() {
        cabecera("Todas las emergencias · Zonas");
        boton("Zona a partir de un dibujo", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Zonas.convertir(mv);
            }
        });
        boton("Punto logístico en la cruz (reunión, PMA, helisuperficie…)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Zonas.logisticaEnLaCruz(mv);
            }
        });
        boton("Estado y unidad de una zona", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Zonas.cambiar(mv);
            }
        });
        final LinearLayout io = fila();
        boton(io, "Importar zonas", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Zonas.importar(mv);
            }
        }, 1f);
        boton(io, "Exportar parte", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Zonas.exportarParte(mv);
            }
        }, 1f);
        nota("Dibuje el contorno con las herramientas de dibujo de ATAK y conviértalo aquí: "
                + "trabajo, evacuación, exclusión o logística. Se envía a todos.");
        boton("Tiempo y avisos en la cruz (AEMET)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tiempo();
            }
        });
        boton("Peligro de aludes (Pirineo y Aran)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new android.app.AlertDialog.Builder(mv.getContext())
                        .setTitle("Boletín de aludes")
                        .setItems(new String[] {"Pirineo catalán", "Pirineo navarro y aragonés",
                                        "Val d'Aran"},
                                new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int i) {
                                        aludes(i);
                                    }
                                })
                        .show();
            }
        });
        boton("Tiempo en montaña: hoy y mañana (AEMET)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String[] nombres = new String[Montana.MACIZOS.length];
                for (int i = 0; i < nombres.length; i++)
                    nombres[i] = Montana.MACIZOS[i][1];
                new android.app.AlertDialog.Builder(mv.getContext())
                        .setTitle("Macizo")
                        .setItems(nombres, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int i) {
                                montana(i);
                            }
                        })
                        .show();
            }
        });

        cabecera("Partes y sectores");
        boton("Parte de incidencia en la cruz", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Parte.nuevo(mv);
            }
        });
        boton("Aviso METHANE en la cruz", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Parte.methane(mv);
            }
        });
        boton("Estado de un parte", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Parte.cambiar(mv);
            }
        });
        boton("Sellar las fotos de un parte", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Parte.sellarFotos(mv);
            }
        });
        boton("Estado del sector en la cruz", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Parte.sectorEnLaCruz(mv);
            }
        });

        cabecera("Búsqueda y rescate");
        boton("Alcance de una cámara (dron o vigilancia)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Alcance.elegir(mv);
            }
        });
        boton("Marca INSARAG", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Insarag.abrir(mv);
            }
        });
        boton("Cuadrícula de sectores", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Cuadricula.abrir(mv);
            }
        });
        boton("Persona buscada en la cruz", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Buscadas.enLaCruz(mv);
            }
        });
        final LinearLayout pb = fila();
        boton(pb, "Importar personas", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Buscadas.importar(mv);
            }
        }, 1f);
        boton(pb, "Cambiar estado", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                com.carlosgt.atak.emergencias.campo.Buscadas.cambiarEstado(mv);
            }
        }, 1f);
        nota("Personas buscadas: solo víctimas de una catástrofe. Los nombres se pueden ocultar al enviar.");

        cabecera("Inundaciones");
        boton("Zonas inundables de la vista", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                inundables();
            }
        });
        boton("Puntos de agua y helipuertos de la vista", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                puntosAgua();
            }
        });
        if (com.carlosgt.atak.emergencias.campo.PuntosAgua.hay()) {
            boton("Puntos de agua: quitar del dispositivo", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmar("¿Quitar del mapa y del dispositivo todos los puntos de agua "
                            + "descargados?", new Runnable() {
                                @Override
                                public void run() {
                                    app.pintor().quitarGrupo(
                                            com.carlosgt.atak.emergencias.campo.PuntosAgua.GRUPO);
                                    com.carlosgt.atak.emergencias.campo.PuntosAgua.borrar();
                                    construir();
                                }
                            });
                }
            });
        }

        cabecera("Incendios");
        if (!app.recorrido().activo()) {
            boton("Perímetro recorriendo: empezar", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!app.recorrido().empezar())
                        aviso("Sin posición propia (GPS): no se puede recorrer.");
                    construir();
                }
            });
        } else {
            boton(String.format(Locale.US, "Terminar perímetro (%d puntos, %.0f m)",
                    app.recorrido().puntos(), app.recorrido().metros()),
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (app.recorrido().terminar(true) == null)
                                aviso("Hacen falta al menos 3 puntos separados 10 m.");
                            construir();
                        }
                    });
            boton("Cancelar recorrido", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    app.recorrido().cancelar();
                    construir();
                }
            });
            nota("Sigue grabando aunque cierres el panel. Un punto cada 10 m como mínimo.");
        }
    }

    // ------------------------------------------------------------ tab: settings and products

    private void ajustesYProductos() {
        cabecera("Mapas de Copernicus EMS");
        boton("Descargar mapas de una activación", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                elegirActivacion();
            }
        });
        for (final String cod : ProductosCopernicus.descargadas()) {
            boton(cod + ": quitar del dispositivo", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmar("¿Quitar los mapas de " + cod + " del mapa y del dispositivo?",
                            new Runnable() {
                                @Override
                                public void run() {
                                    app.pintor().quitarGrupo("Copernicus " + cod);
                                    ProductosCopernicus.borrar(cod);
                                    construir();
                                }
                            });
                }
            });
        }

        cabecera("Conexión y claves");
        final String relay = app.ajustes().relay();
        nota(relay.isEmpty() ? "Acceso directo a cada servicio (sin relay)."
                : "Datos a través del relay " + relay + ". Pone él las claves: las de abajo solo "
                        + "se usan si no responde o no las tiene.");
        nota("Claves de este móvil: NASA FIRMS: " + (app.ajustes().claveFirms().isEmpty() ? "sin clave" : "clave puesta")
                + " · AEMET: " + (app.ajustes().claveAemet().isEmpty() ? "sin clave" : "clave puesta")
                + " · SAIH Ebro: " + (app.ajustes().claveEbro().isEmpty() ? "sin clave" : "clave puesta"));
        nota("Relay y claves: Ajustes de ATAK → Preferencias de herramientas → Emergencias ES "
                + "(también por paquete de preferencias o MDM).");

        cabecera("Fuentes");
        nota("NASA FIRMS · Copernicus EMS y EFFIS (UE, CC BY 4.0) · IGN · AEMET · DGT · "
                + "Servei Català de Trànsit · Trafikoa (Gobierno Vasco) · "
                + "Confederaciones Hidrográficas del Duero, del Cantábrico, del Segura, del "
                + "Miño-Sil, del Guadalquivir y del Guadiana, Red Hidrosur (Junta de "
                + "Andalucía) y Agència Catalana de l'Aigua "
                + "(datos provisionales; Segura, CC BY-SA 4.0) · "
                + "Zonas inundables: Ministerio para la Transición Ecológica y el Reto "
                + "Demográfico (SNCZI, servicio INSPIRE de IDEE; embalses del Boletín Hidrológico) "
                + "· Puntos de agua: OpenStreetMap. "
                + "Los focos por satélite llevan 1–3 h de retraso: no son el frente actual.");
    }

    // ------------------------------------------------------------ actions

    private void aviso(final String t) {
        android.util.Log.i("EmergenciasES", "aviso: " + t);
        mv.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(mv.getContext(), t, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmar(String t, final Runnable si) {
        new AlertDialog.Builder(mv.getContext())
                .setMessage(t)
                .setNegativeButton("No", null)
                .setPositiveButton("Sí", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        si.run();
                    }
                }).show();
    }

    private void texto(final String titulo, final String cuerpo) {
        mv.post(new Runnable() {
            @Override
            public void run() {
                final TextView tv = new TextView(mv.getContext());
                tv.setText(cuerpo);
                tv.setTextIsSelectable(true);
                final int p = dp(14);
                tv.setPadding(p, p, p, p);
                final ScrollView sv = new ScrollView(mv.getContext());
                sv.addView(tv);
                new AlertDialog.Builder(mv.getContext()).setTitle(titulo).setView(sv)
                        .setPositiveButton("Cerrar", null).show();
            }
        });
    }

    private void inundables() {
        final Inundables.Periodo[] ps = Inundables.Periodo.values();
        final String[] nombres = new String[ps.length];
        for (int i = 0; i < ps.length; i++)
            nombres[i] = ps[i].titulo;
        new AlertDialog.Builder(mv.getContext())
                .setTitle("Zonas inundables (área visible)")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, final int i) {
                        final double[] caja;
                        try {
                            caja = Inundables.vista(mv);
                        } catch (Exception e) {
                            aviso("Zonas inundables: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                            return;
                        }
                        aviso("Descargando zonas inundables…");
                        app.trabajo().execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Inundables.descargar(mv, ps[i], caja);
                                    aviso("Zonas inundables importadas: Gestor de capas → Capa de imagen (Image Overlay).");
                                } catch (Exception e) {
                                    aviso("Zonas inundables: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                                }
                            }
                        });
                    }
                }).show();
    }

    private void puntosAgua() {
        final double[] caja;
        try {
            caja = Inundables.vista(mv);
        } catch (Exception e) {
            aviso("Puntos de agua: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
            return;
        }
        aviso("Consultando OpenStreetMap…");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final int n = com.carlosgt.atak.emergencias.campo.PuntosAgua.descargar(caja,
                            app.ajustes().relay(), app.ajustes().tokenRelay())
                            .size();
                    final List<Rasgo> todos =
                            com.carlosgt.atak.emergencias.campo.PuntosAgua.guardados();
                    mv.post(new Runnable() {
                        @Override
                        public void run() {
                            app.pintor().pintar(
                                    com.carlosgt.atak.emergencias.campo.PuntosAgua.GRUPO, todos);
                            construir();
                        }
                    });
                    aviso(n == 0 ? "No hay puntos de agua cartografiados en OSM en esta zona."
                            : n + " puntos de agua y helipuertos en la vista (OpenStreetMap).");
                } catch (Exception e) {
                    aviso("Puntos de agua: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }

    private void tiempo() {
        final String clave = app.ajustes().claveAemet();
        final String relay = app.ajustes().relay(), token = app.ajustes().tokenRelay();
        if (clave.isEmpty() && relay.isEmpty()) {
            aviso("Falta la clave de AEMET (Ajustes → Preferencias de herramientas → Emergencias ES).");
            return;
        }
        final GeoPoint c = mv.getCenterPoint().get();
        aviso("Consultando AEMET…");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    try (InputStream in = pc.getAssets().open("municipios.csv")) {
                        AemetWeather.loadMunicipios(in);
                    }
                    final AemetWeather.Report r = AemetWeather.forPoint(
                            new AemetClient(clave, relay, token),
                            com.carlosgt.atak.emergencias.Ajustes.carpeta("aemet"),
                            c.getLatitude(), c.getLongitude());
                    texto("Tiempo en la cruz", AemetWeather.text(r));
                } catch (Exception e) {
                    aviso("AEMET: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }

    /** El boletín nivológico tal como lo escribe AEMET; fuera de temporada lo dice él. */
    private void aludes(final int zona) {
        if (zona == 2) {
            aran();
            return;
        }
        final String clave = app.ajustes().claveAemet();
        final String relay = app.ajustes().relay(), token = app.ajustes().tokenRelay();
        if (clave.isEmpty() && relay.isEmpty()) {
            aviso("Falta la clave de AEMET (Ajustes → Preferencias de herramientas → Emergencias ES).");
            return;
        }
        aviso("Consultando AEMET…");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    texto("Aludes (AEMET)", Montana.nivologico(new AemetClient(clave, relay, token)
                            .get("prediccion/especifica/nivologica/" + zona).trim(),
                            System.currentTimeMillis()));
                } catch (Exception e) {
                    aviso("AEMET: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }

    /** El del Val d'Aran es abierto: no pide clave. */
    private void aran() {
        aviso("Consultando Lauegi…");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    texto("Aludes: Val d'Aran", Montana.aran(new String(
                            com.carlosgt.atak.emergencias.net.Red.get(Montana.ARAN),
                            StandardCharsets.UTF_8), System.currentTimeMillis()));
                } catch (Exception e) {
                    aviso("Aran: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }

    private void montana(final int macizo) {
        final String clave = app.ajustes().claveAemet();
        final String relay = app.ajustes().relay(), token = app.ajustes().tokenRelay();
        if (clave.isEmpty() && relay.isEmpty()) {
            aviso("Falta la clave de AEMET (Ajustes → Preferencias de herramientas → Emergencias ES).");
            return;
        }
        aviso("Consultando AEMET…");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final AemetClient aemet = new AemetClient(clave, relay, token);
                    texto(Montana.MACIZOS[macizo][1],
                            "HOY\n" + Montana.prediccion(aemet.get(Montana.ruta(macizo, 0)))
                                    + "\n\nMAÑANA\n"
                                    + Montana.prediccion(aemet.get(Montana.ruta(macizo, 1)))
                                    + "\n\nFuente: © AEMET.");
                } catch (Exception e) {
                    aviso("AEMET: " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }

    private void elegirActivacion() {
        final List<Lectores.Activacion> acts = new ArrayList<>();
        try {
            final File f = new File(com.carlosgt.atak.emergencias.Ajustes.carpeta("cache"),
                    Fuente.COPERNICUS.id + "_0.bin");
            try (InputStream in = new FileInputStream(f)) {
                acts.addAll(Lectores.activaciones(
                        new String(Red.leer(in, 8 << 20), StandardCharsets.UTF_8)));
            }
        } catch (Exception e) {
            aviso("Activa antes la capa «" + Fuente.COPERNICUS.titulo
                    + "» y espera a que descargue la lista.");
            return;
        }
        Collections.sort(acts, new Comparator<Lectores.Activacion>() {
            @Override
            public int compare(Lectores.Activacion a, Lectores.Activacion b) {
                return Long.compare(b.activacionMs, a.activacionMs);
            }
        });
        final String[] nombres = new String[acts.size()];
        for (int i = 0; i < nombres.length; i++) {
            final Lectores.Activacion a = acts.get(i);
            final String fecha = Lectores.horaLocal(a.activacionMs); // "?" without a date
            nombres[i] = a.codigo + " · " + (fecha.length() < 5 ? fecha : fecha.substring(0, 5))
                    + " · " + Lectores.categoria(a.categoria) + " · " + a.nombre;
        }
        new AlertDialog.Builder(mv.getContext())
                .setTitle("Activaciones en España")
                .setItems(nombres, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        descargarActivacion(acts.get(i).codigo);
                    }
                }).show();
    }

    private void descargarActivacion(final String codigo) {
        aviso("Descargando " + codigo + "… (puede tardar: decenas de MB)");
        app.trabajo().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<Rasgo> r = ProductosCopernicus.descargar(codigo,
                            new ProductosCopernicus.Progreso() {
                                @Override
                                public void paso(String texto) {
                                    aviso(texto);
                                }
                            });
                    mv.post(new Runnable() {
                        @Override
                        public void run() {
                            app.pintor().pintar("Copernicus " + codigo, r);
                            construir();
                        }
                    });
                    aviso(codigo + ": " + r.size() + " elementos en el mapa.");
                } catch (Exception e) {
                    aviso(codigo + ": " + com.carlosgt.atak.emergencias.net.Red.explicar(e));
                }
            }
        });
    }
}
