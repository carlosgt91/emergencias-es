ATAK Plugin — Emergencias ES

_________________________________________________________________
PURPOSE AND CAPABILITIES

Emergencias ES brings Spanish and European emergency data, and a few field tools,
into ATAK-CIV for units responding to wildfires, floods, earthquakes and other
disasters in Spain. ATAK has none of these Spanish sources built in.

Data layers (refreshed automatically, kept on the device for offline use):

  - Active fires (EFFIS) and burnt areas of the last 30 days (EFFIS)
  - NASA FIRMS VIIRS hotspots (personal key)
  - Earthquakes of the last 10 days (IGN, Instituto Geográfico Nacional)
  - Copernicus EMS rapid-mapping activations in Spain, and the vector products of
    an activation (area of interest, flood extent, damage grading)
  - AEMET weather warnings (personal key)
  - Road closures and hazards (DGT, Servei Català de Trànsit and Trafikoa,
    from the DGT national access point, DATEX II)
  - River level and flow of the Duero, Cantábrico, Segura, Miño-Sil,
    Guadalquivir and Guadiana basins and the Andalusian Hidrosur network against
    the warning levels of each authority, and of the inner basins of Catalonia
    (no published levels: change over the last hour). Provisional data

Field tools (everything created is a normal ATAK item, shared over CoT):

  - METHANE report at the cross, sent to the team (no personal data)
  - Camera range rings: how far a thermal or visible camera detects, recognises
    and identifies a person or a vehicle (pixel-based maximum distances)

  - Flood-hazard zones of the view (SNCZI, 10/100/500-year return periods)
  - Weather at the cross: AEMET warnings, nearest station observation, hourly
    municipal forecast
  - Water points and landing sites from OpenStreetMap (hydrants, tanks, ponds,
    suction points, fire stations, helipads)
  - INSARAG structure marking (team, ASR level, hazards, victims)
  - Sector grid aligned to the MGRS/UTM grid, with KMZ export
  - Fire or flood perimeter by walking or driving its edge (area in hectares)
  - People sought in a disaster area: last known positions with an uncertainty
    circle, imported from CSV/GeoJSON or placed by hand; state (sought, found,
    deceased) changed from any device with the plugin; names can be kept off
    the network
  - Work, evacuation, exclusion and logistics zones made from an ATAK drawing or
    imported from KML/KMZ/GeoJSON, with state and assigned unit; KMZ and CSV
    report of every zone on the map

Optional unit relay: a small container (separate, not part of this APK) that
downloads every source once for the whole unit over a satellite link and serves
it on the local network. With no relay configured the plugin reads each
service directly. The relay can also publish a catalogue of extra layers (points,
lines and areas, as GeoJSON data only, never code), off until the operator turns
them on, and answers the AEMET weather lookup with the unit's own key. If it stops answering, the layers the device can read on its own are read
directly and the panel says so.

_________________________________________________________________
STATUS

Version 0.4.1, for ATAK-CIV 5.9. New since 0.4.0: the river layer also covers the
Miño-Sil, Guadalquivir and Guadiana basins, the Andalusian Hidrosur network and the
inner basins of Catalonia. The viewers of the Guadiana and Catalan authorities hand
every visitor a guest session; the plugin asks for the same one, with no account and no
user data.

Version 0.4.0, for ATAK-CIV 5.9. New since 0.3.1: the river layer also covers the
Cantábrico and Segura basins; a basin whose service does not answer keeps its last
data and is named in the panel.

Version 0.3.1 was signed by tak.gov on 2026-12-20 and run on a Samsung S21 with the
official ATAK-CIV 5.9.0.3. New since 0.3.0: a road incident whose ends are more
than 5 km apart is drawn as its two ends, not as a straight line away from the road
(the source gives no path).

Version 0.3.0 was signed by tak.gov on 2026-12-19 and run on a Samsung S21 with the
official ATAK-CIV 5.9.0.3. New since 0.2.2: river level and flow of the Duero basin, with a filter by warning
threshold.

Version 0.2.2 was signed by tak.gov on 2026-12-16 and run on a Samsung S21 with the
official ATAK-CIV 5.9.0.3 (layers without a key). New since 0.2.1:
the road layer also covers Cataluña and the Basque Country, leaves out works that
have not started or have ended, and says how many closures come without coordinates.

Version 0.2.1 was signed by tak.gov on 2026-12-15 and run on a Samsung S21 with the
official ATAK-CIV 5.9.0.3 (layers without a key).

New in 0.2.0: three-tab panel with a filter and colour key per layer; layers in
ATAK's Overlay Manager; zones; big Copernicus maps no longer exhaust ATAK's memory
or block its start; deleting a sought person also deletes the circle.

