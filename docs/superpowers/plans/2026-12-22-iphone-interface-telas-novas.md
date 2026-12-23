# A interface do iPhone 1.0: o chat, a lista da empresa e a localização — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** no modo iPhone, a interface (`windows/ui`) liga o iPhone ao chat como celular, mostra o chat do PC no jeito do iPhone (a quarta aba, os avisos, o toque, a área segura, o teclado, a foto grande e a foto sem o lugar), baixa a lista da empresa para o núcleo e a mostra nos Contatos, e mostra a localização (a explicação, os avisos e a seção "Para a localização"), tudo testado no Linux e sem mudar o Windows.

**Architecture:** o modo iPhone da interface já existe (`plataforma.ts`), e o contrato do núcleo também (`docs/ponte-windows.md`: "O chat no iPhone", "A lista da empresa no iPhone" e "A localização no iPhone"). Este plano liga um ao outro. O `ChatCliente` ganha o modo iPhone: uma chave de mão única que o `main.tsx` liga no primeiro estado do iPhone, com as diferenças do celular (spec 6.2). Entram cinco módulos só do iPhone: `chat/listaDaEmpresa.ts` (a conferência da lista e o `companyList`), `chat/avisosDoIphone.ts` (o `chatClearNotices`), `chat/semLugar.ts` (a porta do `Fotos.kt` do Android), `agenda-com-a-empresa.ts` (a junção dos Contatos) e `areaVisivel.ts` (a tela com o teclado aberto). Entram também as telas novas: `screens/ChatDaEmpresa.tsx`, `chat/telas/Convite.tsx` e as da localização, em `localizacao/`. Nos testes, a ponte falsa (`fake.ts`) faz o papel do núcleo do iPhone, e o servidor do chat de teste faz o do servidor.

**Tech Stack:** TypeScript 5.9, Preact 10, esbuild e Playwright 1.56 (Chromium), com o servidor do chat de teste (Go, subido pelo `tests/chat/global-setup.ts`). No núcleo, uma linha em C++17 (o toast do `chatLink` no iPhone), com doctest.

**Spec:** `docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md`, seções 3, 4.1 a 4.5, 6.2, 8, 11 e 16. O contrato da ponte está em `docs/ponte-windows.md`, e o da API em `docs/chat-protocolo.md` (seções 5, 7, 13 e 14). As referências do Android 0.3.0 ficam em `android/app/src/{main,test}/java/br/com/starsonic/phone/`:
- a tela Chat da empresa: `settings/CompanyChatScreen.kt` e `SettingsFormat.kt`;
- os erros da ligação: `chat/ChatLinker.kt`;
- o convite da aba Chat: `chat/telas/ChatTab.kt`;
- os Contatos: `contacts/ContactsScreen.kt` e `ContactsList.kt`;
- a localização: `location/ExplainScreen.kt`, `permissions/Banners.kt` e `PermissionsScreen.kt`;
- a foto sem o lugar: `chat/Fotos.kt`, com o `FotosTest.kt`.

**Fora deste plano:**
- O hospedeiro em Swift e a extensão (a parte 2, no Mac): o `chatRequest`, o GPS, a vigia, o registro do aviso, a pré-visualização dos arquivos, a câmera e o que o WKWebView entrega do clipe.
- O servidor do chat: nada muda nele.
- O Windows e o Android.

No núcleo, muda uma linha: o toast do `chatLink` no iPhone (Task 1).

## Global Constraints

- **O Windows não muda.** Tudo o que este plano muda na interface só vale com `plataforma: "ios"` no estado: o `isIos`, o `noIphone` do `main.tsx` e o modo iPhone do `ChatCliente`. Os testes do Windows de hoje passam sem mudança. Os do modo iPhone mudam só onde a tarefa diz.
- **O Android não muda.** Nenhum arquivo de `android/` entra neste plano.
- **Os textos** são os do Android com "este celular" trocado por "este iPhone" (spec 16). Os novos vão exatamente como a spec 16 os escreve. Nenhum texto do PC que diga "computador" aparece no iPhone.
- **O toque, a área segura e os temas:**
  - todo alvo de toque de uma tela nova ou mudada do iPhone tem a área de 44×44 px: a tela entra na lista `TELAS` do `tests/ios-toque.spec.ts`, e a `SEM_44` continua vazia;
  - nada fica embaixo do entalhe ou da barra de baixo;
  - cada tela nova passa no axe e tem a foto nos dois temas (o `capturarIos`).
- **O servidor do chat:**
  - o endereço é só o `https://chat.starcloud-starsonic.com.br:8443` (o `enderecoDoChat()`), e o CSP do `index.html` não muda;
  - os pedidos novos são do `api.ts` (o `pedir`): a chave só no `Authorization`, `credentials: 'omit'`, `redirect: 'error'`, `cache: 'no-store'` e o prazo de 20 s;
  - o `POST /api/v1/computadores` do iPhone leva `{"codigo","computador","tipo":"celular"}`;
  - o `GET /api/v1/empresa/contatos` vai sem o `If-None-Match`.
- **A privacidade:**
  - a chave do chat fica só na memória dos clientes e nos comandos `chatLink` e `companyList`: nunca no estado, na URL, no console ou num arquivo da interface;
  - nada de uma mensagem, um nome, um número, uma posição ou da lista vai ao `console`.
- **Nenhuma dependência nova** no `package.json`.
- **Os literais do C++ são ASCII** (`build/check_source_text.py`): um acento vai em escape, como `"N\xc3\xa3o"`.
- **Os testes:**
  - são do Playwright, com os nomes em inglês como os de hoje e os comentários em português;
  - os dados são inventados: nunca uma senha, um cliente ou um contato de verdade;
  - as telas rodam nos três tamanhos (`TAMANHOS_IPHONE`) e nos dois temas; os comportamentos, num tamanho só (390×844, claro);
  - o que fala com o chat usa o servidor de teste (`tests/chat/servidor.ts`, `baseDoChat()`);
  - o que o servidor de teste não faz (os erros, a lista da empresa com contatos, um evento de fora) vai pelo `page.route` ou pelo `page.routeWebSocket` com o `connectToServer`, como no `tests/chat/sem-conexao.spec.ts`.

## As escolhas deste plano

Cada uma tem o custo se estiver errada. A 9 é uma das que a spec deixa para quem constrói (seção 11).

1. **A lista da empresa vai sem o `If-None-Match`.** O CORS do servidor do chat (o `Access-Control-Allow-Headers` só com `Authorization, Content-Type, X-Arquivo-Nome`, e sem o `Access-Control-Expose-Headers`) barra esse cabeçalho e esconde o `ETag` e o `Lista-Lida-Em` da página do WKWebView (a origem `starsonic-app://app`).
   - O que a interface faz: baixa a lista inteira a cada conferência (comprimida, sem cache) e compara a `versao` do corpo com a `empresa.versao`. Igual: nada vai ao núcleo. Diferente: vai o `companyList`.
   - O custo: a lista comprimida a cada conferência, perto de 150 KB numa de 10.000 contatos.
   - A outra saída: o servidor 0.6.0-rc.2, com os dois cabeçalhos no CORS.
2. **O "atualizada às" da lista** é o `lidaEm` do corpo da última conferência desta abertura do app, quando a versão dele é a guardada; senão, o `empresa.atualizadaEm`. É o que fecha a pendência da resposta 304 da entrega do núcleo. O custo: logo depois de abrir o app, até a primeira conferência responder, a hora é a da última lista nova.
3. **O iPhone tirado do chat** (o 401, o `fora`) esquece a ligação: a interface manda o `chatUnlink`, como o Android (o `ChatStore.clear`). A aba Chat volta ao convite, e a tela Chat da empresa, ao campo do código. O custo: para voltar, a pessoa digita o código de novo.
4. **Sem o campo "Nome da conta" no Chat da empresa.** O Android o pede só para as contas de antes do campo. No iPhone, o Entrar tem o "Nome da conta (opcional)" desde a primeira versão. O custo: uma conta sem nome aparece no chat e no mapa com o ramal, como no Windows.
5. **Os avisos da localização, nesta ordem:** a localização do iPhone desligada, depois a precisa, depois o "Sempre". Com os serviços de localização desligados, o iPhone diz "negada" para o app, e o aviso do "Sempre" mandaria a pessoa ao lugar errado. O custo: uma ordem diferente da do Android.
6. **A seção "Para a localização" vem só depois da explicação vista**, como o Android passa pela explicação antes das Permissões. As ajudas das duas linhas são as do Android com o iPhone: "Para o mapa mostrar a rua em que o iPhone está." e "Nos Ajustes do iPhone, escolha \"Sempre\".". O custo: duas linhas de texto além da spec 16.
7. **A explicação só tem o Continuar** (spec 16): o iPhone não tem o voltar do Android. Ela toma a tela principal até o toque, e uma ligação que chega passa na frente dela. O custo: um toque antes de usar o Teclado, uma vez por pessoa e ligação ao chat.
8. **As notificações do chat que saem** (o `chatClearNotices`):
   - com o app na frente, saem as de cada conversa sem não lidas cuja última mensagem é mais nova que a da última vez em que as notificações dela saíram (na abertura do app, toda conversa sem não lidas que tem mensagem);
   - outra pessoa no iPhone tira todas, com o `conversa` 0.

   O custo: a cada abertura do app, um comando por conversa lida (e uma linha no diagnóstico por comando).
