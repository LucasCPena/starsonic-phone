# A localização do motorista, parte 2: o app do Android 0.2.1 — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o celular do motorista se liga ao chat da empresa com o código e manda a última posição ao servidor do chat 0.3.0. Ele só manda no expediente, só com a marca "Manda a localização" e sem pausa, e usa as telas do quadro aprovado.

**Architecture:**
- **A conta** ganha o nome.
- **O chat:**
  - um cliente HTTP pequeno, `chat/ChatApi.kt`, faz as quatro operações que o celular usa;
  - a ligação ao chat, `chat/ChatLinker.kt`, guarda a chave cifrada pelo Keystore.
- **A localização:**
  - as regras puras do envio ficam em `location/Envios.kt`;
  - o controlador, `location/LocationController.kt`, consulta o servidor, liga e desliga as posições e manda;
  - a posição vem do `LocationManager` do próprio Android, por `location/PositionSource.kt`.
- **O serviço do ramal (`SipService`):**
  - ganha o tipo `location` enquanto o celular localiza;
  - a notificação fixa ganha a linha "Localização ligada no expediente".
- **As telas:**
  - o item "Chat da empresa" das Configurações;
  - a tela que explica;
  - a seção "PARA A LOCALIZAÇÃO" das Permissões;
  - os avisos da faixa.

**Tech Stack:**
- Kotlin e Jetpack Compose;
- `minSdk` 28 e `targetSdk` 36;
- o `LocationManager` (com o `LocationManagerCompat` do `androidx.core`);
- o `HttpURLConnection` e o `org.json`;
- os testes de JVM (JUnit) e os testes no emulador (API 34, no `android.yml`);
- um servidor do chat de mentira em Python, para o emulador.

**Spec:** `docs/superpowers/specs/2026-12-01-starsonic-phone-localizacao-design.md`, aprovada em 01/12/2026 às 14:15. Seções 3.2, 4.1 a 4.3, 6.2, 7, 8 e 11.
- **O quadro** "Starsonic — localização", aprovado às 14:32, artboard "Android: o celular do motorista".
- **O contrato com o servidor:** `docs/chat-protocolo.md`, seções 1, 2 e 5 (`POST /api/v1/computadores` e `POST /api/v1/pessoas/eu`) e 13.

## Global Constraints

- **A versão:** este plano é o Android `0.2.1-rc.1`. *(Escolha do plano, como a spec deixou: a 0.3 está reservada para o QR code e a Google Play, e a 0.4 para o push.)* O número vai só no `android-release`; nada no código muda por causa dele.
- **Sem a biblioteca do Google Play:** a posição vem do `LocationManager` do Android. A rede é o `HttpURLConnection`, como o atualizador, e o JSON é o `org.json` do Android.
- **O endereço do chat** é o mesmo do Windows: `https://chat.starcloud-starsonic.com.br:8443`. Só o teste no emulador o troca, por um gancho de teste, para `http://10.0.2.2:<porta>`. O build de debug já deixa o HTTP sem TLS só para `10.0.2.2`.
- **O que o celular manda** (spec 3.2.2 e protocolo 13): `lat`, `lon`, `precisao` (em metros) e `idadeMs` (de 0 a 600000), ou `{"semLocalizacao": true}`. Nada mais: nem o endereço, nem a velocidade.
- **A posição nunca** vai para o log de diagnóstico, o logcat, uma mensagem de erro nem a tela.
  - O diagnóstico diz só se a localização está ligada, por que parou, e a hora da última posição mandada (spec 6.2).
  - Nenhum log leva a URL com a chave, nem o corpo de um pedido.
- **As regras de 4.2:**
  - no expediente, uma posição a cada 60 s;
  - o envio só quando o celular andou 50 m ou mais desde a última mandada, ou quando a última mandada tem 2 min;
  - sem fila: sem internet, guarda só a mais nova;
  - a consulta ao servidor ao abrir o app, ao se ligar ao chat, a cada hora e na hora do `muda`;
  - começa em até 5 min depois do início e para no fim, ou na hora em que o servidor recusa.
- **Só localiza com tudo junto:**
  - o celular ligado ao chat;
  - a conta entrada nele;
  - a localização da empresa ligada (`ligada`);
  - o expediente agora (`dentro`);
  - a pessoa marcada (`manda`) e sem pausa (`pausada` falso).
  - Faltando um, o GPS fica desligado para a localização.
- **A chave do aparelho** é guardada cifrada pelo Android Keystore, como a senha do ramal (`PasswordCipher`), com o alias `starsonic-chat`. O nome da empresa também fica no celular. **O código da empresa nunca é guardado.**
- **O motorista não desliga o celular do chat.** Não há botão para isso: quem tira é o técnico, pelo "×" da página de administração. Uma resposta `401 chave` quer dizer que o celular foi tirado: o app esquece a ligação.
- **Os textos do quadro valem letra por letra.** Cada task cita os seus. Os textos marcados *(do controlador)* não estão no quadro e são escolha deste plano.
- **O repositório é público:** nada de nomes, endereços ou códigos reais nos testes e nos documentos. Os nomes são os inventados do quadro: "Bruno Lima", "ACME Comércio Ltda", o ramal 2003 e o código `STAR-TEST-0001`.
- **Os testes nunca falam com o servidor do chat de verdade.**
- **Onde os testes rodam:**
  - os testes de JVM rodam com `gradle -p android testDebugUnitTest --tests '<classe>'`;
  - os testes no emulador rodam só no GitHub, no `android.yml` (API 34);
  - sem o Android SDK na máquina, o executor confere os testes de JVM pelo GitHub e diz isso no relatório.

