# Estratégia de Testes

Esta página define **o que** o Inventarium testa, **por quê**, **com quais ferramentas**, **onde** os testes rodam e **quando** uma mudança pode ser entregue. Os números foram medidos na release v8.6.4 (commit `8cacfc8`), cujo relatório completo está anexado à [GitHub Release](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases).

## 1. Objetivos

1. Impedir que uma mudança quebre o que já funciona (regressão), principalmente regras de autorização, importação e conferência de itens.
2. Provar que cada requisito do [Requisitos do Sistema](./Requisitos-do-Sistema) tem ao menos um teste automatizado que o exercita.
3. Dar sinal rápido ao time: o resultado de cada execução vira resumo no job, artefato e anexo da release (seção 10).
4. Manter evidência para a avaliação acadêmica: cobertura medida, gates na esteira e relatórios arquivados.

## 2. Escopo

| Dentro do escopo | Fora do escopo (hoje) |
| --- | --- |
| API Spring Boot, regras de negócio, autorização, migrations Liquibase, carga básica (seção 12) | Testes de longa duração (soak) |
| Interface Next.js: validações, fluxos de tela e controle de acesso | Câmera física e Login com Google reais em teste automatizado |
| Scripts de CI, Nginx, Compose, Terraform e deploy (testes de configuração) | Teste de usabilidade com usuários finais |
| Segurança: SAST, dependências, imagens, segredos e DAST | Teste de invasão manual |

## 3. Abordagem: prioridade por risco

Testamos mais onde o erro custa mais. A tabela mostra o risco, o que o protege e onde está o teste.

| Risco | Impacto | Proteção principal |
| --- | --- | --- |
| Usuário ver ou alterar dados de outro setor (BOLA/IDOR) | Alto: vazamento de patrimônio | Testes E2E de autorização por perfil e por setor, com casos negativos (`AccessControlE2ETest`, `ViewPermissionE2ETest`, `SectorMembersE2ETest`) |
| Sessão roubada continuar válida | Alto | `SessionRevocationE2ETest`, `LoginRateLimitE2ETest`, testes unitários do limitador |
| Importação gravar dados pela metade ou duplicados | Alto: inventário inconsistente | `InventoryItemsE2ETest`, `ImportConcurrencyTest`, `UniqueNamesConcurrencyTest`, `MoneyTest` |
| Migration estragar dados existentes | Alto e difícil de desfazer | 5 testes `Migration*Test` com PostgreSQL real |
| Finalizar inventário com itens pendentes | Médio: dado oficial incorreto | `InventoryCompletionE2ETest`, `ItemNotFoundE2ETest`, `inventory-completion.spec.ts` |
| Exposição de endpoints internos ou CORS aberto | Alto | `ActuatorExposureE2ETest`, `CorsE2ETest`, `CorsConfigTest` |
| Vulnerabilidade em dependência, imagem ou código | Alto | Dependabot, Trivy, Semgrep, CodeQL, Secretlint e ZAP (seção 5) |
| Configuração de infraestrutura quebrar o deploy | Alto | Testes de script e `nginx -t` (seção 4) |
| Layout quebrado em telas pequenas | Baixo | `responsive.spec.ts` |

## 4. Níveis de teste

