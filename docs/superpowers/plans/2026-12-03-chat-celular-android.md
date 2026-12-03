# O chat no celular, parte 2: o app do Android 0.2.2 — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** O app do Android ganha o chat da empresa: a aba Chat, as conversas a dois e os grupos, os colegas com o Ligar,
o texto, as fotos e os arquivos, o aviso com o app fechado pelo serviço do ramal e a leitura que vale nos dois aparelhos.

**Architecture:**
- **O cliente** (`chat/ConversasApi.kt`) fala o protocolo do chat pela OkHttp. O canal dos avisos é um WebSocket da
  mesma OkHttp (`chat/CanalDeEventos.kt`).
- **A sessão** (`chat/ChatSessao.kt`) vive no processo, começa e para com o serviço do ramal, e guarda tudo só na
  memória. Ela entra no chat como a conta, abre o canal, relê a lista, aplica os eventos, carrega a conversa aberta,
  manda os textos e os anexos, e decide os avisos. Ela tem uma thread só dela para o estado e uma fila de rede.
- **As telas** são em Compose, no tema do app, como no quadro aprovado. As notificações saem por um canal próprio. As
  miniaturas e os arquivos abertos ficam numa pasta do cache, uma por pessoa.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3, o tema `StarsonicTheme`), OkHttp 5.5.1, `org.json`, JUnit 4 (JVM),
os testes do emulador (Compose test, UiAutomator, Espresso-Intents), o servidor do chat em Go no modo de teste (no CI).

**Spec:** `docs/superpowers/specs/2026-12-03-starsonic-phone-chat-android-design.md`, aprovada em 03/12/2026 às 08:02
("pode continuar com o chat"). O quadro "Starsonic — chat no celular" foi aprovado às 10:44 ("está bom, pode seguir").
O servidor do chat 0.4.0 (a parte 1) já está na `main` (`a64a266`).

**As referências que este plano usa:**
- **O quadro aprovado:**
  - as fotos: `work/desenho-chat-celular/quadro/capturas/{Lista,Novas,Conversas,Arquivos,Grupo,Avisos,Escuro}.png`;
  - os tamanhos e as cores exatos: `work/desenho-chat-celular/quadro/project/*.dc.html` e `chat.css`.
  - A pasta `work/` fica fora do git, nesta máquina. As telas são numeradas de 1 a 21.
- **O chat do PC é a referência do comportamento:**
  - `windows/ui/src/chat/textos.ts` (os textos);
  - `windows/ui/src/chat/formato.ts` (a lista, a prévia, o aviso, os arquivos);
  - `windows/ui/src/chat/cliente.ts` (`aplicar`, `reler`, `avisarDaVolta`, `contaComoNaoLida`);
  - `windows/ui/src/chat/eventos.ts`;
  - `windows/ui/src/chat/componentes/Escrever.tsx` (o "Faltam");
  - `windows/ui/src/format.ts` (`fold`).
- **O protocolo:** `docs/chat-protocolo.md`, seções 1 a 8.

## Global Constraints

- **A versão do app** é a 0.2.2, e a primeira publicação é a `android-v0.2.2-rc.1`. O `versionName` e o `versionCode`
  vêm da tag, pelo `android-release`, e nenhum número muda no código. O mapa das versões reservou a 0.3 para o QR code e
  a Google Play.
- **Nenhuma permissão nova do Android:** a lista de `<uses-permission>` do `AndroidManifest.xml` não muda (sem a
  `CAMERA`, sem as dos arquivos e das fotos). A galeria, a câmera e os arquivos usam os apps do próprio Android (spec
  4.2).
- **Sem o Google:** nada de Firebase. O aviso com o app fechado sai do serviço do ramal, que já fica ligado (spec 2).
- **O que nunca sai do app** (spec 7): o diagnóstico (`App.note`/`warn`) e o logcat nunca levam o texto de uma
  mensagem, um nome de arquivo, o nome de uma pessoa, uma imagem, a chave ou o código da empresa. Isso vale também para
  as mensagens das exceções.
  - O `toString` de cada objeto do chat mostra só os ids e os tipos.
  - As linhas do diagnóstico do chat dizem só estados: "chat: conectado", "chat: caiu (código N)", "chat: nova
    tentativa em N s", "chat: fora do chat", "chat: outra pessoa".
- **A memória** (spec 6.2 e 7):
  - as conversas e as mensagens ficam só na memória;
  - as miniaturas, as fotos e os arquivos abertos ficam em `cacheDir/chat/<id da pessoa>/`;
  - tudo isso (a memória, a pasta e as notificações) some na troca de pessoa e no Sair.
- **Os textos:** os do PC (`windows/ui/src/chat/textos.ts`), letra por letra. Os textos só do celular são estes:
  - **da spec e do quadro:**
    - a aba sem a ligação: "Ligue este celular ao chat da empresa para conversar com os colegas." e o botão "Ligar ao
      chat";
    - o clipe: "Foto da galeria", "Tirar foto" e "Arquivo";
    - a foto grande e os arquivos: "Salvar" e "Compartilhar";
    - as notificações: o canal "Mensagens do chat", e a versão da tela bloqueada, "Chat" e "Nova mensagem".
  - **novos, deste plano:**
    - "Este celular não tem um app de câmera.";
    - "Nenhum app deste celular abre este arquivo.";
    - "Não deu para salvar o arquivo. Tente de novo.".
- **O visual:**
  - é o do quadro, no tema do app: `LocalStarsonicColors`, `PlusJakartaSans` e os componentes de `ui/Components.kt`;
  - vale no claro e no escuro;
  - os toques têm pelo menos 48 dp;
  - todo botão só de ícone tem um nome para o leitor de tela (o `contentDescription` com o texto do PC).
- **A OkHttp:** `com.squareup.okhttp3:okhttp:5.5.1`, com a licença Apache 2.0. O texto da licença vai em
  `assets/licencas`, e a linha de créditos do Sobre a cita. O `mockwebserver3` 5.5.1 entra só nos testes.
- **Os limites** (spec 4.1):
  - o texto tem até 4.000 pontos de código, e o "Faltam N" aparece a partir de 200;
  - o arquivo tem até 25 MB (26.214.400 bytes), e cada envio leva até 10 anexos;
  - o grupo tem até 200 pessoas, contando quem cria, e o nome do grupo tem até 60 caracteres.
- **A reconexão** (spec 10): a primeira tentativa vem logo, o intervalo nunca passa de 60 s, e nenhuma tentativa sai
  com a rede desligada.
- **Um arquivo que não é foto nunca vai inteiro para a memória:** o envio vai em streaming, com o `Content-Length`, pela
  OkHttp. A resposta de um 401 tem de ser lida (a rodada final da 0.2.1).
- **Os testes:**
  - só os nomes inventados: ACME Comércio Ltda, Bruno Lima, Ana Souza, Carla Dias, Diego Rocha, Gabriel Nunes, Helena
    Costa, Igor Mendes, os ramais 2000 a 2009 e o código `STAR-TEST-0001` nos documentos;
  - nunca o servidor do chat de produção;
  - o emulador usa o servidor de verdade no modo de teste, no computador do CI, em `10.0.2.2:8091`.