## Review Focus

1. **O celular sem internet no meio do expediente.** Na volta, ele manda só a posição mais nova, uma vez, e nunca uma rajada que bata no limite de 10 por minuto do servidor. O teste está na Task 5.
2. **A conta muda no celular ligado** (o Editar para outro ramal, ou o Sair e o Entrar). Antes de mandar, o celular entra no chat como a pessoa nova, e a pessoa nova só manda se tiver a marca. O teste está na Task 3 e na Task 5.
3. **O técnico tira o celular do chat.** No `401 chave`:
   - o app esquece a ligação e desliga o GPS;
   - a notificação volta a ser só a do ramal;
   - o "Chat da empresa" volta à tela de ligar.
   - O teste está na Task 5.
4. **A permissão ou a localização do celular some no meio do expediente:** o "Permitir o tempo todo" tirado, ou a localização desligada.
   - O app manda `semLocalizacao`, no máximo a cada 2 min, e mostra o aviso da faixa.
   - O serviço continua no ar sem o tipo `location`, sem quebrar.
   - Os testes estão na Task 5 e na Task 6.
5. **O fim do expediente com o celular sem resposta do servidor** (sem rede ou dormindo). O celular para no `muda`, mesmo sem consultar, e um `409 foraDoExpediente` também o para na hora. O teste está na Task 4 e na Task 5.

---

### Task 1: O nome da conta

**Files:**
- Modify:
  - `android/app/src/main/java/br/com/starsonic/phone/data/AccountStore.kt`;
  - `login/LoginViewModel.kt` e `login/LoginScreen.kt`;
  - `settings/SettingsFormat.kt` e `settings/SettingsScreen.kt`.
- Test:
  - `android/app/src/test/java/br/com/starsonic/phone/data/PreferencesAccountStoreTest.kt`;
  - `login/LoginViewModelTest.kt`;
  - `settings/SettingsFormatTest.kt`.

**Interfaces:**
- Produces:
  - `data class Account(..., val nome: String = "")`. O `toString` continua sem a senha.
  - `PreferencesAccountStore` grava o nome na chave `"nome"`. Uma conta de antes, sem essa chave, volta com `""`.
  - `LoginState.nome` e `LoginViewModel.onNomeChange(value: String)`.
  - `fun accountTitle(account: Account): String` em `SettingsFormat.kt`: `"2003 · Bruno Lima"`, ou `"2003"` sem nome.

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testNomeGravadoEVolta()               // save(Account(..., nome = "Bruno Lima")) e load() devolve o nome
fun testContaAntigaSemNomeVoltaVazio()    // as preferências de antes, sem "nome": load().nome == ""
fun testNomeVaiParaAContaSemOsEspacos()   // onNomeChange("  Bruno Lima ") e submit: a conta gravada tem "Bruno Lima"
fun testNomeVazioVale()                   // nome "": a conta é gravada com ""
fun testNomeLongoDemaisRecusa()           // 81 pontos de código: a mensagem NOME_LONGO e nada é gravado
fun testEditarPreencheONome()             // com a conta gravada, o estado começa com o nome dela
fun testTituloDaConta()                   // accountTitle: "2003 · Bruno Lima"; sem nome, "2003"
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*AccountStore*' --tests '*LoginViewModel*' --tests '*SettingsFormat*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **A tela Entrar e o Editar** ganham o campo depois da Senha, com o rótulo `Nome da conta`, a ajuda `É o nome que a sua empresa vê no chat e no mapa.` e a tag `nome`.
  - **O campo é opcional,** como no Windows. Uma conta sem nome entra no chat com o ramal (Task 3).
  - **Um nome com mais de 80 pontos de código, ou com caracteres de controle,** é recusado com `NOME_LONGO = "Use até 80 caracteres no nome da conta."` *(do controlador)*.
  - **Nas Configurações,** a linha da conta usa `accountTitle` como título.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando. Esperado: o PASS, com a suíte de JVM inteira verde (`gradle -p android testDebugUnitTest`).

- [ ] **Step 5: Commit:** `feat(android): o nome da conta`

---

