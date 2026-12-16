# Esteira de CI/CD

Esta página descreve a esteira atual do Inventarium. O repositório usa `main` como única branch de integração e entrega.

## Fluxo Atual

```mermaid
flowchart TD
    issue["Issue no GitHub"]
    branch["Branch de trabalho<br/>feat/*, fix/*, docs/*, infra/*, ci/*"]
    pr["PR para main"]
    quality["Quality<br/>Secretlint + ESLint + Spotless + testes + Commitlint"]
    prtemplate["Validate PR Template<br/>issue vinculada + tipo de release"]
    security["Security scans<br/>Semgrep + Trivy + build sem push"]
    codeScanning["Security → Code scanning<br/>relatórios SARIF"]
    merge["Merge em main"]
    release["Release<br/>tag + release notes"]
    prodImages["Build production images<br/>GHCR vX.Y.Z"]
    wiki["Publish Wiki<br/>sincroniza docs/wiki"]

    issue --> branch --> pr
    pr --> quality
    pr --> prtemplate
    pr --> security
    quality --> merge
    prtemplate --> merge
    security --> codeScanning
    security --> merge
    merge --> release
    merge --> wiki
    release --> prodImages
```

## O Que Ja Existe

| Parte | Situação atual |
| --- | --- |
| Qualidade da aplicação | `Quality` roda Secretlint, ESLint no frontend, testes unitários (`node --test`) e E2E (Playwright) do frontend, Spotless e testes Gradle/Testcontainers no backend. Commitlint é executado em PRs humanos. A organização dos testes está em [Estratégia de Testes](./Estrategia-de-Testes). |
| Validação de template | `Validate PR Template` confere issue vinculada e tipo de release. |
| Segurança em PR | `Security scans` executa Semgrep e Trivy. O Trivy verifica secrets, dependências e imagens; as imagens são construídas no runner, sem publicação no GHCR. |
| Relatórios de segurança | Semgrep e Trivy geram SARIF para Security → Code scanning, uma tabela no resumo do job e artifacts temporários por 14 dias. O Semgrep é bloqueante: qualquer achado reprova o check `Semgrep SAST`. |
| Changelog | A pessoa autora atualiza o `CHANGELOG.md` manualmente na PR antes do merge; a entrada é revisada junto com a entrega. |
| Release | Merge em `main` cria tag e GitHub Release quando o PR humano não está como `sem release`; Dependabot gera `patch` automaticamente. |
| Imagens produtivas | A release reconstrói as imagens a partir da tag `vX.Y.Z`, executa os scans novamente e só então publica no GHCR um manifesto para `linux/amd64` e `linux/arm64`. A imagem transitória da PR nunca é promovida. |
| Wiki | Push em `main` com mudança em `docs/wiki` sincroniza a GitHub Wiki. |
| Fechamento de issues | O GitHub fecha a issue vinculada quando o PR entra em `main`. |

## DAST com OWASP ZAP

No fim da release, depois do `deploy-production` e somente se o deploy aconteceu, o job `zap-baseline-production` roda um scan passivo do OWASP ZAP contra o front e a API de produção. O workflow `DAST (OWASP ZAP)` (`dast.yml`, manual e semanal) roda o scan ativo da API num stack efêmero. Ambos são informativos, enviam SARIF ao Security → Code scanning (categorias `zap-*`) e guardam HTML/JSON por 14 dias. Veja [DAST com OWASP ZAP](DAST-com-OWASP-ZAP.md) e o [ADR 0011](../architecture/adr/0011-dast-com-owasp-zap.md).

## Execução Sensível ao Escopo da Mudança

Nem toda PR precisa consumir o mesmo tempo de runner. A esteira identifica os arquivos alterados antes de iniciar validações custosas:

| Tipo de alteração | Validações executadas além das regras de processo e segredos |
| --- | --- |
| Apenas documentação, template ou arquivos não executáveis | Não executa lint do frontend, testes do backend nem build/scan de imagens. |
| `frontend/`, manifestos npm ou workflow `Quality` | Executa ESLint do frontend. |
| `backend/` ou workflow `Quality` | Executa Spotless e testes do backend. |
| Qualquer alteração | Executa Semgrep (sem filtro de caminho, para o check obrigatório sempre reportar status). |
| Frontend, backend, Docker Compose, `.env.example` ou workflow de imagens/segurança | Constrói as imagens afetadas e executa Trivy. |

