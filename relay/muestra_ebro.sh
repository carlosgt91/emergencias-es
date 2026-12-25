#!/bin/sh
# Pide cuatro señales al SAIH Ebro y guarda la respuesta, para comprobar el formato.
# La clave se teclea (no se ve) y no queda en ningún fichero ni en la línea de órdenes.
salida="$HOME/dev/logs/ebro-muestra.json"
printf 'Clave del SAIH Ebro: '; stty -echo; read -r clave; stty echo; echo
printf 'url = "https://www.saihebro.com/datos/apiopendata?senal=A002T17NRIO1,A002T65QRIO1,A011Z17NRIO1,A011Z65QRIO1&inicio=&apikey=%s"\n' "$clave" |
    curl -sS -m 30 -K - -o "$salida" -w 'HTTP %{http_code}, %{size_download} bytes\n'
echo "Guardado en $salida"