### Task 2: O cliente do chat

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/chat/ChatApi.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/chat/HttpChatApiTest.kt`, com servidores HTTP locais do JDK (`com.sun.net.httpserver`), como `HttpUpdateNetworkTest`.

**Interfaces:**
- Produces:
```kotlin
const val ENDERECO_DO_CHAT = "https://chat.starcloud-starsonic.com.br:8443"
data class Ligacao(val chave: String, val empresa: String)
data class Turno(val inicio: String, val fim: String)                 // "08:00"
data class Expediente(val fuso: String, val dias: List<Turno?>)       // 7 itens; o índice 0 é o domingo
data class EstadoDoChat(val ligada: Boolean, val expediente: Expediente?, val dentro: Boolean,
                        val muda: Long?, val manda: Boolean, val pausada: Boolean)
sealed interface Envio {
    data class Posicao(val lat: Double, val lon: Double, val precisao: Double, val idadeMs: Long) : Envio
    data object SemLocalizacao : Envio
}
sealed interface Resposta<out T> {
    data class Ok<T>(val valor: T) : Resposta<T>
    data class Recusa(val status: Int, val erro: String) : Resposta<Nothing>   // erro: o "erro" do corpo, ou ""
    data object SemRede : Resposta<Nothing>                                    // falha de rede, tempo, TLS
}
interface ChatApi {
    fun ligar(codigo: String, aparelho: String): Resposta<Ligacao>            // POST /api/v1/computadores, "tipo": "celular"
    fun entrar(chave: String, ramal: String, nome: String): Resposta<Unit>    // POST /api/v1/pessoas/eu
    fun localizacao(chave: String): Resposta<EstadoDoChat>                    // GET /api/v1/localizacao
    fun mandar(chave: String, envio: Envio): Resposta<Unit>                   // PUT /api/v1/localizacao/posicao
}
class HttpChatApi(private val base: () -> String, private val userAgent: String) : ChatApi
```

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testLigarMandaOTipoCelular()      // corpo {"codigo","computador","tipo":"celular"}; 201 {"chave","empresa":{"nome"}} → Ok(Ligacao)
fun testEntrarComAChave()             // "Authorization: Bearer <chave>"; corpo {"ramal","nome"}; 200 → Ok
fun testLocalizacaoLeOEstado()        // os seis campos; expediente com os 7 dias (null e {inicio,fim}); muda em ms
fun testLocalizacaoDesligada()        // "expediente": null e "muda": null → null nos dois
fun testMandarPosicao()               // PUT com lat, lon, precisao e idadeMs como números; 204 → Ok
fun testMandarSemLocalizacao()        // o corpo é exatamente {"semLocalizacao":true}
fun testRecusaTrazOCodigo()           // 409 {"erro":"pausada"} → Recusa(409, "pausada"); 401 sem corpo → Recusa(401, "")
fun testSemRede()                     // porta fechada, ou servidor que não responde em 15 s → SemRede
fun testErroNaoTemOEndereco()         // nenhuma exceção ou texto devolvido contém o endereço, a chave ou o corpo
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*HttpChatApi*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente `HttpChatApi`.**
  - **Os tempos:** 15 s para conectar e 15 s para ler.
  - **O corpo:** em JSON UTF-8, com `Content-Type: application/json`. A resposta é lida até 64 KiB.
  - **O `User-Agent`** é o `App.USER_AGENT`.
  - **O `base()`** é lido a cada pedido, para o gancho de teste do emulador.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): o cliente do chat para a localização`

---

### Task 3: A ligação ao chat

**Files:**
- Create:
  - `android/app/src/main/java/br/com/starsonic/phone/chat/ChatStore.kt`;
  - `chat/ChatLinker.kt`.
- Test: `android/app/src/test/java/br/com/starsonic/phone/chat/ChatStoreTest.kt` e `chat/ChatLinkerTest.kt`.

