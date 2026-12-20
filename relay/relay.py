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

Claves opcionales (variables de entorno): RELAY_CLAVE_FIRMS y RELAY_CLAVE_AEMET. Sin
ellas, esas fuentes no se sirven y el plugin las pide directamente con la suya.
"""

import json
import logging
import os
import threading
import time
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import puntosagua

DATOS = Path(os.environ.get("RELAY_DATOS", "/datos"))
PUERTO = int(os.environ.get("RELAY_PUERTO", "8080"))
TOKEN = os.environ.get("RELAY_TOKEN", "")  # vacío = sin autenticación (solo LAN de confianza)
MAX_BYTES = 50 * 1024 * 1024
AGENTE = "EmergenciasES-relay/0.1"

CLAVE_FIRMS = os.environ.get("RELAY_CLAVE_FIRMS", "").strip()
CLAVE_AEMET = os.environ.get("RELAY_CLAVE_AEMET", "").strip()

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
    f["ign_sismos_0"] = ("https://www.ign.es/ign/RssTools/sismologia.xml", 10 * 60, "application/rss+xml")
    # ~4 MB de DATEX II; el plugin lo filtra al leerlo (datos/Dgt.java)
    f["dgt_0"] = ("https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v37.xml",
                  10 * 60, "application/xml")
    f["chd_aforos_0"] = ("https://datos.chduero.es/dataset/3bc3143d-bd3a-4344-870a-2a9f0b3494db/"
                         "resource/ae2e72f4-9bb7-4933-b10b-71fdd71ec4b4/download/estado_aforos.json",
                         10 * 60, "application/json")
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


def _leer(url: str, timeout: int = 60) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": AGENTE})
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


def _sin_claves(texto: str) -> str:
    for k in (CLAVE_FIRMS, CLAVE_AEMET):
        if k:
            texto = texto.replace(k, "***")
    return texto


def descargar(nombre: str) -> None:
    url = FUENTES[nombre][0]
    destino = DATOS / nombre
    tmp = destino.with_suffix(".tmp")
    try:
        datos = _aemet(url[6:]) if url.startswith("aemet:") else _leer(url)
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
        nombre = ruta.removeprefix("/v1/")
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
