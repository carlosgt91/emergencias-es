#import "@preview/polylux:0.4.0": *
#import "formatting.typ": *

#show: userguide.with(
  plugin-name: "Emergencias ES",
  plugin-version: "0.6.0",
  platform: "ATAK",
  platform-version: "5.9.0",
)

#tak-slide[
= Visión general

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/capas.jpg", height: 9.5cm)
][
  Emergencias ES añade a ATAK los *datos españoles de emergencias* y unas
  herramientas de campo para las unidades que intervienen en incendios,
  inundaciones, terremotos y otras catástrofes.

  Abra *Emergencias ES* desde el menú de herramientas de ATAK. El panel tiene
  tres pestañas: *CAPAS* (datos que se pintan en el mapa), *HERRAMIENTAS* (trabajo
  sobre el terreno) y *AJUSTES* (mapas de Copernicus EMS, conexión y fuentes).

  Todo lo que crea el operador (zonas, marcas, perímetros, cuadrículas) son elementos
  normales de ATAK: se editan, se borran y se envían como cualquier otro, y los
  ven también los equipos que no tienen este plugin.
]
]

#tak-slide[
= Antes de empezar

- *Información de apoyo.* Los datos proceden de servicios públicos y llegan con
  retraso. No sustituyen a los canales oficiales de la emergencia ni a la
  observación directa.
- *Los focos por satélite no son el frente actual.* Llevan entre 1 y 3 horas de
  retraso y una posición aproximada de unos cientos de metros.
- *Claves personales.* NASA FIRMS y AEMET exigen una clave gratuita. Sin ella,
  esas dos fuentes no se muestran (salvo que el relay de la unidad las sirva:
  entonces no hay que pedir ninguna).
  El resto funciona sin clave.
- *Privacidad.* El plugin no envía su posición a ningún servicio de datos. Solo
  se transmite por la red TAK lo que usted crea y decide compartir.
]

#tak-slide[
= Capas de datos

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/capas.jpg", height: 9.5cm)
][
  El interruptor activa o desactiva cada capa. Debajo se lee el número de
  elementos, la antigüedad del dato y el filtro. Un aviso ⚠ explica cualquier fallo.
  La flecha *▾* abre la leyenda de colores y los filtros.

  - *Focos activos (EFFIS):* detecciones de calor; por defecto, las de 24 h.
  - *Áreas quemadas 30 días (EFFIS)*, con fecha, municipio y hectáreas.
  - *Focos NASA FIRMS:* VIIRS de tres satélites (requiere clave).
  - *Sismos IGN:* últimos 10 días, coloreados por magnitud; los sentidos, con su intensidad.
  - *Activaciones Copernicus EMS* en España.
  - *Avisos AEMET* (Meteoalerta), por nivel (requiere clave).
  - *Carreteras cortadas y peligros* (DGT, Servei Català de Trànsit y Trafikoa): cortes de carretera y de calzada
    (rojo), inundaciones (azul), desprendimientos y aludes (marrón), otros
    peligros en la vía (naranja) y meteorología adversa (amarillo). De los
    tramos de más de 5 km se marcan solo los dos extremos, porque la fuente no da
    el trazado. Los cortes de carril por obras no se muestran. Algunos cortes se publican sin coordenadas y
    no salen en el mapa: el panel dice cuántos faltan y si alguno de los tres
    servicios no responde.
]
]

#tak-slide[
= Ríos y embalses

  - *Nivel de los ríos:* nivel y caudal de las estaciones de las cuencas del *Duero*,
    *Cantábrico*, *Segura*, *Miño-Sil*, *Guadalquivir* y *Guadiana*, de las andaluzas de la
    *Red Hidrosur* y de las internas de *Cataluña*, con los avisos de cada organismo. Son
    datos provisionales. *Faltan el Ebro, el Júcar, el Tajo y Baleares.* Cataluña no publica
    umbrales: sus estaciones salen en gris, solo con el filtro «Todas», y su ficha dice
    cuánto ha cambiado el nivel en la última hora. El Segura no publica la hora de la lectura; el Guadalquivir da el color del
    aviso, pero no los umbrales en metros. Si un servicio no responde, el panel lo dice y se conserva su último dato.

  - *Embalses:* cuánto tiene cada uno y su cambio en la semana, del boletín del
    Ministerio. Naranja, 90 % o más. Es un dato semanal.

  Toque cualquier elemento para ver su ficha. *Actualizar* recarga todas las capas.
]

#tak-slide[
= Filtros y gestor de capas

- *Filtros* (flecha *▾* de cada capa): focos de las últimas 6, 12, 24 o 48 horas;
  sismos desde magnitud 2, 3 o 4, o solo los sentidos; avisos de AEMET todos, naranja y rojo, o solo
  rojo; ríos desde el umbral amarillo, naranja o rojo. Cambiar un filtro no vuelve a descargar los datos.