- **Os comandos:**
  - os testes da JVM: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests '<padrão>'`;
  - os do emulador compilam aqui com `bash /home/claude/starsonic-reunioes/work/android-testes.sh compileDebugAndroidTestKotlin`
    e rodam no CI, depois do push;
  - o Go precisa de `NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1` na frente;
  - no fim de cada parte, rode também `python3 build/check_source_text.py` na raiz.

## Review Focus

1. **Uma mensagem que chega durante a releitura da lista** (a volta do canal) conta uma vez só e nunca se perde. O PC
   guarda os eventos da releitura e os aplica por cima dela.
2. **A conta muda** (o Editar para outro ramal, o Sair) com um pedido da pessoa anterior no caminho: uma página, um
   envio, um upload ou um download. A resposta nunca entra na lista, na pasta ou nas notificações da pessoa nova.
3. **Um envio cuja resposta se perde** (o tempo acabou depois de o servidor gravar). O "Tentar de novo", com o mesmo
   `idLocal`, mostra uma mensagem só. Um evento `mensagem` que chega antes da resposta HTTP troca o balão pendente, e
   não soma um segundo.
4. **Uma hora sem rede** (o modo avião): nenhuma tentativa sai com a rede desligada, e a faixa aparece. A primeira
   tentativa sai assim que a rede volta, e as esperas nunca passam de 60 s.
5. **Os arquivos nas bordas:**
   - um app que não diz o tamanho do arquivo;
   - um arquivo de 25 MB e 1 byte, recusado antes de subir;
   - um 410 no download: "Arquivo expirado", sem arquivo pela metade;
   - um nome com as marcas de direção, mostrado e salvo sem elas;
   - um `.APK` em maiúsculas, que só tem o "Salvar".

---

### Task 1: O cliente das conversas — a OkHttp, os objetos, a API e a pessoa da vez

**Files:**
- Modify: `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts` (`okhttp` 5.5.1 e, só nos testes,
  `mockwebserver3` 5.5.1; o `mockwebserver3` é para a Task 2)
- Create: `android/app/src/main/java/br/com/starsonic/phone/chat/Objetos.kt`, `ObjetosJson.kt`, `ConversasApi.kt`
- Modify: `chat/ChatApi.kt` (o `Recusa` ganha `esperarSegundos`; o `entrar` devolve o id da pessoa), `chat/ChatStore.kt`
  (o `ChatLink` ganha `pessoa`), `chat/ChatLinker.kt` (guarda a pessoa; entra de novo quando ela falta)
- Create: `android/app/src/main/assets/licencas/Apache-2.0-OkHttp.txt`
- Modify: `about/AboutScreen.kt` (os créditos)
- Test: `android/app/src/test/java/br/com/starsonic/phone/chat/OkConversasApiTest.kt`, `ObjetosJsonTest.kt`; ajustar
  `HttpChatApiTest.kt`, `ChatLinkerTest.kt`, `ChatStoreTest.kt` e o `ChatApi` falso de `location/LocationControllerTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  // chat/Objetos.kt — o toString de cada um mostra só ids e tipos (ex.: "Mensagem(id=123, conversa=7, tipo=TEXTO)")
  data class Pessoa(val id: Long, val ramal: String, val nome: String, val saiu: Boolean)
  data class Arquivo(val id: String, val nome: String, val tipo: String, val tamanho: Long, val foto: Boolean,
      val miniatura: Boolean, val expirado: Boolean)
  enum class TipoDaMensagem { TEXTO, ARQUIVO, AVISO }
  enum class AcaoDoAviso { CRIOU, POS, TIROU, SAIU }
  data class AvisoDeGrupo(val acao: AcaoDoAviso, val quem: Pessoa, val alvo: Pessoa?)
  data class Mensagem(val id: Long, val conversa: Long, val autor: Pessoa?, val tipo: TipoDaMensagem, val texto: String?,
      val arquivo: Arquivo?, val aviso: AvisoDeGrupo?, val idLocal: String?, val criadaEm: Long)
  enum class TipoDaConversa { DUPLA, GRUPO }
  data class Conversa(val id: Long, val tipo: TipoDaConversa, val com: Pessoa?, val nome: String?, val pessoas: Int,
      val cuida: Boolean, val ultima: Mensagem?, val naoLidas: Int, val atualizadaEm: Long)  // dupla: pessoas = 2
  data class Membro(val pessoa: Pessoa, val cuida: Boolean, val criou: Boolean)
  data class Pagina(val mensagens: List<Mensagem>, val temMais: Boolean)

  // chat/ObjetosJson.kt (internal): pessoaDe, arquivoDe, mensagemDe, conversaDe, membroDe (JSONObject) — o que não
  // segue o protocolo (seção 4) lança JSONException

  // chat/ConversasApi.kt
  interface ConversasApi {
      fun pessoas(chave: String): Resposta<List<Pessoa>>                       // GET /api/v1/pessoas
      fun conversas(chave: String): Resposta<List<Conversa>>                   // GET /api/v1/conversas
      fun criarDupla(chave: String, com: Long): Resposta<Conversa>             // POST /api/v1/conversas (200 ou 201)
      fun criarGrupo(chave: String, nome: String, pessoas: List<Long>): Resposta<Conversa>
      fun membros(chave: String, conversa: Long): Resposta<List<Membro>>
      fun porPessoas(chave: String, conversa: Long, pessoas: List<Long>): Resposta<Unit>
      fun tirar(chave: String, conversa: Long, pessoa: Long): Resposta<Unit>   // também o sair (a própria pessoa)
      fun mensagens(chave: String, conversa: Long, antes: Long? = null, depois: Long? = null, limite: Int = 50): Resposta<Pagina>
      fun enviarTexto(chave: String, conversa: Long, idLocal: String, texto: String): Resposta<Mensagem>
      fun enviarArquivo(chave: String, conversa: Long, idLocal: String, arquivo: String): Resposta<Mensagem>
      fun lida(chave: String, conversa: Long, ate: Long): Resposta<Unit>
      fun subirArquivo(chave: String, nome: String, tipo: String, tamanho: Long, abrir: () -> InputStream): Resposta<Arquivo>
      fun subirMiniatura(chave: String, arquivo: String, jpeg: ByteArray): Resposta<Unit>
      fun baixarArquivo(chave: String, arquivo: String, destino: File): Resposta<Unit>
      fun baixarMiniatura(chave: String, arquivo: String, destino: File): Resposta<Unit>
      fun bilhete(chave: String): Resposta<String>                             // POST /api/v1/eventos/bilhete
  }
  class OkConversasApi(cliente: OkHttpClient, base: () -> String, userAgent: String) : ConversasApi
  fun clienteDoChat(): OkHttpClient   // os tempos e as regras abaixo; um por processo (App)

  // chat/ChatApi.kt
  data class Recusa(val status: Int, val erro: String, val esperarSegundos: Int? = null) : Resposta<Nothing>
  fun entrar(chave: String, ramal: String, nome: String): Resposta<Long>   // o id da pessoa ({"pessoa": {"id": …}})

  // chat/ChatStore.kt
  data class ChatLink(val chave: String, val empresa: String, val entrouComo: String?, val pessoa: Long? = null)
  ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`ObjetosJsonTest`** usa os exemplos da seção 4 do protocolo:
    - os quatro objetos, com todos os campos;
    - a mensagem de texto, a de arquivo e a de aviso (`criou`, `pos`, `tirou`, `saiu` com `alvo` null);
    - o `autor` null;
    - a dupla com `com` e o grupo com `nome`, `pessoas` e `cuida`;
    - um campo que falta lança `JSONException`;
    - o `toString` de `Pessoa`, `Mensagem` e `Arquivo` não tem o nome, o texto nem o nome do arquivo.
  - **`OkConversasApiTest`**, contra o `HttpServer` do JDK, no molde do `HttpChatApiTest`:
    - **Cada operação:** o método, o caminho e a busca (`antes`, `depois`, `limite`), o `Authorization: Bearer <chave>`,
      o `User-Agent`, e o corpo JSON (`dupla`/`grupo`, `idLocal`, `texto`, `arquivo`, `ate`, `pessoas`).
    - **As respostas:**
      - um 204 vale como `Ok(Unit)`;
      - um 4xx com `{"erro":"grupoCheio"}` vira `Recusa(409, "grupoCheio")`;
      - um 429 com `{"erro":"limite","esperarSegundos":30}` vira `Recusa(429, "limite", 30)`;
      - um 302 não é seguido: vira `Recusa(302, "")`;
      - a porta fechada vira `SemRede`.
    - **Uma página de 50 mensagens de 4.000 caracteres** (mais de 64 KiB) é lida.
    - **O `subirArquivo`:**
      - vai com o `Content-Type` do tipo, o `X-Arquivo-Nome` em percent-encoding UTF-8 (`Proposta ACME.pdf` →
        `Proposta%20ACME.pdf`) e o `Content-Length` igual ao `tamanho`;
      - os bytes chegam inteiros;
      - o `abrir()` é chamado de novo a cada tentativa;
      - **um 401 `{"erro":"chave"}` no meio do corpo vira `Recusa(401, "chave")`.**
    - **O `baixarArquivo`:**
      - grava os bytes em `destino`;
      - um 410 vira `Recusa(410, "expirado")`, sem `destino` e sem `destino.parcial`;
      - uma queda no meio não deixa nem um nem outro.
    - **O `bilhete`** lê o `{"bilhete": "…"}`.
  - **Os testes de hoje, ajustados:**
    - `HttpChatApiTest`: o `entrar` devolve `Ok(12L)` para `{"pessoa":{"id":12,…}}`.
    - `ChatStoreTest`: o `pessoa` é gravado e lido, e uma ligação gravada pela 0.2.1, sem a chave nova, volta com
      `pessoa = null`.
    - `ChatLinkerTest`:
      - a entrada guarda a pessoa;
      - com `entrouComo` igual e `pessoa` null, o `entrarSePreciso` entra de novo e devolve `Entrou`;
      - com os dois, devolve `JaEstava`.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*'`

  Expected: FAIL, porque as classes novas não existem.

- [ ] **Step 3: Implemente**
  - **O `clienteDoChat()`:**
    - os tempos: conexão de 15 s, leitura de 30 s e escrita de 30 s;
    - `followRedirects(false)` e `followSslRedirects(false)`, para a chave nunca ir para outro endereço;
    - `pingInterval(60 s)`, para o canal da Task 2.
  - **O `OkConversasApi`** segue o desenho do `HttpChatApi`:
    - o corpo JSON vai em `application/json; charset=utf-8`;
    - a resposta JSON é lida até 2 MiB; acima disso, vira `Recusa(status, "")`;
    - o corpo de um erro é lido até 64 KiB;
    - uma `IOException` ou uma `RuntimeException` (um endereço que não vale) vira `SemRede`, sem o texto da exceção;
    - nada vai a log.
  - **O upload** é um `RequestBody` com o `contentLength()` do `tamanho`. O `writeTo` copia do `abrir()` em blocos de
    8 KiB. O corpo não é "one shot".
  - **O download** grava em `<destino>.parcial` e, no fim, renomeia. Em qualquer falha, apaga o `.parcial`.
  - **O `entrar` do `HttpChatApi`** lê o `pessoa.id`. O `ChatLinker` grava o `ChatLink` com `pessoa`. Um link com
    `entrouComo` igual e `pessoa == null` não conta como `JaEstava`.
  - **A licença:** o texto da Apache License 2.0, com as linhas de copyright da OkHttp e da Okio (da Square). O
    `CREDITS` do Sobre passa a ser "Usa o PJSIP (GPL v2 ou posterior), o Opus (BSD) e a OkHttp (Apache 2.0).".

- [ ] **Step 4: Rode e veja passar, e depois os testes da JVM inteiros**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest`

  Expected: PASS. Rode também `python3 build/check_source_text.py`.

- [ ] **Step 5: Commit**

  `feat(android): o cliente das conversas do chat (OkHttp) e a pessoa da vez`

### Task 2: Os eventos — o WebSocket, a leitura e as esperas

**Files:**
- Create: `chat/Eventos.kt`, `chat/CanalDeEventos.kt`
- Test: `chat/EventosTest.kt`, `chat/OkCanalDeEventosTest.kt` (com o `mockwebserver3`)

**Interfaces:**
- Consumes: `clienteDoChat()`, `mensagemDe`, `conversaDe` (Task 1).
- Produces:
  ```kotlin
  // chat/Eventos.kt
  sealed interface Evento {
      data class NovaMensagem(val mensagem: Mensagem) : Evento
      data class Lida(val conversa: Long, val ate: Long) : Evento
      data class ConversaMudou(val conversa: Conversa) : Evento
      data class ConversaSaiu(val conversa: Long) : Evento
      data class ComputadorNovo(val computador: String) : Evento   // toString sem o nome
      data object Fora : Evento
  }
  fun eventoDe(texto: String): Evento?                  // null: outro tipo (reuniões, mapa…) ou JSON que não se lê
  fun esperaDaVez(tentativa: Int, aleatorio: Double): Long
  const val FECHOU_FORA = 4001

  // chat/CanalDeEventos.kt
  interface OuvinteDoCanal { fun abriu(); fun chegou(texto: String); fun fechou(codigo: Int?) }  // null: caiu sem código
  fun interface ConexaoDoCanal { fun fechar() }
  interface CanalDeEventos { fun abrir(bilhete: String, ouvinte: OuvinteDoCanal): ConexaoDoCanal }
  class OkCanalDeEventos(cliente: OkHttpClient, base: () -> String, userAgent: String) : CanalDeEventos
  ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`EventosTest`:**
    - os seis eventos da seção 7 do protocolo viram o `Evento` certo;
    - `{"tipo":"reuniaoAgora",…}`, `{"tipo":"posicao"}`, um JSON quebrado e um sem `tipo` dão `null`;
    - **o `esperaDaVez`:**
      - `esperaDaVez(0, x) == 0` para todo `x`;
      - `esperaDaVez(1, 0.0) == 500` e `esperaDaVez(1, 1.0) == 1500`;
      - `esperaDaVez(n, x) <= 60_000` para todo `n` até 100 e `x` em {0, 0,5, 1};
      - a tabela é `[0, 1000, 2000, 5000, 10000, 30000, 60000]`, vezes `0.5 + aleatorio`, com teto de 60.000.
  - **`OkCanalDeEventosTest`**, com o `MockWebServer` e o `webSocketUpgrade`:
    - o pedido vai a `/api/v1/eventos?bilhete=<bilhete em percent-encoding>`, com o `User-Agent` e **sem `Origin`**;
    - o `abriu` chega;
    - cada texto do servidor chega no `chegou`, na ordem;
    - um fechamento do servidor com 4001 chega como `fechou(4001)`, uma vez só;
    - a queda do servidor chega como `fechou(null)`;
    - o `fechar()` manda o fechamento 1000, e depois dele o ouvinte não recebe mais nada.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*Eventos*'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**
  - **O endereço** do WebSocket é `base() + "/api/v1/eventos?bilhete=" + bilhete`, em `http(s)`. A OkHttp faz o upgrade.
  - **O `WebSocketListener`:**
    - `onOpen` → `abriu`;
    - `onMessage(text)` → `chegou`, e os binários são ignorados;
    - `onClosing` → `close(code, null)` e `fechou(code)`;
    - `onClosed`/`onFailure` → `fechou(code ou null)`.
  - **Um `fechou` por conexão,** e nenhum depois do `fechar()`. Os avisos chegam nas threads da OkHttp: quem usa pula
    para a thread dele.

