# O chat no celular, parte 1: o servidor do chat 0.4.0 — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Quem só tem celular passa a aparecer na lista de colegas do chat, mas só depois que o celular dele abriu o
canal dos eventos pela primeira vez. A lista da reunião "agora" continua sem quem só tem celular.

**Architecture:**
- O banco ganha, em cada computador, o instante em que um celular abriu o canal dos eventos pela primeira vez
  (`computadores.chat_em`).
- O `GET /api/v1/eventos` marca esse instante logo depois que o WebSocket abre.
- O `Colegas` do banco passa a usar a regra nova. O `ColegasDaReuniao` guarda a regra de hoje, para o
  `POST /api/v1/reunioes/agora`.
- O resto da API não muda.

**Tech Stack:** Go, SQLite (`modernc`), `coder/websocket`, os testes do pacote (`go test`).

**Spec:** `docs/superpowers/specs/2026-12-03-starsonic-phone-chat-android-design.md`, seções 3.2, 4.3 e 6.1, aprovada
em 03/12/2026, às 08:02 ("pode continuar com o chat").

## Global Constraints

- A regra (spec 4.3), palavra por palavra:
  - "o servidor passa a contar o celular 'com o chat' depois que ele abre o canal dos eventos (o WebSocket) pela
    primeira vez. Ele guarda o instante, e o celular conta assim até ser tirado";
  - "uma pessoa sem computador aparece se tiver pelo menos um celular com o chat. Uma pessoa com computador aparece
    como hoje";
  - "na reunião 'agora', a lista continua sem quem só tem celular, como hoje".
- "Nada mais muda na API" (spec 6.1). A página de administração não muda (spec 3.3).
- A versão é a 0.4.0. O número vem da tag (`chat-v0.4.0`), pelo `chat-release`, e o código não muda por causa dela.
- Os registros do servidor nunca levam um nome, um ramal, um texto de mensagem ou uma posição. Um erro ao marcar o
  instante leva só o id do computador e o erro.
- Os testes usam só nomes inventados: ACME Comércio Ltda, Bruno Lima, Ana Souza e ramais 2000-2009.
- Os comandos `go` levam `NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1`.

## Review Focus

1. **Um celular tirado e ligado de novo** (uma linha nova em `computadores`) só volta à lista depois de abrir o canal
   de novo. O `chat_em` de antes, na linha tirada, não conta.
2. **Uma pessoa com PC e celular** aparece como hoje, com ou sem o `chat_em`. A regra nova só muda quem não tem
   computador ativo.
3. **O mesmo celular passa para outra pessoa** (o Editar no celular). A marca é do aparelho, e não da pessoa: a pessoa
   nova também aparece. A de antes, sem aparelho ativo, segue a regra de hoje para quem não tem aparelho.
4. **O canal que abre muitas vezes** (a reconexão a cada queda) guarda o primeiro instante e não escreve no banco a cada
   vez.
5. **Um computador (PC)** nunca ganha o `chat_em`. Para um PC, a regra é a de hoje.

---

### Task 1: O banco — a marca do chat e as duas listas

**Files:**
- Create: `chat-servidor/internal/banco/migracoes/0004_chat_no_celular.sql`
- Modify: `chat-servidor/internal/banco/computadores.go`
- Modify: `chat-servidor/internal/banco/pessoas.go:91-110` (o `Colegas`)
- Test: `chat-servidor/internal/banco/pessoas_test.go`, `chat-servidor/internal/banco/computadores_test.go`,
  `chat-servidor/internal/banco/migracao_test.go`

**Interfaces:**
- Produces:
  - `func (b *Banco) MarcarChat(ctx context.Context, computadorID int64, agoraMs int64) (bool, error)`. Marca
    `chat_em = agoraMs` só num celular ativo que ainda não tem a marca, e diz se marcou.
  - `func (b *Banco) Colegas(ctx context.Context, empresaID, excetoPessoaID int64) ([]Pessoa, error)`. É a lista do
    chat, com a regra nova.
  - `func (b *Banco) ColegasDaReuniao(ctx context.Context, empresaID, excetoPessoaID int64) ([]Pessoa, error)`. Guarda
    a regra de hoje, sem quem só tem celular.

- [ ] **Step 1: Escreva os testes que falham**
  - **`TestMarcarChat`** (computadores_test.go):
    - um celular ativo devolve `true` na primeira vez e `false` na segunda, e o `chat_em` fica o da primeira;
    - um computador (PC) devolve `false`, e o `chat_em` dele continua `NULL`;
    - um celular tirado (`saiu_em`) devolve `false`;
    - um id que não existe devolve `false`, sem erro.
  - **`TestColegas_SoCelularComChat`** (pessoas_test.go), com a montagem do `TestColegas_SoCelularFicaDeFora`:
    - antes do `MarcarChat`, o "So Celular" não está no `Colegas`;
    - depois do `MarcarChat(cel)`, ele está;
    - o "Celular Tirado" nunca está, mesmo com o `MarcarChat` feito antes de o tirar;
    - o "Celular e PC" e o "So PC" estão sempre.
  - **`TestColegasDaReuniao_SemSoCelular`**: com o celular marcado, o "So Celular" continua fora do
    `ColegasDaReuniao`. O resto da lista é igual ao `Colegas`.
  - **`TestColegas_CelularLigadoDeNovo`** (Review Focus 1): o celular marcado é tirado, e um celular novo é ligado e
    entra como a mesma pessoa. A pessoa fica fora do `Colegas` até o `MarcarChat` do celular novo.
  - **`TestColegas_CelularDeOutraPessoa`** (Review Focus 3): o celular marcado entra como outra pessoa. A pessoa nova
    aparece no `Colegas`. A de antes, sem aparelho ativo, aparece como hoje aparece quem não tem aparelho.
  - **O `TestColegas_SoCelularFicaDeFora` de hoje** passa a provar o `ColegasDaReuniao` e o `Colegas` antes da marca.
    Os nomes de teste dele continuam.
  - **O teste da migração** (no padrão do `migracao_test.go`): um banco na versão 3, com computadores, ganha a coluna
    `chat_em` `NULL` em todas as linhas.

