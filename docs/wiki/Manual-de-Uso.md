# Manual de Uso do Inventarium

Este manual ensina a usar o Inventarium no dia a dia: entrar no sistema, entender o que cada perfil pode fazer e percorrer o fluxo completo de um inventário, da importação da planilha à exportação do resultado. As telas foram capturadas de um ambiente de teste, com dados fictícios.

> **Endereço do sistema:** <https://inventariumifpe.me>

## Sumário

1. [Para que serve](#1-para-que-serve)
2. [Entrar e sair](#2-entrar-e-sair)
3. [Perfis e permissões](#3-perfis-e-permissões)
4. [Conhecendo a tela](#4-conhecendo-a-tela)
5. [Fluxo de um inventário](#5-fluxo-de-um-inventário)
6. [Administração (Setores, Usuários e Cargos)](#6-administração)
7. [Mensagens e problemas comuns](#7-mensagens-e-problemas-comuns)
8. [Boas práticas](#8-boas-práticas)
9. [Perguntas frequentes](#9-perguntas-frequentes)
10. [Acessibilidade](#10-acessibilidade)
11. [Limitações conhecidas](#11-limitações-conhecidas)

---

## 1. Para que serve

O Inventarium apoia o levantamento patrimonial do IFPE. Em vez de conferir bens em papel, a equipe importa a lista de itens de um setor, percorre o local lendo a etiqueta (código de barras ou QR Code) de cada item e registra onde o encontrou. No fim, o inventário é finalizado e a planilha do resultado é exportada.

Conceitos usados no manual:

| Termo | Significado |
| --- | --- |
| **Setor** | Unidade responsável pelos bens, por exemplo Biblioteca. Todo inventário pertence a um setor. |
| **Sala** | Local dentro de um setor, por exemplo Laboratório 02. |
| **Inventário** | Um levantamento de um setor, com prazo previsto e uma lista de itens. |
| **Item** | Um bem patrimonial, identificado pelo código da etiqueta. |
| **Cargo** | Conjunto de permissões de uma pessoa **em um setor**. A mesma pessoa pode ter cargos diferentes em setores diferentes. |
| **Verificado** | O item foi encontrado e conferido. |
| **Não localizado** | O item foi procurado e não foi achado (com o motivo registrado). |
| **Pendente** | O item ainda não foi conferido. |
| **Divergente** | O item foi encontrado em uma sala diferente da cadastrada. |

---

## 2. Entrar e sair

![Tela de login do Inventarium](./assets/manual/login.png)

### Entrar com a conta institucional

1. Abra o endereço do sistema.
2. Clique em **Fazer Login com o Google**.
3. Escolha a sua conta institucional (`@ifpe.edu.br`).

Só contas dos domínios autorizados entram. No primeiro acesso o sistema cria o seu cadastro automaticamente, **mas você só vê inventários depois que um administrador ou gestor do setor associar você a um setor com um cargo**. Sem essa associação, o menu fica vazio. Peça a alocação a quem gerencia o seu setor.

### Entrar com usuário e senha

A opção **Entrar com usuário e senha** existe para a conta de administração do sistema e para contas de teste. Quem usa o Google no dia a dia não precisa dela. Depois de 5 senhas erradas seguidas, a conta fica bloqueada por 15 minutos.

### Sair

Clique no seu nome, no canto inferior esquerdo, escolha **Sair** e confirme. A sessão dura 8 horas; depois disso o sistema pede que você entre de novo. Em computador compartilhado, **sempre saia ao terminar**.

---

## 3. Perfis e permissões

O que você vê e pode fazer depende do cargo no setor do inventário. O sistema esconde os botões que você não pode usar e, mesmo que alguém tente por outro caminho, o servidor recusa a ação.

| Cargo | O que pode fazer no setor |
| --- | --- |
| **Administrador** (global) | Tudo, em todos os setores: dashboard, setores, salas, usuários, cargos e inventários. |
| **Gestor de Setor** | Criar, editar, finalizar e excluir os inventários do setor; importar e remover itens; editar dados do item; desfazer a conferência de um item; exportar a planilha e enviá-la por e-mail; gerenciar as salas e as pessoas do setor. Também faz tudo o que o Operador faz. |
| **Operador de Campo** | Escanear itens, validá-los, marcar como não localizado e escrever observações. Não importa planilhas nem altera dados do item. |
| **Consulta** | Somente leitura: vê inventários, itens e observações do setor, sem alterar nada. |

Quando você não tem permissão, a própria tela avisa. Exemplo do perfil Consulta:

![Tela do inventário para o perfil Consulta, com os botões desabilitados e o aviso de somente leitura](./assets/manual/consulta-somente-leitura.png)

O menu lateral também muda: só o administrador vê **Dashboard**, **Usuários** e **Cargos e permissões**. O gestor vê **Inventários** e **Setores** (dos setores que gerencia). Operador e Consulta veem só **Inventários**.

---

## 4. Conhecendo a tela

- **Menu lateral:** os atalhos do seu perfil. O ícone de três linhas recolhe o menu.
- **Cabeçalho:** o caminho em que você está (por exemplo *Início > Inventários*) e a seta para voltar.
- **Canto inferior esquerdo:** seu nome, seu cargo e a opção **Sair**.

### Dashboard (administrador)

![Dashboard com total, concluídos, em andamento e atrasados](./assets/manual/dashboard.png)

Mostra o total de inventários, os concluídos, os em andamento e os **atrasados** (prazo previsto já passou sem finalizar). Os filtros de ano e de setor, no topo, recalculam os números e os gráficos.

### Lista de inventários

![Lista de inventários](./assets/manual/inventarios.png)

Mostra nome, descrição, setor, datas e situação. **Expandir filtros** ajuda a achar um inventário. O ícone de lápis edita e o de lixeira exclui (só gestor do setor e administrador). Clique em **Ver detalhes** ou no nome para abrir.

---

## 5. Fluxo de um inventário

O caminho completo tem cinco etapas:

```mermaid
flowchart LR
    A["1. Criar<br/>o inventário"] --> B["2. Importar<br/>a planilha CSV"]
    B --> C["3. Conferir<br/>os itens"]
    C --> D["4. Finalizar"]
    D --> E["5. Exportar<br/>o resultado"]
```

### 5.1 Criar o inventário

Quem pode: administrador e gestor do setor.

1. Em **Inventários**, clique em **Novo Inventário**.
2. Preencha **Nome**, **Descrição**, **Setor responsável** e **Data prevista de finalização**.
3. Clique em **Criar Inventário**.

![Janela de criação de inventário](./assets/manual/novo-inventario.png)

Dois inventários do mesmo responsável não podem ter o mesmo nome.

### 5.2 Importar a planilha de itens

Quem pode: administrador e gestor do setor.

A lista de bens entra por um arquivo **CSV** (separado por `;`). Para não errar o formato, baixe o modelo:

1. Abra o inventário e, no quadro **Importação**, clique em **Colunas esperadas**.
2. Clique em **Baixar Modelo de Planilha (.csv)** e preencha no Excel, LibreOffice ou Google Planilhas.

![Quadro com as colunas esperadas da planilha](./assets/manual/colunas-da-planilha.png)

| Coluna | Regra |
| --- | --- |
| Código | Obrigatório, até 30 caracteres e **único** no inventário |
| Descrição | Texto livre |
| Responsável | Texto livre (a carga atual do bem) |
| Valor | Número em reais, maior ou igual a zero, por exemplo `3500,00` |
| Sala | Nome da sala do setor; se a sala não existir, ela é criada |
| Observações | Texto livre |

Depois:

1. Arraste o arquivo para a área tracejada ou clique nela para escolher.
2. O sistema **confere o arquivo inteiro antes de importar** e mostra os erros por linha, se houver.
3. Com o arquivo aprovado, clique em **Importar Planilha CSV**.

Regras importantes:

- A importação é **tudo ou nada**: se uma linha tiver erro, nenhum item entra. Corrija o arquivo e envie de novo.
- Só é possível importar em inventário **em andamento e sem itens pendentes de conferência**. Para trocar a lista, use antes **Limpar itens sem conferência** (o ícone vermelho de lixeira na tabela). Itens já conferidos permanecem.
- Códigos repetidos no arquivo, ou que já existem no inventário, são recusados.
- Arquivos Excel (`.xlsx`) não são aceitos na importação. Salve como CSV.

### 5.3 Conferir os itens

Quem pode: administrador, gestor e operador.

A conferência é feita item a item, no local, com o celular, o computador ou um leitor de código de barras.

1. Abra o inventário e, no quadro **Escaneamento**, clique em **Escanear ou digitar código**.
2. Aponte a câmera para a etiqueta (código de barras ou QR Code). Se a câmera não abrir, ou se você usa um leitor USB/Bluetooth, **digite ou leia o código no campo "Código patrimonial"** e clique em **Buscar item**.
3. Abre uma janela lateral com os dados do item. Ela já vem com a sala cadastrada selecionada e o status **Verificado** marcado. Confira a sala em que o item **realmente está** (troque, se for outra) e clique em **Validar item**. **Nada é gravado antes desse clique.**

![Janela de escaneamento com a opção de digitar o código](./assets/manual/escanear.png)

![Janela lateral de conferência do item, com a sala e o botão Validar item](./assets/manual/conferencia-do-item.png)

> **Câmera:** o navegador pede permissão para usar a câmera na primeira vez. Se você negar, a janela avisa "Não foi possível inicializar a câmera" e continua permitindo digitar o código. A câmera só funciona em conexão segura (`https`).

**Item em outra sala.** Se a sala em que você o encontrou for diferente da cadastrada, o item fica **divergente**. No inventário, marque **Mostrar só divergentes** para listar esses itens.

**Item que não foi achado.** Abra o item e clique em **Marcar como não localizado**. O motivo é obrigatório, fica registrado na auditoria e vira uma observação. O item conta como conferido para finalizar o inventário, mas não como verificado.

![Janela para marcar um item como não localizado](./assets/manual/nao-localizado.png)

**Observações.** Na página do item, **Editar observações** permite escrever, editar e excluir notas, como "etiqueta ilegível". Clique em **Salvar observações** ao terminar.

![Janela de observações do item](./assets/manual/observacoes.png)

**Regras da conferência:**

- Depois que um item é verificado, ou quando o inventário está finalizado, só é possível acrescentar observações. Para alterar os dados, o gestor precisa antes desfazer a conferência.
- Um item que já tem histórico de conferência **não pode ser excluído**; ele permanece no inventário.

**Acompanhando o andamento.** O quadro **Estatísticas** mostra quantos itens estão **verificados**, **não localizados** e **pendentes**.

![Tela completa de um inventário em andamento](./assets/manual/inventario.png)

### 5.4 Finalizar o inventário

Quem pode: administrador e gestor do setor.

1. Confira que **não há itens pendentes** (todo item precisa estar verificado ou não localizado) e que o inventário **tem itens**.
2. Clique em **Finalizar inventário** e em **Sim, finalizar**.

![Confirmação para finalizar o inventário](./assets/manual/finalizar.png)

A finalização registra a data e atualiza o Dashboard. **Pela interface não há como reabrir um inventário finalizado**: confira tudo antes de confirmar. Se for preciso reabrir, peça à equipe técnica.

### 5.5 Exportar o resultado

Quem pode: administrador e gestor do setor. A planilha traz o responsável e o valor de todos os bens, por isso o operador e o perfil Consulta não a recebem.

Na barra acima da tabela de itens:

| Botão | O que faz |
| --- | --- |
| Verde (**Exportar planilha Excel**) | Baixa o arquivo `patrimonio.xlsx` com o inventário |
| Azul (**Enviar planilha por e-mail**) | Envia a mesma planilha como anexo |
| Vermelho (**Limpar itens sem conferência**) | Remove os itens ainda não conferidos (pede confirmação; é irreversível) |

O envio por e-mail só aceita endereços do domínio institucional (`ifpe.edu.br` e seus subdomínios) e tem limite de **10 envios por hora** por pessoa. Cada exportação e cada envio, inclusive os recusados, fica registrado na auditoria.

---

## 6. Administração

### 6.1 Setores

Quem pode: o administrador cria, edita, desativa e exclui setores. O gestor consulta os setores que gerencia.

![Lista de setores](./assets/manual/setores.png)

Na visão do gestor, a tela mostra só os setores que ele gerencia, com **Usuários associados** e **Salas**, sem os botões de criar, editar, desativar ou excluir setor:

![Setores na visão do gestor](./assets/manual/gestor-setores.png)

- **Novo setor** (administrador): informe o nome e o código (por exemplo `BIB`).
- **Salas:** lista as salas do setor. Administrador e gestor do setor criam, renomeiam e excluem salas.
- **Usuários associados:** abre uma barra lateral com as pessoas do setor, agrupadas por cargo. Nela, o administrador (em qualquer setor) e o gestor (nos setores que gerencia) trocam o cargo, removem a pessoa ou clicam em **Adicionar usuários**.

![Barra lateral com os usuários do setor](./assets/manual/setor-usuarios.png)

- **Desativar** e **Excluir:** um setor com usuários ou inventários associados só pode ser ativado ou desativado, não excluído.

> **Como dar acesso a alguém:** a pessoa entra uma vez com a conta Google. Depois, em **Setores > Usuários associados > Adicionar usuários**, escolha o cargo e salve.

### 6.2 Cargos e permissões

Quem pode: somente o administrador.

![Cargos e permissões](./assets/manual/cargos.png)

Um cargo reúne permissões. Existem três permissões:

| Permissão | O que permite no setor |
| --- | --- |
| **Consultar** | Ver inventários, itens e observações |
| **Gerenciar Item** | Escanear, validar itens e escrever observações |
| **Gerenciar Setor** | Criar, editar, finalizar e excluir inventários; importar e remover itens; alocar pessoas |

Os cargos padrão são **Gestor de Setor**, **Operador de Campo** e **Consulta**. Use **Novo cargo** para criar outro e **Editar** para mudar as permissões.

### 6.3 Usuários

Quem pode: somente o administrador. A tela lista quem já entrou no sistema, o cargo de cada pessoa em cada setor e permite:

- tornar alguém **administrador** ou retirar essa condição;
- **ativar** ou **desativar** a conta (desativar vale para todos os setores; a pessoa deixa de entrar, mas o histórico dela é mantido).

Para alocar uma pessoa em um setor, use a tela **Setores**.

---

## 7. Mensagens e problemas comuns

| O que aparece | O que significa e o que fazer |
| --- | --- |
| "Usuário ou senha incorretos" | Confira os dados. Após 5 erros seguidos, a conta fica bloqueada por 15 minutos. |
| "Sua sessão expirou. Entre novamente para continuar." | A sessão dura 8 horas. Entre de novo. |
| O menu está vazio ou não vejo nenhum inventário | Você ainda não foi associado a um setor. Peça a um administrador ou ao gestor do setor. |
| Botões desabilitados, com aviso de somente leitura | Seu cargo no setor não permite a ação. Peça outro cargo, se necessário. |
| "Não foi possível inicializar a câmera" | A permissão da câmera foi negada ou o navegador não a oferece. Libere a câmera nas configurações do navegador ou digite o código. |
| "Informe a sala em que o item foi encontrado" | A conferência exige a sala. Escolha uma sala na janela do item antes de clicar em **Validar item**. |
| A importação foi recusada (inventário finalizado ou com itens sem conferência) | Só se importa em inventário em andamento e sem itens pendentes. Use **Limpar itens sem conferência** antes. |
| "Código já consta no inventário" | Já existe um item com esse código. Remova a linha do CSV. |
| Erros por linha ao validar o CSV | Corrija as linhas indicadas (código vazio ou repetido, valor negativo ou com letras) e envie de novo. Nada foi importado. |
| O item não aceita edição | Item verificado ou inventário finalizado só aceita observações. O gestor pode desfazer a conferência. |
| Não consigo excluir um item | Itens com histórico de conferência permanecem no inventário. |
| E-mail recusado | O endereço não é do domínio institucional, ou o limite de 10 envios por hora foi atingido. |

---

## 8. Boas práticas

- Entre sempre pelo endereço oficial e confira o cadeado (`https`) no navegador.
- **Saia ao terminar** em computador compartilhado.
- Não compartilhe a planilha exportada: ela traz responsável e valor dos bens. Apague os arquivos que não precisa mais.
- Não use contas de outras pessoas. Cada conferência fica registrada com o nome de quem a fez.
- Desconfie de mensagens que peçam sua senha ou um código do Google: o sistema nunca pede a senha da sua conta Google. Veja o [Guia de Segurança e Privacidade](./Guia-de-Seguranca-e-Privacidade).
- Se algo estranho acontecer (acesso que você não fez, dado que não deveria ver), avise a equipe do projeto.

---

## 9. Perguntas frequentes

**Esqueci minha senha.** Quem entra com o Google não tem senha no Inventarium: use a recuperação da sua conta Google. A senha local existe só para a conta de administração.

**Posso corrigir um item que já verificei?** Só o gestor do setor (ou o administrador) pode desfazer a conferência. Depois disso, o item volta a pendente e pode ser editado.

**Posso reabrir um inventário finalizado?** Pela interface, não. Confira tudo antes de finalizar.

**Posso importar um arquivo do Excel?** Salve como **CSV (separado por ponto e vírgula)** e importe. O modelo para download já vem no formato certo.

**Funciona no celular?** Sim. A interface se adapta a telas pequenas, e a câmera funciona nos navegadores que permitem o acesso a ela em conexão segura.

**Um leitor de código de barras USB serve?** Sim. Ele digita o código como um teclado: use o campo **Código patrimonial** da janela de escaneamento.

---

## 10. Acessibilidade

- A interface se adapta a celulares, tablets e computadores.
- A página é declarada em português, e muitos botões só com ícone têm nome para leitores de tela.
- Campos com erro são marcados para tecnologias assistivas, e o menu indica a página atual.
- Quem não pode usar a câmera digita o código ou usa um leitor USB.

**Ainda não foi feita** uma avaliação de acessibilidade (como a WCAG) nem teste com leitor de tela. Se encontrar uma barreira, avise a equipe do projeto.

---

## 11. Limitações conhecidas

| Limitação | O que fazer |
| --- | --- |
| É preciso conexão com a internet; não há modo offline | Confira a cobertura de rede do local antes |
| A tela do inventário carrega no máximo 2.000 itens | Divida levantamentos maiores em mais de um inventário |
| A importação aceita só CSV | Salve a planilha do Excel como CSV com ponto e vírgula |
| Inventário finalizado não é reaberto pela interface | Confira tudo antes de finalizar |
| Itens com histórico de conferência não são excluídos | Registre observações no item |
| A câmera exige permissão e conexão segura | Use o campo de código ou um leitor USB |
| Envio por e-mail só para o domínio institucional, 10 por hora | Baixe a planilha, se precisar |
| Muitas requisições seguidas do mesmo endereço de rede recebem erro temporário (429) | Aguarde um minuto e tente de novo |
| Atualizações do sistema podem interrompê-lo por alguns segundos | Recarregue a página |

---

## Histórico

| Versão | Data | Descrição |
| --- | --- | --- |
| 1.0 | 2026-12-06 | Criação do manual, com as telas da versão v8.6.4. |
| 1.1 | 2026-12-08 | Acessibilidade e limitações conhecidas. |
