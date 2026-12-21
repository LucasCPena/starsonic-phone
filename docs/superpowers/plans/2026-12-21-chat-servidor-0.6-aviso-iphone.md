# Servidor do chat 0.6.0: a origem do iPhone e o aviso pela Apple — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o servidor do chat aceita o app do iPhone como origem e manda, pela Apple, o aviso de mensagem nova, o número de não lidas e o aviso do computador novo aos iPhones registrados, com o nome e o texto cifrados.

**Architecture:** um pacote novo, `internal/aviso`, faz o conteúdo (a cifra e o corpo do pedido) e o envio à Apple (o token JWT, a fila e as tentativas). O banco guarda o registro de cada iPhone (migração 0006). A API ganha as rotas do registro e uma fila própria que, fora do caminho do pedido, monta os envios da mensagem, do lido e do computador novo. O `servidor` lê o `apple.json` ao lado do `config.json` e liga tudo.

**Tech Stack:** Go 1.26 (biblioteca padrão: `crypto/aes`, `crypto/cipher`, `crypto/ecdsa`, `crypto/x509`, `net/http` com HTTP/2), SQLite (`modernc.org/sqlite`), os testes do Go com `httptest` (o servidor TLS com HTTP/2 faz a Apple falsa).

**Spec:** `docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md` (seções 4.3, 6.1, 7 e 8), com o contrato da API em `docs/chat-protocolo.md`.

## Global Constraints

- Nenhuma dependência nova no `go.mod`: tudo com a biblioteca padrão.
- A origem do app do iPhone é `starsonic-app://app`. Ela entra na lista padrão, ao lado de `https://app.starsonic.local`; uma lista `"origens"` da configuração continua trocando a padrão inteira, como hoje.
- O tópico da Apple é `br.com.starsonic.phone`. Os endereços da Apple: `https://api.push.apple.com` (produção) e `https://api.sandbox.push.apple.com` (teste), no caminho `/3/device/<token>`.
- O registro: `PUT /api/v1/computadores/eu/aviso` com `{"token": "<hex>", "ambiente": "producao" | "teste", "chave": "<base64 de 32 bytes>", "naoPerturbe": false}`, e `DELETE /api/v1/computadores/eu/aviso`. Só para celular; um computador recebe `403 proibido`.
- O texto que não diz nada: título `Chat`, texto `Nova mensagem`. No computador novo, o texto às claras é `Seu chat entrou em outro computador`.
- Os textos cifrados são os do aviso do PC (`windows/ui/src/chat/formato.ts` e `textos.ts`): o título é o nome de quem escreveu e, no grupo, `<nome> no <grupo>`; o texto é o começo da mensagem (120 pontos de código, com `…` quando corta), `Foto`, ou `Arquivo: <nome>` (o nome sem as marcas de direção); o do computador novo é `Seu chat entrou em outro computador: <nome do computador>`, com o título `Chat`.
- A cifra: AES-256-GCM, a chave do aviso do aparelho (32 bytes), um nonce novo de 12 bytes a cada envio, sem dados adicionais; o cifrado é o base64 padrão (com `=`) de `nonce || texto cifrado || marca`; o que vai cifrado é o JSON `{"titulo": "…", "texto": "…"}`.
- O corpo do pedido à Apple tem no máximo 4.096 bytes.
- Os avisos nunca atrasam a resposta do pedido nem os eventos do WebSocket.
- Os logs nunca levam o token, a chave do aviso, a chave da Apple, o texto de uma mensagem nem um nome: só ids, contagens, o status e o motivo que a Apple deu.
- Os avisos de grupo (`tipo` `aviso`) não avisam, como no PC.
- Sem o `apple.json`, o servidor não manda aviso nenhum e funciona como hoje.

## Review Focus

1. **Um grupo grande:** uma mensagem num grupo de 200 pessoas responde tão rápido quanto antes, e os avisos de duas mensagens seguidas saem na ordem delas (a de depois nunca é trocada pela de antes no iPhone).
2. **O iPhone que trocou de pessoa:** depois de outra pessoa entrar no mesmo celular, as mensagens da pessoa anterior não avisam nele.
3. **O mesmo token em dois aparelhos** (o app reinstalado e ligado de novo ao chat): só o aparelho mais novo recebe; o antigo não avisa em dobro nem com a pessoa errada.
4. **Os maiores textos:** um nome de 80 caracteres, um grupo de 60 e uma mensagem de 4.000 (com emoji) cabem nos 4.096 bytes da Apple.
5. **Nenhum segredo no log,** em nenhum caminho, também nos de erro: nem o token, nem as chaves, nem o texto, nem um nome.

---

### Task 1: A origem do app do iPhone

**Files:**
- Modify: `chat-servidor/internal/api/api.go` (a constante e a lista padrão)
- Modify: `chat-servidor/internal/servidor/config.go` (a lista padrão do `LerConfig`)
- Create: `chat-servidor/internal/api/origem_iphone_test.go`
- Modify: `chat-servidor/internal/servidor/config_test.go`

**Interfaces:**
- Produces: `const api.OrigemIphone = "starsonic-app://app"` e `func api.OrigensPadrao() []string`, que devolve uma cópia nova de `[]string{OrigemPadrao, OrigemIphone}`. O `api.Novo` (sem `Deps.Origens`) e o `servidor.LerConfig` (sem `"origens"`) passam a usar essa lista.

