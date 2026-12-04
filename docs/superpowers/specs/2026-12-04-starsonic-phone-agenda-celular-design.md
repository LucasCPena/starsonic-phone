# A agenda no celular: a lista da empresa no Android — especificação de design

- **Data:** 04/12/2026
- **Status:**
  - O pedido veio em 02/12/2026, às 08:48, e o "comece a agenda" em 04/12, às 11:16.
  - O caminho (seção 5) foi escolhido por mim, com a resposta "segue oq achar melhor" (04/12, 13:46), dada a uma
    proposta que terminava em "Se quiser, sigo direto com a opção 2". Esta spec vale pela mesma resposta e vai ao
    Projeto para o responsável conferir.
- **Versões alvo:**
  - **O servidor do chat 0.5.0** (tag `chat-v0.5.0`): a página da empresa ganha a planilha, e a API, a lista.
  - **O app do Android 0.2.3:** a lista da empresa na aba Contatos, nos nomes das ligações e no Recentes.
  - **O app do Windows não muda.** Ele continua lendo a planilha pelo link das Configurações dele (seção 6.3).
- **Base:**
  - **O servidor do chat** na 0.4.0 (`chat-servidor/`, na `main` `0d0c461`). O contrato da API é
    `docs/chat-protocolo.md`.
  - **O app do Android** na 0.2.2, com três coisas que esta spec usa:
    - a ligação do celular ao chat da empresa (Configurações → Chat da empresa, `chat/ChatLinker.kt`);
    - a aba Contatos, que lê só a agenda do celular (`contacts/ContactsSource.kt`, `contacts/ContactsScreen.kt`);
    - a regra dos números do motor (`normalizeDialString`, a mesma do PC, por `Native.kt`).
  - **A agenda do PC**, a referência desta spec:
    - a spec dela: `docs/superpowers/specs/2026-10-27-starsonic-phone-windows-contatos-planilha-e-toque-design.md`;
    - o link e a leitura: `starsonic/desktop/ListaEmpresa.{h,cpp}` e `starsonic/desktop/Planilha.{h,cpp}`, com os testes
      `tests/desktop/test_lista_empresa.cpp` e `tests/desktop/test_planilha.cpp`;
    - a lista guardada e os nomes: `CompanyListStore` em `starsonic/desktop/Stores.cpp`;
    - os textos: `starsonic/desktop/DesktopApp.cpp`, linhas 36 a 46, e `windows/ui/src/screens/Configuracoes.tsx`;
    - a tela: `windows/ui/src/screens/Contatos.tsx` e `windows/ui/src/lista-de-contatos.ts`.

> **Decisões do responsável:**
> 1. **O pedido** (02/12, 08:48): "celular tbm precisa de agenda que nem o pc".
> 2. **A vez** (04/12, 11:16): "comece a agenda", escolhida entre os próximos passos.
> 3. **O caminho** (04/12, 13:46): "segue oq achar melhor", sobre a proposta de colar o link da planilha uma vez, no
>    servidor do chat, em vez de em cada celular.

## 1. Por quê

No PC, a aba Contatos junta os contatos da pessoa com a lista da empresa: uma planilha (Google, OneDrive, Dropbox ou
uma pasta da rede) que cada PC lê de 15 em 15 minutos. Quem atende no escritório acha qualquer cliente ou colega pelo
nome, e a ligação recebida mostra quem é.

No celular, a aba Contatos só tem a agenda do próprio aparelho. O motorista na rua não acha o cliente da empresa sem
digitar o número, e a ligação de um cliente chega só com o número.

O celular já está ligado à empresa pelo chat (o código da Starsonic, desde a 0.2.1). Então a lista pode chegar a todos
os celulares da empresa de uma vez: o técnico cola o link uma vez, na página da empresa, e não aparelho por aparelho.

## 2. Objetivos, não objetivos e anti-objetivos

**Objetivos:**
- **Uma vez só:** o link da planilha fica na página da empresa, no servidor do chat. Todo celular ligado à empresa
  recebe a lista, sem nada para configurar nele.
