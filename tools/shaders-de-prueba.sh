#!/bin/bash
# Pone Iris y un paquete de shaders en el cliente de pruebas, para ver el mod como lo ve quien juega con shaders. Uso: shaders-de-prueba.sh carpeta-del-juego [paquete]
set -euo pipefail
api=https://api.modrinth.com/v2/project
pack=${2:-makeup-ultra-fast-shaders}
[ -n "$pack" ] || pack=makeup-ultra-fast-shaders
mkdir -p "$1/mods" "$1/shaderpacks" "$1/config"
iris=$(curl -fsSL -A hundimiento-ci "$api/iris/version?loaders=%5B%22neoforge%22%5D&game_versions=%5B%221.21.1%22%5D" | jq -r '.[0] | "\(.version_number) \(.files[0].url)"')
echo "iris -> $iris"
curl -fsSL -A hundimiento-ci -o "$1/mods/iris.jar" "${iris#* }"
shader=$(curl -fsSL -A hundimiento-ci "$api/$pack/version?game_versions=%5B%221.21.1%22%5D" | jq -r '.[0] | "\(.version_number) \(.files[0].url)"')
echo "$pack -> $shader"
curl -fsSL -A hundimiento-ci -o "$1/shaderpacks/pack.zip" "${shader#* }"
printf 'enableShaders=true\nshaderPack=pack.zip\nenableDebugOptions=false\nmaxShadowRenderDistance=6\n' > "$1/config/iris.properties"