- [ ] **Step 1: Write the failing tests**

```go
// origem_iphone_test.go (package api_test)
func TestOrigemIphone_CORS(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME")
	chave, _ := a.LigarComPessoa(e, "2001", "Ana")
	req, _ := http.NewRequest("GET", a.Servidor.URL+"/api/v1/conversas", nil)
	req.Header.Set("Authorization", "Bearer "+chave)
	req.Header.Set("Origin", "starsonic-app://app")
	resp, err := http.DefaultClient.Do(req)
	// resp.StatusCode == 200 e resp.Header.Get("Access-Control-Allow-Origin") == "starsonic-app://app"
}

func TestOrigemIphone_WebSocket(t *testing.T) {
	// a.Discar(a.Bilhete(chave), "starsonic-app://app") abre (sem erro, resp.StatusCode 101)
}

func TestOrigemIphone_ForaComOrigensDaConfiguracao(t *testing.T) {
	// api.Novo com Deps.Origens = []string{"http://127.0.0.1:5173"}: o OPTIONS com a Origin starsonic-app://app
	// volta sem o Access-Control-Allow-Origin
}

// config_test.go
func TestLerConfig_OrigensPadraoTemOIphone(t *testing.T) {
	// um config.json sem "origens": c.Origens == []string{"https://app.starsonic.local", "starsonic-app://app"}
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/api ./internal/servidor -run 'OrigemIphone|OrigensPadraoTemOIphone' -v`
Expected: FAIL (o `Access-Control-Allow-Origin` vazio, o WebSocket recusado e a lista com uma origem só).

- [ ] **Step 3: Implement `OrigemIphone` and `OrigensPadrao()` in `internal/api/api.go`, and use them in `api.Novo` and `servidor.LerConfig`**

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test ./... 2>&1 | tail -20`
Expected: PASS em todos os pacotes.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/api chat-servidor/internal/servidor
git commit -m "feat(chat): o servidor aceita a origem do app do iPhone"
```

### Task 2: O conteúdo do aviso (a cifra e o corpo)

**Files:**
- Create: `chat-servidor/internal/aviso/cifra.go`
- Create: `chat-servidor/internal/aviso/corpo.go`
- Create: `chat-servidor/internal/aviso/cifra_test.go`
- Create: `chat-servidor/internal/aviso/corpo_test.go`
- Create: `chat-servidor/internal/aviso/testdata/vetor.json`

**Interfaces:**
- Produces (package `aviso`):

```go
const Topico = "br.com.starsonic.phone"

type Tipo int

const (
	Mensagem       Tipo = iota + 1 // a mensagem nova: alerta, som, número e o cifrado
	Numero                         // só o número de não lidas (o Não perturbe e o lido em outro aparelho)
	ComputadorNovo                 // o aviso do computador novo: alerta, som e o cifrado, sem o número
)

// Envio é um aviso para um iPhone registrado.
type Envio struct {
	ComputadorID int64
	Token        string // em hexadecimal minúsculo
	Ambiente     string // "producao" ou "teste"
	Chave        []byte // a chave do aviso do aparelho: 32 bytes
	Tipo         Tipo
	Conversa     int64  // Mensagem: a conversa; ComputadorNovo: 0
	Mensagem     int64  // Mensagem: o id da mensagem
	Titulo       string // Mensagem e ComputadorNovo: o título que vai cifrado
	Texto        string // Mensagem e ComputadorNovo: o texto que vai cifrado
	Numero       int    // Mensagem e Numero: as não lidas da pessoa (o badge)
}

func Cifrar(chave []byte, titulo, texto string, aleatorio io.Reader) (string, error)
func Decifrar(chave []byte, cifrado string) (titulo, texto string, err error)

// Pedido é o que vai à Apple além do token: o corpo e os cabeçalhos que mudam com o tipo.
type Pedido struct {
	Corpo      []byte
	Prioridade string // apns-priority: "10" (Mensagem e ComputadorNovo) ou "5" (Numero)
	Agrupar    string // apns-collapse-id: "conversa-<id>", "numero" ou "computador"
}

func MontarPedido(e Envio, aleatorio io.Reader) (Pedido, error)
```

- **O corpo, por tipo** (as chaves exatas):
  - `Mensagem`: `{"aps": {"alert": {"title": "Chat", "body": "Nova mensagem"}, "sound": "default", "badge": <Numero>, "thread-id": "conversa-<Conversa>", "mutable-content": 1}, "conversa": <Conversa>, "mensagem": <Mensagem>, "cifrado": "<Cifrar(Titulo, Texto)>"}`; `Agrupar` = `conversa-<Conversa>`.
  - `Numero`: `{"aps": {"badge": <Numero>}}`; `Agrupar` = `numero`.
  - `ComputadorNovo`: `{"aps": {"alert": {"title": "Chat", "body": "Seu chat entrou em outro computador"}, "sound": "default", "thread-id": "computador", "mutable-content": 1}, "conversa": 0, "cifrado": "<Cifrar(Titulo, Texto)>"}`; `Agrupar` = `computador`.
- `Cifrar` recusa uma chave que não tem 32 bytes; `Decifrar` recusa um cifrado que não é base64, curto demais ou mexido.
- O `vetor.json` é a prova da cifra para o servidor e, na parte 2, para a extensão do iPhone: `{"chave": <base64 dos bytes 0 a 31>, "nonce": <base64 dos bytes 0xA0 a 0xAB>, "titulo": "Ana Souza no Comercial", "texto": "O pedido 4471 saiu 🚚", "cifrado": "<o Cifrar com esse nonce>"}`. O `cifrado` é calculado uma vez com o `Cifrar` e colado no arquivo.

