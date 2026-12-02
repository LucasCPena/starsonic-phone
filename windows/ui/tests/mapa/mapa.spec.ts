// O mapa da aba Mapa no Windows (Task 4 do plano): a Leaflet com as imagens do servidor do chat (nunca do
// OpenStreetMap), os pinos dos motoristas, o "Ver todos", o clique num nome, o crédito e a janela. O app abre
// no chat de teste com o PC marcado "Mostra o mapa"; os motoristas são celulares de teste, com os nomes dos quadros.
import { expect, test, type Locator, type Page, type Request } from '@playwright/test';
import { abrirNoChat } from '../chat/abrir';
import { cenario, OPERADORA, type Cenario } from './ajuda';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const EMPRESA = 'ACME Comércio Ltda';
const MIN = 60_000;
const MOTORISTAS = [
  { ramal: '2003', nome: 'Bruno Lima' },
  { ramal: '2007', nome: 'Gabriel Nunes' },
  { ramal: '2005', nome: 'Diego Rocha' },
  { ramal: '2008', nome: 'Helena Costa' },
  { ramal: '2004', nome: 'Carla Dias' },
  { ramal: '2009', nome: 'Igor Mendes' },
];
const IMAGEM = /\/api\/v1\/mapa\/\d+\/\d+\/\d+\.png$/;

const area = (page: Page) => page.locator('.mapa-leaflet');
const pino = (page: Page, nome: string) => page.locator('.pino').filter({ hasText: nome });
const ponto = (page: Page, nome: string) => pino(page, nome).locator('.pino-ponto');
const nome = (page: Page, texto: string) =>
  page.getByRole('listitem').filter({ hasText: texto }).getByRole('button').first();

test.afterEach(async ({ page }) => {
  await page.unrouteAll({ behavior: 'ignoreErrors' });
});

async function abrirOMapa(page: Page, c: Cenario): Promise<void> {
  await abrirNoChat(page, { chave: c.operador.chave, empresa: c.empresa, ...OPERADORA });
  await expect(page.locator('nav.nav button.tab-mapa')).toBeVisible();
  await page.keyboard.press('Control+7');
  await expect(page.getByRole('heading', { name: 'Mapa', level: 1 })).toBeVisible();
}

/** Os pedidos de imagem do mapa que a página faz (a URL fica só no teste). */
function vigiarImagens(page: Page): { pedidos: Request[]; urls(): string[] } {
  const pedidos: Request[] = [];
  page.on('request', (r) => {
    if (IMAGEM.test(new URL(r.url()).pathname)) pedidos.push(r);
  });
  return { pedidos, urls: () => pedidos.map((r) => new URL(r.url()).pathname) };
}

/** O cenário dos quadros: o Bruno agora, o Gabriel há 2 min, o Diego há 10 min (cinza) e a Helena sem sinal. */
async function comPinos(empresa: string): Promise<Cenario> {
  const c = await cenario(empresa, MOTORISTAS);
  const celular = (ramal: string) => c.motoristas.find((m) => m.pessoa.ramal === ramal)!.celular;
  await celular('2003').enviarPosicao(-23.55, -46.63, 10, 0);
  await celular('2007').enviarPosicao(-23.57, -46.66, 10, 2 * MIN);
  await celular('2005').enviarPosicao(-23.53, -46.6, 10, 10 * MIN);
  await celular('2008').semLocalizacao();
  return c;
}

/** Os rótulos dos pinos, em ordem alfabética (a ordem do DOM é a da Leaflet). */
async function nomes(page: Page): Promise<string[]> {
  return (await page.locator('.pino-nome').allTextContents()).sort();
}

async function centro(l: Locator): Promise<{ x: number; y: number }> {
  const b = (await l.boundingBox())!;
  return { x: b.x + b.width / 2, y: b.y + b.height / 2 };
}

/** O ponto do pino está no centro do mapa (com a folga de uns pixels de arredondamento). */
async function estaNoCentro(page: Page, quem: string): Promise<boolean> {
  const p = await centro(ponto(page, quem));
  const m = await centro(area(page));
  return Math.abs(p.x - m.x) <= 3 && Math.abs(p.y - m.y) <= 3;
}

