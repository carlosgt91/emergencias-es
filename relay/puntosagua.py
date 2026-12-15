"""Puntos de agua y helipuertos de toda España (OpenStreetMap), preparados en el relay.

Una vez por semana se piden a Overpass todos los hidrantes, depósitos, balsas,
puntos de aspiración, parques de bomberos, helisuperficies y zonas de aterrizaje
de la península, Baleares y Canarias. El servidor público de Overpass está a
menudo saturado; aquí no importa, porque no es urgente: se reintenta con espera
creciente. Los terminales piden solo su zona (/v1/puntosagua?bbox=s,w,n,e) y
reciben el mismo JSON que daría Overpass, así el plugin lo lee igual.

Precarga sin conexión: un JSON de Overpass dejado en DATOS/puntosagua-entrada.json
se usa en lugar de la descarga (para preparar el relay en la base con buena red).

Datos © colaboradores de OpenStreetMap, ODbL.
"""

import json
import logging
import threading
import time
import urllib.parse
import urllib.request
from pathlib import Path

log = logging.getLogger("relay.puntosagua")

SERVIDORES = [
    "https://overpass-api.de/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
]
# península + Baleares, Canarias (s, w, n, e)
CAJAS = [(35.5, -10.0, 44.0, 5.0), (27.5, -18.5, 29.5, -13.0)]
INTERVALO = 7 * 24 * 3600
ESPERA_INICIAL, ESPERA_MAXIMA = 300, 6 * 3600
MAX_RESPUESTA = 200 * 1024 * 1024
MAX_ELEMENTOS = 20000  # por petición de un terminal
AGENTE = "EmergenciasES-relay/0.1"

# Etiquetas que se conservan (el resto de OSM no hace falta en el terminal)
ETIQUETAS = {
    "emergency", "amenity", "aeroway", "name", "ref", "fire_hydrant:type",
    "fire_hydrant:diameter", "fire_hydrant:pressure", "fire_hydrant:position", "couplings",
    "couplings:type", "couplings:diameters", "water_tank:volume", "water_volume",
    "flow_rate", "access", "operator", "surface", "description", "note", "ele",
}


def consulta(s: float, w: float, n: float, e: float) -> str:
    """Overpass QL: la misma selección que PuntosAgua.consulta() del plugin."""
    b = f"({s:.5f},{w:.5f},{n:.5f},{e:.5f})"
    return (
        "[out:json][timeout:900][maxsize:1073741824];("
        f'nwr["emergency"~"^(fire_hydrant|water_tank|suction_point|fire_water_pond|landing_site)$"]{b};'
        f'nwr["amenity"="fire_station"]{b};'
        f'nwr["aeroway"~"^(helipad|heliport)$"]{b};'
        ");out center tags;"
    )


def compactar(respuesta: dict) -> list:
    """Elementos de Overpass reducidos a [lat, lon, tipo, id, etiquetas útiles]."""
    out = []
    for el in respuesta.get("elements", []):
        lat, lon = el.get("lat"), el.get("lon")
        if lat is None and isinstance(el.get("center"), dict):
            lat, lon = el["center"].get("lat"), el["center"].get("lon")
        tags = el.get("tags") or {}
        if lat is None or lon is None or not tags:
            continue
        out.append([round(lat, 6), round(lon, 6), el.get("type", "node")[:1], el.get("id", 0),
                    {k: v for k, v in tags.items() if k in ETIQUETAS}])
    return out


def recorte(puntos: list, s: float, w: float, n: float, e: float, limite: int = MAX_ELEMENTOS) -> dict:
    """Lo que cae en la caja, con la forma de una respuesta de Overpass."""
    tipos = {"n": "node", "w": "way", "r": "relation"}
    elementos = []
    for lat, lon, t, i, tags in puntos:
        if s <= lat <= n and w <= lon <= e:
            elementos.append({"type": tipos.get(t, "node"), "id": i, "lat": lat, "lon": lon, "tags": tags})
            if len(elementos) >= limite:
                break
    return {"version": 0.6, "generator": AGENTE, "elements": elementos,
            "osm3s": {"copyright": "© colaboradores de OpenStreetMap, ODbL"}}