- [ ] **Step 4: Rode e veja passar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*'`

  Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(android): o canal dos eventos do chat (WebSocket) e as esperas da reconexão`

### Task 3: Os textos e o formato do chat

**Files:**
- Create: `chat/ChatTextos.kt`, `chat/Formato.kt`, `chat/Lista.kt`
- Test: `chat/FormatoTest.kt`, `chat/ListaTest.kt`

**Interfaces:**
- Consumes: os objetos (Task 1), `Evento` (Task 2), `dayGroup` e `clockTime` de `main/RecentsFormat.kt`.
- Produces:
  - **`ChatTextos.kt`:** as constantes e as funções de `windows/ui/src/chat/textos.ts`, com os mesmos nomes em
    MAIÚSCULAS (`SEM_CONEXAO_TENTANDO`, `NENHUMA_CONVERSA_AINDA`, …) e as funções em camelCase (`ramalN`, `ligarPara`,
    `pessoasVerOsMembros`, `mensagensNaoLidas`, `rotuloDaAba`, `faltam`, `saiuDoChat`, `arquivoNoAviso`, `tirarOAnexo`,
    `abrirOArquivo`, `abrirAFoto`, `textoDoAvisoDeGrupo`, `pessoasEscolhidas`, `criarGrupoCom`, `porNoGrupo`,
    `nomeDoMembro`, `linhaDoMembro`, `tirarDoGrupo`, `tirarDoGrupoPergunta`, `deixaDeVer`, `muitasTentativas`,
    `computadorNovo`, `nomeDaPessoa`). Ficam de fora os textos só do PC: a ligação do computador, o desligar e o
    "outro computador" de quem liga.
  - **Também em `ChatTextos.kt`, os textos do celular** (Global Constraints): `LIGUE_ESTE_CELULAR`,
    `FOTO_DA_GALERIA`, `TIRAR_FOTO`, `ARQUIVO_DO_CLIPE` ("Arquivo"), `SALVAR`, `COMPARTILHAR`,
    `CANAL_DAS_MENSAGENS` ("Mensagens do chat"), `AVISO_PUBLICO_TITULO` ("Chat"), `AVISO_PUBLICO_TEXTO`
    ("Nova mensagem"), `SEM_APP_DE_CAMERA`, `SEM_APP_PARA_ABRIR` e `NAO_SALVOU`.
  - **`Formato.kt`:** o `formato.ts`, com os mesmos nomes: `horaDaLista`, `nomeDaConversa`, `nomeParaBusca`,
    `pessoasDaBusca`, `previa(c, euId)`, `tituloDoAviso(c, m)`, `textoDoAviso(m)`, `numeroDaAba`, `semDirecao`,
    `tamanhoDoArquivo`, `ehFoto`, `tipoDoArquivo`, mais o `fold` do `format.ts`. O `horaDaLista` usa o fuso do celular;
    os testes passam o fuso.
  - **`Lista.kt`:**
    ```kotlin
    sealed interface DaLista { data class DoEvento(val evento: Evento) : DaLista; data class Criada(val conversa: Conversa) : DaLista }
    data class Aplicado(val conversas: List<Conversa>, val reler: Boolean, val entrou: Boolean)
    fun aplicar(conversas: List<Conversa>, e: DaLista, contaComoNaoLida: (Mensagem) -> Boolean): Aplicado
    fun ordenar(conversas: List<Conversa>): List<Conversa>  // atualizadaEm mais novo primeiro; empate: id maior primeiro
    ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`FormatoTest`:** cada caso do teste do PC (`windows/ui/tests/chat/*.test.ts` dos mesmos nomes) que o celular usa,
    com estes casos fixos:
    - o `horaDaLista`: "09:41" hoje, "Ontem", "Seg", "28/11" e "28/11/2025";
    - o `previa`: "Você: Combinado, até amanhã.", "Carla: Foto", "Pedido 4471.xlsx" (um arquivo é só o nome dele, como
      no PC) e o texto de um aviso de grupo;
    - o `tituloDoAviso`: "Carla Dias no Entregas zona sul";
    - o `textoDoAviso`: 120 pontos de código com "…", "Foto" e "Arquivo: Pedido 4471.xlsx";
    - o `numeroDaAba`: "9+" para 10;
    - o `tamanhoDoArquivo`: "512 bytes", "48 KB" e "1,2 MB";
    - o `tipoDoArquivo`: "PDF", "Planilha", e "Arquivo" para um `.exe` mandado como PDF;
    - o `semDirecao` tira o U+202E;
    - o `pessoasDaBusca` acha "ana" sem acento, e "2004" pelo ramal;
    - o `textoDoAvisoDeGrupo`: "Você pôs Igor Mendes no grupo" e "Bruno Lima tirou você do grupo";
    - o `muitasTentativas(30)`: "… daqui a 1 minuto.".
  - **`ListaTest`:** as regras do `aplicar` do `cliente.ts`.
    - **A mensagem:**
      - numa conversa que a lista não tem, devolve `reler = true`;
      - uma com id menor ou igual ao da última não muda nada;
      - uma nova muda a `ultima`, o `atualizadaEm` e as `naoLidas` (mais 1 só quando `contaComoNaoLida`), põe a
        conversa em primeiro e devolve `entrou = true`.
    - **A `lida`:**
      - com `ate` maior ou igual à última, zera as não lidas;
      - antes da última, devolve `reler = true`.
    - **O resto:**
      - a `conversa` troca ou põe a conversa;
      - a `conversaSaiu` a tira;
      - a `criada` só põe quando a lista ainda não a tem;
      - o `computadorNovo` e o `fora` não mudam a lista.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**

  É a tradução, regra por regra, dos arquivos do PC. Cada função diz no comentário de onde veio. O `fold` é NFD sem as
  marcas combinantes e em minúsculas.

