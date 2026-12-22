# O núcleo do iPhone 1.0: o chat, a lista da empresa e a localização — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** no modo iPhone, o núcleo (`starsonic/desktop`) aceita os comandos do chat com os ganchos do hospedeiro, guarda a lista da empresa que a interface baixa e a usa nos nomes, e roda as regras da localização do Android adaptadas ao iPhone, falando com o servidor do chat por um gancho novo, tudo testado no Linux.

**Architecture:** o chat e a lista reaproveitam o que o Windows já tem (a `ChatStore`, a `CompanyListStore` e as mensagens `chatChave`, `janela`, `abrir` e `contatosEmpresa`), agora valendo no iPhone, com três comandos novos só do iPhone. A localização é um módulo novo e portátil, `Localizacao.{h,cpp}`: as regras puras (a porta do `Envios.kt` e do `ExpedienteFormat.kt`) e o `LocationEngine` (a porta do `LocationController.kt`), que só conversa por funções injetadas (o relógio, o agendador, os pedidos ao servidor, o GPS) e por isso se testa com falsos. O `DesktopApp` liga o motor aos ganchos do hospedeiro, ao estado e aos comandos.

**Tech Stack:** C++17 portátil (o mesmo código entra no app do Windows, pelo glob do `windows/app/CMakeLists.txt`, e no do iPhone, na parte 2), nlohmann::json (já no projeto), doctest (`tests/desktop`: os `test_*.cpp` entram sozinhos no `desktop_tests`).

**Spec:** `docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md` (seções 4.1, 4.2, 4.4, 4.5, 6.3 e 8), com o contrato da ponte em `docs/ponte-windows.md` ("O modo iPhone" e "O chat (0.2.0)") e o da API em `docs/chat-protocolo.md` (seções 3, 13 e 14). A referência das regras da localização é o Android 0.2.1: `android/app/src/main/java/br/com/starsonic/phone/location/{LocationController,Envios,ExpedienteFormat}.kt` e os testes deles.

**Fora deste plano:** as telas do modo iPhone (o plano seguinte, sobre o contrato deste); o hospedeiro em Swift, a extensão das notificações e o registro do aviso (`PUT /api/v1/computadores/eu/aviso`), que são da parte 2, no Mac (spec, 6.4); qualquer mudança no Windows e no Android. Duas escolhas que a spec deixa para quem constrói (seção 11) ficam com o hospedeiro, porque dependem do CoreLocation: a precisão pedida ao GPS em cada caso (o núcleo só liga e desliga o GPS; a precisão menor com o carro parado é medida no teste da bateria) e o gatilho que acorda o app (o núcleo só liga e desliga a vigia; as mudanças grandes de lugar, uma cerca em volta da última posição, ou as duas).

## Global Constraints

- **O Windows não muda.** Tudo o que este plano acrescenta (comandos, campos do estado, ganchos e comportamento) só existe com `Platform::IPhone`. No Windows, os comandos novos são recusados com `comando recusado no modo Windows: <nome>`, o estado não ganha campo nenhum, e os testes de hoje do Windows continuam passando sem mudança.
- **C++17 portátil:** nada de Windows nem de POSIX (sem `localtime_r`, sem `<unistd.h>`). O mesmo código compila no MSVC do app do Windows e, na parte 2, no clang do iPhone.
- **Os literais do C++ (também nos testes) são ASCII** (`build/check_source_text.py`): um acento vai como bytes de UTF-8 em escape, como `"\xc3\xa0s"` para "às".
- **O diagnóstico** (`hooks.log`) nunca leva a chave do chat, a empresa, um nome, um número ou uma observação de contato, uma posição (latitude, longitude, precisão ou idade), o texto do expediente nem o corpo de uma resposta do servidor. Só as linhas fixas deste plano, contagens e o status HTTP.
- **O endereço do servidor do chat:** `https://chat.starcloud-starsonic.com.br:8443`, o mesmo do `windows/ui/src/chat/endereco.ts` e do `kChatOrigin` do app do Windows. As rotas usadas pelo núcleo: `POST /api/v1/pessoas/eu` (corpo `{"ramal":"…","nome":"…"}`), `GET /api/v1/localizacao` e `PUT /api/v1/localizacao/posicao` (corpo `{"lat":…,"lon":…,"precisao":…,"idadeMs":…}` ou `{"semLocalizacao":true}`).
- **O nome da pessoa no chat:** o nome da conta sem os brancos das pontas ou, vazio, o ramal, cortado em 80 pontos de código (o `MAX_NOME` do `windows/ui/src/chat/cliente.ts`).
- **Os números da localização** (os do `Envios.kt`): a volta a cada 60.000 ms; manda ao andar 50 m; manda parado a cada 120.000 ms; consulta a cada 3.600.000 ms e 5.000 ms depois do `muda`; a posição mais velha que vai, 600.000 ms (o limite do `idadeMs` no servidor); a linha da posição mandada no diagnóstico, no máximo a cada 600.000 ms.
- **As linhas da localização no diagnóstico,** exatas, cada uma só quando muda (a mesma duas vezes seguidas sai uma vez): `localizacao: ligada no expediente`; `localizacao: parada (<motivo>)`, com o motivo `desligada na empresa`, `sem a marca`, `pausada`, `fora do expediente`, `sem permissao`, `localizacao desligada no iPhone`, `fora do chat`, `iPhone tirado do chat` ou `sem conta`; e `localizacao: posicao mandada`. A hora vem do próprio diagnóstico do hospedeiro.
- **O texto do expediente** é o do `textoDoExpediente` do Android, palavra por palavra ("de segunda a sexta, das 8:00 às 18:00").
- **Os testes** são doctest, em inglês nos nomes (como os de `tests/desktop`), com dados inventados: nunca uma senha, um cliente ou um contato de verdade.

## Review Focus

1. **A resposta que chega tarde:** uma consulta, uma entrada ou um envio respondidos depois de uma parada (o Sair, o `chatUnlink`, a troca de pessoa, a troca de chave, o fim do expediente) não mudam nada: não ligam o GPS, não mostram as marcas de antes e não mandam nada pela pessoa de antes.
2. **O iPhone que acorda atrasado:** com o app suspenso, a hora da parede passa do `muda` sem as tarefas rodarem. Na volta, nenhuma posição vai depois do `muda`, e o GPS desliga no primeiro acontecimento depois de acordar.
3. **O iPhone dividido:** depois do Editar para outro ramal, ou do Sair e de outro Entrar, nada da localização da pessoa de antes vale para a nova (as marcas, a posição guardada, o último envio, a explicação vista). A lista da empresa e os nomes ficam: são da empresa.
4. **A lista grande:** a lista de 10.000 contatos chega num comando só, é guardada uma vez, e os nomes da ligação recebida continuam sem percorrer a lista.
5. **A chave trocada:** o `chatLink` com outra chave (outra empresa, ou a mesma ligada de novo) tira a lista da ligação de antes antes de qualquer nome vir dela, e as respostas a caminho com a chave de antes não valem.

---

### Task 1: O chat no iPhone (os comandos, o estado e os avisos)

**Files:**
- Modify: `starsonic/desktop/Protocol.h`, `starsonic/desktop/Protocol.cpp` (o comando `chatClearNotices`, o `acao` do `chatDownload`)
- Modify: `starsonic/desktop/DesktopApp.h`, `starsonic/desktop/DesktopApp.cpp` (os seis comandos nos dois modos, o `chat` no estado do iPhone, a abertura com o `chat.json`, a `janela` e o `abrir` do chat no iPhone, os ganchos novos)
- Modify: `tests/desktop/desktop_fixture.h` (os ganchos novos no `host`; o `computerName` `"iPhone"` no iPhone)
- Test: `tests/desktop/test_iphone_mode.cpp`
- Modify: `docs/ponte-windows.md` ("O modo iPhone" e "O chat (0.2.0)")