def caja(texto: str):
    """'s,w,n,e' -> tupla válida, o None."""
    try:
        s, w, n, e = (float(x) for x in texto.split(","))
    except (ValueError, AttributeError):
        return None
    if not (-90 <= s < n <= 90 and -180 <= w < e <= 180):
        return None
    return s, w, n, e


class PuntosAgua:
    """Estado en memoria + fichero en DATOS. Hilo propio para la descarga semanal."""

    def __init__(self, datos: Path):
        self.fichero = datos / "puntosagua.json"
        self.entrada = datos / "puntosagua-entrada.json"
        self.puntos: list = []
        self.estado = {"actualizado": None, "error": None, "elementos": 0}
        self._cerrojo = threading.Lock()

    def cargar(self) -> bool:
        """Del disco (preparado o descargado antes). True si hay datos."""
        try:
            if self.entrada.exists():
                puntos = compactar(json.loads(self.entrada.read_text(encoding="utf-8")))
                origen = self.entrada
            elif self.fichero.exists():
                puntos = json.loads(self.fichero.read_text(encoding="utf-8"))
                origen = self.fichero
            else:
                return False
        except (OSError, ValueError) as e:
            log.warning("no se pudo leer %s", e)
            return False
        with self._cerrojo:
            self.puntos = puntos
            self.estado.update(actualizado=int(origen.stat().st_mtime), elementos=len(puntos))
        log.info("puntos de agua: %d (de %s)", len(puntos), origen.name)
        return True

    def descargar(self) -> None:
        """Todas las cajas, del primer servidor que conteste. Lanza si ninguno."""
        puntos = []
        for c in CAJAS:
            ultimo = None
            for srv in SERVIDORES:
                try:
                    datos = urllib.parse.urlencode({"data": consulta(*c)}).encode()
                    req = urllib.request.Request(srv, data=datos, headers={"User-Agent": AGENTE})
                    with urllib.request.urlopen(req, timeout=1000) as r:
                        cuerpo = r.read(MAX_RESPUESTA + 1)
                    if len(cuerpo) > MAX_RESPUESTA:
                        raise ValueError("respuesta demasiado grande")
                    puntos += compactar(json.loads(cuerpo))  # una página de "ocupado" no es JSON
                    ultimo = None
                    break
                except Exception as e:  # siguiente servidor
                    ultimo = f"{srv.split('/')[2]}: {e}"
            if ultimo:
                raise RuntimeError(ultimo)
        tmp = self.fichero.with_suffix(".tmp")
        tmp.write_text(json.dumps(puntos, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        tmp.replace(self.fichero)
        with self._cerrojo:
            self.puntos = puntos
            self.estado.update(actualizado=int(time.time()), error=None, elementos=len(puntos))
        log.info("puntos de agua descargados: %d", len(puntos))

    def bucle(self) -> None:
        if self.entrada.exists():
            self.cargar()
            return  # precargados a mano: no se descarga
        fresco = self.cargar() and time.time() - self.fichero.stat().st_mtime < INTERVALO
        espera = ESPERA_INICIAL
        while True:
            if fresco:
                time.sleep(INTERVALO - (time.time() - self.fichero.stat().st_mtime))
            try:
                self.descargar()
                fresco, espera = True, ESPERA_INICIAL
            except Exception as e:
                with self._cerrojo:
                    self.estado["error"] = str(e)[:200]
                log.warning("puntos de agua: %s; reintento en %d s", e, espera)
                time.sleep(espera)
                espera = min(espera * 2, ESPERA_MAXIMA)
                fresco = False

    def responder(self, consulta_url: str):
        """(código, cuerpo, tipo) para /v1/puntosagua?bbox=..."""
        q = urllib.parse.parse_qs(consulta_url)
        c = caja((q.get("bbox") or [""])[0])
        if c is None:
            return 400, b"bbox=s,w,n,e", "text/plain; charset=utf-8"
        if c[2] - c[0] > 2 or c[3] - c[1] > 2:
            return 400, b"caja demasiado grande (max. 2 grados)", "text/plain; charset=utf-8"
        with self._cerrojo:
            if not self.puntos:
                return 503, b"sin datos todavia", "text/plain; charset=utf-8"
            cuerpo = json.dumps(recorte(self.puntos, *c), ensure_ascii=False).encode()
        return 200, cuerpo, "application/json"