- *Por defecto* los avisos de AEMET muestran solo *naranja y rojo*. Para ver los
  amarillos, elija *Todos*. Los ríos muestran solo las estaciones que superan un
  umbral; con *Todas* salen también las normales y las que no tienen dato.
- *Activar todo* y *Desactivar todo* actúan sobre las capas que pueden funcionar:
  las que necesitan clave se quedan apagadas si no la tienen.
- Las capas aparecen también en el *Gestor de capas* de ATAK, dentro de
  *Emergencias ES*. Su casilla las oculta sin dejar de actualizarlas.
- Cada capa se refresca sola con su propio intervalo mientras esté activada.
]

#tak-slide[
= Sin cobertura

- Cada capa se guarda en el dispositivo. Si se pierde la conexión, el mapa
  conserva el último dato bueno y la línea de estado indica su antigüedad.
- Las zonas inundables y los mapas de Copernicus se descargan a la memoria del
  dispositivo y siguen disponibles sin red y tras reiniciar ATAK.
- *Consejo:* antes de salir a una zona con mala cobertura, abra el panel con
  conexión, descargue las zonas inundables y los mapas de la activación, y
  compruebe que las capas indican «ahora».
]

#tak-slide[
= Herramientas de campo

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/herramientas.jpg", height: 9.5cm)
][
  Agrupadas por tipo de emergencia:

  - *Todas:* zonas de trabajo, evacuación, exclusión y logística; tiempo y avisos
    de AEMET en el punto central del mapa; aludes del Pirineo y del Val d'Aran; montaña por
    macizos, hoy y mañana.
  - *Partes y sectores:* partes de incidencia, aviso METHANE y avance de la búsqueda.
  - *Vigilancia:* alcance de una cámara en anillos.
  - *Búsqueda y rescate:* marca INSARAG, cuadrícula de sectores y personas
    buscadas.
  - *Inundaciones:* zonas inundables (SNCZI), puntos de agua y helipuertos.
  - *Incendios:* perímetro recorriendo el borde.

  Las herramientas que trabajan sobre «la vista» o «la cruz» usan lo que se ve
  en pantalla: encuadre el mapa antes de pulsarlas.
]
]

#tak-slide[
= Zonas de trabajo, evacuación, exclusión y logística

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/zonas.jpg", width: 100%)
][
  + Dibuje el contorno con las herramientas de dibujo de ATAK (polígono, círculo o
    rectángulo).
  + Pulse *Zona a partir de un dibujo*, elija el dibujo y ponga tipo, nombre y
    unidad asignada.

  *Azul* trabajo, *naranja* evacuación, *rojo* exclusión, *verde* logística. Al
  crearla se envía a todos, también a los equipos sin este plugin.

  - *Punto logístico en la cruz:* punto de reunión, PMA, helisuperficie…
  - *Estado y unidad de una zona:* la marca como levantada o cambia la unidad. Cada
    cambio queda en las notas con hora e indicativo.
]
]

#tak-slide[
= Importar zonas y exportar el parte

- *Importar zonas:* copie un KML, KMZ o GeoJSON (el que mande el 112 o Protección
  Civil) en `atak/tools/emergencias/zonas/`. Se importan los polígonos con su nombre,
  si lo traen; usted elige el tipo, la unidad y si se envían a todos.
- *Exportar parte:* guarda en esa misma carpeta un *KMZ* y un *CSV* con todas las
  zonas del mapa: tipo, estado, unidad, superficie y coordenada MGRS del centro. El
  CSV se abre directamente en Excel.
]

#tak-slide[
= Zonas inundables

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/inundables.jpg", width: 100%)
][
  Descarga la cartografía de zonas inundables del área que se ve en pantalla y
  la añade a ATAK como capa de imagen.

  Elija el periodo de retorno: *T=10 años* (alta probabilidad), *T=100* (media),
  *T=500* (baja), o las zonas de inundación *marina*.

  - Acerque el mapa: como máximo, unos 150 km de lado, en vista vertical.
  - La capa aparece en *Gestor de capas → Capa de imagen*. Desde ahí se oculta,
    se borra o se envía a otro equipo.

  Fuente: Ministerio para la Transición Ecológica y el Reto Demográfico (SNCZI),
  servicio INSPIRE de IDEE.
]
]

#tak-slide[
= Puntos de agua y helipuertos

Descarga de OpenStreetMap, para el área en pantalla (como máximo unos 60 km de
lado):

- *Rojo:* hidrantes, con tipo, diámetro y racores si están cartografiados.
- *Azul:* depósitos y balsas contra incendios. *Cian:* puntos de aspiración.
- *Naranja:* parques de bomberos.
- *Verde:* helipuertos, helisuperficies y zonas de aterrizaje de emergencia.