- [ ] **Step 4: Rode e veja passar**

  Run: o mesmo do Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(android): os textos, o formato e as regras da lista do chat (os do PC)`

### Task 4: A sessão — a ligação, a lista, os eventos e o serviço

**Files:**
- Create: `chat/ChatSessao.kt` (e, se ficar grande, `chat/ChatUi.kt` com os tipos do estado)
- Create: `android/app/src/test/java/br/com/starsonic/phone/core/FakeClock.kt`. É o `FakeClock` do
  `LocationControllerTest`, movido para ser usado pelos dois.
- Modify: `App.kt` (o `clienteDoChat`, o `conversasApi`, o `chat`), `service/SipService.kt` (o `start`, o `stop` e a
  rede)
- Test: `chat/ChatSessaoTest.kt`

**Interfaces:**
- Consumes: `ConversasApi`, `ChatLink.pessoa`, `Resposta.Recusa.esperarSegundos` (Task 1); `CanalDeEventos`,
  `eventoDe`, `esperaDaVez`, `FECHOU_FORA` (Task 2); `aplicar`, `ordenar` (Task 3); `ChatLinker.entrarSePreciso`,
  `entrarDeNovo`, `ChatStore`, `AccountStore`, `Clock`.
- Produces:
  ```kotlin
  enum class SituacaoDoChat { SEM_LIGACAO, ENTRANDO, PRONTO }
  data class ChatUi(
      val situacao: SituacaoDoChat = SituacaoDoChat.SEM_LIGACAO,
      val conectado: Boolean = true,          // false: a faixa "Sem conexão com o chat. Tentando de novo…"
      val eu: Long? = null,
      val conversas: List<Conversa> = emptyList(),  // ordenadas
      val naoLidas: Int = 0,                  // a soma; a conversa aberta com o app na frente conta 0
      val aberta: ConversaAberta? = null,     // fica null até a Task 5
      val computadorNovo: String? = null,     // a faixa da lista, até o ×
  )
  // Os tipos da conversa aberta e dos envios nascem aqui (o ChatUi os usa); o comportamento é das Tasks 5 e 6:
  data class ConversaAberta(val id: Long, val mensagens: List<Mensagem>, val temMaisAntigas: Boolean,
      val carregando: Boolean, val pendentes: List<Pendente>)
  data class AnexoEscolhido(val uri: String, val nome: String, val tipo: String, val tamanho: Long)  // tamanho -1: não se sabe
  enum class EstadoDoEnvio { ENVIANDO, NAO_ENVIADA }
  data class Pendente(val idLocal: String, val conversa: Long, val texto: String?, val anexo: AnexoEscolhido?,
      val estado: EstadoDoEnvio, val arquivo: String? = null)   // arquivo: o id já subido (a Task 6)
  interface AvisosDoChat {                    // a Task 7 implementa; até lá, AvisosDoChat.NENHUM
      fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean)
      fun resumo(conversa: Conversa, comSom: Boolean)   // "N mensagens não lidas": a volta (comSom) ou o começo (sem)
      fun computadorNovo(computador: String, comSom: Boolean)
      fun lida(conversa: Long)
      fun limpar()
      companion object { val NENHUM: AvisosDoChat }
  }
  class ChatSessao(
      api: ConversasApi, canal: CanalDeEventos, linker: ChatLinker, store: ChatStore, contas: AccountStore,
      avisos: AvisosDoChat, relogio: Clock, rede: Executor, aleatorio: () -> Double,
      emLigacao: () -> Boolean, naoPerturbe: () -> Boolean, limparArquivos: () -> Unit, note: (String) -> Unit,
  ) {
      val ui: StateFlow<ChatUi>
      fun start(); fun stop(); fun agora(); fun redeMudou(online: Boolean)
      fun fecharAvisoDoComputador()
      fun derrubarParaTeste(segurarMs: Long)   // o teste do emulador
  }
  // App.kt: val chat: ChatSessao (lazy), val conversasApi: ConversasApi (lazy), um clienteDoChat() só,
  // fun derrubarChatParaTeste(segurarMs: Long) (check(BuildConfig.DEBUG), como o useTestChat)
  ```

- [ ] **Step 1: Escreva os testes que falham** (`ChatSessaoTest`, com o `FakeClock`, o executor direto na rede e
  fakes do `ConversasApi`, do `CanalDeEventos`, do `ChatStore`, do `AccountStore` e do `AvisosDoChat`, que anotam as
  chamadas)
  - **A ligação:**
    - **`semLigacao_mostraALigacao`:** sem `ChatLink`, `situacao == SEM_LIGACAO`, nenhum bilhete e nenhum canal.
    - **`conecta_releALista`:**
      - com a ligação, o `start()` entra, pede o bilhete e abre o canal;
      - no `abriu()`, lê as conversas;
      - fica `PRONTO`, com a lista ordenada, `eu` igual ao `pessoa` da ligação e `naoLidas` igual à soma.
  - **Os eventos:**
    - **`mensagemNova_mudaALista_eAvisa`:**
      - a mensagem de outra pessoa sobe a conversa, soma 1 e chama `avisos.mensagem(…, comSom = true)`;
      - a minha (`autor.id == eu`) e um aviso de grupo não somam nem avisam.
    - **`mensagemDuranteAReleitura_contaUmaVez`** (Review Focus 1): uma mensagem chega entre o pedido e a resposta do
      `conversas`, e a resposta já a tem como `ultima` com `naoLidas = 1`. O fim é `naoLidas == 1`, com uma releitura a
      mais.
    - **`lida_zera_eTiraOAviso`:** um `Lida` com `ate` maior ou igual à última zera as não lidas e chama
      `avisos.lida(id)`.
    - **`conversaSaiu_tiraDaLista`** e **`computadorNovo_mostraAFaixa_eAvisa`:**
      - o `ui.computadorNovo` recebe o nome, e o `fecharAvisoDoComputador()` o limpa;
      - o aviso sai com som.
    - **`fora_esqueceALigacao`**, para o evento `Fora` e para o `fechou(4001)`: `store.clear()`, `SEM_LIGACAO`, a lista
      vazia, `avisos.limpar()`, `limparArquivos()`, e nenhuma tentativa nova.
  - **As quedas:**
    - **`queda_tentaDeNovo`:**
      - o `fechou(null)` põe `conectado = false`;
      - as tentativas seguem o `esperaDaVez` (com `aleatorio = 0.5`: logo, 1 s, 2 s, 5 s…);
      - a volta relê a lista e põe `conectado = true`.
    - **`semRede_naoTenta_eVoltaComARede`** (Review Focus 4): com o `redeMudou(false)`, nenhuma tentativa em 1 hora de
      relógio falso. O `redeMudou(true)` tenta na hora.
    - **`volta_avisaComSom_oQueChegouNaQueda`:** antes da queda, a conversa 7 tinha a última 100. Na volta, a lista traz
      a 7 com a última 103 e `naoLidas = 3`, e a 8 sem nada novo. Sai `avisos.resumo(7, comSom = true)` e só ele.
    - **`comeco_avisaEmSilencio`:** a primeira lista depois do `start()` chama `avisos.resumo(c, comSom = false)` para
      cada conversa com não lidas.
  - **O ambiente:**
    - **`naoPerturbe_naoAvisa_masConta`:** com `naoPerturbe() == true`, nenhum `mensagem`, `resumo` ou `computadorNovo`,
      e as não lidas somam.
    - **`emLigacao_avisaSemSom`:** com `emLigacao() == true`, `comSom = false`.
  - **A pessoa e a chave:**
    - **`trocaDePessoa_limpaTudoNaHora`** (Review Focus 2):
      - a conta gravada passa de 2001 para 2009;
      - o `agora()` limpa a lista na hora e chama `avisos.limpar()` e `limparArquivos()`;
      - depois, entra como a pessoa nova;
      - a resposta atrasada do `conversas` da pessoa anterior, entregue depois, não muda nada.
    - **`bilhete401_esqueceALigacao`** e **`bilhete409Pessoa_entraDeNovo`:** o 409 `pessoa` chama
      `linker.entrarDeNovo()` e pede outro bilhete na hora.
    - **`stop_paraTudo`:** fecha o canal, cancela as tentativas, limpa a memória, chama `avisos.limpar()` e
      `limparArquivos()`, e não abre mais nada.
  - **`mudarSoONome_naoLimpa`:** a conta muda só o nome, no mesmo ramal. A lista fica, e nada é limpo: o servidor
    guarda a pessoa pelo ramal, e o `entrarSePreciso` só atualiza o nome.
  - **As linhas do diagnóstico:** nenhuma linha do `note` tem um nome, um texto, a chave ou o código. O teste confere
    as linhas contra a lista do Global Constraints.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.ChatSessaoTest'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**
  - **As threads:**
    - o estado vive na thread do `relogio` (um `DeviceClock` só do chat, como o da localização): tudo pula para ela com
      `relogio.schedule(0)`;
    - a rede vai para o executor `rede` (no App, `Executors.newFixedThreadPool(3)`, com as threads "starsonic-chat-rede");
    - cada resposta volta à thread do estado e só vale se a `vez` (um contador que sobe a cada troca de pessoa, `stop` ou
      conexão nova) for a mesma.
  - **A conexão** segue esta ordem:
    1. o `store.load()`;
    2. o `linker.entrarSePreciso()`;
    3. o `eu`, do `store.load()?.pessoa`;
    4. o `api.bilhete`;
    5. o `canal.abrir`.

    O `Tirado` e o 401 `chave` levam ao `fora`. O 409 `pessoa` leva ao `entrarDeNovo` e a outra vez. O `SemRede`, um
    5xx ou o 429 levam a uma espera do `esperaDaVez`.
  - **A releitura** é a do `reler` do PC:
    - os eventos que chegam com ela em curso vão a uma lista e são aplicados por cima da resposta;
    - um `reler` ou um `entrou` nessa lista pede outra releitura;
    - uma falha põe `conectado = false` e tenta de novo depois do `esperaDaVez`.
  - **Os avisos:**
    - `contaComoNaoLida(m)` é `m.tipo != AVISO && m.autor?.id != eu && !lidaNaHora(m.conversa)`;
    - o `lidaNaHora` vem da Task 5 (até lá, false);
    - a mensagem que entrou chama `avisos.mensagem` quando conta como não lida e o `naoPerturbe()` é false;
    - o `comSom` é `!emLigacao()`.
  - **A volta:** antes da queda, a sessão guarda a última id de cada conversa (como o `avisoDaVolta` do PC). Os eventos
    da volta a atualizam. Depois da releitura, cada conversa com uma última mais nova e não lidas chama
    `avisos.resumo(c, comSom)`, sem limite de idade (spec 4.2).
  - **O começo:** a primeira lista depois do `start()`, ou da troca de pessoa, chama `resumo(c, comSom = false)`.
  - **A troca de pessoa:** a pessoa é o `ramal` da conta gravada (o servidor guarda a pessoa pelo ramal). O `agora()`, e
    cada conexão, comparam. Mudou: `vez++`, o canal fecha, a memória e a lista limpam, e saem o `avisos.limpar()` e o
    `limparArquivos()`. Depois, a sessão conecta. Só o nome mudou: nada limpa.
  - **O `derrubarParaTeste(segurarMs)`** fecha o canal e só deixa a próxima tentativa sair depois de `segurarMs`. Quem o
    chama é o `App.derrubarChatParaTeste(segurarMs)`, com o `check(BuildConfig.DEBUG)`, como o `useTestChat`.
  - **O App e o serviço:**
    - o `App` monta a `chat` com os de verdade: `emLigacao = { calls.state.value != null }` e
      `naoPerturbe = { callSettings.settings.value.doNotDisturb }`;
    - o `SipService.onCreate` chama `app.chat.start()`, e o `onDestroy` chama `app.chat.stop()`;
    - o `NetworkMonitor` chama `app.chat.redeMudou(online)`.

- [ ] **Step 4: Rode e veja passar, e depois os testes da JVM inteiros**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest`

  Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(android): a sessão do chat — a ligação, a lista, os eventos e o serviço do ramal`

### Task 5: A sessão — a conversa aberta, a leitura, os textos e as ações das telas

**Files:**
- Modify: `chat/ChatSessao.kt`. A conversa aberta pode ir para `chat/ConversaAberta.kt`, e as ações para
  `chat/AcoesDoChat.kt`.
- Test: `chat/ChatAbertaTest.kt`, `chat/ChatEnviosTest.kt`, `chat/ChatAcoesTest.kt`

**Interfaces:**
- Consumes: a `ChatSessao`, o `ChatUi`, a `ConversaAberta`, o `Pendente` e o `EstadoDoEnvio` (Task 4);
  `aplicar(DaLista.Criada)`, `SEM_CONEXAO_TENTE`, `O_GRUPO_JA_TEM_200` e `muitasTentativas` (Task 3).
- Produces:
  ```kotlin
  sealed interface Resultado<out T> {
      data class Ok<T>(val valor: T) : Resultado<T>
      data class Falha(val texto: String?) : Resultado<Nothing>   // null: a tela não mostra nada
  }
  // na ChatSessao:
  fun abrir(conversa: Long); fun fechar(); fun naFrente(sim: Boolean); fun maisAntigas()
  fun enviarTexto(texto: String); fun tentarDeNovo(idLocal: String)
  suspend fun colegas(): Resultado<List<Pessoa>>
  suspend fun criarDupla(com: Long): Resultado<Conversa>
  suspend fun criarGrupo(nome: String, pessoas: List<Long>): Resultado<Conversa>
  suspend fun membros(conversa: Long): Resultado<List<Membro>>
  suspend fun porPessoas(conversa: Long, pessoas: List<Long>): Resultado<Unit>
  suspend fun tirar(conversa: Long, pessoa: Long): Resultado<Unit>
  suspend fun sair(conversa: Long): Resultado<Unit>
  ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`ChatAbertaTest`:**
    - **O abrir:** o `abrir(7)` põe `aberta` com `carregando = true` e pede a página sem `antes`/`depois`. A resposta põe
      as mensagens (da mais antiga para a mais nova) e o `temMaisAntigas`.
    - **As mais antigas:** o `maisAntigas()` pede `antes = <primeira id>` e põe a página na frente. Ele não pede de novo
      com outro pedido em curso nem com `temMaisAntigas = false`.
    - **A leitura:**
      - com `naFrente(true)`, abrir e cada mensagem nova pedem `lida(ate = <última id>)`, uma vez por id;
      - a conversa fica com `naoLidas = 0`, e sai `avisos.lida(7)`;
      - com `naFrente(false)`, nada é lido, e a mensagem nova da aberta avisa (o celular em outra tela, ou a tela
        apagada).
    - **Os eventos:** uma mensagem da aberta entra no fim, e uma repetida (o mesmo id) não entra de novo.
    - **A volta:** a aberta pede `depois = <última id>` até `temMais = false`.
    - **O `conversaSaiu` da aberta** a fecha (`aberta = null`).
  - **`ChatEnviosTest`:**
    - **O envio:**
      - o `enviarTexto("Te mando o contrato em 5 minutos.")` põe um `Pendente` `ENVIANDO`, com um `idLocal` de UUID;
      - a resposta tira o pendente e põe a mensagem uma vez só, também na `ultima` da lista.
    - **O evento antes da resposta** (Review Focus 3): o evento `mensagem` com o mesmo `idLocal` chega antes da resposta
      HTTP. Ele troca o pendente, e a resposta que chega depois não soma uma segunda.
    - **As falhas:**
      - o `SemRede` e o 500 deixam `NAO_ENVIADA`;
      - o `tentarDeNovo` manda de novo com o mesmo `idLocal`;
      - o 409 `pessoa` entra de novo e manda uma vez mais sozinho;
      - o 401 `chave` leva ao `fora`.
    - **As regras do texto:** o texto vazio, só de espaços ou com mais de 4.000 pontos de código não vai.
    - **A troca de pessoa** (Review Focus 2): um envio em curso, com a troca de pessoa no meio, não põe nada na lista
      nova.
  - **`ChatAcoesTest`:**
    - **O `criarDupla`** devolve a conversa, e a lista a ganha, uma vez só, mesmo com o evento `conversa` antes.
    - **O `criarGrupo`:** o 409 `grupoCheio` dá `Falha("O grupo já tem 200 pessoas.")`.
    - **As falhas gerais:**
      - o `SemRede` e o 503 dão `Falha("Sem conexão com o chat. Tente de novo.")`;
      - o 429 com `esperarSegundos = 120` dá `Falha("Muitas tentativas. Tente de novo daqui a 2 minutos.")`;
      - o 403 e o 404 dão `Falha(null)`, e o 404 relê a lista.
    - **O `sair(7)`** tira a pessoa da vez (`eu`) e tira a conversa da lista.
    - **Sem ligação,** o `colegas()` dá `Falha(null)`.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**
  - **A leitura na hora:** o `lidaNaHora(c)` é `aberta?.id == c && naFrente`. Com ele verdadeiro, a conversa fica com
    `naoLidas = 0` na `ui`, como no `mudarALista` do PC. A sessão guarda até onde cada conversa já foi lida
    (`lidas: Map<Long, Long>`), e o mesmo `ate` nunca vai de novo.
  - **Os pendentes** ficam por conversa, na memória (a conversa fechada continua o envio), e aparecem depois das
    mensagens. Um pendente sai quando chega a mensagem com o mesmo `idLocal`, pela resposta ou pelo evento.
  - **As ações** são `suspend`. Cada uma pula para a rede e volta com o `Resultado`. Uma ação de outra `vez` devolve
    `Falha(null)`.
  - **As falhas** seguem o `textoDaFalha` do PC (`usarChat.ts`): sem rede ou 5xx, `SEM_CONEXAO_TENTE`; 429,
    `muitasTentativas(esperarSegundos ?: 60)`; `grupoCheio`, `O_GRUPO_JA_TEM_200`; 401 `chave`, o `fora` e
    `Falha(null)`.

