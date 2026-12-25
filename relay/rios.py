"""Ríos: traduce lo que publica cada confederación a una sola capa (GeoJSON).

Es la misma lectura que hace el plugin sin servidor (datos/Rios.java, datos/Chd.java):
test_rios.py y CapaTest.java comprueban que ambas dan lo mismo con las mismas muestras.
Aquí, una cuenca nueva o un cambio en una web no obliga a firmar otra vez el plugin.

El texto de la ficha lleva dos huecos que rellena el plugin, para que un dato guardado
no parezca reciente al verlo sin conexión: {hora} y {antigua}.
"""

import html as _html
import json
import math
import re
import unicodedata
from datetime import datetime, timezone
from decimal import ROUND_HALF_UP, Decimal
from pathlib import Path
from zoneinfo import ZoneInfo

NAN = float("nan")
MADRID = ZoneInfo("Europe/Madrid")
NIVELES = ["normal", "amarillo", "naranja", "rojo"]
CADUCA_MIN = 360  # una lectura más vieja ya no dice cómo está el río

# En el orden de las partes chd_aforos_0..11 de relay.py (Rios.URLS en el plugin).
ZONAS = ["Duero", "Cantábrico", "caudales del Cantábrico", "Segura", "Miño-Sil",
         "Hidrosur (Andalucía)", "Guadalquivir (Sevilla)", "Guadalquivir (Córdoba)",
         "Guadalquivir (Granada)", "Guadalquivir (Jaén)", "Guadiana", "Cataluña",
         "Ebro"]  # solo en el servidor: pide clave (RELAY_CLAVE_SAIH_EBRO)
CAUDALES_CHC = 2


def _tablas() -> dict:
    """Dónde está cada estación: las tablas de datos/EstacionesRio.java."""
    t, actual = {}, None
    for linea in (Path(__file__).parent / "estaciones_rio.txt").read_text("utf-8").splitlines():
        if linea.startswith("["):
            actual = t.setdefault(linea.strip("[]"), {})
        elif linea:
            c = linea.split(";")
            actual[c[0]] = c
    return t


DONDE = _tablas()


# El Ebro no está en el plugin: su API pide clave. Coordenadas del MITECO (capas SAIH).
# estación;sitio;lat;lon;señal de nivel;señal de caudal
EBRO = [linea.split(";") for linea in
        (Path(__file__).parent / "estaciones_ebro.txt").read_text("utf-8").splitlines()]
SENALES_EBRO = [s for e in EBRO for s in e[4:6] if s]


# ------------------------------------------------------------------ utilidades

def num(s) -> float:
    """Un número con coma o punto decimal; NaN para «n/d», «-», vacío o nulo."""
    s = str(s).strip().replace(",", ".")
    return float(s) if re.fullmatch(r"[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?", s) else NAN


def coma(v: float, dec: int) -> str:
    return str(Decimal(repr(v)).quantize(Decimal(1).scaleb(-dec), ROUND_HALF_UP)).replace(".", ",")


def metros(v: float) -> str:
    return "n/d" if math.isnan(v) else coma(v, 2) + " m"


def hora(s: str, formato: str, zona=MADRID):
    """Milisegundos desde 1970, o None."""
    try:
        return int(datetime.strptime(s.strip(), formato).replace(tzinfo=zona).timestamp() * 1000)
    except ValueError:
        return None


def limpio(h: str) -> str:
    s = re.sub(r"<[^>]+>", " ", h)
    return unicodedata.normalize("NFC", re.sub(r"\s+", " ", _html.unescape(s)).strip())


def celdas(fila: str) -> list:
    return [limpio(c) for c in re.findall(r"<td[^>]*>(.*?)</td>", fila, re.S)]