Se guardan en el dispositivo y siguen sin red. Si la unidad tiene relay, se piden
a él: el relay tiene preparados los de toda España y responde aunque los servidores
públicos de OpenStreetMap estén saturados.

*Cobertura:* solo aparece lo que han cartografiado los voluntarios de OSM; una zona
vacía no significa que no haya hidrantes. Compruébelos sobre el terreno.
Datos © colaboradores de OpenStreetMap (ODbL).
]

#tak-slide[
= Aviso METHANE y alcance de cámara

*Aviso METHANE* crea y envía a todos un aviso en la cruz central con los campos
del formato: incidente declarado, ubicación exacta, tipo, riesgos, accesos,
número de afectados (P1, P2, P3 y fallecidos) y servicios. No incluya datos
personales.

*Alcance de una cámara (dron o vigilancia)* dibuja en la cruz tres anillos: hasta
dónde se *detecta*, se *reconoce* y se *identifica* una persona o un vehículo.
Elija la cámara (térmica o visible) y qué se busca. Son distancias máximas por
píxeles con buen tiempo; en la práctica son menores.
]

#tak-slide[
= Tiempo y avisos en la cruz

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/tiempo.jpg", width: 100%)
][
  Para el punto bajo la cruz central del mapa:

  - *Avisos AEMET* en vigor que lo cubren, con su nivel y su texto.
  - *Observado:* último dato de la estación meteorológica más cercana con datos
    (hasta 60 km), con su distancia: viento, racha, temperatura, precipitación.
  - *Predicción:* las próximas 12 horas del municipio más cercano, con viento,
    rachas, probabilidad de lluvia y de tormenta.

  Las rachas de 36 km/h (10 m/s) o más se destacan. Requiere la clave de AEMET.
  Fuente: © AEMET.
]
]

#tak-slide[
= Marca INSARAG

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/insarag.jpg", width: 100%)
][
  Crea en la cruz un punto con el marcaje de un lugar de trabajo: equipo, nivel
  de evaluación (*ASR1* a *ASR5*), fecha, peligros y víctimas (*L* vivas
  rescatadas, *D* fallecidos recuperados, pendientes conocidas).

  Color del punto: *rojo* si hay peligros, *naranja* si quedan víctimas
  pendientes, *amarillo* en curso y *verde* terminado.

  Con *Enviar a todos* marcado, el punto se envía al crearlo. El marcaje queda en
  las observaciones del punto y se actualiza editándolo como cualquier otro.

  El formato de los campos debe validarse con la UME antes de usarlo en
  operaciones.
]
]

#tak-slide[
= Cuadrícula de sectores

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/cuadricula.jpg", width: 100%)
][
  Divide la zona alrededor de la cruz en sectores cuadrados de la cuadrícula UTM:
  filas *A, B, C…* de norte a sur y columnas *1, 2, 3…* de oeste a este. Cada
  sector es una forma de ATAK llamada «Sector B3», con la referencia MGRS de su
  esquina suroeste en las notas.

  - *Alinear con la cuadrícula MGRS* (por defecto): las esquinas caen en líneas
    MGRS múltiplos del lado, las mismas que leen un piloto o cualquier otro equipo
    en su carta. Por eso la cuadrícula se ve algo girada respecto al norte.
  - *Enviar a todos al crearla* (por defecto).
  - *Guardar también como KMZ* (por defecto), en `atak/tools/emergencias/
    cuadriculas/`, para otros sistemas o medios aéreos.

  Como máximo, 400 sectores. Una cuadrícula grande aparece poco a poco.
]
]

#tak-slide[
= Partes de incidencia y sectores

- *Parte de incidencia en la cruz:* se elige el tipo (vía cortada, derrumbe,
  inundación, víctima, foco de incendio, infraestructura u otro) y una nota
  breve, *sin datos personales*. Crea un punto rojo «PARTE Derrumbe 14:05» y lo
  envía a todos.
- *Foto:* toque el parte y use el clip de adjuntos de ATAK. *Sellar las fotos de
  un parte* añade a cada una una copia con la posición del parte y la hora.
- *Estado de un parte:* abierto (rojo), atendido (naranja) o cerrado (verde), con
  la unidad. Cada cambio queda anotado con hora y autor.
- *Estado del sector en la cruz:* sobre una cuadrícula ya creada, marca el sector
  como pendiente, en curso (amarillo) o revisado (verde), asigna un equipo y
  muestra cuántos quedan de cada estado.

Los partes y sectores son elementos normales de ATAK: se ven sin este plugin.
]

