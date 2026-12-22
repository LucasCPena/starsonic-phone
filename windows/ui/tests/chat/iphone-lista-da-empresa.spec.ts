// A lista da empresa no iPhone (spec das telas novas do iPhone, 4.4; docs/ponte-windows.md, "A lista da empresa no
// iPhone"), contra o servidor do chat de teste e a ponte falsa no modo iPhone, com a Recepção (2001) num iPhone ligado
// como celular: a conferência do GET /api/v1/empresa/contatos (sem o If-None-Match, que o CORS do servidor não deixa), o
// companyList só com uma versão nova, a linha da lista na tela Chat da empresa e os quatro momentos da conferência (a
// abertura, a janela na frente 15 minutos depois, o evento listaDeContatos e os eventos que voltam depois de uma falha);
// o 401 (Review Focus 1), o 404, a resposta que chega depois de a ligação mudar (Review Focus 3) e a empresa que perde a
// lista. O GET vai pela page.route (menos no último teste, com o servidor de verdade), e o relógio da página começa em
// 22/12/2026, às 15:00 de Brasília.
import { expect, test, type Page, type Route, type WebSocketRoute } from '@playwright/test';
import { comandos, depoisDoQueChegou, empurrar, estado, mudarEstado } from '../helpers';
import { noIphone, TAMANHOS_IPHONE } from '../ios-helpers';
import { abrirNoChat, esperarOsEventos, eventosNoAr, eventosPelaRota, semSorteio } from './abrir';
import { baseDoChat, ligarCelular, novaEmpresa } from './servidor';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true, ...noIphone(TAMANHOS_IPHONE[1]) });

const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const V1 = '0123456789abcdef0123456789abcdef';
const V2 = 'fedcba9876543210fedcba9876543210';
const CONTATOS = [
  { nome: 'Helena Costa', numero: '11911112222', obs: 'Financeiro' },
  { nome: 'Igor Mendes', numero: '11933334444' },
];
const AGORA = Date.parse('2026-12-22T18:00:00Z');
const LIDA_HOJE = Date.parse('2026-12-22T17:32:00Z');
const LIDA_ONTEM = Date.parse('2026-12-21T17:32:00Z');
/** A espera da janela na frente (o ESPERA_DA_FRENTE_MS do listaDaEmpresa.ts). */
const QUINZE_MINUTOS = 900_000;

const lista = (versao: string, lidaEm: number, contatos: unknown[] = CONTATOS) => ({ versao, lidaEm, contatos });
const responder = (rota: Route, status: number, corpo: unknown) =>
  rota.fulfill({ status, contentType: 'application/json; charset=utf-8', body: JSON.stringify(corpo) });
const daLista = (url: URL) => url.href === `${baseDoChat()}/api/v1/empresa/contatos`;
/** Os companyList que a página mandou, na ordem. */
const mandadas = async (page: Page) => (await comandos(page)).filter((c) => c.cmd === 'companyList');
const versoesMandadas = async (page: Page) => (await mandadas(page)).map((c) => c.versao);
const naFrente = (page: Page, frente: boolean) => empurrar(page, { v: 1, type: 'janela', frente });
const linhaDaLista = (page: Page) => page.locator('.chat-empresa-lista');

/** A chave de um iPhone ligado como celular a uma empresa nova (a Recepção entra quando a página abre). */
async function chaveDoIphone(): Promise<string> {
  const { codigo } = await novaEmpresa('ACME Comércio Ltda');
  return (await ligarCelular(codigo, 'iPhone')).chave;
}

/** O iPhone ligado ao chat, na aba Chat (a página conta os WebSockets, para o esperarOsEventos). */
async function abrirOIphone(page: Page, chave: string): Promise<void> {
  await abrirNoChat(page, { chave, ...RECEPCAO, extra: { plataforma: 'ios' } });
}

/** Menu → Configurações → Chat da empresa. */
async function abrirChatDaEmpresa(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Menu' }).click();
  await page.getByRole('menuitem', { name: 'Configurações' }).click();
  await page.getByRole('button', { name: /^Chat da empresa/ }).click();
  await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
}

/** O canal dos eventos pela rota, para mandar à página um evento do servidor (o último canal aberto). */
async function canalPelaRota(page: Page): Promise<{ mandar(evento: unknown): void }> {
  const canais: WebSocketRoute[] = [];
  await page.routeWebSocket(/\/api\/v1\/eventos\?/, (ws) => {
    ws.connectToServer();
    canais.push(ws);
  });
  return { mandar: (evento) => canais.at(-1)!.send(JSON.stringify(evento)) };
}

test.beforeEach(async ({ page }) => {
  await page.clock.install({ time: AGORA });
});