- [ ] **Step 4: Rode e veja passar, e depois os testes da JVM inteiros**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest`

  Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(android): a conversa aberta, a leitura, os envios de texto e as ações do chat`

### Task 6: As fotos e os arquivos — o GPS, a miniatura, a pasta da pessoa, o envio e o download

**Files:**
- Create: `chat/Fotos.kt` (puro), `chat/PastaDoChat.kt` (puro, `java.io`), `chat/AndroidAnexos.kt` (o Android)
- Modify: `chat/ChatSessao.kt` (o envio dos anexos e o download), `App.kt` (a `PastaDoChat` e o `limparArquivos`)
- Test: `chat/FotosTest.kt`, `chat/PastaDoChatTest.kt`, `chat/ChatAnexosTest.kt`, `chat/ChatDownloadsTest.kt`

**Interfaces:**
- Consumes: `ConversasApi.subirArquivo`, `subirMiniatura`, `enviarArquivo`, `baixarArquivo` e `baixarMiniatura`
  (Task 1); `AnexoEscolhido`, `Pendente` e `Resultado` (Task 5); `ehFoto` e `semDirecao` (Task 3).
- Produces:
  ```kotlin
  // chat/Fotos.kt
  fun semGps(bytes: ByteArray, tipo: String): ByteArray
  fun ehPacote(nome: String, tipo: String): Boolean   // .apk, .apks, .xapk (sem caixa, sem as marcas de direção)
                                                      // ou application/vnd.android.package-archive
  // chat/PastaDoChat.kt
  class PastaDoChat(raiz: File) {      // raiz = cacheDir/chat
      fun daPessoa(pessoa: Long): File
      fun arquivo(pessoa: Long, a: Arquivo): File      // <raiz>/<pessoa>/<id do arquivo>/<nomeNaPasta(a.nome)>
      fun miniatura(pessoa: Long, arquivo: String): File  // <raiz>/<pessoa>/mini/<id>.jpg
      fun envio(pessoa: Long): File    // a pasta <raiz>/<pessoa>/envio/ (os temporários do envio e as fotos da câmera)
      fun limparTudo()
  }
  fun nomeNaPasta(nome: String): String
  fun copiarEMedir(entrada: InputStream, destino: File, limite: Long): Long?  // null: passou do limite (e o destino sai)
  // chat/AndroidAnexos.kt
  data class Preparado(val nome: String, val tipo: String, val tamanho: Long, val abrir: () -> InputStream,
      val miniatura: ByteArray?, val descartar: () -> Unit)
  interface Anexos {
      fun descrever(uri: String): AnexoEscolhido?   // o nome, o tipo e o tamanho, ou null se não lê
      fun preparar(anexo: AnexoEscolhido, pessoa: Long): Preparado?  // null: não lê, ou passa de 25 MB
  }
  class AndroidAnexos(context: Context, pasta: PastaDoChat) : Anexos
  // na ChatSessao:
  fun enviarAnexos(anexos: List<AnexoEscolhido>)
  suspend fun arquivo(a: Arquivo): Resultado<File>   // baixa para a pasta da pessoa (ou já está lá)
  suspend fun miniatura(a: Arquivo): File?
  ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`FotosTest`.** Os bytes de teste são montados no próprio teste, com estes casos:
    - **Um JPEG** com o APP1 Exif:
      - o IFD0 tem a `Orientation = 6` e o `GPSInfo` (0x8825) aponta para um IFD de GPS com a `GPSLatitudeRef = "S"` e
        a `GPSLatitude` em racionais (23/1, 32/1, 1234/100);
      - mais um APP1 de XMP (`http://ns.adobe.com/xap/1.0/`).

      Depois do `semGps`:
      - o IFD de GPS tem 0 entradas;
      - os bytes dos racionais e o "S" estão zerados;
      - a `Orientation` continua 6;
      - o XMP saiu;
      - os dados da imagem, do SOS em diante, são iguais.
    - **Um JPEG com o Exif quebrado** (um offset para fora): o APP1 Exif inteiro sai.
    - **Um PNG** com um `eXIf` e um `iTXt` `XML:com.adobe.xmp`: os dois saem, e os outros chunks ficam iguais.
    - **Um WebP** com o VP8X e os chunks `EXIF` e `XMP `: os dois saem, as marcas 0x08 e 0x04 do VP8X são zeradas e o
      tamanho do RIFF fica certo.
    - **Um GIF** e um `application/pdf` saem iguais.
    - **O `ehPacote`:** `ehPacote("App.APK", "application/octet-stream") == true`; um `.xapk` e um `.apks` também; um
      nome com o U+202E também. `ehPacote("Proposta.pdf", "application/pdf") == false`.
  - **`PastaDoChatTest`:**
    - os caminhos;
    - o `copiarEMedir` de um fluxo de 26.214.400 bytes devolve o tamanho; o de 26.214.401 devolve null e não deixa o
      destino (Review Focus 5: o app que não diz o tamanho);
    - o `nomeNaPasta` tira as marcas de direção, `/ \ : * ? " < > |` e os controles, e um nome que fica vazio vira
      "arquivo";
    - o `limparTudo` apaga as pastas de todas as pessoas.
  - **`ChatAnexosTest`,** com um `Anexos` falso:
    - **O envio de uma foto** segue esta ordem: `subirArquivo` (com o `tamanho` do preparado), `subirMiniatura` (só com
      miniatura) e `enviarArquivo(idLocal, id)`. O pendente sai.
    - **A miniatura que falha** não impede a mensagem.
    - **O envio que falha:**
      - a falha depois do upload guarda o `arquivo` no pendente, e o `tentarDeNovo` só manda a mensagem;
      - um 400 `invalido` com `campo: "arquivo"` sobe de novo.
    - **O preparado null** (25 MB e 1 byte, ou não lê) deixa `NAO_ENVIADA`.
    - **A troca de pessoa no meio do upload** (Review Focus 2) chama o `descartar()` e não põe nada na lista nova.
    - **Muitos anexos:** `enviarAnexos` com 11 só envia os 10 primeiros.
  - **`ChatDownloadsTest`,** com o `ConversasApi` falso:
    - **O `arquivo(a)`:**
      - baixa para `arquivo(eu, a)` uma vez;
      - a segunda chamada não baixa de novo;
      - o 410 dá `Falha("Arquivo expirado")`, sem arquivo na pasta, e a mensagem da aberta passa a `expirado = true`.
    - **O `miniatura(a)`** sem `a.miniatura` não pede nada.
    - **A troca de pessoa durante o download** (Review Focus 2) não deixa o arquivo na pasta nova.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.*'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**
  - **O `semGps`** trabalha nos bytes, sem decodificar a imagem.
    - **O JPEG:** passa os segmentos até o SOS.
      - No APP1 `Exif\0\0`: lê o TIFF (II ou MM), acha o 0x8825 no IFD0, zera os valores de cada entrada do IFD de GPS
        (as que passam de 4 bytes, no offset delas), zera as entradas e põe a contagem em 0.
      - Qualquer offset para fora tira o APP1 inteiro.
      - O APP1 de XMP sai.
    - **O PNG:** passa chunk por chunk.
    - **O WebP:** passa os chunks do RIFF e conserta o tamanho no fim.
  - **O `AndroidAnexos.descrever`:**
    - o nome e o tamanho vêm do `OpenableColumns`, e o tipo, do `ContentResolver.getType`;
    - sem tipo, vale `application/octet-stream`;
    - sem nome, vale "arquivo";
    - sem tamanho, vale `-1`.
  - **O `AndroidAnexos.preparar`:**
    - **Uma foto** (`ehFoto(tipo)`):
      - é lida inteira, até 25 MB;
      - passa pelo `semGps` e vai para um arquivo em `envio`;
      - a miniatura sai de um `BitmapFactory` com `inSampleSize`, girada pela orientação do Exif
        (`android.media.ExifInterface`), com o lado maior de até 480 px;
      - ela é um JPEG da qualidade 85, que desce de 10 em 10 até 40, até caber em 200 KiB (com 40 ainda grande,
        diminui 0,75 e tenta de novo);
      - se não decodifica, vai sem miniatura.
    - **Outro arquivo:**
      - com o tamanho conhecido, abre o `ContentResolver` a cada `abrir()`;
      - sem o tamanho, copia para um arquivo em `envio` com o `copiarEMedir`;
      - acima de 26.214.400 bytes, devolve null.
    - **O `descartar`** apaga o temporário.
  - **A sessão** cuida do resto:
    - o envio dos anexos roda na rede, um por um, na ordem;
    - o download usa a `PastaDoChat` da pessoa `eu`;
    - o `App` liga o `limparArquivos` da Task 4 ao `pasta.limparTudo`.

