"""Relay de Emergencias ES.

Descarga periódicamente las fuentes de datos una sola vez para toda la unidad
(un único consumo del enlace, p. ej. Starlink) y las sirve en la red local a
los terminales ATAK. Solo biblioteca estándar: imagen pequeña y sin
dependencias que mantener.

Endpoints:
  GET /salud              -> 200 "ok"
  GET /v1/fuentes         -> JSON con el estado de cada fuente
  GET /v1/puntosagua?bbox=s,w,n,e -> puntos de agua y helipuertos de esa zona
                             (JSON de Overpass; ver puntosagua.py)
  GET /v1/<fuente>_<n>    -> último dato descargado de esa parte, tal cual lo dio el origen
                             (los mismos ids y partes que datos/Fuente.java del plugin)
  GET /v1/aemet/<ruta>    -> predicción, estación más cercana y avisos para «Tiempo en la
                             cruz», con la clave del relay (solo las rutas de AEMET_RUTAS)
  GET /v1/capas           -> catálogo: qué capas ya traducidas hay y cómo se pintan
  GET /v1/capa/<id>       -> una de ellas, en GeoJSON. El plugin pinta cualquiera del
                             catálogo: añadir una aquí no obliga a firmarlo otra vez

Claves opcionales (variables de entorno): RELAY_CLAVE_FIRMS y RELAY_CLAVE_AEMET. Sin
ellas, esas fuentes no se sirven y el plugin las pide directamente con la suya.
"""

import gzip
import json
import logging
import os
import re
import threading
import time
import urllib.request
from collections import defaultdict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import puntosagua
import rios

DATOS = Path(os.environ.get("RELAY_DATOS", "/datos"))
PUERTO = int(os.environ.get("RELAY_PUERTO", "8080"))
TOKEN = os.environ.get("RELAY_TOKEN", "")  # vacío = sin autenticación (solo LAN de confianza)
MAX_BYTES = 50 * 1024 * 1024
AGENTE = "EmergenciasES-relay/0.1"

CLAVE_FIRMS = os.environ.get("RELAY_CLAVE_FIRMS", "").strip()
CLAVE_AEMET = os.environ.get("RELAY_CLAVE_AEMET", "").strip()
CLAVE_EBRO = os.environ.get("RELAY_CLAVE_SAIH_EBRO", "").strip()
EBRO_API = "https://www.saihebro.com/datos/apiopendata"
EBRO_PAUSA = 13  # la API admite 5 llamadas por minuto, de hasta 100 señales

# Igual que datos/Fuente.java del plugin: mismos ids, partes, orden y URL.
# El plugin pide /v1/<id>_<n> para n = 0 .. partes-1. Mantener las dos listas a la par.
CAJAS = ["-10,35.5,5,44", "-18.5,27.5,-13,29.5"]  # península + Baleares, Canarias
EFFIS = "https://maps.effis.emergency.copernicus.eu/"
SENSORES_FIRMS = ["VIIRS_NOAA20_NRT", "VIIRS_NOAA21_NRT", "VIIRS_SNPP_NRT"]
AEMET_AVISOS = "avisos_cap/ultimoelaborado/area/esp"
AEMET_API = "https://opendata.aemet.es/opendata/api/"


def _wfs(servicio: str, capa: str, caja: str) -> str:
    return (f"{EFFIS}{servicio}?service=WFS&version=1.1.0&request=GetFeature"
            f"&typename={capa}&outputFormat=application/json;%20subtype=geojson&bbox={caja}")