/** Arrasta o mapa (a pessoa mexeu nele). */
async function arrastar(page: Page): Promise<void> {
  const m = await centro(area(page));
  await page.mouse.move(m.x + 60, m.y + 40);
  await page.mouse.down();
  await page.mouse.move(m.x - 40, m.y - 20, { steps: 8 });
  await page.mouse.up();
}

test('as imagens vêm do chat com a chave', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} imagens`);
  const fora: string[] = [];
  const consoleDaPagina: string[] = [];
  page.on('request', (r) => {
    if (/openstreetmap/i.test(r.url())) fora.push(r.url());
  });
  page.on('console', (m) => consoleDaPagina.push(m.text()));
  await page.route(/openstreetmap/i, (r) => {
    fora.push(r.request().url());
    return r.abort();
  });
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect.poll(() => vistas.pedidos.length, { timeout: 15_000 }).toBeGreaterThan(0);
  await expect(page.locator('.leaflet-tile-loaded').first()).toBeVisible();
  // O PNG chega no <img> como blob:, e cada pedido leva a chave do PC.
  await expect(page.locator('.mapa-leaflet img.leaflet-tile-loaded').first()).toHaveAttribute('src', /^blob:/);
  for (const r of vistas.pedidos) {
    const cab = await r.allHeaders();
    expect(cab.authorization).toBe(`Bearer ${c.operador.chave}`);
  }
  expect(fora).toEqual([]);
  // A posição não vai ao console.
  expect(consoleDaPagina.filter((t) => /-?23\.5|46\.6/.test(t))).toEqual([]);
});

test('os pinos', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} pinos`);
  await abrirOMapa(page, c);
  // Janela normal: um pino por motorista no mapa, com o primeiro nome; a Helena (sem localização) e a Carla não têm.
  await expect(page.locator('.pino')).toHaveCount(3);
  await expect.poll(() => nomes(page)).toEqual(['Bruno', 'Diego', 'Gabriel']);
  await expect(page.locator('.pino-cinza')).toHaveCount(1);
  await expect(pino(page, 'Diego')).toHaveClass(/pino-cinza/);
  const azul = await ponto(page, 'Bruno').evaluate((e) => getComputedStyle(e).backgroundColor);
  const cinza = await ponto(page, 'Diego').evaluate((e) => getComputedStyle(e).backgroundColor);
  expect(azul).toBe('rgb(0, 194, 203)');
  expect(cinza).toBe('rgb(154, 163, 181)');
  expect((await ponto(page, 'Bruno').boundingBox())!.width).toBe(18);
  // Janela grande: o nome inteiro, e o cinza com a idade.
  await page.setViewportSize({ width: 1100, height: 720 });
  await expect(page.locator('.pino')).toHaveCount(3);
  const semIdade = async () => (await nomes(page)).map((t) => t.replace(/ · há (10|11) min$/, ' · há 10 min'));
  await expect.poll(semIdade).toEqual([
    'Bruno Lima',
    'Diego Rocha · há 10 min',
    'Gabriel Nunes',
  ]);
  expect((await ponto(page, 'Bruno Lima').boundingBox())!.width).toBe(20);
});

test('a posição nova move o pino', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} mexe`);
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  const antes = await centro(ponto(page, 'Gabriel'));
  const gabriel = c.motoristas.find((m) => m.pessoa.ramal === '2007')!.celular;
  expect((await gabriel.enviarPosicao(-23.5, -46.55, 10, 0)).status).toBe(204);
  await expect
    .poll(async () => {
      const agora = await centro(ponto(page, 'Gabriel'));
      return Math.abs(agora.x - antes.x) + Math.abs(agora.y - antes.y);
    })
    .toBeGreaterThan(20);
  // Sem recarregar a página, e os outros pinos ficam onde estavam: o mapa não se refez.
  await expect(page.locator('.pino')).toHaveCount(3);
});

test('Ver todos', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} todos`);
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  const dentroDoMapa = async () => {
    const m = (await area(page).boundingBox())!;
    for (const quem of ['Bruno', 'Gabriel', 'Diego']) {
      const p = await centro(ponto(page, quem));
      if (p.x < m.x || p.x > m.x + m.width || p.y < m.y || p.y > m.y + m.height) return false;
    }
    return true;
  };
  expect(await dentroDoMapa()).toBe(true);
  // A pessoa vai para perto de um pino: os outros saem do mapa; o "Ver todos" os traz de volta.
  await nome(page, 'Bruno Lima').click();
  await expect.poll(() => estaNoCentro(page, 'Bruno')).toBe(true);
  expect(await dentroDoMapa()).toBe(false);
  await page.getByRole('button', { name: 'Ver todos' }).click();
  await expect.poll(dentroDoMapa).toBe(true);
});

