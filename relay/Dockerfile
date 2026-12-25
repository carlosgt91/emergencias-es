FROM python:3.12-slim
RUN useradd --system --uid 10001 relay && mkdir /datos && chown relay /datos
COPY relay.py puntosagua.py rios.py estaciones_rio.txt estaciones_ebro.txt paquete_atak.py /app/
USER relay
EXPOSE 8080
HEALTHCHECK --interval=60s --timeout=5s CMD python -c "import urllib.request;urllib.request.urlopen('http://127.0.0.1:8080/salud',timeout=3)"
CMD ["python", "-u", "/app/relay.py"]
