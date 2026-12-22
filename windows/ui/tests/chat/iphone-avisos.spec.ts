// Os avisos do chat no iPhone (spec das telas novas do iPhone, 4.3 e 6.2), contra o servidor do chat de teste e a ponte
// falsa no modo iPhone, com os colegas em PCs e a Recepção (2001) num iPhone ligado como celular: o chatNotify só com o
// app na frente e a conversa fechada, e nunca o aviso da volta de uma queda; o do computador novo só com o app na frente;
// e o chatClearNotices (chat/avisosDoIphone.ts): a conversa lida aqui ou em outro aparelho, com o app na frente; cada
// conversa lida da primeira lista, uma vez; e o 0 na troca de pessoa e no Sair (Review Focus 2). A janela vem pelo
// empurrar da mensagem `janela` (a ponte falsa do iPhone manda a `frente` verdadeira no `ready`). Os avisos só vêm pelos
// eventos: cada teste espera o WebSocket aberto antes da mensagem. No Windows, os avisos continuam como no aviso.spec.ts
// e no sem-conexao.spec.ts.
import { expect, test, type Page, type WebSocketRoute } from '@playwright/test';
import { comandos, depoisDoQueChegou, empurrar, esperarComando, mudarEstado } from '../helpers';
import { noIphone, TAMANHOS_IPHONE } from '../ios-helpers';
import { abrirNoChat, chatDentro, esperarOsEventos } from './abrir';
import { ApiDeTeste, empresaComPessoas, ligarCelular, ligarComputador } from './servidor';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true, ...noIphone(TAMANHOS_IPHONE[1]) });

const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const ANA = { ramal: '2003', nome: 'Ana Souza' };
const JOAO = { ramal: '2004', nome: 'João Pereira' };
const CARLOS = { ramal: '2011', nome: 'Carlos Lima' };

const linhaDe = (page: Page, nome: string) => page.locator('.chat-linha').filter({ has: page.locator('.chat-nome', { hasText: nome }) });
const conversaCom = (page: Page, nome: string) => page.getByRole('log', { name: `Mensagens com ${nome}` });
/** Os chatNotify de uma conversa (a 0 é a do computador novo). */
const avisosDe = async (page: Page, conversa: number) => (await comandos(page)).filter((c) => c.cmd === 'chatNotify' && c.conversa === conversa);
/** A conversa de cada chatClearNotices, na ordem em que saíram. */
const limpezas = async (page: Page) => (await comandos(page)).filter((c) => c.cmd === 'chatClearNotices').map((c) => c.conversa as number);
const emOrdem = (ids: number[]) => [...ids].sort((x, y) => x - y);
const naFrente = (page: Page, frente: boolean) => empurrar(page, { v: 1, type: 'janela', frente });
const eventosNoAr = (page: Page) => page.evaluate(() => (window as unknown as { __eventosNoAr?: number }).__eventosNoAr ?? 0);

/** Os colegas, cada um num PC, e a Recepção num iPhone ligado como celular, já entrada no chat; a página ainda fechada. */
async function comOIphone(colegas: Array<{ ramal: string; nome: string }>) {
  const { codigo, pessoas } = await empresaComPessoas('ACME Comércio Ltda', colegas);
  const { chave } = await ligarCelular(codigo, 'iPhone');
  const iphone = new ApiDeTeste(chave);
  const recepcao = await iphone.entrar(RECEPCAO.ramal, RECEPCAO.nome);
  return { codigo, colegas: pessoas, chave, iphone, recepcao };
}

/** O iPhone na aba Chat (a página conta os WebSockets, para o esperarOsEventos). */
async function abrirOIphone(page: Page, chave: string): Promise<void> {
  await abrirNoChat(page, { chave, ...RECEPCAO, extra: { plataforma: 'ios' } });
}

/** O fator aleatório das esperas em 1 (0,5 + 0,5): a primeira nova tentativa dos eventos sai 1 s depois da queda. */
async function semSorteio(page: Page): Promise<void> {
  await page.addInitScript(() => {
    Math.random = () => 0.5;
  });
}

/**
 * Os eventos pela rota (antes de a página abrir): cada WebSocket passa até o servidor de verdade, até o derrubar, que
 * fecha os que estão no ar e recusa os próximos, até o voltar.
 */
async function eventosPelaRota(page: Page): Promise<{ derrubar(): Promise<void>; voltar(): void }> {
  let cair = false;
  const noAr: WebSocketRoute[] = [];
  await page.routeWebSocket(/\/api\/v1\/eventos\?/, async (ws) => {
    if (cair) {
      await ws.close();
      return;
    }
    ws.connectToServer();
    noAr.push(ws);
  });
  return {
    async derrubar() {
      cair = true;
      for (const ws of noAr.splice(0)) await ws.close();
    },
    voltar() {
      cair = false;
    },
  };
}

