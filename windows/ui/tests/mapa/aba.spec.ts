// A aba Mapa no Windows (Task 3 do plano da aba Mapa): a sétima aba (Ctrl+7), a lista dos motoristas na janela normal e
// na grande, o Ligar, o Pausar e o Retomar e o fora do expediente. O app abre no chat de teste (tests/chat/servidor.ts)
// com o PC marcado "Mostra o mapa"; os motoristas são celulares de teste. Os nomes são os inventados dos quadros.
import { expect, test, type Page } from '@playwright/test';
import { abrirNoChat } from '../chat/abrir';
import { guardarExpediente, liberarReunioes } from '../chat/servidor';
import { esperarComando } from '../helpers';
import { hora } from '../../src/mapa/estado';
import { PAUSAR_FALHOU, RETOMAR_FALHOU } from '../../src/mapa/textos';
import { cenario, OPERADORA, type Cenario } from './ajuda';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const EMPRESA = 'ACME Comércio Ltda';
const MOTORISTAS = [
  { ramal: '2003', nome: 'Bruno Lima' },
  { ramal: '2007', nome: 'Gabriel Nunes' },
  { ramal: '2005', nome: 'Diego Rocha' },
  { ramal: '2008', nome: 'Helena Costa' },
  { ramal: '2004', nome: 'Carla Dias' },
  { ramal: '2009', nome: 'Igor Mendes' },
];
const MIN = 60_000;
const PAUSA = /\/localizacao\/motoristas\/\d+\/pausa$/;

const abas = (page: Page) => page.locator('nav.nav button.tab');
const titulo = (page: Page) => page.getByRole('heading', { name: 'Mapa', level: 1 });
const linha = (page: Page, nome: string) => page.getByRole('listitem').filter({ hasText: nome });

test.afterEach(async ({ page }) => {
  await page.unrouteAll({ behavior: 'ignoreErrors' });
});

async function abrir(page: Page, c: Cenario): Promise<void> {
  await abrirNoChat(page, { chave: c.operador.chave, empresa: c.empresa, ...OPERADORA });
}

/** Espera a aba aparecer (depois da primeira leitura) e a abre pelo Ctrl+7. */
async function abrirOMapa(page: Page): Promise<void> {
  await expect(page.locator('nav.nav button.tab-mapa')).toBeVisible();
  await page.keyboard.press('Control+7');
  await expect(titulo(page)).toBeVisible();
}

/** O cenário dos quadros: seis motoristas (a ordem do servidor é por nome) e a Carla pausada pela Ana Souza. */
async function motoristasDoQuadro(nome: string): Promise<{ c: Cenario; pausadaEm: number }> {
  const c = await cenario(nome, MOTORISTAS);
  const celular = (ramal: string) => c.motoristas.find((m) => m.pessoa.ramal === ramal)!;
  await celular('2003').celular.enviarPosicao(-23.55, -46.63, 10, 0);
  await celular('2007').celular.enviarPosicao(-23.56, -46.64, 10, 2 * MIN + 5_000);
  await celular('2005').celular.enviarPosicao(-23.57, -46.65, 10, 10 * MIN);
  await celular('2008').celular.semLocalizacao();
  const carla = celular('2004').pessoa.id;
  expect((await c.operador.api.pedir('POST', `/api/v1/localizacao/motoristas/${carla}/pausa`)).status).toBe(204);
  const lista = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json;
  return { c, pausadaEm: lista.motoristas.find((m: any) => m.pessoa.id === carla).pausa.em };
}

/** Um expediente que só tem o dia de amanhã (no fuso do servidor): agora é fora dele, e a volta é "amanhã às 8:00". */
async function soAmanha(c: Cenario): Promise<void> {
  const dia = new Date(Date.now() + 24 * 60 * MIN).toLocaleDateString('en-US', {
    timeZone: 'America/Sao_Paulo',
    weekday: 'short',
  });
  const indice = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(dia);
  const dias = Array.from({ length: 7 }, (_, i) => (i === indice ? { inicio: '08:00', fim: '18:00' } : null));
  await guardarExpediente(c.empresaId, { fuso: 'America/Sao_Paulo', dias });
}

