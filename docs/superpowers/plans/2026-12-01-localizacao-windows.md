# A localização do motorista, parte 3: a aba Mapa no Windows 0.6.0 — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** o PC marcado com "Mostra o mapa" ganha a aba Mapa. Ela mostra:
- os motoristas no mapa do OpenStreetMap, com as imagens pelo servidor do chat;
- a lista com o estado de cada um;
- o Ligar, o Pausar e o Retomar;
- o fora do expediente.

Tudo segue as telas do quadro aprovado.

**Architecture:**
- **O cliente do mapa** (`windows/ui/src/mapa/cliente.ts`) mora ao lado do `ChatCliente` e do `ReunioesCliente` e usa a sessão do chat (`pedir` e `assinarSessao`): a chave, os eventos e as paradas.
- **As regras de cada estado e os textos** ficam numa parte pura (`mapa/estado.ts`).
- **A tela:**
  - a tela (`mapa/Aba.tsx`) usa a biblioteca Leaflet;
  - as imagens do mapa vêm do servidor do chat por um `fetch` com a chave e viram endereços `blob:`, e por isso a CSP não muda.
- **O núcleo (C++) não muda.**

**Tech Stack:**
- Preact e TypeScript, com o `esbuild` (`build.mjs`);
- Leaflet `1.9.4`;
- os testes Playwright de `windows/ui/tests`, com o servidor do chat 0.3.0 no modo de teste (o `tests/chat/global-setup.ts`).

**Spec:** `docs/superpowers/specs/2026-12-01-starsonic-phone-localizacao-design.md` (aprovada em 01/12/2026, às 14:15). Seções 3.3, 4.4, 6.3, 7 e 8.
- **O quadro** "Starsonic — localização" (aprovado às 14:32), com os artboards "Windows: o Mapa na janela normal", "Windows: o Mapa com a janela grande" e "Windows: fora do expediente".
- **O contrato:** `docs/chat-protocolo.md`, seção 13.

## Global Constraints

- **A versão:** este plano é o Windows `0.6.0` (spec), publicado como as outras versões. O servidor do chat 0.3.0 é instalado antes.
- **A aba Mapa só aparece** com o PC ligado ao chat e com o `GET /api/v1/localizacao` dizendo `ligada` e `mostraMapa`. A conta em uso no PC não importa (decisão 8). O `403 semMapa` esconde a aba.
- **As imagens:**
  - vêm só do servidor do chat, pelo `GET /api/v1/mapa/{z}/{x}/{y}.png`, com a chave;
  - o PC nunca pede nada ao OpenStreetMap;
  - a CSP do `index.html` não muda (`img-src 'self' data: blob:`).
- **O crédito** vem do `creditoMapa` e fica sempre à vista, no canto do mapa, sem o "Leaflet" na frente.
- **A posição fica só na memória da tela.** Ela nunca vai:
  - para o console nem para o diagnóstico;
  - para o `localStorage` nem para um arquivo;
  - para uma mensagem de erro ou um toast.
- **Cada nova conexão dos eventos relê a lista dos motoristas:** um reconectar mostra o estado do servidor, sem pinos velhos.
- **As horas** da lista e do aviso de fora do expediente são as do fuso da empresa (`expediente.fuso`), e não as do PC.
- **Os textos do quadro valem letra por letra.** Cada task cita os seus. Os marcados *(do controlador)* não estão no quadro.
- **A Leaflet:**
  - entra no `package.json` na versão exata `1.9.4`;
  - a licença BSD-2 dela vai inteira para `assets/licencas-windows.txt`, a tela de avisos de licença;
  - o CSS dela (`leaflet/dist/leaflet.css`) é copiado para o `dist` pelo `build.mjs` e entra no `index.html` como um `<link>`.
- **O repositório é público:** só os nomes inventados do quadro ("Bruno Lima", "Ana Souza", "ACME Comércio Ltda" e os outros). Nunca um endereço real.
- **Os testes nunca falam com o servidor do chat de verdade nem com o OpenStreetMap.** Eles usam o servidor de teste do `global-setup.ts`, que no modo de teste devolve a imagem de teste.

## Review Focus

