// As saídas da reunião dentro do app (plano 3b, Task 7): o fechar da janela com a pessoa na reunião pergunta antes
// ("Sair da reunião?"), os fins da página (saiu, tirado, acabou, linkInvalido), a queda (o `fora`), a troca de conta
// e o chat desligado, a sessão do Windows bloqueada e o "Atualizar agora". A página é a paginaFalsa: ela responde ao
// `sair` (ou não) pelo que o teste manda. O `estado` `entrada` que a página manda antes de cada `fim` não é um fim.
import { expect, test, type Page } from '@playwright/test';
import {
  capturar,
  comandos,
  depoisDoQueChegou,
  empurrar,
  entrarNaAdmin,
  esperarComando,
  mudarEstado,
  semViolacoesSerias,
  type Comando,
} from '../helpers';
import { empresaComReunioes } from '../chat/servidor';
import { esperarOsEventos, pararORelogio } from '../chat/abrir';
import { abrirNasReunioes, comEventos, marcar, meioDiaDeHoje, noRelogioDaPagina, paginaFalsa } from './abrir';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const EMPRESA = 'ACME Comércio Ltda';
const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const CAIXA = { ramal: '2015', nome: 'Caixa 2' };
const PLANEJAMENTO = 'Planejamento de dezembro';
const MARIA = { id: '0123456789abcdef', nome: 'Maria Lima' };
const PERGUNTA = 'Sair da reunião?';
const TEXTO_DA_PERGUNTA = 'Fechar a janela tira você da reunião.';
const CONTINUAR = 'Continuar na reunião';
const SAIR = 'Sair da reunião';
const FECHAR_A_JANELA = 'Fechar para a bandeja';
const EM_REUNIAO = 'Ocupado · em reunião';
const EM_LIGACAO = 'Ocupado · em ligação';
const NA_REUNIAO = 'Você está na reunião';
const FORA = 'Você está fora da reunião';
const TIRADO = 'Você foi tirado da reunião';
const ACABOU = 'A reunião acabou';
const LINK_SEM_VALOR = 'Este link não vale mais';
const CAIU = 'A conexão com a reunião caiu. Entre de novo pela aba Reuniões.';
const CONTA_MUDOU = 'Você saiu da reunião porque a conta mudou.';
const COMPUTADOR_SAIU = 'Você saiu da reunião porque o computador saiu do chat.';
const VOCE_SAIU = 'Você saiu da reunião';
const AVISOS = [TIRADO, ACABOU, LINK_SEM_VALOR, CAIU, CONTA_MUDOU, COMPUTADOR_SAIU];

test.afterEach(async ({ page }) => {
  await page.unrouteAll({ behavior: 'ignoreErrors' });
});

const SEM_VIDEO = { oferece: false, ativo: false, imagem: false, camera: false, cedo: false };
const ANA = { id: 52, number: '2003', name: 'Ana Souza', incoming: true, held: false };

/** A Ana ligando, tocando. */
function ligacaoTocando(): Record<string, unknown> {
  const l = ligacaoAtendida();
  l.top = { ...ANA, phase: 'ringing', activeSinceMs: 0, video: SEM_VIDEO };
  return l;
}

/** Uma ligação atendida com a Ana. */
function ligacaoAtendida(): Record<string, unknown> {
  return {
    top: { ...ANA, phase: 'active', activeSinceMs: meioDiaDeHoje() - 5_000, video: SEM_VIDEO },
    second: null,
    secondKind: 'none',
    muted: false,
    conference: false,
    conferenceSinceMs: 0,
    consulting: false,
    colleagueActive: false,
    sala: null,
  };
}

const quadro = (page: Page) => page.locator('iframe[title="Reunião"]');
const botao = (page: Page, nome: string) => page.getByRole('button', { name: nome, exact: true });
const linhaDe = (page: Page, assunto: string) => page.getByRole('article').filter({ hasText: assunto });
const regiao = (page: Page, nome: string) => page.getByRole('region', { name: nome, exact: true });
const pergunta = (page: Page) => page.getByRole('alertdialog', { name: PERGUNTA, exact: true });
const aviso = (page: Page, texto: string) => page.getByText(texto, { exact: true });
const titulo = (page: Page) => page.getByRole('heading', { name: 'Reuniões', level: 1 });
/** Os botões da barra de título que a pessoa alcança: a da vista à vista, ou a do app de sempre (sem a vista ou com ela
 *  escondida). */
