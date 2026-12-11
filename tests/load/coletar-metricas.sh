#!/usr/bin/env bash
# Coleta no Prometheus da VM de observabilidade o que aconteceu no servidor durante um cenario.
#   tests/load/coletar-metricas.sh <ip-da-vm-app> <inicio-iso> <fim-iso> > resultados/<data>/<cenario>-servidor.json
# O inicio e o fim estao no JSON gravado pelo k6.
set -euo pipefail

app_ip="${1:-}"
inicio="${2:-}"
fim="${3:-}"
obs_ip="${OBSERVABILITY_IP:-10.42.0.74}"
[ -n "$app_ip" ] && [ -n "$inicio" ] && [ -n "$fim" ] || { echo "uso: $0 <ip-da-vm-app> <inicio> <fim>" >&2; exit 2; }

consultas() {
  cat <<'EOF'
req_por_segundo|sum(rate(http_server_requests_seconds_count{job="inventarium-backend"}[1m]))
p95_segundos|histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="inventarium-backend"}[1m])))
erros_5xx_por_segundo|sum(rate(http_server_requests_seconds_count{job="inventarium-backend",status=~"5.."}[1m]))
hikari_ativas|max(hikaricp_connections_active{job="inventarium-backend"})
hikari_pendentes|max(hikaricp_connections_pending{job="inventarium-backend"})
cpu_processo_backend|max(process_cpu_usage{job="inventarium-backend"})
heap_bytes|sum(jvm_memory_used_bytes{job="inventarium-backend",area="heap"})
cpu_vm_app_percentual|100 * (1 - avg(rate(node_cpu_seconds_total{vm="app",mode="idle"}[1m])))
memoria_vm_app_percentual|100 * (1 - node_memory_MemAvailable_bytes{vm="app"} / node_memory_MemTotal_bytes{vm="app"})
nginx_429_por_segundo|sum(rate(loki_process_custom_nginx_http_requests_total{status="429"}[1m]))
nginx_req_por_segundo|sum(rate(loki_process_custom_nginx_http_requests_total[1m]))
EOF
}

echo "{"
primeiro=1
while IFS='|' read -r nome consulta; do
  [ "$primeiro" = 1 ] || echo ","
  primeiro=0
  printf '"%s": ' "$nome"
  # A consulta vai pela entrada padrao, para nao depender de aspas no comando remoto.
  # shellcheck disable=SC2029
  printf '%s' "$consulta" | ssh -o LogLevel=ERROR -J "opc@$app_ip" "opc@$obs_ip" \
    "q=\$(cat); sudo docker exec obs-prometheus wget -qO- \"http://localhost:9090/api/v1/query_range?start=$inicio&end=$fim&step=15s&query=\$(printf '%s' \"\$q\" | python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.stdin.read()))')\""
done < <(consultas)
echo
echo "}"
