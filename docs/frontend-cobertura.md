# Cobertura do frontend: como medir e como chegar a 90%

## Situação em 11/12/2026

| Métrica | Hoje | Meta | Falta cobrir |
| --- | --- | --- | --- |
| Linhas | 84,9% (2.668 de 3.143) | 90% | cerca de 160 linhas |
| Ramos | 74,6% (1.737 de 2.329) | 90% | cerca de 360 ramos |

O trabalho que resta é principalmente de **ramos**: telas que já são testadas no caminho feliz, mas não nos erros, nos estados vazios e nas permissões negadas.

## Como medir

```bash
cd frontend
npm ci
npx playwright install chromium    # só na primeira vez
npm run test:coverage:all          # cerca de 8 minutos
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

## O gate em catraca

O PR falha se a cobertura cair abaixo do piso (hoje 84% de linhas e 74% de ramos). Ao adicionar testes, **suba o piso no mesmo PR** para o valor novo arredondado para baixo, até chegar a 90 nos dois. Não baixe o piso para o check passar.

## Onde estão as lacunas

Ordenado por ganho. Some os itens de cima para baixo até passar de 90%.

| Prioridade | Arquivo (em `src/`) | Ramos cobertos | O que testar |
| --- | --- | --- | --- |
| 1 | `components/organisms/barcodeQrScannerModal` | 29 de 55 | Código não encontrado, falha ao abrir a câmera, digitação manual, fechar o modal |
| 2 | `app/(authenticated)/inventory/[id]/page.tsx` | 94 de 123 | Erros 403, 404 e 409, inventário sem itens, finalizado, sem permissão de gestão |
| 3 | `components/organisms/itemDetailDrawer` | 77 de 106 | Item não localizado, erro ao salvar, campos vazios, perfil de consulta |
| 4 | `app/(authenticated)/inventory/[id]/item/[itemId]/page.tsx` | 71 de 97 | Item inexistente, validação recusada, auditoria vazia |
| 5 | `components/organisms/table` | 161 de 189 | Filtros sem resultado, paginação nas bordas, ações escondidas por permissão |
| 6 | `components/organisms/modalObservation` | 24 de 49 | Adicionar, editar e remover observação, erro do servidor |
| 7 | `components/organisms/sidebar/sidebarItem.tsx` | 0 de 23 | Nenhum arquivo o importa: remover o arquivo |
| 8 | `components/organisms/editInventoryModal` | 31 de 51 | Validação do formulário e erros ao salvar |
| 9 | `components/organisms/administration/sectorRoomsSheet.tsx` | 40 de 60 | Nome de sala repetido, exclusão recusada, lista vazia |
| 10 | `components/organisms/sidebar/index.tsx` | 21 de 38 | Menu em tela pequena e itens por perfil |
| 11 | `services/auth.ts` e `services/item.ts` | 0 de 13 e 17 de 32 | Respostas de erro da API; dá para fazer em teste unitário ou com `page.route` devolvendo erro |
| 12 | `contexts/InventoryContext.tsx` | 4 de 16 | Falha ao carregar a lista |
| 13 | `components/organisms/administration/sectorMembersSheet.tsx` | 43 de 58 | Alocação recusada e setor sem membros |

Em 11/12/2026 nenhum arquivo importava `components/ui/accordion`, `tabs`, `progress`, `separator`, `skeleton` nem `commons/utils/truncateFileName.ts`, e todos contam como 0%. Removê-los aumenta o número sem esconder nada.

## Limitações

- A medição é feita no navegador. O que só roda no servidor do Next (`app/layout.tsx`, `app/page.tsx`, `app/(authenticated)/layout.tsx`) aparece com 0%.
- Os testes de tela usam API simulada: cobertura alta não prova que o front e o back concordam no contrato.
- Quando o mesmo arquivo é executado pelo Node e pelo navegador, os totais podem variar em poucas unidades.
