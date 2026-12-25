"""La capa de ríos del servidor, con las mismas muestras reales que las pruebas del plugin.

capa_rios.json es la salida esperada: CapaTest.java comprueba con ella que el plugin ve lo
mismo con servidor que sin él. Si cambia el traductor a propósito:
  python test_rios.py   (la vuelve a escribir) y luego pasar las pruebas del plugin.
"""

import json
import re
from pathlib import Path

import pytest

import rios

PLUGIN = Path(__file__).parent.parent / "plugins/EmergenciasES/app/src"
MUESTRAS = PLUGIN / "test/resources"
ESPERADA = MUESTRAS / "capa_rios.json"
FICHEROS = ["chd_aforos.json", "chc_nivel.html", "chc_caudal.html", "chs_cauces.json",
            "chms_resumen.html", "hidrosur_rios.html", "chg_aforos.html", None, None, None,
            "chgn_niveles.json", "aca_rios.json"]

pytestmark = pytest.mark.skipif(not MUESTRAS.is_dir(), reason="solo con el repo entero")


def partes():
    return [(MUESTRAS / f).read_bytes() if f else b"" for f in FICHEROS]


def generar():
    return json.dumps(rios.capa(partes()), ensure_ascii=False, indent=1) + "\n"


def de(capa, id_):
    return next(f for f in capa["features"] if f["id"] == id_)["properties"]


def test_igual_que_el_plugin():
    assert generar() == ESPERADA.read_text("utf-8")


def test_tablas_iguales_que_las_del_plugin():
    java = (PLUGIN / "main/java/com/carlosgt/atak/emergencias/datos/EstacionesRio.java"
            ).read_text("utf-8")
    filas = [";".join(c) for t in rios.DONDE.values() for c in t.values()]
    filas += [";".join(c) for c in rios.EBRO]
    assert len(filas) > 600 and len(re.findall(r'\+ ".*\\n"', java)) == len(filas)
    assert not [f for f in filas if f.replace('"', '\\"') not in java]


def test_umbrales_y_huecos():
    c = rios.capa(partes())
    assert c["sin_actualizar"] == ["Guadalquivir (Córdoba)", "Guadalquivir (Granada)",
                                   "Guadalquivir (Jaén)"]
    negro = de(c, "chc-1397")
    assert negro["titulo"] == "Negro en Paladeperre · nivel amarillo" and negro["nivel"] == 1
    assert "\nMedido: {hora}{antigua}\n" in negro["detalle"]
    assert de(c, "chc-1394")["nivel"] is None
    assert de(c, "chs-01A01A1")["hora"] is None and de(c, "chs-01A01A1")["nivel"] == 0


@pytest.mark.parametrize("parte", range(13))
@pytest.mark.parametrize("malo", [b"", b"<html>mantenimiento</html>", b"{}", b"[]", b"[1]", b"null"])
def test_una_pagina_de_error_no_son_datos(parte, malo):
    with pytest.raises(ValueError):
        rios.leer(parte, malo)


def test_ebro():
    # formato comprobado con una respuesta real el 2026-12-22
    d = [{"senal": "A002T17NRIO1", "valor": 1.234, "fecha": "2026-12-22 10:15:00"},
         {"senal": "A002T65QRIO1", "valor": "250,5", "fecha": "2026-12-22 10:15:00"}]
    (f,) = rios.ebro(json.dumps(d))
    p = f["properties"]
    assert f["id"] == "che-A002" and p["hora"] and p["nivel"] is None
    assert "Nivel: 1,23 m" in p["detalle"] and "Caudal: 250,5 m³/s" in p["detalle"]
    for malo in (b"", b"{}", b"[]", b"[1]", b"null"):
        with pytest.raises(ValueError):
            rios.leer(12, malo)


def test_sin_hora_no_se_da_por_normal():
    f = rios.ficha("x", 40, -3, "Sitio", 1, rios.NAN, [2, 3, 4], None, "", "la X", "X")
    assert f["properties"]["nivel"] is None
    f = rios.ficha("x", 40, -3, "Sitio", 3.5, rios.NAN, [2, 3, 4], None, "", "la X", "X")
    assert f["properties"]["nivel"] == 2 and "sin hora ⚠ lectura antigua" in f["properties"]["detalle"]


if __name__ == "__main__":
    ESPERADA.write_text(generar(), "utf-8")
