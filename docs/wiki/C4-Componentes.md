# C4 — Componentes da API

## Escopo deste diagrama

Detalha o container de backend, onde ficam as regras de negócio e a autorização. Antes de chegar à API, a requisição passa pelo WAF e pelo Nginx (veja [containers](C4-Containers)); eles **não substituem** a autorização feita aqui.

```mermaid
flowchart LR
    cliente["Frontend, via WAF e Nginx"]

    subgraph api["API Spring Boot"]
        filtro["SecurityConfig e SecurityFilter<br/>JWT, revogação e CORS"]
        controladores["Controladores REST<br/>Auth, Inventory, Item, ItemAudit,<br/>User, Sector, Room, Role e Permission"]
        auth["AuthenticationService, SessionService<br/>e LoginAttemptLimiter"]
        autorizacao["AuthorizationService<br/>administrador ou cargo no setor"]
        patrimonio["InventoryService e ItemService"]
        estrutura["Setores, salas, cargos,<br/>alocações e usuários"]
        auditoria["Auditoria de item,<br/>inventário e administração"]
        arquivos["Planilhas e etiquetas PDF/QR"]
        email["SheetShareService e EmailService"]
        repos["Repositórios Spring Data JPA"]
        liquibase["Liquibase"]
    end

    banco[("PostgreSQL")]
    google["Google Identity Services"]
    smtp["Gmail SMTP"]

    cliente -->|"REST + JWT"| filtro
    filtro --> controladores
    controladores --> auth
    controladores --> patrimonio
    controladores --> estrutura
    controladores --> arquivos
    controladores --> email
    patrimonio --> autorizacao
    estrutura --> autorizacao
    patrimonio --> auditoria
    estrutura --> auditoria
    auth --> google
    email --> smtp
    auth --> repos
    autorizacao --> repos
    patrimonio --> repos
    estrutura --> repos
    auditoria --> repos
    repos --> banco
    liquibase --> banco
```

## Componentes

| Componente | Responsabilidade | Onde está |
| --- | --- | --- |
| Controladores REST | Traduzem HTTP em operações de aplicação. | `controller` |
| Segurança | API stateless sem CSRF; só o login, a documentação OpenAPI, o `/error` e o Actuator (na porta de gerenciamento) dispensam token. Erros em formato RFC 7807. | `security` |
| Autenticação e sessão | Valida o ID token do Google, emite o JWT, revoga no logout e limita tentativas de login por senha. | `service/auth`, `providers` |
| Autorização | Administrador vê e gerencia tudo; os demais dependem das permissões do cargo no setor. Recurso inexistente e recurso sem acesso respondem igual. | `AuthorizationService` |
| Serviços patrimoniais | Inventários, itens, observações, conferência e finalização. | `InventoryService`, `ItemService` |
| Estrutura | Setores, salas, cargos, permissões, alocações e usuários. | `SectorService`, `RoomService`, `RoleService`, `PermissionService`, `SectorAllocationService`, `UserService` |
| Auditoria | Registra quem fez o quê em itens, inventários e atos administrativos. | `ItemAuditService`, `InventoryAuditService`, `AdminAuditService` |
| Arquivos e e-mail | Importa CSV, exporta XLSX, gera etiquetas e envia planilhas com limite de envios. | `service/generateSheet`, `service/generatePdf`, `SheetShareService` |
| Persistência | Repositórios JPA e migrações Liquibase. | `repository`, `resources/db/changelog` |

O contrato de setores, cargos e permissões está em [API de Setor, Perfil e Permissões](./API-Setor-Perfil-e-Permissoes).