| Nível | Onde fica | Ferramenta | Testes (v8.6.4) | O que valida |
| --- | --- | --- | --- | --- |
| Unitário do backend | `backend/src/test/java` (`*Test`) | JUnit 5, Mockito | incluído nos 641 | Regras isoladas: dinheiro, limitador de login, PDF e QR Code, e-mail, política de envio da planilha, conclusão de inventário |
| Integração e E2E do backend | `backend/src/test/java` (`*E2ETest`, 33 classes) | Spring Boot Test, `TestRestTemplate`, Testcontainers | 641 no total do backend | A aplicação inteira por HTTP: autenticação, permissões, setores, salas, inventários, itens, importação, exportação |
| Concorrência | `service/ImportConcurrencyTest`, `UniqueNamesConcurrencyTest` | JUnit 5, Testcontainers | incluído | Requisições simultâneas não duplicam nomes nem importam duas vezes |
| Migrations | `backend/src/test/java/clp/inventory/migration` | Spring Boot Test, Testcontainers | incluído (5 classes) | Cada migration transforma os dados existentes como esperado |
| Unitário do frontend | `frontend/tests/unit` (5 arquivos) | `node --test` | 26 | Schemas Zod, versão do app, limpeza do código lido pelo leitor e opções do cookie de sessão |
| E2E do frontend | `frontend/tests/e2e` (9 especificações) | Playwright | 206 | Fluxos de tela com a API simulada: acesso por perfil, administração, conclusão, filtros, não localizado, salas, sessão, planilha e responsividade |
| Scripts e configuração | `.github/scripts` (13 arquivos) | `node --test` | 123 | Workflows, Nginx, Compose de produção, Terraform do edge, deploy, template de PR, conversão do ZAP |
| Validação de configuração | `infra/scripts/test-nginx-config.sh` | `nginx -t` em container | 1 verificação | O Nginx versionado sobe e a configuração é válida |

```mermaid
flowchart BT
    unit["Unitários<br/>backend, frontend e scripts<br/>rápidos, sem banco"]
    integ["Integração, concorrência e migrations<br/>backend com PostgreSQL real"]
    e2e["E2E de tela<br/>Playwright com API simulada"]
    sec["Segurança<br/>SAST, SCA, imagens, segredos, DAST"]
    unit --> integ --> e2e
    unit --> sec
```

A maior parte da confiança do backend vem dos E2E com banco real, que passam por segurança, controller, service e PostgreSQL. No frontend a API é simulada, então esses testes não provam a integração com o backend real (seção 13).

## 5. Testes de segurança

| Tipo | Ferramenta | Quando roda | Bloqueia? |
| --- | --- | --- | --- |
| Autorização e autenticação (positivos e negativos) | Testes E2E do backend | Em todo PR de backend | Sim (`Backend format and tests`) |
| Segredos no código | Secretlint (hook local e CI) e Trivy | PR e commit | Sim |
| SAST | Semgrep | PR para `main` | Sim (`Semgrep SAST`) |
| Dependências e imagens | Trivy, Dependabot | PR, release e semanal | Sim para `HIGH` e `CRITICAL` (Trivy) |
| Análise de código | CodeQL | PR e `main` | Aparece no PR |
| DAST ativo da API | OWASP ZAP em stack efêmero | Semanal, manual e PR de backend | Sim, para regras de injeção e execução remota ([ADR 0012](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/architecture/adr/0012-gate-bloqueante-no-scan-ativo-do-zap.md)); é check obrigatório |
| DAST passivo em produção | OWASP ZAP baseline | Fim de cada release | Não (informativo) |

Detalhes do ZAP em [DAST com OWASP ZAP](./DAST-com-OWASP-ZAP) e dos gates em [Esteira de CI/CD](./Esteira-de-CI-CD).

## 6. Ambientes e dados de teste

| Ambiente | Banco | Dados | Uso |
| --- | --- | --- | --- |
| Testes do backend (local e CI) | PostgreSQL 15 em container descartável (Testcontainers) | Criados por cada teste, com nomes únicos, via `TestAccess` (administrador, gestor, operador e consulta) | Integração e E2E |
| Testes do frontend (local e CI) | Nenhum | API simulada com `page.route` e dados fictícios | E2E de tela |
| Stack local (`docker compose`) | PostgreSQL do Compose | Contas `teste.*` e um inventário de exemplo, ligados por variáveis de ambiente | Testes manuais e capturas do [Manual de Uso](./Manual-de-Uso) |
| Stack efêmero do DAST | PostgreSQL do runner | Credenciais descartáveis geradas na execução | Scan ativo do ZAP |
| Produção | PostgreSQL da VM | Dados reais | Somente leitura por scans passivos; nunca testes ativos |

Regras: dados reais nunca entram em testes; contas de teste usam senhas fortes em variáveis de ambiente e ficam desligadas quando a variável é vazia.

