import io
import json
import threading
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from unittest import mock

import pytest

import relay


@pytest.fixture
def servidor(tmp_path, monkeypatch):
    monkeypatch.setattr(relay, "DATOS", tmp_path)
    srv = ThreadingHTTPServer(("127.0.0.1", 0), relay.Manejador)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{srv.server_port}"
    srv.shutdown()


def get(url, token=None):
    req = urllib.request.Request(url, headers={"Authorization": f"Bearer {token}"} if token else {})
    try:
        with urllib.request.urlopen(req) as r:
            return r.status, r.read(), r.headers
    except urllib.error.HTTPError as e:
        return e.code, e.read(), e.headers


def falsa_respuesta(datos: bytes):
    r = mock.MagicMock()
    r.__enter__.return_value = io.BytesIO(datos)
    return r


def test_salud(servidor):
    assert get(servidor + "/salud")[0] == 200


def test_sin_datos_da_503(servidor):
    assert get(servidor + "/v1/copernicus_0")[0] == 503


def test_descarga_y_sirve(servidor):
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"<feed/>")):
        relay.descargar("copernicus_0")
    codigo, cuerpo, cab = get(servidor + "/v1/copernicus_0")
    assert codigo == 200 and cuerpo == b"<feed/>"
    assert cab["Content-Type"] == "application/json"
    assert int(cab["X-Actualizado"]) > 0


def test_fallo_conserva_ultimo_dato(servidor):
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"bueno")):
        relay.descargar("ign_sismos_0")
    with mock.patch("urllib.request.urlopen", side_effect=OSError("sin enlace")):
        relay.descargar("ign_sismos_0")
    assert get(servidor + "/v1/ign_sismos_0")[1] == b"bueno"
    estado = json.loads(get(servidor + "/v1/fuentes")[1])
    assert estado["ign_sismos_0"]["error"] == "sin enlace"


def test_respuesta_demasiado_grande(servidor, monkeypatch):
    monkeypatch.setattr(relay, "MAX_BYTES", 4)
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"12345")):
        relay.descargar("copernicus_0")
    assert get(servidor + "/v1/copernicus_0")[0] == 503


def test_ruta_fuera_de_lista(servidor):
    assert get(servidor + "/v1/../../etc/passwd")[0] == 404


def test_token(servidor, monkeypatch):
    monkeypatch.setattr(relay, "TOKEN", "secreto")
    assert get(servidor + "/v1/fuentes")[0] == 401
    assert get(servidor + "/v1/fuentes", "secreto")[0] == 200
    assert get(servidor + "/salud")[0] == 200


def test_mismos_ids_que_el_plugin():
    ids = set(relay.FUENTES)
    assert {"effis_focos_0", "effis_focos_1", "effis_perimetros_0", "effis_perimetros_1",
            "ign_sismos_0", "copernicus_0", "dgt_0", "dgt_1", "dgt_2",
            "chd_aforos_0"} <= ids
    assert not any(i.startswith(("firms_", "aemet_")) for i in ids)  # sin claves


def test_con_claves(monkeypatch):
    monkeypatch.setattr(relay, "CLAVE_FIRMS", "K1")
    monkeypatch.setattr(relay, "CLAVE_AEMET", "K2")
    f = relay.construir_fuentes()
    assert [f"firms_{n}" for n in range(6)] == sorted(i for i in f if i.startswith("firms_"))
    # mismo orden que Fuente.urls(): sensor por fuera, caja por dentro
    assert "/VIIRS_NOAA20_NRT/-10,35.5,5,44/1" in f["firms_0"][0]
    assert "/VIIRS_NOAA20_NRT/-18.5,27.5,-13,29.5/1" in f["firms_1"][0]
    assert f["aemet_avisos_0"][0] == "aemet:avisos_cap/ultimoelaborado/area/esp"


def test_aemet_en_dos_pasos_y_sin_clave_en_errores(monkeypatch, tmp_path):
    monkeypatch.setattr(relay, "DATOS", tmp_path)
    monkeypatch.setattr(relay, "CLAVE_AEMET", "SECRETA")
    monkeypatch.setitem(relay.FUENTES, "aemet_avisos_0", ("aemet:ruta", 900, "application/x-tar"))
    monkeypatch.setitem(relay._estado, "aemet_avisos_0", {"actualizado": None, "error": None, "bytes": 0})
    pasos = [falsa_respuesta(b'{"estado":200,"datos":"https://x/datos"}'), falsa_respuesta(b"TAR")]
    with mock.patch("urllib.request.urlopen", side_effect=pasos) as u:
        relay.descargar("aemet_avisos_0")
    assert (tmp_path / "aemet_avisos_0").read_bytes() == b"TAR"
    assert "api_key=SECRETA" in u.call_args_list[0][0][0].full_url
    with mock.patch("urllib.request.urlopen", side_effect=OSError("fallo en ...api_key=SECRETA")):
        relay.descargar("aemet_avisos_0")
    assert "SECRETA" not in relay._estado["aemet_avisos_0"]["error"]
