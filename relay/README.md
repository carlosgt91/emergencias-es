# Relay de Emergencias ES (opcional)

Contenedor ligero que descarga cada fuente **una sola vez para toda la unidad** y la
sirve a los terminales de la red local. Ahorra enlace (por ejemplo, satélite) y
permite usar una única clave de AEMET y de NASA FIRMS. El plugin funciona igual sin él.

## Puesta en marcha

```bash
cd relay
docker compose up -d --build       # puerto 8080
curl localhost:8080/v1/fuentes     # estado de cada fuente
```

Después, en ATAK: *Configuración → Preferencias de herramientas → Emergencias ES →
Dirección del relay*.

## Configuración (variables de entorno)

| Variable | Uso |
| :--- | :--- |
| `RELAY_TOKEN` | Exige `Authorization: Bearer <token>` en `/v1/*`. **Vacía, el relay queda abierto a la red donde se publique.** |
| `RELAY_CLAVE_AEMET` | Clave de AEMET OpenData para toda la unidad |
| `RELAY_CLAVE_FIRMS` | Clave de NASA FIRMS para toda la unidad |

El relay sirve HTTP sin cifrar: úselo solo en una red local de confianza o detrás de
un proxy con TLS.

## Rutas

| Ruta | Respuesta |
| :--- | :--- |
| `GET /salud` | `ok` |
| `GET /v1/fuentes` | Estado de cada fuente (JSON) |
| `GET /v1/<fuente>_<n>` | Último dato descargado, tal como lo dio el origen |
| `GET /v1/puntosagua?bbox=s,w,n,e` | Puntos de agua y helipuertos de la zona |

## Pruebas

```bash
docker run --rm -v "$PWD":/app:ro -w /app python:3.12-slim \
  sh -c "pip install -q pytest && python -m pytest -q -p no:cacheprovider"
```