test('Ver todos sem pinos deixa o mapa como está', async ({ page }) => {
  const c = await cenario(`${EMPRESA} vazio`, MOTORISTAS.slice(0, 2));
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect.poll(() => vistas.pedidos.length, { timeout: 15_000 }).toBeGreaterThan(0);
  await expect(page.locator('.pino')).toHaveCount(0);
  const zoom = (u: string) => u.split('/')[4];
  expect(new Set(vistas.urls().map(zoom))).toEqual(new Set(['4'])); // o centro do Brasil, no zoom 4
  await page.getByRole('button', { name: 'Ver todos' }).click();
  await page.waitForTimeout(500);
  expect(new Set(vistas.urls().map(zoom))).toEqual(new Set(['4']));
});

test('o clique num nome abre o pino no zoom 16, e o segundo clique centraliza de novo', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} nome`);
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  await nome(page, 'Gabriel Nunes').click();
  await expect.poll(() => estaNoCentro(page, 'Gabriel')).toBe(true);
  await expect.poll(() => vistas.urls().some((u) => u.split('/')[4] === '16')).toBe(true);
  // A pessoa mexe no mapa: o pino sai do centro. O mesmo nome de novo traz o pino de volta.
  await arrastar(page);
  await expect.poll(() => estaNoCentro(page, 'Gabriel')).toBe(false);
  await nome(page, 'Gabriel Nunes').click();
  await expect.poll(() => estaNoCentro(page, 'Gabriel')).toBe(true);
});

test('o crédito', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} credito`);
  const credito: string = (await c.operador.api.pedir('GET', '/api/v1/localizacao')).json.creditoMapa;
  expect(credito).not.toBe('');
  await abrirOMapa(page, c);
  const canto = page.locator('.leaflet-control-attribution');
  await expect(canto).toBeVisible();
  await expect(canto).toHaveText(credito);
  await expect(page.locator('.mapa-leaflet')).not.toContainText('Leaflet');
  // No canto de baixo, à direita do mapa.
  const m = (await area(page).boundingBox())!;
  const b = (await canto.boundingBox())!;
  expect(b.x + b.width).toBeGreaterThan(m.x + m.width - 20);
  expect(b.y + b.height).toBeGreaterThan(m.y + m.height - 20);
});