def construir_fuentes() -> dict:
    """nombre -> (url o "aemet:<ruta>", intervalo en segundos, content-type servido)."""
    f = {}
    for n, c in enumerate(CAJAS):
        f[f"effis_focos_{n}"] = (_wfs("gwis", "ms:all.hs.today.points", c), 30 * 60, "application/json")
        f[f"effis_perimetros_{n}"] = (_wfs("effis", "ms:modis.ba.poly.month", c), 180 * 60, "application/json")
    if CLAVE_FIRMS:
        n = 0
        for s in SENSORES_FIRMS:
            for c in CAJAS:
                f[f"firms_{n}"] = (f"https://firms.modaps.eosdis.nasa.gov/api/area/csv/{CLAVE_FIRMS}/{s}/{c}/1",
                                   30 * 60, "text/csv")
                n += 1
    f["ign_sismos_0"] = ("https://www.ign.es/web/resources/sismologia/tproximos/terremotos.js",
                          10 * 60, "application/javascript")
    f["miteco_embalses_0"] = (
        "https://services-eu1.arcgis.com/RvnYk1PBUJ9rrAuT/arcgis/rest/services/Embalses_Mapa/FeatureServer/0/"
        "query?where=1%3D1&outFields=embalse_nombre,ambito_nombre,agua_total,agua_actual,Porcentaje_Reserva,"
        "Variacion_Porcentaje,fecha&outSR=4326&f=geojson", 12 * 3600, "application/json")
    # ~4 MB de DATEX II; el plugin lo filtra al leerlo (datos/Dgt.java)
    f["dgt_0"] = ("https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml",
                  10 * 60, "application/xml")
    f["chd_aforos_0"] = ("https://datos.chduero.es/dataset/3bc3143d-bd3a-4344-870a-2a9f0b3494db/"
                         "resource/ae2e72f4-9bb7-4933-b10b-71fdd71ec4b4/download/estado_aforos.json",
                         10 * 60, "application/json")
    # Cantábrico (niveles y caudales, HTML) y Segura: datos/Rios.java, mismo orden. Lo que
    # sigue a «#post=» se envía como formulario.
    chc = "https://visor.saichcantabrico.es/wp-admin/admin-ajax.php#post=action="
    f["chd_aforos_1"] = (chc + "tabla_nivel", 15 * 60, "text/html; charset=utf-8")
    f["chd_aforos_2"] = (chc + "tabla_caudal", 15 * 60, "text/html; charset=utf-8")
    f["chd_aforos_3"] = ("https://saihweb.chsegura.es/apps/iVisor/obtener_datos.php"
                         "#post=action=consultar_cauces_topo", 15 * 60, "application/json")
    # Miño-Sil, Hidrosur y Guadalquivir (una página por zona), HTML. Tras «#cookie=» va una
    # cookie fija: sin la del idioma, el Miño-Sil redirige sin fin.
    f["chd_aforos_4"] = ("https://saih.chminosil.es/index.php?url=/datos/resumen#cookie=lang=es",
                         15 * 60, "text/html; charset=iso-8859-1")
    f["chd_aforos_5"] = ("https://www.redhidrosurmedioambiente.es/saih/resumen/rios",
                         15 * 60, "text/html; charset=utf-8")
    for n, zona in enumerate(("AforosSE", "AforosCO", "AforosGR", "aforosJA"), 6):
        f[f"chd_aforos_{n}"] = (f"https://www.chguadalquivir.es/saih/{zona}.aspx",
                                15 * 60, "text/html; charset=utf-8")
    # Guadiana y Cataluña: sus visores dan a cualquier visitante una sesión de invitado.
    f["chd_aforos_10"] = ('https://siraguadiana.com/backend/Visor/resourceByID#sesion=sira'
                          '#json={"id":"NR","type":"ficha_redes_control"}', 15 * 60, "application/json")
    f["chd_aforos_11"] = ("https://aplicacions.aca.gencat.cat/sdim2/apirest/data/AFORAMENT-EST?limit=150",
                          15 * 60, "application/json")
    if CLAVE_EBRO:
        f["chd_aforos_12"] = ("ebro:", 15 * 60, "application/json")
    # Cataluña (SCT) y País Vasco (Trafikoa), DATEX II 1.0 (datos/Datex1.java)
    for n, zona in ((1, "sct"), (2, "dt-gv")):
        f[f"dgt_{n}"] = (f"https://nap.dgt.es/datex2/{zona}/SituationPublication/all/content.xml",
                         10 * 60, "application/xml")
    f["copernicus_0"] = ("https://rapidmapping.emergency.copernicus.eu/backend/dashboard-api/"
                         "public-activations-info/?country=Spain&limit=100", 60 * 60, "application/json")
    if CLAVE_AEMET:
        f["aemet_avisos_0"] = ("aemet:" + AEMET_AVISOS, 15 * 60, "application/x-tar")
    return f


