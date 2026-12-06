# ADR 0013 - Alertas com Prometheus, Alertmanager e Discord

## Status

Accepted.

## Contexto

A stack de observabilidade (ADR 0007) mostrava dashboards, mas não avisava ninguém: se a CPU, a memória ou o disco estourassem, ou se o backend caísse, a equipe só descobriria olhando o Grafana. O sistema vai passar por um ataque programado (teste de segurança do professor) e o objetivo é manter o serviço de pé e ser avisado quando algo sair do normal, mesmo com quem opera fora do computador.

Restrições: projeto acadêmico com custo baixo; nenhum segredo (webhook, e-mail) no Git, no Terraform nem em logs; a VM de observabilidade é privada, com saída pela NAT; o Grafana fica atrás do Nginx da VM da aplicação e pode estar inacessível durante o ataque, então os alertas não podem depender dele; não pode haver mudança no frontend nem no comportamento do backend.

## Decisão

1. **Motor de alertas: regras do Prometheus + Alertmanager**, ambos na VM de observabilidade (rede interna do compose, sem porta publicada e sem mudança no NSG). Os alertas continuam funcionando se a VM da aplicação cair e não dependem do Grafana. As regras ficam em `infra/observability/prometheus/rules/` e têm **testes unitários com `promtool test rules`** (um caso de disparo por alerta, mais casos que não devem disparar), executados no CI.
2. **Canal: Discord**, por um webhook num canal privado. A URL fica **somente** no arquivo `/opt/inventarium-observability/secrets/discord-webhook` da VM (modo 0600, dono 65534 = usuário do container), lido pelo Alertmanager via `webhook_url_file`. Ela é gravada por `set-discord-webhook.sh` (sem eco, validada por formato, mesmo inode) e nunca entra no Git, no compose, no Terraform nem em log. Os colegas entram no canal pelo convite do servidor, sem qualquer mudança de código.
3. **Fontes de sinal:**
   - métricas de servidor (Alloy já existente): CPU, memória, disco, VM sem métricas e reinício da VM. Não há alertas por container: o cAdvisor do Alloy expõe só a raiz do cgroup nesta VM, sem o rótulo `name`; a queda do backend é coberta por `BackendFora` e pelos testes externos;
   - métricas do backend (Micrometer): backend fora, taxa de 5xx, latência p95, pool do Hikari e heap da JVM;
   - **`blackbox_exporter`** (container novo): testa por fora da VM da aplicação a URL pública do front, o `/actuator/health` da API (exigindo `"status":"UP"`) e o Grafana, e a validade do certificado TLS. O alerta "site fora do ar" reflete o que o usuário (e o atacante) enxerga: DNS, LB, WAF, Nginx e backend;
   - **access.log do Nginx do host**, lido pelo Alloy (`infra/alloy/nginx.alloy`) e enviado ao Loki, com métricas de status e latência (`loki_process_custom_nginx_*`) para os alertas de pico de requisições, 5xx, 429 (rate limit) e varredura (403/404/444).
4. **Dois níveis (`warning` e `critical`)**, com inibição: o crítico de um recurso silencia o aviso do mesmo recurso e da mesma VM. Críticos se repetem a cada 30 minutos; os demais, a cada hora.
5. **Heartbeat no lugar de um verificador externo.** O alerta `Watchdog` (sempre ativo) vira uma mensagem a cada 4 horas no Discord. **Silêncio por mais de 4 horas significa que a própria observabilidade caiu.** Um verificador externo à OCI foi avaliado e adiado (ver Alternativas).
6. **Cardinalidade controlada.** Host e método HTTP vêm do cliente; só viram rótulo se estiverem numa lista fechada (o resto vira `outro`), e IP, URI e User-Agent nunca viram rótulo. O Alloy lê o log a partir do fim (`tail_from_end`) para o histórico não virar um falso pico.
7. **Recarga sem perda de dados.** O bootstrap garante o arquivo do webhook antes do `up` (o Docker criaria um diretório se ele faltasse) e **reinicia** o Prometheus, o Alertmanager e o blackbox, porque mudar um arquivo montado não recria o container. `SIGHUP` não serve: a cópia apaga e recria os arquivos (outro inode) e o container em execução continuaria vendo os antigos, o que deixou o Prometheus sem regras num teste real; os dados ficam nos volumes.