1. **Os eventos caem no meio do expediente e voltam.** A lista e os pinos ficam iguais aos do servidor depois de reconectar: sem pino velho e sem pausa faltando. O teste está na Task 5.
2. **O técnico tira a marca do PC, ou desliga a localização da empresa, com a aba aberta.**
   - A aba some na hora, pelo evento `localizacao` e o `403 semMapa`.
   - As posições saem da memória.
   - A tela volta ao Teclado.
   - O teste está na Task 5.
3. **O servidor das imagens lento ou fora** (o `503 mapa`).
   - O mapa mostra as imagens que conseguiu, e um quadrado cinza onde falhou.
   - A lista continua funcionando, e não há uma repetição sem fim.
   - O teste está na Task 4.
4. **Dois PCs pausam e retomam o mesmo motorista.** O último vale nas duas telas, pelo evento `motorista`. O teste está na Task 5.
5. **A janela muda entre a normal e a grande com o mapa aberto.** O mapa acompanha o tamanho novo (`invalidateSize`) e mantém o que mostrava, sem faixa cinza. O teste está na Task 4.

---

### Task 1: O cliente do mapa

**Files:**
- Create: `windows/ui/src/mapa/cliente.ts` e `windows/ui/src/mapa/tipos.ts`
- Modify: `windows/ui/tests/chat/servidor.ts`. A `ApiDeTeste` ganha um celular, que liga com `"tipo": "celular"` e manda posições. A página de administração de teste ganha o ligar da localização e as duas marcas.
- Test: `windows/ui/tests/mapa/cliente.spec.ts`, com o servidor de teste.

**Interfaces:**
- Produces:
```ts
export interface Motorista {                    // o do protocolo 13
  pessoa: { id: number; ramal: string; nome: string; saiu: boolean };
  posicao: { lat: number; lon: number; precisao: number; em: number } | null;
  semLocalizacao: boolean;
  pausa: { por: string; em: number } | null;
}
export interface Expediente { fuso: string; dias: ({ inicio: string; fim: string } | null)[] }
export interface VistaMapa {
  aba: boolean;                                 // ligada && mostraMapa
  credito: string;                              // o creditoMapa
  motoristas: Motorista[];                      // na ordem do servidor
  dentro: boolean; muda: number | null; expediente: Expediente | null;
  pendentes: Set<number>;                       // os ids com um Pausar ou Retomar a caminho
}
export class MapaCliente {
  constructor(o: { chat: ChatCliente; base: string });
  vista(): VistaMapa;
  assinar(f: () => void): () => void;
  pausar(id: number): Promise<boolean>;         // false: falhou (o toast é da tela)
  retomar(id: number): Promise<boolean>;
  imagem(z: number, x: number, y: number, sinal: AbortSignal): Promise<Blob | null>;   // null: 503 ou falha
}
```

- [ ] **Step 1: Escreva os testes que falham**

