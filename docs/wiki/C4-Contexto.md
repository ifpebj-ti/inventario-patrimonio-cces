# C4 — Contexto do sistema

## Propósito

O Inventarium é uma aplicação web para a gestão e a conferência de patrimônios institucionais: criar inventários por setor, importar itens por planilha, conferir os bens (inclusive lendo o código pela câmera), registrar observações, manter a trilha de auditoria e exportar ou enviar o resultado por e-mail.

Este diagrama mostra o sistema como uma caixa, as pessoas e os sistemas externos. Os detalhes internos estão nos níveis de [containers](C4-Containers) e [componentes](C4-Componentes).

```mermaid
flowchart LR
    admin["Administrador do sistema"]
    gestor["Gestor de setor"]
    operador["Operador e Consulta"]
    equipe["Equipe de operação"]
    borda["Borda na OCI<br/>Load Balancer + WAF"]
    sistema["Inventarium<br/>Gestão e conferência patrimonial"]
    google["Google Identity Services"]
    smtp["Servidor SMTP do Gmail"]
    discord["Discord<br/>Canal de alertas"]
    github["GitHub<br/>Código, CI/CD, imagens e Wiki"]

    admin -->|"HTTPS"| borda
    gestor -->|"HTTPS"| borda
    operador -->|"HTTPS"| borda
    borda -->|"tráfego filtrado"| sistema
    sistema -->|"valida ID token"| google
    sistema -->|"envia planilha"| smtp
    sistema -->|"alertas"| discord
    discord -->|"avisa"| equipe
    github -->|"publica imagens e aciona o deploy"| sistema
```

## Pessoas e responsabilidades

O acesso é decidido pelo backend: o administrador vê e gerencia tudo; os demais dependem do **cargo na alocação em cada setor**, então a mesma pessoa pode ser gestora em um setor e só consultar outro. As permissões de cada cargo são dados editáveis.

| Pessoa | O que faz |
| --- | --- |
| Administrador do sistema | Mantém setores, cargos, permissões, salas, alocações e usuários; vê todos os inventários. |
| Gestor de setor (`MANAGE_SECTOR`) | Cria e gerencia os inventários do setor e aloca pessoas em cargos sem gestão. |
| Operador (`MANAGE_ITEM`) | Confere itens e registra observações, sem criar nem finalizar inventários. |
| Consulta (`VIEW_SECTOR`) | Lê inventários, itens e observações do setor, sem alterar. |
| Equipe de operação | Recebe os alertas no Discord e opera a infraestrutura. |

## Sistemas externos e fronteiras

| Sistema | Integração | Finalidade |
| --- | --- | --- |
| Load Balancer e WAF da OCI | Todo acesso web passa por eles antes de chegar à VM. | Terminar o TLS, bloquear ataques conhecidos e limitar requisições por IP. |
| Google Identity Services | O frontend obtém um ID token, validado pela API antes de emitir o JWT próprio. | Login institucional. |
| Gmail SMTP | A API envia a planilha XLSX como anexo. | Compartilhar resultados. |
| Discord | O Alertmanager envia os alertas por webhook. | Avisar a equipe de incidentes. |
| GitHub | Repositório, CI/CD, releases, imagens no GHCR e Wiki. | Entrega e documentação. |