- [ ] **Step 1: Write the failing tests**

```go
func TestCifrar_VoltaPeloDecifrar(t *testing.T)        // Decifrar(k, Cifrar(k, "Ana", "Oi 🚚")) == ("Ana", "Oi 🚚")
func TestCifrar_Vetor(t *testing.T)                    // o Cifrar com a chave e o nonce do vetor.json dá o "cifrado" dele, e o Decifrar dele dá o título e o texto
func TestCifrar_NonceNovoACadaVez(t *testing.T)        // dois Cifrar com crypto/rand dão cifrados diferentes
func TestCifrar_ChaveDeOutroTamanho(t *testing.T)      // 31 e 33 bytes: erro
func TestDecifrar_Recusa(t *testing.T)                 // "não é base64", um cifrado de 27 bytes e um com um byte trocado: erro

func TestMontarPedido_Mensagem(t *testing.T) {
	// o JSON do corpo tem exatamente as chaves e os valores da lista acima; o cifrado volta pelo Decifrar com o
	// Titulo e o Texto do Envio; Prioridade "10"; Agrupar "conversa-7"
}
func TestMontarPedido_Numero(t *testing.T)             // corpo == `{"aps":{"badge":3}}`; Prioridade "5"; Agrupar "numero"
func TestMontarPedido_ComputadorNovo(t *testing.T)     // sem "badge"; "conversa": 0; Agrupar "computador"; o cifrado tem "Seu chat entrou em outro computador: RECEPCAO-02"
func TestMontarPedido_CabeNos4096Bytes(t *testing.T) {
	// Titulo = um nome de 80 "ç" + " no " + um grupo de 60 "ç"; Texto = 120 emojis + "…": len(Corpo) <= 4096
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/aviso -v`
Expected: FAIL (o pacote não existe).

- [ ] **Step 3: Implement `Cifrar`, `Decifrar` (in `cifra.go`) and `MontarPedido` (in `corpo.go`), and write `testdata/vetor.json`**

O corpo sai do `json.Marshal` de structs com as tags da lista acima (sem `omitempty` no `badge` da Mensagem, que pode ser 0).

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test ./internal/aviso -v`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/aviso
git commit -m "feat(chat): o conteúdo do aviso do iPhone, com o nome e o texto cifrados"
```

### Task 3: O envio à Apple (o token JWT, a fila e as tentativas)

**Files:**
- Create: `chat-servidor/internal/aviso/chave.go`
- Create: `chat-servidor/internal/aviso/apple.go`
- Create: `chat-servidor/internal/aviso/chave_test.go`
- Create: `chat-servidor/internal/aviso/apple_test.go`

**Interfaces:**
- Consumes: `Envio`, `MontarPedido`, `Topico` (Task 2); `tempo.Relogio`.
- Produces:

```go
const (
	EnderecoProducao = "https://api.push.apple.com"
	EnderecoTeste    = "https://api.sandbox.push.apple.com"
)

type Chave struct {
	KeyID, TeamID string
	// a chave privada fica num campo sem exportar
}

// LerChave lê o .p8 da Apple: o PEM "PRIVATE KEY" (PKCS#8) de uma chave EC P-256. O keyID e o teamID têm 10
// caracteres de [A-Z0-9].
func LerChave(pemBytes []byte, keyID, teamID string) (Chave, error)

// Token é o JWT ES256 da Apple: o cabeçalho {"alg":"ES256","kid":KeyID} e o corpo {"iss":TeamID,"iat":agora.Unix()},
// em base64url sem "=", e a assinatura r||s de 64 bytes.
func (c Chave) Token(agora time.Time) (string, error)

type Config struct {
	Chave          Chave
	Cliente        *http.Client  // nil: &http.Client{Timeout: 30 * time.Second}
	Producao       string        // vazio: EnderecoProducao
	Teste          string        // vazio: EnderecoTeste
	Relogio        tempo.Relogio // nil: tempo.Real()
	Esperas        []time.Duration // as esperas entre as tentativas; nil: 1 s, 5 s e 30 s
	TamanhoDaFila  int           // 0: 1000
	AoRecusarToken func(computadorID int64, token string)
	Aleatorio      io.Reader     // nil: crypto/rand.Reader
}

type Apple struct{ /* … */ }

func NovaApple(c Config) *Apple
func (a *Apple) Enfileirar(e Envio) bool // false com a fila cheia ou a Apple parada; nunca espera
func (a *Apple) Rodar(ctx context.Context) // o laço da fila, um envio por vez, até o ctx acabar
func (a *Apple) Parada() bool             // a Apple recusou a chave (403 que não é ExpiredProviderToken)
```