const daBarra = (page: Page, nome: string) =>
  page
    .locator('.reuniao-vista:not(.reuniao-vista-escondida) .titlebar, .tela-de-baixo:not([inert]) .titlebar')
    .getByRole('button', { name: nome, exact: true });
const barraDaVista = (page: Page) => page.locator('.reuniao .titlebar');
const barraDoApp = (page: Page) => page.locator('.win:not(.reuniao) .titlebar');
const doTipo = async (page: Page, cmd: string): Promise<Comando[]> =>
  (await comandos(page)).filter((c) => c.cmd === cmd);
const janelas = async (page: Page) => (await doTipo(page, 'videoWindow')).map((c) => c.modo);
const soVoz = async (page: Page) => (await doTipo(page, 'soVoz')).map((c) => c.ligado);
/** Os pedidos que foram ao aviso (o comando com o `pedido`): depois do fim ou da queda da reunião do app, nenhum. */
const pedidosNoAviso = async (page: Page) =>
  (await doTipo(page, 'reuniaoPedido')).filter((c) => c.pedido !== undefined);
const nomeDoTema = (tema: 'light' | 'dark') => (tema === 'light' ? 'claro' : 'escuro');

type Pagina = Awaited<ReturnType<typeof paginaFalsa>>;
const tipos = async (pagina: Pagina) => (await pagina.recebidas()).map((m) => (m as { tipo?: string }).tipo);
const bloqueios = async (pagina: Pagina) =>
  (await pagina.recebidas())
    .filter((m) => (m as { tipo?: string }).tipo === 'bloqueio')
    .map((m) => (m as { ligado?: boolean }).ligado);

interface Aberta {
  codigo: string;
  pagina: Pagina;
  eventos: Awaited<ReturnType<typeof comEventos>>;
  leituras: () => number;
  /** O servidor tira este computador do chat (a chave deixa de valer). */
  desligar: () => Promise<unknown>;
}

/**
 * Abre o app nas Reuniões com uma reunião marcada, entra nela pelo app, e a página diz a fase. `relogio`: o relógio da
 * página instalado e parado (para andar com o runFor); sem ele, o tempo é o de verdade, com a hora fixa no meio-dia.
 */
async function naReuniao(
  page: Page,
  o: { fase?: 'naReuniao' | 'entrada'; cenario?: 'chat-duas-contas'; relogio?: boolean } = {},
): Promise<Aberta> {
  const { pessoas } = await empresaComReunioes(EMPRESA, o.cenario ? [RECEPCAO, CAIXA] : [RECEPCAO]);
  const codigo = (await marcar(pessoas[0].api, noRelogioDaPagina(0, 14, 0), PLANEJAMENTO)).codigo;
  const pagina = await paginaFalsa(page, codigo);
  const eventos = await comEventos(page);
  let lidas = 0;
  page.on('request', (r) => {
    if (new URL(r.url()).pathname === '/api/v1/reunioes' && r.method() === 'GET') lidas += 1;
  });
  if (o.relogio) await page.clock.install({ time: meioDiaDeHoje() });
  else await page.clock.setFixedTime(meioDiaDeHoje());
  await abrirNasReunioes(page, { chave: pessoas[0].chave, ...RECEPCAO, ...(o.cenario ? { cenario: o.cenario } : {}) });
  await esperarOsEventos(page);
  if (o.relogio) await pararORelogio(page);
  await linhaDe(page, PLANEJAMENTO).getByRole('button', { name: 'Entrar', exact: true }).click();
  await esperarComando(page, { cmd: 'videoWindow', modo: 'grande', fixo: true });
  await expect(quadro(page)).toBeVisible();
  await expect.poll(async () => (await tipos(pagina)).filter((t) => t === 'passe').length).toBe(1);
  const fase = o.fase ?? 'naReuniao';
  await pagina.mandar({ tipo: 'estado', fase, microfone: true });
  if (fase === 'naReuniao') {
    await expect(barraDaVista(page)).toContainText(EM_REUNIAO);
  } else {
    await pagina.mandar({ tipo: 'link', url: 'https://exemplo.com/depois-do-estado' });
    await esperarComando(page, { cmd: 'reuniaoLink', url: 'https://exemplo.com/depois-do-estado' });
  }
  return { codigo, pagina, eventos, leituras: () => lidas, desligar: () => pessoas[0].api.desligar() };
}

