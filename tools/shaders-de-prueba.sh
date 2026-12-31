#!/bin/bash
# Pone Iris y un paquete de shaders en el cliente de pruebas, para ver el mod como lo ve quien juega con shaders. Uso: shaders-de-prueba.sh carpeta-del-juego [paquete]
set -euo pipefail
api=https://api.modrinth.com/v2/project
pack=${2:-makeup-ultra-fast-shaders}
[ -n "$pack" ] || pack=makeup-ultra-fast-shaders
mkdir -p "$1/mods" "$1/shaderpacks" "$1/config"
iris=$(curl -fsSL --retry 5 --retry-all-errors -A hundimiento-ci "$api/iris/version?loaders=%5B%22neoforge%22%5D&game_versions=%5B%221.21.1%22%5D" | jq -r '.[0] | "\(.version_number) \(.files[0].url)"')
echo "iris -> $iris"
curl -fsSL --retry 5 --retry-all-errors -A hundimiento-ci -o "$1/mods/iris.jar" "${iris#* }"
if [ "$pack" = propio ]; then
  (cd "$(dirname "$0")/../paquete" && zip -qr - shaders LEEME.txt) > "$1/shaderpacks/Hundimiento.zip"
  printf 'enableShaders=true\nshaderPack=Hundimiento.zip\nenableDebugOptions=true\nmaxShadowRenderDistance=8\n' > "$1/config/iris.properties"
  # Las otras dos calidades, con lo mismo que pone el menu.
  case "$(git -C "$(dirname "$0")" log -1 --format=%s)" in
    *"[alta]"*) printf 'FILTRO=3\nshadowMapResolution=3072\nshadowDistance=144.0\nREFLEJOS=3\n' > "$1/shaderpacks/Hundimiento.zip.txt" ;;
    *"[baja]"*) printf 'FILTRO=1\nshadowMapResolution=1024\nshadowDistance=64.0\nREFLEJOS=1\nOCLUSION=0\n' > "$1/shaderpacks/Hundimiento.zip.txt" ;;
  esac
  exit 0
fi
shader=$(curl -fsSL --retry 5 --retry-all-errors -A hundimiento-ci "$api/$pack/version?game_versions=%5B%221.21.1%22%5D" | jq -r '.[0] | "\(.version_number) \(.files[0].url)"')
echo "$pack -> $shader"
curl -fsSL --retry 5 --retry-all-errors -A hundimiento-ci -o "$1/shaderpacks/pack.zip" "${shader#* }"
printf 'enableShaders=true\nshaderPack=pack.zip\nenableDebugOptions=false\nmaxShadowRenderDistance=6\n' > "$1/config/iris.properties"