FUENTES = construir_fuentes()

log = logging.getLogger("relay")
_estado = {n: {"actualizado": None, "error": None, "bytes": 0} for n in FUENTES}
_cerrojo = threading.Lock()
_puntos_agua = puntosagua.PuntosAgua(DATOS)


# visor -> (dirección que da la sesión, campo con el testigo, cabecera, prefijo)
INVITADO = {
    "sira": ('https://siraguadiana.com/backend/security/getProfile#json={"COD_USUARIO":"public",'
             '"ORIGIN":"db","APP":"VISOR","CASTICKET":null}', "sesionId", "AUTHJWT", ""),
}


def _leer(url: str, timeout: int = 60) -> bytes:
    """Tras la URL pueden ir «#post=», «#json=», «#cookie=» y «#sesion=», como en net/Red.java."""
    url, *resto = url.split("#")
    op = dict(x.split("=", 1) for x in resto)
    cabeceras = {"User-Agent": AGENTE}
    if "cookie" in op:
        cabeceras["Cookie"] = op["cookie"]
    if "json" in op:
        cabeceras["Content-Type"] = "application/json"
    if "sesion" in op:
        pedir, campo, cabecera, prefijo = INVITADO[op["sesion"]]
        cabeceras[cabecera] = prefijo + json.loads(_leer(pedir, timeout))[campo]
    cuerpo = op.get("json", op.get("post", "")).encode() or None
    req = urllib.request.Request(url, data=cuerpo, headers=cabeceras)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        datos = r.read(MAX_BYTES + 1)
    if len(datos) > MAX_BYTES:
        raise ValueError(f"respuesta mayor de {MAX_BYTES} bytes")
    return datos


def _aemet(ruta: str) -> bytes:
    """AEMET OpenData en dos pasos: la API da una URL de un solo uso con los datos."""
    cab = json.loads(_leer(f"{AEMET_API}{ruta}?api_key={CLAVE_AEMET}", 30).decode("latin-1"))
    if cab.get("estado") != 200 or not cab.get("datos"):
        raise ValueError(f"AEMET {cab.get('estado')}: {cab.get('descripcion', '')}")
    return _leer(cab["datos"])


def _ebro() -> bytes:
    """Todas las señales, en tandas de 100; si una falla, se conserva lo anterior entero."""
    todo = []
    for i in range(0, len(rios.SENALES_EBRO), 100):
        if i:
            time.sleep(EBRO_PAUSA)
        lote = ",".join(rios.SENALES_EBRO[i:i + 100])
        datos = json.loads(_leer(f"{EBRO_API}?senal={lote}&inicio=&apikey={CLAVE_EBRO}", 30))
        if not isinstance(datos, list):
            raise ValueError("el SAIH Ebro no devolvió una lista")
        todo += datos
    return json.dumps(todo).encode()


# Lo que piden «Tiempo en la cruz» (aemet/AemetWeather.java) y «Aludes» -> segundos que vale lo guardado.
# Lista cerrada: el relay no es un acceso libre a AEMET con la clave de la unidad.
AEMET_RUTAS = {
    r"prediccion/especifica/municipio/horaria/[0-9]{5}": 3600,
    r"observacion/convencional/datos/estacion/[0-9A-Z]{4,6}": 1800,
    r"valores/climatologicos/inventarioestaciones/todasestaciones": 30 * 86400,
    r"prediccion/especifica/nivologica/[01]": 3600,
    r"prediccion/especifica/monta%C3%B1a/pasada/area/(peu1|nav1|arn1|cat1|rio1|arn2|mad2|gre1|nev1)/dia/[01]": 3600,
}
AEMET_REINTENTO = 300  # tras un fallo, no se repite antes: AEMET admite 40 conexiones/minuto
_aemet_fallos = {}  # ruta -> (cuándo, motivo)
_aemet_cerrojos = defaultdict(threading.Lock)  # uno por ruta