**Interfaces:**
- Produces:
  - `DesktopHooks::chatClearNotices`: `std::function<void(int64_t conversa)>`: tira as notificações do chat da conversa (0: todas as do chat).
  - `DesktopHooks::chatFile`: `std::function<void(const std::string& arquivo, const std::string& nome, const std::string& chave, const std::string& acao)>`, só no iPhone, com a `acao` `"abrir"` (a pré-visualização do iPhone, com o Compartilhar e o Salvar em Arquivos), `"salvarNasFotos"` ou `"compartilhar"`.
  - O comando `{"v":1,"cmd":"chatClearNotices","conversa":N}` (`N` inteiro ≥ 0), só do iPhone.
  - O `chatDownload` ganha o campo opcional `acao`; sem ele, `"abrir"`.
  - O `chat` do estado no iPhone, com o `computador` vindo do `DesktopConfig::computerName` (o hospedeiro dá `"iPhone"`).

- [ ] **Step 1: Write the failing tests** (em `test_iphone_mode.cpp`; o `Harness h(Platform::IPhone)` passa a ter `computerName` `"iPhone"`, e os ganchos novos entram no `host` como `chatClearNotices <n>` e `chatFile <arquivo> | <nome> | <chave> | <acao>`)

  No lugar do teste `"the iPhone state has no chat and the chat commands are refused"`:
  - `TEST_CASE("the iPhone state has the chat with the iPhone name")`: sem a ligação, `state["chat"] == {"ligado":false,"empresa":"","computador":"iPhone","contaConectada":false}`; depois de o Entrar registrar o 2001, `contaConectada` `true`, e o `dados/chat.json` existe (o par do ramal, pelo cifrador).
  - `TEST_CASE("the six chat commands work on the iPhone")`, com a chave inventada de sempre (`Chave_de-teste-inventada-0123456789-ABCDxyz`) e a empresa `ACME Comércio Ltda`:
    - o `chatKey` sem a ligação manda `{"v":1,"type":"chatChave","chave":"","empresa":""}`; depois do `chatLink`, a chave e a empresa;
    - o `chatLink` liga (`chat.ligado` `true`, `chat.empresa`), e o `dados/chat.json` não tem a chave às claras;
    - o `chatNotify` com a conversa 7 põe `chatNotice 7 Ana Souza | Bom dia` no `host`; com o Não perturbe ligado, nada no `host` e a linha `chat: aviso calado (nao perturbe)`;
    - o `chatBadge` 3 põe `chatBadge 3`; o 3 de novo, nada;
    - o `chatDownload` sem `acao` põe `chatFile 0123456789abcdef0123456789abcdef | Pedido 123.pdf | <a chave> | abrir` (e nada no `chatDownload`, que é do Windows);
    - depois do `chatUnlink` (`chat.ligado` `false`), o `chatDownload` deixa só `chat: chatDownload ignorado (sem a chave)`.
  - `TEST_CASE("chatDownload acao on the iPhone and on Windows")`: no iPhone, `"acao":"salvarNasFotos"` e `"acao":"compartilhar"` vão ao `chatFile` com a ação; `"acao":"imprimir"` deixa `comando ignorado: chatDownload: acao invalida` e nada no `host`. No Windows, `"acao":"abrir"` vai ao `chatDownload` de sempre, e `"acao":"compartilhar"` é recusado com a mesma linha.
  - `TEST_CASE("chatClearNotices reaches the host on the iPhone and is refused on Windows")`: a conversa 7 põe `chatClearNotices 7`; a 0, `chatClearNotices 0`; a -1 e a `"7"` deixam `comando ignorado: chatClearNotices: conversa invalida`; no Windows, `comando recusado no modo Windows: chatClearNotices`.
  - `TEST_CASE("the window in front and the chat abrir work on the iPhone")`: antes do primeiro `ready`, `SetWindowInFront(true)`, `OpenRecents()` e `OpenChat(7)`; o `ready` manda, nesta ordem, o estado, a `janela` (`frente` `true`) e um `abrir` só, o do último toque: `{"v":1,"type":"abrir","tela":"chat","conversa":7}`. Depois do `ready`, o `OpenChat(9)` manda o `abrir` na hora, e o `SetWindowInFront(false)` manda a `janela` com `frente` `false`. Nenhuma linha `recusad`.
  - `TEST_CASE("the iPhone diagnostics never carry the chat key or the company")`: depois do `chatLink`, do `chatKey` e do `chatDownload`, nenhuma linha do diagnóstico tem a chave nem `ACME`.
  - Mudar `TEST_CASE("every PC command is refused on the iPhone without changing anything")`: os seis comandos do chat saem da lista dos recusados.
  - Mudar `TEST_CASE("an abrir asked before the ready goes in the ready, after the state and the agenda")`: a `janela` (`frente` `false`) passa a vir entre a agenda e o `abrir`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake -S tests/desktop -B build-desktop-tests && cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="*chat*,*abrir*,*PC command*"`
  Expected: FAIL (o `chatClearNotices` e o `chatFile` não existem, e o chat é recusado no iPhone)

- [ ] **Step 3: Implement**
  - `Protocol`: `CommandKind::ChatClearNotices` com o `conversa`; o `chatDownload` lê o `acao` opcional (`"abrir"`, `"salvarNasFotos"` ou `"compartilhar"`; outro valor, ou um que não é texto, recusa o comando com `acao invalida`); o `LogName` e o `CommandName` do novo.
  - `DesktopApp`: no `PlatformOf`, os seis comandos do chat saem da lista do Windows, e o `ChatClearNotices` é só do iPhone. A abertura do iPhone lê o `chat.json` (a `ChatStore`), como a do Windows, e o registro da conta põe o par no `chat.json` também no iPhone. O estado do iPhone leva o `chat`. No iPhone, o `chatDownload` vai ao `hooks.chatFile` com a `acao`; no Windows, só a `acao` `"abrir"` vale e vai ao `hooks.chatDownload` de sempre. O `SetWindowInFront` e o `OpenChat` valem no iPhone como no Windows (as linhas `janela na frente: recusada no modo iPhone` e `abrir o chat: recusado no modo iPhone` saem). No iPhone, o `abrir` pedido antes do primeiro `ready` é um só, o do último toque (o dos Recentes ou o do chat), e o `ready` manda, nesta ordem: o estado, a agenda (com a `vez` maior que 0), a `janela` e o `abrir`.
  - O comentário do modo iPhone no `DesktopApp.h` diz o que mudou.

- [ ] **Step 4: Run the whole core suite**

  Run: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure`
  Expected: PASS, também os testes do chat do Windows (`test_chat.cpp`, `test_chat_windows.cpp`, `test_chat_files.cpp`)

- [ ] **Step 5: Document** em `docs/ponte-windows.md`: em "O modo iPhone", a seção "Os comandos do PC, recusados no iPhone" perde o chat; uma seção nova "O chat no iPhone" diz o que vale como no Windows (os seis comandos, o `chatChave`, a `janela`, o `abrir`, o `chat.json` pelo cifrador do iPhone), o `computador` (`"iPhone"`), o `chatClearNotices`, o `acao` do `chatDownload` com o gancho `chatFile`, e a ordem do `ready` do iPhone. Em "O chat (0.2.0)", as frases "só no Windows" e "No iPhone, os seis são recusados" passam a apontar para a seção nova.

- [ ] **Step 6: Commit**

```bash
git add starsonic/desktop/Protocol.h starsonic/desktop/Protocol.cpp starsonic/desktop/DesktopApp.h starsonic/desktop/DesktopApp.cpp tests/desktop/desktop_fixture.h tests/desktop/test_iphone_mode.cpp docs/ponte-windows.md
git commit -m "feat(iphone): o chat no núcleo do iPhone (os comandos, o estado e os avisos)"
```

---

### Task 2: A lista da empresa no iPhone (a lista que a interface baixa, o arquivo e os nomes)

