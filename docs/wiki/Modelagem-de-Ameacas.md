# Modelagem de Ameaças

Está página documenta a modelagem de ameaças STRIDE do Inventarium e referencia os arquivos importáveis no OWASP Threat Dragon.

O modelo atual cobre a aplicação Web, a API Spring Boot, o PostgreSQL, o login com Google e o envio de planilhas por e-mail. O aplicativo mobile foi tratado como fora do escopo deste modelo porque está descontinuado no momento. A infraestrutura de produção na OCI (Nginx, TLS, Portainer, backups e observabilidade) já está definida e suas ameaças estão tabeladas na seção "Ameaças da infraestrutura de produção (OCI)", mais abaixo; elas ainda precisam ser desenhadas em um segundo diagrama do Threat Dragon.

## Arquivos do Threat Dragon e versionamento

O artefato importável é versionado por data no nome do arquivo, no formato `inventarium-threat-model-stride-AAAA-MM-DD.json`. A data identifica a revisão do modelo e permite consultar facilmente a evolução na wiki; o histórico de commits do Git preserva também as alterações dentro de cada revisão.

Não se deve sobrescrever uma revisão já publicada. Ao revisar a superfície de ataque, crie uma cópia com a data da nova revisão, atualize este índice para apontar a mais recente e mantenha as versões anteriores como evidência histórica.

| Revisão | Arquivo | Situação |
| --- | --- | --- |
| 2026-09-14 | [inventarium-threat-model-stride-2026-09-14.json](./assets/inventarium-threat-model-stride-2026-09-14.json) | Modelo inicial versionado; mantido como evidência histórica. |
| 2026-10-11 | [inventarium-threat-model-stride-2026-10-11.json](./assets/inventarium-threat-model-stride-2026-10-11.json) | Revisão atual: ameaça 15 (CORS) passa a `Mitigated`. As ameaças de infraestrutura estão na seção abaixo e ainda não fazem parte do diagrama. |

Para abrir:

1. Acesse o OWASP Threat Dragon.
2. Escolha a opcao de abrir/importar modelo existente.
3. Selecione o arquivo da revisão desejada em `docs/wiki/assets/`.
4. Revise o diagrama `Inventarium - Application Data Flow`.
5. Use a lista de ameaças do próprio Threat Dragon para atualizar status, severidade, mitigacoes e responsáveis.

## Escopo

Elementos modelados:

- usuário institucional no navegador;
- frontend Web em Next.js;
- backend API em Spring Boot;
- PostgreSQL;
- Google Identity Services;
- Gmail/SMTP;
- fluxos HTTPS, Bearer JWT, uploads XLSX, PDF/XLSX e JDBC.

Fora do escopo deste diagrama:

- diagrama da infraestrutura de produção no Threat Dragon (as ameaças estão tabeladas abaixo);
- pipeline CI/CD e supply chain de imagens;
- politicas de backup e restauração;
- operação e observabilidade;
- aplicativo mobile descontinuado.

## Resumo dos riscos

O modelo possui 21 ameaças registradas:

- 4 críticas abertas;
- 7 altas abertas;
- 7 medias abertas;
- 2 altas mitigadas;
- 1 media mitigada (CORS).

As ameaças críticas abertas estao concentradas em autorização por objeto e exposicao de dados:

- alteracao de itens ou inventários sem validação consistente de ownership;
- consulta, PDF ou exportação de inventário de outro usuário;
- elevacao de privilegio por BOLA/IDOR;
- exfiltracao de inventário para e-mail arbitrario.

## Ameaças registradas

