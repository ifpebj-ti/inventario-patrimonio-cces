# inventory

Contrato de autenticação abaixo. Setor, usuário, cargo e permissão estão documentados em
`docs/wiki/API-Setor-Perfil-e-Permissoes.md`.

# - Documentação da API (Swagger / OpenAPI)

Todos os endpoints estão documentados com OpenAPI 3 (springdoc), com descrição, permissão exigida, corpos de
requisição/resposta com exemplos e os códigos de erro de cada rota.

| URL | O que é |
|---|---|
| `/swagger-ui.html` | Swagger UI, para ler e testar a API |
| `/v3/api-docs` | Contrato OpenAPI em JSON (serve para gerar clientes) |

Com o backend local: <http://localhost:8080/swagger-ui.html>. As duas rotas são públicas; os endpoints em si
continuam protegidos. Para testar os autenticados, faça `POST /auth/login` (conta de sistema) ou `POST /auth/google`,
copie o `token` da resposta e cole no botão **Authorize** (só o JWT, sem o prefixo `Bearer`).

`SWAGGER_ENABLED=false` desliga as duas rotas (padrão: ligado). A configuração global fica em
`config/OpenApiConfig.java`; as descrições ficam nas anotações (`@Operation`, `@ApiResponse`) dos controllers e
nas `@Schema` dos DTOs. Ao criar um endpoint, anote-o no mesmo padrão. Os records de `dto/doc` existem só para
documentar corpos que o código lê como `Map` ou entidade e não são usados em runtime.

# - Autenticação

O login com Google é o jeito de entrar dos usuários comuns e a **única forma de um usuário ser criado**:
não há cadastro nem pré-cadastro pela API. Quem entra pela primeira vez nasce **sem alocação** e sem ser administrador,
ou seja, sem acesso; um administrador (ou o gestor do setor) o aloca em um setor com um cargo depois. Usuário nunca é excluído, só desativado
(`PATCH /users/{id}/deactivate`, só administrador): uma conta desativada não consegue entrar nem manter a sessão
aberta. Não há senha local para esses usuários, verificação de e-mail própria nem recuperação de senha. A exceção é a **conta de sistema** (admin),
que entra por usuário e senha — veja "Conta de sistema" abaixo.

O backend recebe o **ID token** que o Google Identity Services entrega ao frontend, valida a
assinatura contra o JWKS do Google mais os claims `iss`, `aud`, `exp` e `email_verified`, e
devolve o JWT da própria aplicação (HS256, 24h). Sem redirect, sem sessão e sem client secret —
o fluxo de ID token usa apenas o client id, que é público.

Os endpoints de autenticação são `POST /auth/google`, `POST /auth/login` (só conta de sistema) e
`GET /auth/me`.

## Configuração

| Variável | Descrição |
|---|---|
| `SECURITY_TOKEN_SECRET` | Obrigatória. Chave de assinatura do JWT. Gere com `openssl rand -hex 32`. |
| `GOOGLE_OAUTH_CLIENT_ID` | Client id do tipo *Web application*. Vazio faz `/auth/google` responder 500. |
| `GOOGLE_ALLOWED_DOMAINS` | Domínios que podem criar conta. Vazio libera qualquer um. |

Copie `.env.example` da raiz para `.env` (ignorado pelo git) e preencha.

`GOOGLE_ALLOWED_DOMAINS` é uma lista separada por vírgula em que cada entrada casa com o domínio
**e seus subdomínios**: `ifpe.edu.br` já cobre `@ifpe.edu.br`, `@discente.ifpe.edu.br` e
`@docente.ifpe.edu.br`. A verificação é a porta de entrada, aplicada só na criação da conta.

O mesmo valor precisa chegar ao frontend como `NEXT_PUBLIC_GOOGLE_CLIENT_ID`. O Next inlina essa
variável no bundle **durante o build**, então ela vai como build arg no `docker-compose.yml`, e
trocar o client id exige `docker compose build inventarium-front` — só subir de novo não basta.

No Google Cloud Console, em *APIs & Services → Credentials → OAuth 2.0 Client ID* do tipo
**Web application**, liste as origens do frontend em **Authorized JavaScript origins**
(`http://localhost:3000` e a de produção). **Não** configure redirect URI: este é o fluxo de
ID token, não o de authorization code.

## Contrato

`POST /auth/google` — sem autenticação, sem header `Authorization`.

