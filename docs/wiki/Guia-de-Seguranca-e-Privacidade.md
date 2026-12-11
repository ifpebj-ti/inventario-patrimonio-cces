# Guia de Segurança e Privacidade

Este guia explica **como o Inventarium protege o sistema e os dados**, **o que cada pessoa deve fazer para ajudar** e **como os dados pessoais são tratados**. Ele descreve o que existe hoje (v8.8, dezembro de 2026), inclusive as limitações. Para detalhes técnicos, veja o [Guia de Boas Práticas de Desenvolvimento Seguro](./Guia-de-Boas-Praticas-de-Desenvolvimento-Seguro) e a [Modelagem de Ameaças](./Modelagem-de-Ameacas).

> **Situação deste documento.** Os itens marcados como **proposta** (base legal e prazos de retenção) foram redigidos pela equipe técnica e **precisam ser validados pela instituição** (Controladoria e encarregado de dados do IFPE) antes de serem tratados como política oficial.

## Sumário

1. [Quem é responsável](#1-quem-é-responsável)
- [Ameaças em resumo](#ameaças-em-resumo)
2. [Controles de segurança ativos](#2-controles-de-segurança-ativos)
3. [Boas práticas para quem usa o sistema](#3-boas-práticas-para-quem-usa-o-sistema)
4. [Boas práticas para administradores e gestores](#4-boas-práticas-para-administradores-e-gestores)
5. [Dados pessoais tratados](#5-dados-pessoais-tratados)
6. [Finalidade e base legal](#6-finalidade-e-base-legal-proposta)
7. [Compartilhamento com terceiros](#7-compartilhamento-com-terceiros)
8. [Retenção e descarte](#8-retenção-e-descarte)
9. [Direitos do titular e como exercê-los](#9-direitos-do-titular-e-como-exercê-los)
10. [Resposta a incidentes](#10-resposta-a-incidentes)
11. [Limitações conhecidas](#11-limitações-conhecidas)

---

## 1. Quem é responsável

| Papel | Quem | O que faz |
| --- | --- | --- |
| **Controlador** dos dados pessoais | Instituto Federal de Pernambuco (IFPE) — Campus Belo Jardim | Decide a finalidade e o prazo de guarda dos dados |
| **Encarregado** (canal de privacidade) | Titular da Controladoria do IFPE | Recebe pedidos de titulares e orienta sobre a LGPD |
| **Equipe do projeto** (desenvolvimento e operação) | Equipe do Inventarium, no [repositório do projeto](https://github.com/ifpebj-ti/inventario-patrimonio-cces) | Mantém o sistema, aplica as correções e opera a infraestrutura |

**Canais**

| Para quê | Canal |
| --- | --- |
| Pedidos e dúvidas sobre dados pessoais (LGPD), reclamações e incidentes que envolvam dados | E-mail **controladoria@reitoria.ifpe.edu.br**, ou a plataforma **Fala.BR** com o assunto **"Dados Pessoais – LGPD"**. Canais divulgados na [página de LGPD do IFPE](https://portal.ifpe.edu.br/acesso-a-informacao/protecao-de-dados-lgpd/) |
| Vulnerabilidades de segurança | Relato privado no GitHub (aba *Security > Report a vulnerability*), conforme o [SECURITY.md](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/SECURITY.md) |
| Dúvidas gerais sobre o projeto | Issues do repositório. **Não** coloque dados pessoais nem detalhes de falhas de segurança em issues, porque o repositório é público |

---

## Ameaças em resumo

**O que precisa ser protegido:** os dados dos bens (inclusive responsável e valor), os dados pessoais dos usuários, as sessões, a trilha de auditoria, os segredos de produção e a disponibilidade do sistema.

| Ameaça | Impacto | Mitigação |
| --- | --- | --- |
| Ver ou alterar dados de outro setor (BOLA/IDOR) | Vazamento e adulteração do patrimônio | Autorização no servidor em toda operação, com testes negativos |
| Roubo de sessão | Ações em nome de outra pessoa | HTTPS, CSP, sessão de 8 horas e logout que revoga o token |
| Força bruta no login por senha | Acesso de administrador | Bloqueio por usuário e limite por IP; contas de teste desligadas |
| Ataques web (SQL injection, XSS etc.) | Vazamento ou indisponibilidade | WAF em bloqueio, validação de entrada, consultas parametrizadas e varreduras |
| Excesso de requisições | Sistema fora do ar | Limite no WAF e no Nginx, alertas no Discord ([relatório de carga](./Relatorio-de-Testes-de-Carga)) |
| Planilha maliciosa ou enviada a quem não deve | Execução de fórmula ou vazamento | Validação do CSV, células de texto, destinatários só institucionais e limite de envios |
| Segredo ou dependência vulnerável | Comprometimento do ambiente | Secretlint, Trivy, Dependabot, CodeQL e Semgrep |
| Perda de dados | Inventários irrecuperáveis | Backup diário e restauração documentada |

A análise completa está na [Modelagem de Ameaças](./Modelagem-de-Ameacas), e as diretrizes de código no [Guia de Boas Práticas de Desenvolvimento Seguro](./Guia-de-Boas-Praticas-de-Desenvolvimento-Seguro).

---

## 2. Controles de segurança ativos

### 2.1 Identidade e acesso

| Controle | Como funciona |
| --- | --- |
| Login com Google | O navegador recebe um token do Google, e o **servidor o valida** (assinatura, validade, audiência e e-mail verificado) antes de emitir a sessão |
| Domínio institucional | Só contas dos domínios autorizados (por padrão `ifpe.edu.br`) criam o cadastro |
| Vínculo da conta | A conta é associada ao identificador do Google, e não apenas ao e-mail: outra conta com o mesmo e-mail é recusada |
| Login por senha | Existe só para a conta de administração do sistema e para contas de teste. A senha tem no mínimo 12 caracteres e é guardada com BCrypt |
| Bloqueio de tentativas | 5 erros seguidos em 15 minutos bloqueiam a conta por 15 minutos; o Nginx também limita as tentativas por IP |
| Sessão | Dura 8 horas. **Sair** encerra a sessão também no servidor, então um token copiado deixa de valer |
| Cookie da sessão | `Secure` em HTTPS e `SameSite=Lax` |
| Autorização por setor | Cada pessoa tem um cargo **em cada setor**. O servidor confere o cargo em toda leitura, alteração, exportação e envio; esconder o botão na tela não basta. Há testes que tentam acessar dados de outro setor e precisam ser recusados |
| Menor privilégio | Operador e Consulta não exportam a planilha, que traz responsável e valor dos bens |

#### Troca da senha local

A senha local existe só para a conta de administração do sistema e para as contas de teste. Quem entra pelo Google não tem senha no Inventarium. Por isso **não há tela nem rota para a própria pessoa trocar a senha**: é uma decisão de projeto, não uma lacuna.

A troca é um procedimento de operação:

1. Defina o novo valor de `SYSTEM_ADMIN_PASSWORD` (mínimo de 12 caracteres) e reinicie o backend. Ao subir, o servidor compara com a senha atual e, se for outra, grava o novo hash (BCrypt).
2. **Todas as sessões abertas da conta deixam de valer** no mesmo momento. É assim que se corta uma sessão roubada da conta de sistema, que a gestão não enxerga nem desativa. Reiniciar com a mesma senha não encerra nada.
3. Senha vazia **desliga** o login por senha e também encerra as sessões. Senha com menos de 12 caracteres não cria nem altera a conta; o backend só registra um erro no log.

Evidência nos testes automatizados (`backend/src/test/java/clp/inventory/auth`):

| Comportamento | Teste |
| --- | --- |
| Depois da troca, só a senha nova funciona | `SystemAdminLoginE2ETest.initializer_passwordRotation_onlyNewPasswordWorks` |
| A troca encerra todas as sessões da conta | `SessionRevocationE2ETest.systemAccountPasswordChange_endsEverySessionOfTheAccount` |
| Reiniciar com a mesma senha mantém as sessões | `SessionRevocationE2ETest.systemAccountStartup_withTheSamePassword_keepsSessions` |
| Senha vazia desliga o login e encerra as sessões | `SystemAdminLoginE2ETest.initializer_blankPassword_disablesPasswordLoginButKeepsAccount` e `SessionRevocationE2ETest.systemAccountPasswordLoginDisabled_endsItsSessions` |
| Senha curta não cria a conta | `SystemAdminLoginE2ETest.initializer_shortPassword_doesNotCreateAccount` |

### 2.2 Dados e arquivos

| Controle | Como funciona |
| --- | --- |
| Importação | Só CSV; o arquivo inteiro é validado e **ou entra por completo ou nada entra**; códigos únicos e valores validados |
| Exportação | Só administrador e gestor do setor; a planilha é XLSX com células de texto |
| Envio por e-mail | Só para endereços do domínio institucional e no máximo 10 envios por hora por pessoa |
| Auditoria | Registro de toda conferência, desfazer conferência, "não localizado" e edição do item, de cada exportação e envio de planilha, **inclusive os recusados**, dos atos sobre inventário e itens (criar, editar, excluir, finalizar, reabrir, incluir, remover, limpar e importar) e dos **atos administrativos** (setor, cargo, sala, alocação, papel de administrador e ativação de usuário), com o papel de quem agiu |

### 2.3 Rede e aplicação

| Controle | Como funciona |
| --- | --- |
| HTTPS | TLS 1.2 e 1.3; HTTP redireciona para HTTPS; certificado com renovação automática |
| HSTS | O navegador passa a exigir HTTPS por 1 ano, em todos os subdomínios |
| CSP | O navegador bloqueia scripts, frames e conexões fora da lista permitida; `frame-ancestors 'none'` impede que o site seja embutido em outro |
| Outros cabeçalhos | `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` e `Permissions-Policy` (câmera só para o próprio site) |
| CORS | A API só aceita chamadas da origem do sistema |
| WAF e Load Balancer (OCI) | Filtro de ataques comuns (SQL injection, XSS, path traversal, execução de comandos). Fica em **bloqueio** e todo o acesso web passa por ele ([ADR 0014](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/architecture/adr/0014-waf-em-modo-bloqueio.md)) |
| Endpoints internos | O Actuator não é público; o Swagger e o contrato da API só abrem para os IPs de administração |
| Logs de acesso | O Nginx registra sem corpo, sem cabeçalhos e sem token |

### 2.4 Código, dependências e entrega

| Controle | Como funciona |
| --- | --- |
| Segredos | Nunca no repositório: variáveis de ambiente e cofre de segredos; Secretlint e Trivy barram vazamentos |
| Análise estática | Semgrep e CodeQL em cada PR; Semgrep bloqueia o merge |
| Dependências e imagens | Dependabot e Trivy; achados `HIGH` e `CRITICAL` bloqueiam a entrega. Hoje não há alerta alto ou crítico aberto |
| Teste dinâmico | OWASP ZAP: scan ativo da API toda semana e nos PRs de backend, e scan passivo em produção a cada release |
| Entrega rastreável | Todo PR tem issue vinculada, e as imagens de produção usam a tag da release (permite voltar para uma versão anterior) |
| Infraestrutura | SSH só por chave e a partir de IPs autorizados; Portainer só para IPs de administração; a máquina de observabilidade não tem IP público; backups em bucket privado |

---

## 3. Boas práticas para quem usa o sistema

- Entre sempre pelo endereço oficial: <https://inventariumifpe.me>. Confira o cadeado no navegador.
- **Saia ao terminar**, principalmente em computador compartilhado ou de laboratório.
- O sistema **nunca** pede nem guarda a senha da sua conta Google: quem a digita é você, na janela do próprio Google. Esqueceu ou desconfia que vazou? Recupere ou troque a senha **na conta Google** e ative a verificação em duas etapas. Desconfie de qualquer tela ou mensagem que peça essa senha.
- Use a sua própria conta. Cada conferência fica registrada com o nome de quem a fez.
- Trate a planilha exportada como documento interno: ela traz responsável e valor dos bens. Não a envie por aplicativos pessoais, não a deixe em pastas compartilhadas abertas e apague as cópias que não precisa mais.
- Mantenha o navegador e o sistema operacional atualizados e proteja o celular com bloqueio de tela, porque a sessão fica aberta por até 8 horas.
- Se notar um acesso que você não fez, um dado que não deveria ver ou qualquer comportamento estranho, avise a equipe e o gestor do seu setor.

## 4. Boas práticas para administradores e gestores

- **Menor privilégio:** dê a cada pessoa o cargo mínimo que o trabalho exige. Use *Consulta* para quem só acompanha e *Operador de Campo* para quem só confere itens.
- **Revise os acessos** periodicamente (em *Setores > Usuários associados*) e retire quem mudou de função. Desative as contas de quem saiu da instituição.
- Conceda o perfil **Administrador** a poucas pessoas e confira a lista em *Usuários*.
- **Contas de teste:** em produção, mantenha desligadas as contas `teste.*` (deixe as senhas de teste vazias), porque o gestor de teste vê nome e e-mail dos usuários ativos.
- **Senha da conta de administração:** use uma senha longa e única, guardada em gerenciador de senhas, e troque-a quando alguém que a conhecia deixar a equipe.
- Antes de **exportar ou enviar** uma planilha, confira o destinatário. O envio só chega a e-mails institucionais, mas a pessoa errada do IFPE continua sendo um vazamento.
- Finalize o inventário apenas depois de conferir tudo: pela interface não há como reabrir.
- Ao incluir novas pessoas em um setor, confirme a identidade e o setor correto.

---

## 5. Dados pessoais tratados

O Inventarium trata poucos dados pessoais, concentrados nas pessoas que operam o sistema. Os dados dos bens (código, descrição, valor, sala) não são dados pessoais, **mas o campo "responsável" pode identificar uma pessoa ou um setor**, e as observações são texto livre.

| Dado | De quem | Onde fica | Para quê |
| --- | --- | --- | --- |
| Nome | Usuários | Tabela de usuários | Identificar quem opera e quem fez cada ação |
| E-mail institucional | Usuários | Tabela de usuários | Login, identificação e contato |
| Identificador da conta Google | Usuários | Tabela de usuários | Vincular o login à pessoa certa |
| Hash da senha (BCrypt) | Só da conta de administração e das de teste | Tabela de usuários | Login por senha |
| Situação da conta (ativa, administrador) | Usuários | Tabela de usuários | Controle de acesso |
| Cargo e setor | Usuários | Tabela de alocações | Autorização por setor |
| Autor de cada ação | Usuários | Auditoria de itens e de inventários | Rastreabilidade e responsabilização |
| Criador do inventário | Usuários | Inventário | Rastreabilidade |
| E-mail do destinatário da planilha | Quem recebe a planilha | Auditoria de inventários | Registrar para quem a planilha foi enviada |
| Responsável (carga) do bem | Servidores | Item | Controle patrimonial |
| Observações | Quem escreve e terceiros citados | Item | Registro da conferência (texto livre: **não** escreva dados pessoais nele) |
| Tokens revogados (identificador do token) | Usuários | Tabela de tokens revogados | Encerrar sessões no logout |

**Não são coletados:** CPF, telefone, endereço, localização, fotos, dados bancários ou dados pessoais sensíveis (como saúde, religião ou biometria). O sistema não usa cookies de publicidade nem de rastreamento: o único cookie que ele grava é o da sessão (a janela de login do Google pode gravar os cookies do próprio Google).

### Quem pode acessar cada tipo de dado

| Dado | Quem acessa pelo sistema | Observação |
| --- | --- | --- |
| Nome e e-mail dos usuários | A própria pessoa, administradores e gestores de setor | O gestor precisa da lista para alocar pessoas |
| Cargo e setor | A própria pessoa, administradores e gestores | |
| Identificador do Google, hash de senha e tokens revogados | Ninguém | Só a equipe técnica, no banco |
| Responsável, valor e observações dos itens | Quem tem leitura no setor (Consulta, Operador, Gestor) e administradores | |
| Planilha exportada ou enviada | Administradores e gestor do setor | Operador e Consulta não exportam |
| Auditoria de itens | Quem tem leitura no setor e administradores | Traz o identificador de quem agiu |
| Auditoria de inventários e administrativa (inclui e-mail do destinatário) | Ninguém pela interface | Só a equipe técnica, no banco |
| Logs de acesso (endereço IP) e métricas | Equipe de operação, no Grafana com login | |
| Backups | Equipe de operação | Bucket privado |

Para testes, use dados fictícios: as contas de teste trabalham em um setor próprio, com itens inventados.

**Minimização.** Os dados são os necessários para entrar, autorizar e rastrear. As permissões limitam quem vê o campo "responsável" e a planilha exportada.

---

## 6. Finalidade e base legal (proposta)

| Tratamento | Finalidade | Base legal proposta (LGPD, art. 7º) |
| --- | --- | --- |
| Cadastro e login de usuários | Autenticar e autorizar quem opera o inventário | Execução de políticas públicas e de atribuição legal da instituição (inciso III) |
| Auditoria de ações | Rastreabilidade e responsabilização na gestão patrimonial | Cumprimento de obrigação legal ou regulatória e políticas públicas (incisos II e III) |
| Responsável pelo bem | Controle patrimonial do IFPE | Cumprimento de obrigação legal ou regulatória (inciso II) |
| Envio da planilha por e-mail | Entregar o resultado ao servidor autorizado | Execução de políticas públicas (inciso III) |

Os dados são usados **apenas** para a gestão patrimonial do IFPE e **não são vendidos** nem usados para publicidade. A escolha final da base legal é da instituição.

---

## 7. Compartilhamento com terceiros

| Terceiro | O que recebe ou faz | Observação |
| --- | --- | --- |
| **Google** (login) | O Google autentica a pessoa. O sistema recebe nome, e-mail e identificador da conta | O Google trata os dados conforme a política dele, e o IFPE não controla isso |
| **Google/Gmail** (e-mail) | O envio da planilha usa o servidor SMTP do Gmail: o e-mail do destinatário e o anexo passam por ele | A planilha tem responsável e valor dos bens |
| **Oracle Cloud (OCI)** | Hospeda a aplicação, o banco de dados, os backups, o Load Balancer e o WAF | Os dados ficam na infraestrutura contratada pelo projeto |
| **GitHub** | Guarda o código, a esteira e as imagens | Não recebe dados de inventário nem de usuários; aparecem apenas os nomes de quem commita |

Os dados **não** são compartilhados com anunciantes nem vendidos. A equipe técnica acessa o banco e os logs só para operar o sistema.

---

## 8. Retenção e descarte

O que está **configurado hoje**:

| Dado | Retenção atual |
| --- | --- |
| Banco de dados da aplicação (usuários, inventários, itens, auditoria) | **Sem prazo**: nada é apagado automaticamente. Contas são desativadas, não excluídas, para preservar o histórico |
| Backups do banco | 7 dias na máquina e 30 dias no bucket privado |
| Logs da aplicação (Loki) | 7 dias |
| Traces (Tempo) | 3 dias |
| Métricas (Prometheus) | 15 dias |
| Logs do WAF | 30 dias |
| Logs do Nginx e do Docker | Sem política de rotação definida no repositório |
| Sessões (JWT) | 8 horas |

**Proposta, a validar pela instituição:**

- Definir com a Controladoria quanto tempo o histórico de inventários e de auditoria deve ser mantido, seguindo a tabela de temporalidade do IFPE, quando existir.
- Para quem deixou a instituição: manter a conta **desativada** pelo tempo do histórico e, depois, **anonimizar** nome e e-mail, preservando a auditoria.
- Definir rotação para os logs do Nginx e do Docker.

O sistema ainda **não tem rotina automática** de anonimização ou exclusão. Hoje isso seria feito manualmente pela equipe técnica, a pedido da instituição.

---

## 9. Direitos do titular e como exercê-los

A LGPD (art. 18) garante à pessoa, entre outros direitos, **saber** quais dados são tratados, **corrigir** dados incorretos, pedir **anonimização ou eliminação** quando cabível, e obter informação sobre o **compartilhamento**.

**Como pedir:** pelo canal oficial do IFPE (seção 1): e-mail da Controladoria ou Fala.BR com o assunto **"Dados Pessoais – LGPD"**. Informe seu nome e seu e-mail institucional e descreva o pedido. Não use issues do GitHub para isso.

**O que a equipe técnica faz depois que a instituição autoriza:**

| Pedido | O que é possível hoje |
| --- | --- |
| Saber quais dados existem | Consulta manual ao banco, feita pela equipe técnica |
| Corrigir nome ou e-mail | Atualização manual |
| Eliminar ou anonimizar | A conta pode ser **desativada** na hora. A anonimização do histórico é manual e depende de decisão da instituição, porque a auditoria patrimonial precisa ser preservada |
| Revogar o acesso | O administrador remove a pessoa dos setores ou desativa a conta |

Não existe, hoje, uma tela de autoatendimento para o titular. A instituição deve responder aos pedidos dentro dos prazos da LGPD.

---

## 10. Resposta a incidentes

Exemplos de incidente: acesso de uma pessoa a dados de outro setor, vazamento de planilha, credencial ou segredo exposto, vulnerabilidade explorada, perda de um dispositivo com sessão aberta.

| Etapa | O que fazer |
| --- | --- |
| 1. Avisar | Quem notar avisa o gestor do setor e a equipe técnica. **Vulnerabilidades** vão pelo canal privado do GitHub ([SECURITY.md](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/SECURITY.md)); nunca em issue pública |
| 2. Conter | Limitar a exposição: desativar a conta envolvida, remover o acesso ao setor, encerrar sessões e, se for segredo, **revogá-lo e trocá-lo** (apagar o commit não basta) |
| 3. Preservar evidências | Guardar logs, horários e a lista de contas e dados afetados |
| 4. Avaliar | Identificar quais dados e quais pessoas foram atingidos, a causa e a extensão |
| 5. Comunicar | Informar o encarregado (Controladoria do IFPE). Se houver risco relevante às pessoas, cabe à instituição comunicar a ANPD e os titulares, conforme o art. 48 da LGPD e a regulamentação da ANPD |
| 6. Corrigir | Corrigir a causa, com teste de regressão, e publicar pela esteira normal |
| 7. Registrar | Anotar o que houve, o que foi feito e as ações preventivas, e registrar a correção no `CHANGELOG.md` |

A equipe tem como meta confirmar o recebimento de um relato em até 5 dias úteis e corrigir falhas críticas e altas na sprint seguinte à classificação ([SECURITY.md](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/SECURITY.md)). Trata-se de um projeto acadêmico, sem garantia contratual.

---

## 11. Limitações conhecidas

Esta lista é honesta de propósito: é o que a equipe sabe que ainda **não** está resolvido.

| Limitação | Efeito | Situação |
| --- | --- | --- |
| O cookie de sessão não é `HttpOnly` (o frontend o lê) | Um script malicioso, se conseguisse rodar na página, poderia ler a sessão | A CSP reduz esse risco; mudar para cookie `HttpOnly` exige alterar o fluxo de login |
| A CSP permite `'unsafe-inline'` em scripts e estilos | Reduz a proteção contra XSS | Exige mudança no Next.js para usar `nonce` |
| Sem autenticação multifator no Portainer | Quem passar da allowlist e acertar a senha controla o Docker | Mitigado pela allowlist de IPs |
| O usuário do banco usado pela aplicação tem privilégios amplos | Uma falha de SQL teria alcance maior | Pendente criar um usuário restrito |
| A conexão da aplicação com o banco não usa TLS | Tráfego em claro dentro da rede interna da VM | Pendente avaliar |
| Telemetria interna (Loki, Tempo, Prometheus) sem autenticação | Quem dominar a VM da aplicação lê os logs | Protegida por regra de rede; a VM de observabilidade não tem IP público |
| Sem limite explícito de linhas na importação | Só vale o limite padrão do Spring para o tamanho do arquivo | Pendente |
| Nenhum teste prova que valores iniciados por `=` na exportação não viram fórmula | Risco baixo, porque as células são de texto | Pendente o teste |
| Sem rotina de anonimização e exclusão | Dados ficam sem prazo | Depende da definição de prazos pela instituição |
| Backups sem criptografia adicional do lado do projeto | Dependem da proteção do bucket privado | Aceito por ora |
| Sem teste de invasão manual e sem relatório de impacto à proteção de dados (RIPD) | Falta validação independente | Recomendado antes de ampliar o uso |
| Base legal, prazos e contato do encarregado ainda não validados formalmente pela instituição | Este guia é proposta nesses pontos | Depende da Controladoria |

---

## Tratamento dos alertas do Code Scanning

Situação em 08/12/2026 (issue #365). Cada alerta é corrigido ou tem o motivo registrado aqui e na própria aba *Security*. Rever esta tabela quando a premissa de um item mudar.

| Alerta | Tratamento | Motivo |
| --- | --- | --- |
| CodeQL `js/incomplete-multi-character-sanitization` (alto) | Corrigido | A remoção de comentários HTML do corpo do PR repete até estabilizar, com teste |
| CodeQL `java/spring-disabled-csrf-protection` (alto) | Falso positivo | A API não tem sessão e autentica só pelo cabeçalho `Authorization: Bearer` (`SecurityFilter`), que o navegador não envia sozinho; nenhum endpoint autentica por cookie. **Se isso mudar (por exemplo, token em cookie, #213), a proteção CSRF precisa ser ligada** |
| CodeQL `actions/untrusted-checkout` (alto) | Falso positivo | O contexto privilegiado (`release.yml`, `pull_request_target`) só roda com o PR **já mergeado** e faz checkout da tag criada a partir da `main`. Em PR aberto o mesmo workflow reutilizável é chamado por `security-scans.yml` com o gatilho `pull_request`, sem publicar imagem |
| Trivy `CVE-2026-118259` (opentelemetry-api) | Corrigido | OpenTelemetry fixado em 1.67.0 no `build.gradle` |
| Trivy `CVE-2024-47764` (cookie) | Corrigido | `cookie` do `nookies` fixado em 0.7.2 por `overrides` |
| ZAP `10037` (`X-Powered-By`) | Corrigido | O Nginx esconde o cabeçalho do upstream (vale após `deploy-nginx.sh`) |
| ZAP `10055` (CSP com `unsafe-inline`, médio) | Aberto, risco aceito por ora | O Next.js exige scripts em linha; a solução é CSP com nonce no frontend (#214). Os demais itens da CSP continuam impostos |
| ZAP `90004` (COEP ausente) | Risco aceito | `require-corp` bloquearia o iframe do Login com Google e as fontes externas. O isolamento que ele daria não é usado pela aplicação |
| ZAP `90004` (CORP ausente, scan ativo) | Falso positivo | O scan ativo roda sem o Nginx; em produção a API envia `Cross-Origin-Resource-Policy: same-site` |
| ZAP `100000` e `90022` (erro 500) | Aberto | Corrigir no backend (#370) |
| ZAP `10096` (timestamp) e `100001` (content-type) | Falso positivo | Os valores vêm do contrato OpenAPI e as respostas apontadas são da raiz e do Swagger UI, restrito em produção aos IPs de administração |

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-12-06 | Criação do guia, com o estado da v8.6.4. Base legal e prazos de retenção em forma de proposta. |
| 1.1 | 2026-12-08 | Resumo das ameaças, quem acessa cada dado e orientação sobre a senha da conta Google. |
