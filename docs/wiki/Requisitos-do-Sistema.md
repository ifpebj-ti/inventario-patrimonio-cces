# Requisitos do Sistema

Esta página consolida os requisitos do Inventarium a partir das issues, da documentação e da direção atual do produto. O GitHub Project e as issues continuam sendo a fonte operacional de prioridade e andamento.

## Escopo e Legenda

- **Implementado:** disponível no código atual.
- **Planejado:** requisito aprovado para evolução, mas ainda não entregue.
- **Fora de escopo:** não deve orientar novas implementações.

> A geração de QR Codes e etiquetas em PDF existe no código legado, mas está **fora de escopo** para o produto alvo. Ela não deve ser tratada como requisito funcional nem receber evolução sem nova decisão da equipe.

## Requisitos Funcionais

### RF-01 — Autenticação institucional

**Como** usuário do IFPE, **quero** entrar com minha conta Google, **para** acessar apenas os recursos do Inventarium autorizados para mim.

**Situação:** Implementado.

**Critérios de aceite:**

- O sistema deve aceitar um ID token emitido pelo Google e validá-lo no backend.
- O sistema deve criar a conta local no primeiro acesso e reutilizá-la nos acessos seguintes.
- O sistema deve rejeitar token inválido, expirado, com audiência incorreta ou e-mail não verificado.
- Quando configurado, o sistema deve recusar novos usuários fora de `GOOGLE_ALLOWED_DOMAINS`.

### RF-02 — Gestão de inventários

**Como** usuário autenticado, **quero** criar, consultar, editar e excluir meus inventários, **para** organizar o levantamento patrimonial sob minha responsabilidade.

**Situação:** Implementado.

**Critérios de aceite:**

- O nome do inventário deve ser obrigatório.
- Um usuário não pode criar dois inventários com o mesmo nome.
- O usuário deve visualizar apenas os inventários que lhe pertencem até que a autorização por setor seja implementada.
- Edição e exclusão devem exigir autenticação e ownership do inventário.

### RF-03 — Importação e gestão de itens

**Como** responsável por um inventário, **quero** importar e administrar itens por planilha, **para** reduzir o cadastro manual dos bens patrimoniais.

**Situação:** Implementado.

**Critérios de aceite:**

- O sistema deve aceitar a planilha no formato documentado e informar linhas inválidas.
- O código patrimonial deve ser obrigatório e não pode se repetir no mesmo inventário.
- Valores monetários inválidos ou negativos devem ser rejeitados.
- O usuário deve poder consultar, editar, remover e registrar observações sobre os itens autorizados.

### RF-04 — Leitura de código de barras para conferência patrimonial

**Como** usuário em campo, **quero** ler o código de barras de um patrimônio pela câmera ou por leitor compatível, **para** localizar o item rapidamente e registrar sua conferência sem digitação manual.

**Situação:** Implementado. Câmera, leitor que se comporta como teclado e busca manual; a câmera física é conferida manualmente.

**Critérios de aceite:**

- A interface deve permitir iniciar e encerrar a leitura com feedback claro sobre a permissão de câmera.
- O sistema deve aceitar leitura por câmera e por entrada de leitor que se comporte como teclado.
- Após uma leitura válida, o sistema deve localizar o item pelo código patrimonial e exibir seu inventário, situação e dados essenciais.
- Quando o código não for encontrado, o sistema deve informar o resultado sem alterar dados.
- A conferência deve registrar data, usuário e resultado; no modelo alvo, também setor de origem e setor responsável.
- Falhas de câmera, código ilegível ou ausência de permissão devem oferecer alternativa de busca manual.

### RF-05 — Validação e acompanhamento de itens

**Como** responsável por um inventário, **quero** marcar itens como conferidos e acompanhar pendências, **para** saber o andamento do levantamento patrimonial.

**Situação:** Implementado parcialmente. A conferência e a validação parcial entre setores existem; falta o fluxo para confirmar ou rejeitar a pendência.

**Critérios de aceite:**

- A validação deve alterar o estado atual do item e registrar a data da validação.
- A tela deve distinguir itens validados de itens pendentes.
- Nenhum usuário não autorizado pode validar item de outro usuário; no modelo alvo, a regra deve considerar setor e perfil.
- Validações realizadas em outro setor devem gerar pendência, e não confirmar automaticamente o item.

### RF-06 — Exportação de dados patrimoniais

**Como** responsável por um inventário, **quero** exportar seus dados em planilha, **para** prestar contas e realizar análises externas.

**Situação:** Implementado.

**Critérios de aceite:**

- A exportação deve conter os dados dos itens do inventário autorizado.
- O arquivo deve preservar valores e textos de forma compatível com planilhas comuns.
- A exportação deve aplicar proteção contra injeção de fórmulas.

### RF-07 — Organização, setores, perfis e permissões

**Como** administrador, **quero** administrar organizações, setores, perfis e permissões, **para** estruturar o acesso institucional ao sistema.