```json
{ "credential": "<ID token do Google>" }
```

Resposta 200:

```json
{ "token": "<JWT da aplicação, 24h>",
  "user": { "id": 2, "name": "Aluno", "email": "aluno@discente.ifpe.edu.br" } }
```

| Status | Corpo | Quando |
|---|---|---|
| 400 | `Missing Google credential` | corpo ausente ou `credential` vazio |
| 401 | `Invalid Google token` | assinatura, `iss`, `aud`, `exp`, `email_verified` ou domínio recusados |
| 500 | erro padrão do Spring | `GOOGLE_OAUTH_CLIENT_ID` não configurado |

A mensagem de 401 é única de propósito: distinguir os motivos revelaria quais e-mails existem e
qual verificação falhou. O frontend classifica pelo status, nunca pelo texto do corpo — e trata
o 500 como "serviço indisponível", não como conta recusada.

`GET /auth/me` devolve o DTO de sessão do token: `{ id, name, email, administrator, sectorIds,
allocations }`, em que cada alocação traz o cargo do usuário no setor e as permissões dele. Ele não serializa a entidade `User` nem expõe campos internos de autenticação.

## Criação de conta

Quem entra pela primeira vez tem a conta criada na hora, **sem alocação e sem ser administrador**, desde que o
domínio do e-mail esteja permitido; um administrador (ou o gestor do setor) o aloca em setores com um cargo depois. O Google prova a posse da caixa: o
`GoogleTokenProvider` recusa qualquer token com `email_verified: false`.

O usuário é localizado pelo e-mail normalizado em minúsculas. A migration `3.0.xml` acrescenta
um índice único sobre `lower(email)`, impedindo duplicidade por diferença entre maiúsculas e minúsculas.

A coluna `google_id` guarda o `sub` verificado do Google, e nos acessos seguintes o `sub` precisa coincidir com o
registrado. O banco permite `google_id` nulo apenas para a conta de sistema (migration `6.0.xml`, que removeu o
antigo pré-cadastro e a coluna `pending_google_login`).

## Conta de sistema

Uma conta (`admin` por padrão) que entra por usuário e senha, sem Google, e é sempre
administradora (`is_administrator`). Serve para o primeiro acesso e para alocar e dar cargo aos usuários do Google.

- A senha vem do `.env` (`SYSTEM_ADMIN_PASSWORD`), **sem valor padrão**: o repositório é público.
  O identificador de login vem de `SYSTEM_ADMIN_USERNAME` e é gravado na coluna `email`.
- No boot, o backend cria a conta (ou atualiza o hash) a partir dessas variáveis. Trocar a senha é
  trocar a variável e reiniciar. Senha vazia **desliga** o login por senha (a conta e o papel de
  administrador ficam, só o hash é apagado). Senha com menos de 12 caracteres é recusada e a conta não é
  criada nem alterada.
- A conta de sistema nunca entra pelo Google.
- A conta não aparece em `GET /users` nem em `GET /sectors/{id}/users`, e `PATCH /users/{id}/administrator`
  e a alocação em setor respondem `404` para ela. Ninguém altera o próprio papel de administrador (`409`), e como
  quem age é sempre um administrador ativo e diferente do alvo, o sistema nunca fica sem administrador.
- `/roles` (CRUD de cargos) só o administrador altera; o gestor (cargo com `MANAGE_SECTOR` em algum setor) lê a lista
  para escolher o cargo ao alocar alguém, mas só atribui cargos sem permissão de gestão. `/permissions` é somente
  leitura: uma permissão nova não se cria pela API, entra por migration do Liquibase.

`POST /auth/login` — sem autenticação.

```json
{ "username": "admin", "password": "<SYSTEM_ADMIN_PASSWORD>" }
```

Resposta 200: a mesma do `POST /auth/google` (`{ token, user }`).

| Status | Corpo | Quando |
|---|---|---|
| 400 | `Missing credentials` | corpo ausente ou `username`/`password` vazios |
| 401 | `Invalid credentials` | usuário inexistente, senha errada ou login por senha desligado |

| 429 | `Too many attempts` | limite de tentativas estourado (veja abaixo); vem com o cabeçalho `Retry-After` em segundos |

A mensagem de 401 é única de propósito, igual ao `/auth/google`.

### Limite de tentativas

O login por senha tem duas camadas contra força bruta:

