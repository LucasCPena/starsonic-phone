// A aba Mapa de ponta a ponta (Task 5 do plano da aba Mapa no Windows 0.6.0): o app no navegador de teste, o servidor do
// chat de teste (tests/chat/servidor.ts), a página de administração de teste e celulares de teste que mandam posição.
// Os nomes são os inventados dos quadros; as coordenadas são genéricas. A posição nunca vai ao console nem ao localStorage.
import { expect, test, type Page } from '@playwright/test';
import { abrirNoChat, esperarOsEventos } from '../chat/abrir';
import { ApiDeTeste, guardarExpediente, ligarComputador, marcarMapa, idDoComputador } from '../chat/servidor';
import { cenario, OPERADORA, type Cenario } from './ajuda';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const EMPRESA = 'ACME Comércio Ltda';
const MIN = 60_000;
const BRUNO = { ramal: '2003', nome: 'Bruno Lima' };
const GABRIEL = { ramal: '2007', nome: 'Gabriel Nunes' };
const IGOR = { ramal: '2009', nome: 'Igor Mendes' };
const PAUSA = (id: number) => `/api/v1/localizacao/motoristas/${id}/pausa`;
/** Uma coordenada do teste, em qualquer escrita (o console e o localStorage não podem ter nenhuma). */
const COORDENADA = /-?2[23]\.\d{2}|-?4[3-6]\.\d{2}/;

const titulo = (page: Page) => page.getByRole('heading', { name: 'Mapa', level: 1 });
const linha = (page: Page, nome: string) => page.getByRole('listitem').filter({ hasText: nome });
const sub = (page: Page, nome: string) => linha(page, nome).locator('.mapa-sub');
const pinos = async (page: Page) => (await page.locator('.pino-nome').allTextContents()).sort();

/** O console da página, para o teste conferir no fim que nenhuma posição passou por ele. */
function vigiarOConsole(page: Page): string[] {
  const textos: string[] = [];
  page.on('console', (m) => textos.push(m.text()));
  page.on('pageerror', (e) => textos.push(e.message));
  return textos;
}

async function semPosicaoGuardada(page: Page, consoleDaPagina: string[]): Promise<void> {
  expect(consoleDaPagina.filter((t) => COORDENADA.test(t))).toEqual([]);
  const guardado = await page.evaluate(() => {
    const tudo: string[] = [];
    for (const s of [localStorage, sessionStorage]) {
      for (let i = 0; i < s.length; i++) tudo.push(`${s.key(i)}=${s.getItem(s.key(i)!)}`);
    }
    return tudo;
  });
  expect(guardado.filter((t) => COORDENADA.test(t))).toEqual([]);
}

async function abrirOMapa(page: Page, c: Cenario, chave = c.operador.chave): Promise<void> {
  await abrirNoChat(page, { chave, empresa: c.empresa, ...OPERADORA });
  await expect(page.locator('nav.nav button.tab-mapa')).toBeVisible();
  await page.keyboard.press('Control+7');
  await expect(titulo(page)).toBeVisible();
  await esperarOsEventos(page);
}

/** Outro PC da mesma empresa, também marcado "Mostra o mapa", com a mesma pessoa da conta em uso. */
async function outroPc(c: Cenario): Promise<{ chave: string; api: ApiDeTeste }> {
  const nome = `PC-${OPERADORA.ramal}-B`;
  const { chave } = await ligarComputador(c.codigo, nome);
  const api = new ApiDeTeste(chave);
  await api.entrar(OPERADORA.ramal, OPERADORA.nome);
  await marcarMapa(c.empresaId, await idDoComputador(c.empresaId, nome));
  return { chave, api };
}

const eventosNoAr = (page: Page) =>
  page.evaluate(() => (window as unknown as { __eventosNoAr?: number }).__eventosNoAr ?? 0);