## 7. Como rodar

```powershell
# Raiz: scripts de CI, Nginx, Compose, Terraform e deploy
npm run test:github

# Backend (precisa do Docker, por causa do Testcontainers)
cd backend
.\gradlew.bat test jacocoTestCoverageVerification

# Frontend
cd ..\frontend
npm run test:unit
npm run test:coverage:all          # unitários + telas, com cobertura e o gate do piso
npx playwright install chromium    # só na primeira vez
npm run test:e2e                   # no Windows usa o Microsoft Edge instalado

# Configuração do Nginx (precisa do Docker)
bash infra/scripts/test-nginx-config.sh
```

No Linux e no macOS, use `./gradlew`. Em CI o Playwright usa Chromium, 1 worker e 1 nova tentativa (`retries: 1`) para absorver instabilidade de navegador; o teste que só passa na segunda tentativa aparece como `flaky` no relatório.

## 8. Critérios de entrada e saída

**Entrada** (para testar): issue vinculada, branch `feat/`, `fix/`, `docs/`, `infra/` ou `ci/`, e ambiente com Docker para o backend.

**Saída de um PR** (para poder entrar em `main`): todos os checks obrigatórios do ruleset passam e a branch está atualizada.

| Check obrigatório | O que garante |
| --- | --- |
| `Secret scan` | Nenhum segredo no código |
| `Commit messages` | Conventional Commits |
| `Validate linked issue and release type` | Issue vinculada e tipo de release |
| `Backend format and tests` | Formatação (Spotless), testes do backend e cobertura de pelo menos 90% de linhas e de ramos |
| `Frontend lint` | Nenhum erro do ESLint |
| `Frontend spreadsheet tests` | Testes unitários e de tela do frontend, com a cobertura acima do piso |
| `OWASP ZAP API scan (ephemeral stack)` | Nenhuma regra `FAIL` do ZAP (injeção, execução remota, leitura de arquivos) |
| `Trivy container and dependency scans / Container images` | Sem `HIGH` ou `CRITICAL` |
| `Semgrep SAST` | Sem achados do Semgrep |

Os checks de backend, frontend e ZAP só executam quando a área deles muda; nos demais PRs aparecem como *skipped*, que o GitHub conta como concluído. O filtro fica no job, não no workflow, porque um workflow que nem inicia deixaria o check obrigatório pendente para sempre.

**Saída de uma release:** após o merge, o workflow `Release` reconstrói as imagens, repete os scans e só publica no GHCR se passarem. Em seguida roda o `Test report` (seção 10) e o ZAP passivo em produção.

## 9. Rastreabilidade