- [ ] **Step 4: Rode e veja passar, e depois os testes da JVM inteiros**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest`

  Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(android): as fotos sem GPS, a miniatura, os arquivos na pasta da pessoa, o envio e o download`

### Task 7: Os avisos — as notificações do Android

**Files:**
- Create: `chat/ChatAvisos.kt` (o `AndroidChatAvisos` e as regras puras das notificações)
- Modify: `App.kt` (a `chat` passa a usar o `AndroidChatAvisos`), `main/MainActivity.kt` (as constantes
  `ACTION_CONVERSA` e `EXTRA_CONVERSA`; quem as lê é a Task 8)
- Test: `chat/ChatAvisosTest.kt`

**Interfaces:**
- Consumes: `AvisosDoChat` (Task 4); `tituloDoAviso`, `textoDoAviso`, `nomeDaConversa`, `mensagensNaoLidas`,
  `computadorNovo`, `CANAL_DAS_MENSAGENS`, `AVISO_PUBLICO_TITULO`, `AVISO_PUBLICO_TEXTO` (Task 3).
- Produces:
  ```kotlin
  class AndroidChatAvisos(context: Context, abrirConversa: (Long) -> PendingIntent) : AvisosDoChat
  internal fun tagDaConversa(conversa: Long): String = "chat-$conversa"
  internal const val TAG_DO_COMPUTADOR = "chat-computador"
  internal fun linhasDoAviso(anteriores: List<String>, nova: String): List<String>  // as 5 mais novas, a nova por último
  // MainActivity.ACTION_CONVERSA = "br.com.starsonic.phone.action.CONVERSA"; EXTRA_CONVERSA = "conversa" (Long)
  ```

- [ ] **Step 1: Escreva os testes que falham**
  - **`ChatAvisosTest`, nas regras puras:**
    - **As tags:** `tagDaConversa(7) == "chat-7"`.
    - **As linhas:** o `linhasDoAviso` guarda as 5 mais novas. No grupo, cada linha é `"<primeiro nome>: <texto do
      aviso>"`, e na dupla, só o texto.
    - **O título e o texto:** o da mensagem vêm de `tituloDoAviso` e `textoDoAviso`.
    - **O resumo:** o título é o `nomeDaConversa`, e o texto é `mensagensNaoLidas(n)` ("1 mensagem não lida",
      "3 mensagens não lidas").
    - **O aviso público:** "Chat" e "Nova mensagem".
  - **O Android** é conferido no emulador (Task 10): a notificação aparece, o toque abre a conversa, e a lida a tira.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.ChatAvisosTest'`

  Expected: FAIL.

- [ ] **Step 3: Implemente**
  - **O canal:** `chat-mensagens`, com o nome "Mensagens do chat" e `IMPORTANCE_HIGH`. Ele é criado no construtor e não
    muda o canal "conexao".
  - **Cada conversa tem uma notificação** (`notify(tagDaConversa(id), 1, …)`), atualizada a cada mensagem:
    - o `InboxStyle` com as linhas e o `setNumber(naoLidas)`;
    - a categoria `MESSAGE`;
    - o `setSmallIcon(R.drawable.ic_stat_starsonic)`;
    - o `setAutoCancel(true)` e o `setSilent(!comSom)`;
    - o `setVisibility(VISIBILITY_PRIVATE)`, com a `setPublicVersion` de título "Chat" e texto "Nova mensagem";
    - o `contentIntent` do `abrirConversa(id)`.
  - **O `computadorNovo`:** a tag `TAG_DO_COMPUTADOR`, com o título "Chat" e o texto `computadorNovo(nome)`.
  - **O `lida`** cancela a tag da conversa. O `limpar` cancela todas as tags que saíram, e as linhas guardadas somem.
  - **Sem a permissão de notificações:** sem `POST_NOTIFICATIONS`, nada sai, e não há exceção.
  - **O App:** o `abrirConversa` é um `PendingIntent.getActivity` da `MainActivity`, com o `ACTION_CONVERSA` e o
    `EXTRA_CONVERSA`. As flags são `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`, e o request code é o id da conversa.

- [ ] **Step 4: Rode e veja passar, e depois os testes da JVM inteiros**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest`

  Expected: PASS. Rode também o `compileDebugAndroidTestKotlin`.

- [ ] **Step 5: Commit**

  `feat(android): as notificações do chat (o canal Mensagens do chat e a tela bloqueada)`

### Task 8: A aba Chat e as telas da lista

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/chat/telas/ChatTab.kt`, `NovaConversa.kt`,
  `NovoGrupo.kt` (o Novo grupo e o Pôr pessoas), `Membros.kt`, `ChatNavegacao.kt`
- Modify: `ui/Components.kt` (o `BottomNav` com a quarta aba e o número), `ui/Icons.kt` (os ícones novos),
  `main/MainActivity.kt` (a aba, a navegação do chat, as intents, o `naFrente`, os `agora()`)
- Modify: `.github/workflows/android.yml` (o `ChatScreensTest` entra na lista do emulador)
- Test: `android/app/src/androidTest/java/br/com/starsonic/phone/ChatScreensTest.kt`, `chat/ChatNavegacaoTest.kt`
  (JVM)

**Interfaces:**
- Consumes:
  - `ChatUi`, `ChatSessao` (as Tasks 4 a 6) e os textos e o formato (Task 3);
  - `MainActivity.ACTION_CONVERSA` e `EXTRA_CONVERSA` (Task 7);
  - `dialContact`, o `Screen.CHAT` (a ligação ao chat de hoje), `ScrollAwayHeader`, `BrandHeader`, `ListRow`, `Avatar`,
    `IconTile`, `RowIconButton`, `Toast`, `DarkBar`, `Eyebrow`, `SettingsCard`, `CyanButton`, `OutlineButton`.
- Produces:
  ```kotlin
  sealed interface ChatTela {          // a tela do chat por cima da principal; null = a aba (a lista)
      data class Conversa(val id: Long) : ChatTela
      data object NovaConversa : ChatTela
      data object NovoGrupo : ChatTela
      data class PorPessoas(val conversa: Long) : ChatTela
      data class Membros(val conversa: Long) : ChatTela
      data class Foto(val conversa: Long, val mensagem: Long) : ChatTela   // a Task 9 desenha
  }
  fun ChatTela.paraTexto(): String; fun chatTelaDe(texto: String?): ChatTela?   // o estado salvo da MainActivity
  @Composable fun ChatTab(ui: ChatUi, agora: Long, onAbrir: (Long) -> Unit, onNovaConversa: () -> Unit,
      onNovoGrupo: () -> Unit, onLigarAoChat: () -> Unit, onFecharAviso: () -> Unit)
  // NovaConversaConteudo, NovoGrupoConteudo e MembrosConteudo: sem estado (os dados e os toques por parâmetro), para
  // o ChatScreensTest; NovaConversa(…), NovoGrupo(…) e Membros(…): leem da sessão
  ```
  - **Os ícones novos em `StarsonicIcons`,** com os caminhos do `ICONES` de `work/desenho-chat-celular/quadro/gerar.py`
    (os do quadro): `Chat`, `Group`, `Paperclip`, `Send`, `Image`, `Camera`, `File`, `Download`, `OpenExternal`,
    `AlertCircle`, `WifiOff`. O `Share` e o `Monitor` já existem.
  - **As tags novas:** `aba-chat`, `chat-busca`, `chat-mais`, `chat-menu-nova`, `chat-menu-grupo`, `conversa-<id>`,
    `chat-vazio`, `chat-ligar`, `chat-aviso-computador`, `chat-faixa`, `colega-<id>`, `colega-ligar-<id>`,
    `grupo-nome`, `grupo-criar`, `membro-<id>`, `membro-tirar-<id>`, `grupo-por`, `grupo-sair`.