Independentemente do escopo, a PR continua executando a validação do template, Commitlint e Secretlint. Isso preserva rastreabilidade e evita que uma alteração documental exponha segredos. Jobs condicionais aparecem como *skipped* quando não se aplicam; o GitHub os considera concluídos com sucesso, inclusive quando são checks exigidos no ruleset.

O CodeQL configurado pelo GitHub é independente desses workflows do repositório. Como ele está em configuração padrão da plataforma, seus jobs podem continuar aparecendo em PRs documentais; reduzir esse comportamento exigiria substituir a configuração padrão por um workflow CodeQL customizado, decisão que não faz parte desta etapa.

## Fluxo de Pull Request e Release

```mermaid
sequenceDiagram
    participant Dev as Desenvolvedor
    participant PR as PR para main
    participant CI as GitHub Actions
    participant Main as main
    participant GHCR as GHCR
    participant Wiki as GitHub Wiki

    Dev->>PR: Abre PR com issue e tipo de release
    PR->>CI: Roda Quality, template e Security scans
    CI->>CI: Publica SARIF no Code Scanning
    CI-->>PR: Checks aprovados
    PR->>Main: Merge
    Main->>CI: Release quando aplicável
    CI->>GHCR: Publica manifestos vX.Y.Z (amd64 e arm64)
    CI->>Wiki: Sincroniza docs/wiki quando houver mudanca
```

PRs do Dependabot são dispensados da issue e do template; ao serem mergeados, o workflow de release os trata como `patch`.

Como cada merge do bot gera uma release e um deploy, sem entrada no CHANGELOG, quando há vários PRs abertos o time reúne as atualizações aprovadas em um único PR próprio, com issue, CHANGELOG e uma só release. O Dependabot fecha sozinho os PRs cuja versão já chegou à `main`.

As notas de cada release terminam com "Entregue no PR #N. Fecha #M.", gerado por `.github/scripts/release/prepare-release.js` a partir do corpo do PR.

### Atualizações adiadas

Decisão de 15/12/2026. As regras estão em `ignore` no `.github/dependabot.yml`.