**Files:**
- Modify: `starsonic/desktop/Chat.h`, `starsonic/desktop/Chat.cpp` (o `ChatKeyOwner`)
- Modify: `starsonic/desktop/Stores.h`, `starsonic/desktop/Stores.cpp` (a `versao` e a `dona` na `CompanyListStore`)
- Modify: `starsonic/desktop/Protocol.h`, `starsonic/desktop/Protocol.cpp` (o comando `companyList`; o `empresa.versao` só no iPhone)
- Modify: `starsonic/desktop/DesktopApp.h`, `starsonic/desktop/DesktopApp.cpp`
- Test: `tests/desktop/test_stores.cpp`, `tests/desktop/test_iphone_mode.cpp`
- Modify: `docs/ponte-windows.md`

**Interfaces:**
- Consumes (Task 1): o `chatLink` e o `chatUnlink` no iPhone; `ChatStore::Link()`.
- Produces:
  - `std::string ChatKeyOwner(const std::string& chave)`: o SHA-256 dos bytes da chave, em hexadecimal minúsculo (o `Sha256Digest` do `Pbkdf2.h`), a "dona" da lista. A chave nunca vai ao arquivo.
  - `bool CompanyListStore::Replace(std::vector<SheetContact> contacts, int64_t updatedMs, std::string version = "", std::string owner = "")`, `const std::string& Version() const` e `const std::string& Owner() const`: o `contatos-empresa.json` ganha `"versao"` e `"dona"` só quando não são vazios (o arquivo do Windows fica igual); o `Load` lê os dois (sem eles, `""`); o `Clear` os apaga.
  - O comando `{"v":1,"cmd":"companyList","versao":"<32 de [0-9a-f], ou vazio>","lidaEm":N,"contatos":[{"nome":"…","numero":"…","obs":"…"}]}`, só do iPhone, com o corpo do `GET /api/v1/empresa/contatos` de antes (protocolo, seção 14). O `obs` é opcional.
  - No estado do iPhone, o `empresa`: `{"link":"","situacao":"ok"|"nenhuma","erro":"","atualizadaEm":<lidaEm>,"quantos":N,"vez":V,"versao":"…"}` (o `versao` só no iPhone).
  - Os nomes no iPhone (a recebida, os Recentes e a perdida): o da agenda, depois o da lista da empresa, depois o que a central mandou.

- [ ] **Step 1: Write the failing tests**
  - Em `test_stores.cpp`, `TEST_CASE("CompanyListStore keeps the versao and the dona")`: o `Replace` com a versão `0123456789abcdef0123456789abcdef` e a dona `ChatKeyOwner("Chave_de-teste-inventada-0123456789-ABCDxyz")` grava as duas no arquivo, e um store novo lê as duas; o `Replace` sem as duas grava o arquivo sem as chaves `versao` e `dona`; o `Clear` as tira. E `TEST_CASE("ChatKeyOwner is the lowercase hex SHA-256 of the key")`: `ChatKeyOwner("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"`.
  - Em `test_iphone_mode.cpp` (a lista de exemplo: `Helena Costa` `11911112222` `Financeiro`, `Igor Mendes` `11933334444` sem `obs`, versão `0123456789abcdef0123456789abcdef`, `lidaEm` `1793790000000`):
    - `TEST_CASE("companyList stores the list, sends contatosEmpresa and the summary")`: ligado ao chat, o comando manda exatamente `{"v":1,"type":"contatosEmpresa","vez":1,"contatos":[{"nome":"Helena Costa","numero":"11911112222","observacao":"Financeiro"},{"nome":"Igor Mendes","numero":"11933334444","observacao":""}]}`; o `empresa` do estado é `{"link":"","situacao":"ok","erro":"","atualizadaEm":1793790000000,"quantos":2,"vez":1,"versao":"0123456789abcdef0123456789abcdef"}`; o `ready` manda de novo a `contatosEmpresa`, depois da agenda e antes da `janela`; o diagnóstico ganha `lista da empresa: 2 contatos (chat)`.
    - `TEST_CASE("the company list names calls after the agenda and before the central name")`: com a agenda de exemplo (a Ana no 2003) e uma lista com `Ana da Lista` no 2003 e `Recepção` no 3001, a recebida do 2003 é `Ana Souza`, a do 3001 é `Recepção`, e a do 4000, com o nome `Fulano` da central, é `Fulano`; o mesmo nos Recentes e no texto da perdida.
    - `TEST_CASE("the stored list names calls after a restart, before any ready")`: depois do `Restart`, sem `ready`, a recebida do 3001 é `Recepção`; o `ready` manda a lista com a `vez` 1.
    - `TEST_CASE("the list goes away with chatUnlink and with another link")`: o `chatUnlink` manda a `contatosEmpresa` vazia com a `vez` seguinte, o `empresa` volta a `situacao` `"nenhuma"` com `quantos` 0 e `versao` `""`, a recebida do 3001 fica com o nome da central, e o diagnóstico ganha `lista da empresa: apagada (fora do chat)`. O `chatLink` com outra chave faz o mesmo, com `lista da empresa: apagada (outra ligacao)`. O `contatos-empresa.json` de outra dona, numa abertura, sai na abertura com a mesma linha, e o `ready` não manda lista.
    - `TEST_CASE("an empty versao clears the list")`: com lista, o `companyList` com a `versao` `""` e `contatos` `[]` faz o que o `chatUnlink` faz com a lista, com `lista da empresa: apagada (a empresa sem lista)`; sem lista, nada muda e nenhuma mensagem vai.
    - `TEST_CASE("invalid companyList commands are refused whole")`: a `versao` com maiúsculas ou com 31 caracteres, o `lidaEm` -1 ou `"1"`, os `contatos` que não são lista, com 10.001 itens, ou com um item sem o `numero` em texto deixam `comando ignorado: companyList: <campo> invalido` (`versao`, `lidaEm` ou `contatos`), e nada muda. Sem a ligação ao chat, `comando ignorado: companyList: sem a ligacao`.
    - `TEST_CASE("companyList is refused on Windows and the spreadsheet commands stay refused on the iPhone")`.
    - `TEST_CASE("the diagnostics never carry the names or numbers of the company list")`.
    - `TEST_CASE("a list of 10000 contacts is stored once and names a call")`: 10.000 contatos inventados (`Contato 0` a `Contato 9999`, números `30000000` a `30009999`); o `files.writeCount` sobe 1 com o comando; a recebida do `30009999` é `Contato 9999`.
    - `TEST_CASE("the list stays with another account")`: o Entrar como o 2003 não manda `contatosEmpresa` nem muda o `empresa`, e a recebida do 3001 continua `Recepção` (a lista é da empresa, não da pessoa).
  - Mudar `TEST_CASE("the iPhone start does not migrate, read the company list or watch BLF")`: a abertura do iPhone continua sem nenhuma leitura da planilha (nenhum `fetchCompanyList`).

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="*company*,*CompanyList*,*ChatKeyOwner*,*list*"`
  Expected: FAIL (o `ChatKeyOwner` e o `companyList` não existem)

- [ ] **Step 3: Implement**
  - O `ChatKeyOwner` em `Chat.h`/`Chat.cpp`; a `versao` e a `dona` na `CompanyListStore`.
  - O comando `companyList` no `Protocol`, com a regra do Step 1; os itens que não passam na regra da loja (sem nome ou sem número que valha) ficam de fora, como hoje.
  - No `DesktopApp` do iPhone: a abertura lê a `CompanyListStore` e, se a dona não é a da chave guardada (ou não há ligação), a apaga com a linha `lista da empresa: apagada (outra ligacao)`. Com uma lista que vale, a `vez` começa em 1 e o `empresa` mostra `"ok"`. O `companyList` troca a lista (com a dona da chave de agora), sobe a `vez`, manda a `contatosEmpresa` e o estado. Uma gravação que falha deixa `contatos-empresa.json: a lista nao foi gravada`, e nada muda. O `chatUnlink` e o `chatLink` com outra dona apagam a lista, como no Step 1. O `ready` do iPhone manda a lista (com a `vez` maior que 0) depois da agenda. Os nomes do iPhone ganham a lista depois da agenda.

- [ ] **Step 4: Run the whole core suite**

  Run: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure`
  Expected: PASS, também `test_lista_empresa.cpp` (a planilha do Windows)

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, numa seção nova "A lista da empresa no iPhone": de onde vem (a interface baixa o `GET /api/v1/empresa/contatos` e manda o `companyList`; a 304 e a falha de rede não mandam nada), a dona, quando a lista sai, o `empresa` do iPhone com o `versao` (o `If-None-Match` da interface), a `contatosEmpresa` no `ready` e a ordem dos nomes. Em "Os comandos do PC, recusados no iPhone", o `setCompanyList` e o `refreshCompanyList` continuam (são da planilha do Windows).