test('opening the linked iPhone checks the list once and sends a new list with the key', async ({ page }) => {
  const chave = await chaveDoIphone();
  const cabecalhos: Array<Record<string, string>> = [];
  await page.route(daLista, async (rota) => {
    cabecalhos.push(await rota.request().allHeaders());
    await responder(rota, 200, lista(V1, LIDA_HOJE));
  });
  await abrirOIphone(page, chave);
  await expect.poll(async () => (await mandadas(page)).length).toBe(1);
  expect(await mandadas(page)).toEqual([{ v: 1, cmd: 'companyList', chave, versao: V1, lidaEm: LIDA_HOJE, contatos: CONTATOS }]);
  expect(cabecalhos).toHaveLength(1);
  expect(cabecalhos[0].authorization).toBe(`Bearer ${chave}`);
  expect(cabecalhos[0]).not.toHaveProperty('if-none-match');
  await abrirChatDaEmpresa(page);
  await expect(linhaDaLista(page)).toHaveText('Lista da empresa: 2 contatos · atualizada às 14:32');
  // Os eventos que sobem não conferem de novo: um GET só.
  await esperarOsEventos(page);
  await depoisDoQueChegou(page);
  expect(cabecalhos).toHaveLength(1);
});

test('the same version sends nothing and only moves the read time', async ({ page }) => {
  const chave = await chaveDoIphone();
  const respostas = [lista(V1, LIDA_HOJE), lista(V1, LIDA_ONTEM)];
  let pedidos = 0;
  await page.route(daLista, (rota) => responder(rota, 200, respostas[Math.min(pedidos++, respostas.length - 1)]));
  await abrirOIphone(page, chave);
  await expect.poll(async () => (await mandadas(page)).length).toBe(1);
  await abrirChatDaEmpresa(page);
  await expect(linhaDaLista(page)).toHaveText('Lista da empresa: 2 contatos · atualizada às 14:32');

  await page.clock.runFor(QUINZE_MINUTOS);
  await naFrente(page, false);
  await naFrente(page, true);
  await expect.poll(() => pedidos).toBe(2);
  await expect(linhaDaLista(page)).toHaveText('Lista da empresa: 2 contatos · atualizada em 21/12 às 14:32');
  expect(await mandadas(page)).toHaveLength(1);
});

test('the app in front again checks only after 15 minutes', async ({ page }) => {
  const chave = await chaveDoIphone();
  let pedidos = 0;
  let inicio = 0;
  await page.route(daLista, async (rota) => {
    pedidos += 1;
    // A hora da página com o pedido no ar: a conferência começou um instante antes.
    if (pedidos === 1) inicio = await page.evaluate(() => Date.now());
    await responder(rota, 200, lista(V1, LIDA_HOJE));
  });
  await abrirOIphone(page, chave);
  await expect.poll(async () => (await mandadas(page)).length).toBe(1);

  // 14 min e 59 s depois: a janela na frente não pede (o relógio parado; o runFor entrega as mensagens).
  await page.clock.pauseAt(inicio + QUINZE_MINUTOS - 1000);
  await naFrente(page, false);
  await naFrente(page, true);
  await page.clock.runFor(10);
  await page.waitForTimeout(300);
  expect(pedidos).toBe(1);
  // 15 min: pede.
  await page.clock.runFor(1000);
  await naFrente(page, false);
  await naFrente(page, true);
  await page.clock.runFor(10);
  await expect.poll(() => pedidos).toBe(2);
});

test('the listaDeContatos event with a new version checks the list', async ({ page }) => {
  const chave = await chaveDoIphone();
  const respostas = [lista(V1, LIDA_HOJE), lista(V2, LIDA_HOJE + 60_000)];
  let pedidos = 0;
  await page.route(daLista, (rota) => responder(rota, 200, respostas[Math.min(pedidos++, respostas.length - 1)]));
  const canal = await canalPelaRota(page);
  await abrirOIphone(page, chave);
  await expect.poll(() => versoesMandadas(page)).toEqual([V1]);
  await esperarOsEventos(page);

  // O evento com a V2: a conferência, e a V2 vai ao núcleo.
  canal.mandar({ tipo: 'listaDeContatos', versao: V2 });
  await expect.poll(() => pedidos).toBe(2);
  await expect.poll(() => versoesMandadas(page)).toEqual([V1, V2]);
  // O evento com a versão que o servidor deu por último: nada.
  canal.mandar({ tipo: 'listaDeContatos', versao: V2 });
  await depoisDoQueChegou(page);
  expect(pedidos).toBe(2);
});

test('a failed check is retried when the chat channel connects again', async ({ page }) => {
  const chave = await chaveDoIphone();
  let presa: Route | null = null;
  let pedidos = 0;
  await page.route(daLista, async (rota) => {
    pedidos += 1;
    // A da abertura fica presa até os eventos subirem (e então fica sem rede); as outras respondem.
    if (pedidos === 1) presa = rota;
    else await responder(rota, 200, lista(V1, LIDA_HOJE));
  });
  await semSorteio(page);
  const eventos = await eventosPelaRota(page);
  await abrirOIphone(page, chave);
  await esperarOsEventos(page);
  await expect.poll(() => presa !== null).toBe(true);
  await presa!.abort();
  await depoisDoQueChegou(page);
  expect(await mandadas(page)).toEqual([]);
  expect(pedidos).toBe(1);

  // O canal que cai e volta: a conferência de novo, e a lista vai ao núcleo.
  await eventos.derrubar();
  await expect.poll(() => eventosNoAr(page)).toBe(0);
  eventos.voltar();
  await esperarOsEventos(page);
  await expect.poll(() => pedidos).toBe(2);
  await expect.poll(() => versoesMandadas(page)).toEqual([V1]);
});

