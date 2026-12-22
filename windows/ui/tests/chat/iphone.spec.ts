// O chat no modo iPhone (spec das telas novas do iPhone, 4.1, 4.2 e 6.2), contra o servidor do chat de teste e a ponte
// falsa no modo iPhone: a aba Chat (a quarta), o convite fora do chat, a tela Chat da empresa (o código, a ligação como
// celular e os erros do Android) e o item dela nas Configurações. Os erros do Ligar ao chat vêm do page.route: um
// código errado de verdade conta no limite do servidor (10 por hora do endereço), e os testes nunca mandam um. Os
// comportamentos rodam num tamanho só (o 390×844); as telas nos três tamanhos ficam no ios.spec.ts e no ios-toque.spec.ts.
import { expect, test, type Page, type Route } from '@playwright/test';
import { comandos, depoisDoQueChegou, verTextos } from '../helpers';
import { abrirIos, noIphone, TAMANHOS_IPHONE } from '../ios-helpers';
import { chatDentro } from './abrir';
import { ApiDeTeste, baseDoChat, ligarCelular, novaEmpresa } from './servidor';

const IPHONE = TAMANHOS_IPHONE[1];
// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true, ...noIphone(IPHONE) });

const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const CODIGO_ERRADO = 'Esse código não existe. Confira o código que a Starsonic passou.';

const nav = (page: Page) => page.getByRole('navigation', { name: 'Seções' });
const abaChat = (page: Page) => nav(page).locator('.tab-chat');
const campo = (page: Page) => page.getByLabel('Código da empresa', { exact: true });
const ligar = (page: Page) => page.getByRole('button', { name: 'Ligar ao chat', exact: true });
const itemDoChat = (page: Page) => page.getByRole('button', { name: /^Chat da empresa/ });

/** Menu → Configurações. */
async function abrirConfiguracoes(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Menu' }).click();
  await page.getByRole('menuitem', { name: 'Configurações' }).click();
  await expect(page.getByRole('heading', { name: 'Configurações' })).toBeVisible();
}