9. **A foto sem o lugar fica na interface** (spec, seção 11): é a porta do `Fotos.kt` do Android, para o JPEG, o PNG e o WebP. O HEIC e os vídeos vão como estão, como no Android. O que o WKWebView entrega do clipe é conferido no aparelho, na parte 2.
10. **O campo de escrever não recebe o foco quando a conversa abre no iPhone**, e o Enviar não fecha o teclado. O custo: um toque a mais para começar a escrever.
11. **O gatilho de quem perdeu o aviso da lista:** uma conferência que falhou (a rede, um 5xx) volta quando o canal dos eventos abre de novo, como o protocolo diz ("confere ao abrir o canal"). As outras são as da spec 4.4.
12. **O toast do `chatLink` que não grava, no iPhone,** é o texto do Android: "Não deu para ligar ao chat. Tente de novo." (uma linha do núcleo).

## Review Focus

1. **O iPhone tirado do chat com uma tela do chat aberta** (o 401 do chat ou o da lista da empresa): o app esquece a ligação, as telas do chat saem para a aba Chat com o convite, e a lista da empresa sai dos Contatos.
2. **Outra pessoa no iPhone** (o Editar para outro ramal, ou o Sair e outro Entrar): todas as notificações do chat saem (o `chatClearNotices` 0), as telas do chat da pessoa de antes saem, e a explicação volta para a pessoa nova.
3. **A conferência da lista que responde depois da troca de ligação** (o `chatUnlink` no meio): nada vai ao núcleo com a chave de antes.
4. **O teclado do iPhone aberto na conversa, no iPhone menor (375×667):** o campo fica logo acima do teclado, a barra de cima fica à vista, e não sobra espaço entre o campo e o teclado.
5. **A agenda grande junto da lista de 10.000 contatos:** a aba Contatos e os filtros respondem em até 1 s, e o contato repetido sai do Todos.

---

### Task 1: A ligação ao chat no iPhone (a aba Chat, o convite e a tela Chat da empresa)

**Files:**
- Create: `windows/ui/src/screens/ChatDaEmpresa.tsx` (a tela e o `linhasDoChat`)
- Create: `windows/ui/src/chat/telas/Convite.tsx`
- Modify: `windows/ui/src/chat/textos.ts` (os textos do Android, com o iPhone)
- Modify: `windows/ui/src/chat/api.ts` (o `ligarComputador` com o `tipo`)
- Modify: `windows/ui/src/chat/cliente.ts` (o `modoIphone()`; o `tipo: 'celular'` no iPhone)
- Modify: `windows/ui/src/plataforma.ts` (o `IPHONE_TABS` com o Chat)
- Modify: `windows/ui/src/types.ts` (a vista `chatEmpresa`)
- Modify: `windows/ui/src/main.tsx` (o `modoIphone()` no primeiro estado do iPhone; a aba Chat com o convite; a vista `chatEmpresa`)
- Modify: `windows/ui/src/screens/Configuracoes.tsx` (o item "Chat da empresa" no iPhone)
- Modify: `windows/ui/src/fake.ts`, `windows/ui/src/fake-scenarios.ts` (o chat no iPhone)
- Modify: `windows/ui/src/app.css` (a tela, o item e o convite)
- Modify: `starsonic/desktop/DesktopApp.cpp` (o toast do `chatLink` que não grava, no iPhone)
- Test: `windows/ui/tests/chat/iphone.spec.ts` (novo), `windows/ui/tests/ios.spec.ts`, `windows/ui/tests/ios-toque.spec.ts`, `windows/ui/tests/ios-helpers.ts`, `windows/ui/tests/chat/lista.spec.ts`, `tests/desktop/test_iphone_mode.cpp`
- Modify: `docs/ponte-windows.md` ("Os toasts do chat")

**Interfaces:**
- Produces:
  - `ChatCliente.modoIphone(): void`: a chave de mão única do modo iPhone. O `main.tsx` a liga no primeiro estado com `plataforma: "ios"`, no mesmo lugar do `applyIphoneViewport()` e antes do primeiro `atualizar`. Com ela, o `ligarComputador` manda o `tipo: 'celular'`. As tarefas seguintes penduram nela as outras diferenças do iPhone.
  - `ligarComputador(base: string, codigo: string, computador: string, tipo?: 'celular'): Promise<{ chave: string; empresa: string }>` (`chat/api.ts`; sem o `tipo`, o corpo é o de hoje).
  - `View`: `{ kind: 'chatEmpresa'; back: View }`.
  - `ChatDaEmpresa(props: { state: AppState; cliente: ChatCliente; onBack(): void })` e `linhasDoChat(state: Pick<AppState, 'chat'>): string[]`, em `screens/ChatDaEmpresa.tsx`.
  - `Convite(props: { onLigar(): void })`, em `chat/telas/Convite.tsx`.
  - `IPHONE_TABS: Tab[] = ['teclado', 'recentes', 'contatos', 'chat']`.
  - Em `chat/textos.ts`:
    - `LIGUE_ESTE_IPHONE` = "Ligue este iPhone ao chat da empresa para conversar com os colegas.";
    - `CHAT_DA_EMPRESA` = "Chat da empresa";
    - `LIGUE_ESTE_IPHONE_COM_O_CODIGO` = "Ligue este iPhone ao chat da sua empresa com o código que a Starsonic passou.";
    - `CODIGO_NAO_FICA_NO_IPHONE` = "O código não fica guardado no iPhone. Para tirar o iPhone do chat, fale com a Starsonic.";
    - `PARA_TIRAR_O_IPHONE` = "Para tirar o iPhone do chat, fale com a Starsonic.";
    - `ESTE_IPHONE_NAO_ESTA_LIGADO` = "Este iPhone não está ligado ao chat.";
    - `CODIGO_ERRADO` = "Esse código não existe. Confira o código que a Starsonic passou.";
    - `TENTATIVAS_ERRADAS` = "Muitas tentativas erradas. Espere uma hora e tente de novo.";
    - `SEM_INTERNET_TENTE` = "Sem internet. Confira a conexão e tente de novo.";
    - `NAO_DEU_PARA_LIGAR` = "Não deu para ligar ao chat. Tente de novo.";
    - `ligadoAoChatDa(empresa: string)` = "Ligado ao chat da <empresa>.", com um ponto só no fim (o `linhasDoChat` do Android).
  - `abrirIos(page, cenario, tamanho, opcoes: { agenda?; abrir?; parametros?: Record<string, string> })`: o `parametros` vai como mais parâmetros da URL (o `chat`, a `chave`, o `ramal` e o `nome` da ponte falsa).

- [ ] **Step 1: Write the failing tests**

  Em `tests/chat/iphone.spec.ts` (o servidor de teste; `test.use(noIphone(TAMANHOS_IPHONE[1]))`; a página aberta pelo `abrirIos` com `parametros: { chat: baseDoChat(), ... }`):
  - `test('the Chat tab is the fourth tab and invites to link when the iPhone is not linked')`, no cenário `chat-desligado`:
    - as abas são `['Teclado', 'Recentes', 'Contatos', 'Chat']`;
    - a aba Chat mostra "Ligue este iPhone ao chat da empresa para conversar com os colegas." e o botão "Ligar ao chat";
    - o toque nele abre o título "Chat da empresa", e o Voltar volta à aba Chat;
    - nenhum pedido vai ao servidor do chat (o `page.on('request')`).
  - `test('Chat da empresa links the iPhone as a celular with the company code')`, com o `novaEmpresa('Transportes do Iphone Ltda')` e o cenário `chat-desligado` (a Recepção, 2001):
    - Menu → Configurações: o item "Chat da empresa" com a linha "Este iPhone não está ligado ao chat.";
    - o toque abre a tela: o texto "Ligue este iPhone ao chat da sua empresa com o código que a Starsonic passou.", o campo "Código da empresa" com o placeholder `STAR-XXXX-XXXX` e a ajuda "O código não fica guardado no iPhone. Para tirar o iPhone do chat, fale com a Starsonic.";
    - o código e o "Ligar ao chat" levam ao `POST /api/v1/computadores` com o corpo exatamente `{ codigo, computador: 'iPhone', tipo: 'celular' }` (o `page.waitForRequest` e o `postDataJSON()`), e ao `chatLink` com a chave e a empresa `Transportes do Iphone Ltda`;
    - a tela passa a mostrar "Ligado ao chat da Transportes do Iphone Ltda." e "Para tirar o iPhone do chat, fale com a Starsonic.", sem o campo;
    - a aba Chat mostra o chat dentro (o `chatDentro`);
    - com a chave do `chatLink`, o `new ApiDeTeste(chave).semLocalizacao()` responde `{ status: 409, erro: 'desligada' }`. Um computador ganharia o `403 proibido`.
  - `test('Chat da empresa shows the Android errors')`, com o `page.route('**/api/v1/computadores')`:
    - o 404 `{"erro":"codigo"}` mostra "Esse código não existe. Confira o código que a Starsonic passou.";
    - o 429 `{"erro":"tentativas"}` mostra "Muitas tentativas erradas. Espere uma hora e tente de novo.";
    - o `route.abort()` mostra "Sem internet. Confira a conexão e tente de novo.";
    - o 500 mostra "Não deu para ligar ao chat. Tente de novo.";
    - cada erro aparece com o triângulo, no `role="alert"`, e com o campo `aria-invalid` só no 404;
    - o campo vazio mostra o erro do código sem nenhum pedido;
    - dois toques seguidos fazem um pedido só;
    - nenhum `chatLink` sai.
  - `test('Configurações shows the Chat da empresa item with the company')`: no cenário `chat`, com a chave de um `ligarCelular`, o item tem só a linha "Ligado ao chat da ACME Comércio Ltda.".

  Em `tests/ios.spec.ts` (os tamanhos e os temas):
  - `'the main screen has no title bar, no Atalhos tab and keeps the safe area'` passa a esperar quatro abas: `[['Teclado', null], ['Recentes', null], ['Contatos', null], ['Chat', null]]`, de ponta a ponta (o `bs[3].right`). O `'the keypad, the suggestions, the tabs…'` mede as quatro.
  - `'Configurações shows only Ligações, with Bipe ao digitar'` vira `'Configurações shows Chat da empresa and Ligações, with Bipe ao digitar'`: o item "Chat da empresa" vem antes das Ligações, e as partes do PC continuam fora.
  - `test('the Chat invite and Chat da empresa keep the safe area and pass axe')`: a aba Chat do `chat-desligado` e a tela Chat da empresa, com o `dentroDaAreaSegura`, o `semViolacoesSerias` e as fotos `chat-convite` e `chat-da-empresa`.
  - O `'an abrir asked before ready…'` continua passando, agora com a `janela` entre a agenda e o `abrir`.

  Em `tests/ios-toque.spec.ts`, as telas `Chat (convite)`, `Chat da empresa` e `Chat da empresa (ligado)` entram na `TELAS`. A ligada usa a chave de um `ligarCelular` no servidor de teste, com o `parametros` do `abrirIos`.

  Em `tests/chat/lista.spec.ts`, sai o `'in iPhone mode there is no Chat tab'` (os testes do `iphone.spec.ts` tomam o lugar dele).

  Em `tests/desktop/test_iphone_mode.cpp`, `TEST_CASE("a chatLink that cannot be saved on the iPhone shows the iPhone text")`: com o `h.files.failWrites = true`, o `chatLink` deixa os toasts `{"N\xc3\xa3o deu para ligar ao chat. Tente de novo."}`, e o `chat.ligado` continua como estava.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/iphone.spec.ts tests/ios.spec.ts tests/ios-toque.spec.ts`
  Expected: FAIL (o iPhone tem três abas e nenhuma tela Chat da empresa)

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="*chatLink that cannot*"`
  Expected: FAIL (o toast é o do PC)