test('a 401 on the list forgets the link', async ({ page }) => {
  const chave = await chaveDoIphone();
  let pedidos = 0;
  await page.route(daLista, (rota) => (++pedidos === 1 ? responder(rota, 200, lista(V1, LIDA_HOJE)) : responder(rota, 401, { erro: 'chave' })));
  const canal = await canalPelaRota(page);
  await abrirOIphone(page, chave);
  await expect.poll(() => versoesMandadas(page)).toEqual([V1]);
  await abrirChatDaEmpresa(page);
  await expect(linhaDaLista(page)).toBeVisible();
  await esperarOsEventos(page);

  // A conferência do evento volta com o 401 da chave: o iPhone esquece a ligação.
  canal.mandar({ tipo: 'listaDeContatos', versao: V2 });
  await expect.poll(async () => (await comandos(page)).filter((c) => c.cmd === 'chatUnlink').length).toBe(1);
  // A ponte falsa desliga e tira a lista (a contatosEmpresa vazia, com a vez seguinte): a tela volta ao campo.
  await expect(page.getByLabel('Código da empresa', { exact: true })).toBeVisible();
  await expect(linhaDaLista(page)).toHaveCount(0);
  expect((await estado(page)).empresa).toMatchObject({ situacao: 'nenhuma', quantos: 0, atualizadaEm: 0, versao: '', vez: 2 });
});

test('an old server without the list (404) is not asked again until the next check', async ({ page }) => {
  const chave = await chaveDoIphone();
  let pedidos = 0;
  await page.route(daLista, (rota) => {
    pedidos += 1;
    return responder(rota, 404, { erro: 'naoEncontrado' });
  });
  await semSorteio(page);
  const eventos = await eventosPelaRota(page);
  await abrirOIphone(page, chave);
  await expect.poll(() => pedidos).toBe(1);
  await esperarOsEventos(page);

  // Os eventos que caem e voltam não pedem de novo.
  await eventos.derrubar();
  await expect.poll(() => eventosNoAr(page)).toBe(0);
  eventos.voltar();
  await esperarOsEventos(page);
  await depoisDoQueChegou(page);
  expect(pedidos).toBe(1);
  expect(await mandadas(page)).toEqual([]);
});

test('a check that answers after the link changed sends nothing', async ({ page }) => {
  const chave = await chaveDoIphone();
  let presa: Route | null = null;
  await page.route(daLista, (rota) => {
    presa = rota;
  });
  await abrirOIphone(page, chave);
  await expect.poll(() => presa !== null).toBe(true);

  // O estado chega desligado (o chat saiu no meio da conferência), e a resposta da conferência chega depois.
  await mudarEstado(page, (s) => ({ ...s, chat: { ...s.chat, ligado: false, empresa: '' } }));
  await expect(page.getByRole('main', { name: 'Chat' }).getByRole('button', { name: 'Ligar ao chat', exact: true })).toBeVisible();
  const resposta = page.waitForResponse((r) => daLista(new URL(r.url())) && r.request().method() === 'GET');
  await responder(presa!, 200, lista(V1, LIDA_HOJE));
  await resposta;
  await depoisDoQueChegou(page);
  expect(await mandadas(page)).toEqual([]);
});

test('the company that loses its list sends the empty version', async ({ page }) => {
  const chave = await chaveDoIphone();
  const respostas = [lista(V1, LIDA_HOJE), lista('', 0, [])];
  let pedidos = 0;
  await page.route(daLista, (rota) => responder(rota, 200, respostas[Math.min(pedidos++, respostas.length - 1)]));
  const canal = await canalPelaRota(page);
  await abrirOIphone(page, chave);
  await expect.poll(() => versoesMandadas(page)).toEqual([V1]);
  await abrirChatDaEmpresa(page);
  await expect(linhaDaLista(page)).toBeVisible();
  await esperarOsEventos(page);

  // A administração tirou a lista: o evento com a versão "" e a conferência, que manda a versão "".
  canal.mandar({ tipo: 'listaDeContatos', versao: '' });
  await expect.poll(() => versoesMandadas(page)).toEqual([V1, '']);
  expect((await mandadas(page))[1]).toEqual({ v: 1, cmd: 'companyList', chave, versao: '', lidaEm: 0, contatos: [] });
  await expect(linhaDaLista(page)).toHaveCount(0);
});

test('a company without a list on the real server sends nothing', async ({ page }) => {
  const chave = await chaveDoIphone();
  const resposta = page.waitForResponse((r) => daLista(new URL(r.url())) && r.request().method() === 'GET');
  await abrirOIphone(page, chave);
  const r = await resposta;
  expect(r.status()).toBe(200);
  expect(await r.json()).toEqual({ versao: '', lidaEm: 0, contatos: [] });
  await depoisDoQueChegou(page);
  // A versão "" é a do estado (a empresa sem lista): nada vai ao núcleo.
  expect((await estado(page)).empresa.versao).toBe('');
  expect(await mandadas(page)).toEqual([]);
});