def utm(huso: int, x: float, y: float):
    """ETRS89/UTM norte a latitud y longitud (serie de Krüger, como datos/Utm.java)."""
    f = 1 / 298.257223563
    n = f / (2 - f)
    k = 0.9996 * 6378137.0 / (1 + n) * (1 + n**2 / 4 + n**4 / 64)
    beta = (n / 2 - 2 * n**2 / 3 + 37 * n**3 / 96, n**2 / 48 + n**3 / 15, 17 * n**3 / 480)
    delta = (2 * n - 2 * n**2 / 3 - 2 * n**3, 7 * n**2 / 3 - 8 * n**3 / 5, 56 * n**3 / 15)
    xi, eta = y / k, (x - 500000) / k
    xp, ep = xi, eta
    for j, b in enumerate(beta, 1):
        xp -= b * math.sin(2 * j * xi) * math.cosh(2 * j * eta)
        ep -= b * math.cos(2 * j * xi) * math.sinh(2 * j * eta)
    chi = math.asin(math.sin(xp) / math.cosh(ep))
    fi = chi + sum(d * math.sin(2 * j * chi) for j, d in enumerate(delta, 1))
    return math.degrees(fi), (huso - 1) * 6 - 177 + math.degrees(
        math.atan2(math.sinh(ep), math.cos(xp)))


# ----------------------------------------------------------------------- ficha

def nivel_de(h: float, umbral) -> int:
    """0-3, o -1 si falta el nivel o no hay ningún umbral con que compararlo."""
    if math.isnan(h) or all(math.isnan(u) for u in umbral):
        return -1
    return max([i + 1 for i, u in enumerate(umbral) if not math.isnan(u) and h >= u], default=0)


def estacion(id_, lat, lon, sitio, nivel, t, cuerpo, municipio, organismo, medido=None):
    """
    nivel: -1 si no se sabe. Sin hora de lectura no se da por buena una estación normal;
    una con el umbral superado conserva su color: puede habérsela llevado la crecida.
    medido: texto fijo de quien no publica la hora (no cuenta como lectura antigua).
    """
    if medido is None:
        medido = "{hora}{antigua}" if t else "sin hora ⚠ lectura antigua"
        if not t and nivel == 0:
            nivel = -1
    return {
        "type": "Feature", "id": id_,
        "geometry": {"type": "Point", "coordinates": [round(lon, 6), round(lat, 6)]},
        "properties": {
            "titulo": sitio + (f" · nivel {NIVELES[nivel]}" if nivel > 0 else ""),
            "nivel": None if nivel < 0 else nivel,
            "hora": t,
            "detalle": cuerpo + (f"\nMunicipio: {municipio}" if municipio else "")
            + f"\nMedido: {medido}\nDato provisional, sin validar. Fuente: {organismo}.",
        },
    }


def ficha(id_, lat, lon, sitio, h, q, umbral, t, municipio, corto, organismo,
          desborda=NAN, medido=None, extra=""):
    nivel = nivel_de(h, umbral)
    b = "Nivel: " + ("sin dato" if math.isnan(h) else coma(h, 2) + " m")
    if nivel > 0:
        b += f" (supera el umbral {NIVELES[nivel]})"
    b += extra + "\nCaudal: " + ("sin dato" if math.isnan(q) else coma(q, 1) + " m³/s")
    if all(math.isnan(u) for u in umbral):
        b += f"\nUmbrales: {corto} no los publica para esta estación"
    else:
        b += "\nUmbrales: " + ", ".join(f"{n} {metros(u)}" for n, u in zip(NIVELES[1:], umbral))
    if not math.isnan(desborda):
        b += f"\nDesborda a {metros(desborda)}"
    return estacion(id_, lat, lon, sitio, nivel, t, b, municipio, organismo, medido)


# --------------------------------------------------------------------- cuencas

def duero(s: str) -> list:
    out = []
    for i, e in enumerate(json.loads(s)):
        x, y, huso = (num(e.get(k)) for k in ("utm_x", "utm_y", "utm_huso"))
        if math.isnan(x) or math.isnan(y) or not 28 <= huso <= 31:
            continue
        municipio = e.get("municipio") or ""
        if ", " in municipio:  # «Royo, El» -> «El Royo»
            nombre, articulo = municipio.rsplit(", ", 1)
            municipio = f"{articulo} {nombre}"
        out.append(ficha(
            f"chd-{e.get('codigo', i)}", *utm(int(huso), x, y),
            e.get("punto_control", "Estación"), num(e.get("h_m")), num(e.get("q_m3s")),
            [num(e.get(f"umbral_h_{c}_m")) for c in NIVELES[1:]],
            hora(str(e.get("actualizacion"))[:19], "%Y-%m-%d %H:%M:%S", timezone.utc),
            f"{municipio} ({e.get('provincia') or ''})",
            "la CHD", "Confederación Hidrográfica del Duero (CHD)"))
    return out


