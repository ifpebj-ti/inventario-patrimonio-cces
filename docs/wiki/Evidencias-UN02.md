# Evidências da Segunda Unidade

Onde conferir cada item avaliado. Os números de cobertura e de vulnerabilidades mudam a cada release; os selos do [README](https://github.com/ifpebj-ti/inventario-patrimonio-cces#readme) mostram o valor atual.

## Da issue à produção

Cada entrega segue o mesmo caminho: issue, branch, pull request com `Closes #N`, checks obrigatórios, merge, tag, release e deploy. Dois exemplos completos:

| Entrega | Issue | Pull request | Release |
| --- | --- | --- | --- |
| Gate de cobertura em 90% | [#412](https://github.com/ifpebj-ti/inventario-patrimonio-cces/issues/412) | [#413](https://github.com/ifpebj-ti/inventario-patrimonio-cces/pull/413) | [v8.8.10](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases/tag/v8.8.10) |
| Cobertura de todo o frontend | [#369](https://github.com/ifpebj-ti/inventario-patrimonio-cces/issues/369) | [#415](https://github.com/ifpebj-ti/inventario-patrimonio-cces/pull/415) | [v8.8.11](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases/tag/v8.8.11) |

## Testes e qualidade

| Item | Evidência |
| --- | --- |
| Cobertura do backend (linhas e ramos, gate de 90%) | Selos do README e [Estratégia de Testes](./Estrategia-de-Testes), seção 11 |
| Cobertura do frontend inteiro (linhas e ramos, com gate) | Selos do README e [Estratégia de Testes](./Estrategia-de-Testes), seção 11 |
| Testes de integração reais na CI | Backend com PostgreSQL em Testcontainers, no check `Backend format and tests` |
| Relatório de testes de cada versão | Anexos `test-report-vX.Y.Z.zip` e `.md` nas [releases](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases) |
| GitHub Code Quality: Maintainability **Excellent** e Reliability **Excellent** (conferido em 13/12/2026) | Selos do README e [Code Quality](https://github.com/ifpebj-ti/inventario-patrimonio-cces/security/quality), visível para quem tem acesso ao repositório. Os selos são estáticos: a API não expõe as notas |
| Checks obrigatórios para o merge | [Estratégia de Testes](./Estrategia-de-Testes), seção 8, e o ruleset `Protect main` |

## Segurança

| Item | Evidência |
| --- | --- |
| Vulnerabilidades altas e críticas | Selo do README e abas Security → Code scanning e Dependabot |
| SAST, dependências, imagens e segredos | [Esteira de CI/CD](./Esteira-de-CI-CD) |
| DAST (OWASP ZAP) | [DAST com OWASP ZAP](./DAST-com-OWASP-ZAP) |
| Segurança, privacidade e LGPD | [Guia de Segurança e Privacidade](./Guia-de-Seguranca-e-Privacidade) |

## Dependências

| Item | Evidência |
| --- | --- |
| Fila do Dependabot tratada | [PRs do Dependabot](https://github.com/ifpebj-ti/inventario-patrimonio-cces/pulls?q=is%3Apr+author%3Aapp%2Fdependabot) |
| Atualizações adiadas e o motivo de cada uma | [Esteira de CI/CD](./Esteira-de-CI-CD), "Atualizações adiadas" |

## Infraestrutura e operação

| Item | Evidência |
| --- | --- |
| Aplicação no ar com domínio e HTTPS | <https://inventariumifpe.me> e <https://api.inventariumifpe.me/actuator/health> |
| VM em nuvem provisionada por Terraform | [Deploy em Produção na OCI](./Deploy-em-Producao-OCI) |
| Deploy automático | Selo de deploy no README e job `deploy-production` do workflow `Release` |
| Observabilidade (métricas, logs, traces e alertas) | [Deploy em Produção na OCI](./Deploy-em-Producao-OCI) |
| Teste de carga com k6 | [Relatório de Testes de Carga](./Relatorio-de-Testes-de-Carga) |

## Versões

| Item | Evidência |
| --- | --- |
| Tags, releases e changelog com a mesma numeração | [Releases](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases) e [CHANGELOG](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/CHANGELOG.md) |
| Imagens no GHCR | Cada release publica `inventarium-front` e `inventarium-back`; a reconstrução das tags antigas sem imagem está descrita em [Esteira de CI/CD](./Esteira-de-CI-CD) |

## Limitações conhecidas

- A cobertura do frontend passa de 90% em linhas e em ramos (gate em 90/90, ver [cobertura do frontend](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/frontend-cobertura.md)), com folga pequena em ramos e API simulada nos testes de tela.
- Os testes de tela usam API simulada.