- **O pedido:** `POST <base>/3/device/<token>`, com a `base` do ambiente do envio, o corpo do `MontarPedido` e os cabeçalhos `authorization: bearer <jwt>`, `apns-topic: br.com.starsonic.phone`, `apns-push-type: alert`, `apns-priority: <Prioridade>`, `apns-expiration: <agora + 24 h, em segundos>` e `apns-collapse-id: <Agrupar>`.
- **O JWT** é refeito quando tem mais de 40 minutos, e na hora depois de um `403 ExpiredProviderToken`.
- **As respostas** (a Apple manda `{"reason": "<motivo>"}` nos erros):
  - `200`: feito.
  - `410`, ou `400` com `BadDeviceToken` ou `DeviceTokenNotForTopic`: chama `AoRecusarToken(ComputadorID, Token)`, sem tentar de novo.
  - `403 ExpiredProviderToken`: refaz o JWT e tenta mais uma vez, sem contar nas tentativas.
  - Outro `403`: a Apple fica parada até o servidor reiniciar, com a linha `aviso do iPhone: a Apple recusou a chave (<motivo>); os avisos param até o servidor reiniciar`. Os envios na fila são descartados.
  - `429`, `5xx` ou um erro de rede: tenta de novo depois de cada espera de `Esperas`, e desiste depois da última, com uma linha que diz o id do aparelho e o último status.
  - Outro `4xx`: desiste na hora, com uma linha que diz o status e o motivo.

- [ ] **Step 1: Write the failing tests**

Uma Apple falsa: `httptest.NewUnstartedServer(h)`, com `EnableHTTP2 = true` e `StartTLS()`; `Cliente: srv.Client()`, `Producao: srv.URL + "/producao"`, `Teste: srv.URL + "/teste"`, `Esperas: []time.Duration{0, 0, 0}`. A chave do teste é gerada com `ecdsa.GenerateKey(elliptic.P256(), …)` e escrita em PEM PKCS#8.

```go
func TestLerChave_Recusa(t *testing.T)            // um PEM quebrado, uma chave RSA, uma EC P-384, um keyID de 9 caracteres e um teamID com minúsculas: erro
func TestChave_TokenAssinado(t *testing.T)        // o cabeçalho e o corpo do JWT têm os campos acima; a assinatura confere com ecdsa.Verify na chave pública
func TestApple_PedidoComOsCabecalhos(t *testing.T) {
	// um Envio Mensagem de produção: r.ProtoMajor == 2; o caminho == "/producao/3/device/<token>"; os seis cabeçalhos com
	// os valores acima (apns-expiration == Relogio.Agora()+24h); o corpo == MontarPedido(...).Corpo, conferido pelo Decifrar
}
func TestApple_AmbienteDeTeste(t *testing.T)      // Ambiente "teste": o caminho começa com "/teste/3/device/"
func TestApple_TokenRecusado(t *testing.T)        // 410, e 400 BadDeviceToken: AoRecusarToken(id, token) uma vez, e um pedido só
func TestApple_TentaDeNovoEDesiste(t *testing.T)  // 500, 500 e 200: três pedidos; 429 sempre: quatro pedidos e desiste
func TestApple_TokenVencido(t *testing.T)         // 403 ExpiredProviderToken e depois 200: dois pedidos, com JWTs diferentes
func TestApple_ChaveRecusadaPara(t *testing.T)    // 403 InvalidProviderToken: Parada() true, o Enfileirar seguinte volta false e não sai outro pedido
func TestApple_ReusaOJWT(t *testing.T)            // dois envios com 39 min entre eles: o mesmo JWT; depois de mais 2 min, outro
func TestApple_FilaCheiaNaoEspera(t *testing.T)   // TamanhoDaFila 1 e sem o Rodar: o primeiro Enfileirar true, o segundo false, e os dois voltam na hora
func TestApple_LogSemSegredos(t *testing.T) {
	// o slog num buffer; passa pelo 200, 410, 500, 403 e pelo erro de rede: o buffer não contém o token, o base64 da
	// chave do aviso, o Titulo nem o Texto
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/aviso -run 'Chave|Apple' -v`
Expected: FAIL (`LerChave` e `NovaApple` não existem).

- [ ] **Step 3: Implement `LerChave` and `Token` (in `chave.go`) and `NovaApple`, `Enfileirar`, `Rodar` and `Parada` (in `apple.go`)**

A fila é um canal com `TamanhoDaFila` lugares e um só laço, que manda um envio por vez, na ordem da fila. As esperas usam `time.NewTimer` e também acabam com o `ctx`.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test -race ./internal/aviso -v`
Expected: PASS, sem corrida.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/aviso
git commit -m "feat(chat): o envio do aviso do iPhone à Apple, com a fila e as tentativas"
```

### Task 4: O banco (o registro do iPhone e o número de não lidas)

**Files:**
- Create: `chat-servidor/internal/banco/migracoes/0006_aviso_do_iphone.sql`
- Create: `chat-servidor/internal/banco/avisos.go`
- Create: `chat-servidor/internal/banco/avisos_test.go`
- Modify: `chat-servidor/internal/banco/computadores.go` (`DesligarComputador` e `TirarComputador`)
- Modify: `chat-servidor/internal/banco/pessoas.go` (`TirarPessoa`)
- Modify: `chat-servidor/internal/banco/bancotest/bancotest.go` (a regra da tabela nova)

**Interfaces:**
- Produces:

```go
// RegistroDoAviso é o registro de um iPhone para o aviso, com a pessoa da vez do aparelho.
type RegistroDoAviso struct {
	ComputadorID, PessoaID int64
	Token, Ambiente        string
	Chave                  []byte
	NaoPerturbe            bool
}

// GuardarAviso troca o registro do aparelho. No mesmo commit, apaga o registro de outro aparelho com o mesmo token.
func (b *Banco) GuardarAviso(ctx context.Context, computadorID int64, token, ambiente string, chave []byte,
	naoPerturbe bool) error
func (b *Banco) ApagarAviso(ctx context.Context, computadorID int64) error
// ApagarAvisoDoToken apaga o registro só se o token ainda é este (a Apple recusou o token; o aparelho pode ter
// registrado outro no meio-tempo).
func (b *Banco) ApagarAvisoDoToken(ctx context.Context, computadorID int64, token string) error
// AvisosDasPessoas são os registros dos celulares ativos (sem saiu_em) cuja pessoa da vez é uma das pessoas, em
// ordem de computador_id.
func (b *Banco) AvisosDasPessoas(ctx context.Context, pessoas []int64) ([]RegistroDoAviso, error)
// NaoLidasDaPessoa soma o naoLidas de todas as conversas da pessoa, pela mesma regra do Conversas.
func (b *Banco) NaoLidasDaPessoa(ctx context.Context, pessoaID int64) (int, error)
```

- **A migração:**

```sql
CREATE TABLE avisos_do_iphone (
  computador_id INTEGER PRIMARY KEY REFERENCES computadores(id) ON DELETE CASCADE,
  token TEXT NOT NULL,
  ambiente TEXT NOT NULL CHECK (ambiente IN ('producao', 'teste')),
  chave BLOB NOT NULL,
  nao_perturbe INTEGER NOT NULL DEFAULT 0,
  atualizado_em INTEGER NOT NULL
);
CREATE INDEX avisos_do_iphone_token ON avisos_do_iphone(token);
```

- **O aparelho que sai perde o registro** no mesmo commit em que ganha o `saiu_em`: no `DesligarComputador`, no `TirarComputador` e no `TirarPessoa` (os aparelhos da pessoa). Apagar a empresa apaga pelo `ON DELETE CASCADE`.
- **A regra do `bancotest`:** `"avisos_do_iphone": SELECT COUNT(*) FROM avisos_do_iphone x JOIN computadores c ON c.id = x.computador_id WHERE c.empresa_id = ?`.

- [ ] **Step 1: Write the failing tests**

```go
func TestAvisos_GuardarTroca(t *testing.T)               // o segundo GuardarAviso do aparelho troca o token, o ambiente, a chave e o naoPerturbe
func TestAvisos_MesmoTokenSaiDoOutroAparelho(t *testing.T) // o celular B guarda o token do A: o A fica sem registro
func TestAvisos_DasPessoas(t *testing.T) {
	// três celulares registrados: o da pessoa 1, o da pessoa 2 e o da pessoa 1 que saiu (DesligarComputador); mais
	// um computador comum com registro posto direto no banco: AvisosDasPessoas([1]) == só o primeiro, com a PessoaID 1
}
func TestAvisos_SaemComODesligar(t *testing.T)           // DesligarComputador: 0 linhas do aparelho em avisos_do_iphone
func TestAvisos_SaemComOTirar(t *testing.T)              // TirarComputador: 0 linhas
func TestAvisos_SaemComATiradaDaPessoa(t *testing.T)     // TirarPessoa: 0 linhas dos aparelhos dela
func TestAvisos_ApagarDoTokenSoComOMesmoToken(t *testing.T) // com outro token guardado depois, o ApagarAvisoDoToken do antigo não apaga nada
func TestNaoLidasDaPessoa_SomaAsConversas(t *testing.T) {
	// uma dupla com 2 de outra pessoa e 1 dela mesma; um grupo com 1 aviso, 1 mensagem de antes de ela entrar e 3
	// depois, com a leitura até a primeira dessas três: NaoLidasDaPessoa == 4, igual à soma do naoLidas do Conversas
}
```