/** A página diz o fim como a de verdade: o `estado` `entrada` primeiro (ela sai de `naReuniao`), e então o `fim`. */
async function fimDaPagina(page: Page, pagina: Pagina, motivo: string, parado = false): Promise<void> {
  await pagina.mandar({ tipo: 'estado', fase: 'entrada', microfone: false });
  // O `entrada` não é um fim: nada fecha antes do `fim`. Com o relógio parado, o `soVoz` desligado diz que o app o
  // tratou (o depoisDoQueChegou espera um quadro e um relógio que não andam).
  if (parado) await expect.poll(async () => (await soVoz(page)).at(-1)).toBe(false);
  else await depoisDoQueChegou(page);
  await expect(quadro(page)).toHaveCount(1);
  await pagina.mandar({ tipo: 'fim', motivo });
}

test('fechar a janela na reunião pergunta antes', async ({ page }) => {
  // O relógio parado: entre o `sair` e o `fim` o teste faz muitas idas e voltas, e o app fecha a vista sozinho em 2 s.
  const { pagina } = await naReuniao(page, { relogio: true });
  await daBarra(page, FECHAR_A_JANELA).click();
  const p = pergunta(page);
  await expect(p).toBeVisible();
  await expect(p.getByRole('heading', { name: PERGUNTA })).toBeVisible();
  await expect(p.getByText(TEXTO_DA_PERGUNTA, { exact: true })).toBeVisible();
  await expect(botao(page, CONTINUAR)).toBeFocused();
  await expect(botao(page, SAIR)).toHaveCSS('background-color', 'rgb(194, 59, 59)');
  // O Esc é o "Continuar na reunião": a pergunta fecha, e nenhum comando sai.
  await page.keyboard.press('Escape');
  await expect(p).toHaveCount(0);
  await expect(quadro(page)).toBeVisible();
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
  expect(await tipos(pagina)).not.toContain('sair');
  // O botão "Continuar" também.
  await daBarra(page, FECHAR_A_JANELA).click();
  await botao(page, CONTINUAR).click();
  await expect(p).toHaveCount(0);
  expect(await doTipo(page, 'closeToTray')).toEqual([]);

  // O "Sair da reunião": o `sair` à página; a janela só vai à bandeja com o `fim`.
  await daBarra(page, FECHAR_A_JANELA).click();
  await botao(page, SAIR).click();
  await expect.poll(() => tipos(pagina)).toContain('sair');
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
  // O segundo clique no "Sair" não manda um segundo `sair`.
  await botao(page, SAIR).click({ force: true });
  expect((await tipos(pagina)).filter((t) => t === 'sair')).toHaveLength(1);
  await fimDaPagina(page, pagina, 'saiu', true);
  await expect(quadro(page)).toHaveCount(0);
  await expect(p).toHaveCount(0);
  await esperarComando(page, { cmd: 'closeToTray' });
  expect(await doTipo(page, 'closeToTray')).toHaveLength(1);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
  // O `soVoz` desligado ao fechar direto de `naReuniao`, antes de qualquer outro estado.
  expect(await soVoz(page)).toEqual([false, true, false]);
});

test('sem o fim em 2 s, a vista fecha assim mesmo', async ({ page }) => {
  const { pagina } = await naReuniao(page, { relogio: true });
  await daBarra(page, FECHAR_A_JANELA).click();
  await botao(page, SAIR).click();
  await expect.poll(() => tipos(pagina)).toContain('sair');
  // A página não responde: antes dos 2 s, a vista continua.
  await page.clock.runFor(1_900);
  await expect(quadro(page)).toBeVisible();
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
  await page.clock.runFor(200);
  await expect(quadro(page)).toHaveCount(0);
  await esperarComando(page, { cmd: 'closeToTray' });
  expect(await soVoz(page)).toEqual([false, true, false]);
});

test('fechar antes de entrar não pergunta', async ({ page }) => {
  await naReuniao(page, { fase: 'entrada' });
  await daBarra(page, FECHAR_A_JANELA).click();
  await esperarComando(page, { cmd: 'closeToTray' });
  await expect(pergunta(page)).toHaveCount(0);
  await expect(quadro(page)).toHaveCount(0);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
});