| Requisito | Testes do backend | Testes do frontend |
| --- | --- | --- |
| RF-01 Autenticação institucional | `GoogleLoginE2ETest`, `SystemAdminLoginE2ETest`, `LoginRateLimitE2ETest`, `SessionRevocationE2ETest`, `UserServiceGoogleLoginTest`, `LoginAttemptLimiterTest` | `session.spec.ts`, `session-cookie.test.ts`, `validations.test.ts` |
| RF-02 Gestão de inventários | `InventorySectorE2ETest`, `InventoryCompletionE2ETest`, `InventoryCompletionTest`, `InventoryTest`, `UniqueNamesConcurrencyTest` | `inventory-completion.spec.ts`, `inventory-filters.spec.ts` |
| RF-03 Importação e gestão de itens | `InventoryItemsE2ETest`, `ImportConcurrencyTest`, `ItemEditRulesE2ETest`, `InventoryItemRemovalTest`, `MoneyTest` | `spreadsheet.spec.ts` |
| RF-04 Leitura de código | (só no frontend) | `scan-code.test.ts` (limpeza do código lido). Câmera real: sem teste automatizado |
| RF-05 Validação e acompanhamento | `ItemValidationE2ETest`, `ItemNotFoundE2ETest`, `ItemRoomValidationE2ETest`, `ItemObservationsTest` | `item-not-found.spec.ts`, `inventory-completion.spec.ts` |
| RF-06 Exportação | `SheetShareE2ETest`, `SheetEmailPolicyTest`, `SheetEmailLimiterTest`, `EmailServiceTest`, `PdfGenerationTest` | `spreadsheet.spec.ts` |
| RF-07 Setores, perfis e permissões | `SectorE2ETest`, `SectorMembersE2ETest`, `RoleE2ETest`, `PermissionE2ETest`, `SeedDataE2ETest`, `RoomE2ETest`, `UserSectorRoleE2ETest` | `administration.spec.ts`, `rooms.spec.ts` |
| RF-08 Autorização por setor | `AccessControlE2ETest`, `ViewPermissionE2ETest` | `access-control.spec.ts` |
| RF-09 Auditoria | `ItemHistoryDeletionE2ETest`, `ItemValidationE2ETest`, `ItemNotFoundE2ETest` | `item-not-found.spec.ts` |
| RNF-02 Evolução segura do banco | 5 classes `Migration*Test` | — |
| RNF-03 e RNF-04 Autenticação e autorização | Testes de `auth`, `access`, `security` | `access-control.spec.ts` |
| RNF-05 Proteção de segredos | — | Secretlint e Trivy (seção 5) |
| RNF-06 e RNF-07 Qualidade e rastreabilidade | — | `validate-pr-template.test.js`, `test-report-workflow.test.js` |
| RNF-08 Entrega reprodutível | — | `container-build.test.js`, `deploy-production.test.js`, `production-compose.test.js` |
| RNF-09 Observabilidade e operação | `NoiseFilteringSpanPredicateTest` | `observability-compose.test.js`, `alloy-compose.test.js`, `nginx-config.test.js` |
| RNF-10 Usabilidade em campo | — | `responsive.spec.ts` (sem rolagem horizontal em telas pequenas) |

A coluna "frontend" também reúne os testes de scripts, que ficam em `.github/scripts`. Os requisitos estão em [Requisitos do Sistema](./Requisitos-do-Sistema), cuja tabela de status está parcialmente desatualizada: a rastreabilidade acima vale por conter nomes de testes que existem.

## 10. Relatórios de teste na pipeline

Cada execução deixa evidência, do mesmo modo que os scans de segurança:

| Onde | O que fica | Por quanto tempo |
| --- | --- | --- |
| Resumo do job (aba *Summary* da execução) | Tabela de testes, falhas, ignorados, tempo e cobertura | Vida da execução |
| Artefato `test-report` do workflow `Test report` | Resumo e relatórios JUnit, JaCoCo e HTML do Playwright | 90 dias |
| Anexo da GitHub Release (`test-report-vX.Y.Z.zip` e `.md`) | O mesmo pacote, junto da versão publicada | Permanente |
| `coverage-*.json` na release | Valores dos selos de cobertura do README (backend e frontend, linhas e ramos) | Permanente |
| Code Scanning (aba *Security*) | SARIF de Semgrep, Trivy, CodeQL e ZAP | Enquanto o alerta existir |

O `Test report` roda logo após o merge em `main`, sem bloquear o deploy. Mais detalhes em [Esteira de CI/CD](./Esteira-de-CI-CD).

### Como ler os resultados

| Resultado | Como interpretar | O que fazer |
| --- | --- | --- |
| Check vermelho no PR | Algum teste, lint ou scan obrigatório falhou | Abrir o job, ler a primeira falha e reproduzir localmente |
| Resumo do job | `falhas` deve ser 0; `ignorados` precisam ter motivo | Não ignorar teste para o check passar |
| Cobertura (JaCoCo) | Percentual de linhas e ramos executados. Alta cobertura não prova que o comportamento está certo | Olhar as linhas não cobertas nas regras de autorização e importação |
| Relatório do Playwright | Cada falha traz captura e rastro da tela | Abrir o HTML do artefato `test-report` |
| SARIF no Code Scanning | Alerta com severidade; `HIGH` e `CRITICAL` bloqueiam | Corrigir ou registrar o motivo da dispensa |
| k6 | `p95` é o tempo em que 95% das respostas ficaram abaixo; `falhas` e `5xx` indicam erro; `429` é o limitador funcionando | Comparar com as metas da seção 12 e com o [relatório](./Relatorio-de-Testes-de-Carga) |

