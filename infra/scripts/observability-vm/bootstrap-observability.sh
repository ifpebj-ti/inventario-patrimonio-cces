#!/usr/bin/env bash
# Instala e atualiza a stack de observabilidade na VM privada (Oracle Linux 8). Idempotente: pode
# rodar de novo a cada atualizacao da stack. Normalmente chamado por infra/scripts/deploy-observability.sh.
#
# Uso (como root, na VM): bootstrap-observability.sh <diretorio-com-a-stack>
#   <diretorio-com-a-stack> e a copia de infra/observability enviada do repositorio.
#
# Segredos (senha do Grafana e do Postgres do SonarQube) sao gerados na PRIMEIRA execucao em
# /opt/inventarium-observability/.env (0600). Nunca vao para o Git, para o Terraform nem para logs.
# O webhook do Discord (alertas) fica em /opt/inventarium-observability/secrets/discord-webhook (0600, dono
# 65534 = usuario do container do Alertmanager) e e gravado por set-discord-webhook.sh, nunca por este script.
set -euo pipefail

APP_DIR="/opt/inventarium-observability"
ENV_FILE="$APP_DIR/.env"
SECRETS_DIR="$APP_DIR/secrets"
WEBHOOK_FILE="$SECRETS_DIR/discord-webhook"
SYSCTL_FILE="/etc/sysctl.d/99-inventarium-sonarqube.conf"

log() { printf '[bootstrap-observability] %s\n' "$*"; }
die() { printf '[bootstrap-observability] ERRO: %s\n' "$*" >&2; exit 1; }

src="${1:-}"
[ -n "$src" ] || die "uso: $0 <diretorio-com-a-stack>"
[ -f "$src/docker-compose.observability.yml" ] || die "docker-compose.observability.yml nao encontrado em $src"
[ "$(id -u)" -eq 0 ] || die "execute como root."
command -v docker >/dev/null 2>&1 || die "Docker nao instalado (o cloud-init da VM o instala no primeiro boot)."
docker compose version >/dev/null 2>&1 || die "plugin docker compose ausente."

# O Elasticsearch embutido do SonarQube nao sobe sem estes limites do kernel.
log "ajustando o kernel para o SonarQube"
cat > "$SYSCTL_FILE" <<'SYSCTL'
vm.max_map_count = 262144
fs.file-max = 131072
SYSCTL
sysctl -q -p "$SYSCTL_FILE"

log "copiando a stack para $APP_DIR"
mkdir -p "$APP_DIR"
for item in docker-compose.observability.yml prometheus alertmanager blackbox loki tempo grafana; do
  rm -rf "${APP_DIR:?}/$item"
  cp -r "$src/$item" "$APP_DIR/$item"
done

if [ ! -s "$ENV_FILE" ]; then
  log "gerando segredos em $ENV_FILE (0600)"
  (
    umask 077
    {
      printf 'GRAFANA_ADMIN_PASSWORD=%s\n' "$(openssl rand -hex 16)"
      printf 'SONAR_DB_PASSWORD=%s\n' "$(openssl rand -hex 16)"
    } > "$ENV_FILE"
  )
else
  chmod 600 "$ENV_FILE"
  log "segredos ja existem; mantidos."
fi

# O compose monta o arquivo do webhook: se ele nao existir, o Docker cria um DIRETORIO no lugar. Por isso o
# arquivo (vazio, se for a primeira vez) tem de existir antes do "up". Vazio = sem Discord, ate o set-discord-webhook.sh.
install -d -m 0700 "$SECRETS_DIR"
[ ! -d "$WEBHOOK_FILE" ] || die "$WEBHOOK_FILE e um diretorio (criado pelo Docker sem o arquivo). Remova-o e rode de novo."
if [ ! -e "$WEBHOOK_FILE" ]; then
  : > "$WEBHOOK_FILE"
fi
chown 65534:65534 "$WEBHOOK_FILE"
chmod 600 "$WEBHOOK_FILE"
if [ ! -s "$WEBHOOK_FILE" ]; then
  log "AVISO: o webhook do Discord ainda nao foi configurado; os alertas nao serao entregues. Rode: sudo $APP_DIR/bin/set-discord-webhook.sh"
fi

cd "$APP_DIR"
log "validando o compose"
docker compose --env-file "$ENV_FILE" -f docker-compose.observability.yml config -q

log "subindo a stack (baixa as imagens na primeira vez)"
docker compose --env-file "$ENV_FILE" -f docker-compose.observability.yml up -d --remove-orphans

# Regras, scrapes e rotas mudam por arquivo montado, e o "up" nao recria um container cujo compose nao mudou.
# Reiniciar (e NAO enviar SIGHUP): a copia acima apaga e recria os diretorios e arquivos, o que troca o inode, e um
# container em execucao continua enxergando o inode antigo (ja apagado) ate o mount ser refeito, o que so o restart
# faz. Com SIGHUP o Prometheus recarregaria uma pasta de regras vazia. Os dados ficam nos volumes.
log "reiniciando Prometheus, Alertmanager e blackbox para carregar a configuracao nova"
docker compose --env-file "$ENV_FILE" -f docker-compose.observability.yml restart prometheus alertmanager blackbox

# O Grafana so le o provisionamento (datasources e dashboards) ao iniciar, e o compose nao reinicia um
# container cujo compose nao mudou. Sem isto, um dashboard novo copiado acima nao aparece.
log "reiniciando o Grafana para carregar o provisionamento"
docker compose --env-file "$ENV_FILE" -f docker-compose.observability.yml restart grafana

log "concluido. Containers:"
docker compose --env-file "$ENV_FILE" -f docker-compose.observability.yml ps --format 'table {{.Name}}\t{{.Status}}'
log "senha do Grafana: sudo grep GRAFANA_ADMIN_PASSWORD $ENV_FILE"