test('o minimizar não pergunta, e a reunião continua', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await daBarra(page, 'Minimizar').click();
  await esperarComando(page, { cmd: 'minimize' });
  await expect(pergunta(page)).toHaveCount(0);
  await expect(quadro(page)).toBeVisible();
  expect(await tipos(pagina)).not.toContain('sair');
});

test('fechar no Telefone e numa ligação pergunta na camada do app', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  await daBarra(page, FECHAR_A_JANELA).click();
  await expect(pergunta(page)).toBeVisible();
  await expect(botao(page, CONTINUAR)).toBeFocused();
  await botao(page, CONTINUAR).click();
  await expect(pergunta(page)).toHaveCount(0);
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  // Na pausa de uma ligação (a vista escondida, a faixa da tela 13), também.
  await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoAtendida() }));
  await expect(regiao(page, FORA)).toBeVisible();
  await daBarra(page, FECHAR_A_JANELA).click();
  await expect(pergunta(page)).toBeVisible();
  const resposta = pagina.responderAoSair('saiu');
  await botao(page, SAIR).click();
  await resposta;
  await expect(quadro(page)).toHaveCount(0);
  await esperarComando(page, { cmd: 'closeToTray' });
  // A pessoa fica na tela da ligação, sem a faixa; a janela não foi mexida (a vista estava escondida).
  await expect(regiao(page, FORA)).toHaveCount(0);
  await expect(page.getByRole('main', { name: 'Ligação' })).toBeVisible();
  expect(await janelas(page)).toEqual(['grande', 'normal']);
});

for (const [motivo, texto] of [
  ['tirado', TIRADO],
  ['acabou', ACABOU],
  ['linkInvalido', LINK_SEM_VALOR],
  ['saiu', null],
] as const) {
  test(`o fim ${motivo} volta à aba${texto ? ', com o aviso' : ', sem aviso'}`, async ({ page }) => {
    const { codigo, pagina, eventos, leituras } = await naReuniao(page);
    const antes = leituras();
    await fimDaPagina(page, pagina, motivo);
    await expect(quadro(page)).toHaveCount(0);
    // De volta à aba Reuniões, com a lista lida de novo.
    await expect(titulo(page)).toBeVisible();
    await expect.poll(() => leituras()).toBeGreaterThan(antes);
    if (texto) await expect(aviso(page, texto)).toBeVisible();
    for (const outro of AVISOS) if (outro !== texto) await expect(aviso(page, outro)).toHaveCount(0);
    expect(await janelas(page)).toEqual(['grande', 'normal']);
    expect(await soVoz(page)).toEqual([false, true, false]);
    // A pessoa não está mais em reunião: a barra, uma ligação depois e o aviso do canto.
    await expect(barraDoApp(page)).not.toContainText(EM_REUNIAO);
    await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoAtendida() }));
    await expect(barraDoApp(page).locator('.account-status-text')).toHaveText(EM_LIGACAO);
    await expect(regiao(page, FORA)).toHaveCount(0);
    expect(await janelas(page)).toEqual(['grande', 'normal']);
    // Um pedido para entrar naquela reunião já não vai ao aviso como o dela.
    await eventos.mandar({ tipo: 'reuniaoParticipantes', reuniao: codigo, participantes: [], pedidos: [MARIA] });
    await depoisDoQueChegou(page);
    expect(await pedidosNoAviso(page)).toEqual([]);
  });
}

test('o fim com a pessoa no Telefone fica onde está', async ({ page }) => {
  const { pagina, leituras } = await naReuniao(page);
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  // A aba Teclado (a pessoa não está nas Reuniões).
  await page.locator('nav.nav button.tab-teclado').click();
  await expect(page.locator('nav.nav button.tab-teclado')).toHaveAttribute('aria-current', 'page');
  const antes = leituras();
  await fimDaPagina(page, pagina, 'tirado');
  await expect(quadro(page)).toHaveCount(0);
  await expect(regiao(page, NA_REUNIAO)).toHaveCount(0);
  await expect(aviso(page, TIRADO)).toBeVisible();
  await expect(page.locator('nav.nav button.tab-teclado')).toHaveAttribute('aria-current', 'page');
  await expect(barraDoApp(page)).not.toContainText(EM_REUNIAO);
  await expect.poll(() => leituras()).toBeGreaterThan(antes);
  // O Telefone não manda a janela ao normal de novo: ela já estava nele.
  expect(await janelas(page)).toEqual(['grande', 'normal']);
});

