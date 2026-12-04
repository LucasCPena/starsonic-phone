# A agenda no celular: a lista da empresa pelo servidor do chat — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** O servidor do chat 0.5.0 lê a planilha de contatos de cada empresa (o link colado uma vez na página da
empresa) e a entrega pela API; o app do Android 0.2.3 recebe a lista e a mostra na aba Contatos, nas ligações, no
Recentes e no Rediscar.

**Architecture:**
- **O servidor** ganha o pacote `internal/agenda`:
  - o link (o `CompanySourceFor` do PC, em Go);
  - a leitura da planilha (o `Planilha.cpp`, em Go, só com a biblioteca padrão);
  - o leitor, que busca a planilha por um cliente HTTP que só abre https e recusa, na conexão, os endereços internos.
- **A última lista lida** fica no banco (a migração 0005), em JSON, com a versão. A API a entrega com o `ETag`, e a
  página da empresa ganha o bloco "Lista de contatos".
- **O app do Android** ganha o pacote `agenda`:
  - o cliente da API (OkHttp);
  - o arquivo da lista, privado e preso à chave da ligação ao chat;
  - o controlador que confere a lista, num relógio só dele;
  - a fonte de nomes que junta a agenda do celular e a lista.
- **A aba Contatos** ganha os filtros e as linhas da empresa.

**Tech Stack:**
- Go 1.26, só a biblioteca padrão (`archive/zip`, `encoding/xml`, `compress/gzip`, `crypto/sha256`, `net/netip`),
  o SQLite (modernc) e o `html/template`;
- Kotlin, Jetpack Compose, OkHttp 5 (o MockWebServer nos testes), `org.json` e JUnit 4;
- os testes do emulador (o Compose test e o Espresso-Intents);
- Python 3, no chat de teste do CI.

**Spec:** `docs/superpowers/specs/2026-12-04-starsonic-phone-agenda-celular-design.md` (o `0f669f3`, corrigido no
`ef5baaf`). O caminho foi decidido por mim, com o "segue oq achar melhor" do responsável (04/12, 13:46).

**O PC é a referência do comportamento:**
- o link e o resultado da busca: `starsonic/desktop/ListaEmpresa.{h,cpp}` e `tests/desktop/test_lista_empresa.cpp`;
- a leitura: `starsonic/desktop/Planilha.{h,cpp}` e `tests/desktop/test_planilha.cpp`;
- a regra dos números: `NormalizeDialString`, em `starsonic/core/CallMessages.cpp`;
- os textos (as linhas 36 a 46) e o ciclo das leituras (do `SetCompanyList` ao `ApplyCompanyFetch`):
  `starsonic/desktop/DesktopApp.cpp`;
- a lista guardada e os nomes: `KeepEntries` e `NameFor`, em `starsonic/desktop/Stores.cpp`;
- a junção e o R16: `windows/ui/src/lista-de-contatos.ts`;
- a hora e a contagem: `readTime` e `contactCount`, em `windows/ui/src/format.ts`.

## Global Constraints

- **As versões:**
  - o servidor do chat é o 0.5.0, publicado primeiro como `chat-v0.5.0-rc.1`;
  - o Android é o 0.2.3, publicado primeiro como `android-v0.2.3-rc.1`;
  - os números vêm das tags, pelos workflows de publicação, e nenhum número muda no código;
  - o app do Windows não muda.
- **Sem dependência nova:** no Go, só a biblioteca padrão (o `go.mod` e o `go.sum` não mudam). No Android, nada novo
  no `build.gradle.kts`.
- **Sem permissão nova do Android:** o `AndroidManifest.xml` não muda. O "+" abre a tela de contato novo do app de
  contatos (`Intent.ACTION_INSERT`), que não pede permissão.
- **O que nunca vai a um log, ao diagnóstico ou a uma mensagem de erro:** o link da planilha (ele pode ter o
  `resourcekey` do Google), um nome, um número ou uma observação da lista, e a chave do aparelho.
  - Os logs do servidor levam só o id da empresa, o tipo do link (`NomeDoTipo`), a quantidade de contatos e o tipo do
    erro.
  - O diagnóstico do Android leva só estados e contagens: "lista da empresa: 230 contatos", "lista da empresa: sem
    mudança", "lista da empresa: apagada".
  - O `toString` dos objetos da lista no Android não mostra nome nem número.
- **O leitor do servidor:**
  - só abre `https://`. No modo de teste (`servir --teste`), também o `http://127.0.0.1` (com qualquer porta), e nada
    mais;
  - na conexão de cada pedido (também de cada redirecionamento), recusa estes endereços:
    - os de loopback, privados, link-local, multicast e não especificados;
    - os de 100.64.0.0/10, 192.0.0.0/24 e 198.18.0.0/15;
    - os desta máquina (`net.InterfaceAddrs`);
    - o IPv4 dentro do IPv6 (`::ffff:a.b.c.d`) é julgado como IPv4;
    - no modo de teste, só o 127.0.0.1 passa, entre esses;
  - não usa o proxy do ambiente (`Transport.Proxy` nil);
  - segue até 5 redirecionamentos, e só para um endereço que ele mesmo abriria;
  - tem 10 s para a conexão (com o TLS) e 60 s para a leitura inteira;
  - lê até 10.485.760 bytes e para no byte seguinte;
  - manda o User-Agent do mapa: `StarsonicChat/<versão> (+https://github.com/LucasCPena/starsonic-phone)`;
  - lê no máximo 4 planilhas de uma vez, somando todas as empresas.
- **Os limites da lista:**
  - a planilha: 10.485.760 bytes e 10.000 contatos;
  - o JSON da lista: 16 MiB. No servidor, uma lista maior que isso vale como grande demais. No celular, o corpo é lido
    até 16 MiB, e um maior é ilegível;
  - o link: até 2048 bytes.
- **Os textos**, letra por letra:
  - os erros, que são os do PC:
    - "Use um link https://." (o link que não vale; no servidor, também um caminho de arquivo);
    - "Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link." (o link
      fechado, e o endereço recusado);
    - "Sem conexão com a planilha. Fica a última lista.";
    - "A planilha é grande demais (o máximo é 10.000 contatos).";
    - "Não consegui ler a planilha. Ela precisa das colunas Nome e Número.";
  - a página da empresa: "LISTA DE CONTATOS", "Planilha da empresa", "Salvar", "Atualizar agora", "Tirar a lista",
    "Lendo a planilha…", "Atualizada <quando> · <contatos>", "Última lista: <quando> · <contatos>" e a ajuda "Cole
    o link do Google Planilhas, do Google Drive, do OneDrive/SharePoint ou do Dropbox, compartilhado para qualquer
    pessoa com o link.";
  - o link recusado no Salvar: a página de erro com o título "Link inválido" e o texto "Use um link https://.";
  - o `<quando>` e o `<contatos>` seguem o `readTime` e o `contactCount` do PC:
    - "às 14:32" no mesmo dia, e "em 03/12 às 14:32" em outro;
    - "1 contato" e "230 contatos";
    - no servidor, no horário de Brasília (`tempo.Fuso()`); no celular, no fuso do celular;
  - no celular:
    - "Todos", "Meus" e "Empresa" (os filtros; o "Empresa" é também a etiqueta das linhas);
    - "Nenhum contato da empresa." e "Este celular não tem um app de contatos.";
    - "Contato novo" (o nome do "+" para o leitor de tela);
    - a linha das Configurações: "Lista da empresa: <contatos> · atualizada <quando>".
- **Os testes:**
  - nunca falam com a internet de verdade (o Google, a Microsoft, o Dropbox) nem com o chat de produção: as planilhas
    vêm de um servidor de teste no 127.0.0.1;
  - os nomes são os inventados de sempre (Helena Costa, Igor Mendes, Carla Dias, Bruno Lima, Ana Souza);
  - nenhum id ou nome de arquivo real do Drive.
- **O código:**
  - o `chat-servidor` é em português (os identificadores, os comentários e os nomes dos testes);
  - no Android, o pacote novo `agenda` é em português, e o `contacts` e os testes dele seguem com os nomes em inglês
    que já têm;
  - linhas até 120 colunas;
  - no `chat-servidor`, o `gofmt -l .` sai vazio e o `go vet ./...` sai limpo;
  - o `python3 build/check_source_text.py` diz `ok` antes de cada commit.

## Review Focus

1. **A ligação ao chat sai com uma conferência da lista no meio** (o 401 do chat, o evento `fora`, o técnico tirando
   o celular). A resposta que chega depois nunca traz a lista de volta, nem na memória, nem no disco. Teste:
   `a check in flight when the link leaves never brings the list back` (Task 7).
2. **Um servidor do chat sem a rota** (o 0.4.0 responde 404 `naoEncontrado`), um 500, um 429 ou um 200 que não é a
   lista (cortado, outro JSON). O celular fica com o que tinha, não mostra erro e só pede de novo no horário de
   sempre.
   Testes: `a 404 from a chat server without the list keeps no list and asks again only on schedule` e
   `a body that is not the list keeps the list there was` (Task 7).
3. **O link trocado ou tirado na página com uma leitura do link antigo no meio.** A leitura antiga nunca grava. O
   Salvar do link novo, feito no meio, lê o link novo assim que a antiga volta. Testes: `TestLeitor_LinkTrocadoNoMeio`
   e `TestLeitor_TirarNoMeio` (Task 4).
4. **O link colado do jeito que chega do e-mail ou do Explorer:**
   - com os brancos invisíveis nas pontas (o U+00A0 do Outlook) ou entre aspas;
   - um caminho de rede;
   - um link longo demais.

   O Salvar grava o link limpo, ou recusa com "Use um link https://." e não muda nada. Testes:
   `TestPlanilha_SalvarTiraOsBrancosDasPontas` e `TestPlanilha_LinkInvalidoNaoMudaNada` (Task 6).
5. **10.000 contatos da empresa num celular simples:**
   - as linhas da aba são preparadas uma vez por lista;
   - a busca e o Todos não reordenam a lista a cada letra;
   - o mapa dos nomes é feito uma vez por lista, e nunca a cada ligação.

   Testes: `10 000 company rows and 1 000 phone contacts filter within one second` (Task 9) e
   `the names are built once per list` (Task 8).

## Os arquivos

