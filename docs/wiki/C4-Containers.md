# C4 — Containers

## Visão de execução

O Inventarium é uma aplicação web Next.js que consome uma API REST em Spring Boot, com dados no PostgreSQL. Em produção, **todo o acesso web passa pelo Load Balancer com WAF da OCI** e depois pelo Nginx da VM. Não há aplicativo mobile no repositório.

```mermaid
flowchart LR
    usuario["Usuário institucional<br/>Navegador"]

    subgraph oci["Oracle Cloud"]
        lb["Load Balancer + WAF<br/>TLS, regras de proteção<br/>e limite por IP"]
        subgraph app["VM da aplicação"]
            nginx["Nginx<br/>cabeçalhos e rate limit"]
            web["Frontend<br/>Next.js 16 / React 19"]
            api["API REST<br/>Spring Boot / Java 21"]
            banco[("PostgreSQL 15")]
            alloy["Grafana Alloy<br/>coleta métricas e logs"]
        end
        subgraph obs["Observabilidade (VM privada)"]
            telemetria["Prometheus, Loki e Tempo"]
            grafana["Grafana"]
            alertas["Alertmanager"]
        end
        backups[("Object Storage<br/>backups do banco")]
    end

    google["Google Identity Services"]
    smtp["Gmail SMTP"]
    discord["Discord"]

    usuario -->|"HTTPS"| lb
    lb -->|"HTTP na rede privada"| nginx
    nginx -->|"front"| web
    nginx -->|"API: REST + Bearer JWT"| api
    nginx -->|"grafana.*"| grafana
    api -->|"JDBC"| banco
    api -->|"valida ID token"| google
    api -->|"XLSX anexo"| smtp
    banco -.->|"backup diário"| backups
    alloy -->|"métricas e logs"| telemetria
    api -->|"traces OTLP"| telemetria
    telemetria --> alertas
    grafana --> telemetria
    alertas -->|"webhook"| discord
```

## Containers

| Container | Tecnologia | Responsabilidade |
| --- | --- | --- |
| Load Balancer + WAF | Serviços gerenciados da OCI (`infra/terraform/oci`) | Entrada única, TLS, regras de proteção em modo bloqueio e limite de 1.800 requisições por minuto por IP. |
| Nginx | No host da VM da aplicação (`infra/nginx/app-vm`) | Roteamento por domínio, cabeçalhos de segurança, rate limit (API e login) e restrição de Portainer e Swagger a IPs de administração. |
| Frontend | Next.js 16, React 19, TypeScript e Tailwind (`frontend`) | Telas de login, inventários, itens, conferência com leitura de código pela câmera e administração. |
| API REST | Spring Boot, Java 21, Spring Security, JPA e Liquibase (`backend`) | Autenticação, autorização por setor, regras de inventário, auditoria, planilhas, etiquetas e e-mail. |
| PostgreSQL | PostgreSQL 15 em container | Dados do produto, trilhas de auditoria e tokens revogados. |
| Observabilidade | Alloy, Prometheus, Loki, Tempo, Grafana e Alertmanager (`infra/observability`, `infra/alloy`) | Métricas, logs, traces, painéis e alertas. A mesma VM hospeda o SonarQube. |

## Comunicação

1. O navegador acessa os domínios do projeto, que apontam para o Load Balancer. O WAF avalia a requisição antes de encaminhá-la ao Nginx. A VM não aceita acesso web direto da internet.
2. No login, o frontend obtém uma credencial do Google e a envia para `POST /auth/google`; a API a valida e devolve um JWT próprio. `POST /auth/login` (usuário e senha) existe para a conta de sistema e as contas de teste, ligadas só quando há senha configurada.
3. Nas demais requisições vai `Authorization: Bearer <JWT>`. A API não mantém sessão; o logout revoga o token.
4. O Liquibase aplica o esquema na inicialização. Importação e exportação de planilhas estão em [Validação de Planilha](./Validacao-de-Planilha).

## Ambiente local

O `docker-compose.yml` sobe somente frontend (porta 3000), backend (8080) e PostgreSQL (5433 no host), sem Load Balancer, WAF ou Nginx. O healthcheck do backend usa a porta de gerenciamento 8081, que em produção só existe em loopback. `SECURITY_TOKEN_SECRET` é obrigatório.

## Limites conhecidos

- Uma única VM de aplicação: cada deploy interrompe o serviço por alguns segundos.
- O banco divide a VM com a aplicação.
- Capacidade e gargalos medidos estão no [Relatório de Testes de Carga](./Relatorio-de-Testes-de-Carga).

A operação está em [Deploy em Produção na OCI](./Deploy-em-Producao-OCI), e as decisões nos ADRs 0006, 0007, 0009, 0013 e 0014.