def _filas_chc(s: str) -> list:
    filas = (celdas(f) for f in re.findall(
        r'<tr[^>]*data-codigo="[^"]+"[^>]*>(.*?)</tr>', s, re.S))
    return [c for c in filas if len(c) >= 10]


def cantabrico(niveles: str, caudales: str) -> list:
    q = {c[1]: num(c[4]) for c in _filas_chc(caudales)}
    out = []
    for c in _filas_chc(niveles):
        d = DONDE["cantabrico"].get(c[1])
        if d:
            out.append(ficha(
                f"chc-{c[1]}", num(d[3]), num(d[4]), f"{c[2]} en {c[3]}", num(c[4]),
                q.get(c[1], NAN), [num(u) for u in c[6:9]], hora(c[9], "%H:%M | %d-%m-%Y"),
                f"{d[1]} ({d[2]})", "la CHC", "Confederación Hidrográfica del Cantábrico (CHC)"))
    return out


def segura(s: str) -> list:
    out = []
    for e in json.loads(s):
        d = DONDE["segura"].get(str(e.get("CodPuntoMedicion")))
        if d:
            out.append(ficha(
                f"chs-{d[0]}", num(d[4]), num(d[5]), d[1], num(e.get("UltimoDatoNivel")),
                num(e.get("UltimoDatoCaudal")), [num(u) for u in d[6:9]], None,
                f"{d[2]} ({d[3]})" if d[2] else "", "la CHS",
                "Confederación Hidrográfica del Segura (CHS), CC BY-SA 4.0",
                desborda=num(d[9]), medido="la CHS no publica la hora de la lectura"))
    return out


def mino_sil(s: str) -> list:
    out = {}
    for fila in re.findall(r"<tr[^>]*>(.*?)</tr>", s, re.S):
        c = celdas(fila)
        if len(c) < 7 or " - " not in c[1]:
            continue
        codigo, sitio = c[1].split(" - ", 1)
        d = DONDE["mino_sil"].get(codigo.strip())
        if not d:
            continue
        f = ficha(f"chms-{d[0]}", num(d[3]), num(d[4]), sitio, num(c[5]), NAN,
                  [num(c[4]), num(c[3]), num(c[2])], hora(c[6], "%d/%m/%Y %H:%M"),
                  f"{d[1]} ({d[2]})", "la CHMS",
                  "Confederación Hidrográfica del Miño-Sil (CHMS)")
        # dos sensores en el mismo sitio: el peor
        otro = out.get(f["id"])
        n = f["properties"]["nivel"]
        if not otro or (n is not None and n > (-1 if otro["properties"]["nivel"] is None
                                               else otro["properties"]["nivel"])):
            out[f["id"]] = f
    return list(out.values())


def _hora_pagina(s: str, patron: str, formato: str):
    m = re.search(patron, s)
    return hora(m[1], formato) if m else None


def hidrosur(s: str) -> list:
    t = _hora_pagina(s, r"Datos actualizados a:\s*(?:<[^>]+>\s*)*(\d\d-\d\d-\d{4} \d\d:\d\d)",
                     "%d-%m-%Y %H:%M")
    out = []
    for fila in re.findall(r"<tr[^>]*>(.*?)</tr>", s, re.S):
        g = re.search(r"real/grafica/(\w+)", fila)
        d = DONDE["hidrosur"].get(g[1]) if g else None
        c = celdas(fila) if d else []
        if len(c) < 4:
            continue
        q = num(c[3])
        out.append(ficha(
            f"hs-{d[0]}", num(d[3]), num(d[4]), re.sub(r"\s*\([A-Z]{2}\)$", "", c[1]),
            num(c[2]), NAN if q < 0 else q,  # -1 es «sin dato»
            [num(u) for u in d[5:8]], t, f"{d[1]} ({d[2]})",
            "la Red Hidrosur", "Red Hidrosur, Junta de Andalucía"))
    return out


_COLORES = {c: n for n, cs in enumerate((
    ("white", "#ffffff", "#fff", "transparent"), ("yellow", "#ffff00", "#ff0"),
    ("orange", "darkorange", "#ffa500", "#ff9900", "#ff8c00"),
    ("red", "#ff0000", "#f00"))) for c in cs}