/** O iPhone fora do chat, na tela Chat da empresa (pelo convite da aba Chat). */
async function naTelaDoChat(page: Page): Promise<void> {
  await abrirIos(page, 'chat-desligado', IPHONE, { parametros: { chat: baseDoChat(), ...RECEPCAO } });
  await page.getByRole('main', { name: 'Chat' }).getByRole('button', { name: 'Ligar ao chat', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
}

test('the Chat tab is the fourth tab and invites to link when the iPhone is not linked', async ({ page }) => {
  const pedidos: string[] = [];
  page.on('request', (r) => {
    if (r.url().startsWith(baseDoChat())) pedidos.push(r.url());
  });
  await abrirIos(page, 'chat-desligado', IPHONE, { parametros: { chat: baseDoChat(), ...RECEPCAO } });
  await expect(nav(page).locator('button.tab')).toHaveText(['Teclado', 'Recentes', 'Contatos', 'Chat']);
  await expect(abaChat(page)).toHaveAttribute('aria-current', 'page');
  const aba = page.getByRole('main', { name: 'Chat' });
  await expect(aba.getByText('Ligue este iPhone ao chat da empresa para conversar com os colegas.', { exact: true })).toBeVisible();
  await aba.getByRole('button', { name: 'Ligar ao chat', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
  await page.getByRole('button', { name: 'Voltar', exact: true }).click();
  await expect(page.getByRole('main', { name: 'Chat' })).toBeVisible();
  await expect(abaChat(page)).toHaveAttribute('aria-current', 'page');
  await depoisDoQueChegou(page);
  expect(pedidos).toEqual([]);
});

test('Chat da empresa links the iPhone as a celular with the company code', async ({ page }) => {
  const empresa = 'Transportes do Iphone Ltda';
  const { codigo } = await novaEmpresa(empresa);
  await abrirIos(page, 'chat-desligado', IPHONE, { parametros: { chat: baseDoChat(), ...RECEPCAO } });
  await abrirConfiguracoes(page);
  await expect(itemDoChat(page).locator('.row-sub')).toHaveText(['Este iPhone não está ligado ao chat.']);
  await itemDoChat(page).click();
  await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
  await verTextos(page, [
    'Ligue este iPhone ao chat da sua empresa com o código que a Starsonic passou.',
    'O código não fica guardado no iPhone. Para tirar o iPhone do chat, fale com a Starsonic.',
  ]);
  await expect(campo(page)).toHaveAttribute('placeholder', 'STAR-XXXX-XXXX');
  await campo(page).fill(codigo);
  const pedido = page.waitForRequest((r) => r.url() === `${baseDoChat()}/api/v1/computadores` && r.method() === 'POST');
  await ligar(page).click();
  expect((await pedido).postDataJSON()).toEqual({ codigo, computador: 'iPhone', tipo: 'celular' });
  await expect.poll(async () => (await comandos(page)).filter((c) => c.cmd === 'chatLink').length).toBe(1);
  const link = (await comandos(page)).find((c) => c.cmd === 'chatLink')!;
  expect(link.empresa).toBe(empresa);
  expect(String(link.chave)).toMatch(/^[A-Za-z0-9_-]{43}$/);
  // Ligado: as linhas, sem o campo e sem um "Desligar do chat".
  await expect(page.getByText(`Ligado ao chat da ${empresa}.`, { exact: true })).toBeVisible();
  await expect(page.getByText('Para tirar o iPhone do chat, fale com a Starsonic.', { exact: true })).toBeVisible();
  await expect(campo(page)).toHaveCount(0);
  await expect(page.getByRole('button', { name: /Desligar/ })).toHaveCount(0);
  // A aba Chat com o chat dentro.
  await page.getByRole('button', { name: 'Voltar', exact: true }).click();
  await page.getByRole('button', { name: 'Voltar', exact: true }).click();
  await abaChat(page).click();
  await chatDentro(page);
  // O servidor tem o aparelho como celular: a posição sem a localização da empresa é o 409 `desligada` (um computador
  // ganharia o 403 `proibido`, que vem antes dele).
  expect(await new ApiDeTeste(String(link.chave)).semLocalizacao()).toEqual({ status: 409, erro: 'desligada' });
});

test('Chat da empresa shows the Android errors', async ({ page }) => {
  await naTelaDoChat(page);
  let pedidos = 0;
  let responder: (rota: Route) => Promise<void> = (rota) => rota.abort();
  await page.route(`${baseDoChat()}/api/v1/computadores`, async (rota) => {
    pedidos += 1;
    await responder(rota);
  });
  const erro = page.getByRole('alert');
  // O campo vazio nem sai do iPhone: o servidor conta as tentativas erradas.
  await ligar(page).click();
  await expect(erro).toHaveText(CODIGO_ERRADO);
  expect(pedidos).toBe(0);

  await campo(page).fill('STAR-AAAA-BBBB');
  const json = (status: number, corpo: unknown) => (rota: Route) =>
    rota.fulfill({ status, contentType: 'application/json; charset=utf-8', body: JSON.stringify(corpo) });
  const casos: Array<{ responder: (rota: Route) => Promise<void>; texto: string; doCodigo: boolean }> = [
    { responder: json(404, { erro: 'codigo' }), texto: CODIGO_ERRADO, doCodigo: true },
    { responder: json(429, { erro: 'tentativas' }), texto: 'Muitas tentativas erradas. Espere uma hora e tente de novo.', doCodigo: false },
    { responder: (rota) => rota.abort(), texto: 'Sem internet. Confira a conexão e tente de novo.', doCodigo: false },
    { responder: json(500, { erro: 'servidor' }), texto: 'Não deu para ligar ao chat. Tente de novo.', doCodigo: false },
  ];
  for (const caso of casos) {
    responder = caso.responder;
    const antes = pedidos;
    await ligar(page).click();
    await expect(erro).toHaveText(caso.texto);
    expect(pedidos - antes).toBe(1);
    await expect(erro.locator('svg')).toHaveCount(1);
    if (caso.doCodigo) await expect(campo(page)).toHaveAttribute('aria-invalid', 'true');
    else await expect(campo(page)).not.toHaveAttribute('aria-invalid', 'true');
  }

  // Dois toques seguidos: um pedido só.
  let soltar = () => {};
  const solta = new Promise<void>((r) => (soltar = r));
  responder = async (rota) => {
    await solta;
    await json(404, { erro: 'codigo' })(rota);
  };
  const antes = pedidos;
  await ligar(page).dblclick();
  await expect.poll(() => pedidos).toBe(antes + 1);
  soltar();
  await expect(erro).toHaveText(CODIGO_ERRADO);
  expect(pedidos).toBe(antes + 1);
  expect((await comandos(page)).filter((c) => c.cmd === 'chatLink')).toEqual([]);
});

test('Configurações shows the Chat da empresa item with the company', async ({ page }) => {
  const { codigo } = await novaEmpresa('ACME Comércio Ltda');
  const { chave } = await ligarCelular(codigo, 'iPhone');
  await abrirIos(page, 'chat', IPHONE, { parametros: { chat: baseDoChat(), chave, ...RECEPCAO } });
  await abrirConfiguracoes(page);
  await expect(itemDoChat(page).locator('.row-sub')).toHaveText(['Ligado ao chat da ACME Comércio Ltda.']);
});
