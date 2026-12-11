# ADR 0015 - Teste de carga em produção com exceção temporária de limite

## Status

Accepted. Complementa o [ADR 0009](./0009-load-balancer-e-waf-da-oci.md) e o [ADR 0014](./0014-waf-em-modo-bloqueio.md).

## Contexto

O marco da UN02 pede um teste de carga com k6 que identifique gargalos e o componente que falha primeiro. A equipe decidiu testar em produção, para mostrar também a proteção da borda. De um único IP, o WAF limita 1800 requisições por minuto e o Nginx 20 por segundo na API: sem uma exceção, o teste mede os limitadores e nunca a capacidade do backend.

## Decisao

1. Os cenários `smoke`, `baixa`, `media`, `limite` e `pico` rodam **sem exceção**: medem o comportamento real, com a proteção ligada.
2. Só o `estresse` usa uma exceção, **temporária**, para o endereço de onde o teste parte:
   - `waf_rate_limit_exempt_cidrs` (Terraform): tira o endereço apenas da regra de limite por taxa. As regras de proteção (SQL injection, XSS etc.) continuam valendo.
   - `LOAD_TEST_CIDRS` (`edge.env`): zera a chave apenas da zona `api` do Nginx. O limite do login continua.
3. As duas listas aceitam **somente `/32`** e são vazias por padrão; vazias, ninguém fica isento (ver a correção abaixo para a regra do WAF).
4. A exceção é removida na mesma janela em que foi criada.

### Correção após a primeira janela de teste

Na primeira janela, esvaziar `waf_rate_limit_exempt_cidrs` **não** removeu a exceção: o código enviava `condition = null`, o provedor da OCI manteve a condição anterior e o `terraform plan` respondeu `No changes`. A regra passou a ter sempre uma condição; com a lista vazia ela isenta apenas `192.0.2.1/32`, endereço reservado para documentação (RFC 5737) que não aparece como origem na internet.

## Consequencias

- Dá para encontrar o limite do backend sem desligar o WAF.
- Enquanto a exceção existir, o endereço liberado pode saturar a aplicação. Todos os usuários podem ser afetados durante o `estresse`, que precisa de janela combinada.
- A zona `api` também protege o front e o Sonar: o endereço liberado fica sem limite neles durante a janela.

## Alternativas Consideradas

- **Testar só em ambiente efêmero:** não passa pelo LB, WAF e Nginx reais, que a equipe quer demonstrar.
- **Desligar o rate limit ou pôr o WAF em detecção:** enfraqueceria a proteção para todos.
- **Gerar carga de vários IPs:** exigiria infraestrutura paga de geradores.

## Riscos

- Esquecer a exceção ligada. Mitigação: o `install-nginx-config.sh` avisa quando há endereço liberado, o `terraform plan` mostra a condição e o procedimento termina conferindo as duas listas.
- O IP de quem testa pode mudar no meio da janela; a exceção passaria a valer para outro cliente daquele endereço até ser removida.

## Referencias

- Issues #362 e #363; `docs/wiki/Deploy-em-Producao-OCI.md` (seção 4.19); `tests/load/`

## Decisões Relacionadas

- ADR 0013: os alertas não são silenciados durante o teste; a chegada no Discord é parte da evidência.