def _aviso_chg(fila: str) -> int:
    """0-3 según el color de la última celda; -1 si es gris o un color desconocido."""
    c = re.findall(r"background-color:\s*([#\w]+)", fila[max(0, fila.rfind("<td")):], re.I)
    return _COLORES.get(c[-1].lower() if c else "white", -1)


def guadalquivir(s: str) -> list:
    t = _hora_pagina(s, r"Actualizados:\s*(?:<[^>]+>\s*)*(\d\d?/\d\d?/\d{4} \d\d?:\d\d)",
                     "%d/%m/%Y %H:%M")
    out = []
    for m in re.finditer(r"<caption[^>]*>\s*([A-Z]\d\d) .*?</table>", s, re.S):
        d = DONDE["guadalquivir"].get(m[1])
        if not d:
            continue
        h = q = ""
        nivel = -1
        for fila in re.findall(r"<tr[^>]*>(.*?)</tr>", m[0], re.S):
            c = celdas(fila)
            if len(c) < 3 or not re.match(r"-?\d", c[2]):
                continue
            if c[0] == "Nivel" and not h:
                h = c[2].replace("m.l.a", "m").replace("m.s.n.m", "m sobre el nivel del mar")
            elif c[0] == "Caudal" and not q:
                q = c[2]
            else:
                continue
            nivel = max(nivel, _aviso_chg(fila))
        aviso = ("ninguno", "amarillo, seguimiento", "naranja, vigilancia",
                 "rojo, desbordamiento", "no se sabe")[nivel]
        out.append(estacion(
            f"chg-{d[0]}", num(d[4]), num(d[5]), d[1], nivel, t,
            f"Nivel: {h or 'sin dato'}\nCaudal: {q or 'sin dato'}\nAviso de la CHG: {aviso}",
            f"{d[2]} ({d[3]})", "Confederación Hidrográfica del Guadalquivir (CHG)",
            "{hora} (hora de la página){antigua}" if t else None))
    return out


def guadiana(s: str) -> list:
    out = []
    for e in json.loads(s)["ult_res"]["valores"]:
        d = DONDE["guadiana"].get(str(e.get("cod_estacion")))
        if d:
            out.append(ficha(
                f"chgn-{d[0]}", num(d[3]), num(d[4]), e.get("nombre", "Estación"),
                num(e.get("NR1")), num(e.get("QR1")), [num(e.get(f"ah{i}")) for i in (1, 2, 3)],
                hora(str(e.get("timestamp"))[:19], "%Y-%m-%d %H:%M:%S", timezone.utc),
                f"{d[1]} ({d[2]})", "la CHGn", "Confederación Hidrográfica del Guadiana (CHGn)"))
    return out


def cataluna(s: str) -> list:
    def capa(alias):
        i = s.find(f'"alias":"{alias}"')
        fin = s.find('"alias":', i + 8)
        return "" if i < 0 else s[i:fin if fin >= 0 else len(s)]

    def serie(texto, id_):
        i = texto.find(f'"{id_}":[[')
        if i < 0:
            return []
        fin = texto.find("]]", i)
        out = []
        for cuando, valor in re.findall(r'\["([^"]+)","([^"]+)"\]',
                                        texto[i:fin + 1 if fin >= 0 else len(texto)]):
            t, v = hora_zona(cuando), num(valor)
            if t is not None and not math.isnan(v):
                out.append((t, v))
        return out

    def hora_zona(x):
        try:
            return int(datetime.strptime(x, "%m/%d/%Y %H:%M:%S %z").timestamp() * 1000)
        except ValueError:
            return None

    def cambio(h, horas):
        t, v = h[-1]
        antes = min(h, key=lambda x: abs(t - horas * 3600_000 - x[0]))
        if abs(t - horas * 3600_000 - antes[0]) > 20 * 60_000:
            return f"sin dato en {horas} h"
        d = (v - antes[1]) / 100
        return ("+" if d >= 0.005 else "") + coma(0.0 if abs(d) < 0.005 else d, 2) + f" m en {horas} h"

    niveles, caudales = capa("aca.sensor.river_level"), capa("aca.sensor.river_flow")
    out = []
    for d in DONDE["cataluna"].values():
        h, q = serie(niveles, d[0]), serie(caudales, d[0])
        if not h and not q:
            continue
        out.append(ficha(
            f"aca-{d[0]}", num(d[4]), num(d[5]), d[1], h[-1][1] / 100 if h else NAN,
            q[-1][1] if q else NAN, [NAN] * 3, (h or q)[-1][0], f"{d[2]} ({d[3]})",
            "la ACA", "Agència Catalana de l'Aigua (ACA)",
            extra=f"\nCambio del nivel: {cambio(h, 1)}, {cambio(h, 12)}" if h else ""))
    return out