**Interfaces:**
- Consumes: a Task 1 (`Account.nome`) e a Task 2 (`ChatApi`).
- Produces:
```kotlin
data class ChatLink(val chave: String, val empresa: String, val entrouComo: String?)   // entrouComo: "<ramal>\n<nome>"
interface ChatStore { fun load(): ChatLink?; fun save(link: ChatLink); fun clear() }
class PreferencesChatStore(preferences: SharedPreferences, cipher: PasswordSeal = PasswordCipher(alias = "starsonic-chat")) : ChatStore
fun nomeNoChat(account: Account): String     // nome sem as pontas, ou o ramal; até 80 pontos de código
sealed interface ResultadoDaLigacao {
    data class Ligado(val empresa: String) : ResultadoDaLigacao
    data class Erro(val mensagem: String) : ResultadoDaLigacao
}
class ChatLinker(api: ChatApi, store: ChatStore, accounts: AccountStore, aparelho: () -> String) {
    fun ligar(codigo: String, nomeQueFaltava: String?): ResultadoDaLigacao   // fora da thread principal
    fun entrarSePreciso(): Entrada                                            // Entrada: JaEstava, Entrou, SemLigacao, Tirado, SemRede
}
```

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testChaveCifrada()                     // ChatStoreTest: as preferências não têm a chave em claro; load() a devolve
fun testLigarGuardaEEntra()                // a api recebe o tipo celular e o nome do aparelho; o store fica com chave, empresa e entrouComo
fun testCodigoNuncaGuardado()              // depois de ligar, nenhum valor das preferências contém o código
fun testCodigoErrado()                     // Recusa(404, "codigo") → Erro(CODIGO_ERRADO); nada guardado
fun testTentativasDemais()                 // Recusa(429, "tentativas") → Erro(TENTATIVAS)
fun testSemRedeAoLigar()                   // SemRede → Erro(SEM_REDE)
fun testContaSemNomePedeONome()            // conta sem nome e nomeQueFaltava vazio → Erro(FALTA_O_NOME); nada chamado
fun testNomeQueFaltavaVaiParaAConta()      // nomeQueFaltava "Bruno Lima" → a conta gravada ganha o nome, e o chat recebe ele
fun testContaMudouEntraDeNovo()            // entrouComo de 2001; a conta agora é 2003 → POST /pessoas/eu com 2003, uma vez (Review Focus 2)
fun testCelularTiradoEsqueceALigacao()     // entrarSePreciso recebe Recusa(401, "chave") → Tirado, e o store fica vazio (Review Focus 3)
fun testSemNomeEntraComORamal()            // nomeNoChat(conta sem nome) == ramal; um nome de 90 vira os 80 primeiros pontos de código
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*ChatStore*' --tests '*ChatLinker*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **As mensagens** *(do controlador)*:
    - `CODIGO_ERRADO = "Esse código não existe. Confira o código que a Starsonic passou."`
    - `TENTATIVAS = "Muitas tentativas erradas. Espere uma hora e tente de novo."`
    - `SEM_REDE = "Sem internet. Confira a conexão e tente de novo."`
    - `FALTA_O_NOME = "Escreva o nome da conta."`
    - qualquer outra falha: `NAO_LIGOU = "Não deu para ligar ao chat. Tente de novo."`
  - **O código** vai como foi digitado, sem as pontas. O servidor o normaliza.
  - **A ordem:**
    1. a ligação (`POST /computadores`);
    2. a gravação de `ChatLink(chave, empresa, null)`;
    3. o `entrar`.
    - Se o `entrar` falha por rede, a ligação fica, e o `entrarSePreciso` tenta de novo na próxima consulta.
  - **O nome do aparelho** (`aparelho`, dado pelo App) é:
    - o `Settings.Global.DEVICE_NAME`;
    - ou, sem ele, `"<Build.MANUFACTURER> <Build.MODEL>"`;
    - sem as pontas, com até 64 pontos de código.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): a ligação do celular ao chat da empresa`

---

### Task 4: As regras do envio

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/location/Envios.kt` (só regras, sem Android).
- Test: `android/app/src/test/java/br/com/starsonic/phone/location/EnviosTest.kt`

**Interfaces:**
- Consumes: a Task 2 (`EstadoDoChat`, `Resposta`).
- Produces:
```kotlin
object Envios {
    const val PERIODO = 60_000L                 // uma posição por minuto
    const val DISTANCIA_METROS = 50.0
    const val IDADE_DO_ULTIMO = 120_000L        // 2 min: manda mesmo parado
    const val CONSULTA = 3_600_000L             // a consulta de cada hora
    const val MARGEM_DO_MUDA = 5_000L           // consulta 5 s depois do muda
    const val POSICAO_MAIS_VELHA = 600_000L     // o limite do idadeMs no servidor
}
data class Mandado(val em: Long, val lat: Double, val lon: Double)
fun localiza(estado: EstadoDoChat?, ligadoAoChat: Boolean): Boolean   // ligadoAoChat && ligada && dentro && manda && !pausada
fun deveMandar(ultimo: Mandado?, lat: Double, lon: Double, agora: Long): Boolean
fun distanciaEmMetros(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double   // haversine, raio 6.371.000 m
fun proximaConsulta(agora: Long, muda: Long?): Long   // o menor entre agora + CONSULTA e muda + MARGEM_DO_MUDA (só se muda > agora)
sealed interface Reacao { data object Segue; data object Para; data object Reentra; data object Tirado; data object Espera; data object Descarta }
fun reacaoA(resposta: Resposta<Unit>): Reacao
fun estadoDepoisDe(estado: EstadoDoChat, recusa: Resposta.Recusa): EstadoDoChat
```

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testLocalizaSoComTudo()           // cada uma das cinco condições falsa sozinha → false; todas → true
fun testPrimeiraVaiSempre()           // deveMandar(null, ...) == true
fun testCinquentaMetros()             // 49 m e 30 s depois do último → false; 50 m → true
fun testDoisMinutos()                 // parado: 119.999 ms → false; 120.000 ms → true
fun testDistancia()                   // (-23.5505, -46.6333) até (-23.5505, -46.6328): 51 m ± 1
fun testProximaConsulta()             // muda daqui a 10 min → muda + 5 s; muda daqui a 3 h → agora + 1 h; muda null → agora + 1 h
fun testRecusas()                     // 409 desligada, naoManda, pausada, foraDoExpediente → Para; 409 pessoa → Reentra;
                                      // 401 chave → Tirado; 429 → Espera; 400 → Descarta; SemRede → Espera; Ok → Segue