Mais um caso no teste do "Apagar a empresa" que já existe no banco: com um registro, a empresa apagada deixa 0 linhas em `avisos_do_iphone`.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/banco/... -run 'Avisos|NaoLidasDaPessoa|Apagar' -v`
Expected: FAIL (as funções e a tabela não existem; o `bancotest` acusa a tabela sem regra depois da migração).

- [ ] **Step 3: Implement the migration, the five functions in `avisos.go`, the deletion in the three paths and the `bancotest` rule**

O `NaoLidasDaPessoa` reaproveita a conta do `Conversas` (o `desde` do grupo é o `entrou_em` da pessoa; as mensagens dela e os avisos não contam).

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test ./... 2>&1 | tail -20`
Expected: PASS em todos os pacotes.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/banco
git commit -m "feat(chat): o banco guarda o registro do aviso do iPhone"
```

### Task 5: As rotas do registro

**Files:**
- Create: `chat-servidor/internal/api/aviso.go`
- Create: `chat-servidor/internal/api/aviso_test.go`
- Modify: `chat-servidor/internal/api/api.go` (as duas rotas)

**Interfaces:**
- Consumes: `GuardarAviso` e `ApagarAviso` (Task 4).
- Produces: `PUT /api/v1/computadores/eu/aviso` e `DELETE /api/v1/computadores/eu/aviso`, as duas com `s.autenticar` (sem precisar de pessoa).

- **O corpo do `PUT`:**
  - `token`: só `[0-9a-fA-F]`, com 64 a 200 caracteres e um número par deles; guardado em minúsculas;
  - `ambiente`: `producao` ou `teste`;
  - `chave`: base64 padrão de exatamente 32 bytes;
  - `naoPerturbe`: obrigatório, `true` ou `false`.
- **As respostas:** `204` sem corpo. Os erros, nesta ordem: `401 chave`; `403 proibido` (o aparelho não é um celular); `400 invalido` com o `campo` (`token`, `ambiente`, `chave` ou `naoPerturbe`); um corpo que não é JSON, ou com um campo de outro tipo, `400 invalido` sem `campo`, como nas outras rotas.
- **O `DELETE`:** `204`, também sem registro; um computador comum recebe `403 proibido`.

- [ ] **Step 1: Write the failing tests**

```go
func TestAviso_Guarda(t *testing.T)            // ligarCelular + PUT com um token de 64 hex maiúsculos: 204, e o banco tem o token em minúsculas, o ambiente, a chave e o naoPerturbe
func TestAviso_ComputadorNaoPode(t *testing.T) // um PC: PUT e DELETE dão 403 proibido
func TestAviso_Invalido(t *testing.T) {
	// cada caso dá 400 invalido com o campo: token "abc" (curto), 63 hex, 202 hex, "zz…" (não hex); ambiente "prod";
	// chave de 31 bytes, chave "não é base64"; naoPerturbe ausente
}
func TestAviso_SemChave(t *testing.T)          // sem o Authorization: 401 chave
func TestAviso_Apaga(t *testing.T)             // PUT, DELETE: 204, e o banco sem o registro; um segundo DELETE: 204
func TestAviso_DesligarApaga(t *testing.T)     // PUT, depois DELETE /api/v1/computadores/eu: o banco sem o registro
func TestAviso_MesmoTokenEmOutroCelular(t *testing.T) // dois celulares PUT o mesmo token: só o segundo fica no banco
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/api -run 'TestAviso_' -v`
Expected: FAIL (404 naoEncontrado nas rotas novas).

- [ ] **Step 3: Implement the two handlers in `aviso.go` and register the routes in `api.go`**

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test ./internal/api -v 2>&1 | tail -5`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/api
git commit -m "feat(chat): as rotas do registro do aviso do iPhone"
```

### Task 6: Os avisos da mensagem, do lido e do computador novo

**Files:**
- Create: `chat-servidor/internal/api/aviso_textos.go`
- Create: `chat-servidor/internal/api/aviso_fila.go`
- Create: `chat-servidor/internal/api/aviso_textos_test.go`
- Create: `chat-servidor/internal/api/aviso_envios_test.go`
- Modify: `chat-servidor/internal/api/api.go` (`Deps.Aviso`, `Deps.Contexto` e a fila)
- Modify: `chat-servidor/internal/api/mensagens.go` (o `enviar` e o `lida`)
- Modify: `chat-servidor/internal/api/pessoas.go` (o `entrarComoPessoa`)
- Modify: `chat-servidor/internal/apitest/apitest.go` (a opção `ComAviso` e o `Contexto`)

**Interfaces:**
- Consumes: `aviso.Envio` e os tipos (Task 2); `AvisosDasPessoas`, `NaoLidasDaPessoa`, `PessoasDaConversa` e `Conversa` do banco (Task 4 e o que já existe).
- Produces:

```go
// api
// Avisos é quem leva os envios à Apple: o *aviso.Apple, ou o falso dos testes.
type Avisos interface{ Enfileirar(aviso.Envio) bool }

// em Deps:
Aviso    Avisos          // nil: nenhum aviso do iPhone sai
Contexto context.Context // a vida da fila dos avisos; nil: context.Background()

func tituloDoAviso(tipoConversa, nomeDoGrupo, nomeDoAutor string) string // grupo: "<autor> no <grupo>"; dupla: o autor
func textoDoAviso(m banco.Mensagem) string                               // as regras do PC (Global Constraints)
func textoDoComputadorNovo(nome string) string                           // "Seu chat entrou em outro computador: " + nome

// apitest
func ComAviso(av api.Avisos) Opcao // o Novo passa av em Deps.Aviso; o Contexto é sempre o t.Context()
```

- **A fila da API:** com o `Deps.Aviso`, o `api.Novo` sobe uma fila de trabalhos (um canal com 1000 lugares e um só laço, até o `Deps.Contexto` acabar). O pedido só põe o trabalho na fila, depois dos eventos; o laço consulta o banco, monta os envios e chama o `Enfileirar`. Com a fila cheia, o trabalho é descartado, com a linha `aviso do iPhone: fila cheia, trabalho descartado`.
- **Os trabalhos:**
  - **A mensagem nova** (o `enviar` com `nova`, tipo `texto` ou `arquivo`): para cada pessoa da conversa menos quem escreveu, os registros dela (`AvisosDasPessoas`) e o número dela (`NaoLidasDaPessoa`, uma vez por pessoa). O título vem do `tituloDoAviso`, com o tipo e o nome da conversa (o `Conversa` do banco, pela pessoa que escreveu) e o nome do autor; o texto, do `textoDoAviso`. Um registro com `NaoPerturbe` recebe um `Numero`; os outros, uma `Mensagem`.
  - **O lido** (o `lida` que avançou): um `Numero` com o número novo para cada registro da pessoa, menos o do aparelho que marcou.
  - **O computador novo** (o `entrarComoPessoa` com `outros`): um `ComputadorNovo` (título `Chat`, texto do `textoDoComputadorNovo` com o nome do aparelho novo) para cada registro da pessoa que está em `outros` e não está no Não perturbe.
- **O log** de cada trabalho diz só os números (`aviso do iPhone: mensagem <id>: <n> envios`), nunca o texto ou um nome.

- [ ] **Step 1: Write the failing tests**

```go
// aviso_textos_test.go
func TestTituloDoAviso(t *testing.T)   // ("dupla", "", "Ana") == "Ana"; ("grupo", "Comercial", "Ana") == "Ana no Comercial"
func TestTextoDoAviso(t *testing.T) {
	// um texto de 120 pontos de código volta igual; um de 121 emojis volta com 120 e "…"; um arquivo foto: "Foto";
	// um arquivo "\u202eRelatório.pdf": "Arquivo: Relatório.pdf"
}

