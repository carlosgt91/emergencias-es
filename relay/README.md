# Servidor de Emergencias ES (relay)

Un contenedor pequeño que descarga cada fuente **una sola vez para toda la unidad** y la
reparte a los móviles. Guarda las claves de AEMET y de NASA FIRMS, de modo que **ningún
usuario tiene que pedir la suya**, y puede ofrecer capas nuevas sin actualizar el plugin.

Es opcional: sin él, el plugin lee directamente las fuentes. Si deja de responder, cada
móvil vuelve a leer por su cuenta lo que puede y lo indica en el panel.

No modifica el TAK Server ni se instala dentro de él. Necesita el plugin 0.4.1 o posterior
para todo lo que se describe aquí.

## Qué hace falta

* Una máquina Linux con [Docker y Docker Compose](https://docs.docker.com/engine/install/):
  la del TAK Server u otra que vean los móviles.
* Salida a internet por HTTPS (puerto 443).
* Un puerto libre al que lleguen los móviles por la misma red o VPN que usan para el TAK
  Server. En esta guía, el **8095**.

## Montaje paso a paso

### 1. Pedir las claves

Son gratuitas y basta con una de cada para toda la unidad. Conviene usar un correo de la
unidad. Sin ellas funciona todo menos AEMET y FIRMS.

**AEMET OpenData** (avisos y tiempo)

1. Entre en [opendata.aemet.es](https://opendata.aemet.es/centrodedescargas/inicio) y pulse *Obtención de API Key → Solicitar*.
2. Escriba el correo, marque «No soy un robot» y pulse *Enviar*.
3. Llega un primer correo de `opendata_apikey@aemet.es`. **Pulse el enlace de confirmación antes de 5 días.**
4. Llega un segundo correo, «Alta en el servicio AEMET OpenData», con la clave: un texto largo que suele empezar por `eyJ`. Cópielo entero; lo habitual es dejarse el primer o el último carácter.

La clave vale 3 meses: apunte la fecha y pida otra antes. Admite 40 conexiones por minuto. El relay guarda las
respuestas para no agotarlas.

**NASA FIRMS** (focos por satélite)

1. Entre en [firms.modaps.eosdis.nasa.gov/api/map_key](https://firms.modaps.eosdis.nasa.gov/api/map_key/) y pulse *Get MAP_KEY*.
2. Escriba el correo. La clave llega a ese buzón.

El límite es de 5000 operaciones cada 10 minutos, muy por encima de lo que usa el relay.

### 2. Instalar el relay

En el servidor:

```bash
git clone https://github.com/carlosgt91/emergencias-es.git
cd emergencias-es/relay
printf '%s=\n' RELAY_PUERTO_PUBLICO RELAY_TOKEN RELAY_CLAVE_AEMET RELAY_CLAVE_FIRMS RELAY_CLAVE_SAIH_EBRO > .env   # y rellene los valores
chmod 600 .env
openssl rand -hex 24      # genera la contraseña (RELAY_TOKEN)
nano .env                 # pegue la contraseña y las dos claves
docker compose up -d --build
```

| En `.env` | Qué es |
| :--- | :--- |
| `RELAY_PUERTO_PUBLICO` | Puerto para los móviles. Si lo deja vacío, 8080 |
| `RELAY_TOKEN` | Contraseña entre los móviles y el relay. **Vacía, cualquiera que llegue al puerto puede usarlo** |
| `RELAY_CLAVE_AEMET`, `RELAY_CLAVE_FIRMS` | Las claves del paso 1 |
| `RELAY_CLAVE_SAIH_EBRO` | Opcional: clave del SAIH Ebro (saihebro.com/usuarios/registro). Sin ella, el servidor no da el Ebro (cada móvil puede leerlo con su propia clave) |
| `RELAY_DIRECCION` | Opcional: dirección local en la que escucha. Por defecto, todas |

**Dónde van las claves.** Todas en `relay/.env`, y en ningún otro fichero del repositorio
(`.env` está en `.gitignore`). Si una función nueva necesita otra clave, añada su línea vacía
a `.env` y a la tabla de arriba, y pásela al contenedor en `compose.yaml`.

Sin servidor, cada móvil lleva sus propias claves en *Ajustes → Preferencias de herramientas →
Emergencias ES*.

### 3. Comprobar que funciona

Espere un minuto y ejecute:

```bash
curl localhost:8095/salud                                        # debe responder: ok
curl -H "Authorization: Bearer SU_TOKEN" localhost:8095/v1/fuentes   # estado de cada fuente
```

En la segunda respuesta, `"error": null` es que la fuente va bien. Después abra
`http://IP-DEL-SERVIDOR:8095/salud` en el navegador de un móvil: si no sale `ok`, falta
abrir el puerto en el cortafuegos.

### 4. Configurar los móviles con un paquete

Para que nadie tenga que escribir direcciones, el relay genera un paquete de datos de ATAK.
Ponga la dirección **que ven los móviles**, no `localhost`:

```bash
docker compose exec -T relay python /app/paquete_atak.py http://IP-DEL-SERVIDOR:8095 > Emergencias-ES.zip
```

Lleva la dirección y la contraseña del relay, no las claves de AEMET ni de FIRMS. Repártalo
solo a su unidad, por cualquiera de estas vías:

* **Desde el TAK Server, a todos.** En la web de administración, cree un perfil de dispositivo (*Device Profiles*), añádale el zip y márquelo para aplicarse al enrolar o al conectar. Al conectar, solo lo reciben los móviles que tengan activada en ATAK la opción de aplicar los perfiles del servidor.
* **Como paquete de datos.** Súbalo al TAK Server o envíelo por el chat de ATAK.
* **A mano.** Copie el zip al móvil y, en ATAK, *Import → Local SD*, elija el fichero y pulse *Copy*.

Sin paquete, se puede escribir en *Configuración → Preferencias de herramientas →
Emergencias ES → Dirección del relay* y *Token del relay*.

En el panel del plugin, la pestaña *Capas* debe mostrar «Relay http://…».

## Seguridad

El relay sirve HTTP sin cifrar. Dentro de la VPN o de la red local de la unidad, es
suficiente con el token. **No abra el puerto a internet tal cual.** Docker publica los puertos sin
pasar por las reglas de `ufw`: limítelo con `RELAY_DIRECCION` (por ejemplo, la dirección de
la VPN) o con el cortafuegos perimetral.

Si los móviles entran por internet, póngalo detrás de un proxy con HTTPS. Con
[Caddy](https://caddyserver.com), un dominio propio y `RELAY_DIRECCION=127.0.0.1`:

```
emergencias.ejemplo.es {
    reverse_proxy 127.0.0.1:8095
}
```

y genere el paquete con `https://emergencias.ejemplo.es`. El certificado debe ser de una
autoridad pública (Caddy lo obtiene solo): el plugin no acepta los que firma el propio TAK
Server.

## Si algo falla

| Qué se ve | Causa probable |
| :--- | :--- |
| El panel dice «servidor: …; lectura directa» | El móvil no llega al relay: VPN, dirección o cortafuegos |
| `HTTP 401` en el panel | El token del móvil no coincide con el de `.env` |
| `HTTP Error 401` en `aemet_avisos_0` | La clave de AEMET está mal copiada; puede pedir otra |
| `HTTP Error 400` en `firms_…` | La clave de FIRMS está mal copiada |
| `port is already allocated` al arrancar | Otro servicio usa el puerto: cambie `RELAY_PUERTO_PUBLICO` |
| Una cuenca o fuente suelta con error | Ese servicio no responde; se conserva el último dato bueno |

Registro: `docker compose logs --tail 50 relay`. Tras cambiar `.env`: `docker compose up -d`.

## Actualizar

```bash
git pull && docker compose up -d --build
```

Si cambia la dirección o el token, genere y reparta otro paquete.

---

# Referencia técnica

## Rutas

| Ruta | Respuesta |
| :--- | :--- |
| `GET /salud` | `ok` |
| `GET /v1/fuentes` | Estado de cada fuente (JSON) |
| `GET /v1/<fuente>_<n>` | Último dato descargado, tal como lo dio el origen |
| `GET /v1/capas` | Catálogo de capas ya traducidas y cómo se pintan |
| `GET /v1/capa/<id>` | Una capa del catálogo (GeoJSON); 503 si aún no hay datos |
| `GET /v1/aemet/<ruta>` | Predicción, observación y avisos para «Tiempo en la cruz» (solo esas rutas) |
| `GET /v1/puntosagua?bbox=s,w,n,e` | Puntos de agua y helipuertos de la zona |

## Añadir una capa

Una capa nueva de puntos, líneas o zonas con ficha no exige cambiar ni firmar el plugin.
Basta con añadirla a `CAPAS` en `relay.py`: `id -> (descripción, función que da la capa)`.

Descripción:

| Campo | Uso |
| :--- | :--- |
| `id`, `titulo` | Identificador y nombre que sale en el panel |
| `minutos` | Cada cuánto la pide el plugin |
| `filtro` | `"nivel"` para ofrecer el filtro amarillo, naranja y rojo |
| `leyenda` | Lista de `["#RRGGBB", "texto"]` |
| `pie` | Fuente, condiciones y límites del dato |
| `sustituye` | Solo si reemplaza a una capa propia del plugin (los ríos) |

La función devuelve un `FeatureCollection` con `caduca_min` (minutos a partir de los que un
dato se marca como antiguo) y `sin_actualizar` (zonas que han fallado). Cada elemento lleva
`id` y, en `properties`: `titulo`, `nivel` (0 a 3, o `null` sin dato), `hora` (milisegundos,
o `null`), `detalle` (texto de la ficha) y, si hace falta, `color`. En `detalle`, el
plugin sustituye `{hora}` y `{antigua}`. `rios.py` sirve de ejemplo.

`estaciones_rio.txt` y `rios.py` deben dar lo mismo que `EstacionesRio.java` y `Rios.java`.
Tras cambiar uno, `python test_rios.py` regenera la muestra con la que los compara el plugin.

## Pruebas

```bash
docker run --rm -v "$PWD":/app:ro -w /app python:3.12-slim \
  sh -c "pip install -q pytest && python -m pytest -q -p no:cacheprovider"
```