- [ ] **Step 3: Implement**

  A tela Chat da empresa (`screens/ChatDaEmpresa.tsx`) segue a do Android:
  - em cima, o `BackBar` "Chat da empresa";
  - fora do chat (`!state.chat?.ligado`): o texto, o campo, a ajuda, o erro (o `field-error` com o `IconAlert`, como o do Entrar) e, no fim, o "Ligar ao chat" (o `btn btn-cyan btn-block`);
  - o campo é um `form` com `autocapitalize="characters"`, `autocorrect="off"`, `autocomplete="off"`, `spellcheck={false}` e `enterkeyhint="go"`, e o Enter também liga;
  - o botão fica ligado com o campo vazio: o vazio mostra o `CODIGO_ERRADO` sem pedido nenhum (o servidor conta as tentativas erradas);
  - um pedido por vez (o `emCurso` do `CartaoChat`);
  - os erros: o 404 `codigo` é o `CODIGO_ERRADO` (com o campo `aria-invalid`), o 429 `tentativas` é o `TENTATIVAS_ERRADAS`, o `ErroChat` de status 0 é o `SEM_INTERNET_TENTE`, e o resto é o `NAO_DEU_PARA_LIGAR`;
  - depois de dar certo, o campo fica vazio (o código não fica em lugar nenhum), e o botão fica desligado até o estado chegar ligado. A tela que sai no meio do pedido não impede o `chatLink`: quem o manda é o cliente;
  - ligado: as linhas do `linhasDoChat` e o `PARA_TIRAR_O_IPHONE`, sem o "Desligar do chat" (o Android não tem).

  O `linhasDoChat` dá `[ESTE_IPHONE_NAO_ESTA_LIGADO]` fora do chat e `[ligadoAoChatDa(state.chat.empresa)]` ligado.

  O `Convite` desenha o `chat-vazio` do PC (o quadro com o ícone, o `LIGUE_ESTE_IPHONE` e o "Ligar ao chat").

  No `main.tsx`:
  - a aba Chat do iPhone mostra o `Convite` com o `!state.chat?.ligado` ou com a vista do chat na situação `fora`; senão, a `Lista` de sempre;
  - o "Ligar ao chat" do convite abre `{ kind: 'chatEmpresa', back: { kind: 'tab', tab: 'chat' } }`;
  - o item das Configurações (o `onChatDaEmpresa`) abre a mesma vista, com a volta para as Configurações.

  Nas Configurações do iPhone, um cartão novo antes das Ligações: uma linha que é um botão inteiro, com o título "Chat da empresa", as linhas do `linhasDoChat` embaixo e a seta das linhas que abrem outra tela (a do "Avisos de licença" do Sobre).

  A ponte falsa no iPhone:
  - o `estadoDoIphone` guarda o `chat` do cenário (sem ele: `{ ligado: false, empresa: '', contaConectada: true }`), com o `computador` `iPhone`;
  - os seis comandos do chat valem no iPhone (saem os `ios ||` deles);
  - o `ready` do iPhone manda, nesta ordem: o estado, a agenda (com a `vez` maior que 0), a `janela` com `frente: true` e o `abrir` pedido antes.

  No núcleo, o `chatLink` que não grava manda, no iPhone, o toast `"N\xc3\xa3o deu para ligar ao chat. Tente de novo."` (uma constante ao lado da `kChatLinkFailed`).

- [ ] **Step 4: Run the suites**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS (também os testes do chat do Windows, sem mudança)

  Run: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure && python3 build/check_source_text.py`
  Expected: PASS (647 casos)

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, "Os toasts do chat": no iPhone, o `chatLink` que não grava manda `Não deu para ligar ao chat. Tente de novo.`.

- [ ] **Step 6: Commit**

```bash
git add windows/ui/src windows/ui/tests starsonic/desktop/DesktopApp.cpp tests/desktop/test_iphone_mode.cpp docs/ponte-windows.md
git commit -m "feat(iphone): a ligação ao chat no iPhone (a aba Chat, o convite e a tela Chat da empresa)"
```

---

### Task 2: O cliente do chat no iPhone (o 401, o abrir, sem o ramal, sem as reuniões e o mapa)

**Files:**
- Modify: `windows/ui/src/chat/cliente.ts` (o 401 e o `fora` no iPhone; sem o estado do ramal)
- Modify: `windows/ui/src/reunioes/cliente.ts`, `windows/ui/src/mapa/cliente.ts` (o `desligar()`)
- Modify: `windows/ui/src/main.tsx` (os dois `desligar()` no primeiro estado do iPhone; o `abrir` do chat no iPhone)
- Test: `windows/ui/tests/chat/iphone.spec.ts`
- Modify: `docs/ponte-windows.md` ("O chat no iPhone")

**Interfaces:**
- Consumes: `ChatCliente.modoIphone()` (Task 1).
- Produces:
  - `ReunioesCliente.desligar(): void` e `MapaCliente.desligar(): void`: o cliente deixa a sessão do chat (o cancelar do `assinarSessao`), para os relógios dele e nunca mais pede nada. É uma chave de mão única, como a do iPhone.
  - O modo iPhone do `ChatCliente` com o 401: o `sairDoChat()` manda também o `chatUnlink`.

- [ ] **Step 1: Write the failing tests** (em `tests/chat/iphone.spec.ts`; no servidor de teste, a Ana num PC, com o `empresaComPessoas`, e a Recepção, 2001, num iPhone, com o `ligarCelular(codigo, 'iPhone')` e o `new ApiDeTeste(chave).entrar('2001', 'Recepção')` antes de a página abrir)
  - `test('the iPhone chat lists, opens and sends like the PC, without the ramal state, the meetings or the map')`:
    - a Ana cria a dupla com a Recepção e manda "Bom dia do PC";
    - no iPhone, a aba Chat mostra o número 1, e a lista mostra a conversa;
    - a conversa abre com a mensagem, e o "Oi do iPhone" chega à Ana (o `api.mensagens`);
    - nenhum pedido da página vai a `/api/v1/reunioes`, `/api/v1/localizacao` ou `/api/v1/computadores/eu/ramal`.
  - `test('a chat abrir on the iPhone opens the conversation, or the Chat tab with conversa 0')`: o `empurrar` do `{ v: 1, type: 'abrir', tela: 'chat', conversa: <a dupla> }` abre a conversa, a partir dos Recentes e das Configurações; o `conversa: 0` abre a aba Chat.
  - `test('the iPhone removed from the chat forgets the link and shows the invite, also from an open conversation')`:
    - com a conversa aberta, o `new ApiDeTeste(chaveDoIphone).desligar()`;
    - sai o `chatUnlink`;
    - a tela vai à aba Chat com o convite, sem o texto "Este computador saiu do chat";
    - o item das Configurações volta a "Este iPhone não está ligado ao chat.".
  - Nos testes de hoje do Windows (o `tests/chat/ramal.spec.ts`, o `tests/reunioes`, o `tests/mapa`), nada muda: eles continuam mostrando os pedidos que o iPhone não faz.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/iphone.spec.ts`
  Expected: FAIL (o iPhone pede as reuniões, o mapa e o estado do ramal, fica no `fora` e ignora o `abrir` do chat)

