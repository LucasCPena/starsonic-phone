# A localização do motorista, parte 1: o servidor do chat 0.3.0 — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o servidor do chat passa a guardar as escolhas da localização de cada empresa. Ele recebe a posição dos celulares no expediente e a guarda só na memória, entrega as posições e as imagens do mapa aos PCs marcados, e mostra tudo isso na página de administração.

**Architecture:**
- **As regras puras** do expediente ficam num pacote sem banco: `internal/expediente`.
- **A memória das posições, os avisos aos mapas e a varredura do fim do expediente** ficam em `internal/localizacao`. É um serviço que a API e a página de administração dividem, como dividem o banco e o hub.
- **As imagens do mapa** ficam em `internal/mapa`, um repassador com cópia no disco.
- **As rotas novas** ficam em `internal/api/localizacao.go` e `internal/api/mapa.go`; os formulários novos, em `internal/admin/localizacao.go`.

**Tech Stack:** Go (o do `go.mod`), SQLite pelo `modernc.org/sqlite`, `github.com/coder/websocket`, testes `go test`; a página de administração em HTML com os testes Playwright de `chat-servidor/pagina/testes`. Nenhuma dependência nova.

**Spec:** `docs/superpowers/specs/2026-12-01-starsonic-phone-localizacao-design.md` (aprovada em 01/12/2026, às 14:15). Seções 3.1, 4, 5, 6.1, 7 e 8.

## Global Constraints

- **A posição nunca** vai para o banco, para a cópia de segurança, para os registros (`slog`), para as mensagens de erro nem para a página de administração. Ela fica só na memória do servidor (spec 4.3 e 7).
- **A empresa vem sempre da chave** (`docs/chat-protocolo.md`, seção 1). Um id de outra empresa responde igual a um id que não existe: `404 naoEncontrado`. Os testes provam isso para cada operação nova.
- **O mapa só vai aos computadores marcados com "Mostra o mapa"** (decisão 8). A pessoa da vez no PC não importa. Um computador novo nunca vem marcado, e o celular nunca pode ser marcado.
- **Quem decide se é expediente agora é o servidor, pelo relógio dele** (spec 4.1). O fuso é o da empresa.
  - O padrão é `America/Sao_Paulo`, e os fusos aceitos são `America/Noronha`, `America/Sao_Paulo`, `America/Manaus` e `America/Rio_Branco`.
  - O expediente que vem na primeira vez que a empresa liga a localização é de segunda a sexta, das 08:00 às 18:00.
- **O que o celular manda:** a latitude (de -90 a 90), a longitude (de -180 a 180), a precisão em metros (de 0 a 100000) e a idade da posição, `idadeMs` (de 0 a 600000). O servidor guarda `em = chegou − idadeMs`, o que não depende do relógio do celular.
- **Os limites:**
  - a posição tem 10 por minuto por computador, além dos 600 de sempre;
  - as imagens do mapa têm 1200 por minuto por computador, numa janela só delas, fora dos 600.