## 11. Cobertura

| Item | Valor |
| --- | --- |
| Métrica do gate | Cobertura de **linhas** e de **ramos** do backend (JaCoCo) |
| Gate configurado | 90% de linhas e 90% de ramos (`jacocoTestCoverageVerification`) |
| Backend, medido em 10/12/2026 | **96,4%** das linhas e **92,2%** dos ramos (641 testes no total) |
| Meta da Unidade 1 | Pelo menos 70% |
| Meta da Unidade 2 | Acima de 90% (o backend atende em linhas e em ramos, e o gate impede que caia abaixo disso) |
| Selos no README | Linhas e ramos do backend, atualizados a cada release |
| Frontend (todo o `frontend/src`, 116 arquivos), medido em 11/12/2026 | **84,9%** das linhas e **74,6%** dos ramos (unitários e telas juntos) |
| Gate do frontend | Piso de 84% de linhas e 74% de ramos (`frontend/tests/coverage-tools/thresholds.json`), que sobe com os testes novos até 90% |

O frontend é medido no navegador (cobertura V8 do Chromium durante o Playwright) somado aos testes unitários, com `monocart-coverage-reports`. Todo arquivo de `src` entra na conta, inclusive o que nenhum teste carrega. Para ver: `npm run test:coverage:all` em `frontend/` (Node 22 ou superior) e abrir `frontend/coverage/all/index.html`. As lacunas e o caminho até os 90% estão em [cobertura do frontend](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/frontend-cobertura.md).

Para ver por pacote e por classe: `backend/build/reports/jacoco/test/html/index.html` depois de `gradlew test`.

## 12. Testes de carga

**Objetivo** (marco da UN02): saber se a aplicação suporta carga baixa, média e intensa, onde aparecem os gargalos e qual componente falha primeiro.

