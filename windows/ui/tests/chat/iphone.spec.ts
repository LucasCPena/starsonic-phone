// O chat no modo iPhone (spec das telas novas do iPhone, 4.1, 4.2 e 6.2), contra o servidor do chat de teste e a ponte
// falsa no modo iPhone: a aba Chat (a quarta), o convite fora do chat, a tela Chat da empresa (o código, a ligação como
// celular e os erros do Android) e o item dela nas Configurações. Os erros do Ligar ao chat vêm do page.route: um
// código errado de verdade conta no limite do servidor (10 por hora do endereço), e os testes nunca mandam um. (Task 2)
// O cliente do chat no iPhone: a lista, a conversa e o envio como no PC, sem o estado do ramal, as reuniões e o mapa; o
// `abrir` do chat; e o iPhone tirado do chat (o 401 e o `fora`), que esquece a ligação. Os comportamentos rodam num
// tamanho só (o 390×844); as telas nos três tamanhos ficam no ios.spec.ts e no ios-toque.spec.ts. (Task 8) A foto que
// o iPhone manda sai sem o lugar (o semLugar.ts, com os casos no sem-lugar.spec.ts); a do Windows sai como está.
import { expect, test, type Page, type Route } from '@playwright/test';
import { comandos, depoisDoQueChegou, empurrar, verTextos } from '../helpers';
import { abrirIos, noIphone, TAMANHOS_IPHONE } from '../ios-helpers';
import { abrirAConversa, abrirNoChat, chatDentro, esperarOsEventos } from './abrir';
import { escolher, imagemDaPagina } from './anexar';
import { exif, juntar, tiff, tiffSemGps } from './fotos-de-teste';
import { ApiDeTeste, baseDoChat, empresaComPessoas, ligarCelular, ligarComputador, novaEmpresa } from './servidor';

const IPHONE = TAMANHOS_IPHONE[1];
// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true, ...noIphone(IPHONE) });

const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const ANA = { ramal: '2003', nome: 'Ana Souza' };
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

/**
 * (Task 2) A Ana num PC e a Recepção (2001) num iPhone ligado como celular, já entrada no chat, com uma dupla entre as
 * duas e uma mensagem da Ana; a página ainda fechada.
 */
async function anaEOIphone(mensagem: string) {
  const { codigo, pessoas } = await empresaComPessoas('ACME Comércio Ltda', [ANA]);
  const [ana] = pessoas;
  const { chave } = await ligarCelular(codigo, 'iPhone');
  const iphone = new ApiDeTeste(chave);
  const recepcao = await iphone.entrar(RECEPCAO.ramal, RECEPCAO.nome);
  const dupla = await ana.api.criarDupla(recepcao.id);
  await ana.api.enviarTexto(dupla, mensagem);
  return { ana, chave, iphone, dupla, codigo };
}

/** (Task 8) O arquivo da `n`-ésima mensagem com arquivo da conversa, como o servidor o guardou (o GET de quem recebe). */
async function arquivoQueChegou(api: ApiDeTeste, conversa: number, n: number): Promise<Buffer> {
  let id = '';
  await expect
    .poll(async () => {
      const comArquivo = (await api.mensagens(conversa)).filter((m) => m.arquivo);
      id = comArquivo[n - 1]?.arquivo.id ?? '';
      return id;
    })
    .not.toBe('');
  return api.baixar(`/api/v1/arquivos/${id}`);
}

