# Relatório de Testes de Carga

Testes executados em produção em **08/12/2026** com [k6](https://k6.io). Os horários desta página são de Brasília (UTC-3). Marco da Segunda Unidade; requisito [RNF-11](./Requisitos-do-Sistema).

## 1. Resumo

| Pergunta | Resposta |
| --- | --- |
| A aplicação suporta carga baixa, média e intensa? | **Sim.** Todas as metas foram atendidas nos seis cenários, sem nenhuma falha e sem nenhum erro 5xx visto pelo k6. A maior taxa medida foi de cerca de 195 req/s. |
| Onde aparecem os gargalos? | No pool de 10 conexões com o banco (cheio no fim do estresse), no uso de CPU da VM (68% no pico) e no tamanho das respostas de listagem de itens. |
| Qual componente falha primeiro? | Em operação normal, quem recusa primeiro é o **limitador do Nginx** (20 req/s por IP), de propósito. Sem os limitadores, **nada chegou a falhar** até 200 req/s; o primeiro recurso a saturar foi o pool do banco. |
| A proteção de borda funciona sob pico? | **Sim.** No cenário `pico`, o backend não passou de 20 req/s; WAF e Nginx recusaram o excesso com 429. |
| Os alertas avisam? | **Sim.** Os avisos chegaram ao canal do Discord nos três cenários que ultrapassaram os limiares. |

O ponto de ruptura do sistema **não foi encontrado**: o teste parou na taxa máxima planejada.

## 2. Ambiente

| Item | Valor |
| --- | --- |
| Caminho | Internet → Load Balancer da OCI com WAF em bloqueio → Nginx → backend → PostgreSQL |
| VM da aplicação | 4 vCPUs (2 OCPUs), 7,5 GiB de memória; frontend, backend e banco na mesma VM |
| Load Balancer | Flexível, de 10 a 100 Mbps |
| Banco | PostgreSQL 15; pool de 10 conexões no backend (padrão do HikariCP) |
| Limite do WAF | 1.800 requisições por minuto por IP; excedeu, bloqueia por 60 s com 429 |
| Limite do Nginx | 20 req/s por IP, rajada de 40; login com 10 por minuto |
| Versões testadas | `v8.7.1` (`smoke`, `baixa`, `media`), `v8.7.2` (`limite`, `pico`), `v8.8.2` (`estresse`) |
| Gerador de carga | k6 2.4.0 em container, em um único computador com internet residencial |
| Dados | Um inventário de teste com 1.000 itens, apagado ao final |

## 3. Metodologia

Cada iteração do k6 faz uma requisição, então a taxa configurada é a taxa em req/s. O login acontece uma vez, antes da carga.

| Operação | Peso |
| --- | --- |
| Sessão (`GET /auth/me`) | 20% |
| Listar inventários | 20% |
| Ler um item | 20% |
| Detalhe do inventário | 10% |
| Itens do inventário (até 2.000 por página) | 10% |
| Salas do setor | 10% |
| Validar planilha de 200 linhas | 7% |
| PDF com 10 etiquetas | 3% |

Nenhuma operação grava dados: validar item, importar, exportar e enviar e-mail ficaram de fora, porque criam auditoria permanente.

| Cenário | Taxa | Janela | Requisições | Proteção de borda |
| --- | --- | --- | --- | --- |
| `smoke` | 2 req/s, 50 s | 18:49 | 103 | Ligada |
| `baixa` | 5 req/s, 5 min | 18:50 a 18:55 | 1.502 | Ligada |
| `media` | 15 req/s, 10 min | 18:58 a 19:08 | 9.002 | Ligada |
| `limite` | 28 req/s, 5 min | 19:11 a 19:16 | 8.403 | Ligada |
| `pico` | 5 a 100 req/s, 3 min | 19:19 a 19:22 | 11.403 | Ligada |
| `estresse` | 10 a 200 req/s, 15 min | 21:29 a 21:44 | 82.652 | Limite por IP desligado **só para o IP do teste** ([ADR 0015](https://github.com/ifpebj-ti/inventario-patrimonio-cces/blob/main/docs/architecture/adr/0015-teste-de-carga-em-producao-com-excecao-temporaria.md)) |

**Metas:** p95 das respostas atendidas abaixo de 1,5 s, falhas abaixo de 1% e mais de 99% das respostas como esperado. Em `limite` e `pico`, o 429 é resposta esperada e não conta como falha.

## 4. Resultados

### Medido pelo k6 (cliente)

| Cenário | Requisições | req/s | p50 | p95 | p99 | Falhas | 429 | 5xx | Metas atendidas |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| smoke | 103 | 2.0 | 75 ms | 998 ms | 2169 ms | 0.00% | 0 | 0 | Sim |
| baixa | 1502 | 5.0 | 70 ms | 747 ms | 1140 ms | 0.00% | 0 | 0 | Sim |
| media | 9002 | 15.0 | 68 ms | 487 ms | 555 ms | 0.00% | 0 | 0 | Sim |
| limite | 8403 | 27.9 | 69 ms | 381 ms | 405 ms | 0.00% | 3755 | 0 | Sim |
| pico | 11403 | 59.8 | 68 ms | 377 ms | 396 ms | 0.00% | 9524 | 0 | Sim |
| estresse | 82652 | 91.7 | 67 ms | 383 ms | 423 ms | 0.00% | 0 | 0 | Sim |

A coluna `req/s` é a média da execução inteira; as latências são só das respostas atendidas (200).

### Medido no servidor (máximos da janela, Prometheus)

| Cenário | req/s no backend | p95 do backend | CPU da VM | Memória da VM | Conexões ativas | Conexões esperando | Heap | 429/s no Nginx |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| baixa | 5.0 | 165 ms | 4% | 33% | 0 | 0 | 156 MiB | - |
| media | 15.7 | 70 ms | 7% | 34% | 0 | 0 | 152 MiB | - |
| limite | 20.0 | 76 ms | 31% | 34% | 1 | 0 | 153 MiB | 8.0 |
| pico | 20.0 | 73 ms | 8% | 34% | 0 | 0 | 135 MiB | 26.9 |
| estresse | 195.0 | 119 ms | 68% | 34% | 10 | 2 | 160 MiB | - |

O `smoke` não teve métricas de servidor coletadas. Conexões e heap são amostras a cada 15 s, então picos mais curtos podem não aparecer.

### Evolução durante o estresse

| Horário | req/s no backend | p95 do backend | CPU da VM | Conexões ativas no banco |
| --- | --- | --- | --- | --- |
| 21:32 | 31 | 65 ms | 12% | 1 |
| 21:35 | 62 | 74 ms | 19% | 2 |
| 21:37 | 95 | 80 ms | 32% | 1 |
| 21:39 | 129 | 89 ms | 43% | 2 |
| 21:41 | 162 | 100 ms | 51% | 3 |
| 21:43 | 195 | 119 ms | 66% | 10 (2 esperando) |

### Gráficos do Grafana no estresse

Os gráficos abrangem 2 a 3 horas, e o Grafana suaviza as taxas nesse intervalo. Por isso alguns picos aparecem um pouco menores que os das tabelas, que usam janelas de 1 minuto.

![Painel do backend: requisições por status sobem até o pico às 21:44, latência p95 cresce até cerca de 105 ms e a listagem de itens é o endpoint mais lento](./assets/carga/2026-12-08/grafana-backend.png)

*Backend: nenhum erro 5xx, e `GET /inventory/inventory-items` é de longe o endpoint mais lento (média de até 120 ms, contra cerca de 30 ms do PDF de etiquetas).*

![Painel de infraestrutura: CPU sobe até cerca de 57%, a saída de rede chega a cerca de 6,4 MB por segundo e a memória fica estável](./assets/carga/2026-12-08/grafana-infraestrutura.png)

*Infraestrutura: CPU e saída de rede acompanham a carga; a memória não muda.*

## 5. Análise

### Latência

- A metade das respostas levou cerca de 70 ms em todos os cenários, mesmo com a carga 40 vezes maior que a de `baixa`.
- O p95 visto pelo cliente (377 a 998 ms) é bem maior que o do servidor (70 a 165 ms). No k6, a maior parte desse tempo é **recebimento da resposta**: no `baixa`, o p95 de recebimento foi de 613 ms contra 130 ms de espera. Isso aponta para as respostas grandes (listagem de itens) e para a rede do gerador, não para o processamento no backend.
- O p95 menor nos cenários mais intensos não significa que o sistema fica mais rápido sob carga. A variação acompanha o tempo de recebimento, que depende da rede do gerador.

### Gargalos

1. **Pool de conexões com o banco (10).** Quase vazio até 160 req/s e cheio, com 2 requisições esperando, na amostra de 195 req/s. Cada requisição autenticada faz duas consultas só para validar a sessão, antes da operação em si.
2. **CPU da VM.** Cresceu junto com a carga, até 68%. Mantida essa proporção, a saturação ficaria em torno de 280 a 300 req/s. **É uma estimativa, não foi medida.**
3. **Banda e tamanho das respostas.** O `estresse` trafegou 3,2 GB (cerca de 39 KB por resposta em média), e a saída de rede da VM chegou a cerca de 6,4 MB/s (perto de 51 Mbps) no gráfico do Grafana, metade do máximo de 100 Mbps do Load Balancer. A listagem de itens aceita `pageSize` sem teto, e não há compressão configurada no Nginx nem no backend.
4. **Memória não é gargalo:** 34% da VM e menos de 160 MiB de heap.

### Proteção sob pico

| Cenário | Enviadas | Recusadas pelo Nginx | Recusadas pelo WAF | Maior taxa no backend |
| --- | --- | --- | --- | --- |
| `limite` | 8.403 | 1.512 | 2.243 | 20 req/s |
| `pico` | 11.403 | 1.868 | 7.656 | 20 req/s |

- O que o WAF recusa não chega à VM: no `pico`, a CPU ficou em 8%.
- No `limite`, o WAF bloqueou um minuto inteiro (19:13), embora o Nginx tivesse recebido cerca de 1.680 requisições no minuto anterior, abaixo do limite de 1.800. **Não encontramos a causa.** Uma hipótese, não confirmada, é a contagem aproximada do WAF.
- O limite do WAF é por IP e vale para todos os endereços do projeto juntos: um bloqueio atinge, por 60 s, tudo o que aquele IP acessa.

![Painel de borda das 17h às 23h: patamares baixos nos cenários das 18:50 às 19:22, com respostas 429 no limite e no pico, o pico do estresse perto de 195 requisições por segundo às 21:44 e três períodos de alerta ativo](./assets/carga/2026-12-08/grafana-borda.png)

*Borda, com todos os cenários: `baixa` e `media` (18:50 a 19:08), `limite` e `pico` (19:11 a 19:22), com os 429, e `estresse` (21:29 a 21:44). Embaixo, os alertas ativos: `NginxRateLimitAcionado` duas vezes e `NginxPicoDeRequisicoes` uma. A latência do Nginx perto de 2 s **fora** dos testes vem da verificação externa de saúde da API (1,2 a 2 s por chamada), que é quase o único tráfego nesses momentos.*

### Alertas

| Cenário | Alerta disparado | Chegada no Discord |
| --- | --- | --- |
| `baixa`, `media` | Nenhum | Não se aplica |
| `limite` | `NginxRateLimitAcionado` (19:14 a 19:17) | 19:14, seguido da resolução |
| `pico` | `NginxRateLimitAcionado` (19:22 a 19:23) | 19:22, seguido da resolução |
| `estresse` | `NginxPicoDeRequisicoes` (21:34 a 21:44) | 21:34 e resolução às 21:44 |

Os horários são os do canal do Discord, e o Alertmanager não registrou falhas de entrega. `BackendPoolBancoSaturado` chegou a `pending` no `estresse` e não disparou, porque a saturação durou menos que os 2 minutos exigidos pela regra.

<img src="./assets/carga/2026-12-08/alertas-discord.png" alt="Canal inventarium-alertas do Discord com os alertas NginxRateLimitAcionado às 19:14 e 19:22 e NginxPicoDeRequisicoes às 21:34, cada um seguido da mensagem de resolvido" width="420">

## 6. Incidentes durante a janela

- **Indisponibilidade por deploy.** A release `v8.7.2` foi publicada às 19:10, entre `media` e `limite`. A troca dos containers deixou o site respondendo 502 por alguns segundos. Não entrou nas medições, mas mostra que todo deploy interrompe o serviço.
- **Exceção do WAF não saía.** Ao fim do `estresse`, esvaziar a lista de exceção não removia a condição da regra, e o `terraform plan` não acusava diferença. O IP do teste ficou isento até 21:48. Foi contido na hora, conferido com uma rajada e corrigido no código (issue [#389](https://github.com/ifpebj-ti/inventario-patrimonio-cces/issues/389)).

## 7. Sugestões de melhoria

Somente propostas; nenhuma foi implementada neste marco.

| Prioridade | Sugestão | Ganho esperado |
| --- | --- | --- |
| Alta | Impor um teto ao `pageSize` da listagem de itens e paginar no frontend | Menos tráfego, memória e tempo de resposta |
| Alta | Ativar compressão (gzip) nas respostas JSON | Menos banda e recebimento mais rápido |
| Média | Reduzir as consultas por requisição autenticada (cache curto do usuário e da sessão) e só então avaliar aumentar o pool | Adia a saturação do banco |
| Média | Rever o limite de 20 req/s por IP: um campus atrás de um único IP divide esse limite entre todas as pessoas | Evita bloquear uso legítimo |
| Média | Deploy sem interrupção (subir o container novo antes de parar o antigo) | Fim do 502 a cada release |
| Baixa | Alerta de banda do Load Balancer | Avisa antes de bater no teto de 100 Mbps |
| Baixa | Separar o banco em outra VM se a CPU passar a limitar | Mais folga de processamento |

## 8. Limitações do teste

- **Um único gerador e um único IP**, em internet residencial. As latências incluem essa rede, e não representam muitos usuários em redes diferentes.
- **Só leitura e processamento sem gravação.** Importação, validação de itens, exportação e e-mail não foram medidos.
- **Um usuário** (um token) em todas as requisições, o que favorece cache no banco.
- **Duração curta:** não há teste de longa duração, que revelaria vazamento de memória ou crescimento de disco.
- **Versões diferentes** entre os cenários, porque houve releases no mesmo dia.
- **Uma execução de cada cenário**, sem repetição para medir a variação.

## 9. Evidências e como reproduzir

As imagens acima, os resumos do k6, as métricas do servidor e o estado dos alertas de cada cenário estão em [`assets/carga/2026-12-08/`](https://github.com/ifpebj-ti/inventario-patrimonio-cces/tree/main/docs/wiki/assets/carga/2026-12-08). Os relatórios HTML do k6 (`carga-2026-12-08-<cenario>.html`) estão anexados à [release v8.8.2](https://github.com/ifpebj-ti/inventario-patrimonio-cces/releases/tag/v8.8.2).

Os scripts estão em `tests/load/`. O passo a passo está na seção 12 da [Estratégia de Testes](./Estrategia-de-Testes), e a exceção de limite do `estresse` na seção 4.19 do [Deploy em Produção na OCI](./Deploy-em-Producao-OCI). Teste em produção só em janela combinada com a equipe.

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-12-08 | Primeira execução dos seis cenários em produção. |
| 1.1 | 2026-12-08 | Gráficos do Grafana e mensagens do Discord; banda medida no lugar da estimada. |