**Situação:** Implementado parcialmente. Setores, perfis, permissões, salas e alocação de usuários existem; não há cadastro de organizações nem hierarquia de setores.

**Critérios de aceite:**

- Deve ser possível cadastrar e manter organizações, setores e a hierarquia opcional de setores.
- Deve ser possível associar um usuário a setor e perfil.
- Perfis devem possuir permissões granulares sem duplicidade.
- Antes de tornar setor e perfil obrigatórios, a migração deve preservar usuários já existentes.

### RF-08 — Autorização por setor e tratamento de pendências

**Como** gestor de setor, **quero** que inventários e itens sejam protegidos por setor e permissões, **para** impedir acesso indevido e resolver conferências entre setores.

**Situação:** Implementado parcialmente. Inventários e itens são protegidos por setor e permissão; falta confirmar ou rejeitar a pendência entre setores.

**Critérios de aceite:**

- Todo inventário deve pertencer a um setor, além de manter seu usuário criador rastreável.
- Listagens e operações devem filtrar recursos pelo setor, exceto permissões administrativas explícitas.
- O sistema deve registrar validações entre setores com item, usuário, setores envolvidos, data, tipo e estado.
- O setor responsável deve poder confirmar ou rejeitar a pendência.

### RF-09 — Auditoria de tombamentos e validações

**Como** gestor ou auditor autorizado, **quero** consultar quem tombou, validou ou registrou uma pendência para cada patrimônio e em qual momento, **para** manter rastreabilidade e prestar contas sobre o levantamento patrimonial.

**Situação:** Implementado parcialmente. Os eventos de auditoria são gravados e consultados por item ou por setor; faltam os filtros por inventário, usuário, período e tipo de evento.

**Critérios de aceite:**

- Cada tombamento, validação, validação parcial ou resolução de pendência deve gerar um evento de auditoria imutável.
- O evento deve registrar o item afetado, o inventário de contexto, o usuário que executou a ação, data e hora, tipo do evento e estado resultante.
- Quando aplicável, o evento deve registrar o setor de origem do usuário e o setor responsável pelo patrimônio.
- A consulta de auditoria deve permitir filtrar ao menos por patrimônio, inventário, usuário, setor, período e tipo de evento.
- O histórico não deve ser apagado ou sobrescrito quando o estado atual do item for alterado posteriormente.
- A visualização do histórico deve respeitar as mesmas regras de autorização por setor e perfil dos demais recursos patrimoniais.

## Requisitos Não Funcionais

| ID | Requisito | Critérios de aceite | Situação |
| --- | --- | --- | --- |
| RNF-01 | Arquitetura web | Frontend em Next.js, API REST em Spring Boot e PostgreSQL devem compor a solução. | Implementado |
| RNF-02 | Evolução segura do banco | Todo schema deve ser criado ou alterado por changesets Liquibase revisáveis. | Implementado |
| RNF-03 | Segurança de autenticação | Rotas protegidas devem exigir JWT válido; o backend deve validar o ID token Google. | Implementado |
| RNF-04 | Segurança de autorização | O backend deve validar ownership; a evolução deve validar também setor e perfil. | Implementado |
| RNF-05 | Proteção de segredos | Credenciais não podem ser versionadas; ambientes devem usar variáveis protegidas. | Implementado |
| RNF-06 | Qualidade contínua e segurança | PRs para `main` devem executar validação de commits, Secretlint, lint do frontend, formatação e testes existentes do backend, Semgrep e scans Trivy aplicáveis. Achados de Semgrep e Trivy devem ser publicados em SARIF na aba Security → Code scanning. | Implementado |
| RNF-07 | Rastreabilidade | Cada entrega deve ser associável a issue, branch, PR, tag e release quando aplicável. | Implementado |
| RNF-08 | Entrega reprodutível | Imagens de produção devem usar tag de release imutável e permitir rollback para versão anterior. | Implementado operacionalmente |
| RNF-09 | Observabilidade e operação | Deploy, smoke test, backup, logs e alertas devem possuir procedimento documentado; automação completa é evolução futura. | Implementado |
| RNF-10 | Usabilidade em campo | A leitura de código deve ter retorno claro, alternativa manual e funcionamento em navegadores móveis compatíveis. | Implementado |
| RNF-11 | Desempenho sob carga | Nas operações de leitura, p95 das respostas atendidas abaixo de 1,5 s e falhas abaixo de 1% até 15 req/s; acima dos limites de borda, o excesso recebe 429 sem erros 5xx. Verificado no [Relatório de Testes de Carga](./Relatorio-de-Testes-de-Carga). | Atendido em 2026-12-08 |

## Fora de Escopo

- Geração de QR Codes e etiquetas em PDF.
- Substituição completa de sistemas institucionais como SUAP ou SIPAC.
- Fluxos financeiros, contábeis, de baixa ou transferência formal de patrimônio.