#tak-slide[
= Perímetro recorriendo

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/perimetro.jpg", width: 100%)
][
  Recorra a pie o en vehículo el borde de un incendio o de una zona inundada y
  el plugin lo convierte en un perímetro cerrado con su superficie.

  + Pulse *Perímetro recorriendo: empezar*. Hace falta posición GPS.
  + Recorra el borde. Se toma un punto cada 3 segundos si se ha movido al menos
    10 m. La traza roja muestra lo recorrido.
  + Pulse *Terminar perímetro*. Se cierra el polígono, se calculan la superficie
    (ha) y el perímetro (km), y se envía a todos.

  Sigue grabando aunque cierre el panel o cambie de herramienta. *Cancelar
  recorrido* lo descarta.
]
]

#tak-slide[
= Personas buscadas en una catástrofe

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/buscadas.jpg", width: 100%)
][
  Para víctimas en la zona de una catástrofe. La búsqueda de una persona
  desaparecida fuera de una catástrofe corresponde a la Guardia Civil.

  - *Importar posiciones:* un CSV o GeoJSON (del 112, la Guardia Civil, una
    operadora…) copiado en `atak/tools/emergencias/buscadas/`. Columnas: nombre,
    ref, lat, lon, radio (m), hora, fuente, notas.
  - *Persona buscada en la cruz:* una a mano.
  - Cada persona es un punto con su *círculo de incertidumbre*.
  - *Cambiar estado:* *rojo* buscada, *verde* localizada, *gris* fallecida. Se
    envía a todos y funciona desde cualquier equipo con el plugin.

  *Datos personales:* por defecto se envía solo la referencia (B-001), no el
  nombre. El nombre se ve solo en el equipo que la creó, en la lista de *Cambiar
  estado*. Al borrar el punto se borran también su círculo y ese nombre.
]
]

#tak-slide[
= Mapas de Copernicus EMS

#toolbox.side-by-side(columns: (6fr, 6fr))[
  #image("em/mapa_copernicus.jpg", width: 100%)
][
  En *AJUSTES*, *Descargar mapas de una activación* lista las activaciones del servicio de
  cartografía rápida de Copernicus en España. Al elegir una, se descargan sus
  productos vectoriales:

  - *Contorno morado:* zona de interés (AOI) de la activación.
  - *Azul:* zona inundada o huella de la inundación.
  - Edificios, vías e instalaciones por daño: *rojo* destruido, *naranja*
    dañado, *amarillo* posiblemente dañado. Lo que no tiene daño visible no se
    dibuja.

  Los mapas se guardan en el dispositivo; *Quitar del dispositivo* los borra. Los
  contornos se simplifican unos 5 m (más si hay muchos mapas) para ahorrar memoria.
]
]

#tak-slide[
= Ajustes y relay de la unidad

Ajustes en *Configuración → Preferencias de herramientas → Emergencias ES*,
donde también está este manual:

- *Clave NASA FIRMS* (gratuita en `firms.modaps.eosdis.nasa.gov/api/map_key`).
- *Clave AEMET OpenData* (gratuita en `opendata.aemet.es`).
- *Equipo INSARAG* que sale por defecto en el marcaje (p. ej. ESP-UME).
- *Dirección del relay* y *token*, si la unidad lo usa.

*Relay de la unidad (opcional).* Es un contenedor ligero que descarga los datos
una sola vez y los sirve a todos los terminales de la unidad, con una única clave para
todos. Se configura importando el paquete que entrega el administrador. Si el
relay no sirve una fuente o deja de responder, cada terminal la pide directamente si
puede, y el panel lo indica.

*Capas del servidor.* El relay puede ofrecer capas propias de la unidad. Salen al final
de la pestaña *Capas*, apagadas hasta que se activan, con su leyenda y su fuente.
]

#tak-slide[
= Fuentes y avisos legales

- *EFFIS y Copernicus EMS:* Unión Europea, Copernicus Emergency Management
  Service (CC BY 4.0).
- *NASA FIRMS:* datos abiertos de NASA (LANCE FIRMS).
- *Sismos:* Instituto Geográfico Nacional.
- *Carreteras:* Dirección General de Tráfico (punto de acceso nacional, DATEX II).
- *Avisos y tiempo:* © AEMET.
- *Embalses:* MITECO, Boletín Hidrológico. *Ríos de Cataluña:* datos abiertos
  de la Agència Catalana de l'Aigua.
- *Zonas inundables:* Ministerio para la Transición Ecológica y el Reto
  Demográfico (SNCZI), servicio INSPIRE de IDEE.
- *Puntos de agua y helipuertos:* © colaboradores de OpenStreetMap (ODbL).
- *Marcaje INSARAG:* basado en las Guías INSARAG (Naciones Unidas, OCHA).
  Emergencias ES no es un producto de INSARAG ni de ninguno de estos organismos.
]