- **Backend, por usuário** (contador **em memória**: a aplicação roda numa instância e reiniciar o
  backend zera os contadores): 5 falhas em 15 min bloqueiam aquele usuário por 15 min, de qualquer IP.
  Usuário inexistente conta igual, então a resposta não revela quais usuários existem.
- **Nginx, por IP, só no `/auth/login`**: freio de taxa (zona `auth`, 10 requisições por minuto com
  rajada de 10; passou disso, `429` até o ritmo cair). Não é bloqueio de 15 min: limita a velocidade de
  quem tenta. Ver `infra/nginx/app-vm/sites-tls/21-api.conf`. O `/auth/google` e o `/auth/me` ficam só na
  zona geral do Nginx (20 req/s), sem limite de tentativas.
- Durante o bloqueio por usuário a resposta é `429` **mesmo com a senha certa** (e sem gastar BCrypt).
  Pedidos bloqueados não prolongam o bloqueio, e requisições com campos vazios (400) não contam.
- Um login com sucesso zera o contador do usuário.
- Os dois `429` trazem `Retry-After` e CORS (o do Nginx vem de `snippets/login-rate-limited.conf`).
- O bloqueio é temporário de propósito: bloqueio permanente permitiria a qualquer um travar o
  `admin`. Contrapartida: quem insistir consegue manter o `admin` indisponível, sem afetar o login
  Google dos demais.

Os limites do backend são configuráveis: `AUTH_LOGIN_USER_MAX_FAILURES`, `AUTH_LOGIN_WINDOW` e
`AUTH_LOGIN_BLOCK_DURATION` (ex.: `15m`). Os do Nginx ficam em `infra/nginx` e mudam com
`infra/scripts/deploy-nginx.sh`.

**Planilha por e-mail.** `GET /item/export-sheet` e `POST /item/send-email-sheet` exigem administrador
ou gestor do setor, porque a planilha traz o responsável e o valor de todos os bens. O e-mail só vai
para domínios de `EMAIL_SHEET_ALLOWED_DOMAINS` (padrão `ifpe.edu.br`, vale também para subdomínios),
com no máximo `EMAIL_SHEET_MAX_PER_WINDOW` envios por usuário a cada `EMAIL_SHEET_WINDOW` (padrão 10
por `1h`; 429 com `Retry-After`). O envio é síncrono: `200` só depois de o servidor de e-mail aceitar
a mensagem, `502` se falhar. Cada exportação e envio, inclusive os recusados, fica em `im_inventory_audit`.
O contador de envios é em memória: zera ao reiniciar e vale por instância.

**Edição de item e reabertura.** Código, descrição, responsável, valor e sala de um item só mudam
(`PUT /item/{id}`) com o inventário aberto e o item não validado, e só para administrador e gestor
do setor; fora disso é `409`. Observações seguem livres. Para corrigir um item validado, o gestor o
desvalida antes (`PATCH /item/{id}/validate` com `{ "isValid": false }`, que grava
`VALIDATION_REVOKED` em `im_item_audit`); para corrigir depois do fechamento, reabre o inventário
(`POST /inventory/{id}/reopen`). Cada edição (`UPDATE_ITEM`) e cada reabertura (`REOPEN_INVENTORY`)
fica em `im_inventory_audit`, que não tem FK do item, para a trilha não impedir excluir o item.

**Trilha de auditoria.** Três tabelas, todas sem FK para o que auditam (o histórico não impede excluir
o setor, a sala, o inventário nem o item) e todas com `actor_role` (`ADMIN` ou `MEMBER`, o papel de quem
agiu no momento do ato). O administrador não pertence a um setor, então `id_actor_sector` fica nulo para
ele e o papel é o que o identifica; linhas anteriores à coluna ficam com o papel nulo.

| Tabela | O que registra |
| --- | --- |
| `im_item_audit` | Conferir, desfazer a conferência, conferência parcial e marcar como não localizado (com FK do item: item com histórico não é excluído). |
| `im_inventory_audit` | Exportar e enviar a planilha (inclusive recusados), criar, editar, excluir, finalizar e reabrir inventário, incluir, remover, limpar e importar itens, e editar os dados de um item (`UPDATE_ITEM`, com antes e depois). Falha ao gravar vai para o log e não derruba o ato. |
| `im_admin_audit` | Setor (criar, editar, ativar, desativar, excluir), cargo (criar, editar com as permissões antes e depois, excluir), sala (criar, renomear, excluir), alocação (alocar, trocar o cargo, desalocar), papel de administrador (conceder, retirar) e ativação de usuário. **Falha ao gravar desfaz o ato**: a gravação entra na transação dele. |

