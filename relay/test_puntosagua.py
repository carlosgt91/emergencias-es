import io
import json
import threading
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from unittest import mock

import pytest

import puntosagua
import relay

OVERPASS = {"elements": [
    {"type": "node", "id": 1, "lat": 38.97, "lon": -0.18,
     "tags": {"emergency": "fire_hydrant", "ref": "H-1", "fire_hydrant:diameter": "100", "source": "x"}},
    {"type": "way", "id": 2, "center": {"lat": 38.96, "lon": -0.17},
     "tags": {"emergency": "fire_water_pond", "water_volume": "500"}},
    {"type": "node", "id": 3, "lat": 28.46, "lon": -16.25, "tags": {"aeroway": "helipad"}},
    {"type": "way", "id": 4, "tags": {"emergency": "water_tank"}},  # sin posición
]}


def test_compactar_y_recorte():
    p = puntosagua.compactar(OVERPASS)
    assert len(p) == 3
    assert p[0][4] == {"emergency": "fire_hydrant", "ref": "H-1", "fire_hydrant:diameter": "100"}
    r = puntosagua.recorte(p, 38.9, -0.3, 39.0, -0.1)
    assert [e["id"] for e in r["elements"]] == [1, 2]
    assert r["elements"][1]["type"] == "way" and r["elements"][1]["lat"] == 38.96
    assert "ODbL" in r["osm3s"]["copyright"]
    assert len(puntosagua.recorte(p * 10, 0, -20, 50, 10, limite=5)["elements"]) == 5


def test_caja():
    assert puntosagua.caja("38.9,-0.3,39.0,-0.1") == (38.9, -0.3, 39.0, -0.1)
    for malo in ("", "1,2,3", "39,0,38,1", "a,b,c,d", "0,0,95,1"):
        assert puntosagua.caja(malo) is None


def test_misma_consulta_que_el_plugin():
    q = puntosagua.consulta(38.95, -0.2, 39.0, -0.15)
    assert "(38.95000,-0.20000,39.00000,-0.15000)" in q
    assert "fire_hydrant" in q and "helipad" in q and "fire_station" in q


def test_precarga_manual(tmp_path):
    (tmp_path / "puntosagua-entrada.json").write_text(json.dumps(OVERPASS))
    pa = puntosagua.PuntosAgua(tmp_path)
    pa.bucle()  # con precarga no descarga y vuelve
    assert pa.estado["elementos"] == 3
    codigo, cuerpo, _ = pa.responder("bbox=38.9,-0.3,39.0,-0.1")
    assert codigo == 200 and len(json.loads(cuerpo)["elements"]) == 2


def test_respuestas_de_error(tmp_path):
    pa = puntosagua.PuntosAgua(tmp_path)
    assert pa.responder("bbox=38.9,-0.3,39.0,-0.1")[0] == 503  # aún sin datos
    assert pa.responder("bbox=malo")[0] == 400
    assert pa.responder("bbox=30,-10,40,0")[0] == 400  # demasiado grande


def _respuesta(datos: bytes):
    r = mock.MagicMock()
    r.__enter__.return_value = io.BytesIO(datos)
    return r


def test_salta_al_siguiente_servidor(tmp_path):
    pa = puntosagua.PuntosAgua(tmp_path)
    ocupado = _respuesta(b"<html>server at capacity</html>")
    bueno = _respuesta(json.dumps(OVERPASS).encode())
    # caja 1: primero ocupado, luego bueno; caja 2: bueno a la primera
    with mock.patch("urllib.request.urlopen", side_effect=[ocupado, bueno, _respuesta(b'{"elements":[]}')]) as u:
        pa.descargar()
    assert u.call_count == 3
    assert pa.estado["elementos"] == 3 and pa.estado["error"] is None
    assert json.loads((tmp_path / "puntosagua.json").read_text())[0][3] == 1
    # y se recupera del disco al reiniciar
    otro = puntosagua.PuntosAgua(tmp_path)
    assert otro.cargar() and otro.estado["elementos"] == 3


def test_ninguno_responde(tmp_path):
    pa = puntosagua.PuntosAgua(tmp_path)
    with mock.patch("urllib.request.urlopen", side_effect=OSError("timeout")):
        with pytest.raises(RuntimeError):
            pa.descargar()
    assert not (tmp_path / "puntosagua.json").exists()


def test_endpoint_en_el_relay(tmp_path, monkeypatch):
    (tmp_path / "puntosagua-entrada.json").write_text(json.dumps(OVERPASS))
    pa = puntosagua.PuntosAgua(tmp_path)
    pa.cargar()
    monkeypatch.setattr(relay, "_puntos_agua", pa)
    srv = ThreadingHTTPServer(("127.0.0.1", 0), relay.Manejador)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{srv.server_port}"
    try:
        with urllib.request.urlopen(base + "/v1/puntosagua?bbox=38.9,-0.3,39.0,-0.1") as r:
            assert r.status == 200 and len(json.loads(r.read())["elements"]) == 2
        with urllib.request.urlopen(base + "/v1/fuentes") as r:
            assert json.loads(r.read())["puntosagua"]["elementos"] == 3
        with pytest.raises(urllib.error.HTTPError):
            urllib.request.urlopen(base + "/v1/puntosagua?bbox=x")
    finally:
        srv.shutdown()