/** (Task 2) O iPhone ligado ao chat com a chave, na aba Chat (a página conta os WebSockets, para o esperarOsEventos). */
async function abrirOIphoneNoChat(page: Page, chave: string): Promise<void> {
  await abrirNoChat(page, { chave, ...RECEPCAO, extra: { plataforma: 'ios' } });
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

test('the iPhone chat lists, opens and sends like the PC, without the ramal state, the meetings or the map', async ({ page }) => {
  const { ana, chave, dupla } = await anaEOIphone('Bom dia do PC');
  const pedidos: string[] = [];
  page.on('request', (r) => {
    if (r.url().startsWith(baseDoChat())) pedidos.push(`${r.method()} ${new URL(r.url()).pathname}`);
  });
  await abrirOIphoneNoChat(page, chave);
  await esperarOsEventos(page);
  await expect(abaChat(page).locator('.tab-numero')).toHaveText('1');
  await expect(abaChat(page)).toHaveAccessibleName('Chat, 1 mensagem não lida');
  const linha = page.locator('.chat-linha');
  await expect(linha.locator('.chat-nome')).toHaveText(['Ana Souza']);
  await expect(linha.locator('.chat-previa')).toHaveText(['Bom dia do PC']);
  await linha.click();
  const conversa = page.getByRole('log', { name: 'Mensagens com Ana Souza' });
  await expect(conversa.locator('.balao-outro .balao-texto')).toHaveText(['Bom dia do PC']);
  await page.getByRole('textbox', { name: 'Mensagem para Ana Souza' }).fill('Oi do iPhone');
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  // Chegou ao servidor: a hora no lugar do "Enviando…", e a Ana tem as duas.
  await expect(conversa.locator('.balao-meu .balao-hora')).toHaveText([/^\d\d:\d\d$/]);
  await expect.poll(async () => (await ana.api.mensagens(dupla)).map((m) => m.texto)).toEqual(['Bom dia do PC', 'Oi do iPhone']);
  // Lida no iPhone (a janela na frente): o número some.
  await expect(abaChat(page).locator('.tab-numero')).toHaveCount(0);
  expect(pedidos).toContain('GET /api/v1/conversas');
  // Nem as reuniões, nem o mapa, nem o estado do ramal: nenhum pedido deles saiu da página.
  expect(pedidos.filter((p) => /^\w+ \/api\/v1\/(reunioes|localizacao|computadores\/eu\/ramal)/.test(p))).toEqual([]);
});

test('a chat abrir on the iPhone opens the conversation, or the Chat tab with conversa 0', async ({ page }) => {
  const { chave, dupla } = await anaEOIphone('Pode me mandar a proposta?');
  await abrirOIphoneNoChat(page, chave);
  await expect(page.locator('.chat-linha')).toHaveCount(1);
  const conversa = page.getByRole('log', { name: 'Mensagens com Ana Souza' });
  // Dos Recentes.
  await nav(page).locator('.tab-recentes').click();
  await expect(page.getByRole('main', { name: 'Recentes' })).toBeVisible();
  await empurrar(page, { v: 1, type: 'abrir', tela: 'chat', conversa: dupla });
  await expect(conversa.locator('.balao-texto')).toHaveText(['Pode me mandar a proposta?']);
  // Das Configurações.
  await page.getByRole('button', { name: 'Voltar para as conversas', exact: true }).click();
  await abrirConfiguracoes(page);
  await empurrar(page, { v: 1, type: 'abrir', tela: 'chat', conversa: dupla });
  await expect(conversa).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Configurações' })).toHaveCount(0);
  // A conversa 0: a aba Chat.
  await empurrar(page, { v: 1, type: 'abrir', tela: 'chat', conversa: 0 });
  await expect(page.getByRole('main', { name: 'Chat' })).toBeVisible();
  await expect(conversa).toHaveCount(0);
  await expect(abaChat(page)).toHaveAttribute('aria-current', 'page');
  // Uma conversa que a lista não tem: também a aba Chat.
  await nav(page).locator('.tab-recentes').click();
  await empurrar(page, { v: 1, type: 'abrir', tela: 'chat', conversa: dupla + 1000 });
  await expect(page.getByRole('main', { name: 'Chat' })).toBeVisible();
  await expect(page.locator('.chat-linha')).toHaveCount(1);
});

test('the iPhone removed from the chat forgets the link and shows the invite, also from an open conversation', async ({ page }) => {
  const { chave, iphone } = await anaEOIphone('Bom dia do PC');
  await abrirOIphoneNoChat(page, chave);
  await page.locator('.chat-linha').click();
  const conversa = page.getByRole('log', { name: 'Mensagens com Ana Souza' });
  await expect(conversa.locator('.balao-texto')).toHaveText(['Bom dia do PC']);
  await esperarOsEventos(page);
  // O servidor não aceita mais a chave do iPhone (o DELETE com a mesma chave).
  await iphone.desligar();
  await expect.poll(async () => (await comandos(page)).filter((c) => c.cmd === 'chatUnlink').length).toBe(1);
  const aba = page.getByRole('main', { name: 'Chat' });
  await expect(aba.getByText('Ligue este iPhone ao chat da empresa para conversar com os colegas.', { exact: true })).toBeVisible();
  await expect(abaChat(page)).toHaveAttribute('aria-current', 'page');
  await expect(conversa).toHaveCount(0);
  await expect(page.getByText(/saiu do chat/)).toHaveCount(0);
  await abrirConfiguracoes(page);
  await expect(itemDoChat(page).locator('.row-sub')).toHaveText(['Este iPhone não está ligado ao chat.']);
  // Um chatUnlink só, por mais pedidos que tenham voltado com o 401.
  await depoisDoQueChegou(page);
  expect((await comandos(page)).filter((c) => c.cmd === 'chatUnlink')).toHaveLength(1);
});

test('a photo sent from the iPhone goes without the GPS, and from Windows as it is', async ({ page }) => {
  const { ana, chave, dupla, codigo } = await anaEOIphone('Pode me mandar a foto da vitrine?');
  // Uma foto de verdade (o JPEG do canvas), com o Exif da orientação e do lugar logo depois do SOI.
  const tirada = await imagemDaPagina(page, 320, 240);
  const comOLugar = Buffer.from(juntar(tirada.subarray(0, 2), exif(tiff(true)), tirada.subarray(2)));
  const semOLugar = Buffer.from(juntar(tirada.subarray(0, 2), exif(tiffSemGps(true)), tirada.subarray(2)));
  const foto = { name: 'Vitrine.jpg', mimeType: 'image/jpeg', buffer: comOLugar };

  // Do iPhone: o IFD de GPS vazio, a orientação e, do SOS ao EOI, os mesmos bytes.
  await abrirOIphoneNoChat(page, chave);
  await abrirAConversa(page, 'Ana Souza');
  await escolher(page, [foto]);
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  const doIphone = await arquivoQueChegou(ana.api, dupla, 1);
  expect(doIphone.equals(comOLugar), 'o lugar saiu da foto do iPhone').toBe(false);
  expect(doIphone.equals(semOLugar), 'só o lugar saiu da foto do iPhone').toBe(true);

  // Do Windows (um PC da Recepção, sem o modo iPhone): a foto chega como saiu.
  const pc = await ligarComputador(codigo, 'RECEPCAO-PC');
  await new ApiDeTeste(pc.chave).entrar(RECEPCAO.ramal, RECEPCAO.nome);
  await abrirNoChat(page, { chave: pc.chave, ...RECEPCAO });
  await abrirAConversa(page, 'Ana Souza');
  await escolher(page, [foto]);
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  expect((await arquivoQueChegou(ana.api, dupla, 2)).equals(comOLugar), 'a foto do Windows como saiu').toBe(true);
});

test('a photo that cannot be read on the iPhone is Não enviada, and Tentar de novo prepares it again', async ({ page }) => {
  const { ana, chave, dupla } = await anaEOIphone('Pode me mandar a foto da vitrine?');
  const tirada = await imagemDaPagina(page, 320, 240);
  const comOLugar = Buffer.from(juntar(tirada.subarray(0, 2), exif(tiff(false)), tirada.subarray(2)));
  const semOLugar = Buffer.from(juntar(tirada.subarray(0, 2), exif(tiffSemGps(false)), tirada.subarray(2)));
  await abrirOIphoneNoChat(page, chave);
  await abrirAConversa(page, 'Ana Souza');
  // O arquivo que não se lê (o arrayBuffer dele recusa): a tentativa falha na hora, bem antes dos 15 s do prazo.
  await page.evaluate(() => {
    const w = window as unknown as { __lerDeVerdade: typeof File.prototype.arrayBuffer };
    w.__lerDeVerdade = File.prototype.arrayBuffer;
    File.prototype.arrayBuffer = () => Promise.reject(new DOMException('o arquivo mudou', 'NotReadableError'));
  });
  await escolher(page, [{ name: 'Vitrine.jpg', mimeType: 'image/jpeg', buffer: comOLugar }]);
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  const minha = page.locator('.balao-meu').last();
  await expect(minha.getByText('Não enviada', { exact: true })).toBeVisible({ timeout: 5_000 });
  // O arquivo lido de novo: o Tentar de novo prepara a foto outra vez, e ela chega sem o lugar.
  await page.evaluate(() => {
    File.prototype.arrayBuffer = (window as unknown as { __lerDeVerdade: typeof File.prototype.arrayBuffer }).__lerDeVerdade;
  });
  await minha.getByRole('button', { name: 'Tentar de novo' }).click();
  expect((await arquivoQueChegou(ana.api, dupla, 1)).equals(semOLugar), 'a foto preparada de novo, sem o lugar').toBe(true);
});