- [ ] **Step 2: Rode e veja falhar**

  Run: `cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./internal/banco/ -run 'MarcarChat|Colegas|Migra'`

  Expected: FAIL. O `MarcarChat` e o `ColegasDaReuniao` não existem.

- [ ] **Step 3: Implemente**
  - **A migração 0004:**
    ```sql
    ALTER TABLE computadores ADD COLUMN chat_em INTEGER;
    ```
    É o instante em ms desde 1970. `NULL` quer dizer que o canal nunca abriu.
  - **O `MarcarChat`:** um `UPDATE ... SET chat_em = ? WHERE id = ? AND tipo = 'celular' AND saiu_em IS NULL AND
    chat_em IS NULL`. Devolve `true` se mudou uma linha.
  - **O `Colegas`:** a condição que tira quem só tem celular passa a exigir também que nenhum celular ativo da pessoa
    tenha `chat_em`. A pessoa aparece com um PC ativo, com um celular ativo marcado, ou sem aparelho ativo, como hoje.
  - **O `ColegasDaReuniao`:** é o SQL de hoje, palavra por palavra, com o comentário de hoje.
  - **O comentário do `Colegas`** diz a regra nova e aponta para a spec 4.3.

- [ ] **Step 4: Rode e veja passar, e depois o pacote inteiro**

  Run: `cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./internal/banco/`

  Expected: PASS.

- [ ] **Step 5: Commit**

  `feat(chat-servidor): o celular com o chat entra na lista de colegas (0.4.0)`

### Task 2: A API, o canal dos eventos e os documentos

**Files:**
- Modify: `chat-servidor/internal/api/eventos.go:127-167` (o `eventos`)
- Modify: `chat-servidor/internal/api/reunioes.go:298` (o `ColegasDaReuniao`)
- Test: `chat-servidor/internal/api/eventos_test.go`, `chat-servidor/internal/api/pessoas_test.go`,
  `chat-servidor/internal/api/reunioes_test.go`
- Modify: `docs/chat-protocolo.md` (a seção 5 "Os colegas", a seção 7 e a linha 771); `docs/chat-servidor.md` (o 0.4.0,
  perto da linha 655); `docs/superpowers/specs/2026-12-01-starsonic-phone-localizacao-design.md` (a 4.5 aponta para a
  spec nova)

**Interfaces:**
- Consumes: o `MarcarChat`, o `Colegas` e o `ColegasDaReuniao` da Task 1.

- [ ] **Step 1: Escreva os testes que falham**
  - **`TestEventos_CelularGanhaOChat`:** um celular ligado ao chat abre o canal dos eventos. A pessoa dele, sem PC,
    passa a aparecer no `GET /api/v1/pessoas` de um colega do PC.
    - Antes de o canal abrir, ela não aparece.
    - O bilhete gasto sem o WebSocket abrir (uma origem recusada, por exemplo) não marca.
    - Use o ajudante de celular que os testes da localização usam. Procure `celular` em `internal/api/*_test.go`.
  - **`TestEventos_PCNaoGanhaOChat`:** um PC abre o canal, e o `chat_em` dele continua `NULL`.
  - **`TestAgora_SemSoCelularComChat`:** o `POST /api/v1/reunioes/agora` com o ramal de quem só tem celular, mesmo com
    o canal já aberto, faz o que faz hoje com um ramal fora da lista, no padrão do `TestAgora`.
  - **`TestEventos_ReconectarNaoReescreve`** (Review Focus 4): o celular abre o canal duas vezes, e o `chat_em` fica
    o da primeira.

- [ ] **Step 2: Rode e veja falhar**

  Run: `cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./internal/api/ -run 'Eventos_Celular|Eventos_PC|Agora_Sem|Reconectar'`

  Expected: FAIL. O canal ainda não marca.

- [ ] **Step 3: Implemente**
  - **No `eventos`,** depois de o `websocket.Accept` dar certo e antes do `res.Servir`: com `c.Tipo ==
    banco.TipoCelular`, chame `s.banco.MarcarChat(r.Context(), c.ID, s.agoraMs())`.
    - Um erro vai para o registro só com o id do computador e o erro. A conexão segue.
    - O `ComputadorAtivo` já devolve o `Tipo`.
  - **Na reunião "agora"** (`reunioes.go:298`), troque o `Colegas` pelo `ColegasDaReuniao`.
  - **Os documentos:**
    - **O protocolo:** a seção 5, "Os colegas", e a linha 771 dizem a regra nova, com a 0.4.0. A seção 7 diz que a
      primeira abertura do canal por um celular conta como "o celular tem o chat".
    - **O guia do servidor:** o 0.4.0, com uma linha do que muda: quem só tem celular, com o chat no celular, aparece
      para os colegas; a reunião "agora" não muda.
    - **A spec da localização:** a 4.5 ganha "(substituída pela spec do chat no celular, seção 4.3)".

- [ ] **Step 4: Rode e veja passar, e depois todos os pacotes**

  Run: `cd chat-servidor && NO_PROXY=localhost,127.0.0.1 no_proxy=localhost,127.0.0.1 go test ./...`

  Expected: PASS. Rode também `go vet ./...` e `python3 build/check_source_text.py`, a partir da raiz do repositório.

- [ ] **Step 5: Commit**

  `feat(chat-servidor): o canal dos eventos marca o celular com o chat; a reunião agora sem mudança`