def aemet_a_demanda(ruta: str):
    """(código, cuerpo). Una sola petición a AEMET por ruta, la pidan los móviles que la pidan."""
    vale = next((s for r, s in AEMET_RUTAS.items() if re.fullmatch(r, ruta)), None)
    if not CLAVE_AEMET or vale is None:
        return 404, b"no existe"
    fichero = DATOS / ("tiempo_" + ruta.replace("/", "_"))
    with _aemet_cerrojos[ruta]:
        if fichero.exists() and time.time() - fichero.stat().st_mtime < vale:
            return 200, fichero.read_bytes()
        cuando, motivo = _aemet_fallos.get(ruta, (0, ""))
        if time.time() - cuando >= AEMET_REINTENTO:
            try:
                datos = _aemet(ruta)
                json.loads(datos.decode("latin-1"))  # un error no sustituye al dato bueno
                tmp = fichero.with_suffix(".tmp")
                tmp.write_bytes(datos)
                tmp.replace(fichero)
                _aemet_fallos.pop(ruta, None)
                for f in DATOS.glob("tiempo_*"):  # municipios y estaciones que ya nadie pide
                    if "inventario" not in f.name and time.time() - f.stat().st_mtime > 86400:
                        f.unlink()
                return 200, datos
            except Exception as e:
                motivo = _sin_claves(str(e))[:200]
                _aemet_fallos[ruta] = (time.time(), motivo)
                log.warning("aemet %s: %s", ruta, motivo)
        if fichero.exists():
            return 200, fichero.read_bytes()
    return 502, ("AEMET: " + motivo).encode()


def _sin_claves(texto: str) -> str:
    for k in (CLAVE_FIRMS, CLAVE_AEMET, CLAVE_EBRO):
        if k:
            texto = texto.replace(k, "***")
    return texto


def _parte_rio(nombre: str) -> int:
    """El número de parte de la capa de ríos, o -1 si es otra fuente."""
    return int(nombre.rsplit("_", 1)[1]) if nombre.startswith("chd_aforos_") else -1


def capa_rios() -> dict:
    """Las cuencas descargadas, en una sola capa; las que fallan o envejecen se nombran."""
    partes, viejas = [], []
    for i, zona in enumerate(rios.ZONAS):
        nombre = f"chd_aforos_{i}"
        if nombre not in FUENTES:  # el Ebro, sin clave
            continue
        fichero = DATOS / nombre
        partes.append(fichero.read_bytes() if fichero.exists() else b"")
        with _cerrojo:
            error = _estado[nombre]["error"]
        if error or (partes[-1] and time.time() - fichero.stat().st_mtime
                     > 3 * FUENTES[nombre][1]):
            viejas.append(zona)
    return rios.capa(partes, viejas)


if CLAVE_EBRO:
    rios.DESCRIPCION["pie"] = (rios.DESCRIPCION["pie"]
                               .replace("Faltan Ebro, ", "El Ebro, sin umbrales. Faltan ")
                               .replace("Red Hidrosur y ACA", "Red Hidrosur, ACA y CHE"))


# id -> (descripción para el catálogo, función que da la capa). Ver README, «Añadir una capa».
CAPAS = {"rios": (rios.DESCRIPCION, capa_rios)}


def descargar(nombre: str) -> None:
    url = FUENTES[nombre][0]
    destino = DATOS / nombre
    tmp = destino.with_suffix(".tmp")
    try:
        if url == "ebro:":
            datos = _ebro()
        else:
            datos = _aemet(url[6:]) if url.startswith("aemet:") else _leer(url)
        if _parte_rio(nombre) >= 0:  # una página de error no sustituye a los datos buenos
            rios.leer(_parte_rio(nombre), datos)
        tmp.write_bytes(datos)
        tmp.replace(destino)  # atómico: nunca se sirve un fichero a medias
        with _cerrojo:
            _estado[nombre] = {"actualizado": int(time.time()), "error": None, "bytes": len(datos)}
        log.info("%s: %d bytes", nombre, len(datos))
    except Exception as e:  # se conserva el último dato bueno
        with _cerrojo:
            _estado[nombre]["error"] = _sin_claves(str(e))[:200]
        log.warning("%s: %s", nombre, _sin_claves(str(e)))