**Ferramenta:** [k6](https://k6.io), em container (`grafana/k6`), com os scripts em `tests/load/`. Cada iteração faz exatamente uma requisição, então a taxa configurada é a taxa em req/s.

| Cenário | Taxa | Requisições aproximadas | Observação |
| --- | --- | --- | --- |
| `smoke` | 2 req/s, 50 s | 100 | Valida os scripts; roda no CI |
| `baixa` | 5 req/s, 5 min | 1.500 | Abaixo dos limites de borda |
| `media` | 15 req/s, 10 min | 9.000 | Abaixo dos limites de borda |
| `limite` | 28 req/s, 5 min | 8.400 | Acima do limite do Nginx e abaixo do WAF: prova o 429 e o alerta no Discord |
| `pico` | 5 a 100 req/s | mais de 10.000 | Passa de propósito dos limites: o 429 é esperado |
| `estresse` | 10 a 200 req/s | cerca de 80.000 se chegar ao fim | Exige a exceção temporária de limite; interrompe sozinho |

**Mix de operações:** sessão 20%, listar inventários 20%, ler item 20%, detalhe do inventário 10%, itens do inventário (até 2.000) 10%, salas 10%, validar planilha de 200 linhas 7% e PDF de 10 etiquetas 3%. **Nada grava dados:** validar item, importar, exportar e enviar e-mail ficam de fora, porque criam auditoria permanente.

**Metas:** p95 das respostas atendidas abaixo de 1,5 s, falhas abaixo de 1% e mais de 99% das respostas como esperado. No `pico`, nenhum erro 5xx. No `estresse`, a execução para quando o p95 passa de 5 s ou as falhas passam de 10%.

**Alertas:** nenhum alerta é silenciado durante os testes; receber os avisos no Discord faz parte do que se quer provar. Esperados: `NginxRateLimitAcionado` no `limite`; `NginxPicoDeRequisicoes` e, se o servidor saturar, os de CPU, latência e pool do banco no `estresse`. O que o WAF bloqueia não chega ao Nginx e não gera alerta, por isso o `pico` pode não avisar nada.

**Resultados:** a execução de 08/12/2026 está no [Relatório de Testes de Carga](./Relatorio-de-Testes-de-Carga). Todas as metas foram atendidas.

**Como rodar:**

```bash
export SENHA_GESTOR   # senha da conta teste.gestor, definida antes, nunca no comando
id=$(node tests/load/dados.mjs preparar <url-da-api> | sed -n 's/^INVENTARIO_ID=//p')
tests/load/run.sh baixa <url-da-api> "$id"            # JSON e HTML em tests/load/resultados/<data>/
tests/load/coletar-metricas.sh <ip-da-vm> <inicio> <fim> > tests/load/resultados/<data>/baixa-servidor.json
node .github/scripts/load/resumo-k6.js tests/load/resultados/<data>
node tests/load/dados.mjs limpar <url-da-api> "$id"
```

`<inicio>` e `<fim>` estão no JSON do cenário. O workflow `Load test (smoke)` roda o `smoke` contra um stack efêmero em todo PR que mexe em `tests/load/`; produção só é testada à mão, em janela combinada.

## 13. Defeitos e responsabilidades

**Fluxo de um defeito:** abrir uma issue com o template *Bug*, criar a branch `fix/...`, escrever primeiro o teste que reproduz o erro, corrigir, abrir o PR com `Closes #N` e marcar o tipo de release (`patch`).

| Papel | Responsabilidade nos testes |
| --- | --- |
| Backend e banco de dados (Lucas) | Testes E2E, de concorrência e de migration do backend |
| Frontend, UX e UI (Camille) | Testes unitários e E2E do frontend |
| DevOps e infraestrutura (Pedro) | Pipeline, scans, testes de scripts e configuração, relatórios |

Quem altera comportamento escreve ou atualiza o teste no mesmo PR; PR sem teste para o que mudou não é entregue.

## 14. Limitações conhecidas

| Lacuna | Situação |
| --- | --- |
| Integração frontend + backend | Os E2E do frontend usam API simulada: erro de contrato entre as duas pontas pode passar. Exemplo real, já corrigido (#397): a API devolve o preço como texto formatado (`R$ 3.500,00`) e a tela o tratava como número; os mocks usavam número, e os testes passavam |
| Cobertura do frontend | Abaixo da meta de 90% (84,9% das linhas, 74,6% dos ramos). Código que só roda no servidor do Next (como `app/layout.tsx`) aparece com 0%, porque a medição é feita no navegador |
| Câmera e Login com Google | Só verificados manualmente em produção |
| Exportação e fórmulas | A planilha é XLSX com células de texto (Apache POI), então valores começando por `=` não viram fórmula; não há teste que prove isso |
| Testes de carga | Um gerador, um usuário e só operações sem gravação; o ponto de ruptura não foi atingido ([relatório](./Relatorio-de-Testes-de-Carga)) |
| Navegador | CI usa Chromium e o Windows usa Edge; Firefox e Safari não são testados |

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-11-14 | Criação da página com camadas, comandos, cobertura, CI e lacunas. |
| 1.1 | 2026-11-17 | Gate de cobertura de linhas na CI, com piso de 80%. |
| 2.0 | 2026-12-06 | Reescrita: objetivos, escopo, risco, segurança, ambientes, critérios, rastreabilidade, relatórios na pipeline, defeitos e limitações; números da v8.6.4. |
| 2.1 | 2026-12-08 | Execução dos testes de carga em produção e link para o relatório. |
| 2.2 | 2026-12-11 | Gate do backend em 90% de linhas e de ramos; selo de cobertura de ramos. |
| 2.3 | 2026-12-11 | Cobertura do frontend inteiro (unitários e telas), com gate em catraca e selos. |
| 2.4 | 2026-12-11 | ESLint, Spotless, testes do frontend e ZAP passam a bloquear o merge. |