test('a message on the iPhone notifies only with the app in front and its conversation closed', async ({ page }) => {
  const { colegas, chave, recepcao } = await comOIphone([ANA]);
  const [ana] = colegas;
  const dupla = await ana.api.criarDupla(recepcao.id);
  await abrirOIphone(page, chave);
  await expect(linhaDe(page, 'Ana Souza')).toHaveCount(1);
  await esperarOsEventos(page);

  // Na frente, com a conversa fechada: o aviso, com a conversa, o nome e o texto.
  await ana.api.enviarTexto(dupla, 'Bom dia!');
  await esperarComando(page, { cmd: 'chatNotify', conversa: dupla, titulo: 'Ana Souza', texto: 'Bom dia!' });
  // Com a conversa aberta: nada.
  await linhaDe(page, 'Ana Souza').click();
  await ana.api.enviarTexto(dupla, 'Está aí?');
  await expect(conversaCom(page, 'Ana Souza').locator('.balao-texto')).toHaveText(['Bom dia!', 'Está aí?']);
  // Fora da frente, com a conversa fechada: nada (com o app fora da tela, quem avisa é a Apple).
  await page.getByRole('button', { name: 'Voltar para as conversas', exact: true }).click();
  await naFrente(page, false);
  await depoisDoQueChegou(page);
  await ana.api.enviarTexto(dupla, 'Pode me ligar?');
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-previa')).toHaveText('Pode me ligar?');
  expect((await avisosDe(page, dupla)).map((c) => c.texto)).toEqual(['Bom dia!']);
});

test('the iPhone does not notify again what arrived during a drop', async ({ page }) => {
  const { colegas, chave, recepcao } = await comOIphone([ANA]);
  const [ana] = colegas;
  const dupla = await ana.api.criarDupla(recepcao.id);
  await semSorteio(page);
  const eventos = await eventosPelaRota(page);
  await abrirOIphone(page, chave);
  await expect(linhaDe(page, 'Ana Souza')).toHaveCount(1);
  await esperarOsEventos(page);

  await eventos.derrubar();
  await expect.poll(() => eventosNoAr(page)).toBe(0);
  await ana.api.enviarTexto(dupla, 'Chegou durante a queda');
  eventos.voltar();
  await esperarOsEventos(page);
  // A releitura da volta trouxe a mensagem (o número dela), sem aviso: o que chegou na queda, quem avisa é a Apple.
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveText('1');
  expect(await avisosDe(page, dupla)).toEqual([]);
  // A que chega pelos eventos depois da volta avisa, como sempre.
  await ana.api.enviarTexto(dupla, 'Depois da volta');
  await esperarComando(page, { cmd: 'chatNotify', conversa: dupla, titulo: 'Ana Souza', texto: 'Depois da volta' });
  expect((await avisosDe(page, dupla)).map((c) => c.texto)).toEqual(['Depois da volta']);
});

test('the computadorNovo notice goes only with the app in front', async ({ page }) => {
  const { codigo, chave } = await comOIphone([ANA]);
  await abrirOIphone(page, chave);
  await chatDentro(page);
  await esperarOsEventos(page);

  // Fora da frente: a faixa, sem o aviso.
  await naFrente(page, false);
  await depoisDoQueChegou(page);
  const primeiro = await ligarComputador(codigo, 'RECEPCAO-02');
  await new ApiDeTeste(primeiro.chave).entrar(RECEPCAO.ramal, RECEPCAO.nome);
  await expect(page.getByRole('status').filter({ hasText: 'RECEPCAO-02' })).toBeVisible();
  expect(await avisosDe(page, 0)).toEqual([]);
  // Na frente: o aviso da conversa 0.
  await naFrente(page, true);
  await depoisDoQueChegou(page);
  const segundo = await ligarComputador(codigo, 'RECEPCAO-03');
  await new ApiDeTeste(segundo.chave).entrar(RECEPCAO.ramal, RECEPCAO.nome);
  await esperarComando(page, { cmd: 'chatNotify', conversa: 0, titulo: 'Chat', texto: 'Seu chat entrou em outro computador: RECEPCAO-03' });
  expect(await avisosDe(page, 0)).toHaveLength(1);
});

test('reading a conversation on the iPhone clears its notifications', async ({ page }) => {
  const { colegas, chave, iphone, recepcao } = await comOIphone([ANA]);
  const [ana] = colegas;
  const dupla = await ana.api.criarDupla(recepcao.id);
  await ana.api.enviarTexto(dupla, 'Bom dia!');
  await abrirOIphone(page, chave);
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveText('1');
  await depoisDoQueChegou(page);
  // A conversa com não lidas não é tirada pela primeira lista.
  expect(await limpezas(page)).toEqual([]);

  await linhaDe(page, 'Ana Souza').click();
  await expect(conversaCom(page, 'Ana Souza').locator('.balao-texto')).toHaveText(['Bom dia!']);
  await expect.poll(() => limpezas(page)).toEqual([dupla]);
  // A leitura chega ao servidor e volta pelos eventos (o `lida`): nada de novo para tirar.
  await esperarOsEventos(page);
  await expect.poll(async () => (await iphone.conversas())[0].naoLidas).toBe(0);
  await depoisDoQueChegou(page);
  expect(await limpezas(page)).toEqual([dupla]);
});