test('o dia do gerente', async ({ page }) => {
  const c = await cenario(`${EMPRESA} gerente`, [BRUNO, GABRIEL]);
  const [bruno, gabriel] = c.motoristas;
  const consoleDaPagina = vigiarOConsole(page);
  await abrirOMapa(page, c);
  // Ninguém mandou ainda.
  await expect(page.locator('.pino')).toHaveCount(0);
  await expect(sub(page, 'Bruno Lima')).toHaveText('ainda sem posição hoje');

  // Os dois celulares mandam: os dois pinos, e a lista diz "agora" e "há 2 min" (a posição chega com a idade).
  expect((await bruno.celular.enviarPosicao(-23.55, -46.63, 10, 0)).status).toBe(204);
  expect((await gabriel.celular.enviarPosicao(-23.57, -46.66, 10, 2 * MIN)).status).toBe(204);
  await expect.poll(() => pinos(page)).toEqual(['Bruno', 'Gabriel']);
  await expect(sub(page, 'Bruno Lima')).toHaveText('agora');
  await expect(sub(page, 'Gabriel Nunes')).toHaveText('há 2 min');

  // O Gabriel desliga a localização no celular: o pino sai e a linha diz por quê.
  expect((await gabriel.celular.semLocalizacao()).status).toBe(204);
  await expect(sub(page, 'Gabriel Nunes')).toHaveText('localização desligada no celular');
  await expect.poll(() => pinos(page)).toEqual(['Bruno']);
  await expect(sub(page, 'Bruno Lima')).toHaveText('agora');

  await semPosicaoGuardada(page, consoleDaPagina);
});

test('os eventos caem e voltam', async ({ page }) => {
  const c = await cenario(`${EMPRESA} quedas`, [BRUNO, GABRIEL, IGOR]);
  const [bruno, gabriel, igor] = c.motoristas;
  const consoleDaPagina = vigiarOConsole(page);
  await bruno.celular.enviarPosicao(-23.55, -46.63);
  await gabriel.celular.enviarPosicao(-23.57, -46.66);
  await abrirOMapa(page, c);
  await expect.poll(() => pinos(page)).toEqual(['Bruno', 'Gabriel']);
  const outro = await outroPc(c);

  // Um canal novo com a mesma chave derruba o do PC (4000): com os eventos caídos, a aba continua aberta.
  const canal = await c.operador.api.abrirCanal();
  try {
    await expect.poll(() => eventosNoAr(page)).toBe(0);
    await expect(titulo(page)).toBeVisible();
    // Com a queda, o servidor muda sem que o PC saiba: o Igor passa a mandar e o Bruno é pausado por outro PC.
    expect((await igor.celular.enviarPosicao(-23.53, -46.6)).status).toBe(204);
    expect((await outro.api.pedir('POST', PAUSA(bruno.pessoa.id))).status).toBe(204);
    // As duas mudanças aconteceram com os eventos ainda caídos: a página não reconectou antes e não as viu ao vivo.
    expect(await eventosNoAr(page)).toBe(0);
    await expect(titulo(page)).toBeVisible();
    await expect(page.locator('nav.nav button.tab-on')).toHaveText('Mapa');
  } finally {
    canal.close();
  }

  // Depois de os eventos voltarem: a lista e os pinos ficam iguais aos do servidor, e a aba nunca pulou para o Teclado.
  await esperarOsEventos(page);
  await expect.poll(() => pinos(page)).toEqual(['Gabriel', 'Igor']);
  await expect(sub(page, 'Bruno Lima')).toHaveText(/^pausada por Ana Souza às \d{1,2}:\d{2}$/);
  await expect(sub(page, 'Igor Mendes')).toHaveText('agora');
  await expect(titulo(page)).toBeVisible();
  await expect(page.locator('nav.nav button.tab-on')).toHaveText('Mapa');
  const doServidor = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json.motoristas;
  expect(doServidor.filter((m: any) => m.pausa).map((m: any) => m.pessoa.nome)).toEqual(['Bruno Lima']);
  await expect(page.getByRole('listitem').filter({ has: page.locator('.mapa-sub') })).toHaveCount(doServidor.length);

  await semPosicaoGuardada(page, consoleDaPagina);
});