- **As imagens do mapa:**
  - o endereço padrão é `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, e o crédito padrão é `© OpenStreetMap`;
  - o User-Agent é `StarsonicChat/<versão> (+https://github.com/LucasCPena/starsonic-phone)`;
  - a cópia fica no disco pelo menos 7 dias;
  - o servidor nunca busca uma imagem antes de alguém pedir;
  - no modo de teste, ele nunca busca fora.
- **Os apps de antes não mudam:** com a localização desligada (o padrão), toda rota de antes responde igual. A única mudança para todos é a regra da 4.5 da spec, em `GET /api/v1/pessoas`.
- **O repositório é público:** nada de nomes ou endereços reais nos testes nem nos documentos. Os nomes dos testes são os inventados de sempre.
- **Os comandos `go`** rodam com `NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1` nesta máquina. O CI do chat roda `go test -race ./...` e os testes Playwright de `chat-servidor/pagina`.
- **A revisão de segurança da spec (seção 7):** a revisão final desta parte também é ela. Um revisor que não construiu olha a parte nova inteira antes de o chat 0.3.0 ser instalado.

## Review Focus

1. **O fim do expediente com posições na memória.** Em até 15 s, as posições somem dos mapas abertos (o evento `localizacao`), e uma posição mandada 1 s depois do fim é recusada (`409 foraDoExpediente`). Os testes estão na Task 3 e na Task 4.
2. **Um PC sem a marca, ainda que com a conta de um gerente, e um PC de outra empresa** não recebem posição, evento ou imagem do mapa. Os testes estão na Task 5 e na Task 6.
3. **O celular que passa para outra conta.** A posição da pessoa de antes some, e a pessoa nova só manda com a marca. O teste está na Task 4.
4. **O servidor das imagens fora do ar.** A imagem guardada continua saindo. Sem ela, a resposta é `503 mapa`, e a lista dos motoristas continua respondendo. O teste está na Task 6.
5. **A virada da meia-noite no fuso da empresa.** Uma empresa de `America/Manaus` com "22:00 às 06:00" na segunda está no expediente às 23:00 de Manaus e às 05:59 de terça, e fora às 06:00. O teste está na Task 1.

---

### Task 1: As regras do expediente

**Files:**
- Create: `chat-servidor/internal/expediente/expediente.go`
- Test: `chat-servidor/internal/expediente/expediente_test.go`

**Interfaces:**
- Produces:
  - `type Turno struct { Inicio, Fim string }`, com os minutos em "HH:MM". Um `Fim` menor que o `Inicio` passa da meia-noite, e `Fim == Inicio` não vale;
  - `type Expediente struct { Fuso string; Dias [7]*Turno }`. O índice é o `time.Weekday`: 0 é o domingo; `nil` é "sem expediente". As tags JSON são `fuso` e `dias`, e os turnos saem como `{"inicio":"08:00","fim":"18:00"}` ou `null`;
  - `func Padrao() Expediente`: segunda a sexta, das 08:00 às 18:00, em `America/Sao_Paulo`;
  - `func Fusos() []string`: os quatro da Global Constraints, nessa ordem;
  - `func (e Expediente) Validar() error`: o fuso da lista e os turnos no formato, de 00:00 a 23:59;
  - `func (e Expediente) Agora(t time.Time) (dentro bool, muda time.Time)`. `muda` é o próximo instante em que `dentro` troca, e ele é zero quando nenhum dia tem expediente.

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestExpediente_Padrao(t *testing.T)           // seg (1) a sex (5) com 08:00–18:00; dom e sáb nil; fuso America/Sao_Paulo; Validar() == nil
func TestExpediente_DentroEFora(t *testing.T)      // padrão: seg 07:59 fora (muda seg 08:00); seg 08:00 dentro (muda 18:00); 17:59 dentro; 18:00 fora (muda ter 08:00); sex 18:00 fora (muda seg 08:00)
func TestExpediente_VirandoAMeiaNoite(t *testing.T) // Manaus, só a seg com "22:00"–"06:00": seg 23:00 (hora de Manaus) dentro; ter 05:59 dentro; ter 06:00 fora, com muda = a seg seguinte, 22:00
func TestExpediente_SemDia(t *testing.T)           // os 7 nil: Agora → (false, time.Time{})
func TestExpediente_Invalido(t *testing.T)         // fuso "Europe/Lisbon", "24:00", "8:00", "08:60", Inicio == Fim: Validar() != nil
func TestExpediente_JSON(t *testing.T)             // ida e volta do JSON com {"fuso":…,"dias":[null,{"inicio":"08:00","fim":"18:00"},…]}
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `cd chat-servidor && go test ./internal/expediente/`. Esperado: o FAIL, porque o pacote ainda não existe.

- [ ] **Step 3: Implemente.** O `Agora` monta os instantes com `time.Date` no fuso da empresa (`time.LoadLocation`; o `tzdata` já vem embutido pelo `internal/tempo`). Ele olha o turno de ontem que passa da meia-noite e os turnos dos próximos 8 dias para achar o `muda`.

- [ ] **Step 4: Rode e veja passar.** Comando: `go test ./internal/expediente/`. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): as regras do expediente da localização`

---

### Task 2: O banco da localização

**Files:**
- Create: `chat-servidor/internal/banco/migracoes/0003_localizacao.sql` e `chat-servidor/internal/banco/localizacao.go`
- Modify: `chat-servidor/internal/banco/empresas.go`, `computadores.go` e `pessoas.go`, e o chamador do `LigarComputador` em `internal/api/computadores.go`
- Test: `chat-servidor/internal/banco/localizacao_test.go` e `pessoas_test.go`

**Interfaces:**
- Consumes: `expediente.Expediente` e `expediente.Padrao()` (Task 1).
- Produces:
  - **A migração:**
    - `empresas.localizacao INTEGER NOT NULL DEFAULT 0` e `empresas.expediente TEXT` (o JSON do Expediente, ou NULL);
    - `pessoas.manda_localizacao INTEGER NOT NULL DEFAULT 0`, `pessoas.pausada_em INTEGER` e `pessoas.pausada_por TEXT`;
    - `computadores.tipo TEXT NOT NULL DEFAULT 'computador' CHECK (tipo IN ('computador','celular'))` e `computadores.mostra_mapa INTEGER NOT NULL DEFAULT 0`.
  - **Os campos novos:**
    - `Empresa` ganha `Localizacao bool` e `Expediente *expediente.Expediente` (nil quando NULL), lidos em toda leitura da empresa, inclusive a da chave;
    - `Computador` ganha `Tipo string` e `MostraMapa bool`;
    - `ComputadorVisto` ganha `Tipo string` e `MostraMapa bool`.
  - **As funções** (`ErrNaoEncontrado` para um id de outra empresa ou que saiu):
    - `LigarComputador(ctx, empresaID int64, nome string, chaveHash []byte, tipo string) (Computador, error)`;
    - `LigarLocalizacao(ctx, empresaID int64, ligar bool) error`. Na primeira vez que liga, sem expediente, grava o `Padrao()`;
    - `GuardarExpediente(ctx, empresaID int64, e expediente.Expediente) error`, que valida antes;
    - `MarcarManda(ctx, empresaID, pessoaID int64, manda bool) error`. Tirar a marca também tira a pausa;
    - `Pausar(ctx, empresaID, pessoaID int64, por string, em int64) error` e `Retomar(ctx, empresaID, pessoaID int64) error`. Os dois dão `ErrNaoEncontrado` para quem não tem a marca;
    - `MarcarMapa(ctx, empresaID, computadorID int64, mostra bool) error`. Um celular dá `ErrNaoEncontrado`;
    - `ComputadoresDoMapa(ctx, empresaID int64) ([]int64, error)`: os ativos, do tipo computador, com a marca;
    - `type Motorista struct { Pessoa; PausadaEm int64; PausadaPor string }` e `Motoristas(ctx, empresaID int64) ([]Motorista, error)`: as pessoas ativas com a marca, em ordem de `nome_busca`, e no empate de id;
    - `CelularesDaPessoa(ctx, pessoaID int64) ([]int64, error)`: os celulares ativos que agem como ela agora.
  - **`Colegas` (a regra da 4.5 da spec):** deixa de fora quem tem pelo menos um celular ativo e nenhum computador ativo. Quem não tem celular sai como hoje.

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestLocalizacao_LigarGravaOPadrao(t *testing.T)    // LigarLocalizacao(true) numa empresa sem expediente → Empresa.Localizacao e Expediente == Padrao(); desligar mantém o expediente
func TestLocalizacao_Expediente(t *testing.T)           // GuardarExpediente válido volta igual no EmpresaPorID; inválido dá erro e não muda nada
func TestLocalizacao_MarcasEPausa(t *testing.T)         // MarcarManda, Pausar("Ana Souza", em), Motoristas traz PausadaEm/PausadaPor; MarcarManda(false) tira a pausa; Pausar em quem não tem a marca: ErrNaoEncontrado
func TestLocalizacao_Mapa(t *testing.T)                 // MarcarMapa num computador entra no ComputadoresDoMapa; num celular: ErrNaoEncontrado; um computador tirado sai da lista
func TestLocalizacao_OutraEmpresa(t *testing.T)         // cada função com o id de outra empresa: ErrNaoEncontrado, nada muda
func TestLocalizacao_TipoDoComputador(t *testing.T)     // LigarComputador(…, "celular") → Computador.Tipo "celular"; o padrão das linhas antigas é "computador"
func TestColegas_SoCelularFicaDeFora(t *testing.T)      // em pessoas_test.go: quem só tem celular não vem; com celular e computador vem; sem nenhum aparelho vem (como hoje)
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `go test ./internal/banco/`. Esperado: o FAIL, porque as funções e as colunas ainda não existem.

- [ ] **Step 3: Implemente.** A migração entra pelo `embed` de sempre (`banco.go`, `migracoes/*.sql`). O `TestMigracao` que já existe tem de continuar passando, com um banco da 0002 que sobe para a 0003.

- [ ] **Step 4: Rode e veja passar.** Comando: `go test ./internal/banco/ ./internal/api/`. A API entra porque o `LigarComputador` mudou. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): o banco da localização (as escolhas, as marcas e o tipo do aparelho)`

---

### Task 3: A memória das posições, os avisos e a varredura

**Files:**
- Create: `chat-servidor/internal/localizacao/memoria.go` e `chat-servidor/internal/localizacao/servico.go`
- Modify: `chat-servidor/internal/servidor/servidor.go`, que cria o serviço e põe o `Rodar` junto das tarefas
- Test: `chat-servidor/internal/localizacao/memoria_test.go` e `servico_test.go`

**Interfaces:**
- Consumes: as funções da Task 2, o `eventos.Hub` (`ParaComputadores`) e o `tempo.Relogio`.
- Produces:
  - **A memória:**
    - `type Posicao struct { Lat, Lon, Precisao float64; Em time.Time }`;
    - `type Dado struct { Posicao *Posicao; SemLocalizacao bool; Chegou time.Time; Computador int64 }`;
    - `NovaMemoria() *Memoria`, com `Guardar(empresaID, pessoaID int64, d Dado)`, `Dado(empresaID, pessoaID int64) (Dado, bool)`, `DaEmpresa(empresaID int64) map[int64]Dado` (uma cópia), `Apagar(empresaID, pessoaID int64) bool`, `ApagarDoComputador(empresaID, computadorID int64) []int64` e `ApagarEmpresa(empresaID int64) []int64`.
  - **O objeto Motorista,** o mesmo nos eventos e na lista da Task 5:
    - `type Motorista struct` com as tags JSON `pessoa` (`{"id","ramal","nome","saiu"}`, a mesma forma do `pessoaJSON` da API), `posicao` (`{"lat","lon","precisao","em"}`, com `em` em ms, ou `null`), `semLocalizacao` e `pausa` (`{"por","em"}` ou `null`);
    - `(*Servico).Motoristas(ctx, empresaID int64, agora time.Time) ([]Motorista, error)`, na ordem do `banco.Motoristas`. Fora do expediente, toda `posicao` sai `null`, mesmo antes de a varredura apagar.
  - **O serviço:** `type Servico`, criado por `Novo(b *banco.Banco, hub *eventos.Hub, rel tempo.Relogio) *Servico`, com `Memoria() *Memoria` e:
    - `AvisarMapas(ctx, empresaID int64, ev any)`, que manda aos computadores do `ComputadoresDoMapa`;
    - `AvisarMotorista(ctx, empresaID, pessoaID int64)`, que monta o motorista e manda `{"tipo":"motorista","motorista":<Motorista>}`;
    - `ApagarPessoa(ctx, empresaID, pessoaID int64)`, que apaga e avisa com a posição `null`;
    - `PessoaSaiu(ctx, empresaID, pessoaID int64)`, que apaga e manda `{"tipo":"motoristaSaiu","pessoa":<id>}`;
    - `MudouEmpresa(ctx, empresaID int64, tambem []int64)`, que manda `{"tipo":"localizacao"}` aos mapas e também aos computadores de `tambem`, os que acabaram de perder a marca;
    - `Varrer(ctx, agora time.Time)`, que, para cada empresa com a localização ligada, calcula o `dentro`. Quando ele troca desde a última varredura, apaga as posições da empresa (só na saída) e chama `MudouEmpresa`. Uma empresa desligada com posições na memória também é apagada;
    - `Rodar(ctx)`, que chama o `Varrer` a cada 15 s até o contexto acabar.

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestMemoria_GuardaApagaECopia(t *testing.T)        // Guardar/Dado/DaEmpresa (mudar a cópia não muda a memória)/Apagar/ApagarDoComputador/ApagarEmpresa
func TestServico_FimDoExpedienteApaga(t *testing.T)     // relógio de teste: seg 17:59:50 com uma posição; Varrer(18:00:05) → memória vazia e um {"tipo":"localizacao"} no WebSocket de um PC marcado (apitest/Conectar), nenhum no PC sem a marca
func TestServico_ComecoDoExpedienteAvisa(t *testing.T)  // Varrer(07:59:55) e Varrer(08:00:05): um {"tipo":"localizacao"} só na troca
func TestServico_DesligadaApaga(t *testing.T)           // posição na memória de uma empresa que foi desligada: o Varrer apaga
func TestServico_PessoaSaiuSoParaAEmpresa(t *testing.T) // PessoaSaiu: o evento vai aos mapas da empresa, nunca aos da outra
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `go test ./internal/localizacao/`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.** O serviço é criado uma vez em `servidor.go` e passado à API e à página de administração (`api.Deps.Localizacao` e `admin.Deps.Localizacao`). O `Rodar` sobe junto de `tarefas.Rodar` (servidor.go, perto da linha 417) e para com ele. Nenhum `slog` do pacote leva latitude, longitude ou precisão.

- [ ] **Step 4: Rode e veja passar.** Comando: `go test -race ./internal/localizacao/ ./internal/servidor/`. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): a memória das posições, os avisos aos mapas e o fim do expediente`

---

### Task 4: A API do celular

**Files:**
- Create: `chat-servidor/internal/api/localizacao.go`
- Modify: `chat-servidor/internal/api/api.go` (as rotas, o `Deps.Localizacao` e o limite `posicaoLimite`), `computadores.go` (o `tipo`) e `pessoas.go` (a troca de pessoa no celular)
- Test: `chat-servidor/internal/api/localizacao_test.go`

**Interfaces:**
- Consumes: as Tasks 1 a 3.
- Produces:
  - **`POST /api/v1/computadores`** aceita `"tipo": "computador" | "celular"`, e o padrão é `"computador"`. Outro valor dá `400 invalido` (`campo: "tipo"`).
  - **`GET /api/v1/localizacao`** (com a chave, sem precisar de pessoa) responde `200` com `{"ligada": bool, "expediente": <Expediente ou null>, "dentro": bool, "muda": <ms ou null>, "manda": bool, "pausada": bool, "mostraMapa": bool, "creditoMapa": "<texto>"}`:
    - com a empresa desligada: `expediente` null, `dentro` false e `muda` null;
    - `manda` e `pausada` são da pessoa da vez, e são false sem pessoa;
    - `mostraMapa` é deste computador;
    - `creditoMapa` vem do `mapa.Mapa` da Task 6. Até lá, a constante `© OpenStreetMap`.
  - **`PUT /api/v1/localizacao/posicao`** (com a chave e com a pessoa) responde `204`.
    - O corpo é `{"lat":…,"lon":…,"precisao":…,"idadeMs":…}` ou `{"semLocalizacao": true}`.
    - Os erros, na ordem em que valem:
      - `401 chave`;
      - `429 limite` (os 10 por minuto, além dos 600);
      - `409 pessoa`;
      - `403 proibido` (um aparelho que não é celular);
      - `400 invalido`, com o campo;
      - `409 desligada`;
      - `409 naoManda`;
      - `409 pausada`;
      - `409 foraDoExpediente`.
    - Quando dá certo: guarda `Dado{Posicao: &{…, Em: agora − idadeMs}, Chegou: agora, Computador: c.ID}` (ou o `SemLocalizacao`) e chama `AvisarMotorista`.
  - **No `POST /api/v1/pessoas/eu` de um celular:** quando a pessoa da vez muda, o celular apaga o dado da pessoa de antes, se foi ele que o mandou (`ApagarDoComputador` + `AvisarMotorista` de cada uma).

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestLocalizacao_LerDesligada(t *testing.T)          // empresa nova: {"ligada":false,"expediente":null,"dentro":false,"muda":null,"manda":false,"pausada":false,"mostraMapa":false,...}
func TestLocalizacao_LerLigada(t *testing.T)             // ligada, seg 10:00 (relógio de teste em São Paulo): dentro true, muda = seg 18:00 em ms; manda/pausada seguem as marcas
func TestPosicao_Guarda(t *testing.T)                    // celular, marcado, no expediente: 204; a Memoria tem Em = agora − idadeMs, Chegou = agora
func TestPosicao_OrdemDosErros(t *testing.T)             // um caso por linha da lista de erros, na ordem; o computador (tipo computador) → 403 proibido
func TestPosicao_ForaDoExpediente(t *testing.T)          // seg 18:00:01 → 409 foraDoExpediente, nada guardado (Review Focus 1)
func TestPosicao_Invalida(t *testing.T)                  // lat 90.1, lon -180.1, precisao -1, idadeMs 600001, faltando campo → 400 invalido com o campo
func TestPosicao_Limite(t *testing.T)                    // 11ª no mesmo minuto → 429 limite com esperarSegundos
func TestPosicao_TrocaDeContaApaga(t *testing.T)         // celular manda como 2001, entra como 2002: o dado da 2001 some e o mapa recebe o motorista 2001 com posicao null (Review Focus 3)
func TestComputadores_Tipo(t *testing.T)                 // "tipo":"celular" guarda; "tipo":"tablet" → 400 campo tipo; sem tipo → computador
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `go test ./internal/api/ -run 'Localizacao|Posicao|Computadores_Tipo'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.** A regra de "dentro" vem de `Empresa.Expediente.Agora(relogio.Agora())`, na hora do pedido, sem depender da varredura. Nenhum registro leva a posição.

- [ ] **Step 4: Rode e veja passar.** Comando: `go test -race ./internal/api/`. A suíte da API roda inteira, porque as rotas de antes não podem mudar. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): a API do celular (ler a localização e mandar a posição)`

---

### Task 5: A API do mapa e as saídas

**Files:**
- Modify: `chat-servidor/internal/api/localizacao.go` e `api.go`, e os manipuladores do Tirar pessoa, do Tirar computador e do Apagar empresa, em `chat-servidor/internal/admin/`
- Test: `chat-servidor/internal/api/localizacao_mapa_test.go` e `chat-servidor/internal/admin/localizacao_saidas_test.go`

**Interfaces:**
- Consumes: as Tasks 2 a 4, e o `Motorista` e o `Motoristas` da Task 3.
- Produces:
  - **`GET /api/v1/localizacao/motoristas`** responde `200` com `{"motoristas":[<Motorista>…],"dentro":bool,"muda":<ms ou null>,"expediente":<Expediente>}`, pelo `Servico.Motoristas`.
    - `403 semMapa` quando a empresa está desligada ou o computador não tem a marca.
  - **`POST` e `DELETE /api/v1/localizacao/motoristas/{id}/pausa`** respondem `204`.
    - O `por` é o nome da pessoa da vez no PC ou, sem pessoa, o nome do computador.
    - Pausar apaga o dado e avisa (`AvisarMotorista`), e retomar só avisa.
    - Os erros são `403 semMapa` e `404 naoEncontrado` (uma pessoa sem a marca, que saiu ou de outra empresa).
  - **As saídas,** na página de administração:
    - o Tirar pessoa chama `PessoaSaiu`;
    - o Tirar computador chama `ApagarDoComputador` e avisa cada pessoa apagada;
    - o Apagar empresa chama `ApagarEmpresa`.

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestMotoristas_SoNoPCMarcado(t *testing.T)          // PC marcado: 200 com o motorista e a posição; PC sem marca com a conta de um "gerente": 403 semMapa; celular: 403 semMapa (Review Focus 2)
func TestMotoristas_OutraEmpresa(t *testing.T)           // PC marcado de outra empresa não vê os motoristas desta; pausa num id desta → 404 naoEncontrado
func TestMotoristas_ForaDoExpediente(t *testing.T)       // depois das 18:00 e do Varrer: posicao null para todos, dentro false, muda = ter 08:00
func TestPausa_PausaERetoma(t *testing.T)                // POST pausa: 204, o dado some, o evento motorista com pausa {"por":"Ana Souza",...}; o celular manda → 409 pausada; DELETE: 204, pausa null, o celular volta a mandar
func TestPausa_SemPessoaUsaONomeDoComputador(t *testing.T)
func TestEventos_SoNosMapas(t *testing.T)                // a posição nova vai ao WebSocket do PC marcado e não ao do PC sem marca nem ao do celular
func TestSaidas_TirarPessoaEComputador(t *testing.T)     // admin_test: tirar a pessoa → motoristaSaiu no mapa; tirar o celular → motorista com posicao null; apagar a empresa → memória vazia
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `go test ./internal/api/ ./internal/admin/ -run 'Motoristas|Pausa|Eventos_SoNosMapas|Saidas'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**

- [ ] **Step 4: Rode e veja passar.** Comando: `go test -race ./internal/api/ ./internal/admin/`. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): a API do mapa (os motoristas, a pausa e os avisos)`

---

### Task 6: As imagens do mapa

**Files:**
- Create: `chat-servidor/internal/mapa/mapa.go` e `chat-servidor/internal/mapa/teste.png`, uma imagem de 256×256, cinza claro, embutida
- Create: `chat-servidor/internal/api/mapa.go`
- Modify: `chat-servidor/internal/servidor/config.go` (a chave opcional `"mapa": {"endereco": "...", "credito": "..."}`), `servidor.go` (cria o `mapa.Mapa` com a pasta `<dados>/mapa`, o modo de teste e a versão) e `api.go` (a rota, o `Deps.Mapa` e o `mapaLimite`)
- Test: `chat-servidor/internal/mapa/mapa_test.go`, `chat-servidor/internal/api/mapa_test.go` e `chat-servidor/internal/servidor/config_test.go`

**Interfaces:**
- Produces:
  - `type Config struct { Endereco, Credito, Pasta, Versao string; MaxBytes int64; Teste bool; Cliente *http.Client }`;
  - `Novo(c Config) (*Mapa, error)`. O endereço tem de ser `https://` e ter `{z}`, `{x}` e `{y}`;
  - `(*Mapa).Imagem(ctx, z, x, y int) ([]byte, error)`, com os erros `ErrForaDoMapa` (z de 0 a 19, e x e y de 0 a 2^z − 1) e `ErrIndisponivel`;
  - `(*Mapa).Credito() string`.
- **A cópia no disco:**
  - ela fica em `<Pasta>/<z>/<x>/<y>.png`;
  - vale pelo `max-age` ou pelo `Expires` da resposta, com no mínimo 7 dias e no máximo 30;
  - vencida, ela é buscada de novo. Com a busca falhando, a cópia vencida sai assim mesmo;
  - acima de `MaxBytes` (o padrão é 1 GiB), saem as menos usadas até 90%;
  - um pedido por imagem por vez: dois pedidos iguais ao mesmo tempo fazem uma busca só.
- **`GET /api/v1/mapa/{z}/{x}/{y}.png`:**
  - responde `200` com `Content-Type: image/png` e `Cache-Control: private, max-age=86400`;
  - os erros são `403 semMapa` (como na Task 5), `400 invalido` (fora do mapa) e `503 mapa` (`ErrIndisponivel`);
  - entra pelo `autenticar` com o `mapaLimite` (1200 por minuto) no lugar do limite geral, numa variação do `proteger` que não conta nos 600.
- **O modo de teste:** `Teste: true` nunca usa o `Cliente` e entrega a `teste.png`.
- **A pasta `mapa`** fica fora da cópia de segurança, que leva o banco e a pasta `arquivos` (`internal/copia`).

- [ ] **Step 1: Escreva os testes que falham**

```go
func TestMapa_BuscaGuardaEReusa(t *testing.T)            // httptest no lugar do OpenStreetMap: a 1ª pede uma vez com o User-Agent exato; a 2ª sai do disco sem pedir
func TestMapa_VencidaEForaDoAr(t *testing.T)             // relógio 8 dias depois, o servidor de fora responde 500: a cópia vencida sai; sem cópia: ErrIndisponivel (Review Focus 4)
func TestMapa_UmaBuscaPorVez(t *testing.T)               // 10 pedidos iguais ao mesmo tempo → 1 pedido ao servidor de fora
func TestMapa_Limite(t *testing.T)                       // MaxBytes pequeno: as menos usadas saem até 90%
func TestMapa_ForaDoMapa(t *testing.T)                   // z 20, x 2^z, y -1 → ErrForaDoMapa
func TestMapa_ModoTeste(t *testing.T)                    // Teste: true com um Cliente que reprova qualquer pedido → a imagem de teste
func TestRotaMapa_SoNoPCMarcado(t *testing.T)            // PC marcado 200 image/png; sem marca 403 semMapa; outra empresa 403 semMapa (Review Focus 2)
func TestRotaMapa_LimiteProprio(t *testing.T)            // 700 pedidos no minuto passam (fora dos 600); o 1201º → 429 limite
func TestConfig_Mapa(t *testing.T)                       // "mapa" ausente → os padrões; endereço http:// ou sem {z} → erro; chave desconhecida dentro → erro
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `go test ./internal/mapa/ ./internal/api/ ./internal/servidor/ -run 'Mapa|RotaMapa|Config_Mapa'`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.** A versão do User-Agent vem do `versao` do `main` (`cmd/starsonic-chat/main.go`), passado até o `servidor`. O `creditoMapa` da Task 4 passa a vir do `Credito()`.

- [ ] **Step 4: Rode e veja passar.** Comando: `go test -race ./...` (a suíte toda). Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): as imagens do mapa pelo servidor, com a cópia no disco`

---

### Task 7: A página de administração

> Esta task começa só com o quadro "Starsonic — localização" aprovado pelo responsável. Os textos e o desenho do cartão, das marcas e da linha de cada pessoa vêm do quadro. O controlador põe os textos exatos no brief.

**Files:**
- Create: `chat-servidor/internal/admin/localizacao.go`
- Modify: `chat-servidor/internal/admin/admin.go` (as rotas), `paginas/empresa.html` e os estilos de `estatico/`
- Test: `chat-servidor/internal/admin/localizacao_test.go` e `chat-servidor/pagina/testes/admin.spec.ts`

**Interfaces:**
- Consumes: as Tasks 2, 3 e 5.
- Produces, cada rota com a sessão e a proteção contra CSRF de sempre:
  - **`POST /admin/empresas/{id}/localizacao`**, com `ligar=1|0`. Ao desligar, `ApagarEmpresa` e `MudouEmpresa`;
  - **`POST /admin/empresas/{id}/expediente`**, com os campos `dia_<0..6>=on`, `inicio_<0..6>` e `fim_<0..6>` ("HH:MM") e `fuso`. Um campo inválido volta à página com o aviso do quadro e não muda nada. Depois, `MudouEmpresa`;
  - **`POST /admin/empresas/{id}/pessoas/{pid}/localizacao`**, com `manda=1|0`. Sem a marca: `PessoaSaiu`; com ela: `MudouEmpresa`;
  - **`POST /admin/empresas/{id}/computadores/{cid}/mapa`**, com `mostra=1|0`. `MudouEmpresa`, com `tambem` levando o computador quando ele perde a marca. Num celular, a página de "não encontrado";
  - **na página da empresa,** o cartão LOCALIZAÇÃO, a marca de cada pessoa, o estado dela pela memória e a marca de cada computador:
    - o estado diz "posição há N min", pelo `Chegou`, ou "pausada", ou "sem posição", e nunca o lugar;
    - o celular aparece com o rótulo do quadro e sem a marca do mapa.
  - Um `slog.Info` por mudança, com o usuário, a empresa e o que mudou, e nunca uma posição.

- [ ] **Step 1: Escreva os testes que falham.** Os testes em Go cobrem cada rota: o pedido certo muda o banco e manda o evento; o id de outra empresa dá "não encontrado"; o CSRF errado é recusado; o celular não tem a marca do mapa. Os casos do `admin.spec.ts` ligam a localização, guardam o expediente, marcam e mostram o estado, nos textos do quadro.

- [ ] **Step 2: Rode e veja falhar.** Comandos: `go test ./internal/admin/` e `cd chat-servidor/pagina && npx playwright test testes/admin.spec.ts`. Esperado: o FAIL.

- [ ] **Step 3: Implemente,** no molde da página das reuniões (`liberarEmpresa`, `internal/admin/reunioes.go`).

- [ ] **Step 4: Rode e veja passar.** Comandos: `go test -race ./...` e a suíte Playwright do `chat-servidor/pagina`. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(chat): a localização na página de administração`

---

### Task 8: Os documentos

**Files:**
- Modify: `docs/chat-protocolo.md` (a seção nova "13. A localização"), `docs/chat-servidor.md` (a seção nova "14. A localização do motorista") e `docs/teste-manual.md` (a seção nova "33. A localização no servidor do chat (chat 0.3.0-rc.1)" e a linha dela na tabela dos critérios)
- Create: `docs/privacidade-localizacao.md`

**Interfaces:**
- Consumes: os nomes e os campos exatos das Tasks 2 a 7.

- [ ] **Step 1: O protocolo.** Os objetos, as operações, a ordem dos erros, os eventos e os limites das Tasks 4 a 6, como estão no código. Também os códigos novos na tabela da seção 2: `desligada`, `naoManda`, `pausada`, `foraDoExpediente`, `semMapa` e `mapa`.

- [ ] **Step 2: O guia,** no estilo das seções 9 e 13 do guia:
  - como ligar a localização de uma empresa, o expediente, as duas marcas e a pausa;
  - liberar a saída da VM do chat para `tile.openstreetmap.org`, na porta 443;
  - o que fazer se o OpenStreetMap bloquear: a chave `"mapa"` no `config.json`, à mão, e o aviso de que, depois disso, o `instalar.sh porta` e o `instalar.sh video` recusam e pedem a troca à mão;
  - que a posição fica só na memória, fora da cópia de segurança e dos registros;
  - a ordem de instalar: o chat 0.3.0 antes dos apps novos.

- [ ] **Step 3: A nota de privacidade,** no formato de `docs/privacidade-android-0.2.md`, com o que a seção 7 da spec pede para o chat: o que é coletado e quando, quem vê, quanto tempo fica e como parar.

- [ ] **Step 4: O roteiro, seção 33.** Na página de administração: ligar a localização, mudar o expediente, marcar uma pessoa e um computador, e conferir que a página nunca mostra um lugar. O celular e o mapa entram nas seções dos apps.

- [ ] **Step 5: Confira e faça o commit.** Comandos: `python3 build/check_source_text.py` e `go test ./...`. Esperado: `ok` e o PASS. O commit é `docs(chat): a localização no protocolo, no guia, na privacidade e no roteiro`.