- [ ] **Step 3: Implement**
  - No modo iPhone do `ChatCliente`:
    - o `sairDoChat()` (o 401 de qualquer pedido, o bilhete e o evento `fora`) manda o `chatUnlink` depois do `trocar('fora')`. O estado que chega desligado leva ao `desligado`, como o Desligar do PC;
    - o `avisoDoRamal` não recebe a conta nem as aberturas do canal: o iPhone nunca chama o `dizerRamal`.
  - O `main.tsx` chama o `reunioesCliente.desligar()` e o `mapaCliente.desligar()` no primeiro estado do iPhone, ao lado do `chatCliente.modoIphone()`. A reunião dentro do app (o `ReuniaoNoApp`) não pede nada sozinha e fica como está.
  - O `abrir` com a `tela` `chat` vale também no iPhone, com a regra do Windows: a conversa, ou a aba Chat com a `conversa` 0 ou uma que a lista não tem.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, numa lista "A interface no iPhone" da seção "O chat no iPhone":
  - a interface liga o iPhone como celular (o `tipo` `celular` e o `computador` do estado);
  - o 401 manda o `chatUnlink`;
  - o iPhone não diz o estado do ramal, e as reuniões e o mapa não sobem nele.

- [ ] **Step 6: Commit**

```bash
git add windows/ui/src windows/ui/tests docs/ponte-windows.md
git commit -m "feat(iphone): o cliente do chat no iPhone (o 401, o abrir, sem o ramal, sem as reuniões e o mapa)"
```

---

### Task 3: Os avisos do chat no iPhone (o chatNotify e o chatClearNotices)

**Files:**
- Create: `windows/ui/src/chat/avisosDoIphone.ts`
- Modify: `windows/ui/src/chat/cliente.ts` (o `chatNotify` do iPhone, sem o aviso da volta; o `AvisosDoIphone` em cada mudança)
- Modify: `windows/ui/src/state.ts` (o comando `chatClearNotices`)
- Modify: `windows/ui/src/fake.ts` (o `chatClearNotices` só fica no `__comandos`)
- Test: `windows/ui/tests/chat/iphone-avisos.spec.ts` (novo)
- Modify: `docs/ponte-windows.md` ("O chat no iPhone")

**Interfaces:**
- Consumes: `ChatCliente.modoIphone()` (Task 1).
- Produces:
  - `Command`: `{ cmd: 'chatClearNotices'; conversa: number }`.
  - `class AvisosDoIphone { constructor(mandar: (conversa: number) => void); vista(eu: number | null, conversas: Conversa[], frente: boolean): void }`, usada só pelo `ChatCliente` no modo iPhone (a cada vista nova e a cada `janela`).

- [ ] **Step 1: Write the failing tests** (o mesmo arranjo da Task 2: a Ana num PC, a Recepção no iPhone; a janela pelo `empurrar` do `{ v: 1, type: 'janela', frente }`)
  - `test('a message on the iPhone notifies only with the app in front and its conversation closed')`:
    - com a janela na frente e a conversa fechada, a mensagem da Ana manda o `chatNotify` com a conversa, o título "Ana Souza" e o texto dela;
    - com a conversa aberta, nada;
    - com a janela fora da frente e a conversa fechada, nada (no iPhone, quem avisa é a Apple);
    - os mesmos casos no Windows continuam como hoje (o `aviso.spec.ts`).
  - `test('the iPhone does not notify again what arrived during a drop')`: o canal cai pela rota do WebSocket, a Ana manda, o canal volta; no iPhone, nenhum `chatNotify` dessa mensagem (no Windows, o `sem-conexao.spec.ts` continua esperando o aviso da volta).
  - `test('the computadorNovo notice goes only with the app in front')`: com a Recepção entrando num PC novo, o `chatNotify` com a `conversa` 0 só com a janela na frente.
  - `test('reading a conversation on the iPhone clears its notifications')`: com a conversa com não lidas, ela aberta com a janela na frente manda o `chatClearNotices` com o id dela, uma vez.
  - `test('a conversation read elsewhere clears its notifications when the app is in front')`: a Recepção também num PC (o `ligarComputador` e o `entrar('2001', 'Recepção')`) marca a conversa como lida:
    - com a janela na frente, sai o `chatClearNotices` dela;
    - com a janela fora da frente, nada até a `janela` com `frente: true`, que o manda.
  - `test('the first list after opening clears each read conversation once')`: com duas conversas lidas e uma com não lidas, a primeira lista manda um `chatClearNotices` para cada lida e nenhum para a outra; uma releitura (o canal que cai e volta) não manda de novo.
  - `test('another person on the iPhone clears all chat notifications')` (Review Focus 2):
    - o Editar para o ramal 2002 (o `mudarEstado` da conta) manda o `chatClearNotices` com a `conversa` 0, e a conversa aberta da pessoa de antes sai para a aba Chat;
    - o Sair (a tela `entrar`, sem conta) também manda;
    - a abertura do app (de nenhuma pessoa para a Recepção) não manda.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/iphone-avisos.spec.ts`
  Expected: FAIL

- [ ] **Step 3: Implement**
  - No modo iPhone, o `avisar` só manda o `chatNotify` com o `frente` e a conversa fechada (o `aberta?.id` diferente). O do computador novo, só com o `frente`. O `avisoDaVolta` nunca é guardado. No Windows, tudo fica como está.
  - O `AvisosDoIphone`:
    - guarda, por conversa, o id da última mensagem até onde as notificações dela já saíram;
    - com o `frente`, manda o id de cada conversa com `naoLidas` 0 e uma `ultima` mais nova que o guardado (sem guardado, qualquer `ultima`), e guarda o id da `ultima`;
    - sem o `frente`, não manda nada (fica para a próxima `janela` na frente);
    - quando o `eu` deixa de ser uma pessoa (vai para outra, ou para nenhuma), manda o 0 e esquece o que guardou.
  - O `ChatCliente` chama o `vista` depois de cada vista nova e no `mudouAJanela` (o `mudar({})` sem mudança não chama ninguém).

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, "O chat no iPhone":
  - o `chatNotify` só sai com o app na frente e a conversa fechada, e nunca depois de uma queda;
  - o `chatClearNotices` sai com a regra do `AvisosDoIphone`: a conversa lida aqui ou em outro aparelho, com o app na frente, e o 0 na troca de pessoa e no Sair.

- [ ] **Step 6: Commit**

```bash
git add windows/ui/src windows/ui/tests docs/ponte-windows.md
git commit -m "feat(iphone): os avisos do chat no iPhone (o chatNotify e o chatClearNotices)"
```

---

### Task 4: A lista da empresa no iPhone (a conferência, o companyList e a linha da lista)

**Files:**
- Create: `windows/ui/src/chat/listaDaEmpresa.ts`
- Modify: `windows/ui/src/chat/api.ts` (o `listaDaEmpresa()`), `windows/ui/src/chat/tipos.ts` (a `ListaDaEmpresa` e o evento), `windows/ui/src/chat/eventos.ts` (o `listaDeContatos`)
- Modify: `windows/ui/src/chat/cliente.ts` (o evento para a sessão; o `chaveDaLigacao()` e o `chaveRecusada()`)
- Modify: `windows/ui/src/state.ts` (o comando `companyList`; o `CompanyList.versao`)
- Modify: `windows/ui/src/chat/textos.ts` (o `linhaDaLista`)
- Modify: `windows/ui/src/screens/ChatDaEmpresa.tsx` (a linha da lista)
- Modify: `windows/ui/src/main.tsx` (o `ListaDaEmpresaCliente` e o `atualizar` no iPhone)
- Modify: `windows/ui/src/fake.ts`, `windows/ui/src/fake-scenarios.ts` (o `companyList` como o núcleo; a lista que sai com a ligação; a `contatosEmpresa` no `ready` do iPhone)
- Test: `windows/ui/tests/chat/iphone-lista-da-empresa.spec.ts` (novo)
- Modify: `docs/ponte-windows.md` ("A lista da empresa no iPhone"), `docs/chat-protocolo.md` (seção 14)

**Interfaces:**
- Consumes: `ChatDaEmpresa` (Task 1) e o modo iPhone do `ChatCliente` com o 401 (Task 2).
- Produces:
  - `export interface ListaDaEmpresa { versao: string; lidaEm: number; contatos: Array<{ nome: string; numero: string; obs?: string }> }` (`chat/tipos.ts`).
  - `ApiChat.listaDaEmpresa(): Promise<ListaDaEmpresa>`: o `GET /empresa/contatos`, sem o `If-None-Match`. Um 200 fora da regra é o `ErroChat(500, 'servidor')`. A regra: a `versao` `""` ou 32 de `[0-9a-f]`, o `lidaEm` inteiro de 0 para cima, e os `contatos` uma lista de até 10.000 objetos com o `nome` e o `numero` em texto e o `obs` opcional, em texto.
  - O evento da sessão `{ tipo: 'listaDeContatos'; versao: string }` (no `EventoDaSessao`): o `eventos.ts` o lê, ele não mexe na lista de conversas e vai a quem assinou a sessão.
  - `ChatCliente.chaveDaLigacao(): Promise<string>`: a chave da ligação de agora (a guardada, ou o `chatKey`); `""` fora do chat.
  - `ChatCliente.chaveRecusada(chave: string): void`: um 401 que outro cliente viu. Se a chave é a de agora, faz o que o 401 do chat faz (no iPhone, o `chatUnlink`); com outra chave, nada.
  - `class ListaDaEmpresaCliente`:
    - `constructor(o: { chat: ChatCliente; bridge: Bridge; base: string; agora?: () => number })`;
    - `atualizar(p: { ligado: boolean; versao: string }): void`;
    - `lida(): { versao: string; lidaEm: number } | null`;
    - `assinar(f: () => void): () => void`.

    Ele é criado no `main.tsx` junto dos outros clientes e fica parado até o primeiro `atualizar` com o chat ligado: só o iPhone chama o `atualizar`.
  - `useLidaDaLista(c: ListaDaEmpresaCliente): { versao: string; lidaEm: number } | null` e `ESPERA_DA_FRENTE_MS = 900_000`, no mesmo arquivo.
  - `Command`: `{ cmd: 'companyList'; chave: string; versao: string; lidaEm: number; contatos: Array<{ nome: string; numero: string; obs?: string }> }`. `CompanyList.versao?: string`.
  - `linhaDaLista(quantos: number, lidaEm: number, agora?: number): string` = "Lista da empresa: <contactCount(quantos)> · atualizada <readTime(lidaEm, agora)>" (os do `format.ts`).
  - `ChatDaEmpresa` ganha a prop `lida: { versao: string; lidaEm: number } | null`.

- [ ] **Step 1: Write the failing tests**

  Em `tests/chat/iphone-lista-da-empresa.spec.ts`:
  - O arranjo: a Recepção num iPhone com a chave de um `ligarCelular`; o relógio da página no `page.clock.install({ time: Date.parse('2026-12-22T18:00:00Z') })`; o `GET .../api/v1/empresa/contatos` pela `page.route`, menos no último teste.
  - As versões: a `V1` é `0123456789abcdef0123456789abcdef`, e a `V2` é `fedcba9876543210fedcba9876543210`.
  - A lista: Helena Costa, `11911112222`, com o `obs` `Financeiro`; e Igor Mendes, `11933334444`.

  Os testes:
  - `test('opening the linked iPhone checks the list once and sends a new list with the key')`:
    - a abertura faz um GET só, com o `Authorization: Bearer <a chave>` e sem o `If-None-Match`;
    - o 200 com a `V1` e o `lidaEm` `Date.parse('2026-12-22T17:32:00Z')` manda o `companyList` com a chave, a `V1`, esse `lidaEm` e os contatos como vieram;
    - a tela Chat da empresa mostra "Lista da empresa: 2 contatos · atualizada às 14:32".
  - `test('the same version sends nothing and only moves the read time')`: depois da `V1`, os 15 min (o `runFor(900_000)`) e a `janela` fora e na frente fazem outro GET. Ele responde a `V1` com o `lidaEm` `Date.parse('2026-12-21T17:32:00Z')`:
    - continua um `companyList` só;
    - a linha passa a "Lista da empresa: 2 contatos · atualizada em 21/12 às 14:32".
  - `test('the app in front again checks only after 15 minutes')`: com 14 min e 59 s, a `janela` na frente não pede; com 15 min, pede.
  - `test('the listaDeContatos event with a new version checks the list')`, com o evento mandado à página pela rota do WebSocket:
    - o evento com a `V2` faz o GET, e a resposta com a `V2` manda o `companyList`;
    - o evento com a versão guardada não faz o GET.
  - `test('a failed check is retried when the chat channel connects again')`: o GET da abertura sem rede (o `route.abort()`) não manda nada; o canal que cai e volta (a rota do WebSocket) faz o GET de novo, e o 200 manda o `companyList`.
  - `test('a 401 on the list forgets the link')` (Review Focus 1): o 401 `{"erro":"chave"}` manda o `chatUnlink`. Depois que a ponte falsa desliga, ela manda a `contatosEmpresa` vazia, e a tela Chat da empresa volta ao campo. (Os filtros dos Contatos que somem com a lista são da Task 5.)
  - `test('an old server without the list (404) is not asked again until the next check')`: o 404 não manda nada, e o canal que volta não pede de novo.
  - `test('a check that answers after the link changed sends nothing')` (Review Focus 3): com o GET seguro na rota, o estado chega desligado (o `mudarEstado`); a resposta com a `V1` que chega depois não manda nenhum `companyList`.
  - `test('the company that loses its list sends the empty version')`: depois da `V1`, um GET com a `versao` `""` manda o `companyList` com a `versao` `""`, o `lidaEm` 0 e os `contatos` `[]`; a linha da lista sai da tela.
  - `test('a company without a list on the real server sends nothing')`, sem a rota: o servidor de teste responde `{"versao":"","lidaEm":0,"contatos":[]}` (o `page.waitForResponse` 200), e, com a `empresa.versao` `""`, nenhum `companyList` sai.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/iphone-lista-da-empresa.spec.ts`
  Expected: FAIL