fun testEstadoDepoisDaRecusa()        // pausada → pausada = true; foraDoExpediente → dentro = false;
                                      // naoManda → manda = false; desligada → ligada = false
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*EnviosTest*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.** Só funções puras, sem relógio e sem Android.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): as regras do envio da posição`

---

### Task 5: A posição e o controlador

**Files:**
- Create:
  - `android/app/src/main/java/br/com/starsonic/phone/location/PositionSource.kt`;
  - `location/LocationController.kt`.
- Modify: `App.kt` (o `location`, o `chatStore`, o `chatLinker` e o gancho de teste `useTestChat(url)`).
- Test: `android/app/src/test/java/br/com/starsonic/phone/location/LocationControllerTest.kt`, com fakes do relógio (`Clock`), da `ChatApi`, da posição e do acesso.

**Interfaces:**
- Consumes: as Tasks 2 a 4, e o `Clock` de `core/Clock.kt`.
- Produces:
```kotlin
data class Fix(val lat: Double, val lon: Double, val precisao: Double, val idadeMs: Long)
interface PositionSource { fun current(done: (Fix?) -> Unit) }   // null: sem posição em 30 s
interface LocationAccess { fun precisa(): Boolean; fun tempoTodo(): Boolean; fun ligadaNoCelular(): Boolean }
class AndroidPositionSource(context: Context) : PositionSource
class AndroidLocationAccess(context: Context) : LocationAccess
data class LocationUi(
    val empresa: String? = null, val expediente: Expediente? = null,
    val ligada: Boolean = false, val manda: Boolean = false, val pausada: Boolean = false,
    val localizando: Boolean = false,             // o GPS está nas posições agora
    val faltaPrecisa: Boolean = false, val faltaTempoTodo: Boolean = false, val desligadaNoCelular: Boolean = false,
)
class LocationController(api: ChatApi, linker: ChatLinker, store: ChatStore, accounts: AccountStore,
                         source: PositionSource, access: LocationAccess, clock: Clock, note: (String) -> Unit) {
    val ui: StateFlow<LocationUi>
    fun start(); fun stop()
    fun consultarAgora()     // ao abrir o app e depois de ligar ao chat
}
```

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testConsultaAoComecar()               // start: entrarSePreciso, GET /localizacao, a ui com empresa, expediente e marcas
fun testLocalizaNoExpediente()            // dentro, manda, sem pausa: uma posição a cada 60 s; a primeira é mandada
fun testNaoLocalizaSemAMarca()            // manda = false: nenhuma chamada à posição, em 10 min de relógio
fun testPausaParaOGps()                   // a resposta 409 pausada: a ui fica pausada e nenhuma posição é pedida até a consulta seguinte
fun testRetomarNaConsultaSeguinte()       // depois da pausa, a consulta da hora diz pausada = false: volta a localizar
fun testParaNoMudaSemResposta()           // o relógio passa do muda, sem rede: para de pedir posições (Review Focus 5)
fun testForaDoExpedientePara()            // 409 foraDoExpediente: para na hora (Review Focus 5)
fun testSemRedeMandaSoAMaisNova()         // 5 min sem rede, 5 posições; na volta, um PUT só, com a mais nova (Review Focus 1)
fun testTrocaDeContaEntraDeNovo()         // a conta muda: o próximo envio vem depois de um POST /pessoas/eu com o ramal novo (Review Focus 2)
fun testCelularTiradoEsqueceALigacao()    // 401 chave: o store vazio, localizando = false, empresa = null (Review Focus 3)
fun testSemPermissaoMandaSemLocalizacao() // sem tempoTodo: semLocalizacao a cada 2 min, nunca uma posição; faltaTempoTodo = true (Review Focus 4)
fun testDiagnosticoSemPosicao()           // nenhuma linha de note contém os dígitos da latitude, da longitude ou da precisão
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*LocationController*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **A thread:** tudo roda numa thread só, a do `Clock`. A volta da posição pula para ela.
  - **As consultas** seguem `proximaConsulta`. No `muda`, o controlador para antes de consultar.
  - **O `semLocalizacao`** vai no lugar da posição quando falta a permissão, o tempo todo, ou a localização do celular. Ele vai no máximo a cada 2 min, e só com as cinco condições de `localiza`.
  - **O diagnóstico**, sempre sem a posição:
    - `localização: ligada no expediente`;
    - `localização: parada (fora do expediente | pausada | sem a marca | desligada na empresa | celular tirado do chat | sem permissão)`;
    - `localização: posição mandada às HH:MM:SS`.
  - **`AndroidPositionSource`:**
    - usa o `LocationManagerCompat.getCurrentLocation`, do `androidx.core` que o app já tem;
    - o provedor é o primeiro que existe e está ligado, nesta ordem: o `fused` (Android 12 ou mais novo), o `gps` e o `network`;
    - o tempo é de 30 s;
    - o `idadeMs` vem do `elapsedRealtimeNanos` da posição;
    - uma posição com mais de 600.000 ms não é mandada.
  - **`AndroidLocationAccess`:**
    - no Android 9, que não tem a permissão separada, `tempoTodo()` é o mesmo que `precisa()`;
    - `ligadaNoCelular()` é o `LocationManagerCompat.isLocationEnabled`.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): o controlador da localização`