| ID | Severidade | Status | STRIDE | Ponto | Ameaca |
| --- | --- | --- | --- | --- | --- |
| 1 | High | Mitigated | Spoofing | Google Identity / Services | Token de identidade Google falsificado ou adulterado |
| 2 | High | Open | Information disclosure | Frontend Web / Next.js / Browser | Exposicao do JWT da aplicação a scripts do navegador |
| 3 | High | Open | Spoofing | Backend API / Spring Boot | Vinculacao de conta apenas pelo e-mail do Google |
| 4 | Critical | Open | Tampering | Backend API / Spring Boot | Alteracao de itens ou inventários sem validação de ownership |
| 5 | Critical | Open | Information disclosure | Backend API / Spring Boot | Consulta, PDF ou exportação de inventário de outro usuário |
| 6 | High | Open | Repudiation | Backend API / Spring Boot | Ausencia de trilha de auditoria para operações críticas |
| 7 | High | Open | Denial of service | Backend API / Spring Boot | Exaustao de recursos por importação e geração de arquivos |
| 8 | Critical | Open | Elevation of privilege | Backend API / Spring Boot | Elevacao de privilegio por BOLA/IDOR |
| 9 | High | Open | Information disclosure | PostgreSQL | Exposicao do volume ou backup do PostgreSQL |
| 10 | High | Open | Tampering | PostgreSQL | Alteracao direta do banco apos comprometimento de credenciais |
| 11 | Critical | Open | Information disclosure | Planilha XLSX + mensagem | Exfiltracao de inventário para endereco de e-mail arbitrario |
| 12 | Medium | Open | Denial of service | Planilha XLSX + mensagem | Abuso do servico de e-mail por requisições repetidas |
| 13 | High | Mitigated | Tampering | REST API + Bearer JWT + uploads | Interceptacao ou alteracao do trafego cliente-API |
| 14 | Medium | Open | Spoofing | Backend API / Spring Boot | JWT da aplicação sem revogacao ou rotacao de sessão |
| 15 | Medium | Mitigated | Tampering | Backend API / Spring Boot | CORS permissivo para origens não confiáveis |
| 16 | Medium | Open | Information disclosure | Backend API / Spring Boot | Enumeracao de IDs por respostas e tempos diferentes |
| 17 | High | Open | Denial of service | REST API + Bearer JWT + uploads | Upload XLSX malformado ou zip bomb contra o parser |
| 18 | Medium | Open | Information disclosure | JWT + dados + PDF/XLSX | Formula injection em planilhas exportadas |
| 19 | Medium | Open | Information disclosure | Consultas e persistência | Trafego JDBC sem criptografia explicita no modelo |
| 20 | Medium | Open | Elevation of privilege | PostgreSQL | Privilegio excessivo da credencial da aplicação no banco |
| 21 | Medium | Open | Tampering | Frontend Web / Next.js / Browser | Ausencia de baseline CSP para reduzir impacto de XSS |

## Achados adicionados nesta revisão

Os itens 14 a 21 foram adicionados ao JSON versionado a partir da leitura do código e dos fluxos ja modelados:

- token da aplicação sem revogacao server-side;
- CORS permissivo em controllers;
- possibilidade de enumeracao de IDs por respostas diferentes;
- risco de zip bomb ou arquivo XLSX malformado no upload;
- formula injection em planilhas exportadas;
- trafego JDBC sem criptografia explicita no modelo;
- privilegio excessivo da credencial de runtime no banco;
- falta de baseline CSP para reduzir impacto de XSS.

## Revisão de status em 2026-12-06

A tabela acima registra o estado da revisão de 2026-10-11, que é o do JSON versionado. Conferindo o código da v8.6.4, estes itens mudaram. O JSON do Threat Dragon **ainda não foi atualizado**: uma nova revisão datada do arquivo continua pendente.

| ID | Estado atual | Evidência |
| --- | --- | --- |
| 3 | Mitigated | O login recusa conta cujo identificador do Google difere do cadastrado e conta desativada (`UserService`) |
| 4, 5 e 8 | Mitigated | A autorização por setor é conferida no service em toda leitura, escrita e exportação, com testes negativos entre perfis e setores (`AccessControlE2ETest`, `ViewPermissionE2ETest`, `SectorMembersE2ETest`) |
| 6 | Mitigated | Auditoria de cada ação sobre itens (`im_item_audit`), de cada exportação ou envio, inclusive os recusados, e dos atos sobre inventário e itens (`im_inventory_audit`), e dos atos administrativos: setor, cargo, sala, alocação, papel de administrador e ativação de usuário (`im_admin_audit`, na mesma transação do ato). Cada linha leva o papel de quem agiu (`AdminAuditE2ETest`) |
| 11 | Mitigated | O e-mail de destino só aceita o domínio permitido, com limite de envios e auditoria (`SheetShareE2ETest`) |
| 12 | Mitigated | No máximo 10 envios por hora por usuário |
| 14 | Mitigated | `POST /auth/logout` revoga a sessão no servidor; o JWT dura 8 horas e carrega `jti` e versão de sessão (`SessionRevocationE2ETest`) |
| 21 | Mitigated, com ressalva | A CSP está imposta; mantém `'unsafe-inline'` em scripts por causa do Next.js |
| 2 | Open, reduzido | O cookie ganhou `Secure` e a CSP está imposta, mas o token continua legível por JavaScript (sem `HttpOnly`) |
| 7 e 17 | Open, mudou | A importação é só CSV (o XLSX deixou de ser lido), tudo ou nada; vale o limite padrão do Spring para o tamanho do arquivo e não há limite explícito de linhas |
| 18 | Open, risco baixo | A exportação é XLSX com células de texto, então valores iniciados por `=` não viram fórmula; falta um teste que prove isso |
| 9, 10, 16, 19 e 20 | Open | Sem mudança conferida. O usuário do banco usado pela aplicação tem privilégios amplos e a conexão JDBC não usa TLS |

