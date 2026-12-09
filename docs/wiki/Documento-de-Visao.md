# Documento de Visão

## Produto

O **Inventarium** e uma plataforma de apoio ao inventário patrimonial do IFPE. A solucao nasceu no contexto academico da disciplina de Engenharia de Software e foi organizada como um monorepo com backend, aplicação web e documentação versionada.

A proposta e reduzir trabalho manual no tombamento e na conferencia de bens, reunindo cadastro de inventários, importação de planilhas, consulta de itens, geração de etiquetas com QR Code e autenticação institucional via Google.

## Problema

O controle patrimonial depende de informações confiáveis sobre bens, responsáveis, localização e situação dos itens. Quando esse processo fica espalhado em planilhas, registros manuais e ferramentas desconectadas, a equipe perde rastreabilidade e gasta mais tempo em conferências repetidas.

O Inventarium busca atacar esse ponto: centralizar dados operacionais do inventário e facilitar o uso em campo, sem tentar substituir todos os sistemas administrativos institucionais.

## Contexto

O IFPE precisa levantar periodicamente os bens sob responsabilidade de cada setor. O trabalho é feito em campo, sala a sala, por servidores que nem sempre são os mesmos que consolidam o resultado, e os sistemas administrativos oficiais não são substituídos por este projeto: o Inventarium apoia a coleta e a conferência. O desenvolvimento acontece na disciplina de Projeto Integrador, por uma equipe de três pessoas.

## Objetivo

Oferecer uma ferramenta simples e rastreavel para apoiar equipes de patrimônio no cadastro, consulta, conferencia e documentação de bens patrimoniais.

O produto deve permitir que a equipe:

- crie e acompanhe inventários;
- importe itens a partir de planilhas;
- consulte e edite dados patrimoniais;
- registre observações;
- confira itens lendo a etiqueta pela câmera ou por um leitor;
- controle o acesso por setor e consulte a trilha de auditoria;
- gere etiquetas em PDF com QR Code;
- exporte informações em planilha;
- use autenticação institucional com conta Google;
- opere com frontend web e backend API.

## Publico-Alvo

| Publico | Necessidade principal |
| --- | --- |
| Equipe de patrimônio | Registrar, conferir e consultar bens com menos retrabalho. |
| Servidores envolvidos no levantamento | Acessar informações de inventário e apoiar a validação fisica dos itens. |
| Gestores, docentes e avaliadores | Entender escopo, andamento, arquitetura e qualidade dos artefatos do projeto. |
| Equipe de desenvolvimento | Evoluir o sistema com branch, PR, CI/CD, documentação e releases rastreaveis. |

## Escopo Atual

- inventários por setor, com salas, prazo e finalização;
- importação de CSV, exportação e envio de planilha XLSX, etiquetas em PDF com QR Code;
- conferência de itens com leitura de código, item não localizado, divergência de sala e observações;
- usuários, setores, cargos e permissões, com autorização aplicada no servidor;
- trilhas de auditoria de itens, inventários e atos administrativos;
- login com Google e JWT próprio, com encerramento de sessão no servidor;
- produção na OCI com HTTPS, WAF, backups, observabilidade e alertas;
- releases automatizadas, com imagens no GHCR e deploy pelo Portainer.

## Fora do Escopo Atual

- substituição de sistemas institucionais como SUAP ou SIPAC;
- fluxo formal de transferência, baixa, acautelamento ou desfazimento de bens;
- módulo financeiro ou contábil e gestão de contratos;
- integração automática com sistemas administrativos;
- aplicativo mobile nativo e uso sem conexão;
- alta disponibilidade (há uma única máquina de aplicação).

## Restrições

| Restrição | Efeito |
| --- | --- |
| Prazo de um período letivo e equipe de três pessoas | Escopo focado na conferência patrimonial |
| Orçamento mínimo | Duas máquinas virtuais pequenas na OCI; banco na mesma máquina da aplicação |
| Login institucional | Exige conta Google de um domínio autorizado |
| Dados pessoais de servidores | Tratamento limitado pela LGPD; base legal e retenção dependem da instituição |
| Câmera do celular | Exige HTTPS e permissão do navegador |

## Riscos Iniciais

| Risco | Impacto | Mitigação | Situação |
| --- | --- | --- | --- |
| Acesso a dados de outro setor | Alto | Autorização no servidor e testes negativos | Mitigado |
| Perda do banco de dados | Alto | Backup diário em bucket privado e procedimento de restauração | Mitigado |
| Indisponibilidade da única máquina | Alto | Alertas, rollback por tag e infraestrutura como código | Aceito |
| Ataques pela internet | Alto | WAF, rate limit, HTTPS e varreduras na esteira | Mitigado |
| Planilhas com formatos inesperados | Médio | Validação antes de importar; ou entra tudo ou nada | Mitigado |
| Dependência do Google para login | Médio | Conta de administração por senha como alternativa | Mitigado em parte |
| Adoção pela equipe de patrimônio | Médio | Interface simples, uso no celular e manual | A validar com usuários |

## Visão de Uso

```mermaid
flowchart LR
    equipe["Equipe de patrimônio"]
    borda["Load Balancer + WAF"]
    web["Aplicação Web"]
    api["Backend API"]
    banco["PostgreSQL"]
    google["Google Identity"]
    arquivos["Planilhas e PDFs"]

    equipe -->|"Login, cadastro, consulta e acompanhamento"| borda
    borda --> web
    web -->|"Requisições autenticadas"| api
    api -->|"Valida identidade"| google
    api -->|"Persiste inventários, itens e usuários"| banco
    api -->|"Importa, exporta e gera etiquetas"| arquivos
```

## Stakeholders

| Stakeholder | Interesse no projeto |
| --- | --- |
| Demandante academica | Acompanhar se a solucao atende ao problema proposto. |
| Equipe de patrimônio | Usar a ferramenta para reduzir esforco operacional. |
| Equipe de desenvolvimento | Manter código, documentação, segurança e automações. |
| Avaliadores do projeto | Verificar clareza, rastreabilidade e maturidade técnica. |
| Instituicao | Avaliar potencial de evolucao para apoiar processos patrimoniais. |

## Requisitos e Backlog

O backlog e os requisitos operacionais devem ficar no **GitHub Project**, porque e lá que o trabalho muda de estado, recebe responsáveis, prioridade, issues e acompanhamento do ciclo.

A wiki não deve duplicar esse backlog. O papel dela e registrar a visão do produto, decisões técnicas, arquitetura, segurança, operação e links para a fonte operacional quando necessário.

## Critérios de Sucesso

O projeto e considerado bem encaminhado quando:

- a equipe consegue subir o ambiente local pelo guia operacional;
- os artefatos principais da wiki estao publicados e navegaveis;
- as mudanças passam por issue, branch, PR e revisão;
- as imagens de backend e frontend são buildadas e escaneadas;
- a autenticação Google e as permissões são tratadas no backend;
- riscos de segurança conhecidos estao documentados e priorizados;
- cada release pode ser gerada a partir de um pull request rastreavel para `main`.

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-09-15 | Criação do documento de visão do projeto. |
| 2.0 | 2026-12-08 | Contexto, restrições, riscos e escopo atualizado. |
