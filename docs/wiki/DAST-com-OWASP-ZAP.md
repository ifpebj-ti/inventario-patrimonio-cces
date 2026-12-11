# DAST com OWASP ZAP

Este documento explica o que é o OWASP ZAP, como ele foi colocado na esteira do Inventarium e como usá-lo no dia a dia. A decisão está registrada no [ADR 0011](../architecture/adr/0011-dast-com-owasp-zap.md).

## O que é DAST e o que o ZAP faz

- **SAST** (Semgrep) lê o código-fonte e procura padrões inseguros. Não executa nada.
- **DAST** (ZAP) trata a aplicação como uma **caixa-preta em execução**: faz requisições HTTP, observa as respostas e procura problemas visíveis de fora (headers ausentes, cookies inseguros, vazamento de informação, injeções, falhas de configuração).

O ZAP (*Zed Attack Proxy*) funciona como um proxy com três peças: um **spider** (descobre URLs navegando), um **scanner passivo** (só analisa as respostas que já passaram, sem enviar nada malicioso) e um **scanner ativo** (envia payloads de ataque, como SQL injection e XSS). Cada achado é um *alerta* com risco **High, Medium, Low** ou **Informational**.

## Modos de scan e onde cada um é usado

| Modo | Script | O que faz | Seguro em produção? | Onde roda aqui |
| --- | --- | --- | --- | --- |
| Baseline | `zap-baseline.py` | Spider curto + regras passivas | Sim | Fim do `release.yml`, contra produção |
| API scan | `zap-api-scan.py` | Importa o OpenAPI (`/v3/api-docs`) e testa cada endpoint, de forma ativa | Não | `dast.yml`, contra stack efêmero |
| Full scan | `zap-full-scan.py` | Spider + scan ativo completo | Não | Não usado ainda |

Não há ambiente de staging. Por isso o scan ativo roda num **stack descartável** (`docker compose` dentro do runner do GitHub, com banco novo e credenciais geradas na hora), e só o scan passivo toca a produção.

## Como funciona na esteira

1. **Produção, pós-deploy** (`.github/workflows/release.yml`, job `zap-baseline-production`): depois do `deploy-production`, e somente se o deploy realmente aconteceu (`deployed=true`; sem webhook do Portainer o deploy é ignorado e o scan também), roda o baseline contra `https://inventariumifpe.me/` e `https://api.inventariumifpe.me/`. O User-Agent é `InventariumZAP-Baseline/1.0` para identificar o scan nos logs do Nginx e do WAF.
2. **Stack efêmero** (`.github/workflows/dast.yml`): manual (`workflow_dispatch`) e semanal (segundas, 06:00 UTC). Sobe backend e Postgres, entra com a conta `teste.operador` (senha aleatória, mascarada nos logs) e roda o `zap-api-scan` com o token no header `Authorization`.

**Gate.** O scan ativo (`dast.yml`) reprova a execução quando uma regra marcada como `FAIL` em `.zap/rules.tsv` dispara (injeção, execução remota e leitura de arquivos). Avisos (`WARN`) só aparecem no relatório. Ele roda toda semana, sob demanda e nos PRs que mudam `backend/`, `.zap/`, `docker-compose.yml` ou o próprio workflow ([ADR 0012](../architecture/adr/0012-gate-bloqueante-no-scan-ativo-do-zap.md)). O scan passivo de produção continua informativo, porque roda depois do deploy.

## Relatórios

Igual ao Semgrep e ao Trivy:

- **SARIF → Security → Code scanning.** O relatório JSON do ZAP é convertido por `.github/scripts/zap/zap-to-sarif.js` (testado em `.github/scripts/zap/zap-to-sarif.test.js`). Categorias: `zap-baseline-frontend`, `zap-baseline-api` e `zap-api-ephemeral`. Alertas Informational não entram no SARIF. Como um achado de DAST é de uma URL e não de um arquivo, cada resultado aponta para o workflow que executou o scan e traz a URL na mensagem.
- **Artifacts** por 14 dias: `.html` (leitura humana), `.json` (bruto) e `.sarif`.

## Como ler um relatório

Abra o `.html` do artifact. Cada alerta tem: regra (ID), risco, descrição, URLs afetadas (*instances*), solução e CWE. Comece pelos High e Medium. Para entender uma regra, use `https://www.zaproxy.org/docs/alerts/<ID>/`.

## Tratando falsos positivos: `.zap/rules.tsv`

Cada linha é `ID<TAB>AÇÃO<TAB>comentário`, com ação `IGNORE`, `INFO`, `WARN` ou `FAIL`. Para silenciar um falso positivo, troque para `IGNORE` e explique o motivo no comentário. No stack efêmero **não há Nginx**, e os headers de segurança vêm do Nginx; alertas de header ausente ali são esperados.

## Rodando localmente (para aprender)

Requer Docker. Contra um stack local (`docker compose up -d`):

```powershell
mkdir zap-out
docker run --rm --network host -v "${PWD}/zap-out:/zap/wrk:rw" `
  ghcr.io/zaproxy/zaproxy:stable `
  zap-api-scan.py -t http://localhost:8080/v3/api-docs -f openapi -r api.html -J api.json
```

No Docker Desktop do Windows, `--network host` pode não funcionar; use `http://host.docker.internal:8080/v3/api-docs`. Abra `zap-out/api.html`. Nunca rode scan ativo contra produção. O scan baseline contra o site público é seguro:

```powershell
docker run --rm -v "${PWD}/zap-out:/zap/wrk:rw" ghcr.io/zaproxy/zaproxy:stable zap-baseline.py -t https://inventariumifpe.me/ -r front.html
```

## Efeitos colaterais e cuidados

- O scan passa pelo WAF da OCI, **em modo bloqueio** ([ADR 0014](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/architecture/adr/0014-waf-em-modo-bloqueio.md)), e pelo rate limit do Nginx (20 req/s na API). O spider é limitado a 3 minutos. O User-Agent `InventariumZAP-Baseline` não é barrado pelas regras de scanner (conferido em 08/12/2026). Se o scan passar a receber 403 ou 429, confira os logs do WAF antes de culpar a aplicação.
- O scan de produção não faz login: só vê o que é público.
- A imagem do ZAP é fixada por digest (`ghcr.io/zaproxy/zaproxy:stable@sha256:...`). Para atualizar, resolva o novo digest da tag `stable`, troque nos dois workflows e confira os relatórios.

## Evoluindo para bloqueante

Quando uma regra `FAIL` disparar: abra o relatório no artefato `zap-api-ephemeral` e corrija o problema. Se for falso positivo, mude a regra em `.zap/rules.tsv` com a justificativa no próprio PR. O check é obrigatório no ruleset `Protect main`; em PRs que não mudam a API ele fica *skipped*.

## Como desligar (rollback)

Remova o job `zap-baseline-production` do `release.yml` e/ou desabilite o workflow `DAST (OWASP ZAP)` em Actions. Nada em produção é alterado pelo scan passivo.

## Limitações conhecidas

- A conversão para SARIF é própria (o baseline não gera SARIF) e mostra só as cinco primeiras instâncias de cada alerta.
- O baseline não autentica; o scan autenticado só existe no stack efêmero.
- O front não é varrido ativamente.
- Em produção o WAF pode esconder do scan um problema que a aplicação teria sem ele; por isso o scan ativo roda sem WAF, no stack efêmero.