```ts
test('a aba só no PC marcado')                // o PC sem a marca: aba false; marcado e a empresa ligada: aba true e o credito
test('a lista vem na conexão')                // depois do conectou, os motoristas, dentro, muda e expediente do servidor
test('o evento motorista troca um só')        // um PUT do celular de teste: o motorista dele muda, os outros ficam
test('o motoristaSaiu tira da lista')         // tirar a marca da pessoa na página de administração: ela sai da vista
test('o evento localizacao relê')             // tirar a marca do PC: aba false e a lista vazia
test('pausar e retomar')                      // pausar: true, e o evento traz a pausa com o nome do PC; retomar: pausa null
test('a imagem vem com a chave')              // imagem(3, 2, 5): um Blob PNG, num pedido com o Authorization do computador
test('a imagem que falha')                    // o 503 mapa (sem o servidor das imagens no teste): null, sem exceção
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `npx playwright test tests/mapa/cliente.spec.ts`, na pasta `windows/ui`. Esperado: o FAIL.

- [ ] **Step 3: Implemente,** no molde do `ReunioesCliente`:
  - **A aba:**
    - a leitura do `GET /localizacao` decide a aba;
    - o `403 semMapa` a esconde e esquece a lista;
    - a pergunta se repete a cada 5 min e a cada conexão.
  - **O `conectou`** relê a localização e os motoristas.
  - **Os eventos:**
    - o `motorista` troca o motorista pelo `pessoa.id`, e põe no fim um que não estava;
    - o `motoristaSaiu` o tira;
    - o `localizacao` relê os dois.
  - **O `parou`** (a pessoa trocou ou o chat desligou) esquece tudo e esconde a aba.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando. Esperado: o PASS, com o resto da suíte verde (`npx playwright test`).

- [ ] **Step 5: Commit:** `feat(windows): o cliente do mapa dos motoristas`

---

### Task 2: Os estados e os textos

**Files:**
- Create: `windows/ui/src/mapa/estado.ts` e `windows/ui/src/mapa/textos.ts`
- Test: `windows/ui/tests/mapa/estado.spec.ts`, com contas puras no Node, como `tests/reunioes/formato.spec.ts`.

**Interfaces:**
- Consumes: os tipos da Task 1.
- Produces:
```ts
export const CINZA_MS = 600_000;                // 10 min sem posição: o cinza
export interface EstadoNaLista { texto: string; cinza: boolean; noMapa: boolean }
export function estadoDoMotorista(m: Motorista, agora: number, dentro: boolean, fuso: string): EstadoNaLista;
export function linhaDoExpediente(dentro: boolean, muda: number | null, fuso: string, agora: number): string | null;
export function voltaDaLocalizacao(muda: number | null, fuso: string, agora: number): string | null;
export function hora(ms: number, fuso: string): string;   // "9:12", "18:00": sem o zero da frente
```

- [ ] **Step 1: Escreva os testes que falham**

```ts
test('agora e há N min')        // 59 s: "agora"; 60 s: "há 1 min"; 9 min 59 s: "há 9 min"; o tempo conta do posicao.em
test('o cinza')                 // 10 min: {texto: "sem posição há 10 min", cinza: true, noMapa: true}
test('desligada no celular')    // semLocalizacao: "localização desligada no celular", noMapa false
test('ainda sem posição hoje')  // dentro, posicao null, sem pausa: "ainda sem posição hoje", noMapa false
test('pausada')                 // pausa {por: "Ana Souza", em: 9:12 em São Paulo}: "pausada por Ana Souza às 9:12", noMapa false
test('fora do expediente')      // dentro false e sem pausa: texto "", noMapa false; com pausa, a linha da pausa
test('o fuso da empresa')       // a mesma pausa em America/Manaus: "às 8:12"
test('a linha do expediente')   // dentro, muda às 18:00: "no expediente até as 18:00"; fora: null
test('a volta')                 // muda hoje: "hoje às 8:00"; amanhã: "amanhã às 8:00";
                                // daqui a 3 dias, uma segunda: "segunda-feira às 8:00"; muda null: null
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `npx playwright test tests/mapa/estado.spec.ts`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **As horas** usam o `Intl.DateTimeFormat('pt-BR', { timeZone: fuso })`.
  - **Os dias** são `domingo`, `segunda-feira`, `terça-feira`, `quarta-feira`, `quinta-feira`, `sexta-feira` e `sábado`. "Hoje" e "amanhã" se contam no fuso da empresa.
  - **Os textos do quadro**, em `textos.ts`:
    - `agora`;
    - `há <N> min`;
    - `sem posição há <N> min`;
    - `localização desligada no celular`;
    - `ainda sem posição hoje`;
    - `pausada por <nome> às <hora>`;
    - `no expediente até as <hora>`;
    - `Fora do expediente`;
    - `A localização volta <quando> às <hora>.`;
    - `Fora do expediente, ninguém aparece no mapa. Dá para pausar quem vai folgar amanhã.`

- [ ] **Step 4: Rode e veja passar.** O mesmo comando. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(windows): os estados dos motoristas e os textos do mapa`

---

### Task 3: A aba Mapa e a lista

**Files:**
- Create: `windows/ui/src/mapa/Aba.tsx` e `windows/ui/src/mapa/Lista.tsx`
- Modify:
  - `windows/ui/src/main.tsx`: o `MapaCliente`, a sétima aba e o `Ctrl+7`;
  - o `Nav` (onde ele estiver) e `windows/ui/src/layout.ts`: a janela grande;
  - `windows/ui/src/icons.tsx`;
  - `windows/ui/src/app.css`;
  - `windows/ui/src/fake-scenarios.ts`: um cenário com o mapa, para as capturas de tela.
- Test: `windows/ui/tests/mapa/aba.spec.ts`

**Interfaces:**
- Consumes: as Tasks 1 e 2.
- Produces:
  - `export function useJanelaGrande(): boolean`, verdadeiro com a janela de 720 px de largura ou mais. É a disposição do quadro "com a janela grande".
  - A aba `'mapa'`, depois de `'reunioes'`, só com `MapaCliente.vista().aba`.

- [ ] **Step 1: Escreva os testes que falham**

```ts
test('a sétima aba')                 // PC marcado: "Mapa" na navegação e o Ctrl+7 a abre; PC sem marca: não há a aba
test('a lista da janela normal')     // cada linha: "<nome> · <ramal>", o estado da Task 2, os botões redondos
                                     // "Ligar para <nome>" e "Pausar <nome>"; a pausada tem "Retomar" no lugar do Pausar