- **A mesma planilha do PC:** os mesmos links, as mesmas colunas, os mesmos limites e os mesmos erros (seção 4.1).
- **Na aba Contatos do celular:** a lista da empresa junto com a agenda do aparelho, com os filtros Todos, Meus e
  Empresa, como no PC.
- **Nas ligações e no Recentes:** o nome de quem está na lista da empresa, quando o número não está na agenda do
  celular.
- **Pouco dado no celular:** o celular só baixa a lista quando ela muda. Uma conferência sem mudança é uma resposta
  vazia (304).

**Não objetivos (ficam para depois):**
- **O PC lendo a lista do servidor.** O PC fica com o link das Configurações dele, que aceita também a pasta da rede. Um
  passo seguinte pode fazer o PC usar a lista do servidor quando o campo dele está vazio.
- **Mudar a lista pelo celular.** Ela muda só na planilha, como no PC.
- **Contatos do próprio app no celular, e importar e exportar.** Os contatos pessoais são os da agenda do celular. O "+"
  abre o app de contatos do Android, que já importa e exporta.
- **Enviar o arquivo da planilha** na página da empresa, em vez do link.
- **O iPhone.**

**Anti-objetivos (o que faria disto um fracasso, mesmo funcionando):**
- Um nome, um número ou o link da planilha num log, no diagnóstico ou numa mensagem de erro do celular.
- Cada celular baixando a planilha inteira de 15 em 15 minutos, gastando dados e bateria.
- O servidor virando uma porta para a rede interna: o leitor nunca abre um endereço privado (seção 7).
- A lista de uma empresa chegando a um aparelho de outra.

## 3. Como funciona, para cada pessoa

### 3.1 O técnico da Starsonic: a página da empresa

Na página de administração do servidor do chat, a página de cada empresa ganha o bloco **Lista de contatos**:

```
Lista de contatos
Planilha da empresa
[ https://docs.google.com/spreadsheets/d/…                  ] [Salvar]
Cole o link do Google Planilhas, do Google Drive, do OneDrive/SharePoint ou do Dropbox, compartilhado para qualquer
pessoa com o link.
Atualizada às 14:32 · 230 contatos                [Atualizar agora]  [Tirar a lista]
```

- **Salvar** grava o link e lê a planilha na hora.
- **Atualizar agora** lê a planilha de novo.
- **Tirar a lista** apaga o link e a lista. Os celulares perdem a lista na próxima conferência.
- **A situação** embaixo é uma destas:
  - "Lendo a planilha…";
  - "Atualizada às <hora> · <n> contatos";
  - o erro (seção 4.1), seguido da "Última lista: às <hora> · <n> contatos" quando houve uma.
- O servidor lê a planilha de cada empresa com link a cada 15 minutos, como o PC.

### 3.2 O motorista ou o operador: a aba Contatos do celular

```
Contatos                                                  [+]
[ Buscar contato                                           ]
( Todos )( Meus )( Empresa )
A
(AS)  Ana Souza                                     Empresa
      (11) 3456-7890 · Financeiro
(BL)  Bruno Lima
      (11) 98765-4321
```

- **Os filtros** aparecem quando a empresa tem uma lista:
  - Todos: a agenda do celular e a lista da empresa juntas, em ordem alfabética;
  - Meus: só a agenda do celular;
  - Empresa: só a lista da empresa, inteira.
- **Sem lista da empresa,** a aba é a de hoje.
- **Cada contato da empresa** mostra o nome, o número, a observação da planilha e a etiqueta "Empresa". Ele não tem
  menu. O toque liga, pela regra dos contatos, como na agenda do celular.
- **Um contato repetido:** o da empresa com o mesmo nome (sem acento e sem caixa) e o mesmo número de um da agenda do
  celular some do Todos. Fica o do celular. É a regra R16 do PC.
- **A busca** vale para os dois, pelo nome ou pelos dígitos do número.
- **O "+"** abre a tela de contato novo do app de contatos do Android.
- **Sem a permissão de contatos:** o Meus mostra o aviso de hoje, com o Permitir. O Empresa funciona, e o Todos mostra
  a lista da empresa com o aviso em cima.
