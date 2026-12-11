#!/usr/bin/env bash
# Roda um cenario k6 em container e grava JSON e HTML em tests/load/resultados/<data>/.
#   SENHA_GESTOR=... tests/load/run.sh <smoke|baixa|media|pico|estresse> <url-da-api> [inventario-id]
set -euo pipefail

cenario="${1:-}"
base_url="${2:-}"
inventario="${3:-${INVENTARIO_ID:-}}"
[ -n "$cenario" ] && [ -n "$base_url" ] || { echo "uso: $0 <cenario> <url-da-api> [inventario-id]" >&2; exit 2; }
[ -n "${SENHA_GESTOR:-}" ] || { echo "defina SENHA_GESTOR (nao passe a senha como argumento)" >&2; exit 2; }

K6_IMAGE="${K6_IMAGE:-grafana/k6:2.4.0}"
dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
saida="${RESULTADOS_DIR:-$dir/resultados/$(date +%Y-%m-%d)}"
mkdir -p "$saida"

# No Git Bash (Windows) o Docker precisa do caminho no formato do Windows e sem conversao automatica.
if command -v cygpath >/dev/null 2>&1; then
  dir="$(cygpath -m "$dir")"
  saida="$(cygpath -m "$saida")"
fi

# Argumentos extras do docker (ex.: --network host no CI), separados por espaco.
read -ra extras <<<"${K6_DOCKER_ARGS:-}"

# SENHA_GESTOR vai so pelo nome (-e VAR), para o valor nao aparecer na lista de processos.
MSYS_NO_PATHCONV=1 docker run --rm "${extras[@]}" \
  --user "$(id -u):$(id -g)" \
  -v "$dir:/scripts:ro" -v "$saida:/resultados" \
  -e SENHA_GESTOR \
  -e "CENARIO=$cenario" -e "BASE_URL=$base_url" -e "INVENTARIO_ID=$inventario" \
  -e "SAIDA=/resultados/$cenario.json" \
  -e K6_WEB_DASHBOARD=true -e "K6_WEB_DASHBOARD_EXPORT=/resultados/$cenario.html" \
  "$K6_IMAGE" run /scripts/cenarios.js