test('a marca sai com a aba aberta', async ({ page }) => {
  const c = await cenario(`${EMPRESA} marca`, [BRUNO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  await abrirOMapa(page, c);
  await expect.poll(() => pinos(page)).toEqual(['Bruno']);
  await marcarMapa(c.empresaId, c.operador.computadorId, false);
  await expect(page.locator('nav.nav button.tab-mapa')).toHaveCount(0);
  await expect(titulo(page)).toHaveCount(0);
  await expect(page.locator('.pino')).toHaveCount(0);
  await expect(page.locator('nav.nav button.tab-on')).toHaveText('Teclado');
});

test('dois PCs pausam', async ({ page, context }) => {
  const c = await cenario(`${EMPRESA} dois pcs`, [BRUNO, GABRIEL]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  await c.motoristas[1].celular.enviarPosicao(-23.57, -46.66);
  const outro = await outroPc(c);
  const paginaB = await context.newPage();
  await abrirOMapa(page, c);
  await abrirOMapa(paginaB, c, outro.chave);
  await expect.poll(() => pinos(paginaB)).toEqual(['Bruno', 'Gabriel']);

  // O PC A pausa o Bruno: as duas telas mostram a pausa, e o pino sai das duas.
  await page.getByRole('button', { name: 'Pausar Bruno Lima' }).click();
  for (const p of [page, paginaB]) {
    await expect(sub(p, 'Bruno Lima')).toHaveText(/^pausada por Ana Souza às \d{1,2}:\d{2}$/);
    await expect.poll(() => pinos(p)).toEqual(['Gabriel']);
  }
  // O PC B retoma: as duas telas terminam sem a pausa.
  await paginaB.getByRole('button', { name: 'Retomar Bruno Lima' }).click();
  for (const p of [page, paginaB]) {
    await expect(p.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeVisible();
    await expect(sub(p, 'Bruno Lima')).not.toHaveText(/pausada/);
  }
  const lista = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json.motoristas;
  expect(lista.filter((m: any) => m.pausa)).toEqual([]);
});

test('o celular pausado é recusado', async ({ page }) => {
  const c = await cenario(`${EMPRESA} recusa`, [BRUNO]);
  const bruno = c.motoristas[0];
  expect((await bruno.celular.enviarPosicao(-23.55, -46.63)).status).toBe(204);
  await abrirOMapa(page, c);
  await page.getByRole('button', { name: 'Pausar Bruno Lima' }).click();
  await expect(page.getByRole('button', { name: 'Retomar Bruno Lima' })).toBeVisible();
  const recusa = await bruno.celular.enviarPosicao(-23.56, -46.64);
  expect(recusa).toEqual({ status: 409, erro: 'pausada' });
  // Depois do Retomar, o celular volta a ser aceito.
  await page.getByRole('button', { name: 'Retomar Bruno Lima' }).click();
  await expect(page.getByRole('button', { name: 'Pausar Bruno Lima' })).toBeVisible();
  expect((await bruno.celular.enviarPosicao(-23.56, -46.64)).status).toBe(204);
});

test('fora do expediente', async ({ page }) => {
  const c = await cenario(`${EMPRESA} fora`, [BRUNO, GABRIEL]);
  const [bruno, gabriel] = c.motoristas;
  await bruno.celular.enviarPosicao(-23.55, -46.63);
  // Só o dia de amanhã, contado no fuso da empresa, das 08:00 às 18:00: agora é fora dele a qualquer hora.
  const fuso = 'America/Sao_Paulo';
  const amanha = new Date(Date.now() + 24 * 60 * MIN).toLocaleDateString('en-US', { timeZone: fuso, weekday: 'short' });
  const indice = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(amanha);
  const dias = Array.from({ length: 7 }, (_, i) => (i === indice ? { inicio: '08:00', fim: '18:00' } : null));
  await guardarExpediente(c.empresaId, { fuso, dias });
  await abrirOMapa(page, c);
  await expect(page.getByText('Fora do expediente', { exact: true })).toBeVisible();
  await expect(page.getByText('A localização volta amanhã às 8:00.', { exact: true })).toBeVisible();
  await expect(page.locator('.pino')).toHaveCount(0);

  // O Pausar ainda funciona: quem vai folgar amanhã.
  await page.getByRole('button', { name: 'Pausar Gabriel Nunes' }).click();
  await expect(page.getByRole('button', { name: 'Retomar Gabriel Nunes' })).toBeVisible();
  await expect(sub(page, 'Gabriel Nunes')).toHaveText(/^pausada por Ana Souza às \d{1,2}:\d{2}$/);
  const lista = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json.motoristas;
  expect(lista.filter((m: any) => m.pausa).map((m: any) => m.pessoa.id)).toEqual([gabriel.pessoa.id]);
  await page.getByRole('button', { name: 'Retomar Gabriel Nunes' }).click();
  await expect(page.getByRole('button', { name: 'Pausar Gabriel Nunes' })).toBeVisible();
});
