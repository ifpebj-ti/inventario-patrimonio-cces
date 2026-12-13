# Cobertura do frontend: como medir e manter em 90%

## Situação em 13/12/2026

| Métrica | 11/12/2026 | 13/12/2026 | Meta |
| --- | --- | --- | --- |
| Linhas | 84,9% (2.668 de 3.143) | 95,6% (2.881 de 3.012) | 90% |
| Ramos | 74,6% (1.737 de 2.329) | 90,0% (2.054 de 2.282) | 90% |

O gate da CI está travado em 90% de linhas e 90% de ramos. Os valores podem variar em poucas unidades entre Windows e Linux; o que vale é o relatório da CI.

O que levou de 74,6% a 90% de ramos:

- testes dos erros, estados vazios e permissões negadas nas telas, com API simulada (`tests/e2e/mock-api.ts`);
- testes do login com Google, com o script do provedor simulado, e da leitura pela câmera falsa do Chromium;
- correção da medição (abaixo);
- remoção de código sem uso: componentes que ninguém importava, ramos da trilha de navegação para rotas que não existem e o estado `error` do contexto de acesso, que nunca era preenchido.

## Correção da medição

Até 13/12/2026, quando o mesmo arquivo era executado pelos testes unitários (Node) e pelo navegador, um resultado sobrescrevia o outro no relatório, e a cobertura unitária se perdia. O Node entrega o arquivo já sem os tipos, então o identificador (caminho e conteúdo) diferia do que o navegador calcula pelo source map. `tests/coverage-tools/source-map.cjs` gera um source map identidade para o TypeScript original, e os dois passam a ser somados. Um teste em `npm run test:github` confere o mapa.

## Como medir

```bash
cd frontend
npm ci
npx playwright install chromium    # só na primeira vez
npm run test:coverage:all          # cerca de 13 minutos
```

Abra `frontend/coverage/all/index.html`: ele mostra, linha a linha, o que não foi executado e qual lado de cada `if` ficou de fora.

Para medir só uma especificação enquanto escreve o teste, passe o nome ao final. Os testes unitários rodam junto, e o gate vai reclamar porque só uma parte da suíte rodou; olhe apenas o relatório do arquivo que interessa:

```bash
npm run test:coverage:all -- item-notes.spec.ts
```

## Como funciona

| Peça | Papel |
| --- | --- |
| `tests/e2e/fixtures.ts` | O `test` usado pelos specs. Com `COVERAGE=1`, guarda o JavaScript que o navegador executou |
| `tests/coverage-tools/run.cjs` | Roda unitários e Playwright, junta as duas medições e aplica o gate |
| `tests/coverage-tools/options.cjs` | Configuração do `monocart-coverage-reports`; todo arquivo de `src` entra na conta |
| `tests/coverage-tools/thresholds.json` | Piso do gate |

**Spec novo:** importe `test` e `expect` de `./fixtures`, não de `@playwright/test`. Um teste dos scripts (`npm run test:github`) reprova se algum spec esquecer.

## O gate

O PR falha se a cobertura de linhas ou de ramos cair abaixo de 90%. Não baixe o piso para o check passar: escreva o teste que falta ou remova o código sem uso.

## Limitações

- A medição é feita no navegador. O que só roda no servidor do Next aparece com 0%.
- Os testes de tela usam API simulada: cobertura alta não prova que o front e o back concordam no contrato.
- A folga sobre os 90% de ramos é pequena: uma tela nova sem testes de erro já reprova o gate.