- [ ] **Step 6: Commit**

```bash
git add starsonic/desktop/Chat.h starsonic/desktop/Chat.cpp starsonic/desktop/Stores.h starsonic/desktop/Stores.cpp starsonic/desktop/Protocol.h starsonic/desktop/Protocol.cpp starsonic/desktop/DesktopApp.h starsonic/desktop/DesktopApp.cpp tests/desktop/test_stores.cpp tests/desktop/test_iphone_mode.cpp docs/ponte-windows.md
git commit -m "feat(iphone): a lista da empresa no núcleo do iPhone (o comando, o arquivo e os nomes)"
```

---

### Task 3: As regras da localização (o envio, as respostas e o expediente)

**Files:**
- Create: `starsonic/desktop/Localizacao.h`, `starsonic/desktop/Localizacao.cpp`
- Test: `tests/desktop/test_localizacao_regras.cpp`

**Interfaces:**
- Produces (em `Localizacao.h`, no `namespace starsonic`):

```cpp
constexpr int64_t kLocationPeriodMs = 60000;        // uma volta por minuto
constexpr double kLocationDistanceM = 50.0;         // manda ao andar 50 m
constexpr int64_t kLocationStillMs = 120000;        // manda parado a cada 2 min
constexpr int64_t kLocationConsultMs = 3600000;     // a consulta de cada hora
constexpr int64_t kLocationChangeMarginMs = 5000;   // consulta 5 s depois do muda
constexpr int64_t kLocationOldestMs = 600000;       // o limite do idadeMs no servidor
constexpr int64_t kLocationNoteMs = 600000;         // a linha da posicao mandada, no maximo a cada 10 min

struct WorkShift { std::string start, end; };                                   // "08:00", "18:00"
struct WorkHours { std::string zone; std::array<std::optional<WorkShift>, 7> days; };   // days[0]: domingo
struct LocationState {                         // o GET /api/v1/localizacao
    bool on = false;                           // ligada
    bool inside = false;                       // dentro
    bool sends = false;                        // manda
    bool paused = false;                       // pausada
    std::optional<int64_t> changesAt;          // muda (ms desde 1970)
    std::optional<WorkHours> hours;            // expediente
};
struct SentPosition { int64_t atMs; double lat, lon; };   // o ultimo envio aceito (a hora e a da volta)
enum class LocationReaction { Proceed, Stop, ReEnter, Removed, Wait, Discard };

std::optional<LocationState> ParseLocationState(const std::string& body);   // nada: a resposta nao se le
std::string WorkHoursText(const WorkHours& hours);                           // UTF-8
bool Locates(const std::optional<LocationState>& state, bool linked);
double DistanceMeters(double lat1, double lon1, double lat2, double lon2);   // haversine, raio de 6.371.000 m
bool ShouldSend(const std::optional<SentPosition>& last, double lat, double lon, int64_t nowMs);
int64_t NextConsult(int64_t nowMs, std::optional<int64_t> changesAt);
LocationReaction ReactionTo(int status, const std::string& error);         // status 0: sem resposta
LocationState StateAfter(LocationState state, int status, const std::string& error);
std::string ErrorCodeOf(const std::string& body);                           // o "erro" do corpo; "" sem ele
std::string PositionBody(double lat, double lon, double precision, int64_t ageMs);
std::string NoLocationBody();                                                // {"semLocalizacao":true}
```

- [ ] **Step 1: Write the failing tests** (`test_localizacao_regras.cpp`; os casos são os do `EnviosTest.kt` e do `ExpedienteFormatTest.kt`, com os mesmos valores)
  - `TEST_CASE("location: locates only with everything")`: `Locates` só é `true` com a ligação e o estado `on`, `inside`, `sends` e sem `paused`; `false` sem estado, sem a ligação, e com cada um dos quatro do lado errado.
  - `TEST_CASE("location: when a position goes")`: sem o último, vai; com o último em `1_000_000` no mesmo lugar, `ShouldSend` às `1_030_000` é `false` a 49 m ao norte e `true` a 51 m; no mesmo lugar, `false` às `1_119_999` e `true` às `1_120_000`; com o relógio que voltou (`999_999` e `0`), `true`; na mesma hora e no mesmo lugar, `false`. `DistanceMeters` de 51 m ao norte dá 51 ± 1, e de um ponto a ele mesmo, 0.
  - `TEST_CASE("location: the next consult")`: com `agora` = `1_000_000`, o `muda` em `agora + 600_000` dá `agora + 605_000`; em `agora + 3 h`, `agora + 3_600_000`; sem `muda`, com `muda` igual a `agora` ou antes, `agora + 3_600_000`.
  - `TEST_CASE("location: reactions")`: 200 a 299 → `Proceed`; 0 → `Wait`; 409 com `desligada`, `naoManda`, `pausada` ou `foraDoExpediente` → `Stop`; 409 `pessoa` → `ReEnter`; 401 `chave` → `Removed`; 400 com qualquer erro → `Discard`; 429, 500, 503, 302, 403, 404, 413, 409 `outraCoisa`, 409 `""`, 401 `""` e 401 `outra` → `Wait`.
  - `TEST_CASE("location: the state after a refusal")`: o 409 `pausada` liga o `paused`; o `foraDoExpediente` desliga o `inside`; o `naoManda`, o `sends`; o `desligada`, o `on`; qualquer outra resposta deixa o estado igual.
  - `TEST_CASE("location: the work hours text")`, com a acentuação em bytes UTF-8: `"de segunda a sexta, das 8:00 às 18:00"`; `"no sábado, das 8:00 às 12:00"`; `"na segunda, das 8:00 às 18:00"`; `"no domingo, das 8:00 às 18:00"`; `"na segunda e na terça, das 8:00 às 18:00"`; `"no sábado e no domingo, das 8:00 às 18:00"`; `"na segunda, das 22:00 às 6:00"`; `"na segunda, das 22:00 à 1:00"`; `"na segunda, da 1:00 às 18:00"`; `"na segunda, da 0:00 à 0:30"`; `"na segunda, das 8:30 às 12:45"`; `"na segunda, da 0:00 às 24:00"`; `"de segunda a sexta, das 8:00 às 18:00; no sábado, das 8:00 às 12:00"`; `"na segunda, das 8:00 às 18:00; na quarta, das 8:00 às 18:00"`; `"na segunda, das 9:00 às 17:00; no domingo, das 8:00 às 18:00"`; `"todos os dias, das 8:00 às 18:00"`; e `""` sem nenhum dia.
  - `TEST_CASE("location: reading the server state")`: o exemplo do protocolo (seção 13) dá `on`, `inside`, `sends`, sem `paused`, o `changesAt` `1793790000000` e o expediente de segunda a sexta; com a localização desligada (`"expediente":null`, `"muda":null`), sem `hours` e sem `changesAt`; sem o `manda`, com o `dentro` em texto ou com um corpo que não é JSON, nada; os `dias` com menos de 7 itens valem (os que faltam são dias sem expediente).
  - `TEST_CASE("location: the error code and the request bodies")`: `ErrorCodeOf(R"({"erro":"pausada"})") == "pausada"`, e `""` sem o campo ou sem JSON; o `PositionBody(-23.55, -46.63, 12, 3000)` lido de volta dá os quatro valores, e o `NoLocationBody()` é `{"semLocalizacao":true}`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake -S tests/desktop -B build-desktop-tests && cmake --build build-desktop-tests -j2`
  Expected: o build falha (o `Localizacao.h` não existe)

- [ ] **Step 3: Implement** as funções em `Localizacao.cpp` (o `WorkHoursText` é a regra do `textoDoExpediente`: da segunda ao domingo, os dias seguidos com o mesmo turno viram um grupo, "de A a B" com três ou mais, "na A e na B" com dois, "no sábado" com um, "todos os dias" com os sete, e os grupos juntos por `"; "`; "da"/"à" para as horas 0 e 1).

- [ ] **Step 4: Run them to see them pass**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="location:*"`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add starsonic/desktop/Localizacao.h starsonic/desktop/Localizacao.cpp tests/desktop/test_localizacao_regras.cpp
git commit -m "feat(iphone): as regras da localização no núcleo (a porta do Envios e do expediente do Android)"
```

---

### Task 4: O motor da localização (as consultas, o expediente e as posições)

**Files:**
- Modify: `starsonic/desktop/Chat.h`, `starsonic/desktop/Chat.cpp` (o endereço do servidor e o nome no chat)
- Modify: `starsonic/desktop/Localizacao.h`, `starsonic/desktop/Localizacao.cpp` (o `LocationEngine`)
- Create: `tests/desktop/location_rig.h` (os falsos dos testes do motor)
- Test: `tests/desktop/test_localizacao.cpp`

**Interfaces:**
- Consumes (Task 3): todas as funções e constantes de `Localizacao.h`.
- Produces:

```cpp
// Chat.h
constexpr const char* kChatServer = "https://chat.starcloud-starsonic.com.br:8443";
std::string ChatPersonName(const std::string& accountName, const std::string& ramal);   // ver Global Constraints