test('a conversation read elsewhere clears its notifications when the app is in front', async ({ page }) => {
  const { codigo, colegas, chave, recepcao } = await comOIphone([ANA]);
  const [ana] = colegas;
  const dupla = await ana.api.criarDupla(recepcao.id);
  const bomDia = await ana.api.enviarTexto(dupla, 'Bom dia!');
  // A Recepção também num PC (antes de o iPhone abrir: o computador novo não interessa aqui).
  const pc = await ligarComputador(codigo, 'RECEPCAO-02');
  const noPc = new ApiDeTeste(pc.chave);
  await noPc.entrar(RECEPCAO.ramal, RECEPCAO.nome);
  await abrirOIphone(page, chave);
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveText('1');
  await esperarOsEventos(page);

  // Com o app na frente, a leitura no PC tira as notificações dela do iPhone.
  await noPc.marcarLida(dupla, bomDia);
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveCount(0);
  await expect.poll(() => limpezas(page)).toEqual([dupla]);
  // Fora da frente, nada, até a `janela` voltar à frente.
  await naFrente(page, false);
  await depoisDoQueChegou(page);
  const outra = await ana.api.enviarTexto(dupla, 'Pode me ligar?');
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveText('1');
  await noPc.marcarLida(dupla, outra);
  await expect(linhaDe(page, 'Ana Souza').locator('.chat-numero')).toHaveCount(0);
  expect(await limpezas(page)).toEqual([dupla]);
  await naFrente(page, true);
  await expect.poll(() => limpezas(page)).toEqual([dupla, dupla]);
});

test('the first list after opening clears each read conversation once', async ({ page }) => {
  const { colegas, chave, iphone, recepcao } = await comOIphone([ANA, JOAO, CARLOS]);
  const [ana, joao, carlos] = colegas;
  const comAna = await ana.api.criarDupla(recepcao.id);
  const comJoao = await joao.api.criarDupla(recepcao.id);
  const comCarlos = await carlos.api.criarDupla(recepcao.id);
  const deAna = await ana.api.enviarTexto(comAna, 'Bom dia!');
  const deJoao = await joao.api.enviarTexto(comJoao, 'Fechamos o pedido de hoje.');
  await carlos.api.enviarTexto(comCarlos, 'Pode me ligar?');
  // A Recepção leu as duas primeiras antes de o app abrir.
  await iphone.marcarLida(comAna, deAna);
  await iphone.marcarLida(comJoao, deJoao);
  await semSorteio(page);
  const eventos = await eventosPelaRota(page);
  await abrirOIphone(page, chave);
  await expect(linhaDe(page, 'Carlos Lima').locator('.chat-numero')).toHaveText('1');
  await expect.poll(async () => emOrdem(await limpezas(page))).toEqual(emOrdem([comAna, comJoao]));
  await esperarOsEventos(page);

  // Uma releitura (o canal que cai e volta) não manda de novo. O Carlos manda outra na queda: o número dela mostra que
  // a releitura chegou.
  await eventos.derrubar();
  await expect.poll(() => eventosNoAr(page)).toBe(0);
  await carlos.api.enviarTexto(comCarlos, 'Alô?');
  eventos.voltar();
  await esperarOsEventos(page);
  await expect(linhaDe(page, 'Carlos Lima').locator('.chat-numero')).toHaveText('2');
  expect(emOrdem(await limpezas(page))).toEqual(emOrdem([comAna, comJoao]));
});

test('another person on the iPhone clears all chat notifications', async ({ page }) => {
  const { colegas, chave, recepcao } = await comOIphone([ANA]);
  const [ana] = colegas;
  const dupla = await ana.api.criarDupla(recepcao.id);
  await ana.api.enviarTexto(dupla, 'Bom dia!');
  await abrirOIphone(page, chave);
  await linhaDe(page, 'Ana Souza').click();
  const conversa = conversaCom(page, 'Ana Souza');
  await expect(conversa.locator('.balao-texto')).toHaveText(['Bom dia!']);
  const todas = async () => (await limpezas(page)).filter((c) => c === 0);
  // A abertura do app (de nenhuma pessoa para a Recepção) não tirou todas.
  await depoisDoQueChegou(page);
  expect(await todas()).toEqual([]);

  // O Editar para o ramal 2002: o 0, e a conversa da pessoa de antes sai para a aba Chat.
  await mudarEstado(page, (s) => ({ ...s, conta: { ...s.conta, ramal: '2002', nome: 'Caixa 2' } }));
  await expect.poll(todas).toEqual([0]);
  await expect(conversa).toHaveCount(0);
  await expect(page.getByRole('main', { name: 'Chat' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Nenhuma conversa ainda' })).toBeVisible();
  // O Sair (a tela `entrar`, sem conta): o 0 de novo.
  await mudarEstado(page, (s) => ({ ...s, tela: 'entrar', conta: null, contas: [], chat: { ...s.chat, contaConectada: false } }));
  await expect.poll(todas).toEqual([0, 0]);
});