| Arquivo | O que faz | Tarefa |
|---|---|---|
| `chat-servidor/internal/agenda/link.go` | O link colado vira o endereço a baixar; o resultado HTTP | 1 |
| `chat-servidor/internal/agenda/planilha.go` | O CSV e o .xlsx viram os contatos; a regra dos números | 2 |
| `chat-servidor/internal/banco/migracoes/0005_lista_da_empresa.sql`, `banco/listas.go` | A lista no banco | 3 |
| `chat-servidor/internal/agenda/rede.go` | O cliente HTTP seguro | 4 |
| `chat-servidor/internal/agenda/leitor.go` | As leituras: uma por vez em cada empresa, de 15 em 15 minutos | 4 |
| `chat-servidor/internal/api/empresa.go` | `GET /api/v1/empresa/contatos` | 5 |
| `chat-servidor/internal/admin/planilha.go`, `paginas/empresa.html` | O bloco "Lista de contatos" | 6 |
| `android/.../agenda/ListaDaEmpresa.kt`, `ListaApi.kt`, `ArquivoDaLista.kt` | A lista, o cliente e o arquivo | 7 |
| `android/.../agenda/AgendaDaEmpresa.kt`, `LigacaoComALista.kt` | A conferência e a saída com a ligação | 7 |
| `android/.../agenda/NomesDaEmpresa.kt`, `AgendaComAEmpresa.kt` | Os nomes das ligações e do Recentes | 8 |
| `android/.../contacts/ContactsList.kt`, `ContactsScreen.kt` | Os filtros, a junção, o R16 e a busca da aba | 9 |
| `tests/smoke/chat_de_teste.py`, `android/.../androidTest/.../AgendaFlowTest.kt` | A prova de ponta a ponta | 10 |

(`android/...` é `android/app/src/main/java/br/com/starsonic/phone`.)

---

### Task 1: O link da planilha, em Go

**Files:**
- Create: `chat-servidor/internal/agenda/link.go`
- Test: `chat-servidor/internal/agenda/link_test.go`

**Interfaces:**
- Produces (pacote `agenda`):

```go
type Tipo int

const (
	TipoGoogle          Tipo = iota // Google Planilhas
	TipoGooglePublicado             // Google Planilhas publicada na web
	TipoGoogleDrive
	TipoOneDrive
	TipoSharePoint
	TipoDropbox
	TipoOutro // outro https:// e, no modo de teste, o http://127.0.0.1
)

type Fonte struct {
	Tipo     Tipo
	Endereco string // o endereço a baixar
}

func LimparBrancos(texto string) string            // o TrimLinkBlanks
func FonteDe(link string, teste bool) (Fonte, bool) // o CompanySourceFor, sem os caminhos
func NomeDoTipo(t Tipo) string                      // para os logs

type ErroDaBusca int

const (
	BuscaBoa ErroDaBusca = iota
	BuscaFechada
	BuscaSemConexao
	BuscaGrande
)

func ResultadoHTTP(status int, semRede, grande bool, corpo []byte) ErroDaBusca // o FromHttp
```

- [ ] **Step 1: Escrever os testes que falham.** Porte cada `TEST_CASE` de `tests/desktop/test_lista_empresa.cpp` da
  linha 95 ("company link: a Google Sheets link becomes the csv export of its tab") à linha 637 (o fim de "fetch
  result: a body over the limit is too large"). Cada um vira um teste Go (`TestFonteDe_<...>`,
  `TestResultadoHTTP_<...>`), com as mesmas entradas e o mesmo endereço, tipo ou erro esperado. As mudanças:
  - "a path stays a path" e "a file:// link becomes a Windows path" viram um teste só, `TestFonteDe_CaminhoNaoEhLink`:
    cada entrada dos dois dá `ok == false`.
  - Em "what is not an https link or a path is nothing" e nos dois casos dos brancos invisíveis (linhas 383 e 422),
    cada entrada que é um caminho ou um `file://` dá `ok == false`. As entradas `https://` ficam como estão.
  - "company source names are the ones the diagnostics use" vira `TestNomeDoTipo`, com os nomes destes logs:
    "Google Planilhas", "Google Planilhas (publicada)", "Google Drive", "OneDrive", "SharePoint", "Dropbox" e "outro
    site".
  - Novo, `TestFonteDe_ModoDeTeste`:
    - com `teste` verdadeiro, `http://127.0.0.1:8092/contatos.csv` dá
      `Fonte{TipoOutro, "http://127.0.0.1:8092/contatos.csv"}`, e `http://127.0.0.1/x.csv` também;
    - com `teste` verdadeiro, `http://127.0.0.2/x.csv`, `http://localhost/x.csv` e `http://exemplo.com.br/x.csv` dão
      `false`;
    - com `teste` falso, `http://127.0.0.1:8092/contatos.csv` dá `false`.
  - Novo, `TestFonteDe_LinkLongoDemais`: um link `https://exemplo.com.br/` completado até 2048 bytes vale; com 2049
    bytes (contados depois do `LimparBrancos`), dá `false`.

- [ ] **Step 2: Rodar e ver falhar.**
  Run (a fila da máquina, como em `regras.md`):
  `until mkdir /home/claude/starsonic-reunioes/work/trava-suites 2>/dev/null; do sleep 5; done; (cd /home/claude/starsonic-reunioes/chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./internal/agenda/); rmdir /home/claude/starsonic-reunioes/work/trava-suites`
  Expected: FAIL, com `undefined: FonteDe`.

- [ ] **Step 3: Escrever o `link.go`.** Siga `ListaEmpresa.cpp` regra por regra: o `TrimLinkBlanks`, o
  `CompanySourceFor` sem os ramos dos caminhos, o `CompanySourceName` e o `FromHttp`. O comentário de cada função
  aponta a função do C++ que ela porta.
  - O link vale até 2048 bytes, contados depois do `LimparBrancos`.
  - No modo de teste, o `http://` vale só com o host exatamente `127.0.0.1`. O tipo é `TipoOutro`, e o endereço é o
    link como está, sem o `#fragmento`, como no outro `https://`.

- [ ] **Step 4: Rodar e ver passar.** O mesmo comando do Step 2; depois, `gofmt -l .` e `go vet ./internal/agenda/`
  em `chat-servidor`.
  Expected: PASS; o `gofmt -l .` vazio.

- [ ] **Step 5: Commit.**

```bash
git add chat-servidor/internal/agenda/link.go chat-servidor/internal/agenda/link_test.go
git commit -m "feat(chat): o link da planilha da empresa, como no PC"
```

---

### Task 2: A leitura da planilha, em Go

**Files:**
- Create: `chat-servidor/internal/agenda/planilha.go`
- Test: `chat-servidor/internal/agenda/planilha_test.go`
- Test: `chat-servidor/internal/agenda/corrida_test.go` (`//go:build race`) e `sem_corrida_test.go`
  (`//go:build !race`), só com a constante `comCorrida`

**Interfaces:**
- Produces (pacote `agenda`):

```go
type Contato struct {
	Nome   string `json:"nome"`
	Numero string `json:"numero"` // como foi escrito na planilha
	Obs    string `json:"obs,omitempty"`
}

type ErroDaPlanilha int

const (
	PlanilhaBoa ErroDaPlanilha = iota
	PlanilhaIlegivel
	PlanilhaGrande
)

const (
	MaxBytes    = 10485760
	MaxContatos = 10000
)

func LerPlanilha(dados []byte) ([]Contato, ErroDaPlanilha) // o ReadContactSheet
func NormalizarNumero(numero string) string               // o NormalizeDialString, depois de tirar as pontas
```