- **Nas ligações e no Recentes,** um número que não está na agenda do celular, mas está na lista da empresa, mostra o
  nome da lista. A agenda do celular vem primeiro, como no PC.
- **As sugestões do Teclado** continuam só com a agenda do celular, como no PC.
- **Em Configurações → Chat da empresa,** uma linha mostra "Lista da empresa: <n> contatos · atualizada às <hora>",
  quando a empresa tem uma lista.

## 4. As regras

### 4.1 Como no PC

- **Os links:**
  - Os links que valem são os do PC: o Google Planilhas (com a aba do link), o arquivo do Google Drive (todas as formas
    da rc.5, também o `rtpof=true`), o OneDrive pessoal, o SharePoint e o Dropbox.
  - Cada um vira o mesmo endereço de baixar que o `CompanySourceFor` do PC monta.
  - Valem os mesmos brancos e as mesmas aspas tirados do texto colado (`TrimLinkBlanks`).
  - Um link `https://` de outro site vale como está, como no PC.
- **A planilha:**
  - É CSV ou .xlsx, lida pelas regras do `Planilha.cpp`:
    - o cabeçalho é a primeira linha não vazia;
    - os nomes de coluna aceitos são os do PC (Nome, Número, Observação e os outros da lista dele);
    - as codificações do CSV e a primeira aba do .xlsx são as do PC.
  - O limite é de 10 MB e 10.000 contatos.
  - Uma linha só entra com nome e com um número que a regra dos números do motor (`NormalizeDialString`) não deixa
    vazio, como no `KeepEntries` do PC.
- **Os erros,** com os textos do PC:
  - "Não consegui ler a planilha. Ela precisa das colunas Nome e Número.";
  - "A planilha é grande demais (o máximo é 10.000 contatos).";
  - "Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link.";
  - "Sem conexão com a planilha. Fica a última lista.".
- **A última lista** fica valendo quando uma leitura falha.
- **O nome de um número** é o do primeiro contato da lista com o mesmo número depois da `NormalizeDialString`, como o
  `NameFor` do PC.

### 4.2 O que muda

- **Quem lê a planilha é o servidor**, não cada aparelho. A pasta da rede não vale: o servidor não está na rede do
  escritório. Um caminho colado dá "Use um link https://.".
- **A lista vai a todo aparelho ativo da empresa** que pedir, PC ou celular, com ou sem uma pessoa entrada. O PC não
  pede nesta versão (seção 6.3).
- **O celular só baixa o que mudou:** a lista tem uma versão, e o celular manda a que tem (seção 6.1).
- **A lista vale enquanto o celular está ligado ao chat da empresa.** A troca de pessoa e o Sair da conta não a apagam,
  porque a ligação ao chat fica, como no chat. O celular tirado do chat pelo técnico (o 401 `chave`) perde a lista junto
  com a ligação.

## 5. Os caminhos

- **A. O link colado em cada celular**, e o celular lendo a planilha, como o PC. Fica de fora: cada aparelho precisa da
  configuração, e cada um baixaria até 10 MB de 15 em 15 minutos pela rede do celular, com um leitor de planilha novo no
  app.
- **B. O link no servidor, e o celular lendo a planilha.** A configuração fica num lugar só, mas o gasto de dados e o
  leitor no celular continuam os do A.
- **C. O link no servidor, e o servidor lendo a planilha (o escolhido).**
  - O servidor lê uma vez por empresa e entrega a lista pronta.
  - O celular recebe só quando ela muda, e não precisa de leitor de planilha.
  - O PC pode usar a mesma lista num passo seguinte.
  - O custo é portar para o servidor (Go) o link e a leitura que o PC tem em C++, com os casos de teste dele.

## 6. As partes

### 6.1 O servidor do chat (0.5.0)

- **O banco:** a migração 0005 guarda, por empresa:
  - o link;
  - a última lista lida (nome, número e observação, na ordem da planilha), com a versão dela e a hora da leitura;
  - o último erro.