def ebro(s: str) -> list:
    """La lista de señales de la API abierta del SAIH Ebro (varias tandas unidas)."""
    v = {x.get("senal"): x for x in json.loads(s)}
    out = []
    for cod, sitio, lat, lon, sn, sq in EBRO:
        n, q = v.get(sn, {}), v.get(sq, {})
        if not n and not q:
            continue
        cuando = str((n or q).get("fecha", "")).replace("T", " ")[:19]
        t = next((x for x in (hora(cuando, f) for f in (
            "%Y-%m-%d %H:%M:%S", "%Y-%m-%d %H:%M", "%d/%m/%Y %H:%M:%S", "%d/%m/%Y %H:%M"))
            if x), None)
        out.append(ficha(f"che-{cod}", num(lat), num(lon), sitio, num(n.get("valor")),
                         num(q.get("valor")), [NAN] * 3, t, "", "la CHE",
                         "Confederación Hidrográfica del Ebro (CHE), SAIH Ebro"))
    return out


# ------------------------------------------------------------------------ capa

_LECTORES = {0: duero, 3: segura, 4: mino_sil, 5: hidrosur, 6: guadalquivir, 7: guadalquivir,
             8: guadalquivir, 9: guadalquivir, 10: guadiana, 11: cataluna, 12: ebro}


def _texto(parte: int, datos: bytes) -> str:
    return datos.decode("iso-8859-1" if parte == 4 else "utf-8", "replace")


def leer(parte: int, datos: bytes, caudales: bytes = b"") -> list:
    """Estaciones de una parte; lanza ValueError si lo descargado no son datos."""
    s = _texto(parte, datos)
    try:
        if parte == CAUDALES_CHC:
            if not _filas_chc(s):
                raise ValueError("respuesta sin estaciones")
            return []
        out = cantabrico(s, _texto(2, caudales)) if parte == 1 else _LECTORES[parte](s)
    except (KeyError, TypeError, AttributeError, IndexError) as e:
        raise ValueError(f"formato inesperado: {type(e).__name__}") from e
    if not out:
        raise ValueError("respuesta sin estaciones")
    return out


def capa(partes: list, sin_actualizar=()) -> dict:
    """La capa entera. Una cuenca ilegible no tapa las demás: se nombra y ya está."""
    estaciones, faltan = [], set(sin_actualizar)
    for i, datos in enumerate(partes):
        try:
            estaciones += leer(i, datos, partes[CAUDALES_CHC] if len(partes) > 2 else b"")
        except ValueError:
            faltan.add(ZONAS[i])
    return {"type": "FeatureCollection", "caduca_min": CADUCA_MIN,
            "sin_actualizar": [z for z in ZONAS if z in faltan], "features": estaciones}


DESCRIPCION = {
    "id": "rios", "titulo": "Nivel de los ríos", "minutos": 15, "filtro": "nivel",
    # la capa del plugin que esta reemplaza: no sale dos veces en la lista
    "sustituye": "chd_aforos",
    "leyenda": [["#2E9E4F", "normal"], ["#FFD700", "amarillo"], ["#FF8C00", "naranja"],
                ["#FF2020", "rojo"], ["#9E9E9E", "sin dato o sin umbral"]],
    "pie": "Solo las cuencas del Duero, Cantábrico, Segura, Miño-Sil, Guadalquivir, Guadiana, "
           "las andaluzas de Hidrosur y las internas de Cataluña (sin umbrales: en gris). "
           "Faltan Ebro, Júcar, Tajo y Baleares. Datos provisionales. "
           "Fuente: CHD, CHC, CHS, CHMS, CHG, CHGn, Red Hidrosur y ACA.",
}
