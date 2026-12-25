"""Genera el paquete de datos que configura el plugin en los móviles de la unidad.

  docker compose exec -T relay python /app/paquete_atak.py http://IP:8095 > Emergencias-ES.zip

Lleva la dirección del relay y su token (no las claves de AEMET ni de FIRMS, que se
quedan en el servidor). Se reparte como cualquier paquete de datos de ATAK.
"""

import io
import os
import sys
import uuid
import zipfile
from urllib.parse import urlsplit
from xml.sax.saxutils import escape, quoteattr


def paquete(url: str, token: str, firms: bool) -> bytes:
    u = urlsplit(url)
    if u.scheme not in ("http", "https") or not u.hostname or u.path.strip("/"):
        raise ValueError("dirección no válida; ejemplo: http://192.168.1.10:8095")
    if u.hostname in ("localhost", "127.0.0.1"):
        raise ValueError("ponga la dirección del servidor que ven los móviles, no localhost")
    ajustes = [("emergencias_relay_url", "String", url.rstrip("/")),
               ("emergencias_relay_token", "String", token)]
    if firms:  # el plugin la trae apagada porque sin clave no funciona
        ajustes.append(("emergencias_activa_firms", "Boolean", "true"))
    entradas = "\n".join(f'    <entry key={quoteattr(k)} class="class java.lang.{t}">{escape(v)}</entry>'
                         for k, t, v in ajustes)
    pref = ("<?xml version='1.0' encoding='UTF-8' standalone='yes'?>\n<preferences>\n"
            '  <preference version="1" name="com.atakmap.app.civ_preferences">\n'
            f"{entradas}\n  </preference>\n</preferences>\n")
    manifiesto = f"""<MissionPackageManifest version="2">
  <Configuration>
    <Parameter name="uid" value="{uuid.uuid4()}"/>
    <Parameter name="name" value="Emergencias ES: servidor de la unidad"/>
    <Parameter name="onReceiveImport" value="true"/>
    <Parameter name="onReceiveDelete" value="true"/>
  </Configuration>
  <Contents>
    <Content ignore="false" zipEntry="emergencias-es.pref"/>
  </Contents>
</MissionPackageManifest>
"""
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("MANIFEST/manifest.xml", manifiesto)
        z.writestr("emergencias-es.pref", pref)
    return b.getvalue()


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    if sys.stdout.isatty():
        sys.exit("Añada al final: > Emergencias-ES.zip")
    try:
        sys.stdout.buffer.write(paquete(sys.argv[1], os.environ.get("RELAY_TOKEN", ""),
                                        bool(os.environ.get("RELAY_CLAVE_FIRMS", "").strip())))
    except ValueError as e:
        sys.exit(str(e))