- **A versão** é um resumo (hash) da lista lida, a mesma para a mesma lista.
- **O leitor:**
  - lê no Salvar, no Atualizar agora e a cada 15 minutos por empresa com link, uma leitura por vez em cada empresa;
  - só https, com no máximo 5 redirecionamentos, e com um tempo-limite na conexão e na leitura inteira;
  - nunca abre um endereço de loopback, privado, link-local ou da própria máquina, nem num redirecionamento (seção 7);
  - para no 11º MB.
- **O modo de teste** (`servir --teste`) aceita também `http://127.0.0.1`, só nele, para os testes servirem uma
  planilha local.
- **A API:** `GET /api/v1/empresa/contatos`, com a chave do aparelho:
  - 200 com `{"versao": "<texto>", "lidaEm": <ms>, "contatos": [{"nome", "numero", "obs"}]}`, com o `obs` só quando
    não é vazio;
  - sem lista (sem link, ou sem nenhuma leitura boa ainda): 200 com a versão vazia e a lista vazia;
  - a versão vai também no `ETag`; com o `If-None-Match` igual, a resposta é 304, sem corpo;
  - com gzip, quando o pedido aceita;
  - com `Cache-Control: private, no-cache`;
  - um aparelho tirado recebe o 401 `chave` de sempre.
- **A página da empresa:** o bloco da seção 3.1, com o csrf das outras páginas.
- **Os logs** levam só o id da empresa, o tipo do link ("Google Planilhas", "Google Drive", "OneDrive", "SharePoint",
  "Dropbox", "outro site"), a quantidade e o tipo do erro. Nunca o link, um nome ou um número.

### 6.2 O app do Android (0.2.3)

- **A lista da empresa no app:**
  - **Quando confere,** com a ligação ao chat feita:
    - ao subir o serviço;
    - logo depois de ligar ao chat;
    - ao voltar para o app, se a última conferência foi há 15 minutos ou mais;
    - a cada 60 minutos com o serviço de pé.
  - **Como confere:** pede `GET /api/v1/empresa/contatos` com a versão que tem.
  - **Onde guarda:** a última lista recebida, num arquivo privado do app fora do cache, e lê esse arquivo na abertura.
  - **O 401 `chave`** apaga a lista, como apaga a ligação. Sem a ligação gravada, ou com a de outra empresa, a lista
    guardada não vale: a leitura apaga o arquivo e não devolve nada.
  - **Uma falha de rede** deixa a lista como está.
- **Os nomes:**
  - A procura do nome de um número olha a agenda do celular e, sem nome, a lista da empresa (seção 4.1). É uma fonte só
    para as ligações, o Recentes e o Rediscar.
  - As sugestões do Teclado continuam só com a agenda do celular.
- **A aba Contatos:** a seção 3.2, com as pílulas de filtro do Recentes e com os textos do PC: "Todos", "Meus",
  "Empresa", "Nenhum contato da empresa.".
- **A linha das Configurações:** a da seção 3.2.
- **O "+":** abre a tela de contato novo do Android. Sem um app de contatos, aparece "Este celular não tem um app de
  contatos.".

### 6.3 O app do Windows

Não muda nesta versão. Ele continua lendo a planilha do link das Configurações dele, que aceita a pasta da rede.

## 7. Privacidade e segurança

- **A lista é da empresa.** Só um aparelho ativo dessa empresa a recebe. Ela fica no banco do servidor, como as
  mensagens, e entra na cópia do banco.
- **No celular,** ela fica num arquivo privado do app e sai quando o celular é tirado do chat. Ela nunca vai ao
  diagnóstico.
- **O link pode ter uma chave do Google** (o `resourcekey`). Ele fica só no banco e na página da empresa: nunca no log.
- **O leitor do servidor:**
  - só https;
  - recusa, na conexão (não só no texto do link), os endereços de loopback, privados, link-local e da própria máquina;
  - vale também para cada redirecionamento;
  - tem tamanho e tempo limitados.
- **O servidor precisa sair para a internet** (Google, Microsoft, Dropbox) para ler a planilha. O guia do servidor diz
  isso.