test('a sétima aba', async ({ page }) => {
  const c = await cenario(`${EMPRESA} sete`, MOTORISTAS.slice(0, 1));
  await liberarReunioes(c.empresaId);
  await abrir(page, c);
  await expect(abas(page)).toHaveText(['Teclado', 'Atalhos', 'Recentes', 'Contatos', 'Chat', 'Reuniões', 'Mapa']);
  const mapa = page.locator('nav.nav button.tab-mapa');
  await expect(mapa).toHaveAttribute('aria-keyshortcuts', 'Control+7');
  await expect(mapa).not.toHaveAttribute('aria-current', 'page');
  await page.keyboard.press('Control+7');
  await expect(mapa).toHaveAttribute('aria-current', 'page');
  await expect(titulo(page)).toBeVisible();

  // O PC sem a marca: nenhuma aba Mapa, e o Ctrl+7 não faz nada.
  const sem = await cenario(`${EMPRESA} sem marca`, MOTORISTAS.slice(0, 1), { mapa: false });
  const resposta = page.waitForResponse((r) => new URL(r.url()).pathname === '/api/v1/localizacao');
  await abrir(page, sem);
  expect((await resposta).status()).toBe(200);
  await expect(abas(page)).toHaveText(['Teclado', 'Atalhos', 'Recentes', 'Contatos', 'Chat']);
  await page.keyboard.press('Control+7');
  await expect(titulo(page)).toHaveCount(0);
  await expect(page.locator('nav.nav button.tab-on')).toHaveText('Chat');
});

test('a aba some e a vista volta ao Teclado', async ({ page }) => {
  const c = await cenario(`${EMPRESA} some`, MOTORISTAS.slice(0, 1));
  await abrir(page, c);
  await page.locator('nav.nav button.tab-mapa').click();
  await expect(titulo(page)).toBeVisible();
  const { marcarMapa } = await import('../chat/servidor');
  await marcarMapa(c.empresaId, c.operador.computadorId, false);
  await expect(page.locator('nav.nav button.tab-mapa')).toHaveCount(0);
  await expect(titulo(page)).toHaveCount(0);
  await expect(page.locator('nav.nav button.tab-on')).toHaveText('Teclado');
  // Com a marca de volta, a aba volta, mas a pessoa fica no Teclado.
  await marcarMapa(c.empresaId, c.operador.computadorId, true);
  await expect(page.locator('nav.nav button.tab-mapa')).toBeVisible();
  await expect(page.locator('nav.nav button.tab-on')).toHaveText('Teclado');
});