// Localizacao.h
struct ChatHttpRequest { std::string method, url, key, body; };   // url: kChatServer + a rota; body "" sem corpo
struct ChatHttpResponse { int status = 0; std::string body; };    // status 0: sem resposta
struct LocationAccount { std::string ramal, name; };              // name: o ChatPersonName
struct LocationAccess { bool precise = true, always = true, servicesOn = true; };
struct LocationFix { double lat = 0, lon = 0, precision = 0; int64_t ageMs = 0; };
struct LocationView {                          // o que as telas leem
    bool on = false, sends = false, paused = false;   // as marcas da ultima resposta
    std::string hours;                         // o WorkHoursText do expediente ("" sem ele)
    bool locating = false;                     // o GPS ligado agora
    bool missingPrecise = false, missingAlways = false, servicesOff = false;   // o ultimo SetAccess
};
struct LocationDeps {
    Clock& clock;
    Scheduler& scheduler;   // as tarefas rodam na thread do motor (no DesktopApp, a fila de comandos)
    std::function<std::optional<ChatLink>()> link;
    std::function<std::optional<LocationAccount>()> account;
    // Um pedido ao servidor. A resposta vem uma vez, na thread do motor, mais tarde (nunca dentro da chamada).
    std::function<void(const ChatHttpRequest&, std::function<void(const ChatHttpResponse&)>)> request;
    std::function<void(bool on)> gps;      // so quando muda
    std::function<void(bool on)> watch;    // a vigia das mudancas grandes; so quando muda
    std::function<void()> removed;         // o 401 "chave": quem chama esquece a ligacao e a lista
    std::function<void()> changed;         // a View mudou
    std::function<void(const std::string&)> log;
};
class LocationEngine {
public:
    explicit LocationEngine(LocationDeps deps);
    void Start();        // a abertura do app (com ou sem a interface), e o Entrar depois do Sair
    void Stop();         // o Sair: para tudo
    void ConsultNow();   // depois do chatLink e do chatUnlink; so entre o Start e o Stop
    void Foreground();   // o app veio para a frente
    void Wake();         // o iPhone acordou o app (uma mudanca grande de lugar, uma ligacao)
    void SetAccess(const LocationAccess& access);
    void OnFix(const LocationFix& fix);
    const LocationView& View() const;
};
```

**As regras do motor** (a do Android, menos o que o Step 1 diz diferente):
- **As consultas:** no `Start`, no `ConsultNow` e na `NextConsult` da última resposta. Uma sem resposta volta a cada 60 s até uma responder; o último estado respondido vale até o `muda`. No `muda`, o motor para antes de consultar (o estado fica fora do expediente) e só a resposta seguinte diz como ficou. Um `muda` que já passou na resposta traz a consulta em 60 s. O 409 `foraDoExpediente` que chega antes do `muda` conhecido também.
- **O ciclo** (com `Locates` e o acesso completo): liga o GPS (`gps(true)`) e marca uma volta a cada 60 s. A primeira posição válida que chega no ciclo vai na hora; depois, cada volta usa a posição mais nova que chegou desde a volta anterior (ou a guardada) e manda pelo `ShouldSend`, com a hora da volta. A idade que vai é a da posição ao chegar mais o tempo desde a chegada; a que passaria de 600.000 ms sai sem ir. Uma posição com um número que não é finito, ou tirada antes de o ciclo começar (a chegada menos a idade antes do começo, com a chegada depois dele), não vale. Uma posição que chega com o GPS desligado não vale.
- **Um pedido por vez:** uma volta com um pedido a caminho não manda; a posição dela fica guardada (só a mais nova).
- **Sem internet** (status 0 ou a reação `Wait`): a posição fica guardada (só a mais nova) e vai numa volta seguinte.
- **Toda parada** (a recusa que para, o fim do expediente, o `Stop`, a falta de acesso, o 401, fora do chat, sem conta) desliga o GPS na hora, joga fora a posição guardada e o último envio, e os pedidos a caminho deixam de valer: a resposta deles não muda nada.
- **A entrada:** antes da primeira consulta e de cada envio, o motor entra como a conta de agora (`POST /api/v1/pessoas/eu`), uma vez por conta (na memória). A troca de pessoa e o 401 estão na Task 5.

- [ ] **Step 1: Write the failing tests**

  Os falsos, em `location_rig.h`:
  - `SleepyTime` (`Clock` e `Scheduler`): `Advance(ms)` anda de tarefa em tarefa (cada uma roda na hora dela) e roda as vencidas; `Sleep(ms)` anda a hora sem rodar nada (o iPhone suspenso: as tarefas rodam atrasadas no próximo `Advance`); `SetNow(ms)` põe a hora em qualquer instante, também para trás; `lateCancel` como no `FakeTime`. Começa em `kStart` = `1793790000000`.
  - `FakeChatServer`: guarda os pedidos inteiros (`requests`) e os resume na ordem, em `calls`, como `"entrar:<ramal>"`, `"localizacao"`, `"posicao"` e `"semLocalizacao"` (`First(n)`: os n primeiros); responde na hora (num `Post` do agendador com atraso 0, nunca dentro da chamada) com o `aoEntrar` (de fábrica 200 com uma pessoa), o `estado` (de fábrica o `Inside()` abaixo) e o `aoMandar` (de fábrica 204); com `segurar`, guarda o callback para o teste responder depois (`Answer(i, status, body)`).
  - `Inside(muda)`: o corpo do `GET /api/v1/localizacao` com `ligada`, `dentro` e `manda` `true`, `pausada` `false`, o expediente de segunda a sexta das 08:00 às 18:00 e o `muda` dado (de fábrica, `kStart + 10 h`).
  - `LocationRig`: os falsos, a ligação (`Link()`: a chave inventada e a `ACME`), a conta (`2001`, `Bruno Lima`), o acesso completo, o registro do `gps`, da `watch`, do `removed` e do `log`, e o motor. `Start()` chama o `Start` e anda 0; se o GPS ligou, entrega uma posição do `next` um segundo depois. `Minutes(n)`: n vezes, anda 59 s, entrega a posição do `next` (com o GPS ligado) e anda 1 s (a volta). `Walking()` dá cada posição 100 m ao norte da anterior, com idade 0; `Still()`, sempre o mesmo ponto. `Positions()` lê de volta os corpos dos `"posicao"`. `HasLog(linha)`: a linha está no diagnóstico.

  Os dois primeiros testes, por inteiro (o vocabulário dos outros):

```cpp
TEST_CASE("engine: consults on start") {
    LocationRig r;
    r.Link();
    r.engine.ConsultNow();   // antes do Start: nada
    r.time.Advance(0);
    CHECK(r.server.calls.empty());
    r.Start();
    CHECK(r.server.First(2) == std::vector<std::string>{"entrar:2001", "localizacao"});
    CHECK(r.engine.View().on);
    CHECK(r.engine.View().sends);
    CHECK_FALSE(r.engine.View().paused);
    CHECK(r.engine.View().hours == "de segunda a sexta, das 8:00 \xc3\xa0s 18:00");
}