- [ ] **Step 3: Implement**

  O `ListaDaEmpresaCliente` confere nestes momentos, sempre com o chat ligado (o último `atualizar`):
  1. no `atualizar` que liga o chat (o primeiro estado ligado, a abertura e o Ligar ao chat);
  2. na `janela` com `frente: true`, se a última conferência começou há `ESPERA_DA_FRENTE_MS` ou mais;
  3. no evento `listaDeContatos` com uma versão diferente da guardada;
  4. no `conectou` da sessão, se a última conferência falhou (a rede, um 5xx, a resposta fora da regra).

  O resto das regras:
  - Uma conferência por vez: um pedido no meio espera e roda uma vez só, depois dela.
  - A conferência pega a chave com o `chaveDaLigacao()` e faz o GET.
  - O 200 com a versão diferente da do `atualizar` manda o `companyList`, com a chave do pedido. Com a mesma, não manda nada. Nos dois casos, guarda o `{ versao, lidaEm }` da resposta.
  - O 401 chama o `chaveRecusada(chave)`. O 404 e o 429 não fazem nada.
  - O `atualizar` que desliga o chat esquece tudo (o guardado, a falha e a resposta a caminho, por uma vez nova).

  Na tela Chat da empresa, com a `empresa.situacao` `ok`, a linha da lista vem depois do "Ligado ao chat da…", com o `lidaEm` do `lida` quando a versão dele é a `empresa.versao`, e com o `empresa.atualizadaEm` quando não é.

  A ponte falsa no iPhone:
  - o `companyList` vale com a chave da ligação e os campos na regra do núcleo; senão, nada;
  - ele troca a lista como o núcleo: a `contatosEmpresa` com a `vez` seguinte e os contatos com o `observacao` (o `obs` ou `""`), e a `empresa` com a `situacao` (`ok` ou `nenhuma`), o `atualizadaEm` (o `lidaEm`), o `quantos` e a `versao`;
  - o `chatUnlink` e o `chatLink` com outra chave tiram a lista do mesmo jeito;
  - o `ready` do iPhone manda a `contatosEmpresa` (com a `empresa.vez` maior que 0) depois da agenda;
  - o `estadoDoIphone` põe a `versao` `""` na `empresa`.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Document**

  Em `docs/ponte-windows.md`, "A lista da empresa no iPhone", o "De onde vem" passa a dizer:
  - a interface baixa sem o `If-None-Match`, porque o CORS do servidor não deixa;
  - ela manda o `companyList` só com uma versão diferente da `empresa.versao`;
  - os quatro momentos da conferência;
  - o 401.

  Em `docs/chat-protocolo.md`, seção 14, uma frase: o app do iPhone (a página do WKWebView) não manda o `If-None-Match` nem lê o `ETag` e o `Lista-Lida-Em`, que o CORS não deixa passar; ele confere a `versao` e o `lidaEm` do corpo.

- [ ] **Step 6: Commit**

```bash
git add windows/ui/src windows/ui/tests docs/ponte-windows.md docs/chat-protocolo.md
git commit -m "feat(iphone): a lista da empresa no iPhone (a conferência, o companyList e a linha da lista)"
```

---

### Task 5: Os Contatos do iPhone com a lista da empresa

**Files:**
- Create: `windows/ui/src/agenda-com-a-empresa.ts`
- Modify: `windows/ui/src/screens/Agenda.tsx` (os filtros, as linhas da empresa e o aviso sem a permissão)
- Modify: `windows/ui/src/main.tsx` (a lista e o `comLista` para a `Agenda`; os painéis da ligação sem a lista no iPhone)
- Modify: `windows/ui/src/app.css`
- Test: `windows/ui/tests/ios-contatos-empresa.spec.ts` (novo), `windows/ui/tests/ios-contatos-lista-grande.spec.ts`, `windows/ui/tests/ios-toque.spec.ts`