| Atualização | Motivo | Para retomar |
| --- | --- | --- |
| `@tanstack/react-table` 8 → 9 (#431) | O build do frontend quebra: `useReactTable` e os modelos de linha deixaram de existir | Reescrever `components/organisms/table` para a API nova |
| `poi` e `poi-ooxml` 5.5 → 6.0 (#434 e #445) | Com o `poi-ooxml` 6.0, os testes de exportação e envio de planilha falham; subir só o `poi` mistura versões das duas bibliotecas | Atualizar as duas juntas, adaptar o `SheetBuilderService` e validar os testes de planilha |
| `openpdf` 1.3 → 4.0 (#435) | O `PDFBuilderService` não compila | Migrar os pacotes e a API do PDF |
| Spring Boot 4.1.2 → 4.2.0 (#433) | Muda o tratamento dos cabeçalhos encaminhados, e a CI não cobre Nginx, Load Balancer e limite por IP | Validar o IP do cliente atrás do proxy antes de subir, ou esperar a 4.2.1 |
| `framer-motion` 12 → 15 (#430) | Salta duas versões maiores sem teste específico da animação de página | Atualizar em PR próprio, conferindo a navegação no navegador |
| `@types/cookie` 0.6 → 1.0 (#428) | A 1.0 é um pacote vazio, sem tipos: o `tsc` falha com `TS2688` e o `nookies` perde os tipos | Remover a dependência junto com a troca do `nookies`, ou quando o `cookie` usado trouxer os próprios tipos |

Atualizações de segurança do Dependabot continuam sendo propostas mesmo para essas bibliotecas.

## Controles Aplicados no Pull Request

Os checks aparecem separadamente na interface do GitHub porque cada job representa uma responsabilidade. Isso facilita identificar se uma falha veio de teste, segredo, dependência, imagem ou regra de processo.

| Check | Papel | Bloqueia o merge? |
| --- | --- | --- |
| `Validate PR Template` | Exige uma issue vinculada e um tipo de release para PRs humanos. | Sim |
| `Quality / Secret scan` | Procura segredos versionados com Secretlint. | Sim |
| `Quality / Commit messages` | Valida o padrão dos commits de PRs humanos. | Sim |
| `Quality / Backend format and tests` | Executa o Spotless, os testes do backend e o gate de cobertura (mínimo de 90% em linhas e em ramos). | Sim |
| `Quality / Frontend spreadsheet tests` | Executa os testes unitários e os E2E do frontend (Playwright, com API simulada), mede a cobertura de todo o `src` e aplica o piso de `frontend/tests/coverage-tools/thresholds.json`. | Sim |
| `Quality / Frontend lint` | Executa o ESLint do frontend; qualquer erro reprova. | Sim |
| `DAST (OWASP ZAP) / OWASP ZAP API scan (ephemeral stack)` | Scan ativo da API quando o PR muda `backend/`, `.zap/` ou `docker-compose.yml`; nos demais PRs fica *skipped*. | Sim |
| `Security scans / Semgrep SAST` | Executa SAST (`p/default`, imagem fixada por versão e digest) em `backend/src`, `frontend/src` e `.github`; qualquer achado reprova o job. | Sim, quando marcado como obrigatório no ruleset `Protect main` |
| `Security scans / Trivy container and dependency scans` | Faz scan de segredos, dependências e imagens construídas no runner quando a mudança afeta fontes de imagem. | Sim para segredos, falha operacional e vulnerabilidades `HIGH`/`CRITICAL` |

## Relatórios de Segurança: SARIF, Code Scanning e Artifacts

**SARIF** (*Static Analysis Results Interchange Format*) é um formato JSON padronizado para resultados de análise estática. Um arquivo SARIF contém a ferramenta que produziu o achado, a regra ou CVE, a severidade, a mensagem e a localização afetada. Semgrep e Trivy produzem esse formato para que os resultados possam ser consumidos de maneira uniforme.

O Code Scanning foi habilitado no repositório para receber esses arquivos por meio da action `github/codeql-action/upload-sarif`. Isso centraliza a triagem de alertas na aba **Security → Code scanning**, junto aos achados do CodeQL. Habilitar Code Scanning não é necessário para gerar o arquivo SARIF nem para guardar um artifact; é necessário para que o GitHub converta o SARIF em alertas pesquisáveis, com estado, ferramenta, branch e histórico.

Cada execução disponibiliza a mesma evidência em três camadas:

| Onde consultar | Conteúdo | Retenção e uso |
| --- | --- | --- |
| Resumo do job `Trivy container and dependency scans` | Tabela com regra/CVE, severidade, mensagem e localização dos achados. | Diagnóstico rápido da execução. |
| **Security → Code scanning** | Alertas normalizados enviados por Semgrep e Trivy, além dos alertas do CodeQL. | Triagem, filtros por ferramenta e acompanhamento do estado. Resultados exclusivos de uma PR podem aparecer como *in pull request* ou *in branch*. |
| **Actions → Security scans → execução → Artifacts** | `trivy-reports` e `semgrep-report`, contendo os SARIFs brutos. | Download e investigação detalhada por 14 dias. Não são arquivos versionados no Git. |

O Trivy mantém no SARIF todos os achados para auditoria, inclusive `LOW` e `MEDIUM`. O gate final lê as tags de severidade desse mesmo SARIF: apenas `HIGH` e `CRITICAL` impedem o merge. Assim, uma vulnerabilidade média ou baixa continua visível e rastreável, mas não interrompe a entrega; falhas de execução do scanner e segredos detectados continuam bloqueantes.

Relatórios brutos não devem ser commitados a cada execução. Eles são dados transitórios, podem crescer rapidamente e podem revelar detalhes de dependências ou caminhos internos. A evidência operacional fica nos artifacts e no Code Scanning; uma retenção versionada separada só deve ser criada se houver exigência formal de auditoria.

## Selos do README (CI, CD e cobertura)

| Selo | De onde vem | Quando muda |
| --- | --- | --- |
| **CI** | Último resultado do workflow `Test report` em push na `main` (backend, frontend e scripts) | A cada merge que altera código; só documentação (`docs/`, `*.md`) não dispara |
| **Release** | Última GitHub Release | A cada release |
| **Deploy** | Arquivo `deploy.json` da branch `badges` | A cada release: `vX.Y.Z ok` (verde) ou `vX.Y.Z falhou` (vermelho) |
| **Cobertura do backend (linhas)** | Arquivo `coverage-backend.json` da branch `badges` | A cada release, com a cobertura de linhas do JaCoCo |
| **Cobertura do backend (ramos)** | Arquivo `coverage-backend-branches.json` da branch `badges` | A cada release, com a cobertura de ramos do JaCoCo |
| **Cobertura do frontend (linhas e ramos)** | Arquivos `coverage-frontend.json` e `coverage-frontend-branches.json` da branch `badges` | A cada release, com a cobertura de unitários e telas |
| **Vulnerabilidades** | Arquivo `security-alerts.json` da branch `badges`: alertas altos e críticos abertos no code scanning | A cada release |
| **DAST** | Último scan ativo do OWASP ZAP agendado na `main` | Toda segunda-feira |

**Por que há uma branch `badges`.** O shields.io bloqueia `github.com` e `api.github.com` como origem de um selo `endpoint` (o erro é *custom badge: domain is blocked*), mas aceita `raw.githubusercontent.com`. Por isso o job `publish-badges` do `release.yml` grava os arquivos JSON na branch `badges`, pela API de conteúdo do GitHub, sem checkout e sem executar código do repositório. A branch não é protegida pelo ruleset da `main` e guarda só os arquivos dos selos. O job valida o formato dos valores de cobertura lidos do artefato antes de gravar.

**Por que Quality e Security scans não aparecem.** Esses workflows rodam só em pull request; o selo de workflow olha a `main`, onde nunca há execução, e mostra "no status". O resultado deles já é exigido para o merge.

Limitações: o selo de cobertura e o de deploy refletem a **última release**, não a `main` em andamento; se os testes falharem na release, o relatório do JaCoCo não é gerado e o selo de cobertura mantém o valor anterior. Para recriar a branch, publique uma release ou grave os JSON manualmente na branch `badges`.

## Relatórios de Teste

Os resultados dos testes ficam visíveis em três lugares, como já acontece com os scans de segurança. Nenhum relatório é commitado no repositório.

| Onde | O que tem | Quando | Retenção |
| --- | --- | --- | --- |
| Resumo da execução (aba *Summary* do workflow) | Tabela com testes, falhas, ignorados, tempo e cobertura do backend e do frontend | Em `Quality` e `Infra CI`, a cada PR que roda a suíte | A mesma da execução |
| Artefatos `backend-test-report`, `backend-coverage-report`, `frontend-test-report`, `scripts-test-report` | HTML do JUnit/JaCoCo, HTML do Playwright e XML JUnit | Mesmo momento, também quando o teste passa | 14 dias |
| Assets da GitHub Release: `test-report-vX.Y.Z.zip` e `.md` | Todas as suítes rodadas na `main` logo após o merge; o resumo registra o commit | A cada release | Permanente |

Como funciona:

- `.github/scripts/tests/summarize.js` lê os XML JUnit (Gradle, Playwright e `node:test`) e o XML do JaCoCo e gera o Markdown.
- `.github/workflows/test-report.yml` roda backend, frontend e scripts e monta o artefato `test-report` (90 dias). O workflow `Release` o chama após o merge e o job `attach-test-report` anexa o pacote à GitHub Release. Também pode ser disparado manualmente em *Actions > Test report > Run workflow*.
- O relatório **não bloqueia o deploy**. Se um teste falhar, o deploy segue, o pacote é anexado mostrando a falha e a execução da release fica vermelha.

Para gerar localmente, na raiz do repositório:

```bash
node .github/scripts/tests/summarize.js --suite "Backend=backend/build/test-results/test" --jacoco backend/build
```

Limitações: o workflow não aceita uma ref como entrada (evita executar código não revisado em contexto privilegiado), então um merge feito nos minutos entre a tag e o teste entraria no relatório; como os testes da release rodam na mesma execução, a próxima release só começa depois deles (fila `release-main`).

## Changelog e Imagens Multi-Arquitetura

O `CHANGELOG.md` é um registro versionado e revisável das entregas. Em PRs com `patch`, `minor` ou `major`, a pessoa autora deve incluir ou atualizar manualmente a seção da versão planejada, usando o tipo de release e o resumo de `## O que foi feito`. Caso o tipo mude, a entrada também deve ser ajustada na mesma PR antes do merge.

Foi avaliada a atualização automática do changelog pela Action. Ela não foi adotada nesta fase porque o `GITHUB_TOKEN` pode criar o commit, mas não dispara novamente os checks obrigatórios no novo SHA; já o uso de PAT ou GitHub App depende de permissões indisponíveis na organização. Manter a alteração na PR preserva os gates de qualidade e segurança, não exige bypass na `main` e permite revisão humana do texto da release.

O runner da PR constrói uma imagem descartável `linux/amd64`, suficiente para o Trivy validar o conteúdo antes do merge. Depois da aprovação e apenas na release, o Docker Buildx, com emulação QEMU, reconstrói as imagens e publica uma lista de manifestos com as variantes `linux/amd64` e `linux/arm64` sob a mesma tag `vX.Y.Z`. Portanto, um `docker compose pull` em uma VM x86_64 baixa a variante `amd64`, enquanto uma VM ARM64 baixa a variante `arm64`, sem alterar as variáveis `BACKEND_IMAGE` e `FRONTEND_IMAGE`.

### Build multi-arquitetura sem emulação

Na release `v8.6.1`, o `npm ci` do frontend em `arm64`, emulado por QEMU, abortou com `qemu: uncaught target signal 4 (Illegal instruction)`. O processo não encerrou e o job ficou parado por quase 4 horas, até ser cancelado. Sem as imagens, a GitHub Release, o deploy e o scan do ZAP não rodaram.

Como funciona agora:

- Os estágios de build dos dois `Dockerfile` usam `FROM --platform=$BUILDPLATFORM`: compilam uma arquitetura nativa do runner, porque o JavaScript e o JAR gerados não dependem de CPU.
- Os binários nativos do frontend (`sharp`, usado pelo `next/image`) vêm do estágio `native-deps`, que baixa a variante da arquitetura de destino respeitando o `package-lock.json`.
- Só o estágio final roda na arquitetura de destino. Ele ainda usa QEMU para `apk upgrade` e criação do usuário.
- O job de build tem `timeout-minutes: 60`, para uma trava não segurar a fila `release-main`.

Para validar localmente (a PR só constrói `amd64`):

```bash
docker build --platform linux/arm64 --build-arg NEXT_PUBLIC_GOOGLE_CLIENT_ID=teste ./frontend
docker build --platform linux/arm64 ./backend
```

Limitações: uma nova dependência com binário nativo fora do escopo `@img` precisa ser copiada também pelo estágio `native-deps`.

### Imagens de tags antigas (backfill)

Doze tags foram publicadas sem imagem no GHCR (`v0.1.0`, `v0.2.1`, `v1.0.0`, `v2.0.0`, `v3.0.0`, `v4.0.0`, `v4.0.1`, `v4.1.0`, `v6.0.0`, `v7.1.0`, `v8.6.0` e `v8.6.1`). O workflow `Backfill container images` ([backfill-images.yml](../../.github/workflows/backfill-images.yml)) reconstrói a imagem de uma delas a partir da própria tag.

- Disparo manual (`Actions` > `Backfill container images`), só a partir da `main`, com uma tag escolhida na lista fixa e aprovação do ambiente `image-backfill`. Cada tag tem a própria fila, então várias podem ficar aguardando aprovação ao mesmo tempo.
- Publica só `inventarium-front:<tag>` e `inventarium-back:<tag>`. Nunca publica `latest` (o webhook de deploy usa essa tag) e nunca sobrescreve uma imagem. Se uma execução anterior publicou só o frontend ou só o backend (por exemplo, por falha ao baixar dependências), basta disparar de novo: ele constrói apenas a imagem que falta. Se as duas já existem, a execução é recusada.
- Por padrão constrói só `linux/amd64`: os `Dockerfile` anteriores à `v8.6.2` ainda usam QEMU no `arm64`, o que travou a `v8.6.1`.
- O Trivy bloqueia segredos sempre e vulnerabilidades `HIGH`/`CRITICAL` nas dependências, a menos que `allow_vulnerabilities` seja marcado; nesse caso o relatório fica no artifact `trivy-backfill-<tag>` e a publicação é registrada como decisão explícita.
- Ao final confere as duas imagens com `docker buildx imagetools inspect` e troca, na GitHub Release, a frase "Não há imagem no GHCR para esta tag." por "Imagem reconstruída em AAAA-MM-DD a partir desta tag".
- A imagem é reconstruída hoje, com as camadas-base de hoje: não é byte a byte a de quando a tag foi criada. O rótulo `org.opencontainers.image.description` registra a data da reconstrução.

## Do merge à produção

```mermaid
flowchart TD
    pr["PR para main"]
    quality["Quality: lint, testes e cobertura"]
    scans["Semgrep, Trivy, CodeQL e ZAP"]
    merge["Merge em main"]
    release["Release versionada e imagens no GHCR"]
    deployProd["Deploy por webhook do Portainer<br/>+ smoke test"]
    monitor["Métricas, logs, traces e alertas<br/>Grafana e Discord"]

    pr --> quality --> scans --> merge --> release --> deployProd --> monitor
```

O `Test report` roda em paralelo ao deploy e não o bloqueia, de propósito: os mesmos testes já são obrigatórios no PR, e a branch precisa estar atualizada com a `main` para o merge.

## Pontos Ainda Manuais

| Ponto | Como está hoje |
| --- | --- |
| Deploy em VM | O job `deploy-production` aciona o webhook do Portainer a cada release. A release publica cada imagem como `vX.Y.Z` e `latest`; a stack usa `latest` e o webhook não recebe parâmetros. Sem o secret `PORTAINER_STACK_WEBHOOK_URL` ele é ignorado e o deploy segue manual. |
| Evidência de ambiente | O mesmo job faz um smoke test (`/actuator/health` da API e a página inicial) por até 5 minutos; ele não prova qual versão subiu. |
| Rollback | Manual, no Portainer, trocando `IMAGE_TAG` para a versão anterior. O procedimento está em [Deploy em Produção na OCI](./Deploy-em-Producao-OCI); ele não reverte migrações do banco. |
| Changelog | Escrito na própria PR (veja a seção acima). |
| Prazo do Dependabot | Os PRs do bot devem ser tratados em até 7 dias. |
| Vulnerabilidades abertas | O selo do README conta os alertas altos e críticos do code scanning; os do Dependabot são conferidos em Security → Dependabot. |

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-09-15 | Criação da página da esteira de CI/CD com visão atual e direção futura. |
| 1.1 | 2026-09-19 | Simplificação da esteira para publicar imagens somente em releases promovidas para main. |
| 1.2 | 2026-09-27 | Adoção de `main` como única branch de integração e entrega. |
| 1.3 | 2026-09-28 | Inclusão de lint, formatação, testes de backend, Semgrep, Trivy, SARIF e Code Scanning na esteira de PR. |
| 1.4 | 2026-09-28 | Documentação dos gates de PR, da política `HIGH`/`CRITICAL` do Trivy, da reconstrução na release e da consulta de SARIF, Code Scanning e artifacts. |
| 1.5 | 2026-09-28 | Execução de lint, testes e scans pesados condicionada aos arquivos alterados, preservando checks de processo e segredos em qualquer PR. |
| 1.6 | 2026-09-28 | Inclusão do changelog versionado e publicação de imagens GHCR multi-arquitetura (`amd64` e `arm64`). |
| 1.7 | 2026-11-14 | Correção da informação sobre testes do frontend (unitários e E2E já rodam na CI), registro da situação da cobertura e link para a Estratégia de Testes. |
| 1.8 | 2026-11-17 | Semgrep passa a ser bloqueante e a rodar em todo PR; actions fixadas por SHA, `cooldown` no Dependabot e `secrets` explícitos no workflow `Release`. |
| 1.9 | 2026-12-05 | Build das imagens sem compilação sob QEMU e limite de tempo no job de build. |
| 1.10 | 2026-12-05 | Resumo e artefatos de teste na CI e pacote de relatórios anexado a cada release. |
| 1.11 | 2026-12-15 | Atualizações do Dependabot agrupadas, lista das adiadas e rastreio do PR nas notas de release. |
| 1.12 | 2026-12-15 | `poi` 6 entra na lista das adiadas, junto do `poi-ooxml`. |