Os limiares são **iniciais** (CPU 85%/95%, memória 85%/93%, disco 80%/90%, 5xx acima de 5%, p95 acima de 1,5 s, mais de 40 requisições por segundo no Nginx) e devem ser ajustados com os dados reais.

## Consequencias

- A equipe é avisada no celular de problemas de infraestrutura, backend e borda, com mensagens em português que dizem o que aconteceu e o limite violado.
- Cada alerta tem teste automatizado; alterar um limiar sem atualizar o teste quebra o CI.
- Há dois containers novos (Alertmanager, até 96 MB; blackbox, até 64 MB) e a soma dos limites da VM continua abaixo de 7 GB.
- O heartbeat gera uma mensagem a cada 4 horas no canal.
- O que o WAF bloquear (modo BLOCK, ADR 0009) **não chega ao Nginx** e portanto não aparece nos alertas de borda; esses ataques só são vistos no log do WAF (console da OCI).
- O Discord é um serviço externo: se ele ou a saída da VM falharem, os alertas não chegam. O alerta `AlertmanagerFalhaNoEnvio` aparece no Grafana, mas não no Discord.

## Alternativas Consideradas

- **Alerting do Grafana:** tudo na UI e sem container novo, mas o teste automatizado é mais fraco e o alerta passaria a depender do Grafana, que é público e a peça mais exposta.
- **E-mail (SMTP) além do Discord:** exige uma credencial SMTP e uma lista de endereços pessoais guardados na VM, e é mais lento de ser notado durante um ataque. Pode ser acrescentado depois como segundo receiver.
- **Verificador externo à OCI (UptimeRobot, GitHub Actions agendado):** cobriria a queda da VM de observabilidade, mas foi adiado por decisão do projeto; o heartbeat cobre a falta de aviso, ainda que não avise sozinho.
- **Trazer o log do WAF para o Grafana (plugin OCI Logging/Monitoring com instance principal):** amplia o IAM da VM de observabilidade e depende de plugin externo; fica como evolução. Por ora o WAF é revisado no console da OCI.
- **Rótulos crus (host, método, IP, URI) no Loki e nas métricas:** simples, mas um scanner poderia explodir a cardinalidade e derrubar a própria observabilidade.

## Riscos

- **Webhook vazado:** quem tem a URL posta no canal. Mitigação: arquivo 0600 fora do Git, gravação sem eco, revogação e recriação do webhook no Discord (basta rodar `set-discord-webhook.sh` de novo).
- **Limiares errados:** muito baixos geram ruído; muito altos avisam tarde. Revisar depois dos primeiros dias com os dashboards.
- **Falha da própria observabilidade sem aviso externo:** coberta só pela ausência do heartbeat.
- **Leitura do `access.log` pelo Alloy** depende de permissão e de SELinux na VM (o container já lê `/var/run/docker.sock`); validar na primeira execução e, se falhar, o resto dos alertas segue funcionando.
- **Tráfego de teste** (blackbox a cada 30 s) entra nos logs e métricas do Nginx.

## Referencias

- `infra/observability/` (`alertmanager/`, `blackbox/`, `prometheus/rules/`, `prometheus/tests/`), `infra/alloy/nginx.alloy`, `infra/scripts/observability-vm/` (`set-discord-webhook.sh`, `send-test-alert.sh`)
- `.github/scripts/github/alerting.test.js`
- `docs/wiki/Deploy-em-Producao-OCI.md` (seção 4.16) e `docs/wiki/Modelagem-de-Ameacas.md` (I-21)
- Issue #352

## Decisões Relacionadas

- ADR 0007: stack de observabilidade, que este ADR complementa com alertas.
- ADR 0008: Grafana público com login, motivo de os alertas não dependerem dele.
- ADR 0009: Load Balancer e WAF; o que o WAF bloqueia não aparece nos alertas do Nginx.