**Interfaces:**
- Consumes: a `contatosEmpresa` de sempre (o `daEmpresa` do `main.tsx`) e a `empresa.situacao` do iPhone (Task 4).
- Produces:
  - `type FiltroDaAgenda = 'todos' | 'meus' | 'empresa'`.
  - `type LinhaDaAgenda = { tipo: 'agenda'; contato: AgendaContact; letra: string } | { tipo: 'empresa'; contato: CompanyContact; chave: string; letra: string }`.
  - `linhasDaAgenda(agenda: AgendaContact[], empresa: CompanyContact[], filtro: FiltroDaAgenda, texto: string): LinhaDaAgenda[]`. A agenda é a do `agendaPronta`; a lista da empresa fica pronta uma vez por lista (um `WeakMap`, como a agenda).
  - `Agenda` ganha as props `daEmpresa: CompanyContact[]` e `comLista: boolean` (o `empresa.situacao === 'ok'`).

- [ ] **Step 1: Write the failing tests**

  Em `tests/ios-contatos-empresa.spec.ts`:
  - O arranjo: a ponte falsa no iPhone, com a agenda de exemplo; a lista por `empurrar` (a `contatosEmpresa` com a `vez` 1) e o `mudarEstado` da `empresa`, com a `situacao` `ok`, a `versao` `V1` e o `quantos`.
  - A lista:
    - Ana Souza, `2003`, observação Comercial (é a mesma da agenda);
    - Helena Costa, `11911112222`, Financeiro;
    - Igor Mendes, `11933334444`;
    - Bruno Lima, `3005`;
    - Élcio Matos, `3010`, Compras (o mesmo nome da agenda, com outro número).

  Os testes:
  - `test('without the company list the tab stays as before')`: sem os filtros, só a agenda.
  - `test('Todos merges the agenda and the company list in order, with the Empresa tag, without the duplicate')`:
    - a ordem é a do português, com a da agenda antes no empate: Ana Souza, Ângela Prado, Beatriz Ramos, Bruno Lima·Empresa, Cecília Duarte, Élcio Matos, Élcio Matos·Empresa, Helena Costa·Empresa, Igor Mendes·Empresa, Íris Lopes, Otávio Nunes e Portaria;
    - a Ana Souza da empresa não aparece no Todos;
    - cada uma da empresa tem a etiqueta "Empresa" e a linha "Ramal 3005 · …" ou o número com a observação.
  - `test('Meus is the agenda and Empresa is the whole company list')`:
    - o Meus tem os 8 da agenda;
    - o Empresa tem os 5, também a Ana Souza;
    - as listas vazias dizem "Nenhum contato com número no iPhone." (o Todos e o Meus) e "Nenhum contato da empresa." (o Empresa).
  - `test('the search finds the name or the digits in both, not the observation')`: o "hel" acha a Helena Costa; o "3005" acha o Bruno Lima; o "Financeiro" mostra "Nenhum contato encontrado.".
  - `test('a company row calls its number')`: a linha e o botão redondo da Helena Costa mandam o `{ cmd: 'dial', numero: '11911112222', contato: true }`.
  - `test('without the contacts permission the company list still shows')`, com a agenda `negada`:
    - o Todos mostra o aviso "Permita o acesso aos contatos para ligar pelo nome." com o Permitir, numa linha em cima da lista da empresa;
    - o Meus mostra só o aviso;
    - o Empresa mostra a lista.
  - `test('the filter goes back to Todos when the list goes away')`: com o Empresa escolhido, a lista que sai (a `situacao` `nenhuma`) leva à aba sem os filtros e, com uma lista nova, ao Todos.
  - `test('the call panels on the iPhone suggest only the agenda')`: na ligação do `ios-ligacao.spec.ts`, o Transferir com o "hel" não sugere a Helena Costa, e com o "ana" sugere a Ana Souza da agenda.
  - `test('Contatos with the company list keeps the safe area and passes axe')`, nos tamanhos e nos temas: a foto `contatos-empresa`.

  Em `tests/ios-contatos-lista-grande.spec.ts`, `test('10,000 company contacts with a big agenda open and filter within 1 s')` (Review Focus 5): com 3.000 contatos na agenda e 10.000 na lista, a aba abre, e o Empresa e o Todos trocam, cada um em até 1 s (a medida dos testes de hoje desse arquivo); o repetido sai do Todos.

  Em `tests/ios-toque.spec.ts`, a tela `Contatos (com a lista da empresa)` entra na `TELAS`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/ios-contatos-empresa.spec.ts tests/ios-contatos-lista-grande.spec.ts tests/ios-toque.spec.ts`
  Expected: FAIL

- [ ] **Step 3: Implement** o `linhasDaAgenda` com a regra do `contactsRows` do Android:
  - o Meus é a agenda achada pela busca;
  - o Empresa é a lista inteira achada pela busca;
  - o Todos é os dois, sem o da empresa repetido: o mesmo nome sem acento e sem caixa e os mesmos dígitos de um dos números de um contato da agenda achado;
  - a busca é a da agenda nos dois (o `searchAgenda`: o nome, ou os dígitos num texto sem letras); a observação não entra;
  - a ordem é a do `agendaPronta` (o "#" primeiro, depois as letras e, no grupo, o `Intl.Collator` do português), juntando as duas listas como o `merged` do Android, com a agenda antes no empate.

  A `Agenda`:
  - mostra os filtros (as pílulas do PC) só com o `comLista`;
  - monta a linha de cada contato da empresa uma vez, como as da agenda: o avatar, o nome com a etiqueta "Empresa", o número com a observação e o botão de ligar;
  - mantém a lista grande e os pedaços de hoje para as linhas das duas listas;
  - sem a permissão, segue o Android (ver o teste).

  No `main.tsx`, a `Agenda` recebe o `daEmpresa.contatos` e o `comLista`, e a tela da ligação do iPhone recebe a lista vazia no `daEmpresa`: as sugestões da ligação ficam só com a agenda, como o Teclado e o Android.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add windows/ui/src windows/ui/tests
git commit -m "feat(iphone): os Contatos do iPhone com a lista da empresa"
```

---

### Task 6: A localização na interface (a linha do expediente, a explicação, os avisos e a seção "Para a localização")

**Files:**
- Create: `windows/ui/src/localizacao/textos.ts`, `windows/ui/src/localizacao/regras.ts`, `windows/ui/src/localizacao/Explicacao.tsx`, `windows/ui/src/localizacao/Aviso.tsx`, `windows/ui/src/localizacao/ParaALocalizacao.tsx`
- Modify: `windows/ui/src/state.ts` (o `LocationSummary` e os dois comandos)
- Modify: `windows/ui/src/screens/ChatDaEmpresa.tsx` (a segunda linha e a seção)
- Modify: `windows/ui/src/main.tsx` (a explicação e o aviso)
- Modify: `windows/ui/src/fake.ts`, `windows/ui/src/fake-scenarios.ts` (a `localizacao` no iPhone e os dois comandos)
- Modify: `windows/ui/src/app.css`
- Test: `windows/ui/tests/ios-localizacao.spec.ts` (novo), `windows/ui/tests/ios-toque.spec.ts`
- Modify: `docs/ponte-windows.md` ("A localização no iPhone")

**Interfaces:**
- Consumes: `ChatDaEmpresa` e `linhasDoChat` (Task 1).
- Produces:
  - `export interface LocationSummary { ligada: boolean; manda: boolean; pausada: boolean; expediente: string; localizando: boolean; faltaPrecisa: boolean; faltaSempre: boolean; desligadaNoIphone: boolean; explicada: boolean }` e `AppState.localizacao?: LocationSummary`.
  - `Command`: `{ cmd: 'locationExplained' }` e `{ cmd: 'locationSettings' }`.
  - Em `localizacao/regras.ts`:
    - `mandaAPosicao(state: Pick<AppState, 'chat' | 'localizacao'>): boolean` = o chat ligado, `ligada` e `manda`;
    - `primeiroAviso(l: LocationSummary): 'desligada' | 'precisa' | 'sempre' | null`, nessa ordem.
  - `linhasDoChat(state: Pick<AppState, 'chat' | 'localizacao'>): string[]`, com a segunda linha.
  - `ChatDaEmpresa` ganha a prop `send: Send`.
  - Os componentes:
    - `Explicacao(props: { empresa: string; expediente: string; send: Send })`;
    - `Aviso(props: { qual: 'desligada' | 'precisa' | 'sempre'; send: Send })`;
    - `ParaALocalizacao(props: { localizacao: LocationSummary; send: Send })`.
  - Os textos de `localizacao/textos.ts`, os da spec 16:
    - `A_SUA_EMPRESA_LIGOU`;
    - `itensDaExplicacao(empresa: string, expediente: string): string[]` (os cinco);
    - `PEDIDO_DAS_PERMISSOES`, `CONTINUAR` e `ABRIR_AJUSTES`;
    - `AVISO_PRECISA`, `AVISO_SEMPRE` e `AVISO_DESLIGADA`;
    - `PARA_A_LOCALIZACAO`, `LOCALIZACAO_PRECISA`, `LOCALIZACAO_SEMPRE`, `AJUDA_DA_PRECISA`, `AJUDA_DO_SEMPRE` e `PERMITIDA`;
    - `LOCALIZACAO_PAUSADA` = "Localização pausada pela empresa.";
    - `localizacaoNoExpediente(expediente)` = "Localização no expediente: <expediente>.".

