# API de Setor, Usuário, Cargo e Permissão

Este documento descreve, para quem for implementar o front-end, todas as rotas de `/sectors`,
`/users` (listagem, alocação com cargo e administrador), `/roles` e `/permissions` como elas existem
hoje em `main`. O **cargo vale por alocação** (usuário em setor): o mesmo usuário pode ter cargos
diferentes em setores diferentes, e **administrador** é uma coluna do usuário, fora dos cargos (versão
2.0, sub-issue de #154). Do `/auth`, cobre só o
`POST /auth/login` da conta de sistema (issue #192). **Não cobre** `/inventories` nem `/items` —
essas rotas não foram tocadas por este trabalho.

## Antes de implementar: comportamentos não óbvios

- **Toda rota abaixo exige `Authorization: Bearer <jwt>`.** Sem header, a resposta é `403
  Forbidden` — não `401` (o status é o de sempre; o corpo é RFC 7807, veja "Formato de erro").
- **Um JWT com assinatura válida mas cujo `subject` não existe mais em `im_user`** (ex: banco recriado) faz as rotas que checam permissão (`/sectors`, `/roles`, `/permissions`,
  `/users/{id}/sectors/{sectorId}` e `PATCH /users/{id}/administrator`) responderem `401 Unauthorized`,
  não `403`. É o único caso em que essas rotas devolvem 401 em vez de 403.
- **O corpo de erro é RFC 7807** (`application/problem+json`, UTF-8) com `status`, `title` e `detail`; não
  existe campo `message`, `timestamp` nem `path`. Veja "Formato de erro (RFC 7807)". Decida o que mostrar
  pelo status; `detail` é um texto nosso e pode ser exibido.
- **CORS: só as origens configuradas em `CORS_ALLOWED_ORIGINS` chamam a API pelo navegador.** O
  padrão é `http://localhost:3000`; em produção, `https://inventariumifpe.me`. Uma origem não
  listada recebe `403` já no preflight. São aceitos apenas os headers `Authorization` e
  `Content-Type`; um header extra no cliente derruba o preflight. `Retry-After` e
  `Content-Disposition` são legíveis pelo navegador. Não há cookies nem credenciais de navegador.
- Todos os campos de resposta estão em `camelCase` e batem exatamente com os nomes abaixo (são os
  nomes dos componentes dos records Java que viram o JSON).

## Modelo de acesso

Dois conceitos separados:

- **Administrador** (`administrator: true` no usuário): vê e gerencia tudo, em todos os setores: setores,
  usuários (cargo por setor, administrador, ativar e desativar), cargos, inventários e itens. É um poder global,
  fora do catálogo de permissões.
- **Cargo por alocação**: quem não é administrador só age nos setores em que está alocado, e o que pode fazer em
  cada um vem do **cargo que tem naquele setor**. Um cargo é um conjunto de permissões escolhido pelo
  administrador. O código só confere permissões, nunca o nome do cargo.

O catálogo de permissões é fixo (definido em código e migration) e tem 3 permissões:

| Permissão | O que libera no setor em que o cargo vale |
| --- | --- |
| `VIEW_SECTOR` (Consultar) | **Base da leitura**: lê, só do setor em que o cargo vale, a lista e o detalhe dos inventários, os itens e as observações e vê o histórico de validação. **Não altera nada** (nem valida, escaneia, edita, importa nem exclui) e **não exporta a planilha** (ela traz o responsável e o valor de todos os bens: exportar e enviar por e-mail são da gestão). |
| `MANAGE_SECTOR` | Cria, edita, finaliza (**só com itens e sem nenhum pendente**), **reabre** e exclui inventários do setor, importa e limpa itens, edita os dados dos itens (**só com o inventário aberto e o item não validado**), **desvalida itens**, **exporta a planilha do inventário e a envia por e-mail** (só para domínios permitidos, com limite de envios e auditoria); aloca e desaloca usuários no próprio setor, **só com cargos sem `MANAGE_SECTOR`**; lê a lista de cargos e permissões. |
| `MANAGE_ITEM` | Opera os itens do setor: valida (escaneia), **marca item como não localizado** (com motivo) e registra observações. Não cria, edita nem finaliza inventários e não altera os dados do item. **Inclui a Consulta.** |
| (nenhuma) | Cargo sem permissões: o usuário está alocado, mas **não lê os dados do setor** (inventários, itens). |

As permissões de gerenciar (`MANAGE_SECTOR` e `MANAGE_ITEM`) **incluem** `VIEW_SECTOR`: quem altera precisa enxergar.
O servidor garante isso ao salvar um cargo (se tem uma de gerenciar, `VIEW_SECTOR` entra junto, mesmo que o corpo
não a traga), e a leitura é decidida por "o cargo tem `VIEW_SECTOR`, `MANAGE_ITEM` ou `MANAGE_SECTOR`".

Os cargos de origem (criados pela migration 7.0) são **Gestor de Setor** (`MANAGE_SECTOR`), **Operador de Campo**
(`MANAGE_ITEM`) e **Consulta** (`VIEW_SECTOR`), mas são só dados: o administrador pode renomeá-los, mudar as
permissões e criar outros. **Cargo de gestão** é o que tem `MANAGE_SECTOR`.

**Exemplo:** o mesmo usuário é Gestor de Setor no setor A e Operador de Campo no setor B. No A ele gerencia os
inventários; no B só valida itens (nada de criar, editar nem importar). O servidor confere o cargo do setor do
recurso a cada chamada.

**Usuário só nasce no primeiro login pelo Google, sem alocação e sem ser administrador.** Não há cadastro nem
pré-cadastro de usuário na API (`POST /users` não existe): quem entra pela primeira vez recebe `administrator: false`,
`allocations: []` e nenhum setor, ou seja, sem acesso a nada, até que alguém o aloque em um setor com um cargo
(`PUT /users/{id}/sectors/{sectorId}`). Quem aloca é o **administrador**, ou o **gestor do setor**.
**Consequência para o gestor:** ele só enxerga os usuários que já estão nos setores que ele gerencia, então um usuário
recém-criado (sem setor) só aparece para o administrador, que faz a primeira alocação.

**A conta de sistema (`admin`) é sempre administradora e nunca perde isso, por ação de ninguém, nem de outro
administrador** (as rotas por id respondem `404` para ela). Ninguém altera o próprio papel de administrador (`409`), e
como quem age é sempre um administrador ativo e diferente do alvo, o sistema nunca fica sem administrador.

---

## `POST /auth/login` — conta de sistema (admin)

Existe uma única conta que entra por usuário e senha, sem Google: a conta de sistema, com o
papel de administrador. Todos os outros usuários continuam entrando só pelo
Google (`POST /auth/google`). Sem `Authorization`.

```json
{ "username": "admin", "password": "<senha configurada no backend>" }
```

- Resposta `200`: a mesma do login Google, `{ "token": "<JWT 8h>", "user": { "id", "name", "email" } }`.
  O `email` dessa conta é o próprio identificador de login (ex: `admin`, sem `@`). O token é usado
  exatamente como o do Google (`Authorization: Bearer ...`).
- `400`: `username` ou `password` ausentes/vazios.
- `401`: usuário inexistente, senha errada **ou** login por senha desligado no backend (sem senha
  configurada). A resposta é a mesma nos três casos, de propósito.
- `429`: muitas tentativas. Corpo `Too many attempts` e cabeçalho `Retry-After` (segundos até poder
  tentar de novo). Vem de **duas camadas**, ambas com `Retry-After` e CORS: o **backend** bloqueia o
  usuário por 15 min depois de 5 falhas em 15 min (vale **mesmo com a senha certa**, de qualquer IP); o
  **Nginx** freia o IP que faz muitas requisições seguidas ao `/auth/login` (10 por minuto, rajada de
  10; passou disso, `429` com `Retry-After` curto até o ritmo cair, sem bloqueio longo).
  `/auth/google` e `/auth/me` **não** têm limite de tentativas. Mostre uma mensagem própria (o
  frontend usa "Conta bloqueada, tente novamente mais tarde.", sem informar o
  tempo) em vez de tratar como erro genérico. O `Retry-After` é legível pelo navegador (CORS expõe o
  cabeçalho), caso a tela queira usá-lo.
- A senha e o identificador vêm de `SYSTEM_ADMIN_PASSWORD`/`SYSTEM_ADMIN_USERNAME` no `.env` do
  backend; o front não tem como saber se o login por senha está ligado, só tentar.
- Essa conta **não aparece** em `GET /users` nem em `GET /sectors/{id}/users`, e as rotas que mexem em
  usuário por id (`PATCH /users/{id}/administrator`, `PUT`/`DELETE /users/{id}/sectors/{sectorId}`)
  respondem `404` para ela, como se não existisse. Ela só entra pelo login e é lida por `/auth/me`.

---

## Sessão revogável: `POST /auth/logout`

O JWT vale **8 horas** e carrega `iat`, um id próprio (`jti`) e a versão de sessão da conta (`ver`).
Tokens sem `jti` ou sem `ver` são recusados (`401`), então quem estava logado antes desta versão precisa
entrar de novo uma vez.

- `POST /auth/logout` (com `Authorization`): encerra **só a sessão deste token**. `204`; o token deixa de
  valer mesmo antes de expirar. Os tokens de outros dispositivos da mesma conta continuam valendo. Repetir
  com o mesmo token já encerrado dá `401`, como qualquer token recusado. O front chama antes de apagar o
  cookie e não depende da resposta.
- Qualquer rota com token encerrado responde `401` em RFC 7807, com `detail` "Sessão encerrada".
- **Encerram todas as sessões da conta** (sobe a `ver`): desativar a conta (reativar não devolve os tokens
  antigos) e trocar ou desligar a `SYSTEM_ADMIN_PASSWORD` da conta de sistema, no startup do backend. Subir
  o backend com a mesma senha não derruba ninguém. Como a gestão não enxerga nem desativa a conta de
  sistema, trocar a senha é a forma de cortar uma sessão roubada dela.
- Não há refresh: ao fim das 8 horas é preciso entrar de novo.

---

## `/sectors`

| Método e rota | Permissão exigida | Sucesso |
| --- | --- | --- |
| `POST /sectors` | administrador | `201` |
| `GET /sectors` | qualquer usuário autenticado (o administrador vê todos; os demais, os setores em que estão alocados) | `200` |
| `GET /sectors/{id}` | administrador ou usuário alocado ao setor (qualquer cargo) | `200` |
| `PUT /sectors/{id}` | administrador | `200` |
| `PATCH /sectors/{id}/activate` | administrador | `200` |
| `PATCH /sectors/{id}/deactivate` | administrador | `200` |
| `DELETE /sectors/{id}` | administrador | `204` |
| `GET /sectors/{id}/users` | administrador ou gestor (`MANAGE_SECTOR`) do setor | `200` |
| `GET /sectors/{id}/assignable-users` | administrador ou gestor (`MANAGE_SECTOR`) do setor | `200` |
| `PUT /sectors/{id}/members` | administrador ou gestor (`MANAGE_SECTOR`) do setor | `200` |

### Excluir setor (`DELETE /sectors/{id}`)

Só o administrador exclui (gestor, operador e consulta recebem `403`). A exclusão só vale para setor **sem usuário
alocado, sem inventário e sem auditoria de item** associados; senão a API responde `409` e o setor segue
existindo, podendo apenas ser ativado ou desativado. Sem corpo na requisição e na resposta (`204`).

Para não depender de tentativa e erro, todo `SectorDto` traz `deletable`: `true` quando a exclusão seria
aceita agora. Mostre o botão "Excluir" só para o administrador e só quando `deletable` for `true`; a regra é
conferida de novo no `DELETE` (outro usuário pode ter alocado alguém no meio-tempo).

### Corpo de `POST`/`PUT`

```json
{
  "name": "Patrimônio",
  "code": "PAT"
}
```

- `name`: obrigatório, não pode ser vazio/em branco, máximo 255 caracteres, **precisa ser único**
  entre todos os setores (não só entre "irmãos" — não existe mais hierarquia de setor).
- `code`: opcional, máximo 100 caracteres, sem checagem de unicidade.
- `active` não é aceito no corpo — muda só pelos endpoints de activate/deactivate.

### Resposta (`SectorDto`)

```json
{
  "id": 1,
  "name": "Patrimônio",
  "code": "PAT",
  "active": true,
  "createdAt": "2026-10-03T20:21:58.123",
  "updatedAt": "2026-10-03T20:21:58.123",
  "deletable": true
}
```

`deletable` é só de leitura (ignorado no corpo de `POST`/`PUT`).

`GET /sectors` devolve **todos os setores, ativos e inativos, junto**. Se uma tela (ex: dropdown
de alocação de usuário) só deve oferecer setores ativos, o filtro por `active` precisa ser feito
no front — a API não tem um parâmetro para isso hoje.

### Erros

- `400`: `name` vazio/em branco, `name`/`code` passando do tamanho máximo, `name` duplicado.
- `403`: usuário autenticado que não é administrador (escrita) ou sem acesso ao setor (leitura).
- `404`: setor não existe (`GET`/`PUT`/`activate`/`deactivate`/`DELETE`/`users` por id).
- `409`: `DELETE` de setor que tem usuário, inventário ou auditoria associados.

### `GET /sectors/{id}/users` — usuários alocados a este setor

Exige administrador ou gestor (`MANAGE_SECTOR`) daquele setor (operador e consulta recebem `403`). É a rota
para a tela de setor abrir a aba lateral com quem está alocado ali. Devolve um array no mesmo formato
do `GET /users` (ver seção `/users` abaixo). `404` se o setor não existe.

### `GET /sectors/{id}/assignable-users` — quem pode ser alocado a este setor

Exige administrador ou gestor (`MANAGE_SECTOR`) daquele setor (`403` para os demais, `404` se o setor não existe).
Devolve os usuários **ativos** que **ainda não estão no setor**, ordenados por nome, **só com `id`, `name` e `email`**
(sem cargos, setores nem papel de administrador). A conta de sistema não vem. É para a tela de setores montar a
lista de quem pode entrar: o gestor vê todos os usuários ativos do sistema (inclusive quem acabou de entrar e ainda
não tem setor), mas só nome e e-mail.

```json
[{ "id": 7, "name": "Maria Silva", "email": "maria.silva@ifpe.edu.br" }]
```

### `PUT /sectors/{id}/members` — alocar vários usuários com o mesmo cargo

Corpo: `{ "userIds": [7, 9], "roleId": 12 }`. Aloca todos os usuários no setor com o cargo informado, **tudo ou nada**:
se um só não puder ser alocado, nenhum é. Quem já está no setor tem o cargo trocado. Resposta (`200`): os membros do
setor, no formato de `GET /sectors/{id}/users`.

**Permissão:** administrador, ou gestor daquele setor. O gestor só atribui cargos **sem** `MANAGE_SECTOR` e não mexe
em outro gestor do setor nem em administrador (`403`).

Erros: `403` conforme acima; `404` setor, usuário inexistente ou conta de sistema; `400` sem `roleId`, cargo
inexistente, `userIds` vazio, com itens vazios ou repetidos, ou com mais de 200 usuários. Para trocar o cargo ou
remover **um** usuário use `PUT`/`DELETE /users/{id}/sectors/{sectorId}`.

---

## Salas do setor e validação com sala

Cada setor tem as suas **salas**. O item aponta para a sala cadastrada (`roomId`) e, ao ser validado, grava a sala em que
foi **encontrado** (`foundRoomId`); a divergência entre as duas fica no item (`divergent`) e na auditoria. A sala
encontrada é só registro: **não altera** a sala cadastrada.

| Método e rota | Permissão exigida | Sucesso |
| --- | --- | --- |
| `GET /sectors/{id}/rooms` | quem lê o setor (Consultar, Gerenciar Item ou Gerenciar Setor) ou administrador | `200` |
| `POST /sectors/{id}/rooms` `{ "name" }` | administrador ou gestor (`MANAGE_SECTOR`) do setor | `201` |
| `PUT /rooms/{id}` `{ "name" }` | administrador ou gestor do setor da sala | `200` |
| `DELETE /rooms/{id}` | administrador ou gestor do setor da sala | `204` |

- `RoomDto`: `id`, `name`, `sectorId`, `itemCount` (itens cadastrados nela) e `deletable` (falso se algum item, cadastrado
  ou encontrado, ou registro de auditoria aponta para ela).
- O nome é aparado, tem os espaços repetidos reduzidos a um e é único **no setor** sem diferenciar maiúsculas, acentos e
  espaços ("Sala 105" = "sala  105"); duas "Sala 105" de setores diferentes são salas diferentes. Nome vazio, com mais de
  100 caracteres ou repetido no setor é `400`; setor ou sala inexistente é `404`; excluir sala com item ou auditoria é `409`.
- **Validar exige a sala em setor que tem salas.** `PATCH /item/{id}/validate` aceita o corpo `{ "roomId": N }`. Em setor
  com ao menos uma sala, sem `roomId` (ou com sala de outro setor) a resposta é `400` e nada é gravado. Em setor **sem**
  salas valida como antes (sem corpo). `PUT /item/{id}` que muda `isValid` de falso para verdadeiro segue a mesma regra e
  lê `foundRoomId` do corpo, e grava a mesma auditoria. Inventário finalizado segue `409`.
- Validar de novo um item já validado só gera outro registro se a sala informada for diferente da registrada.
- **Item validado só aceita observações.** `PUT /item/{id}` que muda código, descrição, responsável, valor ou sala responde
  `409` quando o inventário está finalizado **ou** o item está validado (vale também para administrador), e `403` para quem
  não gerencia o inventário. Um `PUT` que não muda nenhum desses dados segue `200`. Observações (`PATCH /item/{id}/notes`)
  continuam livres, mas com a regra de versão abaixo. Cada edição grava uma linha `UPDATE_ITEM` em `im_inventory_audit` (ator, setor do autor, inventário,
  `id_item` e o antes e depois dos campos que mudaram); a trilha de edição não fica em `im_item_audit` para não prender o
  item por chave estrangeira na exclusão.
- **Desvalidar é ato de gestão.** `PATCH /item/{id}/validate` com `{ "isValid": false }` (ou `PUT /item/{id}` com
  `isValid` falso, que usa as mesmas regras) desvalida o item: só administrador ou gestor do setor (`403` para os demais),
  só com o inventário aberto (`409` se finalizado) e só se o item está validado (`409` se não está). Limpa a sala
  encontrada e grava `VALIDATION_REVOKED` (status `REVOKED`) em `im_item_audit`. Desvalidar e alterar dados no mesmo `PUT`
  é `409`: primeiro desvalida, depois edita.
- **Situação do item e finalização.** O item tem três situações (`ItemDto.validationStatus`): `PENDENTE` (ainda não
  conferido), `VALIDADO` (encontrado e conferido) e `NAO_LOCALIZADO` (conferido e não encontrado). `isValid` continua no
  contrato e é `true` só para `VALIDADO`. `PATCH /item/{id}/not-found` com `{ "reason": "..." }` marca um item
  `PENDENTE` como não localizado: quem opera o inventário (`403` para os demais), inventário aberto (`409` se
  finalizado), item pendente (`409` se já validado ou marcado) e motivo obrigatório de até 255 caracteres (`400`). O
  motivo grava `MARKED_NOT_FOUND` (status `NOT_FOUND`) em `im_item_audit` e vira uma observação do item. Item não
  localizado fica travado como o validado: só aceita observações, não é validado direto (`409`) e só o gestor o devolve a
  `PENDENTE` (`PATCH /item/{id}/validate` com `{ "isValid": false }`, `VALIDATION_REVOKED`). **Finalizar exige itens e
  nenhum `PENDENTE`**, para o administrador também: caso contrário `POST /inventory/{id}/finalize` responde `422` com
  `{ "message": "...", "pendingItems": N }` (`pendingItems` é `0` quando o inventário não tem itens); o `409` fica só
  para "já finalizado", e a permissão (`403`) é conferida antes. Um bem perdido não trava o fechamento: marcá-lo como não
  localizado já o conta como conferido. A migration `14.0.xml` troca `im_item.is_valid` por `validation_status`
  (`VALIDADO` para quem estava validado, `PENDENTE` para os demais).
- **Reabrir o inventário.** `POST /inventory/{id}/reopen` (administrador ou gestor do setor; `403` para os demais, `409` se
  o inventário não está finalizado, `404` se não existe) volta o inventário para `EM_ANDAMENTO` e limpa `completedAt`. É o
  único caminho de correção depois do fechamento e grava `REOPEN_INVENTORY` em `im_inventory_audit`. Os itens continuam
  validados: para corrigir os dados de um deles, o gestor ainda precisa desvalidá-lo.
- `ItemDto` ganha `roomId`, `roomName`, `foundRoomId`, `foundRoomName` e `divergent`; `locale` continua só como nome da
  sala cadastrada (nulo se o item não tem sala); a coluna do banco foi removida. `ItemAuditDto` ganha `foundRoomId`, `foundRoomName`,
  `expectedRoomId`, `expectedRoomName` e `divergent`.
- Editar a sala cadastrada (gestor/administrador, `PUT /item/{id}`): por `roomId` (sala do setor do inventário) ou, para
  clientes antigos, pelo texto de `locale`, que acha ou cria a sala pelo nome. O operador continua sem editar dados do
  item (`403`).
- A sala nasce manualmente (Setores → Salas) ou na importação do CSV e em `POST /inventory/add-single-item`, que **acham
  ou criam** a sala do setor do inventário pelo nome da coluna "Sala". Excluir o setor remove as salas dele (o setor só
  é excluível sem inventário nem auditoria).

## `/users` — listagem, alocação com cargo e administrador

Um usuário pode estar alocado a **vários setores ao mesmo tempo** (tabela `im_sector_allocation`), com um **cargo
em cada um**. Não existe "o setor do usuário" nem "o perfil do usuário".

### `GET /users?roleId=`

**Permissão: administrador ou gestor (`MANAGE_SECTOR`) de algum setor.** O administrador recebe todos os usuários;
o gestor recebe apenas os usuários alocados a algum dos setores que ele gerencia. Com `roleId`, só quem tem esse
cargo em algum setor (no escopo de quem pergunta). Devolve um array de usuário no formato:

```json
{
  "id": 7,
  "name": "Maria Silva",
  "email": "maria.silva@ifpe.edu.br",
  "sectorIds": [1, 4],
  "allocations": [
    { "sectorId": 1, "roleId": 12, "roleName": "Gestor de Setor", "permissions": ["MANAGE_SECTOR"] },
    { "sectorId": 4, "roleId": 14, "roleName": "Consulta", "permissions": [] }
  ],
  "administrator": false,
  "active": true
}
```

`sectorIds` e `allocations` vêm ordenados por setor; vazios se o usuário não estiver alocado em nenhum. `administrator`
é o papel global. `active` é `false` para conta desativada. `googleId`, `createdAt` e `updatedAt` nunca aparecem no
JSON de usuário.

**Não existe filtro por setor aqui** (`?sectorId=` saiu). Para ver quem está alocado a um setor específico, use
`GET /sectors/{id}/users`.

A conta de sistema (`admin`) **não vem na lista**. Não conte com ela para saber quem é administrador.

Erro: `403` para quem não é administrador nem gestor de algum setor.

### `PUT /users/{id}/sectors/{sectorId}` — alocar usuário a um setor, ou trocar o cargo dele nele

Corpo: `{ "roleId": 12 }`. O cargo é **obrigatório** (`400` sem `roleId` ou com um cargo inexistente): não existe
alocação sem cargo. Se o usuário já está alocado ao setor, o cargo dele nele é trocado (e a chamada com o mesmo
cargo não muda nada); senão a alocação é criada. Os cargos do usuário em outros setores não mudam.

**Permissão:** o administrador, em qualquer setor; ou o gestor (`MANAGE_SECTOR`) daquele `{sectorId}`. O gestor só
mexe com usuários comuns, só atribui cargos **sem** `MANAGE_SECTOR` e nunca altera quem já é gestor naquele setor
nem um administrador (`403`). Sem nenhuma dessas condições, `403`.
**Recomendação de UX:** para o gestor, só ofereça os setores que ele gerencia e os cargos sem gestão como opção.

Resposta: o usuário atualizado (`200`), mesmo formato do `GET /users`.

Erros: `404` usuário ou setor não existe (ou o usuário é a conta de sistema); `400` cargo ausente ou inexistente;
`403` conforme acima.

### `DELETE /users/{id}/sectors/{sectorId}` — desalocar usuário de um setor

Mesma permissão do `PUT` (administrador, ou gestor daquele setor, que não remove outro gestor). Idempotente:
desalocar quem não está alocado a esse setor não dá erro, só devolve o estado atual. Remove só a alocação para
`{sectorId}` — os outros setores do usuário, se houver, não mudam.

Resposta: o usuário atualizado (`200`). Erros: `404` usuário ou setor não existe (ou o usuário é a conta de
sistema); `403` conforme acima.

### `PATCH /users/{id}/administrator` — conceder ou retirar o papel de administrador

Corpo: `{ "administrator": true }` (`400` sem o campo). **Permissão: administrador.** Ninguém altera o próprio papel
(`409`); a conta de sistema e ids inexistentes respondem `404`. Quem vira administrador passa a ver e gerenciar tudo,
em todos os setores, sem depender de cargo.

Resposta: o usuário atualizado. Erros: `403` quem não é administrador; `404`; `409` na própria conta; `400`.

### `PATCH /users/{id}/deactivate` e `PATCH /users/{id}/activate`

**Permissão: administrador.** Desativar bloqueia o acesso imediatamente (sessões abertas passam a responder `401` e o
login pelo Google é recusado) e preserva o histórico; ativar devolve o acesso. Resposta: o usuário atualizado, com
`active`.

**Regras de `deactivate` e `activate`:** exigem **administrador** (`403` para qualquer outro, inclusive o gestor, mesmo
para usuários do próprio setor); ninguém age sobre a própria conta (`409`); a conta de sistema e ids inexistentes
respondem `404`. Quem tem a conta desativada recebe `401` em qualquer chamada com o token que já tinha.

**Não existe excluir usuário.** `POST /users` e `DELETE /users/{id}` foram removidos: usuário só se ativa e
desativa, e o histórico (inventários e auditoria) é sempre preservado.

---

## `/roles` — cargos

O administrador cria, edita e exclui cargos e escolhe as permissões de cada um. O gestor só **lê** a lista (para
escolher o cargo ao alocar alguém no setor); operador, consulta e quem não está alocado recebem `403`.

| Método e rota | Permissão exigida | Sucesso |
| --- | --- | --- |
| `GET /roles` | administrador ou gestor (`MANAGE_SECTOR`) de algum setor | `200` |
| `GET /roles/{id}` | administrador | `200` ou `404` |
| `POST /roles` | administrador | `201` |
| `PUT /roles/{id}` | administrador | `200` |
| `DELETE /roles/{id}` | administrador | `204` |

Corpo de `POST`/`PUT`: `{ "name": "Auditoria", "description": "…", "permissionIds": [2] }`. `name`: obrigatório,
máximo 100 caracteres, **único** entre os cargos (`400` se vazio, longo ou repetido); `description`: opcional, até
255; `permissionIds`: ids do catálogo de `/permissions` (`400` se algum não existir; lista vazia = cargo sem
acesso aos dados; se tiver `MANAGE_SECTOR` ou `MANAGE_ITEM`, `VIEW_SECTOR` é incluída na resposta).

Resposta (`RoleDto`):

```json
{
  "id": 12,
  "name": "Gestor de Setor",
  "description": "Gerencia os inventários e os usuários do setor.",
  "permissionIds": [1],
  "management": true,
  "allocationCount": 3,
  "userCount": 2,
  "deletable": false,
  "createdAt": "2026-10-03T20:21:58.123",
  "updatedAt": "2026-10-18T10:00:00.000"
}
```

- `management`: o cargo tem `MANAGE_SECTOR`.
- `allocationCount` / `userCount`: em quantas alocações e para quantos usuários o cargo vale. Use para avisar o
  administrador do impacto antes de mudar as permissões de um cargo em uso: **a mudança vale na hora, para todas as
  alocações dele**, inclusive se tirar uma permissão.
- `deletable`: o cargo **não tem nenhuma alocação e nenhuma permissão**, o único caso em que pode ser excluído.

**Excluir cargo:** `409` se o cargo tiver alguma alocação (mensagem com a contagem) **ou** alguma permissão marcada
(retire as permissões antes, editando o cargo). `404` se não existe. Mostre "Excluir" só quando `deletable`.

Erros comuns: `403` quem não pode; `404` cargo inexistente (`GET`/`PUT`/`DELETE` por id); `400` validação do corpo;
`409` exclusão recusada.

---

## `/permissions` — somente leitura

A lista exige administrador ou gestor de algum setor (`403` para os demais); a consulta por id exige
administrador. Não existe criar, editar nem excluir permissão pela API: `POST /permissions`, `PUT /permissions/{id}`
e `DELETE /permissions/{id}` respondem `405`. As permissões são definidas em código; uma nova entra por task +
migration, não por tela.

| Método e rota | O que faz |
| --- | --- |
| `GET /permissions` | Lista todas |
| `GET /permissions/{id}` | Busca por id (`404` se não existe) |

Resposta (`PermissionDto`): `{ "id": 1, "name": "MANAGE_SECTOR", "description": "..." }`. A tela de cargos usa
esta lista para mostrar quais permissões podem ser marcadas em um cargo. Permissões hoje: `VIEW_SECTOR`,
`MANAGE_ITEM` e `MANAGE_SECTOR` (a permissão `ADMIN` saiu: administrador virou coluna do usuário).

---

## Sessão (`GET /auth/me` e o `user` do login)

```json
{
  "id": 7,
  "name": "Maria Silva",
  "email": "maria.silva@ifpe.edu.br",
  "administrator": false,
  "sectorIds": [1, 4],
  "allocations": [
    { "sectorId": 1, "roleId": 12, "roleName": "Gestor de Setor", "permissions": ["MANAGE_SECTOR"] },
    { "sectorId": 4, "roleId": 14, "roleName": "Consulta", "permissions": [] }
  ]
}
```

O front decide o que mostrar **por setor**: gerenciar inventários de um setor = `administrator` ou `MANAGE_SECTOR`
na alocação daquele setor; operar itens = isso ou `MANAGE_ITEM`. Mostrar "Setores" = `administrator` ou gestor em
algum setor. O servidor confere de novo em cada rota.

---

## Resumo das mudanças de contrato (versão 2.0)

Para quem já tinha algo montado em cima da versão 1.x. **Mudança incompatível (major):**

- O perfil global do usuário sai: `profileId` some de `UserDto` e de `/auth/me`; entram `administrator` e
  `allocations` (cargo por setor). `permissions` (lista plana) some de `/auth/me`.
- `/profiles` virou `/roles` (CRUD, só o administrador altera). `?profileId=` virou `?roleId=`.
- `PATCH /users/{id}/profile` foi removido; o cargo é escolhido ao alocar: `POST /users/{id}/sectors/{sectorId}`
  virou `PUT` com `{ "roleId": … }` (obrigatório; também troca o cargo se já alocado).
- Entra `PATCH /users/{id}/administrator`. A permissão `ADMIN` e o perfil `ADMIN_ORGANIZATION` saíram do catálogo.
- A migration 7.0 converte os dados: cada alocação recebe o perfil que o usuário tinha como cargo (sem perfil vira
  Consulta); quem era `ADMIN_ORGANIZATION` vira administrador (e as alocações dele viram Gestor de Setor).

## Id inexistente e id sem acesso (`403` × `404`)

Nas rotas por id de **inventário, item e sala** (e na listagem e criação de salas por setor), quem **não é
administrador** recebe a **mesma resposta** para um id que existe em outro setor e para um que não existe:
`403`, com a mesma mensagem (`"Sem acesso a este inventário."`, `"Sem acesso a este item."`, `"Sem acesso a
este setor."`, `"Sem acesso a esta sala."`). Assim os ids sequenciais não servem para descobrir o que existe
em outros setores. O **administrador**, que enxerga tudo, continua recebendo `404` para o que não existe.

A ordem é: primeiro "pode ver?" (resposta acima), depois a checagem mais fina (gerir, operar, validar), que
mantém as mensagens próprias (`"Somente o admin ou o responsável pelo setor pode finalizar o inventário."`):
quem chega a ela já sabe que o recurso existe. `PUT /inventory/{id}` com um inventário inexistente passa a dar
`404` para o administrador (antes `400`). `POST /item/pdf` com algum id inexistente responde como id sem acesso
(administrador: `404`), em vez de gerar o PDF só com os ids que achou.

Setores (`GET /sectors/{id}` etc.) já respondiam `403` a quem não pode ver, existindo ou não. Usuário por id
(alocação) segue `404`: o gestor já enxerga a lista de usuários alocáveis.

## Formato de erro (RFC 7807)

Todo erro da API tem `Content-Type: application/problem+json` e os campos `status`, `title` e `detail`:

- `400`: `detail` traz a mensagem de validação escrita pela API (ou "Requisição inválida." quando a causa é interna). Inclui paginação fora do limite: `page >= 0` e `1 <= pageSize <= 5000`.
- `409`: conflito com o estado atual, por exemplo apagar o que tem histórico de validação.
- `500`: `detail` é sempre "Erro interno. Informe o código de ocorrência ao suporte." e vem com `occurrenceId` (12 caracteres hexadecimais). O mesmo código está na linha de log do erro, que traz só a classe da exceção, a da causa raiz, o SQLSTATE e a rota, sem mensagem, SQL nem nome de constraint. A pilha completa só aparece com o log em `DEBUG`.

- `401` e `403` do filtro de autenticação e do Spring Security (token inválido, conta desativada, sessão encerrada, sem token): também RFC 7807 em UTF-8, com texto fixo em `detail` (`"Token inválido"`, `"Conta desativada"`, `"Sessão encerrada"`, `"Acesso negado. Informe um token de sessão válido."`). O `401` leva `WWW-Authenticate: Bearer error="invalid_token"`. Sem token o status continua `403`.
- O que o container ou o Spring sinalizam por `/error` sai igual, com `detail` genérico, qualquer que seja o `Accept`: a página "Whitelabel Error Page" e o JSON do framework (`timestamp`, `path`) não existem mais.

O cliente deve decidir pelo status e mostrar `detail`; mostrar o `occurrenceId` no `500` ajuda o suporte. `instance`, quando presente, é a rota pedida. Fora do alcance do backend, o Nginx ainda responde com a página dele quando recusa a requisição antes de repassá-la (por exemplo, URI acima de 8 KB).

## Observações do item e versão (`PATCH /item/{id}/notes`)

O `PATCH` **substitui** a lista de observações do item. Para duas pessoas não se sobrescreverem sem saber, a lista tem versão:

1. O item (`GET /item/{id}`, listagens e respostas de escrita) traz `notesVersion`. Ela sobe a cada mudança nas observações (o `PATCH` e a marcação como não localizado) e **não** sobe ao editar os dados do item nem ao validar.
2. O `PATCH` manda essa versão no cabeçalho `If-Match` (`"3"`, `3` ou `W/"3"`).
3. O servidor trava o item, compara com a versão vigente e: igual → grava, sobe a versão e devolve o item (com `ETag`); diferente → `409` e nada é gravado; ausente → `428`; malformado → `400`.
4. Quem recebe `409` recarrega o item (que já traz as observações e a versão atuais), confere e envia de novo. A tela do item e a gaveta do item fazem isso.

Validação da lista: cada elemento precisa de `content`; em branco é ignorado; até 1000 caracteres por observação e 50 por item (`400` caso contrário). Qualquer falha de concorrência que escape (versão, linha apagada por outra transação, deadlock) responde `409`.

## O que ainda não existe (não contar com isso)

- Histórico de quem alterou cargos e permissões, e permissões mais finas que as duas atuais.
- Histórico/fluxo de validação entre setores.

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-10-03 | Criação do documento, cobrindo o estado da API após as issues #179 e #181. |
| 1.1 | 2026-10-03 | `GET /users` passa a exigir `ADMIN` (issue #185). |
| 1.2 | 2026-10-03 | Usuário pode estar alocado a vários setores ao mesmo tempo: `PATCH /users/{id}/sector` sai, entram `POST`/`DELETE /users/{id}/sectors/{sectorId}` e `GET /sectors/{id}/users`; `GET /users` perde o filtro `?sectorId=`; resposta de usuário troca `sectorId` por `sectorIds` (issue #187). |
| 1.3 | 2026-10-10 | Documenta `POST /auth/login` da conta de sistema (issue #192). |
| 1.4 | 2026-10-11 | `POST /auth/login` passa a responder `429` com `Retry-After` após falhas repetidas (issue #201). |
| 1.5 | 2026-10-11 | A conta de sistema sai de `GET /users` e `GET /sectors/{id}/users`, e as rotas de perfil e alocação respondem `404` para ela (issue #202). |
| 1.6 | 2026-10-11 | `/profiles`, `/permissions` e `PATCH /users/{id}/profile` passam a exigir `ADMIN`; `/permissions` vira somente leitura (`POST`/`PUT`/`DELETE` removidos); o perfil `ADMIN_ORGANIZATION` fica protegido (409); nome de perfil com `trim` (issue #205). |
| 1.7 | 2026-10-18 | O `429` de `POST /auth/login` passa a vir de duas camadas (Nginx por IP e backend por usuário); `/auth/google` e `/auth/me` ficam sem limite de tentativas (issue #228). |
| 2.1 | 2026-11-01 | Salas por setor (`/sectors/{id}/rooms`, `/rooms/{id}`), validação com `roomId` obrigatório em setor com salas e divergência no item e na auditoria. |
| 1.8 | 2026-10-18 | `POST /users` e `DELETE /users/{id}` removidos (usuário só nasce no primeiro login Google, **sem perfil**, e nunca é excluído); `PATCH /users/{id}/activate` e `/deactivate` passam a exigir `ADMIN`; o campo `pendingGoogleLogin` sai de `UserDto` (issue #232). |
| 1.9 | 2026-10-18 | Entra `DELETE /sectors/{id}` (só `ADMIN`, `409` se o setor tiver usuário, inventário ou auditoria) e o campo `deletable` em `SectorDto` (issue #234). |
| 2.0 | 2026-10-18 | **Major.** Cargo por alocação no lugar do perfil global; `/profiles` vira `/roles` com CRUD só para o administrador (excluir só sem alocação e sem permissão); `PUT /users/{id}/sectors/{sectorId}` com `roleId` obrigatório; `PATCH /users/{id}/administrator`; administrador vira coluna do usuário e a permissão `ADMIN` sai; `/auth/me` traz `administrator` e `allocations` (sub-issue de #154). |
| 2.1 | 2026-10-19 | Entram `GET /sectors/{id}/assignable-users` (só `id`, `name` e `email` de quem pode ser alocado) e `PUT /sectors/{id}/members` (alocação em lote com um cargo, tudo ou nada); nada existente muda de contrato (sub-issue de #154). |
| 2.2 | 2026-11-01 | Entra a permissão `VIEW_SECTOR` (Consultar), a base da leitura: ler os inventários, itens e a exportação de um setor exige o cargo ter `VIEW_SECTOR` (ou `MANAGE_ITEM`/`MANAGE_SECTOR`, que a incluem); **cargo sem nenhuma permissão não lê os dados do setor** (antes bastava estar alocado). `GET /inventory/user-inventories` e `GET /sectors` só trazem setores em que o cargo dá leitura. A migration 8.0 dá `VIEW_SECTOR` a todos os cargos existentes, então ninguém perde acesso; salvar cargo com `MANAGE_*` inclui `VIEW_SECTOR` (sub-issue de #154). |
| 2.3 | 2026-11-15 | **Contrato:** `GET /item/export-sheet` e `POST /item/send-email-sheet` passam a exigir administrador ou gestor do setor (`MANAGE_SECTOR`); Consulta e Operador recebem `403`. O envio por e-mail só aceita destinatário de domínio permitido (`EMAIL_SHEET_ALLOWED_DOMAINS`, padrão `ifpe.edu.br`, com subdomínios), corpo validado (`400`), limite de envios por usuário (`429` com `Retry-After`) e responde conforme o envio real (`200` só depois de o servidor de e-mail aceitar; `502` se falhar). Cada exportação e envio, inclusive os recusados, é registrado em `im_inventory_audit`. |
| 2.4 | 2026-11-20 | **Contrato:** `PUT /item/{id}` só muda código, descrição, responsável, valor e sala com o inventário aberto e o item não validado (`409` caso contrário, inclusive para administrador); cada edição é registrada em `im_inventory_audit` (`UPDATE_ITEM`, com o antes e depois). `PATCH /item/{id}/validate` passa a aplicar `{ "isValid": false }`, restrito a administrador e gestor do setor, com inventário aberto, e grava `VALIDATION_REVOKED`; o `PUT` com `isValid` falso usa a mesma regra (antes qualquer operador desvalidava, sem trilha). Entra `POST /inventory/{id}/reopen` (administrador ou gestor), registrado como `REOPEN_INVENTORY`. Migration `11.0.xml` adiciona `id_item` a `im_inventory_audit`. |
| 2.5 | 2026-11-20 | **Contrato:** o item ganha a situação `validationStatus` (`PENDENTE`, `VALIDADO`, `NAO_LOCALIZADO`; `isValid` continua e vale só para `VALIDADO`); entra `PATCH /item/{id}/not-found` (operador ou gestor, com motivo obrigatório, auditado como `MARKED_NOT_FOUND`); `POST /inventory/{id}/finalize` passa a exigir itens e nenhum `PENDENTE` e responde `422` (`message` e `pendingItems`) quando não pode; o gestor desfaz a marcação por `PATCH /item/{id}/validate` com `isValid` falso. Migration `14.0.xml` troca `is_valid` por `validation_status`. |
| 2.6 | 2026-11-21 | **Contrato:** sessão revogável (FIN-08). O JWT passa de 24 h para 8 h e leva `jti` e `ver` (token sem eles é `401`); entra `POST /auth/logout` (`204`, encerra só a sessão do token; token encerrado dá `401` "Sessão encerrada"); desativar a conta e trocar/desligar a senha da conta de sistema encerram todas as sessões. Migration `15.0.xml` (`im_user.token_version` e `im_revoked_token`). |
| 2.7 | 2026-11-21 | **Contrato:** item com histórico de validação (qualquer linha em `im_item_audit`) não é mais excluído (FIN-09): `delete-item` e `DELETE /inventory/{id}` dão `409` legível em vez de `500`; `DELETE /inventory/clear-items` remove só os itens sem histórico e responde `200` com `{ removed, kept, message }` (antes `204`); `POST /inventory/add-items` só recusa (`409`) enquanto houver item sem histórico e rejeita a linha que repete o código de um item que ficou (`400`, "Código já consta no inventário"); `POST /inventory/validate-sheet` com `inventoryId` aplica as mesmas regras. Erros do MVC e `ResponseStatusException` passam a sair como RFC 7807 (`application/problem+json`, motivo em `detail`). |
| 2.8 | 2026-12-08 | **Contrato:** formato de erro único (FIN-10). Todo erro sai em RFC 7807 (`application/problem+json`, motivo em `detail`); erro inesperado é `500` com mensagem genérica e `occurrenceId`; texto de exceção de framework nunca é devolvido; um `IllegalArgumentException` que não é validação nossa vira `400` genérico. `GET /inventory/inventory-items` valida `page >= 0` e `1 <= pageSize <= 5000` (`400`). O corpo dos erros de `new-inventory`, `PUT /inventory/{id}`, `add-single-item`, `inventory-items`, `user-inventories` e dos PDFs deixa de ser texto puro ou vazio e passa a ser `problem+json`. |
| 3.2 | 2026-12-12 | **Contrato:** id inexistente deixa de se distinguir de id sem acesso (FIN-19). Em inventário, item e sala por id, quem não é administrador recebe `403` com a mesma mensagem nos dois casos (antes `404` para o inexistente e `403` para o de outro setor, o que permitia varrer ids sequenciais). O administrador segue com `404`. `PUT /inventory/{id}` inexistente passa de `400` para `404` (administrador) e `POST /item/pdf` com id inexistente deixa de ser ignorado em silêncio. |
| 3.1 | 2026-12-11 | **Contrato:** erros de autenticação em RFC 7807 (FIN-18). Os `401` do filtro de token (`Token inválido`, `Conta desativada`, `Sessão encerrada`) deixam de ser `{"error": "..."}` em ISO-8859-1 e passam a `application/problem+json` em UTF-8 (`status`, `title`, `detail`); o `403` sem token ou sem permissão e o que cai em `/error` saem no mesmo formato, sem a página "Whitelabel" nem os campos `timestamp` e `path` do framework. Os status não mudam (sem token continua `403`). |
| 3.0 | 2026-12-10 | Auditoria dos atos administrativos (FIN-14). Nada existente muda de contrato, mas `ItemAuditDto` ganha `actorRole` (`ADMIN` ou `MEMBER`; nulo nos registros antigos) e `POST /inventory/add-single-item` passa a devolver o `id` verdadeiro do item criado (antes `0`). Setor, cargo, sala, alocação, papel de administrador e ativação de usuário passam a gravar `im_admin_audit` (migration `17.0.xml`), e criar, editar, excluir e finalizar inventário e incluir, remover, limpar e importar itens passam a gravar `im_inventory_audit`. Só o ato que muda algo e é aceito vira linha. |
| 2.9 | 2026-12-09 | **Contrato:** observações do item com versão (FIN-13). `PATCH /item/{id}/notes` passa a exigir o cabeçalho `If-Match` com a `notesVersion` que o cliente viu (com ou sem aspas): ausente dá `428`, malformado `400`, versão desatualizada `409` (nada é gravado). `ItemDto` ganha `notesVersion` (sobe a cada mudança nas observações, inclusive ao marcar como não localizado; não sobe ao editar os dados do item) e a resposta do `PATCH` traz o `ETag`. A lista é validada: observação sem `content` ou com mais de 1000 caracteres, ou mais de 50 observações, dá `400`; conteúdo em branco continua ignorado. Falha de concorrência em qualquer endpoint dá `409` (não `500`). O CORS libera `If-Match`. Migration `16.0.xml` (`im_item.notes_version`). |