test('o fim com a reunião em pausa por uma ligação fica na tela da ligação', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoAtendida() }));
  await expect(regiao(page, FORA)).toBeVisible();
  await pagina.mandar({ tipo: 'fim', motivo: 'acabou' });
  await expect(quadro(page)).toHaveCount(0);
  await expect(regiao(page, FORA)).toHaveCount(0);
  await expect(aviso(page, ACABOU)).toBeVisible();
  await expect(page.getByRole('main', { name: 'Ligação' })).toBeVisible();
  await expect(barraDoApp(page).locator('.account-status-text')).toHaveText(EM_LIGACAO);
  // A ligação acaba: nada de pausa, nem vista de volta.
  await mudarEstado(page, (s) => ({ ...s, ligacao: null }));
  await depoisDoQueChegou(page);
  await expect(quadro(page)).toHaveCount(0);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
});

test('a queda deixa a vista, e a pessoa deixa de estar em reunião', async ({ page }) => {
  const { codigo, pagina, eventos } = await naReuniao(page);
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: false });
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  // A vista fica, com o "Você saiu da reunião" da página dela; a barra perde o "em reunião".
  await expect.poll(() => soVoz(page)).toEqual([false, true, false]);
  await expect(quadro(page)).toBeVisible();
  await expect(barraDaVista(page)).not.toContainText(EM_REUNIAO);
  await expect(aviso(page, CAIU)).toHaveCount(0);
  // A reunião sai do aviso do canto: o pedido dela não vai como o da vista.
  await eventos.mandar({ tipo: 'reuniaoParticipantes', reuniao: codigo, participantes: [], pedidos: [MARIA] });
  await depoisDoQueChegou(page);
  expect(await pedidosNoAviso(page)).toEqual([]);
  // O bloqueio não vai mais à página.
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: true });
  await depoisDoQueChegou(page);
  expect(await bloqueios(pagina)).toEqual([]);
  // A pessoa entra de novo (o "Entrar de novo" da página): a barra volta a dizer "em reunião", e o bloqueio vai.
  await pagina.mandar({ tipo: 'estado', fase: 'naReuniao', microfone: true });
  await expect(barraDaVista(page).locator('.account-status-text')).toHaveText(EM_REUNIAO);
  await expect.poll(() => bloqueios(pagina)).toEqual([true]);
  // De novo fora: o Telefone e o fechar a fecham, sem perguntar.
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect.poll(() => soVoz(page)).toEqual([false, true, false, true, false]);
  await botao(page, 'Telefone').click();
  await expect(quadro(page)).toHaveCount(0);
  await expect(pergunta(page)).toHaveCount(0);
});

test('o fechar na queda fecha a vista sem perguntar', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect.poll(() => soVoz(page)).toEqual([false, true, false]);
  await daBarra(page, FECHAR_A_JANELA).click();
  await esperarComando(page, { cmd: 'closeToTray' });
  await expect(pergunta(page)).toHaveCount(0);
  await expect(quadro(page)).toHaveCount(0);
});

test('a queda com a reunião escondida fecha a vista e avisa', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  await page.locator('nav.nav button.tab-teclado').click();
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect(quadro(page)).toHaveCount(0);
  await expect(regiao(page, NA_REUNIAO)).toHaveCount(0);
  await expect(aviso(page, CAIU)).toBeVisible();
  await expect(page.locator('nav.nav button.tab-teclado')).toHaveAttribute('aria-current', 'page');
  await expect(aviso(page, VOCE_SAIU)).toHaveCount(0);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
  expect(await soVoz(page)).toEqual([false, true, false]);
});

test('a queda com a reunião em pausa fecha a vista e avisa, e a ligação segue', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoAtendida() }));
  await expect(regiao(page, FORA)).toBeVisible();
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect(quadro(page)).toHaveCount(0);
  await expect(regiao(page, FORA)).toHaveCount(0);
  await expect(aviso(page, CAIU)).toBeVisible();
  await expect(page.getByRole('main', { name: 'Ligação' })).toBeVisible();
  // O fim da ligação não traz o "Você saiu da reunião" da página de volta.
  await mudarEstado(page, (s) => ({ ...s, ligacao: null }));
  await depoisDoQueChegou(page);
  await expect(quadro(page)).toHaveCount(0);
  await expect(aviso(page, VOCE_SAIU)).toHaveCount(0);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
});