test('a janela muda de tamanho', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} tamanho`);
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  const ocupa = async () => {
    const moldura = await page.locator('.mapa-area').boundingBox();
    const mapa = await area(page).boundingBox();
    if (!moldura || !mapa) return false; // a janela trocou de forma e o mapa ainda se refaz
    if (Math.abs(mapa.width - moldura.width) > 1 || Math.abs(mapa.height - moldura.height) > 1) return false;
    // As imagens cobrem o mapa todo, sem faixa vazia.
    const caixas = await page.locator('.mapa-leaflet img.leaflet-tile-loaded').evaluateAll((l) =>
      l.map((e) => e.getBoundingClientRect()).map((r) => [r.left, r.top, r.right, r.bottom]),
    );
    if (caixas.length === 0) return false;
    return (
      Math.min(...caixas.map((r) => r[0]!)) <= mapa.x + 1 &&
      Math.min(...caixas.map((r) => r[1]!)) <= mapa.y + 1 &&
      Math.max(...caixas.map((r) => r[2]!)) >= mapa.x + mapa.width - 1 &&
      Math.max(...caixas.map((r) => r[3]!)) >= mapa.y + mapa.height - 1
    );
  };
  // A vista, sem depender do tamanho: onde o Bruno está em relação ao centro do mapa (o centro) e a distância entre o
  // Bruno e o Gabriel (o zoom).
  const vista = async () => {
    const m = await centro(area(page));
    const b = await centro(ponto(page, 'Bruno'));
    const g = await centro(ponto(page, 'Gabriel'));
    return [b.x - m.x, b.y - m.y, g.x - b.x, g.y - b.y].map(Math.round);
  };
  const igual = (a: number[], b: number[]) => a.every((v, i) => Math.abs(v - b[i]!) <= 2);
  await expect.poll(ocupa).toBe(true);
  // A pessoa mexe no mapa: arrasta e aproxima.
  await arrastar(page);
  await page.getByRole('button', { name: 'Aproximar' }).click();
  let ultima: number[] = [];
  await expect
    .poll(async () => {
      const v = await vista();
      const parou = igual(v, ultima);
      ultima = v;
      return parou;
    })
    .toBe(true);
  const combinada = [...ultima];
  for (const largura of [1100, 400, 1100]) {
    await page.setViewportSize({ width: largura, height: 720 });
    await expect.poll(ocupa).toBe(true);
    await expect.poll(async () => igual(await vista(), combinada), { message: `a vista em ${largura}` }).toBe(true);
  }
  expect((await area(page).boundingBox())!.width).toBeGreaterThan(600);
  await page.setViewportSize({ width: 400, height: 720 });
  await expect.poll(ocupa).toBe(true);
  await expect.poll(async () => igual(await vista(), combinada)).toBe(true);
  expect((await area(page).boundingBox())!.width).toBeLessThan(400);
});

const RETENTATIVA_MS = 40_000;
const BOA = (r: import('@playwright/test').Route) => r.fallback();

/** Quantas vezes cada endereço foi pedido. */
function contar(urls: string[]): Map<string, number> {
  const m = new Map<string, number>();
  for (const u of urls) m.set(u, (m.get(u) ?? 0) + 1);
  return m;
}

test('a imagem que falha', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} falha`);
  await page.clock.install();
  await page.route(IMAGEM, (r) => r.fulfill({ status: 503, contentType: 'application/json', body: '{"erro":"mapa"}' }));
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  // Os quadrados cinzas: todas as imagens do mapa falharam, e nenhuma ficou como imagem de verdade.
  await expect.poll(() => page.locator('.mapa-quadrado-cinza').count()).toBeGreaterThan(0);
  await expect(page.locator('.mapa-leaflet img.leaflet-tile:not(.mapa-quadrado-cinza)')).toHaveCount(0);
  const cinza = await page.locator('.mapa-quadrado-cinza').first().evaluate((e) => getComputedStyle(e).backgroundColor);
  expect(cinza).toBe('rgb(217, 221, 230)');
  // Cada endereço é pedido uma vez, e nenhum de novo antes dos ~40 s.
  await page.waitForTimeout(800);
  const primeiros = [...new Set(vistas.urls())];
  expect(primeiros.length).toBeGreaterThan(0);
  expect(vistas.urls().length).toBe(primeiros.length);
  // Só as imagens que ainda estão no mapa ganham a nova tentativa (as que saíram dele durante a abertura, não).
  const cinzas = await page.locator('.mapa-quadrado-cinza').count();
  await page.clock.fastForward(RETENTATIVA_MS - 5_000);
  await page.waitForTimeout(800);
  expect(vistas.urls().length).toBe(primeiros.length);
  // As imagens voltam a ser boas; passados os ~40 s, cada quadrado cinza é pedido mais uma vez e mostra a imagem.
  await page.unroute(IMAGEM);
  await page.route(IMAGEM, BOA);
  await page.clock.fastForward(6_000);
  await expect(page.locator('.mapa-quadrado-cinza')).toHaveCount(0);
  await expect(page.locator('.mapa-leaflet img.leaflet-tile')).not.toHaveCount(0);
  expect(vistas.urls().length).toBe(primeiros.length + cinzas);
  expect(contar(vistas.urls()).size).toBe(primeiros.length);
  // Nenhum endereço é pedido uma terceira vez.
  await page.clock.fastForward(5 * RETENTATIVA_MS);
  await page.waitForTimeout(800);
  expect(Math.max(...contar(vistas.urls()).values())).toBe(2);
});

