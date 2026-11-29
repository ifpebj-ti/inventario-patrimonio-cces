# ADR 0011 - DAST com OWASP ZAP no fim da esteira

## Status

Accepted.

## Contexto

A esteira tem SAST (Semgrep), SCA e imagens (Trivy), segredos (Secretlint) e testes, mas nenhum teste dinâmico da aplicação em execução (lacuna registrada em `docs/wiki/Estrategia-de-Testes.md`). Não existe ambiente de staging; a única instância pública é a produção, atrás do Load Balancer e do WAF da OCI (ADR 0009).

## Decisao

Adotar o OWASP ZAP em duas frentes:

1. **Scan passivo (baseline) em produção** no fim do `release.yml`, depois do deploy e só quando o deploy realmente ocorreu, contra o front e a API.
2. **Scan ativo da API num stack efêmero** (`dast.yml`, manual e semanal), com `docker compose` no runner, credenciais descartáveis e login pela conta de teste.

O resultado é publicado como SARIF no Code Scanning (como Semgrep e Trivy) e como artifact por 14 dias. O gate é **informativo** no início. A imagem do ZAP é fixada por digest. Detalhes em `docs/wiki/DAST-com-OWASP-ZAP.md`.

## Consequencias

- A API e o front passam a ter verificação dinâmica a cada release e uma vez por semana.
- Nenhum ataque ativo toca produção nem dados reais.
- Há ruído esperado de headers ausentes no stack efêmero (sem Nginx), tratado em `.zap/rules.tsv`.
- O scan de produção gera tráfego que passa pelo WAF e pelo rate limit do Nginx; ao ligar o bloqueio do WAF será preciso uma exceção ao User-Agent do scan.
- O job de produção só vê o que é público (não autentica).

## Alternativas Consideradas

- Full scan em produção: descartado por risco a dados e disponibilidade.
- Criar um staging na OCI: custo e esforço fora do escopo desta mudança; pode substituir o stack efêmero no futuro.
- Gate bloqueante desde o início: descartado até o ajuste de falsos positivos.

## Riscos

- Alertas de DAST não têm arquivo associado; ficam ancorados ao workflow no Code Scanning.
- Atualizar a imagem do ZAP pode mudar regras e gerar achados novos.
- Um scan autenticado apontado para produção poderia bloquear logins por usuário ou IP; por isso isso não é feito.

## Referencias

- `.github/workflows/release.yml`, `.github/workflows/dast.yml`, `.github/scripts/zap/`, `.zap/rules.tsv`
- [ADR 0009](./0009-load-balancer-e-waf-da-oci.md), [ADR 0010](./0010-gates-bloqueantes-de-semgrep-e-cobertura.md)