test('a troca de conta tira a pessoa da reunião', async ({ page }) => {
  const { pagina } = await naReuniao(page, { cenario: 'chat-duas-contas' });
  const resposta = pagina.responderAoSair('saiu');
  await mudarEstado(page, (s) => {
    const conta = s.contas.find((c: { ramal: string }) => c.ramal === CAIXA.ramal);
    return {
      ...s,
      contas: s.contas.map((c: { id: string }) => ({ ...c, emUso: c.id === conta.id })),
      conta: { ...conta, status: 'conectado', texto: `Conectado · ${conta.servidor}`, internet: true },
    };
  });
  // O `sair` à página (a resposta o confere) e, com o `fim`, a vista fecha.
  await resposta;
  await expect(quadro(page)).toHaveCount(0);
  await expect(aviso(page, CONTA_MUDOU)).toBeVisible();
  await expect(aviso(page, COMPUTADOR_SAIU)).toHaveCount(0);
  expect(await janelas(page)).toEqual(['grande', 'normal']);
  expect(await soVoz(page)).toEqual([false, true, false]);
});

test('um pronta depois da troca de conta, antes do fim, não ganha um passe', async ({ page }) => {
  // O relógio parado: os 2 s do `sair` não passam, e a vista fica saindo enquanto o teste manda o `pronta`.
  const { pagina } = await naReuniao(page, { cenario: 'chat-duas-contas', relogio: true });
  let pedidosDoPasse = 0;
  page.on('request', (r) => {
    if (new URL(r.url()).pathname.endsWith('/passe')) pedidosDoPasse += 1;
  });
  await mudarEstado(page, (s) => {
    const conta = s.contas.find((c: { ramal: string }) => c.ramal === CAIXA.ramal);
    return {
      ...s,
      contas: s.contas.map((c: { id: string }) => ({ ...c, emUso: c.id === conta.id })),
      conta: { ...conta, status: 'conectado', texto: `Conectado · ${conta.servidor}`, internet: true },
    };
  });
  await page.clock.runFor(1);
  await expect.poll(() => tipos(pagina)).toContain('sair');

  // A página, ainda de pé, manda um `pronta`: nenhum passe é pedido nem vai à página da pessoa de antes.
  await pagina.mandar({ tipo: 'pronta' });
  // O `link` que vem depois, em ordem, diz que o app já tratou o `pronta`.
  await pagina.mandar({ tipo: 'link', url: 'https://exemplo.com/depois-do-pronta' });
  await esperarComando(page, { cmd: 'reuniaoLink', url: 'https://exemplo.com/depois-do-pronta' });
  await page.clock.runFor(1);
  expect(pedidosDoPasse).toBe(0);
  expect((await tipos(pagina)).filter((t) => t === 'passe')).toHaveLength(1);

  // Os 2 s sem o `fim`: a vista fecha assim mesmo, com o aviso da conta.
  await page.clock.runFor(2_000);
  await expect(quadro(page)).toHaveCount(0);
  await expect(aviso(page, CONTA_MUDOU)).toBeVisible();
});

test('o chat desligado tira a pessoa da reunião, com o aviso do computador', async ({ page }) => {
  const { pagina } = await naReuniao(page, { relogio: true });
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  await mudarEstado(page, (s) => ({ ...s, chat: { ...s.chat, ligado: false } }));
  await page.clock.runFor(1);
  await expect.poll(() => tipos(pagina)).toContain('sair');
  // A página não responde: em 2 s a vista fecha assim mesmo, e o aviso é o do chat desligado.
  await page.clock.runFor(2_000);
  await expect(quadro(page)).toHaveCount(0);
  await expect(regiao(page, NA_REUNIAO)).toHaveCount(0);
  await expect(aviso(page, COMPUTADOR_SAIU)).toBeVisible();
  await expect(aviso(page, CONTA_MUDOU)).toHaveCount(0);
  expect(await soVoz(page)).toEqual([false, true, false]);
});