test('a lista da janela grande')     // 1280×800: a lista à esquerda com "Ligar" e "Pausar"/"Retomar" escritos,
                                     // e "no expediente até as <hora>" ao lado do título "Mapa"
test('o Ligar disca o ramal')        // o clique manda { cmd: 'dial', numero: '<ramal>', contato: true }
test('o Pausar e o Retomar')         // o botão fica desligado enquanto o pedido vai; uma falha mostra o toast PAUSAR_FALHOU
test('fora do expediente')           // o cartão "Fora do expediente" com "A localização volta ...", e a nota da lista
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `npx playwright test tests/mapa/aba.spec.ts`. Esperado: o FAIL.

- [ ] **Step 3: Implemente,** com os quadros.
  - **Na janela normal:**
    - o título `Mapa`;
    - o mapa de 262 px de altura, com o `Ver todos`;
    - a lista embaixo;
    - na navegação, os sete itens: `Teclado`, `Atalhos`, `Recentes`, `Contatos`, `Chat`, `Reuniões` e `Mapa`.
  - **Na janela grande:**
    - a lista à esquerda, com 380 px;
    - o mapa à direita, com o `Ver todos` no canto de cima;
    - a linha do motorista selecionado fica com o fundo ciano claro.
  - **O nome na lista** centraliza o mapa no pino dele (Task 4).
  - **O toast de falha** do Pausar e do Retomar *(do controlador)*:
    - `PAUSAR_FALHOU = "Não deu para pausar. Tente de novo."`;
    - `RETOMAR_FALHOU = "Não deu para retomar. Tente de novo."`
  - **A aba some** (Review Focus 2): a vista volta ao Teclado, como a aba Reuniões quando some.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(windows): a aba Mapa com a lista dos motoristas`

---

### Task 4: O mapa e as imagens

**Files:**
- Create: `windows/ui/src/mapa/Mapa.tsx` e `windows/ui/src/mapa/camadaDoChat.ts`
- Modify:
  - `windows/ui/package.json` e `package-lock.json`: o `"leaflet": "1.9.4"`;
  - `windows/ui/build.mjs`: a cópia do `leaflet.css`;
  - `windows/ui/index.html`: o `<link rel="stylesheet" href="leaflet.css">`;
  - `windows/ui/assets/licencas-windows.txt`.
- Test: `windows/ui/tests/mapa/mapa.spec.ts`

**Interfaces:**
- Consumes: a Task 1 (`MapaCliente.imagem`) e a Task 2 (`estadoDoMotorista`).
- Produces:
  - `export function criarCamadaDoChat(imagem: MapaCliente['imagem']): L.GridLayer`. Ela é uma `GridLayer` com `createTile` assíncrono: pede a imagem, põe o `blob:` no `<img>`, e revoga o endereço no `tileunload`.
  - `export function Mapa(p: { vista: VistaMapa; grande: boolean; centrar: number | null; agora: number }): VNode`.

- [ ] **Step 1: Escreva os testes que falham**

```ts
test('as imagens vêm do chat com a chave')  // cada pedido de imagem vai a /api/v1/mapa/{z}/{x}/{y}.png com o Authorization;
                                            // nenhum pedido a tile.openstreetmap.org (page.route conta zero)
test('os pinos')                            // um pino por motorista com noMapa; o nome curto (o primeiro) na janela normal,
                                            // o inteiro na grande; o cinza com "<nome> · há <N> min" na grande
test('a posição nova move o pino')          // um PUT do celular de teste: o pino muda de lugar sem recarregar a página
test('Ver todos')                           // enquadra todos os pinos; sem pinos, o mapa fica como está
test('o crédito')                           // o texto do creditoMapa no canto, sem "Leaflet"
test('a janela muda de tamanho')            // normal → grande → normal com o mapa aberto: o mapa ocupa o espaço todo (Review Focus 5)
test('a imagem que falha')                  // as imagens respondendo 503 (page.route): quadrados cinza, a lista responde, e
                                            // nenhuma imagem é pedida de novo antes de o mapa mudar de vista (Review Focus 3)