- [ ] **Step 1: Escrever os testes que falham.**
  - Porte cada `TEST_CASE` de `tests/desktop/test_planilha.cpp` da linha 321 ("a comma separated csv reads the name,
    the number and the note") à linha 834 (o fim de "bytes that are not a sheet are unreadable"). Cada um vira um teste
    Go, com os mesmos bytes e as mesmas expectativas.
  - Porte também os ajudantes do começo do arquivo:
    - o `Zip`, com o `archive/zip`;
    - o `XlsxParts`, o `WithPart` e o `Xlsx`;
    - o `ExcelWorkbook`, com o mesmo texto XML;
    - o `Contacts`, como `"nome|numero|obs"`.
  - As `std::wstring` viram UTF-8.
  - "thousands of number columns do not multiply the work by the rows" tem o limite de 2 s, e de 20 s num build com
    `-race` (a constante `comCorrida`).
  - Novo, `TestNormalizarNumero`:
    - `"+55 (11) 5060-3000"` → `"+551150603000"`;
    - `"ç 😀 #"` → `"ç😀#"`;
    - `"\u00a0 2005\r\n"` → `"2005"`;
    - `"1+2"` → `"12"`;
    - `"+-+1"` → `"+1"`;
    - `"( ) -."` → `""`.
  - Novo, `TestLerPlanilha_NumeroSoComSeparadoresFicaDeFora`: o CSV `"Nome;Número\nAna;( )\nBia;2002\n"` dá só
    `Bia|2002|`, como o `KeepEntries`.

- [ ] **Step 2: Rodar e ver falhar.** O comando da Task 1, Step 2.
  Expected: FAIL, com `undefined: LerPlanilha`.

- [ ] **Step 3: Escrever o `planilha.go`.** Siga a parte de leitura do `Planilha.cpp`; a escrita do exportar não entra.
  - As constantes do C++: `maxParte = 52428800`, `maxColunas = 16384`, `maxProfundidadeXML = 256` e
    `maxAtributosXML = 256`.
  - O `NormalizarNumero`:
    - tira das pontas o espaço, o tab, o CR, o LF e o U+00A0;
    - depois, aplica o `NormalizeDialString`: tira o espaço, o tab, o `-`, o `.`, o `(` e o `)`, e o `+` só fica se é
      o primeiro caractere que sobra.
  - O zip é lido pelo `archive/zip`. O tamanho descompactado de cada parte é conferido antes de descompactar, e a
    leitura dela fica limitada a ele.
  - O XML é lido pelo `encoding/xml` (o `Decoder.Token`, que confere se os elementos fecham), com a profundidade e os
    atributos contados por quem lê.
  - Onde o `encoding/xml` faz diferente de uma expectativa portada, vale a expectativa portada.
  - O CSV é lido pela regra do PC, e não pelo `encoding/csv`. A regra do PC inclui o CR sozinho como fim de linha, o
    separador escolhido pela primeira linha e o Windows-1252.

- [ ] **Step 4: Rodar e ver passar.** O comando do Step 2, também com `-race`; depois, o `gofmt -l .` e o
  `go vet ./internal/agenda/`.
  Expected: PASS nos dois.

- [ ] **Step 5: Commit.**

```bash
git add chat-servidor/internal/agenda/planilha.go chat-servidor/internal/agenda/planilha_test.go \
  chat-servidor/internal/agenda/corrida_test.go chat-servidor/internal/agenda/sem_corrida_test.go
git commit -m "feat(chat): a leitura da planilha de contatos, como no PC"
```

---

### Task 3: A lista da empresa no banco

**Files:**
- Create: `chat-servidor/internal/banco/migracoes/0005_lista_da_empresa.sql`
- Create: `chat-servidor/internal/banco/listas.go`
- Test: `chat-servidor/internal/banco/listas_test.go`
- Modify: `chat-servidor/internal/banco/migracao_test.go`, se ele conta as migrações ou a versão final

**Interfaces:**
- Produces (pacote `banco`):

```go
type ListaDeContatos struct {
	Link     string
	Contatos string // o JSON da última leitura boa (um array); "[]" antes dela
	Versao   string // "" antes da primeira leitura boa
	Quantos  int
	LidaEm   int64  // ms da última leitura boa; 0 antes dela
	Erro     string // o tipo do erro da última leitura (os agenda.Erro*); "" se ela foi boa, ou se ainda não houve
}

func (b *Banco) GuardarLinkDaLista(ctx context.Context, empresaID int64, link string) error
func (b *Banco) ListaDaEmpresa(ctx context.Context, empresaID int64) (ListaDeContatos, bool, error) // false: sem link
func (b *Banco) GuardarLeituraDaLista(ctx context.Context, empresaID int64, link, contatos, versao string,
	quantos int, lidaEm int64) (bool, error) // false: o link já não é esse, e nada mudou
func (b *Banco) GuardarErroDaLista(ctx context.Context, empresaID int64, link, erro string) (bool, error)
func (b *Banco) TirarListaDaEmpresa(ctx context.Context, empresaID int64) error
func (b *Banco) EmpresasComLista(ctx context.Context) ([]int64, error) // em ordem de id
```

- [ ] **Step 1: Escrever os testes que falham** (no `listas_test.go`, com o banco dos testes do pacote):
  - `TestListas_LinkSemLeitura`: depois do `GuardarLinkDaLista(e, "https://exemplo.com.br/a.csv")`, o
    `ListaDaEmpresa` dá `ok` e `{Link, Contatos: "[]", Versao: "", Quantos: 0, LidaEm: 0, Erro: ""}`. Sem link, `ok`
    é falso e o erro é nil.
  - `TestListas_LeituraSoComOMesmoLink`:
    - o `GuardarLeituraDaLista` com o link guardado dá `true` e grava tudo;
    - com outro link, dá `false`, e a lista fica como estava.
  - `TestListas_ErroDeixaAUltimaLista`: depois de uma leitura boa, o `GuardarErroDaLista(e, link, "conexao")` deixa o
    `Contatos`, a `Versao`, o `Quantos` e o `LidaEm`, e grava o `Erro`.
  - `TestListas_LinkNovoDeixaALista`: o `GuardarLinkDaLista` com outro link troca o link, apaga o `Erro` e deixa a
    última lista (o PC faz o mesmo até a primeira leitura boa do link novo).
  - `TestListas_TirarEApagarAEmpresa`:
    - o `TirarListaDaEmpresa` deixa a empresa sem link (`ok` falso). Tirar de novo não é erro;
    - o `ApagarEmpresa` apaga a lista junto (o `ON DELETE CASCADE`).
  - `TestListas_EmpresaQueNaoExiste`: o `GuardarLinkDaLista` e o `TirarListaDaEmpresa` de um id sem empresa dão
    `ErrNaoEncontrado`.
  - `TestListas_EmpresasComLista`: três empresas, duas com link, saem em ordem de id.
  - Na `migracao_test.go`: o banco da versão 4 com empresas e mensagens migra para a 5 e guarda tudo.

- [ ] **Step 2: Rodar e ver falhar.**
  Run: a fila da máquina com `(cd /home/claude/starsonic-reunioes/chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./internal/banco/)`
  Expected: FAIL, com `undefined: ListaDeContatos`.

- [ ] **Step 3: Escrever a migração e o `listas.go`.** A tabela:

```sql
CREATE TABLE listas_de_contatos (
  empresa_id INTEGER PRIMARY KEY REFERENCES empresas(id) ON DELETE CASCADE,
  link TEXT NOT NULL,
  contatos TEXT NOT NULL DEFAULT '[]',
  versao TEXT NOT NULL DEFAULT '',
  quantos INTEGER NOT NULL DEFAULT 0,
  lida_em INTEGER NOT NULL DEFAULT 0,
  erro TEXT NOT NULL DEFAULT ''
);
```

  - O `GuardarLeituraDaLista` e o `GuardarErroDaLista` só mudam a linha `WHERE empresa_id = ? AND link = ?`. Nenhuma
    linha mudada dá `false` e nenhum erro.
  - O `GuardarLinkDaLista` confere a empresa e grava o link numa transação só.

- [ ] **Step 4: Rodar e ver passar** o pacote `banco` inteiro, com `-race`.
  Expected: PASS.

- [ ] **Step 5: Commit.**

```bash
git add chat-servidor/internal/banco/migracoes/0005_lista_da_empresa.sql chat-servidor/internal/banco/listas.go \
  chat-servidor/internal/banco/listas_test.go chat-servidor/internal/banco/migracao_test.go
git commit -m "feat(chat): a lista de contatos da empresa no banco (migração 5)"
```

---

### Task 4: O leitor da planilha no servidor

**Files:**
- Create: `chat-servidor/internal/agenda/rede.go`
- Test: `chat-servidor/internal/agenda/rede_test.go`
- Create: `chat-servidor/internal/agenda/leitor.go`
- Test: `chat-servidor/internal/agenda/leitor_test.go`
- Modify: `chat-servidor/internal/servidor/servidor.go` (no `rodar`)

**Interfaces:**
- Consumes:
  - da Task 1: `FonteDe`, `NomeDoTipo`, `ResultadoHTTP` e `ErroDaBusca`;
  - da Task 2: `LerPlanilha`, `Contato` e `MaxBytes`;
  - da Task 3: `GuardarLeituraDaLista`, `GuardarErroDaLista`, `ListaDaEmpresa` e `EmpresasComLista`.
- Produces (pacote `agenda`):

```go
// Os tipos de erro guardados no banco (banco.ListaDeContatos.Erro).
const (
	ErroLink       = "link"
	ErroFechado    = "fechado"
	ErroEndereco   = "endereco" // o leitor recusou o endereço (seção "O leitor do servidor" das Global Constraints)
	ErroSemConexao = "conexao"
	ErroGrande     = "grande"
	ErroIlegivel   = "ilegivel"
)

func TextoDoErro(erro string) string // os textos das Global Constraints; ErroEndereco tem o texto do ErroFechado

type Config struct {
	Banco   *banco.Banco
	Relogio tempo.Relogio
	Versao  string // a do servidor, para o User-Agent
	Teste   bool   // o modo de teste: também o http://127.0.0.1
}

func NovoLeitor(c Config) *Leitor
func (l *Leitor) Pedir(empresaID int64)      // volta na hora; com uma leitura da empresa aberta, roda de novo uma vez
func (l *Leitor) Lendo(empresaID int64) bool // uma leitura aberta ou esperando a vez: "Lendo a planilha…"
func (l *Leitor) Varrer(ctx context.Context) // pede as empresas com link cuja última tentativa tem 15 min ou mais
func (l *Leitor) Rodar(ctx context.Context)  // Varrer na partida e a cada minuto; no fim do ctx, o Parar
func (l *Leitor) Esperar()                   // espera as leituras abertas, e as de novo, acabarem
func (l *Leitor) Parar()                     // cancela as leituras abertas e espera; depois dele, Pedir não faz nada
```

- O `rede.go` é interno ao pacote: `permitido(ip netip.Addr, teste bool) bool` e o cliente que o usa na conexão
  (o `net.Dialer.Control`), com um erro próprio, `errEnderecoRecusado`.

- [ ] **Step 1: Escrever os testes do `rede.go` que falham** (`package agenda`):
  - `TestPermitido`, em tabela. Com `teste` falso, dão `false`:
    - `127.0.0.1`, `127.0.0.2`, `::1`, `0.0.0.0` e `::`;
    - `10.1.2.3`, `172.16.0.1`, `192.168.1.1` e `fc00::1`;
    - `169.254.169.254` e `fe80::1`;
    - `100.64.0.1`, `192.0.0.8` e `198.18.0.1`;
    - `224.0.0.1` e `::ffff:10.0.0.1`.

    Dão `true`: `8.8.8.8`, `200.160.2.3` e `2606:4700::1111`. Com `teste` verdadeiro, só o `127.0.0.1` muda (para
    `true`).
  - `TestPermitido_EnderecoDestaMaquina`: um endereço de `net.InterfaceAddrs()` que não é de loopback (se houver um)
    dá `false`.
  - `TestDiscar_RecusaAntesDeConectar`: o cliente de verdade (com `teste` falso) pedindo `https://127.0.0.1:<porta>/`
    de um `httptest.NewTLSServer` dá um erro com `errors.Is(err, errEnderecoRecusado)`, e o servidor de teste não vê
    nenhuma conexão.

- [ ] **Step 2: Escrever os testes do leitor que falham** (`package agenda`):
  - **O ambiente dos testes:**
    - a planilha vem de um `httptest.NewServer` no 127.0.0.1, com `Teste: true`;
    - o banco é o do `bancotest`, com o relógio `tempo.NovoTeste`;
    - os prazos são variáveis do pacote (`prazoConexao`, `prazoLeitura`, `maxJSON`, `intervaloDaLeitura`), que os
      testes encurtam;
    - o CSV padrão é `"Nome;Número;Observação\nHelena Costa;2005;Financeiro\nIgor Mendes;2006;\nCarla Dias;(11) 3456-7890;\n"`.
  - `TestLeitor_LeCSVEGuarda`: depois do `Pedir` e do `Esperar`, o `ListaDaEmpresa` dá:
    - `Quantos` 3 e `Erro` "";
    - o `LidaEm` do relógio;
    - o `Contatos`
      `[{"nome":"Helena Costa","numero":"2005","obs":"Financeiro"},{"nome":"Igor Mendes","numero":"2006"},{"nome":"Carla Dias","numero":"(11) 3456-7890"}]`;
    - a `Versao` com 32 caracteres hexadecimais: os 16 primeiros bytes do SHA-256 desse JSON.
  - `TestLeitor_MesmaPlanilhaMesmaVersao`: a mesma planilha lida de novo dá a mesma `Versao`; outra planilha dá outra.
  - `TestLeitor_FalhaDeixaAUltimaLista`: depois de uma leitura boa, um 500 dá `Erro` "conexao" e deixa a `Versao`, o
    `Quantos` e o `LidaEm` de antes.
  - `TestLeitor_Fechado`: o 403 dá "fechado"; o 200 com `<!DOCTYPE html><html>` também.
  - `TestLeitor_Ilegivel`: o 200 com `"so,uma,coluna\nsem,numero,aqui\n"` dá "ilegivel".
  - `TestLeitor_Grande`:
    - um corpo sem fim dá "grande" antes do prazo;
    - o manipulador do servidor de teste vê a conexão fechada antes de escrever 12 MiB;
    - uma planilha cujo JSON passa do `maxJSON` (encurtado no teste) dá "grande".
  - `TestLeitor_Tempo`: um manipulador que espera mais que o `prazoLeitura` (encurtado para 200 ms) dá "conexao".
  - `TestLeitor_Redirecionamentos`:
    - 5 redirecionamentos (302) no 127.0.0.1 leem a planilha;
    - 6 dão "conexao";
    - um para `http://127.0.0.2:<porta>/` dá "conexao" (o esquema recusado não é seguido);
    - um para `https://10.0.0.1/x.csv` dá "endereco", sem conexão nenhuma.
  - `TestLeitor_UserAgent`: o GET leva `StarsonicChat/0.5.0-teste (+https://github.com/LucasCPena/starsonic-phone)`
    com a `Versao` "0.5.0-teste".
  - `TestLeitor_UmaPorVezEDeNovo`:
    - o manipulador segura a primeira leitura;
    - dois `Pedir` no meio dela dão, no fim, exatamente 2 GETs (a aberta e uma de novo);
    - o `Lendo` é verdadeiro no meio e falso depois do `Esperar`.
  - `TestLeitor_LinkTrocadoNoMeio` (Review Focus 3):
    - com a leitura do link A segurada, o `GuardarLinkDaLista(B)` e um `Pedir`;
    - ao soltar, nada do A é gravado, e a planilha do B é a guardada.
  - `TestLeitor_TirarNoMeio` (Review Focus 3): com a leitura segurada, o `TirarListaDaEmpresa`; ao soltar, a empresa
    continua sem link (`ok` falso).
  - `TestLeitor_Varrer`:
    - duas empresas com link: o `Varrer` lê as duas;
    - com o relógio 14 min depois, o `Varrer` não lê nada;
    - com 15 min, lê as duas de novo.
  - `TestLeitor_QuatroDeUmaVez`: seis empresas com o manipulador segurando todas; no máximo 4 GETs ficam abertos ao
    mesmo tempo, e as seis acabam lidas.
  - `TestLeitor_LogSemLinkNemContatos`:
    - o log (um `slog` num buffer) de uma leitura boa e de uma que falha tem o id da empresa, "outro site", a
      quantidade e o tipo do erro;
    - ele não tem o link, nem "Helena", nem "2005".
  - `TestLeitor_PararEsperaAsLeituras`:
    - o `Parar` com uma leitura segurada volta depois de cancelá-la;
    - um `Pedir` depois dele não faz pedido nenhum.

- [ ] **Step 3: Rodar e ver falhar.** O comando da Task 1, Step 2, com `-race`.
  Expected: FAIL, com `undefined: NovoLeitor`.

- [ ] **Step 4: Escrever o `rede.go` e o `leitor.go`.**
  - **O cliente:**
    - `http.Client{Timeout: prazoLeitura}`, com um `CheckRedirect` que para no 6º e recusa o destino que não é
      `https://` (no modo de teste, aceita também o `http://` com o host `127.0.0.1`). O redirecionamento recusado
      devolve a resposta 3xx (`http.ErrUseLastResponse`), que o `ResultadoHTTP` julga como sem conexão;
    - o `http.Transport` com `Proxy` nil e o `DialContext` de um `net.Dialer{Timeout: prazoConexao, Control: ...}`
      que chama o `permitido`.
  - **Uma leitura** (com o ctx do leitor):
    1. lê o link no banco;
    2. o `FonteDe`; um link que não vale dá `ErroLink`;
    3. o GET, com o corpo lido até `MaxBytes + 1`;
    4. o `ResultadoHTTP`; o erro do `errEnderecoRecusado` dá `ErroEndereco`, e outro erro de rede, `ErroSemConexao`;
    5. o `LerPlanilha`;
    6. o `json.Marshal` dos contatos (`[]` para nenhum), com o `maxJSON` de 16 MiB;
    7. a versão;
    8. o `GuardarLeituraDaLista` ou o `GuardarErroDaLista`, sempre com o link lido no passo 1.
  - **Os logs:** `slog.Info("lista da empresa: lida", "empresa", id, "tipo", NomeDoTipo(t), "contatos", n)` e
    `slog.Warn("lista da empresa: erro", "empresa", id, "tipo", ..., "erro", tipoDoErro)`. Nunca o link.
  - **O que fica na memória:** a última tentativa de cada empresa, no relógio do leitor (a de qualquer leitura conta
    para os 15 minutos). Ela some com o processo: na partida, todas as empresas com link são lidas, 4 de cada vez.
  - **O `rodar` do `servidor.go`:**
    - cria o `agenda.NovoLeitor(agenda.Config{Banco: b, Relogio: tempo.Real(), Versao: c.Versao, Teste: teste})`
      antes do `montar`;
    - roda o `leitor.Rodar(ctxTarefas)` numa goroutine;
    - o defer espera essa goroutine, como as do `loc` e do `mp`.

- [ ] **Step 5: Rodar e ver passar** o `chat-servidor` inteiro, com `-race`
  (`go test -race ./...`, na fila da máquina); depois, o `gofmt -l .` e o `go vet ./...`.
  Expected: PASS; o `gofmt -l .` vazio.

- [ ] **Step 6: Commit.**

```bash
git add chat-servidor/internal/agenda/rede.go chat-servidor/internal/agenda/rede_test.go \
  chat-servidor/internal/agenda/leitor.go chat-servidor/internal/agenda/leitor_test.go \
  chat-servidor/internal/servidor/servidor.go
git commit -m "feat(chat): o leitor da planilha, só https e sem endereço interno"
```

---

### Task 5: A lista pela API

**Files:**
- Create: `chat-servidor/internal/api/empresa.go`
- Modify: `chat-servidor/internal/api/api.go` (a rota)
- Test: `chat-servidor/internal/api/empresa_test.go`
- Modify: `docs/chat-protocolo.md` (a seção 14 nova)

**Interfaces:**
- Consumes: `banco.ListaDaEmpresa` e `banco.ListaDeContatos` (Task 3).
- Produces: `GET /api/v1/empresa/contatos`, com a chave do aparelho e sem pessoa:
  - **Sem lista** (sem link, ou sem leitura boa): 200 com `{"versao":"","lidaEm":0,"contatos":[]}` e sem `ETag`.
  - **Com lista:** 200 com `{"versao":"<versão>","lidaEm":<ms>,"contatos":<o JSON guardado>}`.
    - O `ETag` é `"<versão>"`.
    - O `If-None-Match` dá 304, sem corpo e com o mesmo `ETag`, quando:
      - uma das entradas (separadas por vírgula, sem as pontas e sem o `W/`) é igual ao `ETag`;
      - ou o cabeçalho é `*`.
  - **Os cabeçalhos:** o 200 e o 304 levam `Cache-Control: private, no-cache`. O 200 leva
    `Content-Type: application/json; charset=utf-8` e `X-Content-Type-Options: nosniff`.
  - **O gzip:** quando o `Accept-Encoding` tem o `gzip` com q diferente de 0, o corpo vai em gzip, com
    `Content-Encoding: gzip` e `Vary: Accept-Encoding`.
  - **A chave:** a que falta, ou a de um aparelho tirado, dá o 401 `chave` de sempre. O pedido conta nos 600 por
    minuto.

- [ ] **Step 1: Escrever os testes que falham** (com o `apitest`; a lista entra pelo banco da Task 3):
  - `TestContatosDaEmpresa_SemLista`:
    - 200 com o corpo exato `{"versao":"","lidaEm":0,"contatos":[]}` (o JSON decodificado);
    - sem `ETag`, e com `Cache-Control: private, no-cache`.
  - `TestContatosDaEmpresa_ComLista`:
    - a lista gravada com a versão `"0123456789abcdef0123456789abcdef"` dá o `versao`, o `lidaEm` e os contatos na
      ordem;
    - o `obs` só aparece quando não é vazio;
    - o `ETag` é `"0123456789abcdef0123456789abcdef"`.
  - `TestContatosDaEmpresa_304`:
    - o `If-None-Match` igual dá 304, com o corpo vazio e o mesmo `ETag`;
    - `"outra"` dá 200;
    - `W/"<versão>"`, `"a", "<versão>"` e `*` dão 304.
  - `TestContatosDaEmpresa_Gzip`:
    - o `Accept-Encoding: gzip` (posto à mão no pedido) dá o `Content-Encoding: gzip` e o `Vary`, e o corpo
      descompactado é o mesmo JSON;
    - `gzip;q=0` e o pedido sem o cabeçalho dão o JSON sem compactar.
  - `TestContatosDaEmpresa_SoDaPropriaEmpresa`: com a lista só na empresa A, o aparelho da empresa B recebe a lista
    vazia, e o corpo não tem "Helena".
  - `TestContatosDaEmpresa_SemPessoa`: o aparelho ligado sem pessoa entrada recebe 200.
  - `TestContatosDaEmpresa_Chave`: sem a chave, e com a de um aparelho tirado (`DELETE /api/v1/computadores/eu`), dão
    o 401 `chave`.
  - `TestContatosDaEmpresa_ListaTirada`: depois do `TirarListaDaEmpresa`, o mesmo aparelho recebe a lista vazia, sem
    `ETag`.

- [ ] **Step 2: Rodar e ver falhar.** A fila da máquina com `go test ./internal/api/ -run TestContatosDaEmpresa`.
  Expected: FAIL, com 404 em vez de 200.

- [ ] **Step 3: Escrever o `empresa.go`** com
  `func (s *servidor) contatosDaEmpresa(w http.ResponseWriter, r *http.Request)`. No `api.go`:
  `mux.HandleFunc("GET /api/v1/empresa/contatos", s.autenticar(s.contatosDaEmpresa))`. O corpo do 200 é montado em
  volta do JSON guardado, sem decodificar e codificar de novo.

- [ ] **Step 4: Escrever a seção 14 do `docs/chat-protocolo.md`, "A lista de contatos da empresa".** Ela diz:
  - desde qual versão a rota existe: o chat 0.5.0;
  - o objeto, a rota, o 304 pelo `ETag`, o gzip e a lista vazia;
  - que um chat mais antigo responde 404 `naoEncontrado`;
  - que o PC ainda não pede a lista;
  - o limite de 600 pedidos por minuto (a seção 8).

  Use a mesma forma da seção 13: o parágrafo de abertura, os objetos num bloco `json` e a tabela das operações.

- [ ] **Step 5: Rodar e ver passar** o pacote `api` inteiro, com `-race`; depois, o `gofmt -l .` e o `go vet ./...`.
  Expected: PASS.

- [ ] **Step 6: Commit.**

```bash
git add chat-servidor/internal/api/empresa.go chat-servidor/internal/api/api.go \
  chat-servidor/internal/api/empresa_test.go docs/chat-protocolo.md
git commit -m "feat(chat): a lista de contatos da empresa pela API, com ETag e gzip"
```

---

### Task 6: O bloco "Lista de contatos" na página da empresa

**Files:**
- Create: `chat-servidor/internal/admin/planilha.go`
- Modify: `chat-servidor/internal/admin/admin.go` (o `Deps.Agenda`, as rotas, o `telaEmpresa.Lista` e o `empresa`)
- Modify: `chat-servidor/internal/admin/paginas/empresa.html`
- Modify: `chat-servidor/internal/admin/estatico/estilo.css` (só se o bloco precisar de um estilo que a página não
  tem)
- Modify: `chat-servidor/internal/servidor/servidor.go` (o `Deps.Agenda`, passado ao `admin.Deps`)
- Test: `chat-servidor/internal/admin/planilha_test.go` (de fora, com o `novoPainelCom`)
- Test: `chat-servidor/internal/admin/planilha_interno_test.go` (o `situacaoDaLista`)
- Modify: `docs/chat-servidor.md` (a seção 15 nova)

**Interfaces:**
- Consumes:
  - da Task 1: `agenda.LimparBrancos`, `agenda.FonteDe` e `agenda.NomeDoTipo`;
  - da Task 4: `agenda.Leitor` (`Pedir`, `Lendo`, `Esperar`) e `agenda.TextoDoErro`;
  - da Task 3: `banco.GuardarLinkDaLista`, `ListaDaEmpresa` e `TirarListaDaEmpresa`.
- Produces:
  - `admin.Deps.Agenda *agenda.Leitor` e `servidor.Deps.Agenda *agenda.Leitor`. Com nil, a página não tem o bloco, e
    as rotas dele não existem (como a localização).
  - As rotas, todas com o csrf e a sessão de sempre, e um 303 para a página da empresa no fim:
    - `POST /admin/empresas/{id}/planilha`, com o campo `link`:
      - o `LimparBrancos` do campo;
      - vazio, faz o mesmo que o Tirar a lista;
      - com mais de 2048 bytes, ou sem `FonteDe(link, p.teste)`, mostra a página de erro 400 ("Link inválido" / "Use
        um link https://.") e não muda nada;
      - senão, o `GuardarLinkDaLista` e o `Pedir`.
    - `POST /admin/empresas/{id}/planilha/atualizar`: o `Pedir`, se a empresa tem link.
    - `POST /admin/empresas/{id}/planilha/tirar`: o `TirarListaDaEmpresa`.
  - `func situacaoDaLista(l banco.ListaDeContatos, temLink, lendo bool, agora time.Time) []string`:
    - lendo: `["Lendo a planilha…"]`;
    - com erro: `[TextoDoErro(l.Erro)]`, mais `"Última lista: <quando> · <contatos>"` se `LidaEm > 0`;
    - com uma leitura boa: `["Atualizada <quando> · <contatos>"]`;
    - sem link, ou com link e sem nenhuma leitura ainda: nenhuma linha.

- [ ] **Step 1: Escrever os testes que falham.**
  - **O ambiente:**
    - o painel do `novoPainelCom`, com um `agenda.NovoLeitor` (o `Teste: true`, o banco e o relógio do ambiente), um
      `t.Cleanup(leitor.Parar)` e um `httptest.NewServer` com o CSV de três contatos da Task 4;
    - o relógio do `apitest` começa em 04/11/2026, 12:00 UTC, que são 09:00 em Brasília;
    - o `Esperar` do leitor vem antes de cada leitura da página.
  - `TestPlanilha_SalvarLeEMostra`:
    - o POST com o link do servidor de teste dá 303 para `/admin/empresas/<id>`;
    - a página mostra "LISTA DE CONTATOS", o campo com o link, "Atualizada às 09:00 · 3 contatos", "Atualizar agora"
      e "Tirar a lista".
  - `TestPlanilha_SalvarTiraOsBrancosDasPontas` (Review Focus 4): o link entre aspas, com um U+00A0 e um espaço em
    cada ponta, fica gravado sem eles (o `ListaDaEmpresa`), e a leitura acontece.
  - `TestPlanilha_LinkInvalidoNaoMudaNada` (Review Focus 4):
    - casos: `\\servidor\pasta\contatos.csv`, `C:\contatos.csv`, `file:///C:/contatos.csv`,
      `http://exemplo.com.br/x.csv`, e um `https://` de 2049 bytes;
    - cada um dá 400, com "Link inválido" e "Use um link https://.";
    - o link e a lista de antes ficam como estavam.
  - `TestPlanilha_SalvarVazioTiraALista`: o Salvar com o campo vazio tira a lista.
  - `TestPlanilha_AtualizarAgora`: com o CSV trocado por um de 4 contatos, o Atualizar agora dá "Atualizada às 09:00
    · 4 contatos".
  - `TestPlanilha_Tirar`:
    - depois do Tirar a lista, a empresa fica sem link;
    - a página mostra o campo vazio, só o Salvar, e nenhuma linha de situação.
  - `TestPlanilha_ErroEUltimaLista`: depois de uma leitura boa, com o servidor de teste respondendo 500, o Atualizar
    agora dá "Sem conexão com a planilha. Fica a última lista." e "Última lista: às 09:00 · 3 contatos".
  - `TestPlanilha_Lendo`: com a leitura segurada pelo manipulador, a página mostra "Lendo a planilha…".
  - `TestPlanilha_CsrfErrado`: as três rotas sem o csrf certo são recusadas como as da localização, e nada muda.
  - `TestPlanilha_EmpresaQueNaoExiste`: as três rotas com um id sem empresa dão 404.
  - `TestPlanilha_SemOLeitor`: o painel sem o `Agenda` não tem "LISTA DE CONTATOS", e as três rotas dão 404.
  - `TestPlanilha_LogSemLink`: o log do Salvar tem "admin: planilha da empresa", o usuário, a empresa e "outro site",
    e não tem o link.
  - `TestSituacaoDaLista` (interno), em tabela:
    - lendo;
    - erro sem leitura boa: só o texto;
    - erro com leitura boa: as duas linhas;
    - "Atualizada às 09:00 · 230 contatos";
    - "Atualizada em 03/11 às 09:00 · 1 contato", com a leitura no dia anterior;
    - sem link: nenhuma linha.

- [ ] **Step 2: Rodar e ver falhar.** A fila da máquina com
  `go test ./internal/admin/ -run 'Planilha|SituacaoDaLista'`.
  Expected: FAIL.

- [ ] **Step 3: Escrever o `planilha.go`, o bloco do `empresa.html` e as ligações.**
  - **O bloco** vem depois do cartão da localização (ou do código, sem ela) e antes de "PESSOAS NO CHAT", com as
    classes que a página já tem (`cartao`, `rotulo`, `campo`, `botao`, `ajuda`). Ele tem:
    - o título "LISTA DE CONTATOS";
    - o formulário do Salvar, com o rótulo "Planilha da empresa" no campo `link` (o `type="url"`, o
      `autocomplete="off"` e o valor guardado) e o botão "Salvar";
    - a ajuda;
    - a situação, num `<p>` com `data-ao-vivo="lista"`, que a página atualiza a cada 30 s;
    - com link, os formulários do "Atualizar agora" e do "Tirar a lista".
  - **Os logs:** `slog.Info("admin: planilha da empresa", "usuario", s.Usuario, "empresa", id, "tipo", NomeDoTipo(...))`
    e `slog.Info("admin: lista da empresa tirada", "usuario", s.Usuario, "empresa", id)`.
  - **No `servidor.go`:** o `rodar` passa ao `montar` o leitor da Task 4, e o `montar` o passa ao `admin.Deps`.

- [ ] **Step 4: Escrever a seção 15 do `docs/chat-servidor.md`, "A lista de contatos da empresa"**, no tom das
  seções 13 e 14. Ela diz:
  - **o bloco da página:** o link de cada tipo, o Salvar, o Atualizar agora, o Tirar a lista e o que cada linha da
    situação quer dizer;
  - **as leituras:** a cada 15 minutos, e na partida do serviço;
  - **a saída para a internet:** a VM precisa sair pela porta 443 para os sites das planilhas (`docs.google.com`,
    `drive.google.com`, `drive.usercontent.google.com`, `*.sharepoint.com`, `onedrive.live.com`, `1drv.ms`,
    `www.dropbox.com` e `*.dropboxusercontent.com`);
  - **o que o leitor recusa:** os endereços internos e o http;
  - **a cópia de segurança:** a lista vai junto com o banco;
  - **os logs:** nunca levam o link.

- [ ] **Step 5: Rodar e ver passar** o `chat-servidor` inteiro, com `-race`; depois, o `gofmt -l .` e o
  `go vet ./...`.
  Expected: PASS.

- [ ] **Step 6: Commit.**

```bash
git add chat-servidor/internal/admin/planilha.go chat-servidor/internal/admin/admin.go \
  chat-servidor/internal/admin/paginas/empresa.html chat-servidor/internal/admin/planilha_test.go \
  chat-servidor/internal/admin/planilha_interno_test.go chat-servidor/internal/servidor/servidor.go \
  docs/chat-servidor.md
git commit -m "feat(chat): a planilha da empresa na página de administração"
```

  (Mais o `estilo.css`, se ele mudou.)

---

### Task 7: A lista da empresa no Android

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/ListaDaEmpresa.kt`
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/ListaApi.kt`
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/ArquivoDaLista.kt`
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/AgendaDaEmpresa.kt`
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/LigacaoComALista.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/App.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/service/SipService.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt` (o `onStart` e o `onLinked`)
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/OkListaApiTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/ArquivoDaListaTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/AgendaDaEmpresaTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/LigacaoComAListaTest.kt`

**Interfaces:**
- Consumes:
  - a API da Task 5;
  - `chat.Resposta`, `chat.ChatStore`, `chat.ChatLink` e `chat.clienteDoChat()`;
  - `core.Clock` (nos testes, o `core.FakeClock`).
- Produces (pacote `br.com.starsonic.phone.agenda`):

```kotlin
data class ContatoDaEmpresa(val nome: String, val numero: String, val obs: String) // toString sem nome e sem número
// O toString da ListaGuardada mostra só a versão e quantos contatos.
data class ListaGuardada(val versao: String, val lidaEm: Long, val contatos: List<ContatoDaEmpresa>)

fun lerListaJson(texto: String): ListaGuardada? // null: não é a lista

interface ListaApi {
    /** Ok(null): 304 (sem mudança). Ok(lista): 200; a versão "" é a empresa sem lista. */
    fun buscar(chave: String, versao: String?): Resposta<ListaGuardada?>
}
class OkListaApi(cliente: OkHttpClient, base: () -> String, userAgent: String) : ListaApi

/** A dona é o SHA-256 da chave da ligação, em hexadecimal: a lista vale só com essa ligação. */
fun donaDa(chave: String): String
class ArquivoDaLista(arquivo: () -> File) {
    fun ler(dona: String): ListaGuardada? // outra dona, ou o arquivo ilegível: apaga o arquivo e dá null
    fun gravar(dona: String, lista: ListaGuardada) // atômico (temporário e rename); lança IOException
    fun apagar()
}

class AgendaDaEmpresa(
    api: ListaApi,
    ligacao: ChatStore,
    arquivo: ArquivoDaLista,
    clock: Clock,
    note: (String) -> Unit,
) {
    val lista: StateFlow<ListaGuardada?>
    fun comecar()         // o serviço: lê o arquivo, confere já e de 60 em 60 min
    fun parar()           // as conferências de hora em hora param
    fun conferirAgora()   // logo depois de ligar ao chat
    fun voltouAoApp()     // a volta ao app: confere se a última conferência foi há 15 min ou mais
    fun apagar()          // a ligação saiu: a lista sai da memória na hora, e do disco no relógio dela
}

class LigacaoComALista(dentro: ChatStore, listaSaiu: () -> Unit) : ChatStore // o clear() também tira a lista
```

  Os nomes (o `NomesDaEmpresa` e o campo `nomes`) são da Task 8.

- [ ] **Step 1: Escrever os testes que falham.**
  - **`OkListaApiTest`** (MockWebServer):
    - **o pedido:** um GET de `/api/v1/empresa/contatos` com `Authorization: Bearer <chave>`, o User-Agent e
      `If-None-Match: "<versão>"`, este só com uma versão não vazia;
    - **as respostas:**
      - o 200 dá os contatos na ordem, com o `obs` que falta como "";
      - o 304 dá `Ok(null)`;
      - o 401 `chave` dá `Recusa(401, "chave")`;
      - o 404 `naoEncontrado` dá `Recusa(404, "naoEncontrado")`;
      - o 500 dá `Recusa(500, "")`;
    - **o corpo que não é a lista:**
      - casos: um JSON cortado, `{"outra":1}`, um item sem `nome` ou sem `numero` (o item fica de fora; o resto vale),
        e mais de 10.000 contatos;
      - os que não são a lista dão `SemRede` (o item sem `nome` ou sem `numero` só fica de fora);
    - **o tamanho:** um corpo de 16 MiB e 1 byte dá `SemRede`;
    - **o gzip:** o corpo em gzip (o `Content-Encoding`) é lido.
  - **`ArquivoDaListaTest`** (uma pasta temporária):
    - o gravar e o ler devolvem a mesma lista;
    - o ler com outra dona dá null e apaga o arquivo;
    - um arquivo ilegível dá null e é apagado;
    - o apagar;
    - nenhum temporário fica na pasta depois do gravar;
    - o arquivo não tem a chave (só a dona).
  - **`AgendaDaEmpresaTest`** (`FakeClock`, uma `ListaApi` falsa que guarda os pedidos, um `ChatStore` falso e um
    `ArquivoDaLista` numa pasta temporária):
    - `the stored list shows at start before the check answers`;
    - `a 200 keeps the list in memory and on disk`, com a nota "lista da empresa: 3 contatos";
    - `a 304 keeps the list and the request carried its version`, com a nota "lista da empresa: sem mudança";
    - `an empty version means no list and deletes the file`;
    - `a 401 key removes the list and the link when the link is still the same`;
    - `network errors keep the list` (o `SemRede`, o 500 e o 429);
    - `a 404 from a chat server without the list keeps no list and asks again only on schedule` (Review Focus 2):
      depois do 404, nenhum pedido até a próxima hora;
    - `a body that is not the list keeps the list there was` (Review Focus 2);
    - `without the link there is no request and no list`;
    - `a list stored for another link is not shown and its file is deleted`;
    - `the service checks every hour and stops with parar`: os pedidos em 0, 60 e 120 min; nenhum depois do `parar`;
    - `back to the app checks only after 15 minutes`: 14 min depois, nenhum pedido; com 15, um;
    - `conferirAgora checks at once`;
    - `a check in flight when the link leaves never brings the list back` (Review Focus 1):
      - a API falsa limpa o `ChatStore` falso e chama o `apagar()` no meio do pedido, e depois responde 200;
      - no fim, `lista.value` é null e o arquivo não existe;
    - `apagar empties the memory at once, from any thread`;
    - `the notes never carry a name, a number or the key`.
  - **`LigacaoComAListaTest`:**
    - o `clear()` limpa a de dentro e chama o `listaSaiu`, nessa ordem;
    - o `load`, o `save` e as marcas da explicação passam direto.

- [ ] **Step 2: Rodar e ver falhar.**
  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.agenda.*'`
  Expected: FAIL (a compilação dos testes).

- [ ] **Step 3: Escrever o pacote `agenda`.**
  - **O arquivo:** `{"dona":"<hex>","versao":"…","lidaEm":<ms>,"contatos":[{"nome","numero","obs"}]}`, em
    `File(filesDir, "lista-da-empresa.json")`, fora do cache.
  - **O `OkListaApi`:**
    - lê o corpo até 16 MiB, como o `OkConversasApi` lê os dele;
    - deixa o gzip com a OkHttp, sem pôr o `Accept-Encoding`;
    - a falha de rede, de tempo ou de TLS vira `SemRede`, sem o texto da exceção.
  - **O `AgendaDaEmpresa`:**
    - faz tudo no relógio dele (um `DeviceClock` só dele, no `App`): a leitura do arquivo, a rede e a gravação;
    - **uma conferência:**
      1. sem ligação, apaga a lista;
      2. com ligação, a dona é `donaDa(chave)`, e a lista de agora é a da memória, ou a do arquivo com essa dona;
      3. o `buscar(chave, versão de agora)`;
      4. **antes de gravar a resposta,** confere de novo, no `ligacao.load()`, se a ligação ainda tem a mesma chave.
         Se não tem, a resposta é jogada fora (Review Focus 1);
    - **o `apagar()`:** a memória fica null na hora; o arquivo sai num aviso do relógio, sem esperar o disco;
    - **o 401 `chave`:** o `apagar()`, e o `ligacao.clear()` só se a chave gravada ainda é a recusada (como o
      `ChatSessao`);
    - **a hora da última conferência:** só na memória. A que falhou também conta para os 15 minutos.
  - **No `App`:**
    - `val agendaDaEmpresa: AgendaDaEmpresa by lazy`, com o
      `OkListaApi(clienteHttpDoChat, { chatBase }, "$USER_AGENT/${BuildConfig.VERSION_NAME}")`, o
      `ArquivoDaLista { File(filesDir, "lista-da-empresa.json") }`, um `DeviceClock()` só dele e o `::note`;
    - o `chatStore` passa a ser `LigacaoComALista(PreferencesChatStore(this)) { agendaDaEmpresa.apagar() }`. O
      comentário dele diz que o `clear()` também tira a lista.
  - **No `SipService`:** o `onCreate` chama o `app.agendaDaEmpresa.comecar()` depois do `app.chat.start()`, e o
    `onDestroy` chama o `parar()`, junto do `app.chat.stop()`.
  - **No `MainActivity`:** o `onStart` chama o `app.agendaDaEmpresa.voltouAoApp()`, e o `onLinked` da tela Chat da
    empresa chama o `conferirAgora()`.

- [ ] **Step 4: Rodar e ver passar.** O comando do Step 2, e depois o `testDebugUnitTest` inteiro.
  Expected: PASS nos dois.

- [ ] **Step 5: Commit.**

```bash
git add android/app/src/main/java/br/com/starsonic/phone/agenda \
  android/app/src/test/java/br/com/starsonic/phone/agenda \
  android/app/src/main/java/br/com/starsonic/phone/App.kt \
  android/app/src/main/java/br/com/starsonic/phone/service/SipService.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt
git commit -m "feat(android): a lista da empresa vem do chat e fica no celular"
```

---

### Task 8: Os nomes da lista nas ligações, no Recentes e no Rediscar

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/NomesDaEmpresa.kt`
- Create: `android/app/src/main/java/br/com/starsonic/phone/agenda/AgendaComAEmpresa.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/agenda/AgendaDaEmpresa.kt` (o `normalizar` e o `nomes`,
  que segue a lista)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/App.kt` (o `contacts` e o `normalizar` do
  `agendaDaEmpresa`)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/main/RecentsScreen.kt` e `main/DialerScreen.kt` (a chave
  `nomesMudaram`)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt` (passa a versão da lista)
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/NomesDaEmpresaTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/AgendaComAEmpresaTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/call/CallManagerTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/agenda/AgendaDaEmpresaTest.kt`

**Interfaces:**
- Consumes: `ListaGuardada`, `ContatoDaEmpresa` e `AgendaDaEmpresa` (Task 7); `contacts.ContactsSource`.
- Produces:

```kotlin
class NomesDaEmpresa(lista: ListaGuardada, normalizar: (String) -> String) {
    fun nomeDe(numero: String): String? // o do primeiro contato com o mesmo número normalizado
}
// O AgendaDaEmpresa ganha o parâmetro `normalizar: (String) -> String` (depois do `clock`) e o campo
// `@Volatile var nomes: NomesDaEmpresa?` (só ele o escreve).
class AgendaComAEmpresa(celular: ContactsSource, nomes: () -> NomesDaEmpresa?) : ContactsSource {
    // available() e search() são os do celular; lookup(): o do celular, senão o da empresa
}
fun RecentsScreen(store: RecentsStore, contacts: ContactsSource, nomesMudaram: Any?, onDial: (String) -> Unit)
fun rememberRedial(store: RecentsStore, contacts: ContactsSource, nomesMudaram: Any?): Pair<Recent?, String?>
```

- [ ] **Step 1: Escrever os testes que falham.**
  - **`NomesDaEmpresaTest`** (o normalizador do teste tira o espaço, o `-`, o `(` e o `)`):
    - `the name of a number compares normalized numbers`: `"(11) 3456-7890"` acha `"1134567890"` e o contrário;
    - `the first contact wins a repeated number`;
    - `a number that normalizes to nothing has no name`;
    - `the ends of the number are trimmed`.
  - **`AgendaComAEmpresaTest`** (o `FakeContactsSource` de `contacts`):
    - `the phone contact comes first`;
    - `without a phone contact the company name answers`;
    - `without the contacts permission the company name still answers`;
    - `search and available are the phone's only`;
    - `without a list the lookup is the phone's`.
  - **`AgendaDaEmpresaTest`:** `the names are built once per list` (Review Focus 5):
    - o `nomes` é a mesma instância em duas leituras com a mesma lista, e outra depois de uma lista nova;
    - ele é null depois do `apagar()`.
  - **No teste do `CallManager`:** `an incoming call from a company number shows the company name`. O
    `AgendaComAEmpresa(FakeContactsSource(), { nomes de Helena Costa no 2005 })` dá o nome "Helena Costa" na ligação
    recebida do 2005.

- [ ] **Step 2: Rodar e ver falhar.**
  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.agenda.*' --tests 'br.com.starsonic.phone.call.*'`
  Expected: FAIL.

- [ ] **Step 3: Escrever os nomes e as ligações.**
  - **O `NomesDaEmpresa`:**
    - monta, no construtor, o mapa do número normalizado (`normalizar(numero.trim())`) para o nome. O primeiro de
      cada número fica, como o `KeepEntries` do PC;
    - o `nomeDe` normaliza o número do mesmo jeito;
    - o `toString` não mostra nomes.
  - **O `AgendaDaEmpresa`:** refaz o `nomes` no relógio dele, cada vez que a lista muda (a do arquivo, a de uma
    resposta 200); o `apagar()` o deixa null.
  - **No `App`:**
    - `val contacts: ContactsSource by lazy { AgendaComAEmpresa(AndroidContactsSource(this)) { agendaDaEmpresa.nomes } }`;
    - o `agendaDaEmpresa` recebe o `core::normalizeDialString` (a regra do motor, a mesma do PC).
  - **No `RecentsScreen` e no `rememberRedial`:** o `nomesMudaram` entra nas chaves do `LaunchedEffect`. O
    `MainActivity` passa a `versao` da `app.agendaDaEmpresa.lista` coletada, e os nomes do Recentes e do Rediscar se
    refazem quando a lista chega.

- [ ] **Step 4: Rodar e ver passar.** O comando do Step 2, depois o `testDebugUnitTest` inteiro e o
  `compileDebugAndroidTestKotlin`.
  Expected: PASS nos três.

- [ ] **Step 5: Commit.**

```bash
git add android/app/src/main/java/br/com/starsonic/phone/agenda \
  android/app/src/test/java/br/com/starsonic/phone/agenda \
  android/app/src/main/java/br/com/starsonic/phone/App.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/RecentsScreen.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/DialerScreen.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt \
  android/app/src/test/java/br/com/starsonic/phone/call
git commit -m "feat(android): os nomes da lista da empresa nas ligações e no Recentes"
```

---

### Task 9: A aba Contatos com a lista da empresa

**Files:**
- Create: `android/app/src/main/java/br/com/starsonic/phone/contacts/ContactsList.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/contacts/ContactsScreen.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/contacts/ContactsSource.kt` (o `fold` passa a `internal`)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/ui/Components.kt` (o `FilterPill`, vindo do Recentes)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/main/RecentsScreen.kt` (usa o `FilterPill` do `ui`)
- Modify: `android/app/src/main/java/br/com/starsonic/phone/settings/SettingsFormat.kt` e
  `settings/CompanyChatScreen.kt`
- Modify: `android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt` (a aba, o "+" e o aviso)
- Test: `android/app/src/test/java/br/com/starsonic/phone/contacts/ContactsListTest.kt`
- Test: `android/app/src/test/java/br/com/starsonic/phone/settings/` (o teste do `SettingsFormat` que já existe)
- Test: `android/app/src/androidTest/java/br/com/starsonic/phone/AgendaScreensTest.kt`
- Modify: `.github/workflows/android.yml` (o `AgendaScreensTest` depois do `ChatScreensTest`, com as fotos; o
  comentário do passo)

**Interfaces:**
- Consumes: `ListaGuardada` e `ContatoDaEmpresa` (Task 7); `AgendaDaEmpresa.lista` (Task 7); `Contact`,
  `searchContacts`, `digitsOf` e `groupLetter` (`contacts`).
- Produces:

```kotlin
enum class ContactsFilter { ALL, MINE, COMPANY }
class CompanyRow(val contato: ContatoDaEmpresa /* e o nome dobrado, os dígitos, a letra e a chave da ordem */)
sealed interface ContactsRow {
    data class Phone(val contact: Contact) : ContactsRow
    data class Company(val row: CompanyRow) : ContactsRow
}
fun companyRows(contatos: List<ContatoDaEmpresa>): List<CompanyRow> // em ordem; no empate, a da planilha
fun contactsRows(
    mine: List<Contact>, company: List<CompanyRow>, filter: ContactsFilter, query: String,
): List<ContactsRow>
@Composable fun FilterPill(text: String, selected: Boolean, tag: String, onClick: () -> Unit) // em ui
fun linhaDaLista(lista: ListaGuardada?, agora: Long, fuso: TimeZone = TimeZone.getDefault()): String?
@Composable fun ContactsScreen(
    source: ContactsSource, company: ListaGuardada?, onCall: (String) -> Unit, onAdd: () -> Unit,
)
@Composable internal fun ContactsContent(
    granted: Boolean,
    search: (String) -> List<Contact>, // o source.search, rodado fora da thread principal
    company: ListaGuardada?,
    resumes: Int,
    onAllow: () -> Unit,
    onCall: (String) -> Unit,
    onAdd: () -> Unit,
)
```

  O `ContactsScreen` fica com o pedido da permissão e a volta ao app. O desenho vai para o `ContactsContent`, que o
  teste do emulador desenha sem a janela da permissão.

- [ ] **Step 1: Escrever os testes da JVM que falham.**
  - **`ContactsListTest`:**
    - `without a company list the tab is the phone list`;
    - `mine shows only the phone contacts and company only the list`;
    - `all merges both in alphabetical order with phone contacts first on ties`: a ordem é a do `searchContacts`, com o
      `Collator` do português;
    - `a company contact with the same name and digits as a phone contact leaves all but stays in company` (o R16):
      - "Ana Souza" com "(11) 3456-7890" na planilha e "ana souza" com "11 3456 7890" na agenda: some do Todos e fica
        no Empresa;
      - com outro nome e o mesmo número, ou com o mesmo nome e outro número, fica nos dois;
    - `the search finds company contacts by name without accents or case`: "joao" acha "JOÃO Prado";
    - `a search with digits and no letters finds the company numbers`: "3456" acha "(11) 3456-7890";
    - `a search with letters does not match by digits`: "ramal 2005" não acha o 2005 pelo número, como no celular;
    - `the observation is not searched`;
    - `the group letter of company rows is the phone's`;
    - `10 000 company rows and 1 000 phone contacts filter within one second` (Review Focus 5): o `companyRows` uma
      vez, e depois o `contactsRows` com "a", "an" e "ana" no Todos, abaixo de 1 s no total.
  - **No teste do `SettingsFormat`:**
    - `linhaDaLista` dá "Lista da empresa: 230 contatos · atualizada às 14:32" no mesmo dia;
    - "Lista da empresa: 1 contato · atualizada em 03/12 às 14:32" em outro dia;
    - null sem lista, ou com a versão vazia.

- [ ] **Step 2: Rodar e ver falhar.**
  Run: `bash /home/claude/starsonic-reunioes/work/android-testes.sh testDebugUnitTest --tests 'br.com.starsonic.phone.contacts.*' --tests 'br.com.starsonic.phone.settings.*'`
  Expected: FAIL.

- [ ] **Step 3: Escrever o `ContactsList.kt` e a aba.**
  - **As linhas da empresa:**
    - preparadas uma vez por lista (o `companyRows`, fora da thread principal, a cada `ListaGuardada` nova), com a
      ordem do `Collator` do português (o `CollationKey` calculado uma vez);
    - o `contactsRows` filtra as duas listas, já em ordem, e as junta numa passada só, sem ordenar de novo;
    - a chave do R16 é o nome dobrado (o `fold`) mais os dígitos (o `digitsOf`). Um contato do celular conta com
      qualquer um dos números dele.
  - **A aba:**
    - **com lista** (`company != null` e a versão não vazia), as pílulas "Todos", "Meus" e "Empresa" (as tags
      `filtro-contatos-todos`, `filtro-contatos-meus` e `filtro-contatos-empresa`), com o `FilterPill` agora no `ui`.
      O padrão é o Todos, num `rememberSaveable`;
    - **sem lista,** a aba de hoje, sem pílulas.
  - **A busca e o "+":** a busca fica na mesma linha do "+" (o `RowIconButton(StarsonicIcons.Add, "Contato novo",
    tag = "contatos-novo")`, com o toque de 48 dp ou mais), e as pílulas vêm embaixo.
  - **A linha da empresa** (`empresa-<nome>`):
    - o avatar das iniciais e o nome;
    - a etiqueta "Empresa" (a tag `etiqueta-empresa`), numa pílula pequena com contorno, como as do Recentes;
    - o número e a observação, juntos com " · ";
    - o ligar redondo;
    - o toque na linha ou no ligar chama o `onCall(numero)`.
  - **Sem a permissão de contatos:**
    - o Meus mostra o aviso e o Permitir de hoje;
    - o Todos mostra, em cima, o aviso numa linha com o Permitir (a tag `contatos-permitir`), e as linhas da empresa
      embaixo;
    - o Empresa funciona.
  - **A lista vazia:**
    - com busca, "Nenhum contato encontrado.";
    - sem busca, o Meus e o Todos mostram "Nenhum contato com número no celular.", e o Empresa, "Nenhum contato da
      empresa.".
  - **No `MainActivity`:**
    - **o "+":** chama o `startActivity(Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE))`.
      Com o `ActivityNotFoundException`, mostra "Este celular não tem um app de contatos." por 2 s, no mesmo `Toast`
      do aviso das ligações (a tag `aviso-contatos`);
    - **a aba** recebe a `app.agendaDaEmpresa.lista` coletada.
  - **No `CompanyChatScreen`:** a `linhaDaLista` (a tag `chat-lista`) vem depois das `linhasDoChat`, quando o celular
    está ligado e a lista existe.

- [ ] **Step 4: Escrever o `AgendaScreensTest`**, no jeito do `ChatScreensTest`:
  - **o ambiente:**
    - o `createComposeRule`, o `useCanvasDisplay` e as fotos no claro e no escuro (`agenda-*.png`);
    - o `ContactsContent` com uma agenda em memória (Bruno Lima, "ana souza") e uma lista inventada (Ana Souza, Carla
      Dias, Helena Costa, Igor Mendes);
  - `osFiltrosEAEtiqueta`: as três pílulas; "Ana Souza" só uma vez no Todos (o R16); a etiqueta nas linhas da
    empresa; o toque em Helena Costa chama o `onCall("2005")`;
  - `oFiltroEmpresaEABusca`: "helena" acha só a Helena; "3456" acha a Carla;
  - `semALista`: sem pílulas e sem etiqueta;
  - `aListaVaziaDaEmpresa`: o Empresa mostra "Nenhum contato da empresa.";
  - `semAPermissao`: o Todos com o aviso em cima e as linhas da empresa; o Meus só com o aviso e o Permitir;
  - `oMais`: o "+" chama o `onAdd`.

  Os toques têm 48 dp (o `assertTouchAtLeast48` nas pílulas, no "+" e numa linha da empresa).

- [ ] **Step 5: Pôr o `AgendaScreensTest` no `android.yml`**, depois do `ChatScreensTest`, com o `pull-telas.sh`,
  como a linha dele. Ponha também o nome dele no comentário do passo "Testes no emulador".

- [ ] **Step 6: Rodar e ver passar.** O `testDebugUnitTest` inteiro e o `compileDebugAndroidTestKotlin`.
  Expected: PASS nos dois. O `AgendaScreensTest` roda no emulador do CI. O controlador acompanha o CI.

- [ ] **Step 7: Commit.**

```bash
git add android/app/src/main/java/br/com/starsonic/phone/contacts \
  android/app/src/main/java/br/com/starsonic/phone/ui/Components.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/RecentsScreen.kt \
  android/app/src/main/java/br/com/starsonic/phone/main/MainActivity.kt \
  android/app/src/main/java/br/com/starsonic/phone/settings \
  android/app/src/test/java/br/com/starsonic/phone/contacts android/app/src/test/java/br/com/starsonic/phone/settings \
  android/app/src/androidTest/java/br/com/starsonic/phone/AgendaScreensTest.kt .github/workflows/android.yml
git commit -m "feat(android): a aba Contatos com os filtros e a lista da empresa"
```

---

### Task 10: A prova de ponta a ponta, o roteiro e as notas

**Files:**
- Modify: `tests/smoke/chat_de_teste.py` (o `--planilha-porta`)
- Modify: `tests/smoke/test_chat_de_teste.py`
- Create: `android/app/src/androidTest/java/br/com/starsonic/phone/AgendaFlowTest.kt`
- Modify: `android/app/src/androidTest/java/br/com/starsonic/phone/EmulatorSupport.kt` (o `forgetTheChat`)
- Modify: `.github/workflows/android.yml` (o `--planilha-porta 8092` e o `AgendaFlowTest`)
- Modify: `docs/teste-manual-android.md` (a seção 20 e a tabela do fim)
- Modify: `docs/privacidade-android-chat.md`
- Create: `notas/android-v0.2.3-rc.1.txt`

**Interfaces:**
- Consumes: tudo das Tasks 1 a 9; o `chat_de_teste.py` de hoje (`Navegador`, `achar_csrf`, `criar_a_empresa`,
  `parar`).
- Produces:
  - `chat_de_teste.py --planilha-porta <porta>`, opcional. Com ele, depois de criar a empresa, o script:
    1. serve o CSV de teste em `http://127.0.0.1:<porta>/contatos.csv` (o `http.server` numa thread do script);
    2. faz o Salvar com esse link pela página da empresa (o csrf da página);
    3. espera a página mostrar "· 3 contatos", por até 30 s;
    4. para o servidor do CSV.

    As leituras seguintes do chat falham ("Sem conexão…") e deixam a lista. O CSV é o da Task 4 (Helena Costa 2005,
    Igor Mendes 2006, Carla Dias (11) 3456-7890).

    Um passo que falha diz o passo e o status, e para o chat, como os outros. O link nunca vai à saída.
  - `Emulator.forgetTheChat()` espera também o `files/lista-da-empresa.json` sumir.

- [ ] **Step 1: Escrever os testes do Python que falham** (`test_chat_de_teste.py`):
  - a administração falsa ganha a rota `POST /admin/empresas/<id>/planilha`, e a página da empresa mostra "· 3
    contatos" depois dela;
  - `test_a_planilha_entra_pela_pagina_da_empresa`:
    - o link postado é `http://127.0.0.1:<porta>/contatos.csv`;
    - o CSV servido tem as três linhas;
    - a porta fica livre no fim;
  - `test_sem_a_porta_da_planilha_nada_muda`: sem o `--planilha-porta`, nenhum POST da planilha;
  - `test_a_planilha_que_nao_chega_para_o_chat`: a página sem "· 3 contatos" em 30 s (o tempo encurtado no teste) dá
    o erro do passo, e o chat é parado.

  Run: `python3 -m unittest tests/smoke/test_chat_de_teste.py`
  Expected: FAIL.

- [ ] **Step 2: Escrever o `--planilha-porta` no `chat_de_teste.py`.**
  Run: `python3 -m unittest tests/smoke/test_chat_de_teste.py`
  Expected: PASS.

- [ ] **Step 3: Escrever o `AgendaFlowTest`**, com os argumentos do `ChatFlowTest` (`chat`, `codigo` e os do
  registrador) e a permissão de contatos dada (o `GrantPermissionRule`):
  - **o `@Before`:**
    - o `app.useTestChat(chat)`, o `startClean`, o `app.chatStore.clear()` e o `app.recents.clear()`;
    - a conta 2001 "Bruno Lima";
  - **o passo 1, a ligação:** o `app.chatLinker.ligar(codigo, null)` numa thread dá
    `Ligado("ACME Comércio Ltda")`. A `MainActivity` abre, e "Conectado · <registrador>" aparece;
  - **o passo 2, a lista:** a `app.agendaDaEmpresa.lista` chega com 3 contatos (o `waitUntil`);
  - **o passo 3, a aba Contatos:**
    - as três pílulas;
    - no Empresa, as linhas `empresa-Helena Costa`, `empresa-Igor Mendes` e `empresa-Carla Dias`, cada uma com a
      etiqueta;
  - **o passo 4, a ligação:**
    - o toque em `empresa-Helena Costa` dá "inv-in 2005 200" no registrador, a ligação atendida e a tela de chamada
      com "Helena Costa";
    - o Desligar; o Recentes guarda o 2005 e mostra "Helena Costa";
  - **o passo 5, o "+":** com o Espresso-Intents, o toque em `contatos-novo` manda o `ACTION_INSERT` com o tipo
    `ContactsContract.Contacts.CONTENT_TYPE` (respondido pelo `intending`, sem abrir o app de contatos);
  - **o passo 6, as Configurações:** em Configurações → Chat da empresa, "Lista da empresa: 3 contatos ·
    atualizada às <hora>";
  - **o `@After`:**
    - desliga a ligação que sobrou e fecha a tela;
    - o `emulator.forgetTheChat()`, que espera o arquivo da lista sumir;
  - **a falha:** o passo que falha diz qual é, com a foto da tela (`agenda-falha.png`), como o `ChatFlowTest`.

- [ ] **Step 4: Pôr no `android.yml`:**
  - o `--planilha-porta 8092` no passo "Chat de teste";
  - a linha do `AgendaFlowTest` depois da do `ChatFlowTest`, com os mesmos argumentos;
  - os nomes no comentário do passo do emulador e no do chat de teste.

- [ ] **Step 5: Escrever os documentos.**
  - **A seção 20 do `docs/teste-manual-android.md`, "A lista da empresa (0.2.3-rc.1)"**, antes de "Onde cada critério
    de sucesso é verificado". Os passos:
    1. colar, na página da empresa, um link de cada tipo (o Google Planilhas, o arquivo do Google Drive, o OneDrive, o
       SharePoint e o Dropbox) e ver o servidor de verdade ler cada um;
    2. ver a lista chegar ao celular: a aba Contatos (os filtros, a etiqueta, o R16 e a busca) e a linha das
       Configurações;
    3. uma ligação de e para um número da lista, com o nome na tela e no Recentes;
    4. mudar a planilha e ver a mudança chegar (na volta ao app depois de 15 min, ou ao abrir de novo);
    5. o Tirar a lista;
    6. a troca de pessoa pelo Editar e o Sair da conta: a lista fica;
    7. o celular tirado do chat na página da empresa: a lista sai;
    8. o "+".

    Na tabela do fim, as linhas dos critérios da spec da agenda.
  - **O `docs/privacidade-android-chat.md`** ganha a seção "A lista de contatos da empresa", com:
    - o que vem do servidor;
    - onde fica (o arquivo privado, fora do cache e fora da cópia do Android, como a ligação);
    - quando sai (com a ligação ao chat: o celular tirado do chat);
    - que nunca vai ao diagnóstico.
  - **O `notas/android-v0.2.3-rc.1.txt`:** uma linha só, no tom da 0.2.2: "A lista de contatos da empresa no celular:
    na aba Contatos, nas ligações e no Recentes (precisa do chat 0.5.0)."

- [ ] **Step 6: Rodar o que roda aqui.** O `testDebugUnitTest`, o `compileDebugAndroidTestKotlin`, o
  `python3 -m unittest tests/smoke/test_chat_de_teste.py` e o `python3 build/check_source_text.py`.
  Expected: PASS e `ok`. O `AgendaFlowTest` roda no emulador do CI. O controlador acompanha o CI.

- [ ] **Step 7: Commit.**

```bash
git add tests/smoke/chat_de_teste.py tests/smoke/test_chat_de_teste.py \
  android/app/src/androidTest/java/br/com/starsonic/phone/AgendaFlowTest.kt \
  android/app/src/androidTest/java/br/com/starsonic/phone/EmulatorSupport.kt .github/workflows/android.yml \
  docs/teste-manual-android.md docs/privacidade-android-chat.md notas/android-v0.2.3-rc.1.txt
git commit -m "test(android): a lista da empresa de ponta a ponta, e o roteiro"
```
