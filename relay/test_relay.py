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


def test_formulario_por_post():
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"x")) as u:
        relay._leer(relay.FUENTES["chd_aforos_3"][0])
        relay._leer(relay.FUENTES["chd_aforos_0"][0])
    con, sin = (c.args[0] for c in u.call_args_list)
    assert con.get_method() == "POST" and con.data == b"action=consultar_cauces_topo"
    assert con.full_url.endswith("/obtener_datos.php")
    assert sin.get_method() == "GET"


def test_cookie_fija():
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"x")) as u:
        relay._leer(relay.FUENTES["chd_aforos_4"][0])
    req = u.call_args[0][0]
    assert req.full_url == "https://saih.chminosil.es/index.php?url=/datos/resumen"
    assert req.get_header("Cookie") == "lang=es" and req.get_method() == "GET"


def test_sesion_de_invitado():
    pasos = [falsa_respuesta(b'{"sesionId":"T"}'), falsa_respuesta(b"x")]
    with mock.patch("urllib.request.urlopen", side_effect=pasos) as u:
        assert relay._leer(relay.FUENTES["chd_aforos_10"][0]) == b"x"
    req = u.call_args[0][0]
    assert req.full_url == "https://siraguadiana.com/backend/Visor/resourceByID"
    assert req.get_header("Authjwt") == "T" and req.get_header("Content-type") == "application/json"
    assert req.data == b'{"id":"NR","type":"ficha_redes_control"}'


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
            *(f"chd_aforos_{n}" for n in range(12))} <= ids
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


def test_catalogo_y_capa_de_rios(servidor, tmp_path, monkeypatch):
    import gzip
    import test_rios
    codigo, cuerpo, _ = get(servidor + "/v1/capas")
    assert codigo == 200 and [c["id"] for c in json.loads(cuerpo)["capas"]] == ["rios"]
    assert get(servidor + "/v1/capa/rios")[0] == 503
    assert get(servidor + "/v1/capa/../chd_aforos_0")[0] == 404
    bueno = (test_rios.MUESTRAS / "chs_cauces.json").read_bytes()
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(bueno)):
        relay.descargar("chd_aforos_3")
    # una página de mantenimiento con código 200 no borra lo anterior
    with mock.patch("urllib.request.urlopen", return_value=falsa_respuesta(b"<html>")):
        relay.descargar("chd_aforos_3")
    codigo, cuerpo, _ = get(servidor + "/v1/capa/rios")
    capa = json.loads(cuerpo)
    assert codigo == 200 and len(capa["features"]) == 5
    assert "Segura" in capa["sin_actualizar"] and "Duero" in capa["sin_actualizar"]
    req = urllib.request.Request(servidor + "/v1/capa/rios", headers={"Accept-Encoding": "gzip"})
    with urllib.request.urlopen(req) as r:
        assert json.loads(gzip.decompress(r.read())) == capa


def test_las_capas_tambien_piden_token(servidor, monkeypatch):
    monkeypatch.setattr(relay, "TOKEN", "secreto")
    assert get(servidor + "/v1/capas")[0] == 401
    assert get(servidor + "/v1/capa/rios")[0] == 401


HORARIA = "/v1/aemet/prediccion/especifica/municipio/horaria/46250"


@pytest.fixture
def aemet(monkeypatch):
    monkeypatch.setattr(relay, "CLAVE_AEMET", "SECRETA")
    monkeypatch.setattr(relay, "_aemet_fallos", {})


def test_tiempo_una_sola_peticion_a_aemet(servidor, aemet):
    with mock.patch.object(relay, "_aemet", return_value='[{"n":"València"}]'.encode("latin-1")) as a:
        uno, dos = get(servidor + HORARIA), get(servidor + HORARIA)
    assert uno[0] == dos[0] == 200 and uno[1] == dos[1] and a.call_count == 1


def test_tiempo_solo_rutas_conocidas(servidor, aemet):
    with mock.patch.object(relay, "_aemet") as a:
        for r in ("red/radar/nacional", "prediccion/especifica/municipio/horaria/46250/../x",
                  "prediccion/especifica/municipio/horaria/4625", "../relay.py"):
            assert get(servidor + "/v1/aemet/" + r)[0] == 404
    a.assert_not_called()


def test_tiempo_sin_clave_da_404(servidor, monkeypatch):
    monkeypatch.setattr(relay, "CLAVE_AEMET", "")
    assert get(servidor + HORARIA)[0] == 404


def test_tiempo_si_aemet_falla(servidor, aemet, tmp_path):
    with mock.patch.object(relay, "_aemet", side_effect=ValueError("x api_key=SECRETA")) as a:
        with mock.patch.object(relay, "_sin_claves", lambda t: t.replace("SECRETA", "***")):
            codigo, cuerpo, _ = get(servidor + HORARIA)
            assert codigo == 502 and b"SECRETA" not in cuerpo
            get(servidor + HORARIA)
            assert a.call_count == 1  # no insiste
            viejo = tmp_path / "tiempo_prediccion_especifica_municipio_horaria_46250"
            viejo.write_bytes(b"[1]")
            relay.os.utime(viejo, (0, 0))
            assert get(servidor + HORARIA)[:2] == (200, b"[1]")


def test_avisos_por_la_ruta_de_aemet(servidor, aemet, tmp_path, monkeypatch):
    monkeypatch.setitem(relay.FUENTES, "aemet_avisos_0", ("aemet:x", 900, "application/x-tar"))
    monkeypatch.setitem(relay._estado, "aemet_avisos_0", {"actualizado": 1, "error": None, "bytes": 3})
    (tmp_path / "aemet_avisos_0").write_bytes(b"tar")
    assert get(servidor + "/v1/aemet/" + relay.AEMET_AVISOS)[1] == b"tar"


def test_paquete_para_atak():
    import xml.etree.ElementTree as ET
    import zipfile

    import paquete_atak
    z = zipfile.ZipFile(io.BytesIO(paquete_atak.paquete("http://10.0.0.5:8095/", "a<b&c", True)))
    man = ET.fromstring(z.read("MANIFEST/manifest.xml"))
    assert man.find("Contents/Content").get("zipEntry") in z.namelist()
    e = {x.get("key"): x.text for x in ET.fromstring(z.read("emergencias-es.pref")).iter("entry")}
    assert e == {"emergencias_relay_url": "http://10.0.0.5:8095",
                 "emergencias_relay_token": "a<b&c", "emergencias_activa_firms": "true"}
    for mala in ("10.0.0.5:8095", "http://localhost:8095", "http://x/ruta"):
        with pytest.raises(ValueError):
            paquete_atak.paquete(mala, "", False)