TEST_CASE("engine: locates during the shift") {
    LocationRig r;
    r.Link();
    r.next = r.Walking();
    r.Start();
    CHECK(r.gps == std::vector<bool>{true});
    CHECK(r.Positions().size() == 1);   // a primeira vai logo
    r.Minutes(5);
    CHECK(r.Positions().size() == 6);   // andando 100 m por minuto, todas vao
    CHECK(r.engine.View().locating);
    CHECK(r.HasLog("localizacao: ligada no expediente"));
}
```

  Os outros, cada um com o nome e o que ele confere:
  - `"engine: still sends every two minutes"`: parado, em 6 min vão 4 posições (0, 2, 4 e 6 min); um `ConsultNow` faz uma consulta a mais e nenhuma posição a mais.
  - `"engine: slow answers keep the two minute rhythm"`: com o `aoMandar` respondido 5 s depois, parado, as posições vão aos 0, 2 e 4 min.
  - `"engine: no mark, no location"`: com o `manda` `false`, o GPS nunca liga, e a linha `localizacao: parada (sem a marca)`.
  - `"engine: a pause turns the gps off at once"`: o 409 `pausada` no envio desliga o GPS na hora (`gps` termina em `false`), o `View().paused` fica `true`, nenhum envio a mais em 30 min, e a linha `localizacao: parada (pausada)`.
  - `"engine: resumes on the next consult"`: depois da pausa, a consulta da hora seguinte responde sem a pausa: o GPS liga e as posições voltam.
  - `"engine: stops at the change without an answer"`: o `muda` em `kStart + 10 min 30 s`, e sem rede depois do `Start`; aos 10 min 30 s o GPS desliga e o `View().locating` fica `false`; em 60 min, nenhuma posição mais; a linha `localizacao: parada (fora do expediente)`.
  - `"engine: stops at the change even asleep"`: o mesmo `muda`; aos 5 min, `Sleep` de 1 h; no primeiro `Advance` depois, nada vai e o GPS desliga.
  - `"engine: a position that arrives after the change does not go"`: aos 10 min, `Sleep` até depois do `muda`; a posição entregue então não vai.
  - `"engine: an out of shift refusal stops"`: o 409 `foraDoExpediente` desliga o GPS; a consulta diz `dentro` `false`, e em 30 min nada liga.
  - `"engine: offline it keeps only the newest"`: sem resposta aos envios, 5 posições em 4 min tentam ir uma a uma (cada nova no lugar da de antes); com a rede de volta e sem posição nova, a guardada vai uma vez só, com a idade dela mais o minuto que esperou; em mais 5 min, nada.
  - `"engine: a position too old does not go"`: a posição que, somada a espera, passaria de 600.000 ms sai sem ir.
  - `"engine: only finite numbers"`: a posição com `NaN` ou infinito na latitude, na longitude ou na precisão não vai.
  - `"engine: a position from before the cycle does not go"`: com a idade maior que o tempo desde o começo do ciclo, não vai.
  - `"engine: a clock that went back does not stop the positions"`: o `SetNow` uma hora para trás no meio do ciclo, e as posições seguintes vão.
  - `"engine: a position taken during the pause does not go after resuming"`.
  - `"engine: an out of shift refusal before the change consults in one minute"`: a consulta seguinte vem em 60 s, e não numa hora.
  - `"engine: a change passed asleep consults in one minute"`.
  - `"engine: a change already past consults soon"`: a resposta com o `muda` antes da hora do iPhone traz a consulta em 60 s.
  - `"engine: a consult without an answer tries again"`: sem resposta, uma consulta a cada 60 s até responder; o último estado respondido vale até o `muda`.
  - `"engine: stopping drops the unsent position"`: com uma posição guardada, o `Stop` desliga o GPS na hora, e a resposta de um envio a caminho, respondida depois, não liga nada nem manda a guardada (Review Focus 1).
  - `"engine: the age counts from the arrival"`: a posição que chegou com 3 s de idade e esperou 2 min vai com 123 s.
  - `"engine: late timers do nothing after a stop"`: com o `lateCancel`, as voltas e as consultas marcadas antes do `Stop` rodam depois dele e não mandam nem ligam nada.
  - `"engine: late answers after a stop do nothing"`: com o `segurar`, a consulta respondida depois do `Stop` não liga o GPS nem muda a `View` (Review Focus 1).
  - Em `test_chat.cpp`, `TEST_CASE("ChatPersonName is the trimmed name or the ramal, up to 80 code points")`: `"  Bruno Lima "` com o ramal `2001` dá `"Bruno Lima"`; `""` e `"   "` dão `"2001"`; um nome de 81 pontos de código (com acentos) dá os 80 primeiros.

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake -S tests/desktop -B build-desktop-tests && cmake --build build-desktop-tests -j2`
  Expected: o build falha (o `LocationEngine` não existe)

- [ ] **Step 3: Implement** o `kChatServer`, o `ChatPersonName` e o `LocationEngine` em `Localizacao.cpp`, com as regras acima. Cada tarefa marcada e cada pedido levam uma geração: a tarefa ou a resposta de uma geração que não vale mais sai sem fazer nada (o agendador do `DesktopApp` não tira a tarefa que já saiu dele).

- [ ] **Step 4: Run them to see them pass**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="engine:*,location:*,*ChatPersonName*"`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add starsonic/desktop/Chat.h starsonic/desktop/Chat.cpp starsonic/desktop/Localizacao.h starsonic/desktop/Localizacao.cpp tests/desktop/location_rig.h tests/desktop/test_localizacao.cpp tests/desktop/test_chat.cpp
git commit -m "feat(iphone): o motor da localização no núcleo (as consultas, o expediente e as posições)"
```

---

### Task 5: A pessoa e a ligação na localização (a entrada, a troca de pessoa e o 401)

**Files:**
- Modify: `starsonic/desktop/Localizacao.cpp`
- Test: `tests/desktop/test_localizacao.cpp`

**Interfaces:**
- Consumes (Task 4): o `LocationEngine`, o `LocationRig`.
- Produces: o comportamento abaixo, sem mudar a interface do motor.

**As regras** (as do `ChatLinker` e do `LocationController` do Android):
- O motor lembra com quem entrou (o ramal e o nome) só na memória. A conta de outro ramal, no começo de uma consulta, tira as marcas e o estado da pessoa de antes **antes** de entrar (`View().sends` e `paused` `false`), e o GPS fica desligado até a entrada da nova dar certo.
- A entrada que dá certo como outro ramal é uma pessoa nova: o estado, o último envio e a posição guardada saem, e o motor consulta antes de mandar.
- O 409 `pessoa` no envio entra de novo (também com a mesma conta), e o envio vai na volta seguinte; o último envio sai (a próxima posição vai logo).
- O 401 `chave` na entrada, na consulta ou no envio chama o `removed()` uma vez, para tudo e deixa a linha `localizacao: parada (iPhone tirado do chat)`. Só a resposta com a chave de agora conta.
- Sem a ligação: para tudo, com `localizacao: parada (fora do chat)`. Sem a conta: com `localizacao: parada (sem conta)`.
- A troca da chave (o `link()` com outra chave): os pedidos com a chave de antes deixam de valer.

