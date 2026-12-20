<div align="center">

<img src="plugins/EmergenciasES/app/src/main/res/drawable/ic_launcher.png" width="96" alt="Icono de Emergencias ES">

# Emergencias ES

[![ATAK-CIV](https://img.shields.io/badge/ATAK--CIV-5.9-blue.svg)](https://tak.gov)
[![Versión](https://img.shields.io/badge/Versión-v0.3.1-brightgreen.svg)](https://github.com/carlosgt91/emergencias-es/releases/tag/v0.3.1)
[![Firmado](https://img.shields.io/badge/APK-firmado%20por%20tak.gov-success.svg)](#-instalación)
[![Licencia](https://img.shields.io/badge/Licencia-uso%20no%20comercial-lightgrey.svg)](AVISOS.md)

**Los datos de emergencias de España y las herramientas de campo, dentro de ATAK.**  
*Incendios, inundaciones, terremotos, avisos meteorológicos y carreteras cortadas,*  
*con zonas, sectores, personas buscadas y perímetros compartidos con todo el equipo.*

### [⬇️ Descargar el APK](https://github.com/carlosgt91/emergencias-es/releases/download/v0.3.1/ATAK-Plugin-EmergenciasES-0.3.1--5.9.0-civ-release.apk) · [📖 Manual (PDF)](https://github.com/carlosgt91/emergencias-es/releases/download/v0.3.1/Emergencias-ES-0.3.1-manual.pdf)

</div>

---

## 📌 Qué es

**Emergencias ES** es un plugin gratuito de [ATAK](https://tak.gov) para los servicios de
emergencia españoles: bomberos, protección civil, sanitarios, rescate, fuerzas de
seguridad y voluntariado. Pone en el mapa las fuentes oficiales españolas y europeas que
ATAK no trae, y añade las herramientas que hacen falta sobre el terreno.

* **Sin servidor propio.** Cada móvil consulta directamente a los organismos.
* **Se comparte con todos.** Lo que se crea es un elemento normal de ATAK: lo ven también los equipos que no tienen el plugin.
* **Aguanta sin cobertura.** Conserva en el móvil el último dato bueno e indica su antigüedad.

| Capas | Zonas y personas buscadas |
| :---: | :---: |
| <img src="plugins/EmergenciasES/docs/user_manual/em/capas.jpg" width="420" alt="Panel de capas"> | <img src="plugins/EmergenciasES/docs/user_manual/em/zonas.jpg" width="420" alt="Zonas de evacuación y personas buscadas"> |
| **Mapa de daños de Copernicus EMS** | **Tiempo y avisos en un punto** |
| <img src="plugins/EmergenciasES/docs/user_manual/em/mapa_copernicus.jpg" width="420" alt="Inundación y edificios dañados"> | <img src="plugins/EmergenciasES/docs/user_manual/em/tiempo.jpg" width="420" alt="Avisos, observación y predicción de AEMET"> |

---

## 🗺️ Capas de datos

| Capa | Qué muestra | Fuente | Clave |
| :--- | :--- | :--- | :---: |
| 🔥 **Focos activos** | Últimas 6, 12, 24 o 48 horas | EFFIS | No |
| 🟫 **Áreas quemadas** | Últimos 30 días | EFFIS | No |
| 🛰️ **Focos por satélite** | Detecciones VIIRS | NASA FIRMS | Gratuita |
| 🌍 **Terremotos** | Últimos 10 días, desde magnitud 2, 3 o 4 | IGN | No |
| 🌊 **Activaciones Copernicus** | Zonas inundadas y daños en edificios y vías | Copernicus EMS | No |
| ⚠️ **Avisos meteorológicos** | Meteoalerta por niveles | AEMET | Gratuita |
| 🚧 **Carreteras** | Cortes, inundaciones, desprendimientos y peligros | DGT, Servei Català de Trànsit y Trafikoa | No |
| 💧 **Nivel de los ríos** | Nivel y caudal por umbral, solo en la cuenca del Duero | CHD | No |

La capa de carreteras cubre toda España. Algunos cortes se publican sin coordenadas y no se pueden dibujar: el panel indica cuántos. De los tramos de más de 5 km se marcan solo los dos extremos, porque la fuente no da el trazado.

---

## 🧰 Herramientas de campo

**En todas las emergencias**
* **Zonas** de trabajo, evacuación, exclusión y logística a partir de un dibujo de ATAK, con estado y unidad asignada.
* **Importar zonas** en KML, KMZ o GeoJSON, y **exportar el parte** en KMZ y CSV (se abre en Excel).
* **Puntos logísticos**: punto de reunión, PMA, helisuperficie…
* **Tiempo en la cruz**: avisos en vigor, estación más cercana y predicción a 12 horas.

**Búsqueda y rescate**
* **Cuadrícula de sectores** alineada con MGRS, hasta 400 sectores, con exportación a KMZ.
* **Marcaje INSARAG** de estructuras: equipo, nivel ASR, peligros y víctimas.
* **Personas buscadas** en la zona de una catástrofe, con su círculo de incertidumbre y su estado.

**Inundaciones**
* **Zonas inundables** oficiales (SNCZI) con periodos de retorno de 10, 100 y 500 años.
* **Puntos de agua y helipuertos** de OpenStreetMap: hidrantes, depósitos, balsas y parques de bomberos.

**Incendios**
* **Perímetro recorriendo el borde**, a pie o en vehículo, con la superficie en hectáreas.

---

## 📲 Instalación

| Versión | Fichero | ATAK |
| :--- | :--- | :--- |
| **0.3.1** | [`ATAK-Plugin-EmergenciasES-0.3.1--5.9.0-civ-release.apk`](https://github.com/carlosgt91/emergencias-es/releases/download/v0.3.1/ATAK-Plugin-EmergenciasES-0.3.1--5.9.0-civ-release.apk) | ATAK-CIV 5.9 |

1. Instale **ATAK-CIV 5.9** desde Google Play o [tak.gov](https://tak.gov). El plugin no carga en otras versiones.
2. Descargue el APK en el móvil y ábralo para instalarlo.
3. Abra ATAK y acepte cuando pregunte si desea cargar **Emergencias ES**.
4. Ábralo desde el menú de herramientas de ATAK.

El APK está **firmado por tak.gov**, requisito para cargar en el ATAK oficial.

### Claves gratuitas (opcional)

Solo hacen falta para los avisos y el tiempo de AEMET y para los focos de NASA FIRMS. Se
ponen en *Configuración → Preferencias de herramientas → Emergencias ES*, donde también
está el manual:

* **AEMET OpenData:** [opendata.aemet.es](https://opendata.aemet.es)
* **NASA FIRMS:** [firms.modaps.eosdis.nasa.gov/api/map_key](https://firms.modaps.eosdis.nasa.gov/api/map_key)

> 💡 **Antes de salir a una zona con mala cobertura**, abra el panel con conexión y descargue las zonas inundables y los mapas de Copernicus que vaya a necesitar.

---

## ⚠️ Limitaciones

* **Es una ayuda, no una fuente oficial.** No sustituye al 112, a la dirección de la emergencia ni a los avisos de cada organismo.
* **Los puntos de agua no son un inventario.** Solo aparece lo que han cartografiado los voluntarios de OpenStreetMap; compruébelo sobre el terreno.
* **El marcaje INSARAG** debe validarse con su unidad antes de usarlo en operaciones.
* **Es una versión temprana (0.3).** La versión firmada se ha probado en un Samsung S21 con ATAK 5.9; las capas con clave, solo en versiones anteriores. [Cuente lo que falle](https://github.com/carlosgt91/emergencias-es/issues), sin incluir datos reales de una intervención.

---

## 🔒 Privacidad y comunicaciones

* **Sin telemetría, sin cuentas y sin puertos a la escucha.**
* A los organismos solo se les pide la información; algunas consultas (tiempo, zonas inundables, puntos de agua) indican la zona del mapa o el municipio.
* Lo que usted crea y envía va por los canales de ATAK, a los equipos y servidores que tenga configurados.
* **Personas buscadas:** por defecto se envía solo una referencia (`B-001`), no el nombre, que se queda en el móvil que la creó. Trate esos datos conforme al RGPD.

<details>
<summary><b>Servidores a los que se conecta</b> (solo HTTPS saliente, puerto 443)</summary>

| Servidor | Uso |
| :--- | :--- |
| `maps.effis.emergency.copernicus.eu` | Focos y áreas quemadas |
| `rapidmapping.emergency.copernicus.eu` | Activaciones de Copernicus EMS |
| `firms.modaps.eosdis.nasa.gov` | NASA FIRMS (con clave) |
| `www.ign.es` | Terremotos |
| `opendata.aemet.es` | AEMET (con clave) |
| `nap.dgt.es` | Carreteras |
| `datos.chduero.es` | Nivel de los ríos (Duero) |
| `servicios.idee.es` | Zonas inundables |
| `overpass-api.de`, `overpass.private.coffee`, `overpass.kumi.systems` | Puntos de agua |

La lista está cerrada en el código: el plugin rechaza cualquier otro servidor, también en
las redirecciones. La única excepción es el relay de la unidad, si se configura.
</details>

---

## 📡 Relay para una unidad (opcional)

Si varios móviles comparten un enlace limitado, un pequeño contenedor descarga los datos
una sola vez y los reparte por la red local, con una única clave para todos.
Instrucciones en [`relay/`](relay/README.md).

---

## 🗂️ Fuentes de datos

| Fuente | Titular y condiciones |
| :--- | :--- |
| EFFIS y Copernicus EMS | Unión Europea, Copernicus Emergency Management Service (CC BY 4.0) |
| NASA FIRMS | Datos abiertos de la NASA |
| Terremotos | Instituto Geográfico Nacional |
| Avisos y tiempo | © AEMET |
| Carreteras | Dirección General de Tráfico, Servei Català de Trànsit y Trafikoa (Gobierno Vasco), punto de acceso nacional |
| Nivel de los ríos | Confederación Hidrográfica del Duero, portal de datos abiertos (datos provisionales) |
| Zonas inundables | Ministerio para la Transición Ecológica y el Reto Demográfico (SNCZI) |
| Puntos de agua y helipuertos | © colaboradores de OpenStreetMap (ODbL) |
| Municipios | Wikidata (CC0) |

Es un proyecto personal. No está afiliado a estos organismos, a INSARAG ni a ningún
servicio de emergencias, ni avalado por ellos.

---

## 🛠️ Desarrollo

```
plugins/EmergenciasES/   plugin de ATAK (Java, Gradle)
relay/                   contenedor opcional (Python, sin dependencias)
```

Hacen falta Java 17, el SDK de Android y el SDK de ATAK-CIV 5.9, que se descarga de
[tak.gov](https://tak.gov) y no puede incluirse aquí.

1. En `plugins/EmergenciasES/`, cree `local.properties` con las rutas de los dos SDK:
   ```properties
   sdk.dir=/ruta/a/android-sdk
   sdk.path=/ruta/a/ATAK-CIV-5.9.0.3
   takdev.plugin=/ruta/a/ATAK-CIV-5.9.0.3/atak-gradle-takdev.jar
   ```
2. Cree `gradle.properties` con esta línea:
   ```properties
   android.useAndroidX=true
   ```
3. Pruebe y compile:
   ```bash
   ./gradlew testCivDebugUnitTest
   ./gradlew assembleCivDebug
   ```

La compilación local solo carga en el ATAK de desarrollo del SDK. Las versiones que se
distribuyen las compila y firma tak.gov.

---

## 📄 Licencia

**[PolyForm Noncommercial 1.0.0](LICENSE.md): gratuito para uso no comercial.**

* ✅ Los servicios de emergencia, las administraciones públicas y las entidades sanitarias, benéficas o educativas pueden usarlo, modificarlo y repartirlo.
* ❌ No se puede vender, ni incluir en un producto o servicio de pago.

Más detalle, y cómo pedir autorización para otros usos, en [AVISOS.md](AVISOS.md).