O [Guia de Segurança e Privacidade](./Guia-de-Seguranca-e-Privacidade) resume os controles ativos e as limitações para quem não é da equipe técnica.

## Ameaças da infraestrutura de produção (OCI)

Revisão de 2026-10-11, referente ao ADR 0006 (veja [Architecture Decision Records](./Architecture-Decision-Records)) e ao [runbook de deploy](./Deploy-em-Producao-OCI). Estas ameaças ainda não estão no JSON do Threat Dragon; entrarão em um segundo diagrama da infraestrutura. Cada linha traz o controle já implementado e o risco que continua aberto.

| ID | Ameaça | Controle implementado | Risco residual / ação |
| --- | --- | --- | --- |
| I-1 | Quem alcança a UI do Portainer controla o Docker (e, na prática, a VM), pois ele monta `docker.sock` | Portainer escuta só em `127.0.0.1:9443`; o NSG não expõe a 9443; a UI só abre em `portainer.<domínio>` para os IPs de `allowed_admin_cidrs` (Nginx); senha inicial aleatória; versão fixa | Sem MFA no Portainer CE; IP residencial dinâmico pode exigir atualização da allowlist. Avaliar VPN/túnel se o IP de admin não for estável |
| I-2 | Webhook de redeploy exposto à internet | Só `POST` no caminho `/api/stacks/webhooks/<uuid>`, com rate limit; o UUID funciona como segredo; todo o resto do Portainer exige allowlist | Quem obtiver a URL dispara um redeploy (puxa imagens do GHCR da organização, não código do atacante). Se vazar, recriar o webhook no Portainer e atualizar o secret. A URL fica em um secret de repositório do GitHub (mascarada nos logs do job `deploy-production`) |
| I-3 | Interceptação, downgrade ou conteúdo misto | Redirecionamento 80→443, TLS 1.2/1.3, sem tickets de sessão, HSTS de 1 ano com `includeSubDomains`; cookie de sessão `Secure` em HTTPS | `preload` não é usado |
| I-4 | Certificado expira sem ninguém perceber | Renovação automática 2x ao dia (`inventarium-certbot-renew.timer`) e e-mail de aviso do Let's Encrypt | Falha de renovação é silenciosa até gerar alerta na observabilidade. Acompanhar `systemctl list-timers` |
| I-5 | SonarQube público (o scanner do GitHub precisa alcançá-lo) | Login obrigatório (`sonar.forceAuthentication`), versão fixa, rate limit no Nginx | Superfície exposta a vulnerabilidades do Sonar; manter a versão atualizada |
| I-6 | Vazamento de segredos de runtime | Segredos nunca passam pelo Terraform nem pelo user-data: o `.env` vai por `scp`, é lido pelo script e apagado (`shred`); as variáveis ficam na stack do Portainer | Quem acessa o Portainer lê os segredos da stack; o volume `portainer_data` deve ser tratado como sensível |
| I-7 | Perda ou vazamento de backup do Postgres | Dump diário em bucket privado do Object Storage (criptografado em repouso), enviado por instance principal com permissão restrita a esse bucket, retenção de 30 dias; cópias locais `0600` por 7 dias | Sem criptografia adicional no lado do cliente; o restore drill precisa ser executado e registrado |
| I-8 | Supply chain: imagem comprometida chega à produção via webhook | Imagens só são publicadas após os scans Trivy do release; imagens do GHCR são da própria organização | Tag `latest` é mutável e só é movida depois dos scans do Trivy; rollback por `IMAGE_TAG` fixo (`vX.Y.Z`). Migrações do Liquibase não são revertidas pelo rollback de imagem |
| I-9 | IP de cliente forjado para burlar o limite de login por IP | O limite por IP é do Nginx (zona `auth`, só no `/auth/login`), que usa o IP real da conexão (`$remote_addr`) e sobrescreve `X-Forwarded-For`; o limite por usuário, no backend, não depende de IP | Com o Load Balancer da OCI à frente (ADR 0009), o `$remote_addr` passaria a ser o do LB; por isso o Nginx usa `real_ip` com `LB_CIDR` (ver I-18). Qualquer outro CDN ou proxy à frente exigiria o mesmo ajuste |
| I-10 | Exposição de endpoints internos (Actuator) | O Actuator só existe na porta de gerenciamento do backend (8081, publicada em loopback); a porta pública da API não o serve (403) e o Nginx encaminha à 8081 apenas o health, com regex exata; o resto de `/actuator/` devolve 404 (testado no backend e no CI) | `/actuator/prometheus` não tem autenticação: quem alcançar a 8081 (outros containers da rede Docker ou processo local na VM) lê métricas da JVM |
| I-11 | Acesso remoto indevido à VM | SSH só por chave e só para `allowed_ssh_cidrs`; VM de observabilidade sem IP público | Manter a allowlist atualizada |
| I-12 | XSS no front por política de conteúdo frouxa | CSP imposta; `frame-ancestors 'none'`, `object-src 'none'`, `base-uri 'self'` | A CSP mantém `'unsafe-inline'` em scripts por causa do Next.js (relacionado à ameaça 21); nonce fica como evolução. O token segue legível por JavaScript (cookie sem `HttpOnly`) |
| I-13 | Telemetria sem autenticação (Loki, Tempo e Prometheus) alcançável por quem tomar a VM da aplicação | NSG libera as portas só para a subnet da aplicação; a VM de observabilidade não tem IP público; Grafana e SonarQube públicos, mas com login obrigatório (ver I-17) | Um processo comprometido na VM da aplicação pode ler ou escrever telemetria. Não registrar dados sensíveis em logs e traces; avaliar autenticação nos receptores |
| I-14 | Esgotamento de memória ou disco da VM de observabilidade | Limite de memória em todos os serviços (testado no CI) e retenção curta (15 dias métricas, 7 dias logs, 3 dias traces) | Dados sem backup; o disco precisa ser acompanhado e a retenção ajustada |
| I-15 | O coletor Alloy usa o socket do Docker e lê o sistema de arquivos do host; se for comprometido, equivale a controle do Docker | Imagem com versão fixa; montagens do host, `/proc`, `/sys` e do socket somente leitura (testado no CI); sem porta externa (interface em `127.0.0.1`); limite de memória; sem privilégios extras (`privileged` proibido por teste) | O socket do Docker mesmo somente leitura permite chamar a API completa: o risco é o mesmo do Portainer. Não registrar dados sensíveis em logs, pois o Alloy os envia ao Loki, que não tem autenticação |
| I-16 | Traces e logs com dados sensíveis (tokens, e-mails) enviados ao Tempo e ao Loki sem autenticação | Os traces só têm o nome e o modelo da rota (`http get /sectors`), nunca o corpo nem cabeçalhos; o teste de integração garante que as métricas não vazam `Bearer` nem JWT; um filtro descarta os spans do Actuator e do filtro do Security | Não registrar dados pessoais em mensagens de log (o Alloy as envia ao Loki); revisar antes de adicionar atributos aos spans |
| I-17 | Grafana público na internet: força bruta de senha, uso do usuário `admin` conhecido, acesso anônimo ou a dashboards públicos, exploração de vulnerabilidade do Grafana | Login obrigatório (acesso anônimo, cadastro, dashboards públicos, snapshots externos e `/metrics` desligados; cookie só por HTTPS); bloqueio de usuário do próprio Grafana após falhas seguidas; Nginx limita `POST /login` por IP (10 por minuto) e o uso geral (30 por segundo); senha do `admin` aleatória gerada na VM; versão da imagem fixa; usuários de consulta com papel Viewer; decisão aceita pelo professor para ambiente de homologação (ADR 0008) | Sem segundo fator; o nome `admin` é conhecido; vulnerabilidades do Grafana ficam expostas até atualizar a imagem. Em produção real, voltar à allowlist, VPN ou login corporativo |
| I-18 | `X-Forwarded-For` forjado, ou acesso direto à VM, para burlar o limite de login por IP, a allowlist do Portainer ou o WAF quando há Load Balancer na frente | O Nginx só confia em `X-Forwarded-For` quando a conexão vem de `LB_CIDR` (arquivo `real-ip.conf` gerado na VM, `real_ip_recursive on`): um cabeçalho forjado por quem chega direto é ignorado e, atrás do LB, o cliente forjado fica à esquerda do IP que o LB acrescenta; o `X-Forwarded-Proto` vem da porta 9080, não de cabeçalho; as portas 9080 e 9081 só aceitam o NSG e o CIDR do LB (NSG, firewalld e allowlist do Nginx); o NSG da VM não aceita 80 e 443 da internet (08/12/2026), então o WAF não pode ser contornado pelo IP da VM; testado com Nginx real (`test-app-vm.sh`) | Se `LB_CIDR` estiver errado ou largo demais a confiança vaza; o trecho LB para Nginx é HTTP simples, protegido só pela rede (NSG); reabrir `allowed_web_cidrs` (rollback) volta a permitir o acesso que contorna o LB |
| I-19 | Ataques de camada 7 contra o front e a API (SQL injection, XSS, path traversal/LFI, execução de comandos, Log4Shell, varredura de vulnerabilidades) | WAF da OCI ligado ao Load Balancer (ADR 0009): grupos colaborativos OWASP de SQL injection, XSS, path traversal e RCE, mais regras individuais de alta precisão; em **bloqueio** desde o ADR 0014 (403 com CORS e `{"error":"blocked"}`; `DETECTION`, que só registra, é o rollback), validado por `infra/scripts/waf-test.sh` e por 72 h de log; limite geral por IP (429); o backend continua validando entradas (DTOs, consultas parametrizadas) e o Nginx mantém os limites finos | O WAF só protege quem entra pelo LB (único caminho web desde 08/12/2026; o rollback que reabre a VM remove essa garantia); inspeciona só os primeiros 8 KB do corpo e não pega SQL injection em JSON (o backend parametriza as consultas); falso positivo pode barrar tráfego legítimo (CSV, token Google, texto livre) e falso negativo deixa passar ataques novos ou ofuscados; as exceções do bloqueio dependem dos logs reais. O WAF reduz o risco, não substitui o código seguro. O OWASP ZAP (ADR 0011) verifica a aplicação em execução de forma informativa: scan passivo em produção após cada release e scan ativo semanal da API num stack efêmero; achados não bloqueiam a entrega |
| I-20 | Reconhecimento da API pelo contrato público (Swagger UI e `/v3/api-docs`) | O Nginx só atende os dois para os IPs de `allowed_admin_cidrs` | Os endpoints continuam protegidos por autenticação; o repositório é público, então o contrato pode ser deduzido do código |
| I-21 | Vazamento ou abuso do webhook do Discord dos alertas, e exposição de dados nos logs de acesso do Nginx enviados ao Loki | A URL do webhook fica só no arquivo `/opt/inventarium-observability/secrets/discord-webhook` (0600, dono 65534), lido pelo Alertmanager via `webhook_url_file`; é gravada por `set-discord-webhook.sh` sem eco e validada por formato; nenhum teste do CI aceita um webhook no repositório; os containers novos (Alertmanager e blackbox) não publicam porta e o NSG não mudou; o log do Nginx já omite a query string e o cabeçalho `Authorization` (`log_format redacted`), e host e método só viram rótulo se estiverem numa lista fechada, o que impede explodir a cardinalidade com valores forjados (ADR 0013) | Quem tiver a URL posta no canal: revogar e recriar o webhook no Discord e rodar o script de novo; o log de acesso no Loki guarda IP e User-Agent por 7 dias e o Grafana é público com login (I-17); sem verificador externo, a queda da VM de observabilidade só é percebida pela falta do heartbeat |
| I-22 | Exceção de limite do teste de carga esquecida ou usada para saturar a aplicação | Vazia por padrão, somente `/32`, só no limite por taxa (as regras de proteção do WAF e o limite do login continuam), aviso do instalador do Nginx e remoção na mesma janela (ADR 0015) | Durante o cenário de estresse o endereço liberado pode degradar o sistema para todos |