def bucle(nombre: str) -> None:
    intervalo = FUENTES[nombre][1]
    while True:
        descargar(nombre)
        time.sleep(intervalo)


class Manejador(BaseHTTPRequestHandler):
    server_version = AGENTE

    def _json(self, objeto):
        cuerpo, extra = json.dumps(objeto, ensure_ascii=False).encode(), {}
        if "gzip" in self.headers.get("Accept-Encoding", ""):
            cuerpo, extra = gzip.compress(cuerpo, 6), {"Content-Encoding": "gzip"}
        self._enviar(200, cuerpo, "application/json; charset=utf-8", extra)

    def _enviar(self, codigo, cuerpo: bytes, tipo="text/plain; charset=utf-8", extra=None):
        self.send_response(codigo)
        self.send_header("Content-Type", tipo)
        self.send_header("Content-Length", str(len(cuerpo)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(cuerpo)

    def do_GET(self):
        ruta = self.path.split("?", 1)[0]
        if ruta == "/salud":
            return self._enviar(200, b"ok")
        if TOKEN and self.headers.get("Authorization") != f"Bearer {TOKEN}":
            return self._enviar(401, b"no autorizado")
        if ruta == "/v1/fuentes":
            with _cerrojo:
                estado = dict(_estado)
            estado["puntosagua"] = dict(_puntos_agua.estado)
            return self._enviar(200, json.dumps(estado).encode(), "application/json")
        if ruta == "/v1/puntosagua":
            codigo, cuerpo, tipo = _puntos_agua.responder(self.path.partition("?")[2])
            return self._enviar(codigo, cuerpo, tipo)
        if ruta == "/v1/capas":
            return self._json({"capas": [d for d, _ in CAPAS.values()]})
        if ruta.startswith("/v1/capa/"):
            capa = CAPAS.get(ruta.removeprefix("/v1/capa/"))
            if not capa:
                return self._enviar(404, b"no existe")
            datos = capa[1]()
            if not datos["features"]:
                return self._enviar(503, b"sin datos todavia")
            return self._json(datos)
        if ruta.startswith("/v1/aemet/") and not ruta.endswith(AEMET_AVISOS):
            codigo, cuerpo = aemet_a_demanda(ruta.removeprefix("/v1/aemet/"))
            return self._enviar(codigo, cuerpo, "application/json" if codigo == 200
                                else "text/plain; charset=utf-8")
        nombre = ruta.removeprefix("/v1/")
        if nombre == "aemet/" + AEMET_AVISOS:
            nombre = "aemet_avisos_0"
        if nombre in FUENTES:  # lista cerrada: la ruta nunca llega al sistema de ficheros
            fichero = DATOS / nombre
            if not fichero.exists():
                return self._enviar(503, b"sin datos todavia")
            with _cerrojo:
                act = _estado[nombre]["actualizado"]
            return self._enviar(
                200, fichero.read_bytes(), FUENTES[nombre][2],
                {"X-Actualizado": str(act or int(fichero.stat().st_mtime))},
            )
        return self._enviar(404, b"no existe")

    def log_message(self, fmt, *args):
        log.debug(fmt, *args)


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    DATOS.mkdir(parents=True, exist_ok=True)
    for nombre in FUENTES:
        threading.Thread(target=bucle, args=(nombre,), daemon=True).start()
    threading.Thread(target=_puntos_agua.bucle, daemon=True).start()
    log.info("escuchando en :%d (%s)", PUERTO, "con token" if TOKEN else "sin token")
    ThreadingHTTPServer(("0.0.0.0", PUERTO), Manejador).serve_forever()


if __name__ == "__main__":
    main()