- [ ] **Step 1: Write the failing tests**

  Em `tests/ios-localizacao.spec.ts`, a ponte falsa no iPhone, no cenário `chat`, ligado com a chave de um `ligarCelular` no servidor de teste (o `parametros` do `abrirIos`, com o `chat=`). Uma chave inventada não serve: o cliente do chat a usaria, o servidor responderia 401, e o iPhone sairia do chat. A `localizacao` vem pelo `mudarEstado`, e o expediente é "de segunda a sexta, das 8:00 às 18:00".

  Os testes:
  - `test('the Chat da empresa lines carry the location of the person')`:
    - com `ligada` e `manda`, o item das Configurações e a tela mostram "Ligado ao chat da ACME Comércio Ltda." e "Localização no expediente: de segunda a sexta, das 8:00 às 18:00.";
    - com a `pausada`, a segunda linha é "Localização pausada pela empresa.";
    - sem o `manda`, ou sem a `ligada`, ou com o expediente `""`, só a primeira.
  - `test('the explanation comes once on the main screen when the person sends the position')`, com `ligada`, `manda` e sem `explicada`:
    - no Teclado, a explicação toma a tela, sem o cabeçalho e sem as abas: o título "A sua empresa ligou a localização" e os cinco itens da spec 16, na ordem, com o expediente e a empresa (o primeiro: "No expediente, de segunda a sexta, das 8:00 às 18:00, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.");
    - depois, a frase "Para isso, o iPhone vai pedir a sua permissão duas vezes: permita durante o uso do app e, depois, \"Sempre\".";
    - o "Continuar" manda o `locationExplained` uma vez; com a `explicada` que a ponte falsa liga, o Teclado volta.
  - `test('the explanation without the working hours')`: com o expediente `""`, o primeiro item é "No expediente, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.".
  - `test('the explanation never covers Configurações, a chat screen or a call')`: com a explicação devida, as Configurações, a tela Chat da empresa e a ligação (o estado com a `ligacao`) aparecem; de volta a uma aba, sem a ligação, ela aparece.
  - `test('the explanation comes again for another person')` (Review Focus 2): depois da `explicada`, o estado do ramal 2002 vem com a `explicada` `false`, e a explicação volta.
  - `test('the location banner shows the first thing missing and opens the Settings')`:
    - com a `explicada`, o aviso fica embaixo do cabeçalho do Teclado e das outras abas, com o triângulo;
    - com as três faltas, o texto é "Ligue a localização do iPhone para mandar a posição no expediente.";
    - sem a desligada, "Permita a localização precisa para mandar a posição no expediente.";
    - só com a do "Sempre", "Permita a localização \"Sempre\" para mandar a posição com o app fora da tela.";
    - o "Abrir Ajustes" manda o `locationSettings`;
    - nenhum aviso sem a `explicada`, sem o `manda`, nas Configurações ou sem falta nenhuma.
  - `test('Para a localização shows each permission with Abrir Ajustes or Permitida')`, na tela Chat da empresa, com a `explicada`:
    - a seção "Para a localização" tem a linha "Localização precisa" (ajuda "Para o mapa mostrar a rua em que o iPhone está.") e a "Localização \"Sempre\"" (ajuda "Nos Ajustes do iPhone, escolha \"Sempre\".");
    - cada uma tem o "Abrir Ajustes" (que manda o `locationSettings`) com a falta, e "Permitida" sem ela;
    - a seção não aparece sem a `explicada` nem sem o `manda`.
  - `test('the location screens keep the safe area and pass axe')`, nos tamanhos e nos temas: as fotos `explicacao`, `aviso-da-localizacao` e `chat-da-empresa-localizacao`.

  Em `tests/ios-toque.spec.ts`, as telas `Explicação da localização`, `Teclado com o aviso da localização` e `Chat da empresa (com a localização)` entram na `TELAS`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/ios-localizacao.spec.ts tests/ios-toque.spec.ts`
  Expected: FAIL

- [ ] **Step 3: Implement**
  - A explicação aparece no lugar da tela principal (o cabeçalho, a aba e as abas) quando tudo isto vale junto:
    - o iPhone e a tela `principal`;
    - nenhuma `ligacao`;
    - a vista é uma aba;
    - o `mandaAPosicao`;
    - a `explicada` `false`.

    Ela é como o `ExplainScreen` do Android: o título, os cinco itens com os ícones `IconClock`, `IconMapa`, `IconClose`, `IconLock` e `IconExit`, a frase do pedido, e o "Continuar" fixo no fim da tela (desligado depois do primeiro toque).
  - O aviso vem embaixo do `Header` nas abas, com o `mandaAPosicao`, a `explicada` e o `primeiroAviso` não nulo. É a faixa do Android: o fundo do aviso, o `IconWarning`, o texto e o "Abrir Ajustes".
  - A seção `ParaALocalizacao` vem no fim da tela Chat da empresa, com o `mandaAPosicao` e a `explicada`.
  - O `linhasDoChat` ganha a segunda linha, com a regra do Android: só com `ligada` e `manda`; a pausa primeiro; o expediente só com texto.
  - Na ponte falsa no iPhone:
    - o `estadoDoIphone` põe a `localizacao` de fábrica (tudo `false`, o expediente `""`);
    - o `locationExplained` liga a `explicada`;
    - o `locationSettings` só fica no `__comandos`;
    - o `chatUnlink` zera a `ligada`, o `manda`, a `pausada` e o `expediente`.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, "A localização no iPhone", uma lista "Na interface":
  - quando a explicação aparece;
  - o aviso, com a ordem das faltas;
  - a seção "Para a localização";
  - a linha do expediente.

- [ ] **Step 6: Commit**

```bash
git add windows/ui/src windows/ui/tests docs/ponte-windows.md
git commit -m "feat(iphone): a localização na interface (o expediente, a explicação, os avisos e a seção)"
```

---

### Task 7: As telas do chat no iPhone (o toque, a área segura, o teclado e a foto grande)

**Files:**
- Create: `windows/ui/src/areaVisivel.ts`
- Modify: `windows/ui/src/main.tsx` (a área visível, no primeiro estado do iPhone)
- Modify: `windows/ui/src/chat/componentes/Escrever.tsx` (o foco no iPhone)
- Modify: `windows/ui/src/chat/componentes/FotoGrande.tsx` (o Salvar e o Compartilhar no iPhone)
- Modify: `windows/ui/src/chat/telas/Conversa.tsx` (o `noIphone` para os dois; a `acao` do `chatDownload`)
- Modify: `windows/ui/src/chat/textos.ts`
- Modify: `windows/ui/src/state.ts` (a `acao` do `chatDownload`)
- Modify: `windows/ui/src/app.css`
- Test: `windows/ui/tests/chat/iphone-telas.spec.ts` (novo), `windows/ui/tests/ios-toque.spec.ts`

**Interfaces:**
- Consumes: o chat no iPhone (Tasks 1 a 3).
- Produces:
  - `acompanharAAreaVisivel(): () => void` (`areaVisivel.ts`). Ele lê o `window.visualViewport` (na hora de cada evento: o teste o troca) e, a cada `resize` e `scroll` dele, põe no `document.documentElement`:
    - o `--altura-visivel` (a altura em px) e o `--topo-visivel` (o `offsetTop` em px);
    - o `data-teclado`, quando o `window.innerHeight` menos a altura passa de 100 px.

    Ele devolve o parar.
  - O `Escrever` ganha a prop `noIphone?: boolean`, e a `FotoGrande` ganha `noIphone?: boolean`, `onSalvar?(): void` e `onCompartilhar?(): void`.
  - `Command`: o `chatDownload` ganha `acao?: 'abrir' | 'salvarNasFotos' | 'compartilhar'`.
  - Em `chat/textos.ts`: `SALVAR` = "Salvar", `COMPARTILHAR` = "Compartilhar", `salvarAFoto(nome)` = "Salvar <nome> nas Fotos" e `compartilharAFoto(nome)` = "Compartilhar <nome>".

- [ ] **Step 1: Write the failing tests** (em `tests/chat/iphone-telas.spec.ts`, com o arranjo da Task 2 e a página pelo `abrirIos`)
  - `test('the chat list and the conversation keep the safe area and pass axe')`, nos tamanhos e nos temas:
    - o `dentroDaAreaSegura` do `.conversa-topo`, do `.conversa-log` e do `.escrever`;
    - o gradiente da barra de cima passa por baixo da barra de status, como o do `.bar`;
    - o `semViolacoesSerias`;
    - as fotos `chat-lista`, `conversa` e `foto-grande`.
  - `test('the compose field stays right above the iPhone keyboard')` (Review Focus 4), no 375×667 e no 390×844:
    - um `page.addInitScript` troca o `window.visualViewport` (o `Object.defineProperty`) por um `EventTarget` com a `height`, o `offsetTop`, o `width` e o `scale` que o teste muda;
    - com a conversa aberta, a altura de 360 (e depois o `offsetTop` 120) e o `resize`:
      - o fim do `.escrever` fica no topo mais a altura (com meio pixel de folga);
      - o `.conversa-topo` fica inteiro dentro da área visível;
      - o `<html>` tem o `data-teclado`;
    - a altura de volta à da tela: sem o `data-teclado`, e o `.escrever` no fim da área segura.
  - `test('opening a conversation on the iPhone does not focus the field, and Enviar keeps it')`:
    - no iPhone, a conversa abre sem o foco no campo;
    - com o foco no campo (o toque nele), o toque no Enviar manda a mensagem, e o foco continua no campo;
    - sem o foco no campo, o Enviar com um anexo não o põe lá;
    - no Windows, o campo continua com o foco ao abrir (o `conversa.spec.ts` de hoje).
  - `test('the big photo on the iPhone saves to Photos and shares')`, com a Ana mandando uma foto:
    - a foto grande tem o "Fechar", o "Compartilhar" e o "Salvar", sem o "Baixar";
    - o Salvar manda o `chatDownload` com a `acao` `salvarNasFotos`;
    - o Compartilhar manda com a `acao` `compartilhar`, os dois com o `arquivo` e o `nome` dela.
  - `test('a file tap on the iPhone opens it through the core')`: o toque num arquivo da Ana manda o `chatDownload` sem a `acao` (a `abrir` de fábrica do núcleo).
  - `test('the clip opens the iPhone picker')`: o `input[type=file]` da conversa tem o `multiple` e nenhum `accept` nem `capture`, e assim o iPhone oferece as Fotos, a câmera e os Arquivos.

  Em `tests/ios-toque.spec.ts`, entram na `TELAS`: `Chat (lista)`, com o menu do "+" aberto também; `Conversa`, com um anexo em cima do campo; `Conversa (grupo)`; `Nova conversa`; `Novo grupo`; `Membros do grupo`; e `Foto grande`. Todas pelo servidor de teste.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/iphone-telas.spec.ts tests/ios-toque.spec.ts`
  Expected: FAIL