Só vira linha o ato que aconteceu e mudou alguma coisa: o recusado (`403`, `400`, `409`) e o que não
muda nada (mesmo cargo, mesmo nome, ativar quem já está ativo) não geram registro. Login e logout não
entram na trilha.

**IP do cliente.** Quem enxerga o IP real é o Nginx, por isso o limite por IP é dele: o backend não lê
o IP no login. Em desenvolvimento, sem Nginx na frente, só vale o bloqueio por usuário.
`FORWARD_HEADERS_STRATEGY=native` (padrão de produção, com o Nginx sobrescrevendo o
`X-Forwarded-For`) faz o backend enxergar o IP, o esquema e o host reais, mas o limitador de login não
depende dele. O `/auth/google` não tem limite de tentativas: não há segredo para adivinhar (o que
entra é um ID token assinado pelo Google).


## Contas de teste

Três contas, no mesmo estilo da conta de sistema (usuário e senha, sem Google, pelo mesmo formulário "Entrar com
usuário e senha"), para quem for **testar** o sistema experimentar cada permissão do catálogo. Cada uma tem um cargo de
teste no **"Setor de Testes"**, que ganha um **inventário de exemplo** ("Inventário de teste", 8 itens fictícios).

| Usuário | Cargo de teste | Permissões | O que consegue fazer no Setor de Testes |
|---|---|---|---|
| `teste.consulta` | Teste · Consulta | `VIEW_SECTOR` | Só consulta: lê inventários, itens, observações e exporta; não altera nada. |
| `teste.operador` | Teste · Operador | `MANAGE_ITEM` + `VIEW_SECTOR` | Valida itens (escanear) e registra observações; não edita os dados do item nem gerencia inventários. |
| `teste.gestor` | Teste · Gestor | `MANAGE_SECTOR` + `VIEW_SECTOR` | Gerencia os inventários do setor, edita itens, importa planilha e aloca usuários no setor. |

- **Uma senha por conta**, no `.env` (ou na stack do Portainer): `TEST_VIEWER_PASSWORD`, `TEST_OPERATOR_PASSWORD` e
  `TEST_MANAGER_PASSWORD`, **sem valor padrão** (o repositório é público). Os testers recebem login e senha pelo canal do
  time; as senhas nunca vão para o repositório.
- **Cada conta é independente.** Senha vazia desliga o login daquela conta (a conta e a alocação ficam, só o hash é
  apagado) e, se ela ainda não existia, não a cria. Senha com menos de 12 caracteres é recusada: nada é criado nem
  alterado. Trocar a senha é trocar a variável e reiniciar o backend. Para desligar tudo, esvazie as três e reinicie.
- **Idempotente.** A cada subida o backend só cria o que falta (setor, cargos de teste, alocações, inventário de
  exemplo). O que já existe não é alterado: edições do administrador nos cargos de teste e as alocações são respeitadas.
  Só o initializer procura esses cargos pelo nome; a autorização continua olhando só as permissões.
- **São contas de sistema** (único jeito de ter senha, sem Google): não são administradoras e ficam **fora** de `GET /users` e
  de `GET /sectors/{id}/users`; a alocação delas não se altera pela API (`404`), só pelo initializer. O limite de tentativas
  de login é o mesmo do admin (por usuário no backend e por IP no Nginx).
- **Em produção:** ligue só se quiser que pessoas testem lá, com senhas fortes e desligando depois. O gestor de teste, por
  gerenciar, vê **nome e e-mail dos usuários ativos** no modal de alocar e pode alocá-los no Setor de Testes.

# - Limpeza de Dados com clear-all-data.sh

## Visão Geral

O script `clear-all-data.sh` foi desenvolvido para facilitar a limpeza completa dos dados do banco de dados da aplicação. Ele é especialmente útil durante o desenvolvimento, testes e quando é necessário reiniciar o sistema com um estado limpo.

## Como Utilizar

1. Certifique-se de que o script tem permissões de execução:
   ```bash
   chmod +x clear-all-data.sh
   ```

2. Execute o script:
   ```bash
   ./clear-all-data.sh
   ```
   
## ⚠️ **ATENÇÃO**: 
Este script remove TODOS os dados do banco. Use apenas em ambientes de desenvolvimento ou teste.