```

- [ ] **Step 2: Rode e veja falhar.** Comando: `npx playwright test tests/mapa/mapa.spec.ts`. Esperado: o FAIL.

- [ ] **Step 3: Implemente.**
  - **Os pinos** são `L.divIcon` com o ponto e o rótulo do quadro: ciano, ou cinza quando `cinza`. Nenhuma imagem de marcador da Leaflet é usada.
  - **A vista inicial:**
    - com pinos, o `Ver todos`;
    - sem pinos, o centro do Brasil (-15.79, -47.88), zoom 4 *(do controlador)*.
  - **O clique num nome da lista** abre o pino no zoom 16.
  - **O controle de crédito** usa `prefix: false` e o `credito` da vista.
  - **O tamanho:** o mapa chama `invalidateSize` quando a janela muda de tamanho.

- [ ] **Step 4: Rode e veja passar.** O mesmo comando, e depois a suíte inteira. Esperado: o PASS.

- [ ] **Step 5: Commit:** `feat(windows): o mapa com a Leaflet e as imagens pelo chat`

---

### Task 5: De ponta a ponta

**Files:**
- Test: `windows/ui/tests/mapa/ponta-a-ponta.spec.ts`, com o servidor de teste, a página de administração de teste e dois celulares de teste.

**Interfaces:**
- Consumes: as Tasks 1 a 4, e a `ApiDeTeste` e a administração de teste da Task 1.

- [ ] **Step 1: Escreva os testes**

```ts
test('o dia do gerente')
// a empresa com a localização ligada; o PC marcado; duas pessoas marcadas, cada uma com um celular de teste.
// Os celulares mandam: os dois pinos e "agora"; um PUT com idadeMs 120000: "há 2 min";
// um {"semLocalizacao": true}: "localização desligada no celular".
test('os eventos caem e voltam')    // o WebSocket fecha; um celular manda e o outro é pausado por outro PC;
                                    // depois de reconectar: o pino novo e a linha "pausada por ..." (Review Focus 1)
test('a marca sai com a aba aberta') // tirar o "Mostra o mapa" na administração: a aba some e a vista vai ao Teclado (Review Focus 2)
test('dois PCs pausam')             // o PC A pausa e o PC B retoma: as duas telas terminam sem a pausa (Review Focus 4)
test('o celular pausado é recusado') // depois do Pausar, o PUT do celular de teste responde 409 pausada
test('fora do expediente')          // o expediente da empresa começando amanhã: o cartão com "amanhã às <hora>" e
                                    // o Pausar ainda funciona
```

- [ ] **Step 2: Rode.** Comando: `npx playwright test tests/mapa/ponta-a-ponta.spec.ts`. Esperado: o PASS. Se um teste falhar, a falha é das Tasks 1 a 4: corrija lá, com um teste novo que falhe antes.

- [ ] **Step 3: Commit:** `test(windows): o mapa de ponta a ponta com o servidor do chat`

---

### Task 6: Os documentos

**Files:**
- Modify:
  - `docs/teste-manual.md`: a seção nova `34. O Mapa no Windows (0.6.0)` e a linha dela nos critérios;
  - `docs/privacidade-localizacao.md`: uma parte sobre o PC do gerente.

- [ ] **Step 1: O roteiro, seção 34.**
  - Com o chat 0.3.0 e um celular de verdade:
    - a aba só no PC marcado;
    - os pinos e os estados;
    - o `Ver todos` e o clique no nome;
    - o Ligar;
    - o Pausar e o Retomar em dois PCs;
    - o fora do expediente;
    - tirar a marca com a aba aberta.
  - E o diagnóstico do app, que nunca traz uma posição.

- [ ] **Step 2: A nota de privacidade.**
  - O PC marcado guarda as imagens do mapa no cache do app por até um dia (`private, max-age=86400`).
  - Ele não guarda as posições: a lista vem com `no-store`, e as posições ficam só na memória da tela.

- [ ] **Step 3: Confira e faça o commit.** Comando: `python3 build/check_source_text.py`. Esperado: `ok`. O commit é `docs(windows): o mapa no roteiro e na privacidade`.