- [ ] **Step 1: Write the failing tests**
  - `"engine: an account change enters again"`: localizando como o 2001, a conta passa a 2003; na volta seguinte, os pedidos são `"entrar:2003"`, `"localizacao"` e `"posicao"`, nessa ordem.
  - `"engine: a new person without the mark does not send"`: a consulta depois de entrar como o 2003 responde `manda` `false`: nenhum envio, GPS desligado.
  - `"engine: no network on entering keeps the position"`: a entrada sem resposta guarda a posição, e ela vai na volta em que a entrada der certo.
  - `"engine: an account that leaves stops everything"`: com a `account()` vazia, a consulta seguinte para tudo, a `View` fica só com as faltas do acesso, e a linha `localizacao: parada (sem conta)`.
  - `"engine: removed on entering, consulting or sending"`: o 401 `{"erro":"chave"}` em cada um dos três chama o `removed()` uma vez, desliga o GPS e deixa a linha `localizacao: parada (iPhone tirado do chat)`; o 401 sem o `chave` não chama.
  - `"engine: the person enters again on 409 pessoa"`: o envio com 409 `pessoa` faz a entrada de novo; a posição vai na volta seguinte, logo, sem esperar os 2 min.
  - `"engine: an edit that does not enter turns the gps off"`: com a conta de outro ramal e a entrada sem resposta, o GPS desliga e fica desligado até a entrada dar certo.
  - `"engine: an edit to another ramal shows nothing of the previous person"`: logo no começo da consulta, antes da resposta da entrada, `View().sends` e `paused` são `false` (Review Focus 3).
  - `"engine: an edit in the middle of a send shows nothing of the previous person"`: com o envio a caminho (`segurar`), a troca de conta; a resposta dele, depois, não volta as marcas de antes.
  - `"engine: not linked stops"`: com o `link()` vazio, nenhum pedido, GPS desligado, a linha `localizacao: parada (fora do chat)`; um `ConsultNow` depois de ligar de novo recomeça.
  - `"engine: a late answer for the previous person is ignored"`: com o `segurar`, a consulta do 2001 respondida depois da troca para o 2003 não muda a `View` nem liga o GPS (Review Focus 3).
  - `"engine: a key change drops the old answers"`: com a consulta da chave de antes a caminho, o `link()` passa a outra chave; a resposta de antes não vale, e a consulta seguinte vai com a chave nova (Review Focus 5).

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="engine:*"`
  Expected: FAIL nos casos novos

- [ ] **Step 3: Implement** as regras acima no `LocationEngine`.

- [ ] **Step 4: Run them to see them pass**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="engine:*,location:*"`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add starsonic/desktop/Localizacao.cpp tests/desktop/test_localizacao.cpp
git commit -m "feat(iphone): a pessoa e a ligação na localização do núcleo (a entrada, a troca e o 401)"
```

---

### Task 6: O iPhone na localização (as permissões, a frente, o acordar, a vigia e o diagnóstico)

**Files:**
- Modify: `starsonic/desktop/Localizacao.cpp`
- Test: `tests/desktop/test_localizacao.cpp`

**Interfaces:**
- Consumes (Tasks 4 e 5): o `LocationEngine`, o `LocationRig`.
- Produces: o comportamento abaixo.

**As regras do iPhone** (spec, 4.5):
- **Sem acesso completo** (sem a `precise`, sem a `always` ou com os serviços desligados), o GPS fica desligado e o motor não marca voltas: o iPhone não deixa o app acordado. Ele manda o `semLocalizacao` só no `Start`, no `Foreground` e no `Wake`, com o `Locates` e no máximo uma vez a cada 120.000 ms, e não a cada 2 min. A linha é `localizacao: parada (sem permissao)` (sem a `precise` ou a `always`) ou `localizacao: parada (localizacao desligada no iPhone)`.
- **O `SetAccess`** guarda as faltas na `View` (`missingPrecise`, `missingAlways`, `servicesOff`). A falta que aparece no meio do ciclo desliga o GPS na hora; o acesso que volta, com o `Locates`, liga o GPS, e a primeira posição vai logo.
- **O `Foreground` e o `Wake`** consultam se a última consulta começou há 60.000 ms ou mais (ou nenhuma).
- **A vigia** (`watch`) fica ligada com a ligação, a conta e a última resposta com `on` e `sends`, também fora do expediente e com a pausa (é ela que acorda o app no começo do expediente e depois do Retomar). Desliga sem uma delas, e no `Stop`.
- **O diagnóstico:** as linhas da seção Global Constraints; a `localizacao: posicao mandada` na primeira depois de o GPS ligar e, depois, no máximo a cada 600.000 ms. Nunca a posição nem a chave.

- [ ] **Step 1: Write the failing tests**
  - `"engine: without permission it sends no location only on events"`: com a `precise` `false`, o `Start` manda um `"semLocalizacao"` e o GPS não liga; em 10 min, nenhum a mais; o `Foreground` 1 min depois do último não manda, o de 3 min depois manda um; o `Wake` 3 min depois desse manda outro. `View().missingPrecise` `true`.
  - `"engine: a permission that goes away turns the gps off at once"`: localizando, o `SetAccess` sem a `always` desliga o GPS na hora, com a linha `localizacao: parada (sem permissao)`.
  - `"engine: a permission that comes back turns the gps on"`: o acesso completo de volta liga o GPS, e a primeira posição vai logo.
  - `"engine: location services off"`: com o `servicesOn` `false`, a linha `localizacao: parada (localizacao desligada no iPhone)` e o `View().servicesOff` `true`.
  - `"engine: foreground consults at most once a minute"`: dois `Foreground` em 30 s fazem uma consulta só; outro, 60 s depois da primeira, faz outra.
  - `"engine: wake consults"`: o `Wake` com a última consulta de 2 min antes faz uma consulta.
  - `"engine: the watch follows the marks"`: a vigia liga com a resposta `on` e `sends`, também com `dentro` `false` e com a pausa; desliga com o `manda` `false`, com a localização desligada na empresa, sem a ligação e no `Stop`; o `watch` só é chamado quando muda.
  - `"engine: the diagnostics never carry the position or the key"`: depois de um dia de posições, nenhuma linha tem os dígitos da latitude, da longitude ou da precisão entregues, nem a chave.
  - `"engine: the diagnostics say why it stopped"`: cada motivo da lista aparece uma vez quando muda, e a mesma situação duas vezes seguidas sai uma vez.
  - `"engine: the sent position line at most every ten minutes"`: andando 30 min, a linha `localizacao: posicao mandada` aparece aos 0, 10, 20 e 30 min; depois de o GPS desligar e ligar de novo, a primeira posição deixa a linha de novo.
  - `"engine: stop clears the view except what is missing"`: depois do `Stop`, a `View` tem só as faltas do último `SetAccess`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="engine:*"`
  Expected: FAIL nos casos novos

- [ ] **Step 3: Implement** as regras acima no `LocationEngine`.

- [ ] **Step 4: Run them to see them pass**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="engine:*,location:*"`
  Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add starsonic/desktop/Localizacao.cpp tests/desktop/test_localizacao.cpp
git commit -m "feat(iphone): o iPhone na localização do núcleo (as permissões, a frente, o acordar e a vigia)"
```

---

### Task 7: A localização no DesktopApp (o estado, os comandos e os ganchos)