- [ ] **Step 3: Implement**
  - No `app.css`, só no modo iPhone:
    - a área do toque de 44×44 px dos alvos do chat (o `::after` das regras do iPhone de hoje): o "+", o Voltar e o Ligar da conversa, o grupo do alto, o clipe, o Enviar, o "×" do anexo, o "×" da faixa, o "Tentar de novo", os botões dos balões e os das telas da nova conversa, do novo grupo e dos membros;
    - o `.conversa-topo` com o gradiente por baixo da barra de status (como o `.bar`);
    - o `.win` com a altura `var(--altura-visivel, 100%)`, deslocado pelo `var(--topo-visivel, 0px)`, e sem o espaço da área segura de baixo com o `data-teclado`.
  - O `main.tsx` chama o `acompanharAAreaVisivel()` no primeiro estado do iPhone.
  - O `Escrever` no iPhone:
    - não põe o foco no campo ao montar;
    - o Enviar não leva o foco: o `pointerdown` dele tem o `preventDefault`, e o teclado fica aberto;
    - ele só devolve o foco ao campo se o campo o tinha.
  - A `FotoGrande` no iPhone tem o "Fechar", o "Compartilhar" e o "Salvar" no lugar do "Baixar", com os `aria-label` do `salvarAFoto` e do `compartilharAFoto`. A `Conversa` passa o `noIphone` (o `isIos` do estado, pelo `main.tsx`) e manda a `acao`.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add windows/ui/src windows/ui/tests
git commit -m "feat(iphone): as telas do chat no iPhone (o toque, a área segura, o teclado e a foto grande)"
```

---

### Task 8: A foto sem o lugar (o JPEG, o PNG e o WebP)

**Files:**
- Create: `windows/ui/src/chat/semLugar.ts` (a porta do `Fotos.kt`)
- Modify: `windows/ui/src/chat/envios.ts` (o `preparar` do contexto)
- Modify: `windows/ui/src/chat/cliente.ts` (o `preparar` no modo iPhone)
- Test: `windows/ui/tests/chat/sem-lugar.spec.ts` (novo, só no Node), `windows/ui/tests/chat/iphone.spec.ts`

**Interfaces:**
- Consumes: o modo iPhone do `ChatCliente` (Task 1).
- Produces:
  - `tipoDaFoto(bytes: Uint8Array): 'image/jpeg' | 'image/png' | 'image/webp' | 'image/gif' | null`.
  - `semGps(bytes: Uint8Array): Uint8Array`.
  - `ContextoDosEnvios.preparar?: (dados: File) => Promise<{ dados: Blob; tipo: string }>`: o arquivo que sobe, preparado uma vez por envio, antes do primeiro upload. No iPhone, os bytes saem pelo `semGps`, e o tipo é o `tipoDaFoto` dos bytes ou, sem ele, o declarado. Sem o `preparar` (o Windows), sobe o arquivo como hoje.

- [ ] **Step 1: Write the failing tests**
  - Em `tests/chat/sem-lugar.spec.ts`, os casos do `FotosTest.kt` do Android, menos o `ehPacote` (os pacotes são do Android), um teste para cada, com os mesmos bytes (os ajudantes `tiff`, `segmento`, `exif`, `xmp`, `jpeg`, `chunk`, `riff` e `webp` do teste, em TypeScript):
    - `test('jpeg: the GPS IFD is emptied, the orientation stays, the XMP goes and the image stays the same')`;
    - `test('jpeg: an Exif with an offset out of bounds goes whole')`;
    - `test('jpeg: padding and junk before a marker do not hide the Exif')`;
    - `test('jpeg: nothing after the end of the image, neither the video nor the gain map')`;
    - `test('jpeg: with two scans the end comes from the segments, not from an FF D9 in the middle')`;
    - `test('jpeg: the Photoshop APP13 goes whole and the image stays the same')`;
    - `test('jpeg: the metadata between the scans also go without the place')`;
    - `test('png: the Exif and the XMP go and the other chunks stay the same')`;
    - `test('png: nothing after the IEND')`;
    - `test('png: the ImageMagick Exif in a text also goes')`;
    - `test('webp: the EXIF and the XMP go, the VP8X flags are cleared and the RIFF size is right')`;
    - `test('webp: nothing after the RIFF size')`;
    - `test('a GIF and what is not a photo go as they are')`;
    - `test('tipoDaFoto: the bytes decide, whatever the declared type')`.
  - Em `tests/chat/iphone.spec.ts`, `test('a photo sent from the iPhone goes without the GPS, and from Windows as it is')`:
    - um JPEG com o Exif com a orientação e o IFD de GPS (os ajudantes do `sem-lugar.spec.ts`), anexado pelo `setInputFiles` e enviado;
    - o arquivo que chega à Ana (o `ApiDeTeste.baixar`) tem o IFD de GPS vazio, a orientação e, do SOS ao EOI, os mesmos bytes;
    - no Windows (sem o `plataforma=ios`), o mesmo arquivo chega igual ao que saiu.

- [ ] **Step 2: Run them to see them fail**

  Run: `cd windows/ui && npm run build && npx playwright test tests/chat/sem-lugar.spec.ts tests/chat/iphone.spec.ts`
  Expected: FAIL (o `semLugar.ts` não existe)

- [ ] **Step 3: Implement** o `semLugar.ts` como o `Fotos.kt`, regra por regra (o comentário dele, nas linhas 26 a 47, é a especificação):
  - o JPEG pelos segmentos até o SOS e o fim achado pelos segmentos;
  - no Exif, o IFD de GPS vazio (os valores, as entradas e a contagem zerados); o Exif que não se lê inteiro sai todo;
  - saem o XMP, o APP13 e o índice MPF, e nada fica depois do EOI;
  - o PNG chunk por chunk;
  - o WebP com o tamanho do RIFF refeito.

  O `Envios` usa o `preparar` no `mandarArquivo`, uma vez por envio (o preparado fica no `EnvioDeArquivo`). Um `preparar` que falha (o arquivo que não se lê) é a falha da tentativa: a "Não enviada", com o "Tentar de novo". O `ChatCliente` no iPhone dá o `preparar` ao `criarEnvios`.

- [ ] **Step 4: Run the suite**

  Run: `cd windows/ui && npm run build && npx playwright test`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add windows/ui/src windows/ui/tests
git commit -m "feat(iphone): a foto sem o lugar (o JPEG, o PNG e o WebP)"
```

---

## No fim

- [ ] **As provas, sobre a branch inteira**

  Run: `cd windows/ui && npm ci && npm run build && npx playwright test`
  Expected: PASS (todas as specs, as do Windows e as do iPhone)

  Run: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure && python3 build/check_source_text.py`
  Expected: PASS (647 casos) e `ok`

- [ ] **O GitHub:** depois do push da branch, o `build` (o núcleo, a interface e o Windows) e o `android` passam.

- [ ] **As fotos para o responsável:** as capturas de 390×844 claras e escuras (em `windows/ui/test-results/capturas/`), mandadas no chat para ele aprovar o desenho:
  - `ios-chat-convite`, `ios-chat-da-empresa` e `ios-chat-da-empresa-localizacao`;
  - `ios-contatos-empresa`;
  - `ios-explicacao` e `ios-aviso-da-localizacao`;
  - `ios-chat-lista`, `ios-conversa` e `ios-foto-grande`.

- [ ] **A entrega:** o documento `starsonic-phone/iphone-interface-telas-novas-entrega.md` no Project, em português, com:
  - o que foi feito;
  - as escolhas deste plano e as que a execução tomou, com o custo de cada uma;
  - as provas;
  - o que fica para a parte 2. Os itens da parte 2:
    - o hospedeiro manda o acesso da localização antes do Start e da volta para a frente;
    - o `keyboardDisplayRequiresUserAction` e o que o clipe entrega (o HEIC, a foto da câmera);
    - a origem do WKWebView no CORS e no WebSocket (risco 13 da spec);
    - a bateria do dia.