// aviso_envios_test.go: um falso com um canal; esperarEnvio(t, f) espera até 2 s, e semEnvio(t, f) confere que nada
// chega em 300 ms.
func TestEnvio_MensagemNaDupla(t *testing.T) {
	// Ana (PC) e Bia (celular registrado); Ana manda "Oi": o envio vai ao celular da Bia, Tipo Mensagem, com a
	// Conversa, a Mensagem, o Titulo "Ana", o Texto "Oi", o Numero 1, o Token, o Ambiente e a Chave do registro
}
func TestEnvio_QuemEscreveuNaoRecebe(t *testing.T)    // Bia manda do celular dela: semEnvio
func TestEnvio_MensagemNoGrupo(t *testing.T)          // o Titulo "Ana no Comercial"
func TestEnvio_ArquivoFoto(t *testing.T)              // uma foto: o Texto "Foto"
func TestEnvio_AvisoDeGrupoNaoAvisa(t *testing.T)     // pôr alguém no grupo: semEnvio
func TestEnvio_NaoPerturbe(t *testing.T)              // o registro com naoPerturbe true: Tipo Numero, sem Titulo e sem Texto
func TestEnvio_SemRegistro(t *testing.T)              // uma pessoa sem celular registrado: semEnvio
func TestEnvio_CelularDeOutraPessoaAgora(t *testing.T) {
	// o celular registrado com a Bia passa à Carla (POST /pessoas/eu): a mensagem da Ana para a Bia não avisa nele
}
func TestEnvio_Lido(t *testing.T)                     // a Bia lê no PC dela: um Numero 0 ao celular dela
func TestEnvio_LidoNoProprioCelular(t *testing.T)     // a Bia lê no celular registrado: semEnvio
func TestEnvio_ComputadorNovo(t *testing.T)           // a Bia entra num PC novo "RECEPCAO-02": um ComputadorNovo ao celular dela, Texto "Seu chat entrou em outro computador: RECEPCAO-02"
func TestEnvio_ComputadorNovoNoNaoPerturbe(t *testing.T) // com naoPerturbe: semEnvio
func TestEnvio_NaOrdem(t *testing.T)                  // duas mensagens seguidas: os envios chegam na ordem das mensagens
func TestEnvio_NaoSegura(t *testing.T) {
	// o falso trava no Enfileirar até o teste soltar: o POST da mensagem responde 201 mesmo assim
}
func TestEnvio_LogSemNomes(t *testing.T)              // o slog num buffer: sem "Ana", "Bia", "Oi" e o token
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/api -run 'TituloDoAviso|TextoDoAviso|TestEnvio_' -v`
Expected: FAIL (as funções, o `Deps.Aviso` e o `apitest.ComAviso` não existem).

- [ ] **Step 3: Implement the three text functions (`aviso_textos.go`), the queue (`aviso_fila.go`), the `Deps` fields, the three hooks and `apitest.ComAviso`**

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go test -race ./... 2>&1 | tail -20`
Expected: PASS em todos os pacotes, sem corrida.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/api chat-servidor/internal/apitest
git commit -m "feat(chat): o aviso do iPhone da mensagem, do lido e do computador novo"
```

### Task 7: O `apple.json` e a ligação no servidor

**Files:**
- Create: `chat-servidor/internal/servidor/apple.go`
- Create: `chat-servidor/internal/servidor/apple_test.go`
- Modify: `chat-servidor/internal/servidor/config.go` (o campo `PastaDoConfig`)
- Modify: `chat-servidor/internal/servidor/servidor.go` (o `Rodar`)

**Interfaces:**
- Consumes: `aviso.LerChave`, `aviso.NovaApple`, `aviso.Config` (Task 3); `banco.ApagarAvisoDoToken` (Task 4); `api.Deps.Aviso` e `api.Deps.Contexto` (Task 6).
- Produces:

```go
// Config ganha:
PastaDoConfig string // a pasta do config.json, que o LerConfig preenche; vazia no modo de teste