- [ ] **Step 1: Escreva os testes que falham**
  - **`ChatNavegacaoTest` (JVM):** o `paraTexto`/`chatTelaDe` vai e volta para cada tela, e um texto que não vale dá
    null.
  - **`ChatScreensTest` (emulador):** cada tela num `createComposeRule`, com dados inventados, no claro e no escuro
    (`emulator.setNightMode`). As fotos vão para a pasta `telas` (`emulator.saveScreen`).
    - **A lista:**
      - as conversas do quadro (tela 1), na ordem, com a prévia e a hora;
      - o número 2 na Ana Souza;
      - a aba "Chat" com o número 3 e o nome "Chat, 3 mensagens não lidas" para o leitor de tela.
    - **O +:** abre "Nova conversa" e "Novo grupo".
    - **As outras situações:**
      - a lista vazia: "Nenhuma conversa ainda", o texto e "Começar uma conversa", que chama `onNovaConversa`;
      - `SEM_LIGACAO`: o texto da ligação e "Ligar ao chat", que chama `onLigarAoChat`;
      - o `computadorNovo`: "Seu chat entrou em outro computador: RECEPCAO-02", e o × chama `onFecharAviso`;
      - `conectado = false`: a faixa "Sem conexão com o chat. Tentando de novo…";
      - a busca "zona" deixa só o "Entregas zona sul", e "xyz" mostra "Nenhuma conversa encontrada.".
    - **A Nova conversa:**
      - a busca, o atalho "Novo grupo", "COLEGAS NO CHAT" e "Aparecem só os colegas da sua empresa que já usam o chat.";
      - cada colega com "Ramal N";
      - o telefone com o nome "Ligar para Ana Souza, ramal 2001";
      - sem colegas, "Nenhum colega no chat ainda.".
    - **O Novo grupo:**
      - o "Pessoas · 2 escolhidas", com o × de cada escolhido;
      - o botão "Criar grupo com 3 pessoas", que só vale com o nome e alguém escolhido;
      - o campo do nome não aceita mais de 60 caracteres.
    - **O Pôr pessoas:** o título "Pôr pessoas no grupo", sem o campo do nome, com o botão "Pôr 2 pessoas no grupo".
    - **Os membros:**
      - para quem cuida: o texto de quem cuida, "5 PESSOAS", "Bruno Lima (você)" com "Ramal 2003 · criou o grupo", o
        "Tirar" dos outros, o "Pôr pessoas no grupo" e o "Sair do grupo";
      - o "Sair do grupo" abre "Sair do grupo?" e o texto dele;
      - o "Tirar" abre "Tirar Ana Souza do grupo?" e "Ana Souza deixa de ver as mensagens novas do grupo.";
      - para quem não cuida, não há "Tirar", nem "Pôr pessoas", nem o texto de quem cuida.
    - **Os toques:** todo botão tem pelo menos 48 dp (`emulator.assertTouchAtLeast48`).

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.ChatNavegacaoTest'`
  e `bash /home/claude/starsonic-reunioes/work/android-testes.sh compileDebugAndroidTestKotlin`

  Expected: FAIL. O `ChatScreensTest` roda no CI depois do push.

- [ ] **Step 3: Implemente** (o visual é o das telas 1 a 7, 14, 15 e 19 do quadro)
  - **Os textos são os do PC, também onde o quadro escreveu outro:** a prévia de um arquivo na lista é o nome dele
    ("Pedido 4471.xlsx", o `previa`), e não o "Arquivo: Pedido 4471.xlsx" da tela 1.
  - **A aba:**
    - O `BottomNav` ganha a quarta aba, "Chat", com o ícone `Chat`, a tag `aba-chat` e o número (`numeroDaAba`) num
      círculo ciano no canto da pílula.
    - A `MainActivity` ganha `TAB_CHAT = 3`. O conteúdo da aba é a `ChatTab`, debaixo do cabeçalho de hoje, como os
      Contatos.
  - **A navegação:**
    - o `chatTela` (salvo com o `paraTexto`) põe a tela do chat por cima da principal, sem o cabeçalho e sem a
      navegação de baixo;
    - o voltar do Android volta à lista;
    - o `ChatTela.Conversa(id)` chama `app.chat.abrir(id)` ao aparecer e `app.chat.fechar()` ao sair; a Task 9 desenha
      a conversa;
    - a conversa que some da `ui` (a `aberta` vira null depois do `conversaSaiu`) volta à lista.
  - **Os ganchos da MainActivity:**
    - o `onResume` chama `naFrente(true)` e `app.chat.agora()`, e o `onPause` chama `naFrente(false)`;
    - o `onSaved` do Editar, o `onLinked` da ligação ao chat e o fim do Entrar chamam `app.chat.agora()`;
    - a intent `ACTION_CONVERSA` (no `onCreate` e no `onNewIntent`) abre a aba Chat e a `ChatTela.Conversa`.
  - **O "Ligar ao chat"** da aba abre o `Screen.CHAT`. O voltar dele leva à aba, num `chatReturn` como o
    `permissionsReturn`.
  - **O Ligar** de um colega chama o `dialContact(ramal)`.
  - **O Novo grupo:**
    - cria com `criarGrupo` e abre a conversa nova;
    - acima de 199 escolhidos, o toast é "O grupo já tem 200 pessoas.";
    - o nome do grupo passa pelo trim, e o botão só vale com 1 a 60 caracteres.
  - **O Pôr pessoas** não lista quem já está no grupo.
  - **O `Falha.texto`** de uma ação vira um `Toast`.
  - **O `android.yml`:** o `ChatScreensTest` entra na lista do emulador, com os argumentos do registrador, como o
    `MainScreenTest`, e com o `pull-telas.sh` no fim.

- [ ] **Step 4: Rode e veja passar** os testes da JVM inteiros e o `compileDebugAndroidTestKotlin`. Depois do push, o
  controlador confere o `ChatScreensTest` no CI.

- [ ] **Step 5: Commit**

  `feat(android): a aba Chat, a nova conversa, o novo grupo e os membros`

### Task 9: A conversa — os balões, o escrever, o clipe, os arquivos e a foto grande

**Files:**
- Create: `chat/telas/Conversa.kt`, `chat/telas/Baloes.kt`, `chat/telas/Escrever.kt`, `chat/telas/FotoGrande.kt`,
  `chat/telas/ItensDaConversa.kt` (puro)
- Modify: `main/MainActivity.kt` (as telas `Conversa` e `Foto`, os seletores do Android), `res/xml/file_paths.xml` (o
  `<cache-path name="chat" path="chat/" />`, com o comentário atualizado)
- Modify: `ChatScreensTest.kt` (os casos da conversa)
- Test: `chat/ItensDaConversaTest.kt` (JVM)

**Interfaces:**
- Consumes: `ChatUi.aberta`, `enviarTexto`, `enviarAnexos`, `tentarDeNovo`, `maisAntigas`, `arquivo(a)`,
  `miniatura(a)` (as Tasks 5 e 6); `AndroidAnexos.descrever` (Task 6); `ehPacote`, `PastaDoChat.envio` (Task 6);
  `ChatTela` (Task 8); `dayGroup` e `clockTime`.
- Produces:
  ```kotlin
  sealed interface ItemDaConversa {
      data class Dia(val texto: String) : ItemDaConversa
      data class AvisoDoGrupo(val texto: String) : ItemDaConversa
      data class DaMensagem(val mensagem: Mensagem, val minha: Boolean, val mostraAutor: Boolean) : ItemDaConversa
      data class DoPendente(val pendente: Pendente) : ItemDaConversa
  }
  fun itensDa(aberta: ConversaAberta, eu: Long, grupo: Boolean, agora: Long, fuso: ZoneId): List<ItemDaConversa>
  fun restam(texto: String): Int    // 4000 menos os pontos de código
  ```
  - **As tags novas:** `conversa-voltar`, `conversa-ligar`, `conversa-membros`, `conversa-mensagens`,
    `mensagem-<id>`, `pendente-<idLocal>`, `pendente-tentar-<idLocal>`, `escrever`, `escrever-faltam`, `enviar`,
    `clipe`, `clipe-galeria`, `clipe-camera`, `clipe-arquivo`, `anexo-<n>`, `anexo-tirar-<n>`,
    `arquivo-salvar-<id>`, `foto-<id>`, `foto-salvar`, `foto-compartilhar`.

- [ ] **Step 1: Escreva os testes que falham**
  - **`ItensDaConversaTest` (JVM)**, como o `itensDa` do `Conversa.tsx` do PC:
    - um separador antes da primeira de cada dia ("Hoje", "Ontem", a data);
    - o aviso de grupo com o texto do `textoDoAvisoDeGrupo`;
    - `minha` pelo `autor.id`;
    - no grupo, `mostraAutor` nas mensagens dos outros, e na dupla nunca;
    - os pendentes no fim, depois de um separador de hoje quando a última mensagem é de outro dia.
    - O `restam` conta o emoji como 1.
  - **`ChatScreensTest`, os casos novos:**
    - **A conversa a dois (tela 8):**
      - o nome, "Ramal 2001" e o Ligar com "Ligar para Ana Souza, ramal 2001";
      - os balões das duas pontas, a foto e o arquivo da tela 8;
      - o separador "Hoje".
    - **O grupo (tela 9):** "5 pessoas · ver os membros", o nome de quem mandou e o aviso "Você pôs Igor Mendes no
      grupo".
    - **O escrever:**
      - o campo "Escreva uma mensagem" (no grupo, "Escreva para o grupo");
      - o "Faltam 200" com 3.800 caracteres;
      - o Enviar só vale com texto ou anexo.
    - **O pendente:**
      - "Enviando…";
      - o que falhou com "Não enviada" e "Tentar de novo", que chama `tentarDeNovo`.
    - **Os arquivos (tela 12):**
      - o arquivo expirado tem "Arquivo expirado" e nenhum toque;
      - o PDF tem "Salvar" e o toque que abre;
      - o `.apk` só tem "Salvar".
    - **O clipe (tela 10):** abre "Foto da galeria", "Tirar foto" e "Arquivo".
    - **Os anexos (tela 11):** dois anexos aparecem em cima do campo, com "Tirar IMG_2031.jpg".
    - **A dupla com quem saiu** mostra "Ana Souza saiu do chat." no lugar do escrever.
    - **A foto grande (tela 13):** "Salvar" e "Compartilhar".
    - **A faixa:** com `conectado = false`, "Sem conexão com o chat. Tentando de novo…".
    - **O escuro (telas 20 e 21):** a conversa e o grupo, nas fotos da pasta `telas`.

- [ ] **Step 2: Rode e veja falhar**

  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.chat.ItensDaConversaTest'`
  e o `compileDebugAndroidTestKotlin`.

  Expected: FAIL.