- **Os documentos:**
  - `docs/privacidade-android-chat.md` ganha a seção da lista da empresa;
  - `docs/chat-servidor.md` ganha o bloco da página e a saída para a internet;
  - `docs/chat-protocolo.md` ganha a API.

## 8. Os testes

- **No servidor (Go):**
  - os casos do PC para os links (`test_lista_empresa.cpp`) e para a planilha (`test_planilha.cpp`), portados;
  - o leitor com um servidor de teste: os redirecionamentos, o endereço privado recusado, o tamanho, o tempo e a última
    lista que fica na falha;
  - a API: o 200, o 304 pelo `ETag`, a lista vazia, o aparelho de outra empresa (sem a lista dela) e o tirado (401);
  - a página: o Salvar, o Atualizar agora e o Tirar a lista;
  - a migração 0005.
- **No Android (JVM):**
  - a lista guardada (gravar, ler, apagar);
  - a conferência (200, 304, 401 e a falha de rede);
  - a junção, os filtros, o repetido (R16) e a busca;
  - a ordem dos nomes: a agenda do celular primeiro, depois a empresa.
- **No emulador:**
  - a aba Contatos com os filtros, a etiqueta e o toque, no claro e no escuro;
  - no teste de ponta a ponta com o servidor do chat de teste:
    - a planilha CSV servida no `127.0.0.1`, pelo modo de teste;
    - a lista chegando ao celular;
    - o nome da empresa no Recentes de um número da lista.
- **O teste manual:**
  - uma seção nova no roteiro do Android, com um link de cada tipo lido pelo servidor de verdade;
  - a mudança na planilha chegando ao celular;
  - o Tirar a lista;
  - a troca de pessoa (a lista fica);
  - o celular tirado do chat na página da empresa (a lista sai).

## 9. A entrega

Num plano só, em tarefas:
1. o servidor: o link, a leitura, o banco e a API;
2. a página da empresa;
3. o Android: a lista e os nomes;
4. a aba Contatos;
5. o teste de ponta a ponta;
6. os documentos.

A ordem de publicar é o servidor 0.5.0 antes do Android 0.2.3, ou os dois juntos.

## 10. O que fica para quem constrói

- **A forma da tabela** da migração 0005, e o formato da lista guardada no banco e no celular.
- **Os tempos-limite do leitor,** e como as leituras de 15 minutos se espalham entre as empresas.
- **O resumo da versão:** qual resumo é, e sobre quais campos.
- **O desenho fino da aba Contatos,** dentro das pílulas do Recentes e dos componentes do app.
- **Quais casos do PC portar inteiros:** os que tratam do caminho da rede saem.

## 11. Riscos

- **O Google, a Microsoft ou o Dropbox recusando um servidor** onde o PC passava (um bloqueio de robô, um limite). O
  teste manual lê cada tipo de link pelo servidor de verdade. Se um tipo falhar, ele fica fora até o ajuste.
- **A máquina do chat sem saída para a internet.** O guia diz o que liberar.
- **10.000 contatos num celular simples:** a lista e a busca ficam na memória, com a lista da tela reaproveitada, como
  na agenda do celular de hoje.

## 12. As decisões que eu tomei, para o responsável conferir

1. **O servidor lê a planilha** (o caminho C), e não cada celular. É o que deixa a configuração num lugar só, sem
   gastar os dados dos celulares.
2. **As versões:** o servidor do chat 0.5.0 e o Android 0.2.3.
3. **Os filtros:** Todos, Meus e Empresa, com os nomes do PC. O Meus é a agenda do celular.
4. **O "+" abre o app de contatos do Android,** e o celular não ganha contatos próprios do app, nem importar e exportar.
5. **As sugestões do Teclado** ficam sem a lista da empresa, como no PC.
6. **A lista fica na troca de pessoa e no Sair, e sai com o celular tirado do chat,** como a ligação ao chat.
7. **O modo de teste do servidor aceita `http://127.0.0.1`,** para o teste de ponta a ponta servir uma planilha local.
8. **O PC não muda nesta versão.**
9. **Sem um aviso novo no canal do chat:** o celular confere ao abrir, ao voltar ao app e de hora em hora, e a
   conferência sem mudança é um 304.
