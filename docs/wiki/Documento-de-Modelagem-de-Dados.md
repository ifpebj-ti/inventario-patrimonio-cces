# Documento de Modelagem de Dados

Modelo de dados implementado no Inventarium. A fonte de verdade são os changelogs Liquibase em `backend/src/main/resources/db/changelog/changes/` (incluídos por `db.changelog-master.xml`), conferidos com as entidades em `backend/src/main/java/clp/inventory/model`.

## Visão geral

```mermaid
erDiagram
    IM_SECTOR ||--o{ IM_ROOM : possui
    IM_SECTOR ||--o{ IM_INVENTORY : agrupa
    IM_SECTOR ||--o{ IM_SECTOR_ALLOCATION : recebe
    IM_USER ||--o{ IM_SECTOR_ALLOCATION : participa
    IM_ROLE ||--o{ IM_SECTOR_ALLOCATION : define
    IM_ROLE ||--o{ IM_ROLE_PERMISSION : agrega
    IM_PERMISSION ||--o{ IM_ROLE_PERMISSION : compoe
    IM_USER ||--o{ IM_INVENTORY : cria
    IM_INVENTORY ||--o{ IM_ITEM : contem
    IM_ROOM |o--o{ IM_ITEM : localiza
    IM_ITEM ||--o{ IM_OBSERVATION : possui
    IM_ITEM ||--o{ IM_ITEM_AUDIT : registra
    IM_USER ||--o{ IM_ITEM_AUDIT : executa
    IM_USER ||--o{ IM_INVENTORY_AUDIT : executa
    IM_USER ||--o{ IM_ADMIN_AUDIT : executa
```

## Tabelas

| Tabela | Finalidade | Relações e regras principais |
| --- | --- | --- |
| `im_user` | Pessoa ou conta de sistema. | `email` único (sem diferenciar maiúsculas) e `google_id` único; `google_id` é nulo se e somente se a conta é de sistema. `is_administrator`, `active`, `password_hash` (só contas por senha) e `token_version` (invalida sessões). |
| `im_sector` | Setor responsável por bens. | `name` único; pode ser desativado. |
| `im_role` | Cargo. | `name` único; permissões por associação N:N. |
| `im_permission` | Permissão. | `name` único. |
| `im_role_permission` | Associação cargo-permissão. | Chave composta `id_role` e `id_permission`. |
| `im_sector_allocation` | Pessoa em um setor, com um cargo. | `id_user`, `id_sector` e `id_role` obrigatórios. |
| `im_room` | Sala de um setor. | `normalized_name` (sem caixa, acento e espaços repetidos) é único por setor. |
| `im_inventory` | Inventário. | Pertence a um setor (`id_sector`) e a um responsável (`id_user`). Nome único por responsável. `status` é `EM_ANDAMENTO` ou `CONCLUIDO`, e só o concluído tem `completed_at`. |
| `im_item` | Bem de um inventário. | Código único dentro do inventário; `validation_status` é `PENDENTE`, `VALIDADO` ou `NAO_LOCALIZADO`; `id_room` é a sala cadastrada e `id_found_room` a sala em que foi encontrado; `notes_version` controla edição concorrente das observações. |
| `im_observation` | Observação textual de um item. | Conteúdo e item obrigatórios. |
| `im_item_audit` | Trilha de conferência dos itens. | Autor, setor, papel, evento, sala esperada e encontrada, divergência. |
| `im_inventory_audit` | Trilha de inventários, itens, exportações e envios. | Ids sem chave estrangeira para o item, para o histórico não impedir a exclusão. |
| `im_admin_audit` | Trilha de atos administrativos. | Setor, cargo, sala, alocação, papel de administrador e ativação de usuário. |
| `im_revoked_token` | Sessões encerradas no logout. | Identificador do token e validade. |

## Cargos e permissões

| Permissão | O que permite no setor |
| --- | --- |
| `VIEW_SECTOR` (Consultar) | Ler inventários, itens e observações; é a base das demais. |
| `MANAGE_ITEM` (Gerenciar Item) | Validar itens e registrar observações. |
| `MANAGE_SECTOR` (Gerenciar Setor) | Gerenciar inventários e itens e alocar pessoas. |

Cargos iniciais: **Gestor de Setor**, **Operador de Campo** e **Consulta**. O administrador não é um cargo: é a coluna `is_administrator`. O código confere permissões, nunca nomes de cargo.

## Regras de negócio

- Quem usa o Google não tem senha no banco; `GOOGLE_ALLOWED_DOMAINS` restringe a criação de usuários.
- Valores monetários são armazenados em centavos; QR Codes são UUIDs persistidos.
- O inventário só é finalizado sem itens pendentes.
- Itens com histórico de conferência não são excluídos.
- As unicidades (nome do inventário, código do item, sala, setor) são garantidas pelo banco, inclusive sob concorrência.

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-09-08 | Criação do documento inicial. |
| 2.0 | 2026-09-27 | Atualização para organizações, setores, perfis e permissões. |
| 3.0 | 2026-12-08 | Reescrito para o modelo atual: setores, cargos por alocação, salas, auditorias e revogação de sessão. |
