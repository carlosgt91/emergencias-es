package com.carlosgt.atak.emergencias.datos;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Un registro de DATEX II 1.0, el formato en que Cataluña (SCT) y el País Vasco (Trafikoa)
 * publican sus incidencias, pasado al mismo JSON que {@link Dgt}.
 *
 * <p>Diferencias con la v3 de la DGT: la causa va en el tipo del registro (xsi:type), la
 * carretera en roadNumber y el punto kilométrico en metros. El País Vasco marca los cortes
 * con roadBlocked o con tráfico «impossible», y anuncia obras que aún no han empezado.
 */
final class Datex1 {

    private static final Pattern TIPO = Pattern.compile("\\stype=\"(?:\\w+:)?(\\w+)\"|:type=\"(?:\\w+:)?(\\w+)\"");
    private static final Pattern MUNICIPIO = Pattern.compile(
            "<(?:\\w+:)?value[^>]*>([^<]+)</(?:\\w+:)?value>\\s*</(?:\\w+:)?descriptor>\\s*"
                    + "<(?:\\w+:)?tpegDescriptorType>townName<");
    private static final String[] DETALLES = {
            "environmentalObstructionType", "infrastructureDamageType", "obstructionType",
            "vehicleObstructionType", "accidentType", "weatherRelatedRoadConditionType",
            "poorEnvironmentType", "roadMaintenanceType", "constructionWorkType", "publicEventType"
    };

    private Datex1() {
    }

    static JSONObject registro(String rec) {
        final Matcher t = TIPO.matcher(rec);
        final String causa = t.find() ? causa(t.group(1) != null ? t.group(1) : t.group(2)) : "";
        String detalle = "";
        for (int i = 0; i < DETALLES.length && detalle.isEmpty(); i++)
            detalle = Dgt.tag(rec, DETALLES[i]);
        String gestion = Dgt.tag(rec, "effectOnRoadLayout");
        final boolean cortada = "roadBlocked".equals(Dgt.tag(rec, "trafficRestrictionType"))
                || "impossible".equals(Dgt.tag(rec, "impactOnTraffic"));
        if (cortada && !"carriagewayClosures".equals(gestion))
            gestion = "roadClosed";
        else if ("roadLayoutUnchanged".equals(gestion) || "lanesDeviated".equals(gestion))
            gestion = "";
        final String clase = Dgt.clase(gestion, causa, detalle);
        if (clase == null)
            return null;
        try {
            final JSONObject j = new JSONObject();
            j.put("id", Dgt.atributoId(rec));
            j.put("clase", clase);
            j.put("gestion", gestion);
            j.put("causa", causa);
            j.put("detalle", detalle);
            j.put("motivo", valor(rec, "causeDescription"));
            String via = Dgt.tag(rec, "roadNumber");
            if (via.isEmpty())
                via = valor(rec, "roadName");
            j.put("via", via);
            j.put("km", km(Dgt.tag(rec, "referencePointDistance")));
            final Matcher m = MUNICIPIO.matcher(rec);
            j.put("municipio", m.find() ? Lectores.desescapar(m.group(1).trim()) : "");
            final String provincia = valor(rec, "administrativeArea");
            j.put("provincia", "Desconocida".equals(provincia) ? "" : provincia);
            j.put("inicio", Dgt.tag(rec, "overallStartTime"));
            j.put("fin", Dgt.tag(rec, "overallEndTime"));
            j.put("sentido", Dgt.tag(rec, "directionNamed"));
            Dgt.ponerPuntos(j, rec);
            return j;
        } catch (JSONException e) {
            return null;
        }
    }

    /** El texto de un elemento que lo lleva dentro de «value». */
    private static String valor(String rec, String nombre) {
        final Matcher m = Pattern.compile("<(?:\\w+:)?" + nombre
                + "(?:\\s[^>]*)?>\\s*<(?:\\w+:)?value[^>]*>([^<]*)</").matcher(rec);
        return m.find() ? Lectores.desescapar(m.group(1).trim()) : "";
    }

    private static String causa(String tipo) {
        switch (tipo) {
            case "Accident":
                return "accident";
            case "GeneralObstruction":
                return "obstruction";
            case "EnvironmentalObstruction":
                return "environmentalObstruction";
            case "InfrastructureDamageObstruction":
                return "infrastructureDamageObstruction";
            case "VehicleObstruction":
                return "vehicleObstruction";
            case "PoorEnvironmentConditions":
            case "WeatherRelatedRoadConditions":
                return "poorEnvironment";
            case "MaintenanceWorks":
            case "ConstructionWorks":
                return "roadMaintenance";
            case "Activities":
                return "publicEvent";
            default:
                return "";
        }
    }

    static String km(String metros) {
        try {
            final String s = String.format(Locale.US, "%.1f", Double.parseDouble(metros) / 1000);
            return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
        } catch (NumberFormatException e) {
            return "";
        }
    }
}