---

### Task 6: O serviço e a notificação

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/service/ForegroundTypes.kt`, com os tipos do serviço numa função pura.
- Modify:
  - `service/SipService.kt`;
  - `service/ConnectionNotice.kt`;
  - `service/KeepAwake.kt`;
  - `AndroidManifest.xml`;
  - `main/MainActivity.kt`: o `consultarAgora` ao abrir.
- Test:
  - `android/app/src/test/java/br/com/starsonic/phone/service/ForegroundTypesTest.kt`;
  - `ConnectionNoticeTest.kt` e `KeepAwakeTest.kt`.

**Interfaces:**
- Consumes: a Task 5 (`LocationController.ui`, `localizando`).
- Produces:
  - **`fun foregroundTypes(sdk: Int, call: Boolean, microphone: Boolean, location: Boolean): List<Int>`:**
    - devolve os mesmos tipos de hoje, mais o `FOREGROUND_SERVICE_TYPE_LOCATION` (8) quando `location` e `sdk >= 29`;
    - cada lista termina numa opção sem o `location`, que o serviço usa se o Android recusar.
  - **A notificação fixa** leva o título de sempre e, enquanto `localizando`, o texto `Localização ligada no expediente` (do quadro).
  - **O `ConnectionNotice`** trata o par (título, texto) como um aviso só, na ordem de hoje (R23).
  - **`KeepAwake.setLocating(on: Boolean)`** segura o processador enquanto o celular localiza, mesmo sem os motivos do registro.

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testTiposComALocalizacao()        // sdk 34, sem ligação, location: [SPECIAL_USE or LOCATION, SPECIAL_USE]
fun testTiposAntesDo29()              // sdk 28, location: nenhum tipo novo (a lista de hoje)
fun testTiposNaLigacao()              // sdk 34, ligação, microfone, location: cada opção de hoje, com e depois sem LOCATION
fun testTextoNovoEhUmAvisoNovo()      // ConnectionNoticeTest: o mesmo título com o texto que muda vai na ordem, como um título novo
fun testLocalizandoSeguraOProcessador() // KeepAwakeTest: sem conta e sem rede, setLocating(true) prende; false solta
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*ForegroundTypes*' --tests '*ConnectionNotice*' --tests '*KeepAwake*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **O manifesto** ganha:
    - `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` e `FOREGROUND_SERVICE_LOCATION`;
    - o `location` no `foregroundServiceType` do `SipService`.
  - **O serviço** volta a entrar em primeiro plano quando `localizando` muda, com os tipos de `foregroundTypes`.
    - Um `SecurityException` no tipo `location` cai na opção sem ele, como hoje, e anota no diagnóstico.
    - O controlador vê a posição falhar e manda `semLocalizacao` (Review Focus 4).
  - **O `start` e o `stop` do controlador** acompanham o `onCreate` e o `onDestroy` do serviço. O `MainActivity` chama `consultarAgora` no `onStart`.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): o serviço do ramal localiza no expediente`

---

### Task 7: O Chat da empresa, nas Configurações

**Files:**
- Create:
  - `android/app/src/main/java/br/com/starsonic/phone/settings/CompanyChatScreen.kt`;
  - `location/ExpedienteFormat.kt`.
- Modify: `settings/SettingsScreen.kt`, `settings/SettingsFormat.kt` e `main/MainActivity.kt` (a rota da tela nova).
- Test: `android/app/src/test/java/br/com/starsonic/phone/location/ExpedienteFormatTest.kt` e `settings/SettingsFormatTest.kt`.

