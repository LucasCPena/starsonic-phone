# O aviso da lista e a procura da versão nova — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a lista da empresa chega ao celular em segundos quando muda no servidor (um aviso no canal do chat), e o app
procura versão nova ao abrir, se a última procura foi há 15 minutos ou mais.

**Architecture:** o leitor das planilhas do servidor (`internal/agenda`) passa a avisar, pelo hub do WebSocket, os
celulares da empresa quando a versão guardada muda (e no "Tirar a lista"). No Android, o `ChatSessao` entrega o aviso
(e a abertura do canal) à `AgendaDaEmpresa`, que confere com o pedido de hoje. O atualizador troca a regra das 24 h da
abertura por 15 minutos e guarda a versão do "Agora não" por 24 h.

**Tech Stack:** Go (chat-servidor, SQLite, coder/websocket), Kotlin (Android, JUnit na JVM, Compose e UiAutomator no
emulador), Python 3 só com a biblioteca padrão (o chat de teste).

**Spec:** `docs/superpowers/specs/2026-12-07-starsonic-phone-aviso-da-lista-design.md`

## Global Constraints

- O evento, exatamente: `{"tipo": "listaDeContatos", "versao": "<versão>"}`; a `versao` é a da lista guardada agora
  (32 caracteres hexadecimais), ou `""` quando a empresa ficou sem lista.
- O aviso sai quando uma leitura boa grava uma versão diferente da guardada, e quando o "Tirar a lista" tira uma lista
  que existia (versão não vazia). Não sai na mesma versão, no erro de leitura, nem no Salvar de um link novo.
- O aviso vai só para os celulares ativos daquela empresa (`tipo = 'celular'`, `saiu_em IS NULL`); nunca para um PC,
  nunca para outra empresa.
- O registro do servidor sobre o aviso leva só a empresa e para quantos celulares ele foi; nunca a versão, o link, um
  nome ou um número. O diagnóstico do celular também nunca leva um nome, um número ou o link.
- No celular: o aviso com a versão que a lista do celular já tem não faz pedido; outro valor confere na hora. A abertura
  (e cada volta) do canal do chat confere também. As conferências de hoje ficam: ao subir o serviço, ao voltar ao app
  depois de 15 minutos e de hora em hora.
- A versão nova: ao abrir o app, procura se a última procura foi há **15 minutos** ou mais (hoje, 24 h). O "Agora não"
  deixa **aquela versão** de lado por **24 horas**; uma versão mais nova aparece na abertura seguinte. A procura de fundo
  (o UpdateWorker, 24 h) não muda.
- As versões: o servidor sai como `0.5.0-rc.2` e o Android como `0.2.3-rc.2`; o app do Windows não muda.
- Um app de hoje (Windows, ou um celular 0.2.3-rc.1) ignora o evento novo; nada no Windows muda.
- As regras do repositório (público): nenhuma senha, nenhum link real de planilha, nenhum nome real (só os inventados:
  Bruno Lima, Gabriel Nunes, Diego Rocha, Helena Costa, Carla Dias, Igor Mendes, Ana Souza, Ana Prado); linhas de até 120
  colunas; comentários e documentos em português; os testes nunca falam com o servidor do chat de produção nem com o
  GitHub de verdade.
- Os comandos: o Go precisa de `NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1`; a suíte inteira do Go
  roda dentro da trava `work/trava-suites` (veja a Task 1); o Android roda pelo
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh <tarefa> [--tests ...]`, que pega a trava sozinho.
- Os commits terminam com as duas linhas:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` e
  `Claude-Session: https://claude.ai/code/session_014A5kJDot8KVFeE91pBUqgW`.

## Review Focus

1. Um celular com o canal fechado quando a lista mudou (sem rede, o 4002 da fila cheia, o servidor reiniciado) recebe a
   lista nova quando o canal volta, sem esperar a hora — Task 2, `canalAbriu_confereALista`.