test('a lista da janela normal', async ({ page }) => {
  const { c, pausadaEm } = await motoristasDoQuadro(`${EMPRESA} normal`);
  await abrir(page, c);
  await abrirOMapa(page);
  await expect(titulo(page)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Ver todos', exact: true })).toBeVisible();
  // A ordem é a do servidor (por nome).
  await expect(page.getByRole('listitem').filter({ hasText: ' · 20' })).toHaveCount(6);
  const nomes = await page.getByRole('listitem').filter({ hasText: ' · 20' }).locator('.mapa-nome-texto').allTextContents();
  expect(nomes).toEqual([
    'Bruno Lima · 2003',
    'Carla Dias · 2004',
    'Diego Rocha · 2005',
    'Gabriel Nunes · 2007',
    'Helena Costa · 2008',
    'Igor Mendes · 2009',
  ]);
  const subs: Array<[string, string | RegExp]> = [
    ['Bruno Lima', 'agora'],
    ['Gabriel Nunes', 'há 2 min'],
    ['Diego Rocha', /^sem posição há 1\d min$/],
    ['Helena Costa', 'localização desligada no celular'],
    ['Carla Dias', `pausada por ${OPERADORA.nome} às ${hora(pausadaEm, 'America/Sao_Paulo')}`],
    ['Igor Mendes', 'ainda sem posição hoje'],
  ];
  for (const [nome, sub] of subs) await expect(linha(page, nome).locator('.mapa-sub'), nome).toHaveText(sub);
  // Os botões redondos; a pausada tem o Retomar no lugar do Pausar.
  for (const [nome] of subs) await expect(page.getByRole('button', { name: `Ligar para ${nome}` })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Pausar Carla Dias' })).toHaveCount(0);
  await expect(linha(page, 'Carla Dias').getByRole('button', { name: 'Retomar Carla Dias' })).toHaveText('Retomar');
  await expect(linha(page, 'Bruno Lima').getByRole('button', { name: 'Pausar Bruno Lima' })).toHaveText('');
  // O cinza (dez minutos sem posição) e nada de "no expediente até" na janela normal.
  await expect(linha(page, 'Diego Rocha').locator('.mapa-nome-texto')).toHaveClass(/mapa-cinza/);
  await expect(linha(page, 'Bruno Lima').locator('.mapa-nome-texto')).not.toHaveClass(/mapa-cinza/);
  await expect(page.getByText(/^no expediente até as/)).toHaveCount(0);
  // A linha clicada não ganha o fundo ciano: ele é só da janela grande.
  await linha(page, 'Bruno Lima').getByRole('button', { name: /^Bruno Lima · 2003/ }).click();
  await expect(linha(page, 'Bruno Lima')).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
});

test('a posição que chega com a aba aberta mostra a idade certa', async ({ page }) => {
  // O relógio da lista anda de 15 em 15 s: a posição que chega entre duas voltas não pode parecer mais nova do que é.
  const c = await cenario(`${EMPRESA} idade`, MOTORISTAS.slice(0, 1));
  await abrir(page, c);
  await abrirOMapa(page);
  await expect(linha(page, 'Bruno Lima').locator('.mapa-sub')).toHaveText('ainda sem posição hoje');
  await page.waitForTimeout(1500);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63, 10, 2 * MIN);
  await expect(linha(page, 'Bruno Lima').locator('.mapa-sub')).toHaveText('há 2 min');
});

test('a lista da janela grande', async ({ page }) => {
  const { c } = await motoristasDoQuadro(`${EMPRESA} grande`);
  await page.setViewportSize({ width: 1280, height: 800 });
  await abrir(page, c);
  await abrirOMapa(page);
  const lista = page.getByRole('complementary', { name: 'Motoristas' });
  await expect(lista).toBeVisible();
  const caixa = (await lista.boundingBox())!;
  expect(caixa.x).toBe(0);
  expect(caixa.width).toBe(380);
  const mapa = page.getByRole('region', { name: 'O mapa' });
  expect((await mapa.boundingBox())!.x).toBe(380);
  // O título e a linha do expediente ficam juntos, na lista.
  await expect(lista.getByRole('heading', { name: 'Mapa', level: 1 })).toBeVisible();
  await expect(lista.getByText(/^no expediente até as \d{1,2}:\d{2}$/)).toBeVisible();
  // Os botões escritos; a pausada tem o Retomar. O Ver todos fica no canto do mapa.
  const bruno = linha(page, 'Bruno Lima');
  await expect(bruno.getByRole('button', { name: 'Ligar para Bruno Lima' })).toHaveText('Ligar');
  await expect(bruno.getByRole('button', { name: 'Pausar Bruno Lima' })).toHaveText('Pausar');
  await expect(linha(page, 'Carla Dias').getByRole('button', { name: 'Retomar Carla Dias' })).toHaveText('Retomar');
  await expect(mapa.getByRole('button', { name: 'Ver todos', exact: true })).toBeVisible();
  // A linha do foco ganha o fundo ciano claro; o Ver todos o tira.
  await expect(bruno).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
  await bruno.getByRole('button', { name: /^Bruno Lima · 2003/ }).click();
  await expect(bruno).toHaveCSS('background-color', 'rgba(0, 194, 203, 0.09)');
  await expect(linha(page, 'Gabriel Nunes')).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
  await mapa.getByRole('button', { name: 'Ver todos', exact: true }).click();
  await expect(bruno).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
  // Quem não está no mapa (a pausada, a sem posição) não é um botão de foco.
  await expect(linha(page, 'Carla Dias').getByRole('button', { name: /^Carla Dias · 2004/ })).toHaveCount(0);
  await expect(linha(page, 'Igor Mendes').getByRole('button', { name: /^Igor Mendes · 2009/ })).toHaveCount(0);
});

test('a lista não perde espaço na janela padrão nem na mínima', async ({ page }) => {
  const { c } = await motoristasDoQuadro(`${EMPRESA} espaco`);
  await abrir(page, c);
  await abrirOMapa(page);
  // Padrão (400×720): a lista mostra pelo menos duas linhas inteiras, e o mapa cede de 262 px até 160 px.
  const caixa = page.locator('.mapa-lista-caixa');
  const linhas = page.locator('.mapa-linha');
  const c1 = (await caixa.boundingBox())!;
  const segunda = (await linhas.nth(1).boundingBox())!;
  expect(segunda.y + segunda.height).toBeLessThanOrEqual(c1.y + c1.height + 0.5);
  const mapa = (await page.locator('.mapa-area').boundingBox())!;
  expect(mapa.height).toBeGreaterThanOrEqual(160);
  expect(mapa.height).toBeLessThanOrEqual(262);
  // Mínima (300×440): a aba rola por inteiro, e o Pausar do primeiro motorista é alcançável.
  await page.setViewportSize({ width: 300, height: 440 });
  const pausar = page.getByRole('button', { name: 'Pausar Bruno Lima' });
  await pausar.scrollIntoViewIfNeeded();
  const b = (await pausar.boundingBox())!;
  expect(b.y).toBeGreaterThanOrEqual(0);
  expect(b.y + b.height).toBeLessThanOrEqual(440);
  expect(b.height).toBeGreaterThan(0);
  await pausar.click();
  await expect(page.getByRole('button', { name: 'Retomar Bruno Lima' })).toBeVisible();
  // A grande continua com a lista à esquerda, de 380 px, e o mapa do tamanho do painel.
  await page.setViewportSize({ width: 1280, height: 800 });
  const lista = (await page.getByRole('complementary', { name: 'Motoristas' }).boundingBox())!;
  expect(lista.x).toBe(0);
  expect(lista.width).toBe(380);
  const grande = (await page.getByRole('region', { name: 'O mapa' }).boundingBox())!;
  expect(grande.x).toBe(380);
  expect(Math.abs(grande.height - lista.height)).toBeLessThanOrEqual(1);
});

test('o Ligar disca o ramal', async ({ page }) => {
  const { c } = await motoristasDoQuadro(`${EMPRESA} ligar`);
  await abrir(page, c);
  await abrirOMapa(page);
  await page.getByRole('button', { name: 'Ligar para Gabriel Nunes' }).click();
  await esperarComando(page, { cmd: 'dial', numero: '2007', contato: true });
});

test('o Pausar e o Retomar', async ({ page }) => {
  const { c } = await motoristasDoQuadro(`${EMPRESA} pausa`);
  await abrir(page, c);
  await abrirOMapa(page);
  const bruno = linha(page, 'Bruno Lima');

  // O botão fica desligado enquanto o pedido vai; depois, a linha diz quem pausou e o botão vira Retomar.
  let soltar!: () => void;
  const solto = new Promise<void>((r) => (soltar = r));
  await page.route(PAUSA, async (rota) => {
    await solto;
    await rota.continue();
  });
  await bruno.getByRole('button', { name: 'Pausar Bruno Lima' }).click();
  await expect(bruno.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeDisabled();
  await expect(linha(page, 'Gabriel Nunes').getByRole('button', { name: 'Pausar Gabriel Nunes' })).toBeEnabled();
  soltar();
  await expect(bruno.getByRole('button', { name: 'Retomar Bruno Lima' })).toBeEnabled();
  await expect(bruno.locator('.mapa-sub')).toHaveText(/^pausada por Ana Souza às \d{1,2}:\d{2}$/);
  await page.unroute(PAUSA);

  await bruno.getByRole('button', { name: 'Retomar Bruno Lima' }).click();
  await expect(bruno.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeEnabled();
  await expect(bruno.locator('.mapa-sub')).not.toHaveText(/pausada/);
});

test('o Pausar e o Retomar que falham mostram o toast', async ({ page }) => {
  const { c } = await motoristasDoQuadro(`${EMPRESA} falha`);
  await abrir(page, c);
  await abrirOMapa(page);
  await page.route(PAUSA, (rota) => rota.fulfill({ status: 500, json: { erro: 'servidor' } }));

  const bruno = linha(page, 'Bruno Lima');
  await bruno.getByRole('button', { name: 'Pausar Bruno Lima' }).click();
  await expect(page.getByRole('status').filter({ hasText: PAUSAR_FALHOU })).toBeVisible();
  expect(PAUSAR_FALHOU).toBe('Não deu para pausar. Tente de novo.');
  await expect(bruno.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeEnabled();

  const carla = linha(page, 'Carla Dias');
  await carla.getByRole('button', { name: 'Retomar Carla Dias' }).click();
  await expect(page.getByRole('status').filter({ hasText: RETOMAR_FALHOU })).toBeVisible();
  expect(RETOMAR_FALHOU).toBe('Não deu para retomar. Tente de novo.');
  await expect(carla.getByRole('button', { name: 'Retomar Carla Dias' })).toBeEnabled();
});

test('fora do expediente', async ({ page }) => {
  const { c, pausadaEm } = await motoristasDoQuadro(`${EMPRESA} fora`);
  await soAmanha(c);
  await abrir(page, c);
  await abrirOMapa(page);
  await expect(titulo(page)).toBeVisible();
  await expect(page.getByText('Fora do expediente', { exact: true })).toBeVisible();
  await expect(page.getByText('A localização volta amanhã às 8:00.', { exact: true })).toBeVisible();
  await expect(
    page.getByText('Fora do expediente, ninguém aparece no mapa. Dá para pausar quem vai folgar amanhã.', { exact: true }),
  ).toBeVisible();
  await expect(page.getByRole('button', { name: 'Ver todos', exact: true })).toHaveCount(0);
  // Sem o Ligar e sem estado, a não ser o da pausa; só botões de texto.
  await expect(page.getByRole('button', { name: /^Ligar/ })).toHaveCount(0);
  await expect(page.locator('.mapa-sub')).toHaveCount(1);
  const carla = linha(page, 'Carla Dias');
  await expect(carla.locator('.mapa-sub')).toHaveText(
    `pausada por ${OPERADORA.nome} às ${hora(pausadaEm, 'America/Sao_Paulo')}`,
  );
  await expect(carla.getByRole('button', { name: 'Retomar Carla Dias' })).toHaveText('Retomar');
  await expect(linha(page, 'Bruno Lima').getByRole('button', { name: 'Pausar Bruno Lima' })).toHaveText('Pausar');
  await expect(carla.getByRole('button', { name: /^Carla Dias · 2004/ })).toHaveCount(0);

  // Na janela grande: o cartão por cima da área do mapa, e a nota em cima da lista.
  await page.setViewportSize({ width: 1280, height: 800 });
  const lista = page.getByRole('complementary', { name: 'Motoristas' });
  const mapa = page.getByRole('region', { name: 'O mapa' });
  await expect(mapa.getByText('Fora do expediente', { exact: true })).toBeVisible();
  await expect(mapa.getByText('A localização volta amanhã às 8:00.', { exact: true })).toBeVisible();
  await expect(lista.getByText(/^Fora do expediente, ninguém aparece no mapa/)).toBeVisible();
  await expect(lista.getByText(/^no expediente até/)).toHaveCount(0);
  await expect(lista.getByRole('button', { name: /^Ligar/ })).toHaveCount(0);
});