_________________________________________________________________
POINT OF CONTACTS

https://github.com/carlosgt91

_________________________________________________________________
PORTS REQUIRED

(This is important for ATO, networking, and other security concerns)

  Outbound HTTPS (TCP 443) only, to these hosts, when a layer is on or a tool
  is used:
    maps.effis.emergency.copernicus.eu   EFFIS fires and burnt areas
    firms.modaps.eosdis.nasa.gov         NASA FIRMS (only with a key)
    www.ign.es                           earthquakes
    rapidmapping.emergency.copernicus.eu Copernicus EMS activations/products
    opendata.aemet.es                    AEMET (only with a key)
    nap.dgt.es                           road incidents (DGT, Cataluña, Basque Country)
    datos.chduero.es                     river gauges, Duero basin
    visor.saichcantabrico.es             river gauges, Cantábrico basin
    saihweb.chsegura.es                  river gauges, Segura basin
    saih.chminosil.es                    river gauges, Miño-Sil basin
    www.chguadalquivir.es                river gauges, Guadalquivir basin
    www.redhidrosurmedioambiente.es      river gauges, Andalusian basins (Hidrosur)
    siraguadiana.com                     river gauges, Guadiana basin
    aplicacions.aca.gencat.cat           river levels, Catalonia (ACA open API)
    services-eu1.arcgis.com              reservoirs (MITECO weekly bulletin)
    servicios.idee.es                    flood-hazard zones (WMS)
    overpass-api.de, overpass.private.coffee, overpass.kumi.systems
                                         OpenStreetMap water points
  Optional: plain HTTP to the unit relay on the local network (address set by
  the operator, default port 8080). No inbound ports, no listening sockets.
  Items the operator creates are sent over ATAK's own CoT channels. Works in
  airplane mode with the data already on the device.

_________________________________________________________________
EQUIPMENT REQUIRED

  Android device supported by ATAK-CIV 5.9. Storage: a few MB for cached
  layers; tens of MB for each Copernicus activation downloaded.

_________________________________________________________________
EQUIPMENT SUPPORTED

  Any Android device supported by ATAK. No additional hardware, sensors or
  peripherals.

_________________________________________________________________
COMPILATION

  Standard ATAK plugin build. Set sdk.path in local.properties to an unpacked
  ATAK CIV SDK, then:
      ./gradlew assembleCivDebug
      ./gradlew assembleCivRelease
  ext.ATAK_VERSION in app/build.gradle selects the ATAK release to target.
  The user manual (docs/user_manual/, Typst) is compiled into
  assets/usermanual.pdf when ATAK_CI=1 or with -PbuildManual, and opens from
  Settings > Tool Preferences > Emergencias ES.

_________________________________________________________________
DEVELOPER NOTES

  - Big feeds are never held whole in memory: the AEMET warnings archive and
    the DATEX II road files (up to ~4 MB) are streamed to a file and read in pieces;
    weather observations come from the nearest station, not the whole country.
    Copernicus outlines are simplified to 5 m (under the 10 m satellite pixel),
    with a cap on vertices for all the activations on the device.
    Plugin worker threads carry their own uncaught-exception handler, so an
    error in a download ends that thread and is logged, never closing ATAK.
  - No DOM XML parser: the IGN feed and DATEX II records are flat machine
    output read with patterns; CAP warnings use the platform pull parser. No
    DOCTYPE or external entity is ever processed.
  - UTM/MGRS conversion is own code (Krüger series), tested against pyproj and
    against ATAK's own MGRS readout.
  - Area of the view is computed from the four screen corners
    (MapView.inverse, RayCast); getMinLatitude() and friends return the
    projection's limits, not the view's.
  - The state of a sought person travels in the callsign ("Buscada · B-003"),
    so it can be changed from any device that received it.

  Data sources and ownership: EFFIS and Copernicus EMS (European Union, CC BY
  4.0); NASA FIRMS (NASA open data); IGN; AEMET (© AEMET); DGT, Servei Català de
  Trànsit and Trafikoa (national access point); Confederaciones
  Hidrográficas del Duero, del Cantábrico, del Segura (CC BY-SA 4.0), del Miño-Sil,
  del Guadalquivir and del Guadiana, Red Hidrosur (Junta de Andalucía) and Agència
  Catalana de l'Aigua, provisional data; SNCZI (Ministerio para la Transición Ecológica y el Reto Demográfico,
  via IDEE INSPIRE WMS); OpenStreetMap (© OpenStreetMap contributors, ODbL).