test('o Windows bloqueado desliga a câmera da reunião', async ({ page }) => {
  const { pagina } = await naReuniao(page, { fase: 'entrada' });
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: true });
  await expect.poll(() => bloqueios(pagina)).toEqual([true]);
  // A mesma mensagem de novo não manda nada.
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: true });
  await depoisDoQueChegou(page);
  expect(await bloqueios(pagina)).toEqual([true]);
  // A fase que passa a `naReuniao` com a sessão bloqueada manda o bloqueio de novo.
  await pagina.mandar({ tipo: 'estado', fase: 'naReuniao', microfone: true });
  await expect.poll(() => bloqueios(pagina)).toEqual([true, true]);
  // O mesmo estado de novo não é uma fase nova.
  await pagina.mandar({ tipo: 'estado', fase: 'naReuniao', microfone: false });
  await depoisDoQueChegou(page);
  expect(await bloqueios(pagina)).toEqual([true, true]);
  // O desbloqueio vai com o `ligado` falso, e nada aparece na tela do app.
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: false });
  await expect.poll(() => bloqueios(pagina)).toEqual([true, true, false]);
  await expect(quadro(page)).toBeVisible();
  await expect(pergunta(page)).toHaveCount(0);
  // Escondida pelo Telefone, a reunião também recebe o bloqueio.
  await botao(page, 'Telefone').click();
  await empurrar(page, { v: 1, type: 'sessao', bloqueada: true });
  await expect.poll(() => bloqueios(pagina)).toEqual([true, true, false, true]);
});

test('o Atualizar agora pergunta antes', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await empurrar(page, { v: 1, type: 'update', versao: '9.9.9', notas: '' });
  const atualizacao = page.getByRole('dialog', { name: 'Atualização' });
  await expect(atualizacao).toBeVisible();
  await botao(page, 'Atualizar agora').click();
  await expect(pergunta(page)).toBeVisible();
  await expect(botao(page, CONTINUAR)).toBeFocused();
  expect(await doTipo(page, 'updateNow')).toEqual([]);
  // O "Continuar na reunião" volta à pergunta da atualização.
  await botao(page, CONTINUAR).click();
  await expect(pergunta(page)).toHaveCount(0);
  await expect(atualizacao).toBeVisible();
  expect(await tipos(pagina)).not.toContain('sair');
  await botao(page, 'Atualizar agora').click();
  const resposta = pagina.responderAoSair('saiu');
  await botao(page, SAIR).click();
  await resposta;
  await esperarComando(page, { cmd: 'updateNow' });
  await expect(quadro(page)).toHaveCount(0);
  expect(await doTipo(page, 'updateLater')).toEqual([]);
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
});

test('o Depois da atualização não pergunta, com a pessoa na reunião', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await empurrar(page, { v: 1, type: 'update', versao: '9.9.9', notas: '' });
  await botao(page, 'Depois').click();
  await esperarComando(page, { cmd: 'updateLater' });
  await expect(pergunta(page)).toHaveCount(0);
  expect(await tipos(pagina)).not.toContain('sair');
});

test('o Desligar do chat, com a reunião no Telefone, diz que o computador saiu do chat', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  await entrarNaAdmin(page);
  const resposta = pagina.responderAoSair('saiu');
  await page.getByRole('button', { name: 'Desligar do chat' }).click();
  await resposta;
  await expect(quadro(page)).toHaveCount(0);
  await expect(aviso(page, COMPUTADOR_SAIU)).toBeVisible();
  await expect(aviso(page, CONTA_MUDOU)).toHaveCount(0);
});

test('a chave recusada tira a pessoa da reunião, com o aviso do computador', async ({ page }) => {
  const { pagina, desligar } = await naReuniao(page);
  const resposta = pagina.responderAoSair('saiu');
  await desligar();
  await resposta;
  await expect(quadro(page)).toHaveCount(0);
  await expect(aviso(page, COMPUTADOR_SAIU)).toBeVisible();
  await expect(aviso(page, CONTA_MUDOU)).toHaveCount(0);
});

test('depois da queda, os eventos da reunião deixada só voltam ao aviso quando ela abre de novo', async ({ page }) => {
  const { codigo, pagina, eventos } = await naReuniao(page);
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect.poll(() => soVoz(page)).toEqual([false, true, false]);
  const comPedido = { tipo: 'reuniaoParticipantes', reuniao: codigo, participantes: [], pedidos: [MARIA] };
  await eventos.mandar(comPedido);
  await depoisDoQueChegou(page);
  expect(await pedidosNoAviso(page)).toEqual([]);
  // O Telefone fecha a vista; o "Abrir no navegador" abre a reunião de novo, e os pedidos dela voltam ao aviso.
  await botao(page, 'Telefone').click();
  await expect(quadro(page)).toHaveCount(0);
  await page.getByRole('button', { name: /^Mais opções de / }).click();
  await page.getByRole('menu').getByRole('menuitem', { name: 'Abrir no navegador' }).click();
  await expect.poll(async () => (await doTipo(page, 'reuniaoNavegador')).length).toBe(1);
  await eventos.mandar(comPedido);
  await expect.poll(async () => (await pedidosNoAviso(page)).length).toBeGreaterThan(0);
});

