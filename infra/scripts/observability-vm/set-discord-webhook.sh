#!/usr/bin/env bash
# Grava a URL do webhook do Discord (SEGREDO) usada pelo Alertmanager. Rode NA VM de observabilidade, com
# terminal interativo, para a URL nao passar por argumento, pipe, historico do shell nem log:
#
#   ssh -t -J opc@<ip-da-vm-da-aplicacao> opc@10.42.0.74 'sudo /opt/inventarium-observability/bin/set-discord-webhook.sh'
#
# Modo nao interativo (--from-stdin): le UMA linha da entrada padrao, para quem guarda a URL num arquivo local e a
# envia por SSH sem ela aparecer em argumento, historico ou tela:
#   ssh -J opc@<ip-da-vm-da-aplicacao> opc@10.42.0.74 'sudo /opt/inventarium-observability/bin/set-discord-webhook.sh --from-stdin' < arquivo-com-a-url
#
# A URL e lida sem eco, validada pelo formato e gravada em /opt/inventarium-observability/secrets/discord-webhook
# (0600, dono 65534). O arquivo e reescrito NO MESMO inode (sem mv): o container monta o arquivo, e um mv deixaria
# o container lendo o arquivo antigo. O Alertmanager le o arquivo a cada envio; nao precisa reiniciar.
set -euo pipefail

APP_DIR="/opt/inventarium-observability"
SECRETS_DIR="$APP_DIR/secrets"
WEBHOOK_FILE="$SECRETS_DIR/discord-webhook"

log() { printf '[set-discord-webhook] %s\n' "$*"; }
die() { printf '[set-discord-webhook] ERRO: %s\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "execute como root (sudo)."
url=""
if [ "${1:-}" = "--from-stdin" ]; then
  # Uma linha, sem prompt. O formato e validado abaixo, igual ao modo interativo.
  IFS= read -r url || true
else
  [ -t 0 ] || die "execute com terminal interativo (ssh -t) ou use --from-stdin; a URL nao deve ser passada por argumento."
  printf 'Cole a URL do webhook do Discord (nao aparece na tela) e tecle Enter: '
  IFS= read -r -s url
  printf '\n'
fi
url="${url//[[:space:]]/}"

# So aceita o formato oficial do Discord. A mensagem de erro nunca repete o valor digitado.
if ! printf '%s' "$url" | grep -Eq '^https://(discord|discordapp)\.com/api/webhooks/[0-9]+/[A-Za-z0-9_-]+$'; then
  die "formato invalido. Esperado: https://discord.com/api/webhooks/<numero>/<token>"
fi

install -d -m 0700 "$SECRETS_DIR"
[ ! -d "$WEBHOOK_FILE" ] || die "$WEBHOOK_FILE e um diretorio; rode o bootstrap-observability.sh antes."
[ -e "$WEBHOOK_FILE" ] || : > "$WEBHOOK_FILE"
chown 65534:65534 "$WEBHOOK_FILE"
chmod 600 "$WEBHOOK_FILE"
printf '%s\n' "$url" > "$WEBHOOK_FILE"
unset url

log "webhook gravado em $WEBHOOK_FILE (0600). Para testar a entrega: sudo $APP_DIR/bin/send-test-alert.sh"
