#!/bin/sh
# Pruebas del motor de inundacion, sin Minecraft. Uso: ./check-core.sh [largo del barco de rendimiento]
set -e
cd "$(dirname "$0")"
out=$(mktemp -d)
javac -nowarn -d "$out" src/main/java/com/leorivdia/hundimiento/core/*.java src/test/java/com/leorivdia/hundimiento/core/*.java
java -Dlargo="${1:-500}" -cp "$out" com.leorivdia.hundimiento.core.CoreCheck
java -cp "$out" com.leorivdia.hundimiento.core.Naufragios
[ -z "$ROTURAS" ] || java -cp "$out" com.leorivdia.hundimiento.core.Roturas
rm -rf "$out"