2. O "Tirar a lista" com uma leitura do link velho em andamento: a leitura que chega depois não devolve a lista nem
   avisa com a versão velha — Task 1, `TestLeitor_TiradaNoMeioDaLeituraNaoAvisaAVersaoVelha`.
3. O relógio do celular que volta depois do "Agora não": a mesma versão não fica presa por mais de 24 h (uma marca "no
   futuro" não segura o aviso) — Task 3, `agoraNaoNoFuturoNaoSegura`.
4. Uma versão mais nova publicada dentro das 24 h do "Agora não" aparece na abertura seguinte — Task 3,
   `versaoMaisNovaDepoisDoAgoraNaoApareceNaAbertura`.
5. O mesmo aviso duas vezes (o "Atualizar agora" repetido, ou o aviso que chega depois da conferência da abertura do
   canal) não faz um segundo download: a versão igual não pede nada — Task 2, `avisoComAMesmaVersaoNaoPede`.

---

### Task 1: O servidor avisa os celulares quando a lista muda

**Files:**
- Modify: `chat-servidor/internal/banco/listas.go` (GuardarLeituraDaLista, TirarListaDaEmpresa)
- Modify: `chat-servidor/internal/banco/computadores.go` (CelularesDaEmpresa, nova)
- Modify: `chat-servidor/internal/agenda/leitor.go` (Config.Avisos, EventoDaLista, ListaTirada, o aviso depois de gravar)
- Modify: `chat-servidor/internal/admin/planilha.go` (tirarListaDe)
- Modify: `chat-servidor/internal/servidor/servidor.go` (`Avisos: hub` no NovoLeitor)
- Modify: `docs/chat-protocolo.md` (seção 7: o evento na lista; seção 14: o aviso), `docs/chat-servidor.md` (seção 15)
- Test: `chat-servidor/internal/banco/listas_test.go`, `chat-servidor/internal/agenda/leitor_test.go`,
  `chat-servidor/internal/admin/planilha_test.go`

**Interfaces:**
- Produces:
  - `func (b *Banco) GuardarLeituraDaLista(ctx context.Context, empresaID int64, link, contatos, versao string,
    quantos int, lidaEm int64) (gravou, mudou bool, err error)` — `mudou`: gravou, e a versão guardada antes era outra
    (na mesma transação).
  - `func (b *Banco) TirarListaDaEmpresa(ctx context.Context, empresaID int64) (tinha bool, err error)` — `tinha`: havia
    uma lista com a versão não vazia. A empresa que não existe continua dando `ErrNaoEncontrado`.
  - `func (b *Banco) CelularesDaEmpresa(ctx context.Context, empresaID int64) ([]int64, error)` — os celulares ativos da
    empresa, em ordem de id; vazia (não nil) sem nenhum.
  - `type Avisos interface { ParaComputadores(ids []int64, ev any) }` em `agenda`, e `Config.Avisos Avisos` (nil: sem
    avisos). O `*eventos.Hub` já cumpre: não mude a assinatura do `ParaComputadores` (o `reunioes` depende dela).
  - `type EventoDaLista struct { Tipo string \`json:"tipo"\`; Versao string \`json:"versao"\` }`, com Tipo
    `"listaDeContatos"`.
  - `func (l *Leitor) ListaTirada(ctx context.Context, empresaID int64)` — o aviso com a versão `""`.
- Consumes: o `apitest.Ambiente` (o `Hub`, o `Conectar`, o `LerEvento`, o `SemEvento`) e o jeito de ligar um celular dos
  testes da administração (`POST /api/v1/computadores` com `"tipo": "celular"`, como o `motoristaNoCelular`).

- [ ] **Step 1: Os testes do banco** (em `listas_test.go`), que falham:
  - `TestGuardarLeituraDaLista_DizSeAVersaoMudou`: a primeira leitura boa dá `(true, true)`; a mesma versão de novo,
    `(true, false)`; outra versão, `(true, true)`; com o link trocado no meio, `(false, false)`.
  - `TestTirarListaDaEmpresa_DizSeTinhaLista`: com lista lida, `tinha == true`; só com o link (versão `""`), `false`; sem
    nada, `false`; empresa inexistente, `ErrNaoEncontrado`.
  - `TestCelularesDaEmpresa`: dois celulares e um PC da empresa A, um celular tirado (`saiu_em`) de A e um celular da
    empresa B: `CelularesDaEmpresa(A) == [cel1, cel2]`; uma empresa sem celular dá `[]int64{}`.
- [ ] **Step 2: Rodar e ver falhar:**
  `cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test -race ./internal/banco/ -run 'Lista|Celulares'`
  Expected: erro de compilação (o número de retornos) ou FAIL.
- [ ] **Step 3: Implementar as três funções do banco** e ajustar os chamadores (o leitor e a administração) para
  compilar, sem o aviso ainda.
- [ ] **Step 4: Os testes do leitor** (em `leitor_test.go`, com um `Avisos` falso que guarda cada `(ids, ev)`; o
  `novoAmbiente` ganha o falso no `Config`), que falham:
  - `TestLeitor_AvisaOsCelularesQuandoAVersaoMuda`: empresa com dois celulares e um PC, e uma segunda empresa com um
    celular; a primeira leitura faz **uma** chamada com os ids dos dois celulares da empresa (nem o PC, nem o da outra) e
    `EventoDaLista{Tipo: "listaDeContatos", Versao: <a versão guardada>}`; `json.Marshal` dele é exatamente
    `{"tipo":"listaDeContatos","versao":"<versão>"}`.
  - `TestLeitor_NaoAvisaComAMesmaVersao`: a segunda leitura do mesmo CSV não chama o Avisos.
  - `TestLeitor_AvisaQuandoAPlanilhaMuda`: o CSV com um contato a mais faz uma segunda chamada, com a versão nova.
  - `TestLeitor_NaoAvisaNoErro`: a planilha que responde 500 (ou fora do ar) não chama o Avisos.
  - `TestLeitor_SemCelularesNaoChamaOHub`: a empresa sem celular não chama o Avisos.
  - `TestLeitor_ListaTiradaAvisaComVersaoVazia`: `ListaTirada` faz uma chamada com os celulares e `Versao: ""`.
  - `TestLeitor_TiradaNoMeioDaLeituraNaoAvisaAVersaoVelha`: com a leitura segurada (o jeito dos testes de corrida do
    leitor), `TirarListaDaEmpresa` + `ListaTirada`; soltar a leitura: só a chamada da tirada (versão `""`), nenhuma com a
    versão do link velho, e a lista continua tirada.
  - `TestLeitor_SemAvisosNaoQuebra`: o `Config` sem `Avisos` lê normalmente.
- [ ] **Step 5: Rodar e ver falhar:** `go test -race ./internal/agenda/ -run TestLeitor_` (com o NO_PROXY). Expected:
  FAIL (nenhuma chamada).
- [ ] **Step 6: Implementar o aviso no leitor.** Depois de `GuardarLeituraDaLista` dar `gravou && mudou`, e no
  `ListaTirada`: com `context.WithoutCancel`, ler `CelularesDaEmpresa`; sem nenhum, nada; senão
  `Avisos.ParaComputadores(ids, EventoDaLista{...})` e `slog.Info("lista da empresa: aviso aos celulares", "empresa",
  empresaID, "celulares", len(ids))`. Um erro do banco vai ao log com a empresa e o erro, e não avisa.
- [ ] **Step 7: Rodar e ver passar** os testes do Step 4 e o resto do pacote `agenda`.
- [ ] **Step 8: Os testes da administração** (em `planilha_test.go`; o `painelDaLista` passa `Avisos: a.Hub` ao leitor),
  que falham:
  - `TestPlanilha_SalvarAvisaOCelularConectado`: um celular da empresa conectado (`a.Conectar`), e um PC da mesma
    empresa conectado; o Salvar do link faz o celular receber `{"tipo":"listaDeContatos","versao":<a versão da
    página/banco>}` e o PC nada (`apitest.SemEvento`, 500 ms).
  - `TestPlanilha_TirarAvisaComVersaoVazia`: com a lista lida e o celular conectado, o "Tirar a lista" faz chegar o
    evento com `"versao": ""`.
  - `TestPlanilha_TirarSemListaNaoAvisa`: o "Tirar a lista" de uma empresa só com o link (sem leitura boa) não manda
    nada.
- [ ] **Step 9: Implementar** o `tirarListaDe` (com `tinha` e o leitor não nil, `p.agenda.ListaTirada`) e o
  `Avisos: hub` no `servidor.go`. Rodar e ver passar.
- [ ] **Step 10: Os documentos:** na seção 7 do protocolo, a linha
  `{"tipo": "listaDeContatos", "versao": "<versão>"}  // aos celulares da empresa, quando a lista muda` e a regra (só os
  celulares; os apps que não conhecem o tipo o ignoram); na seção 14, quando o aviso sai e que o celular confere com o
  pedido de sempre; na seção 15 do guia do servidor, que os celulares 0.2.3-rc.2 recebem a lista em segundos.
- [ ] **Step 11: A suíte inteira do servidor:**
  `until mkdir /home/claude/starsonic-reunioes/work/trava-suites 2>/dev/null; do sleep 5; done; (cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test -race ./...); rmdir /home/claude/starsonic-reunioes/work/trava-suites`
  Expected: todos os pacotes `ok`. Leia a saída inteira (não só o fim).
- [ ] **Step 12: Commit** (`feat(chat): o aviso da lista aos celulares da empresa`).

### Task 2: O celular confere a lista com o aviso e com a volta do canal

**Files:**
- Modify: `android/app/src/main/java/br/com/starsonic/phone/chat/Eventos.kt` (Evento.ListaDeContatos)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/chat/ChatSessao.kt` (o parâmetro listaDaEmpresa)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/agenda/AgendaDaEmpresa.kt` (avisoDoServidor; o KDoc de
  "Quando confere")
- Modify: `android/app/src/main/java/br/com/starsonic/phone/App.kt` (a ligação entre os dois)
- Test: `android/app/src/test/java/br/com/starsonic/phone/chat/EventosTest.kt`,
  `.../chat/ChatSessaoTest.kt`, `.../agenda/AgendaDaEmpresaTest.kt`

**Interfaces:**
- Consumes: o evento da Task 1, `{"tipo":"listaDeContatos","versao":"<versão>"}`.
- Produces:
  - `data class ListaDeContatos(val versao: String) : Evento` (em `Evento`).
  - `ChatSessao(..., listaDaEmpresa: (versao: String?) -> Unit = {})`: chamada na thread do chat com a versão do aviso,
    e com `null` a cada `canalAbriu()` (a primeira abertura e cada volta).
  - `fun AgendaDaEmpresa.avisoDoServidor(versao: String)`: na thread dela; a versão igual à da lista de agora (a
    `lista.value?.versao`, ou `""` sem lista) não pede nada e deixa no diagnóstico `lista da empresa: aviso sem mudança`;
    outra versão confere como o `conferirAgora`.
  - No `App`: `listaDaEmpresa = { v -> if (v == null) agendaDaEmpresa.conferirAgora() else agendaDaEmpresa.avisoDoServidor(v) }`.

- [ ] **Step 1: Os testes, que falham:**
  - `EventosTest.listaDeContatos`: `eventoDe("""{"tipo":"listaDeContatos","versao":"ab12"}""") ==
    Evento.ListaDeContatos("ab12")`; com `"versao": ""`, `ListaDeContatos("")`; sem `versao`, ou com um número nela,
    `null`.
  - `ChatSessaoTest.avisoDaListaChegaAoParametro`: com o canal aberto, o evento entrega `"ab12"` ao `listaDaEmpresa`, uma
    vez; um evento de uma conexão antiga (depois de o canal cair e voltar) não entrega.
  - `ChatSessaoTest.canalAbriu_confereALista`: cada `abriu()` (a primeira e a volta depois de uma queda) chama o
    `listaDaEmpresa(null)` uma vez.
  - `AgendaDaEmpresaTest.avisoComAMesmaVersaoNaoPede`: com a lista `v1` no celular, `avisoDoServidor("v1")` não faz
    pedido ao `FakeApi`; com `""` e sem lista, também não.
  - `AgendaDaEmpresaTest.avisoComOutraVersaoConfere`: com `v1`, `avisoDoServidor("v2")` faz **um** pedido, com a versão
    `v1`, e a resposta com `v2` troca a lista.
  - `AgendaDaEmpresaTest.avisoComVersaoVaziaTiraALista`: com `v1`, `avisoDoServidor("")` pede, e a resposta sem lista
    tira a lista da memória e do arquivo.
  - `AgendaDaEmpresaTest.avisoSemLigacaoNaoPede`: sem a ligação ao chat, o aviso não pede e não quebra.
- [ ] **Step 2: Rodar e ver falhar:**
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.EventosTest' --tests 'br.com.starsonic.phone.chat.ChatSessaoTest' --tests 'br.com.starsonic.phone.agenda.AgendaDaEmpresaTest'`
  Expected: falha de compilação ou FAIL.
- [ ] **Step 3: Implementar** o evento, o parâmetro do `ChatSessao` (o `when` do `eventoChegou` ganha o ramo; o
  `canalAbriu` chama com `null`), o `avisoDoServidor` e a ligação no `App`. O KDoc de "Quando confere" da
  `AgendaDaEmpresa` passa a citar o aviso e a abertura do canal.
- [ ] **Step 4: Rodar e ver passar** os testes do Step 1.
- [ ] **Step 5: A suíte da JVM inteira e a compilação dos testes do emulador:**
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest` e
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh compileDebugAndroidTestKotlin`
  Expected: BUILD SUCCESSFUL, nenhuma falha.
- [ ] **Step 6: Commit** (`feat(android): a lista da empresa com o aviso do chat`).

### Task 3: A versão nova procurada ao abrir, a cada 15 minutos

**Files:**
- Modify: `android/app/src/main/java/br/com/starsonic/phone/update/UpdateDecider.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/update/Updater.kt` (UpdateStore, dismiss, checkChannel)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/update/AndroidInstaller.kt` (PreferencesUpdateStore)
- Modify: `docs/teste-manual-android.md` (seção 7: a regra das 24 h da abertura vira a dos 15 minutos)
- Test: `android/app/src/test/java/br/com/starsonic/phone/update/UpdateDeciderTest.kt`, `.../update/UpdaterTest.kt`,
  `.../update/UpdateFakes.kt`

**Interfaces:**
- Produces:
  - `UpdateDecider.OPENING_INTERVAL_MILLIS = 15L * 60 * 1000` (a abertura) e `UpdateDecider.POSTPONE_MILLIS =
    24L * 60 * 60 * 1000` (o "Agora não"); o `CHECK_INTERVAL_MILLIS` (24 h) continua sendo o da procura de fundo.
  - `data class Postponed(val version: String, val atMillis: Long)`.
  - `decide(installed, manifest, lastCheckMillis, nowMillis, inCall, postponed: Postponed? = null)` e
    `evaluate(installed, json, inCall, postponed: Postponed? = null, nowMillis: Long = 0L)`: a versão publicada igual à
    `postponed.version`, com `nowMillis - postponed.atMillis` em `0 until POSTPONE_MILLIS`, dá `NONE` e o diagnóstico
    `a versão <v> ficou para depois`, antes da regra da ligação.
  - `UpdateStore.postponedVersion: String` (`""`: nenhuma) e `UpdateStore.postponedAtMillis: Long`; no
    `PreferencesUpdateStore`, as chaves `adiada-versao` e `adiada-em`.
  - O `dismiss()` de um `Offer` grava, além do `lastCheckMillis`, a versão e a hora do "Agora não".

- [ ] **Step 1: Os testes, que falham:**
  - `UpdateDeciderTest.aberturaConfereDepoisDe15Minutos`: `decide` com a última procura há 14 min não chama o
    `manifest`; com 15 min, chama.
  - `UpdaterTest.agoraNaoSeguraAMesmaVersaoPor24h`: aviso da `0.2.4-rc.1`, "Agora não"; 20 min depois, a abertura pede o
    canal (ainda a `0.2.4-rc.1`) e não mostra aviso; 24 h + 1 min depois do "Agora não", a abertura mostra o aviso de
    novo.
  - `UpdaterTest.versaoMaisNovaDepoisDoAgoraNaoApareceNaAbertura`: "Agora não" na `0.2.4-rc.1`; 20 min depois, o canal
    com a `0.2.4-rc.2` mostra o aviso da `0.2.4-rc.2`.
  - `UpdaterTest.agoraNaoNoFuturoNaoSegura`: o "Agora não" gravado com uma hora à frente do relógio (o relógio voltou):
    a abertura seguinte, com o canal na mesma versão, mostra o aviso.
  - `UpdaterTest.procuraDeFundoRespeitaOAgoraNao`: o `checkNow()` dentro das 24 h do "Agora não", com a mesma versão,
    dá `NONE`.
  - Os testes de hoje que dependem das 24 h da abertura passam a usar 15 min (ajuste só o tempo, não o que provam).
- [ ] **Step 2: Rodar e ver falhar:**
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.update.*'`
  Expected: falha de compilação ou FAIL.
- [ ] **Step 3: Implementar** as constantes, o `Postponed`, os campos do `UpdateStore` (o falso dos testes e o
  `PreferencesUpdateStore`), o `dismiss` e a passagem do `Postponed` no `checkChannel` (as duas procuras). Os KDocs que
  falam da regra das 24 h da abertura passam a dizer 15 minutos.
- [ ] **Step 4: Rodar e ver passar** os testes de `update`.
- [ ] **Step 5: O roteiro:** na seção 7 do `docs/teste-manual-android.md`, a regra da abertura (15 minutos), o "Agora
  não" (a mesma versão volta só 24 h depois; uma mais nova, na abertura seguinte) e a ordem dos passos que dependia das
  24 h.
- [ ] **Step 6: A suíte da JVM inteira e a compilação dos testes do emulador** (os comandos do Step 5 da Task 2).
  Expected: BUILD SUCCESSFUL, nenhuma falha. O `UpdatePromptTest` do emulador só compila aqui; ele roda no GitHub.
- [ ] **Step 7: Commit** (`feat(android): a versão nova procurada ao abrir, a cada 15 minutos`).

### Task 4: A prova de ponta a ponta, o roteiro e a nota da versão

**Files:**
- Modify: `tests/smoke/chat_de_teste.py` (a planilha que continua no ar e o `POST /trocar`)
- Modify: `tests/smoke/test_chat_de_teste.py`
- Modify: `android/app/src/androidTest/java/br/com/starsonic/phone/AgendaFlowTest.kt` (o passo 7)
- Modify: `.github/workflows/android.yml` (o `-e planilha http://10.0.2.2:8092` do AgendaFlowTest e o comentário do
  chat de teste)
- Modify: `docs/teste-manual-android.md` (seção 20)
- Create: `notas/android-v0.2.3-rc.2.txt`

**Interfaces:**
- Consumes: a Task 1 (o evento sai no "Atualizar agora" com a planilha mudada), a Task 2 (o celular confere com ele).
- Produces: com `--planilha-porta <p>`, o servidor da planilha continua no ar depois do script, num processo próprio
  (numa sessão própria, com a entrada e as saídas em `/dev/null`), em `127.0.0.1:<p>`:
  - `GET /contatos.csv`: o `CSV_DE_TESTE` até a troca, e o `CSV_TROCADO` depois;
  - `POST /trocar`: passa a servir o `CSV_TROCADO = CSV_DE_TESTE + "Diego Rocha;2008;\n"` e faz o "Atualizar agora" da
    página da empresa (o `POST <empresa>/planilha/atualizar` com o csrf, pela sessão da administração), e responde `204`;
    uma falha responde `500` sem corpo;
  - qualquer outro caminho ou método: `404`.
  - A sessão da administração passa ao processo pela entrada dele (nunca pelos argumentos, pelo ambiente ou por um
    arquivo), e nada dela, do link ou da senha vai a uma saída ou a um erro.

- [ ] **Step 1: Os testes do script, que falham** (em `test_chat_de_teste.py`, com a administração falsa de hoje):
  - `test_trocar_serve_a_planilha_nova_e_pede_a_leitura`: antes, o `GET /contatos.csv` dá o `CSV_DE_TESTE`; o
    `POST /trocar` responde 204, o GET passa a dar o `CSV_TROCADO`, e a administração falsa recebeu o
    `POST .../planilha/atualizar` com o csrf da página.
  - `test_trocar_com_a_administracao_fora_responde_500`: com a administração falsa respondendo 500, o `/trocar` dá 500,
    e a saída não tem o link nem a sessão.
  - `test_outro_caminho_404`: `GET /trocar`, `POST /contatos.csv` e `GET /outro` dão 404.
- [ ] **Step 2: Rodar e ver falhar:** `python3 -m unittest tests/smoke/test_chat_de_teste.py`. Expected: FAIL.
- [ ] **Step 3: Implementar** no `chat_de_teste.py`; o docstring do topo passa a descrever o passo 5 novo (a planilha
  fica no ar, e o `/trocar`). Rodar e ver passar.
- [ ] **Step 4: O passo 7 do `AgendaFlowTest`:** com o argumento `planilha` (`http://10.0.2.2:8092`), na aba Contatos →
  Empresa, sem sair do app: `POST <planilha>/trocar` (fora da thread principal), e esperar até 30 s a linha "Diego
  Rocha" aparecer (rolando a lista até ela, como o passo 3); depois, a linha de Configurações → Chat da empresa diz
  "Lista da empresa: 4 contatos". O passo diz no comentário que nenhuma conferência de 15 minutos ou de hora em hora cabe
  nesses 30 s: quem traz a lista é o aviso.
- [ ] **Step 5: O workflow:** o comando do AgendaFlowTest ganha `-e planilha http://10.0.2.2:8092`, e o comentário do
  chat de teste deixa de dizer que o servidor da planilha para depois da primeira leitura.
- [ ] **Step 6: Compilar os testes do emulador:**
  `bash /home/claude/starsonic-reunioes/work/android-testes.sh compileDebugAndroidTestKotlin`. Expected: BUILD
  SUCCESSFUL. (O AgendaFlowTest roda no GitHub.)
- [ ] **Step 7: O roteiro, seção 20:** o 20.7 passa a dizer que, com o servidor 0.5.0-rc.2, a lista aparece no celular
  em poucos segundos depois do Salvar, sem reabrir o app (o "Forçar parada" fica só para o servidor 0.5.0-rc.1); e dois
  passos novos: pôr um contato na planilha e tocar em "Atualizar agora" (o contato aparece no celular em poucos
  segundos, com o app aberto ou fechado), e o "Tirar a lista" (a lista sai do celular em poucos segundos).
- [ ] **Step 8: A nota da versão** `notas/android-v0.2.3-rc.2.txt`, no formato da `android-v0.2.3-rc.1.txt`:
  "A lista da empresa chega ao celular logo que muda no servidor (precisa do chat 0.5.0-rc.2). O app procura versão nova
  sempre que abre, a cada 15 minutos no máximo."
- [ ] **Step 9: Commit** (`test(android): a lista que muda no meio do teste de ponta a ponta`).