- [ ] **Step 3: Implemente** (o visual é o das telas 8 a 13, 16, 20 e 21 do quadro)
  - **O topo** é escuro (o gradiente do cabeçalho), com o voltar, o avatar, o nome e "Ramal N" ou "N pessoas · ver os
    membros". O Ligar da dupla chama o `dialContact(com.ramal)`.
  - **A lista** é uma `LazyColumn` que começa no fim:
    - perto do topo (as 3 primeiras à vista), ela chama `maisAntigas()`;
    - a mensagem nova rola até o fim só quando a lista já estava no fim.
  - **Os balões** (as cores do `chat.css` do quadro):
    - os meus: no claro, o `Starsonic.Blue` com o texto branco; no escuro, o `Starsonic.Cyan` com o texto
      `Starsonic.OnCyan`;
    - os dos outros: o `card` com a borda `border` e o texto `text`, num fundo `Starsonic.Soft` no claro e `surface` no
      escuro;
    - a hora (`clockTime`) embaixo;
    - **a foto:** a miniatura de `miniatura(a)` (um `BitmapFactory` da pasta, fora da thread principal), ou o ícone com
      "[foto]" enquanto não vem. O toque abre a `ChatTela.Foto`.
    - **o arquivo:**
      - o quadrado, o nome (`semDirecao`), "tamanho · tipo" (`tamanhoDoArquivo` e `tipoDoArquivo`) e o ícone de abrir;
      - o toque chama `arquivo(a)` e abre com o `ACTION_VIEW` (a URI do FileProvider `${applicationId}.arquivos`, o
        tipo do arquivo, ou o do `MimeTypeMap` pela extensão, o `FLAG_GRANT_READ_URI_PERMISSION` e o
        `Intent.createChooser`);
      - sem app, o toast é "Nenhum app deste celular abre este arquivo.";
      - o "Salvar" (só nos dos outros) usa o `CreateDocument(tipo)` com o nome e copia a pasta para o destino; na falha,
        "Não deu para salvar o arquivo. Tente de novo.";
      - o `ehPacote` tira o abrir: o toque também salva.
  - **O escrever:**
    - o campo é de várias linhas, e o Enter pula linha;
    - ele vai até 4.000 pontos de código, com o "Faltam N" a partir de 200;
    - o Enviar manda o texto (`enviarTexto`) e depois os anexos (`enviarAnexos`), e limpa os dois;
    - a dupla com `com.saiu` mostra `saiuDoChat(nome)`.
  - **O clipe** abre a folha de baixo com as três opções:
    - **"Foto da galeria":** o `PickMultipleVisualMedia(ImageOnly)`, com o máximo de 10 menos os anexos que já estão;
    - **"Tirar foto":** o `TakePicture` numa URI do FileProvider em `PastaDoChat.envio(eu)/IMG_<aaaaMMdd_HHmmss>.jpg`,
      com o tipo `image/jpeg`. Sem app de câmera (`ActivityNotFoundException`), o toast é "Este celular não tem um app
      de câmera.";
    - **"Arquivo":** o `OpenMultipleDocuments(arrayOf("*/*"))`.

    Cada escolha passa pelo `descrever`:
    - acima de 26.214.400 bytes, o toast é "Este arquivo passa de 25 MB.", e o anexo fica de fora;
    - acima de 10, o toast é "Mande até 10 arquivos de uma vez.".
  - **A foto grande:**
    - o fundo preto e o topo com o fechar, o nome e "<autor> · <dia>, <hora>";
    - a foto (`arquivo(a)`), decodificada para o tamanho da tela;
    - o "Salvar" (o `CreateDocument`) e o "Compartilhar" (o `ACTION_SEND` com a URI e o `createChooser`).

- [ ] **Step 4: Rode e veja passar** os testes da JVM inteiros e o `compileDebugAndroidTestKotlin`. Depois do push, o
  controlador confere o `ChatScreensTest` no CI.

- [ ] **Step 5: Commit**

  `feat(android): a conversa do chat — os balões, o escrever, o clipe, os arquivos e a foto grande`

### Task 10: A prova no emulador, o CI e os documentos

**Files:**
- Create: `android/app/src/androidTest/java/br/com/starsonic/phone/ChatFlowTest.kt`, `ColegaDeTeste.kt`
- Create: `tests/smoke/chat_de_teste.py`, `tests/smoke/test_chat_de_teste.py`
- Modify: `.github/workflows/android.yml`
- Modify: `docs/teste-manual-android.md` (a seção 19 e a tabela do fim)
- Create: `docs/privacidade-android-chat.md`, `notas/android-v0.2.2-rc.1.txt`

**Interfaces:**
- Consumes: tudo das Tasks 1 a 9; `App.useTestChat`, `ChatSessao.derrubarParaTeste`, `Emulator` (`EmulatorSupport.kt`).

- [ ] **Step 1: Escreva o teste e o servidor de teste**
  - **`tests/smoke/chat_de_teste.py`**, com
    `--bin <starsonic-chat> --dados <pasta> --porta 8091 --codigo-em <arquivo> --registro <log>`:
    1. Sorteia a senha do administrador (`secrets.token_urlsafe`) e roda `admin-criar teste --dados <pasta>`, com a
       senha duas vezes no stdin.
    2. Sobe `servir --teste --escutar 127.0.0.1:<porta> --dados <pasta>` num processo que sobrevive ao script
       (`start_new_session=True`), com a saída no `--registro`.
    3. Espera o `GET /admin/entrar` dar 200, por até 30 s.
    4. Entra na administração (o `csrf` da página) e cria a empresa "ACME Comércio Ltda", como o `novaEmpresa` de
       `windows/ui/tests/chat/servidor.ts`.
    5. Grava o código (o `STAR-XXXX-XXXX` da página da empresa) no `--codigo-em`, com a permissão 600.
    6. Diz só "chat de teste em 127.0.0.1:<porta>".

    A senha e o código nunca vão para a saída, nem num erro. O `test_chat_de_teste.py` confere o achar do `csrf` e do
    código numa página de exemplo, e o erro sem a senha.
  - **`ColegaDeTeste.kt`:** o PC da Ana Souza, só pela API, com o `HttpURLConnection`, falando com `10.0.2.2:8091`:
    - `ligar(codigo)`, com `"computador": "PC-ANA"` e `"tipo": "computador"`;
    - `entrar("2003", "Ana Souza")`;
    - `pessoas()`, `criarDupla(com)`, `enviar(conversa, texto)`, `mensagens(conversa)` e `baixar(arquivo)`.
  - **`ChatFlowTest`,** um fluxo no molde do `LocationFlowTest`. Os argumentos: `chat=http://10.0.2.2:8091`,
    `codigo=<código>` e o registrador. O `prepare` chama o `app.useTestChat(chat)`. O celular entra com o ramal 2001 e
    o nome "Bruno Lima".
    1. **A ligação:** a aba Chat mostra "Ligar ao chat". O teste toca, põe o código nas Configurações → Chat da empresa
       e volta. A aba mostra "Nenhuma conversa ainda".
    2. **O celular na lista do PC:** o `ColegaDeTeste.pessoas()` passa a ter "Bruno Lima" (a regra da 0.4.0). Antes de o
       canal abrir, ele não tinha.
    3. **Receber:** a Ana cria a dupla e manda "Bom dia. Você viu o pedido da ACME?". A lista mostra "Ana Souza", a
       prévia e o número 1, e a aba mostra 1.
    4. **Mandar:** o celular abre a conversa e vê a mensagem. Ele manda "Te mando o contrato em 5 minutos.", e a Ana a
       vê nas `mensagens`, com o autor Bruno Lima.
    5. **O app fechado:** o teste aperta o Home, e a Ana manda "Recebeu?". A notificação "Ana Souza" com "Recebeu?"
       aparece (o `UiDevice.openNotification`). O toque nela abre a conversa com a mensagem.
    6. **A queda:** com o app no fundo, o `app.derrubarChatParaTeste(5_000)`. Nesse tempo, a Ana manda "Mensagem na
       queda". Na volta, aparece a notificação da Ana Souza com "1 mensagem não lida".
    7. **A foto:** o Espresso-Intents responde ao `ACTION_OPEN_DOCUMENT` com a URI do FileProvider de um JPEG de teste,
       com GPS e `Orientation = 6`, posto em `cacheDir/chat/teste/` logo antes. Pelo clipe → "Arquivo", o celular manda
       a foto. A Ana recebe:
       - uma mensagem com `foto = true` e `miniatura = true`;
       - um download sem GPS, com o `ExifInterface.latLong` null;
       - a `Orientation` 6.
    8. **A troca de conta:** o Editar passa a conta para o ramal 2009, com o nome "Diego Rocha". A aba Chat fica sem a
       conversa da Ana. A pasta `cacheDir/chat` não tem mais a pasta da pessoa anterior, e nenhuma notificação da Ana
       fica.

    No fim, também depois de uma falha, a ligação ao chat sai do celular (`app.chatStore.clear()`), como no
    `LocationFlowTest`.
- [ ] **Step 2: O CI.** No `android.yml`:
  - o registrador falso passa a aceitar `--user 2001,2009`;
  - um passo novo, antes do emulador:
    - o `actions/setup-go`, com o `go-version-file: chat-servidor/go.mod`;
    - o `go build -o "$RUNNER_TEMP/starsonic-chat" ./cmd/starsonic-chat`, em `chat-servidor`;
    - o `python3 -I tests/smoke/chat_de_teste.py …`, com `--codigo-em "$RUNNER_TEMP/chat-codigo.txt"`;
  - o `ChatFlowTest` entra na lista, com `-e chat http://10.0.2.2:8091 -e codigo "$(cat "$RUNNER_TEMP/chat-codigo.txt")"`
    e o `pull-telas.sh`;
  - um passo de falha publica o fim do registro do servidor de teste;
  - o `test_chat_de_teste.py` entra no job dos testes em Python;
  - os `paths` do workflow ganham os dois arquivos novos.

  O workflow não passa a rodar a cada mudança do `chat-servidor/` (é caro). A ligação dos dois fica para a rodada do
  Android seguinte.
- [ ] **Step 3: Os documentos**
  - **A seção 19 de `docs/teste-manual-android.md`**, "O chat (0.2.2-rc.1)", no formato da 18. Ela usa dois celulares
    e um PC, com o servidor de teste 0.4.0, e cobre:
    - a ligação;
    - as mensagens nos dois sentidos;
    - a leitura que vale nos dois aparelhos;
    - o grupo: criar, pôr, tirar e sair;
    - a foto da câmera e a da galeria (no PC, a foto aparece sem o lugar);
    - um arquivo de 20 MB;
    - o `.apk`, que só tem o Salvar;
    - o app fechado;
    - a queda (o modo avião por 5 minutos);
    - a tela bloqueada, nos dois ajustes do celular;
    - a ligação no meio de uma conversa (o aviso chega sem som);
    - o "Não perturbe";
    - a troca de conta;
    - quem só tem celular aparece no PC depois de abrir o chat;
    - **a medida da bateria num dia de trabalho** (spec 11).

    A tabela "Onde cada critério de sucesso é verificado" ganha as linhas do chat.
  - **`docs/privacidade-android-chat.md`**, no molde do `privacidade-android-localizacao.md`, com a spec 7:
    - o que fica na memória e o que fica no cache;
    - o que some e quando;
    - o que nunca sai do app;
    - a foto sem o GPS;
    - os arquivos só saem pelo "Abrir com" ou pelo "Salvar".
  - **`notas/android-v0.2.2-rc.1.txt`:** uma linha só, no tom das notas de hoje, por exemplo "O chat da empresa no
    celular: conversas, grupos, fotos e arquivos, com o aviso de mensagem nova.".
- [ ] **Step 4: Rode o que roda aqui**
  - `python3 -m unittest tests/smoke/test_chat_de_teste.py`;
  - os testes da JVM inteiros;
  - o `compileDebugAndroidTestKotlin`;
  - `python3 build/check_source_text.py`.

  Expected: PASS. O `ChatFlowTest` roda no CI depois do push, e o controlador confere.
- [ ] **Step 5: Commit**

  `test(android): o chat de ponta a ponta no emulador, com o servidor de teste; o roteiro e a privacidade do chat`
