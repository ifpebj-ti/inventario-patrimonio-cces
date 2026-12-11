# ADR 0012 - Gate bloqueante no scan ativo do OWASP ZAP

## Status

Accepted. Substitui, apenas para o scan ativo (`dast.yml`), a decisão de gate informativo do [ADR 0011](./0011-dast-com-owasp-zap.md).

## Contexto

O ADR 0011 deixou o ZAP informativo até o ajuste de falsos positivos. As execuções seguintes terminaram sem nenhuma regra `FAIL` (117 regras aprovadas e 5 avisos na execução de 30/11/2026), e o projeto precisa que o teste dinâmico reprove a esteira diante de falha grave.

## Decisao

- Regras de injeção, execução remota e leitura de arquivos passam a `FAIL` em `.zap/rules.tsv`.
- O job `zap-api-ephemeral` perde o `continue-on-error`. A flag `-I` permanece, para que avisos não reprovem.
- O scan ativo também roda em pull requests que mudam `backend/`, `.zap/`, `docker-compose.yml` ou o próprio workflow.
- O scan passivo de produção (`release.yml`) continua informativo: ele roda depois do deploy.

## Consequencias

- Uma vulnerabilidade dessas classes reprova o PR ou a execução semanal.
- PRs de backend ficam alguns minutos mais lentos.
- O check não é obrigatório no ruleset: um workflow filtrado por caminho não pode ser obrigatório sem travar os demais PRs. A reprovação aparece no PR, e quem revisa decide.

## Alternativas Consideradas

- Remover a flag `-I` (avisos reprovam): descartado, há avisos conhecidos do stack efêmero, que não tem Nginx.
- Tornar o check obrigatório com um job que sempre roda: fica como evolução.

## Riscos

- Falso positivo em uma regra `FAIL` bloqueia PRs até ser analisado; a saída é ajustar `.zap/rules.tsv` com justificativa no PR.

## Referencias

- `.github/workflows/dast.yml`, `.zap/rules.tsv`, `.github/scripts/zap/dast-gate.test.js`
- `docs/wiki/DAST-com-OWASP-ZAP.md`