test('a imagem que falha duas vezes fica cinza até a vista mudar', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} falha duas`);
  await page.clock.install();
  await page.route(IMAGEM, (r) => r.fulfill({ status: 503, contentType: 'application/json', body: '{"erro":"mapa"}' }));
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect.poll(() => page.locator('.mapa-quadrado-cinza').count()).toBeGreaterThan(0);
  await page.waitForTimeout(800);
  const primeiros = vistas.urls().length;
  const cinzas = await page.locator('.mapa-quadrado-cinza').count();
  await page.clock.fastForward(RETENTATIVA_MS + 1_000);
  await expect.poll(() => vistas.urls().length).toBe(primeiros + cinzas);
  await page.clock.fastForward(10 * RETENTATIVA_MS);
  await page.waitForTimeout(800);
  expect(vistas.urls().length).toBe(primeiros + cinzas);
  expect(Math.max(...contar(vistas.urls()).values())).toBe(2);
  await expect.poll(() => page.locator('.mapa-quadrado-cinza').count()).toBeGreaterThan(0);
  // A vista nova pede só imagens novas, e a lista responde.
  await nome(page, 'Bruno Lima').click();
  await expect.poll(() => estaNoCentro(page, 'Bruno')).toBe(true);
});

test('a imagem que saiu do mapa antes dos 40 s não é pedida de novo', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} falha saiu`);
  await page.clock.install();
  await page.route(IMAGEM, (r) => r.fulfill({ status: 503, contentType: 'application/json', body: '{"erro":"mapa"}' }));
  const vistas = vigiarImagens(page);
  await abrirOMapa(page, c);
  await expect.poll(() => page.locator('.mapa-quadrado-cinza').count()).toBeGreaterThan(0);
  await page.waitForTimeout(800);
  const antigas = new Set(vistas.urls());
  // O zoom 16 no Bruno: as imagens do zoom de antes saem do mapa.
  await nome(page, 'Bruno Lima').click();
  await expect.poll(() => estaNoCentro(page, 'Bruno')).toBe(true);
  await page.clock.fastForward(2_000);
  await page.waitForTimeout(800);
  const novas = new Set(vistas.urls().filter((u) => !antigas.has(u)));
  expect(novas.size).toBeGreaterThan(0);
  const antes = vistas.urls().length;
  await page.unroute(IMAGEM);
  await page.route(IMAGEM, BOA);
  await page.clock.fastForward(RETENTATIVA_MS);
  await expect.poll(() => vistas.urls().length).toBeGreaterThan(antes);
  await page.waitForTimeout(800);
  const depois = vistas.urls().slice(antes);
  for (const u of depois) expect(antigas.has(u), u).toBe(false);
  expect(new Set(depois)).toEqual(novas);
});

test('o foco num motorista que saiu do mapa não muda a vista nem pinta a linha', async ({ page }) => {
  const c = await comPinos(`${EMPRESA} saiu`);
  await page.setViewportSize({ width: 1100, height: 720 });
  await abrirOMapa(page, c);
  await expect(page.locator('.pino')).toHaveCount(3);
  await nome(page, 'Gabriel Nunes').click();
  await expect(page.locator('.mapa-linha-sel')).toContainText('Gabriel Nunes');
  const gabriel = c.motoristas.find((m) => m.pessoa.ramal === '2007')!.pessoa.id;
  expect((await c.operador.api.pedir('POST', `/api/v1/localizacao/motoristas/${gabriel}/pausa`)).status).toBe(204);
  await expect(page.locator('.pino')).toHaveCount(2);
  await expect(page.locator('.mapa-linha-sel')).toHaveCount(0);
});