**Interfaces:**
- Consumes: a Task 3 (`ChatLinker`, `ChatStore`) e a Task 5 (`LocationUi`).
- Produces:
  - `fun textoDoExpediente(e: Expediente): String`, por exemplo `"de segunda a sexta, das 8:00 às 18:00"`;
  - `fun linhasDoChat(ui: LocationUi): List<String>`, as linhas do item nas Configurações.

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testSegundaASexta()      // seg a sex 08:00-18:00 → "de segunda a sexta, das 8:00 às 18:00"
fun testUmDia()              // só sábado 08:00-12:00 → "no sábado, das 8:00 às 12:00"; só segunda → "na segunda, ..."
fun testDoisDias()           // segunda e terça iguais → "na segunda e na terça, das 8:00 às 18:00"
fun testViraAMeiaNoite()     // segunda 22:00-06:00 → "na segunda, das 22:00 às 6:00"
fun testDoisGrupos()         // seg a sex 08:00-18:00 e sábado 08:00-12:00 → os dois, juntos por "; ", da segunda ao domingo
fun testTodosOsDias()        // os sete iguais → "todos os dias, das 8:00 às 18:00"
fun testLinhasDoChat()       // ligado, manda, ligada: ["Ligado ao chat da ACME Comércio Ltda.",
                             //   "Localização no expediente: de segunda a sexta, das 8:00 às 18:00."];
                             // pausada: a segunda linha é "Localização pausada pela empresa.";
                             // sem a marca: só a primeira; sem ligação: ["Este celular não está ligado ao chat."]
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*ExpedienteFormat*' --tests '*SettingsFormat*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **A ordem dos dias:** da segunda ao domingo. Os dias seguidos com o mesmo turno viram um grupo:
    - de três dias ou mais, `de <primeiro> a <último>`;
    - de dois, `na segunda e na terça`;
    - de um, `na segunda`, `no sábado` ou `no domingo`.
  - **A hora** sai sem o zero da frente: `8:00`.
  - **O item `Chat da empresa`** vai logo abaixo da conta, nas Configurações, com as `linhasDoChat`. A frase `Este celular não está ligado ao chat.` é *(do controlador)*.
  - **A tela, sem a ligação** (os textos do quadro):
    - o título `Chat da empresa`;
    - o texto `Ligue este celular ao chat da sua empresa com o código que a Starsonic passou.`;
    - o campo `Código da empresa`;
    - a ajuda `O código não fica guardado no celular. Para tirar o celular do chat, fale com a Starsonic.`;
    - o botão `Ligar ao chat`, desligado enquanto liga.
  - **Uma conta sem nome** ganha, antes do botão, o campo `Nome da conta`, com a ajuda `É o nome que a sua empresa vê no chat e no mapa.`
  - **Os erros** são as mensagens da Task 3.
  - **Depois de ligar:** a tela mostra as `linhasDoChat` e a frase `Para tirar o celular do chat, fale com a Starsonic.`, e chama `consultarAgora`.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): o Chat da empresa nas Configurações`

---

### Task 8: A explicação, as Permissões e a faixa

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/location/ExplainScreen.kt`
- Modify:
  - `permissions/Banners.kt`;
  - `permissions/PermissionsScreen.kt`;
  - `permissions/Grants.kt`;
  - `main/MainActivity.kt`: a explicação na primeira vez.
- Test: `android/app/src/test/java/br/com/starsonic/phone/permissions/BannersTest.kt`

**Interfaces:**
- Consumes: a Task 5 (`LocationUi`) e a Task 7 (`textoDoExpediente`).
- Produces:
  - **Os novos `Banner`** *(do controlador)*:
    - `LOCATION_PRECISE("Permita a localização precisa para mandar a posição no expediente.")`;
    - `LOCATION_ALWAYS("Permita a localização o tempo todo para mandar a posição com o app fechado.")`;
    - `LOCATION_OFF("Ligue a localização do celular para mandar a posição no expediente.")`.
  - **`Banners.missing(...)`** ganha `sends: Boolean` e os três valores do `LocationUi`. Os avisos da localização vêm depois dos das ligações, e só com `sends`.

- [ ] **Step 1: Escreva os testes que falham**

```kotlin
fun testAvisosDaLocalizacaoSoParaQuemManda()   // sends = false: nenhum aviso da localização, mesmo sem permissão
fun testOrdemDosAvisos()                       // tudo faltando: os quatro das ligações e depois PRECISE, ALWAYS, OFF
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `gradle -p android testDebugUnitTest --tests '*BannersTest*'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **A explicação** (os textos do quadro):
    - o título `A sua empresa ligou a localização`;
    - os quatro itens:
      - `No expediente, <textoDoExpediente>, este celular manda onde ele está a cada minuto ou dois, também com o app fechado.`
      - `Os gerentes da <empresa> veem a posição num mapa, no PC.`
      - `Fora do expediente, o celular não manda nada.`
      - `A Starsonic guarda só a última posição e a apaga no fim do expediente.`
    - a frase `Para isso, o Android vai pedir a sua permissão para usar a localização, também com o app fechado.`;
    - o botão `Continuar`, que abre as Permissões.
  - **Quando a explicação aparece:** ela abre uma vez, na primeira vez em que o app abre com `manda` e `ligada`. A marca "vista" fica nas preferências da ligação e sai junto com ela. Isso segue o "aviso em destaque" da Google Play: a explicação vem antes do pedido do Android.
  - **As Permissões ganham a seção `PARA A LOCALIZAÇÃO`,** só com `manda` e `ligada`, depois de `PARA AS LIGAÇÕES CHEGAREM`. Ela tem duas linhas:
    - `Localização precisa`, com `Para o mapa mostrar a rua em que o celular está.` e o botão `Permitir`, que pede `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION`;
    - `Localização o tempo todo`, com `Nos ajustes do Android, escolha "Permitir o tempo todo".` e o botão `Abrir ajustes`.
      - No Android 10, o botão pede `ACCESS_BACKGROUND_LOCATION`.
      - No 11 ou mais novo, ele faz esse pedido, que leva aos ajustes.
      - No 9, a linha aparece como `Permitida` quando a precisa foi dada.
  - **Cada linha dada** mostra `Permitida`, como as das ligações.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte de JVM inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(android): a explicação, as permissões e os avisos da localização`

---

### Task 9: O teste no emulador

**Files:**
- Create:
  - `tests/smoke/fake_chat.py`;
  - `tests/smoke/test_fake_chat.py`;
  - `android/app/src/androidTest/java/br/com/starsonic/phone/LocationFlowTest.kt`.
- Modify: `.github/workflows/android.yml`. Ele roda o `test_fake_chat.py`, sobe o `fake_chat.py` como o `fake_registrar.py` e roda o `LocationFlowTest` com `-e chat http://10.0.2.2:8090`. Os dois arquivos novos entram nos `paths`.

