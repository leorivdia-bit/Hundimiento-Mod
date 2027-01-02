#!/bin/bash
# Descarga de Modrinth los mismos mods que usa el jugador. Uso: mods-de-prueba.sh carpeta [sodium]
set -euo pipefail
mkdir -p "$1"
get() {
  local url
  url=$(curl -fsSL --retry 5 --retry-all-errors -A "hundimiento-ci" "https://api.modrinth.com/v2/project/$1/version?loaders=%5B%22neoforge%22%5D&game_versions=%5B%221.21.1%22%5D" |
    jq -r --arg v "$2" '[.[] | select(.version_number | contains($v))][0].files | (map(select(.primary))[0] // .[0]).url')
  echo "$1 -> $url"
  curl -fsSL --retry 5 --retry-all-errors -A "hundimiento-ci" -o "$3/$1.jar" "$url"
}
get sable 2.0.7 "$1"
get create 6.0.10 "$1"
get create-aeronautics 1.3.3 "$1"
if [ "${2:-}" = sodium ]; then get sodium 0.8.15 "$1"; fi
if git -C "$(dirname "$0")" log -1 --format=%s | grep -q "\[dh\]"; then get distanthorizons "" "$1"; fi