// MontarAviso lê o apple.json da pasta e monta a Apple, com o AoRecusarToken apagando o registro pelo
// ApagarAvisoDoToken. Devolve nil sem o arquivo ou com um erro, e sempre a linha do log que diz o que aconteceu.
func MontarAviso(pasta string, b *banco.Banco, rel tempo.Relogio) (apple *aviso.Apple, linha string)
```

- **O `apple.json`**, na mesma pasta do `config.json`: `{"keyId": "ABC123DEFG", "teamId": "DEF456GHIJ", "chave": "AuthKey_ABC123DEFG.p8"}`. O `chave` é o caminho do `.p8`, inteiro ou a partir da pasta do `apple.json`. Uma chave que não existe no JSON é erro, como no `config.json`.
- **As linhas do log** (exatas):
  - `aviso do iPhone: ligado`;
  - `aviso do iPhone: desligado (sem o apple.json)`;
  - `aviso do iPhone: desligado (<motivo>)`, com motivos como `o apple.json não se lê`, `o keyId tem de ter 10 letras maiúsculas ou números`, `o teamId tem de ter 10 letras maiúsculas ou números` e `a chave da Apple não se lê`. Nunca o conteúdo da chave.
- **O `Rodar`** chama o `MontarAviso(c.PastaDoConfig, …)`, escreve a linha, sobe o `apple.Rodar(ctx)` e passa a Apple e o `ctx` no `api.Deps`. Sem a Apple, o `Deps.Aviso` fica nil de verdade (e não um `*aviso.Apple` nil dentro da interface, que a API tomaria por um aviso ligado). Com o `apple.json` errado, o servidor sobe assim mesmo, sem o aviso. O modo de teste (`RodarTeste`) não chama o `MontarAviso`.

- [ ] **Step 1: Write the failing tests**

```go
func TestMontarAviso_SemArquivo(t *testing.T)   // pasta vazia: nil e "aviso do iPhone: desligado (sem o apple.json)"
func TestMontarAviso_Ligado(t *testing.T)       // apple.json e um .p8 gerado no teste (caminho relativo): não nil e "aviso do iPhone: ligado"
func TestMontarAviso_CaminhoInteiro(t *testing.T) // o "chave" com o caminho inteiro também liga
func TestMontarAviso_Erros(t *testing.T) {
	// JSON quebrado, uma chave a mais no JSON, keyId com 9 caracteres, teamId com minúsculas, o .p8 que não existe e
	// um .p8 com uma chave RSA: nil e "aviso do iPhone: desligado (<motivo>)", e a linha nunca tem o PEM
}
func TestLerConfig_PastaDoConfig(t *testing.T)  // LerConfig("/tmp/x/config.json") deixa PastaDoConfig == "/tmp/x"
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `cd chat-servidor && go test ./internal/servidor -run 'MontarAviso|PastaDoConfig' -v`
Expected: FAIL (`MontarAviso` e `PastaDoConfig` não existem).

- [ ] **Step 3: Implement `MontarAviso`, the `PastaDoConfig` field and the wiring in `Rodar`**

- [ ] **Step 4: Run the tests to verify they pass**

Run: `cd chat-servidor && go vet ./... && go test -race ./... 2>&1 | tail -20`
Expected: o `go vet` sem nada, e PASS em todos os pacotes.

- [ ] **Step 5: Commit**

```bash
git add chat-servidor/internal/servidor
git commit -m "feat(chat): o servidor liga o aviso do iPhone pelo apple.json"
```

### Task 8: Os documentos

**Files:**
- Modify: `docs/chat-protocolo.md` (a seção 1 e uma seção nova no fim)
- Modify: `docs/chat-servidor.md` (uma seção nova no fim, e o aviso das `"origens"`)

- **O protocolo:**
  - na seção 1, as origens do CORS passam a ser as do app do Windows e do iPhone (`https://app.starsonic.local` e, a partir da 0.6.0, `starsonic-app://app`);
  - a seção nova, "15. O aviso do iPhone (a partir da 0.6.0)": as duas rotas, o corpo, as regras dos campos e os erros (Task 5); quando o servidor manda e para quem (Task 6); o corpo de cada tipo e os cabeçalhos (Task 2 e Task 3); o formato do cifrado, com o caminho do vetor (`chat-servidor/internal/aviso/testdata/vetor.json`), que a extensão do iPhone usa no teste dela.
- **O guia do servidor,** a seção nova "16. O aviso do iPhone", com o passo a passo numerado:
  1. na conta da Apple da Starsonic, em Certificates, Identifiers & Profiles → Keys, criar uma chave com o Apple Push Notifications service (APNs) e baixar o `.p8` (a Apple deixa baixar uma vez só), anotando o Key ID e o Team ID;
  2. copiar o `.p8` para `/etc/starsonic-chat/` na VM do chat;
  3. escrever o `/etc/starsonic-chat/apple.json` (o modelo da Task 7);
  4. deixar os dois arquivos legíveis só pelo usuário do serviço;
  5. reiniciar o chat e conferir a linha `aviso do iPhone: ligado` nos registros (seção 10);
  6. liberar a saída da VM para `api.push.apple.com` e `api.sandbox.push.apple.com`, na porta 443, se um firewall limita a saída;
  - um quadro **Atenção:** o `.p8` não vai na cópia de segurança do banco; numa VM refeita, os dois arquivos voltam à mão;
  - um quadro **Atenção:** um `config.json` com `"origens"` precisa ganhar também `starsonic-app://app`.

- [ ] **Step 1: Write the two sections and the two changes**

- [ ] **Step 2: Check the documents against the code**

Run: `cd chat-servidor && grep -rn "starsonic-app://app\|computadores/eu/aviso\|aviso do iPhone: ligado" internal ../docs/chat-protocolo.md ../docs/chat-servidor.md | wc -l`
Expected: um número maior que 0 em cada arquivo, e os nomes iguais aos do código.

- [ ] **Step 3: Commit**

```bash
git add docs/chat-protocolo.md docs/chat-servidor.md
git commit -m "docs(chat): o aviso do iPhone no protocolo e no guia do servidor"
```
