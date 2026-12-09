#!/usr/bin/env bash
# Envia um alerta de TESTE ao Alertmanager (container obs-alertmanager) para conferir que a mensagem chega no
# Discord. Nao toca em nenhuma regra nem em producao: o alerta nasce e se resolve sozinho em 2 minutos.
#
# Uso (na VM de observabilidade): sudo send-test-alert.sh [warning|critical]
set -euo pipefail

severity="${1:-warning}"
case "$severity" in warning | critical) ;; *) echo "uso: $0 [warning|critical]" >&2; exit 1 ;; esac
command -v docker >/dev/null 2>&1 || { echo "Docker nao instalado." >&2; exit 1; }

end="$(date -u -d '+2 minutes' +%Y-%m-%dT%H:%M:%SZ)"
# As anotacoes vao entre aspas duplas (parser de matchers do Alertmanager); o ${severity} so aceita warning/critical.
docker exec obs-alertmanager amtool alert add TesteDeAlerta   --alertmanager.url=http://localhost:9093   --end="$end"   severity="$severity" vm=teste resource=teste   --annotation="summary=\"Alerta de teste (${severity})\""   --annotation='description="Mensagem de teste do Inventarium. Se voce a viu no Discord, a entrega esta funcionando. Ela se resolve sozinha em 2 minutos."'

echo "[send-test-alert] enviado (${severity}). A mensagem chega em ~10 s; a de resolvido, em ate ~2 min."