test('a pergunta que some sozinha deixa o foco numa tela que fica', async ({ page }) => {
  const { pagina } = await naReuniao(page);
  await daBarra(page, FECHAR_A_JANELA).click();
  await expect(pergunta(page)).toBeVisible();
  await pagina.mandar({ tipo: 'estado', fase: 'fora', microfone: false });
  await expect(pergunta(page)).toHaveCount(0);
  await expect
    .poll(() => page.evaluate(() => document.activeElement !== null && document.activeElement !== document.body))
    .toBe(true);
});

test('o segundo clique do clique duplo no Continuar não cai na tela de baixo', async ({ page }) => {
  await naReuniao(page);
  await botao(page, 'Telefone').click();
  await expect(regiao(page, NA_REUNIAO)).toBeVisible();
  await daBarra(page, FECHAR_A_JANELA).click();
  await expect(pergunta(page)).toBeVisible();
  await page.evaluate(() => {
    const w = window as unknown as { foraDoDialogo: number };
    w.foraDoDialogo = 0;
    document.addEventListener('click', (e) => {
      if (!(e.target as Element).closest('dialog')) w.foraDoDialogo += 1;
    });
  });
  await botao(page, CONTINUAR).dblclick();
  await expect(pergunta(page)).toHaveCount(0);
  await depoisDoQueChegou(page);
  expect(await page.evaluate(() => (window as unknown as { foraDoDialogo: number }).foraDoDialogo)).toBe(0);
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
});

test('uma ligação que começa a tocar tira a pergunta do caminho do Atender', async ({ page }) => {
  await naReuniao(page);
  await daBarra(page, FECHAR_A_JANELA).click();
  await expect(pergunta(page)).toBeVisible();
  await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoTocando() }));
  await expect(pergunta(page)).toHaveCount(0);
  await regiao(page, 'Ligação de Ana Souza').getByRole('button', { name: 'Atender', exact: true }).click();
  await esperarComando(page, { cmd: 'answer' });
  expect(await doTipo(page, 'closeToTray')).toEqual([]);
});

test('uma ligação tira a pergunta da atualização, que o núcleo recusaria', async ({ page }) => {
  await naReuniao(page);
  await empurrar(page, { v: 1, type: 'update', versao: '9.9.9', notas: '' });
  await botao(page, 'Atualizar agora').click();
  await expect(pergunta(page)).toBeVisible();
  await mudarEstado(page, (s) => ({ ...s, ligacao: ligacaoAtendida() }));
  await expect(pergunta(page)).toHaveCount(0);
  expect(await doTipo(page, 'updateNow')).toEqual([]);
});

test('com o sair no ar, o Continuar e o Esc não fecham a pergunta', async ({ page }) => {
  const { pagina } = await naReuniao(page, { relogio: true });
  await daBarra(page, FECHAR_A_JANELA).click();
  await botao(page, SAIR).click();
  await expect.poll(() => tipos(pagina)).toContain('sair');
  await expect(botao(page, CONTINUAR)).toHaveAttribute('aria-disabled', 'true');
  await page.keyboard.press('Escape');
  await botao(page, CONTINUAR).click({ force: true });
  await expect(pergunta(page)).toBeVisible();
  // A pessoa sai assim mesmo: a janela vai à bandeja depois do fim.
  await page.clock.runFor(2_100);
  await expect(quadro(page)).toHaveCount(0);
  await expect(pergunta(page)).toHaveCount(0);
  await esperarComando(page, { cmd: 'closeToTray' });
});

for (const tema of ['light', 'dark'] as const) {
  test(`a pergunta do fechar não tem violações sérias (${nomeDoTema(tema)})`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: tema });
    await naReuniao(page);
    await daBarra(page, FECHAR_A_JANELA).click();
    await expect(pergunta(page)).toBeVisible();
    await semViolacoesSerias(page);
    await capturar(page, 'reunioes-fechar', tema);
  });
}