**Files:**
- Modify: `starsonic/desktop/DesktopApp.h`, `starsonic/desktop/DesktopApp.cpp` (o motor no modo iPhone, os ganchos, as entradas do hospedeiro)
- Modify: `starsonic/desktop/Protocol.h`, `starsonic/desktop/Protocol.cpp` (o `localizacao` do estado; os comandos `locationExplained` e `locationSettings`)
- Modify: `starsonic/desktop/Stores.h`, `starsonic/desktop/Stores.cpp` (o `localizacaoExplicada` no `config.json`)
- Modify: `tests/desktop/desktop_fixture.h` (os ganchos novos; os pedidos ao servidor guardados com o callback)
- Test: `tests/desktop/test_iphone_mode.cpp`
- Modify: `docs/ponte-windows.md`

**Interfaces:**
- Consumes (Tasks 1 a 6): o `LocationEngine` e o `LocationDeps`; o `ChatStore`; a limpeza da lista da Task 2; o `kChatServer` e o `ChatPersonName`.
- Produces:
  - Os ganchos, chamados na thread de comandos e que nunca esperam: `chatRequest` (`std::function<void(const ChatHttpRequest&, std::function<void(const ChatHttpResponse&)>)>`; a resposta pode vir de qualquer thread, uma vez, e o `DesktopApp` a põe na fila de comandos), `locationGps(bool on)`, `locationWatch(bool on)`, `locationAsk()` (o hospedeiro pede a permissão em dois passos, "durante o uso" e depois "Sempre") e `openAppSettings()` (os Ajustes do app no iPhone).
  - As entradas do hospedeiro, que só põem o trabalho na fila: `void SetLocationAccess(const LocationAccess&)`, `void LocationFixArrived(const LocationFix&)` e `void LocationWake()`. O `SetWindowInFront(true)` do iPhone também é o `Foreground` do motor.
  - Os comandos do iPhone `{"v":1,"cmd":"locationExplained"}` (o "Continuar" da explicação: grava o ramal da conta de agora no `localizacaoExplicada` do `config.json` e chama o `locationAsk`) e `{"v":1,"cmd":"locationSettings"}` (o "Abrir Ajustes": chama o `openAppSettings`).
  - No estado do iPhone, o `localizacao`: `{"ligada":false,"manda":false,"pausada":false,"expediente":"","localizando":false,"faltaPrecisa":false,"faltaSempre":false,"desligadaNoIphone":false,"explicada":false}`, da `View` do motor (`ligada` ← `on`, `manda` ← `sends`, `pausada` ← `paused`, `expediente` ← `hours`, `localizando` ← `locating`, `faltaPrecisa` ← `missingPrecise`, `faltaSempre` ← `missingAlways`, `desligadaNoIphone` ← `servicesOff`); o `explicada` é `true` quando o `localizacaoExplicada` é o ramal da conta de agora.
  - **Quando o `DesktopApp` chama o motor:** o `Start` na abertura do iPhone e no Entrar que registra depois do Sair; o `Stop` no Sair (`removeAccount`); o `ConsultNow` no `chatLink`, no `chatUnlink` e no Editar que troca o ramal; o `removed()` do motor faz o que o `chatUnlink` faz (apaga a chave e a lista) e manda o estado.

- [ ] **Step 1: Write the failing tests** (o `Harness` guarda cada `chatRequest` com o callback, em `chatCalls`, e os outros ganchos no `host`: `locationGps on|off`, `locationWatch on|off`, `locationAsk` e `openAppSettings`)
  - `TEST_CASE("the iPhone state carries localizacao")`: o valor de fábrica acima; no Windows, o estado não tem `localizacao`.
  - `TEST_CASE("the core enters, consults and turns the gps on through the host")`: ligado ao chat e com a conta 2001 (`Bruno Lima`), a abertura faz o `POST https://chat.starcloud-starsonic.com.br:8443/api/v1/pessoas/eu` com a chave e o corpo `{"ramal":"2001","nome":"Bruno Lima"}`; respondido 200, o `GET .../api/v1/localizacao`; respondido com o expediente de dentro, o `host` ganha `locationGps on` e `locationWatch on`, e o estado tem `ligada`, `manda` e `localizando` `true` e o `expediente` em texto; o `LocationFixArrived` faz o `PUT .../api/v1/localizacao/posicao`.
  - `TEST_CASE("the window in front and the wake reach the engine")`: o `SetWindowInFront(true)` e o `LocationWake()`, com a última consulta de 2 min antes, fazem um `GET` cada.
  - `TEST_CASE("locationExplained marks the ramal and asks the host")`: o comando grava `"localizacaoExplicada":"2001"` no `config.json`, põe `locationAsk` no `host` e deixa o `explicada` `true`; o Entrar como o 2003 deixa `false`; de volta ao 2001, `true`.
  - `TEST_CASE("locationSettings opens the app settings")`.
  - `TEST_CASE("the location 401 forgets the link and the list")`: o `GET` respondido 401 `{"erro":"chave"}` deixa o `chat.ligado` `false`, o `chat.json` sem a chave, a `contatosEmpresa` vazia e `locationGps off` e `locationWatch off` no `host`.
  - `TEST_CASE("chatUnlink and Sair stop the location")`: os dois desligam o GPS e a vigia, nenhum pedido sai depois, e as respostas que chegam depois não mudam nada.
  - `TEST_CASE("the location commands are refused on Windows")`: `comando recusado no modo Windows: locationExplained` e `... locationSettings`.
  - `TEST_CASE("the app diagnostics never carry the key or the position")`.

- [ ] **Step 2: Run them to see them fail**

  Run: `cmake --build build-desktop-tests -j2 && build-desktop-tests/desktop_tests -tc="*location*,*localizacao*,*gps*"`
  Expected: FAIL

- [ ] **Step 3: Implement** no `DesktopApp`: o motor só no modo iPhone, com o `scheduler_` por um adaptador que põe cada tarefa na fila de comandos (o padrão do `ScheduleCompanyTimer`), o `chatRequest` com a resposta posta na fila, o `link()` da `ChatStore`, o `account()` da conta em uso com o `ChatPersonName`, o `changed()` publicando o estado; os comandos, o `localizacaoExplicada` e o `localizacao` do estado.

- [ ] **Step 4: Run the whole core suite**

  Run: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure && python3 build/check_source_text.py`
  Expected: PASS, e `ok: literais em ASCII`

- [ ] **Step 5: Document** em `docs/ponte-windows.md`, numa seção nova "A localização no iPhone": o `localizacao` do estado (cada campo), os dois comandos, as entradas do hospedeiro e os ganchos (o `chatRequest` com o endereço, a chave, o corpo e o status 0 sem resposta em 30 s; o `locationGps`; o `locationWatch`; o `locationAsk`; o `openAppSettings`), as regras do iPhone (a seção 4.5 da spec, como o motor faz) e as linhas do diagnóstico. A tabela "O estado no iPhone" ganha o `chat`, o `empresa.versao` e o `localizacao`.

- [ ] **Step 6: Commit**

```bash
git add starsonic/desktop/DesktopApp.h starsonic/desktop/DesktopApp.cpp starsonic/desktop/Protocol.h starsonic/desktop/Protocol.cpp starsonic/desktop/Stores.h starsonic/desktop/Stores.cpp tests/desktop/desktop_fixture.h tests/desktop/test_iphone_mode.cpp docs/ponte-windows.md
git commit -m "feat(iphone): a localização no núcleo do iPhone (o estado, os comandos e os ganchos)"
```

---

## No fim

- [ ] O núcleo inteiro: `cmake --build build-desktop-tests -j2 && ctest --test-dir build-desktop-tests --output-on-failure` passa, e o `python3 build/check_source_text.py` diz `ok: literais em ASCII`.
- [ ] O GitHub: o `build` (os testes do núcleo no Linux e o app do Windows, que compila o `Localizacao.cpp` no MSVC) passa no último commit.
