# ADR 0014 - WAF da OCI em modo bloqueio

## Status

Accepted. Complementa o [ADR 0009](./0009-load-balancer-e-waf-da-oci.md), que previa o WAF começando em detecção e passando para bloqueio depois da revisão dos logs.

## Contexto

O WAF foi criado em detecção (ação `CHECK`): registrava o que as regras viam, mas não barrava nada. Um teste de invasão controlado (professor) está marcado para os próximos dias, então a detecção sozinha não protege: o ataque passaria e só ficaria no log.

Antes de bloquear era preciso saber se o bloqueio quebraria o uso normal. O ADR 0009 pedia "alguns dias de logs reais"; o prazo real é de 1 a 3 dias, então a revisão foi feita de forma ativa, com um roteiro de tráfego legítimo e outro de ataques, e conferida contra 72 horas de log real.

## Decisão

1. **`waf_mode` passa a ser `BLOCK` por padrão** (`variables.tf`), e o mesmo valor foi aplicado em produção. As regras de proteção devolvem 403 com `{"error":"blocked"}` e o CORS do front; o limite geral por IP (1800 requisições por minuto) devolve 429 `Too many requests`. `DETECTION` continua válido e é o caminho de volta (rollback).
2. **Nenhuma exceção de regra foi necessária.** Na revisão dos logs (72 h, 3033 eventos) todas as detecções externas eram varredura da internet (`.env`, `.git`, Vite, Exchange, `zgrab`, `masscan`) e nenhuma disparou em tráfego de usuário. O roteiro legítimo (login por senha, inclusive com aspas, `;`, `--` e `$(id)`, login Google, importação e validação de planilha CSV, observações com aspas, exportação, preflight CORS, health, webhook do Portainer e login do Grafana) não ativou nenhuma regra. Exceções por regra só devem ser criadas a partir de um falso positivo comprovado no log, e documentadas aqui.
3. **Roteiro repetível: `infra/scripts/waf-test.sh <ip-do-lb> <detection|block> [legit|attack|all] [--rate]`.** Fala com o LB por `curl --resolve`, sem mexer no DNS. Reconhece o bloqueio do WAF pelo **corpo** (`{"error":"blocked"}` ou `Too many requests`) e não pelo 403, porque o Spring Security também devolve 403. Em `block` todo ataque coberto tem que ser bloqueado e nenhum tráfego legítimo pode ser; em `detection` nada pode ser. O script tem testes automatizados com um servidor simulado (`waf-test-script.test.js`).
4. **O que o WAF não cobre é verificado por outra camada**, e o roteiro exige rejeição 4xx nelas: SQL injection no corpo JSON do login (o WAF inspeciona só os primeiros 8 KB do corpo e o catálogo pontua mal JSON; o backend usa consultas parametrizadas e responde 401), path traversal pelo caminho (400 do LB/Nginx) e `TRACE` (405 do backend).
5. **Rollback:** `waf_mode = "DETECTION"` e `terraform apply` (a política é atualizada no lugar, em cerca de 10 s mais a propagação no LB).

## Consequencias

- Requisições maliciosas conhecidas (SQL injection, XSS, traversal, execução de comandos, Log4Shell, scanners e métodos inválidos) são barradas no LB e **não chegam ao Nginx nem ao backend**. Por isso não aparecem nos alertas de borda baseados no log do Nginx (ADR 0013); o log do WAF no OCI Logging é a fonte para elas.
- **Só protege quem passa pelo LB.** Na data desta decisão o DNS ainda apontava para a VM; o corte e o fechamento das portas 80/443 dela foram feitos em 08/12/2026 (issue #355, runbook seção 4.18), e desde então o acesso web direto à VM não é possível.
- Risco de falso positivo em tráfego novo (campo de texto livre, planilhas diferentes das testadas). Mitigação: rodar `waf-test.sh ... legit` depois de mudanças de API, olhar o log do WAF após cada uso real e manter o rollback à mão.
- O teste de taxa (`--rate`) é uma carga leve e deve ser usado de propósito, uma vez, e de uma rede capaz de passar de 1800 requisições por minuto; se não passar, o script avisa "inconclusivo" em vez de falhar.

## Alternativas Consideradas

- **Manter em detecção até a data do teste:** não impede nada; só deixa evidência depois.
- **Bloquear só algumas famílias de regra:** reduz o risco de falso positivo, mas deixa famílias importantes (XSS, traversal, scanners) abertas sem evidência de falso positivo que justifique.
- **Esperar mais dias de log:** o prazo não permite; a revisão ativa com roteiro e 72 h de log real foi o substituto.