**Interfaces:**
- Consumes: todas as tasks, e o `useTestChat(url)` da Task 5.
- Produces: `fake_chat.py --host 0.0.0.0 --port 8090`.
  - **O que ele responde, do protocolo 13:**
    - o `POST /api/v1/computadores`, que aceita o código `STAR-TEST-0001` e a empresa `ACME Comércio Ltda`;
    - o `POST /api/v1/pessoas/eu`;
    - o `GET /api/v1/localizacao`;
    - o `PUT /api/v1/localizacao/posicao`.
  - **A rota de controle `/controle`:**
    - o `POST` define `ligada`, `dentro`, `manda`, `pausada`, `muda` e a resposta do próximo PUT (204 ou `409 pausada`);
    - o `GET` devolve os corpos dos PUTs recebidos.

- [ ] **Step 1: Escreva os testes**

```python
def test_liga_e_entra(self):        # o código certo → 201 com a chave; o errado → 404 codigo; sem chave nas outras rotas → 401 chave
def test_guarda_os_puts(self):      # um PUT aparece no GET /controle; o controle troca a resposta para 409 pausada
```

```kotlin
fun testLigaLocalizaEPausa()
// 1. Permissões precisa e tempo todo dadas pelo UiAutomation; mock location liberado pelo appops;
//    um provedor de teste do gps com (-23.5505, -46.6333).
// 2. Configurações → Chat da empresa → o código STAR-TEST-0001 → Ligar ao chat → "Ligado ao chat da ACME Comércio Ltda."
// 3. A explicação aparece → Continuar → as Permissões mostram "PARA A LOCALIZAÇÃO".
// 4. Em até 90 s, o fake recebeu um PUT com lat e lon a menos de 0,001 da posição de teste,
//    e a notificação fixa tem o texto "Localização ligada no expediente".
// 5. O fake passa a responder 409 pausada: em até 90 s, as Configurações dizem "Localização pausada pela empresa."
//    e a notificação perde o texto da localização.
```

- [ ] **Step 2: Rode os testes do Python.** Comando: `python3 -m unittest tests/smoke/test_fake_chat.py`. Esperado: o PASS.

- [ ] **Step 3: Rode no GitHub.** O `android.yml` roda o `LocationFlowTest` no emulador. Esperado: o PASS. O executor confere a execução do commit.

- [ ] **Step 4: Commit:** `test(android): a localização no emulador, com um chat de mentira`

---

### Task 10: Os documentos

**Files:**
- Create: `docs/privacidade-android-localizacao.md`, no formato de `docs/privacidade-android-0.2.md`.
- Modify:
  - `docs/teste-manual-android.md`: a seção nova `18. A localização (0.2.1-rc.1)` e as linhas dela nos critérios;
  - `docs/privacidade-localizacao.md`: a linha que diz que o Android "terá" a nota dele passa a apontar para o arquivo novo.

- [ ] **Step 1: A nota de privacidade do Android.**
  - **O que o app passa a acessar:** a localização precisa e a localização com o app fechado, e o serviço em primeiro plano do tipo `location`.
  - **Quando:** só no expediente da empresa, só com a marca e sem pausa.
  - **O que vai ao servidor:** a latitude, a longitude, a precisão e a idade da posição. Nada mais.
  - **Quem vê:** só os PCs marcados da empresa.
  - **Quanto tempo fica:** só a última posição, só na memória do servidor, apagada no fim do expediente.
  - **Como parar,** como na spec, seção 7:
    - a empresa pede à Starsonic;
    - o gerente pausa;
    - o motorista pode tirar a permissão no Android, e o gerente então vê `localização desligada no celular`.
  - **Para as lojas:** a declaração da Google Play sobre a localização com o app fechado, com o vídeo. A tela que explica já segue o "aviso em destaque".

- [ ] **Step 2: O roteiro, seção 18.**
  - Com um celular de verdade andando:
    - ligar ao chat com o código;
    - a explicação e as permissões;
    - a notificação no expediente;
    - uma posição a cada minuto ou dois no mapa, conferida pela lista do servidor;
    - parado, uma a cada 2 min;
    - fora do expediente, nada;
    - a pausa e o retomar;
    - a troca de conta;
    - o celular tirado pelo técnico;
    - a permissão tirada.
  - E o diagnóstico, que nunca traz a posição.

- [ ] **Step 3: Confira e faça o commit.** Comando: `python3 build/check_source_text.py`. Esperado: `ok`. O commit é `docs(android): a localização na privacidade e no roteiro`.