## Priorizacao sugerida

1. Corrigir autorização por ownership em todas as leituras, escritas, exportacoes, PDFs e envio por e-mail.
2. Adicionar testes negativos de BOLA/IDOR entre dois usuários diferentes.
3. Proteger exportacoes e envio por e-mail com ownership, auditoria e política de destinatarios.
4. Endurecer o processamento de XLSX com limites de tamanho, linhas, colunas, timeout e defesa contra zip bomb.
5. Reduzir impacto de XSS com CSP e considerar migracao do token para cookie `Secure`, `HttpOnly` e `SameSite`.
6. Implementar auditoria append-only para operações críticas.
7. Revisar credenciais de banco, TLS entre serviços e política de backup. O CORS foi tratado: a API só aceita as origens de `CORS_ALLOWED_ORIGINS` (ameaça 15), sem credenciais, e recusa `*` na inicialização.

## Critérios de manutenção

Atualize o modelo quando houver:

- novo endpoint autenticado;
- novo fluxo de arquivo, PDF, planilha ou e-mail;
- mudanca no login, token ou armazenamento de sessão;
- alteracao no modelo de permissões;
- mudanca de infraestrutura, rede, banco, backup ou observabilidade;
- correcao de uma ameaca, alterando seu status para `Mitigated` ou `Closed`.

Cada PR que altera a superfície de ataque deve revisar esta página e gerar uma nova versão datada do JSON do Threat Dragon, sem remover as revisões anteriores.
