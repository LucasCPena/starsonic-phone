// A área do toque de 44×44 px (os 44 pontos do iPhone) de todo alvo das telas do iPhone, sem lista à mão dos alvos: em
// cada tela, cada botão, campo, lista de escolha, link, papel de botão ou de item de menu e rótulo que envolve um campo
// (os segmentos UDP/TCP, a busca), visível e inteiro na tela, medido pela bissecção do elementFromPoint (ios-helpers.ts).
// Um alvo fora dos 44 px só passa com o motivo escrito na lista SEM_44, abaixo: um alvo novo esquecido falha. As áreas
// também não se cobrem (cada toque cai no alvo que a pessoa vê). Num tema só: o tema não muda as medidas. (iPhone 1.0)
// As telas do chat (a lista com a faixa e o menu do "+", a conversa com um anexo, o grupo com um envio que não saiu, a
// nova conversa, o novo grupo, os membros e a foto grande), pelo servidor do chat de teste.
import { expect, test, type Locator, type Page } from '@playwright/test';
import { abrirAConversa } from './chat/abrir';
import { escolher, imagemDaPagina } from './chat/anexar';
import { ApiDeTeste, baseDoChat, empresaComPessoas, ligarCelular, ligarComputador, novaEmpresa } from './chat/servidor';
import { mudarEstado } from './helpers';
import {
  abrirIos,
  alvosDeToque,
  areasQueSeCobrem,
  LISTA_DA_EMPRESA_DE_EXEMPLO,
  medirAreas,
  menoresQue44,
  noIphone,
  novaListaDaEmpresa,
  type TamanhoIphone,
  TAMANHOS_IPHONE,
} from './ios-helpers';

// (iPhone 1.0) As telas do chat falam com o servidor do chat de teste (127.0.0.1:4180), que o CSP da página não deixa.
test.use({ bypassCSP: true });

/**
 * Os alvos que ficam fora dos 44 px, cada um com a tela, o nome do alvo (o das mensagens: o aria-label, o texto ou o
 * placeholder) e o motivo. Hoje nenhum: todo alvo das telas do iPhone tem a área de 44 px (as regras do app.css, no fim).
 */
const SEM_44: Array<{ tela: string; alvo: string; porque: string }> = [];

/** Abre uma tela do iPhone e devolve a parte dela que tem os alvos (a página, um diálogo aberto ou o menu aberto). */
type AbrirTela = (page: Page, tamanho: TamanhoIphone) => Promise<Locator>;

function botao(page: Page, nome: string): Locator {
  return page.getByRole('button', { name: nome, exact: true });
}

async function abrirMenu(page: Page, tamanho: TamanhoIphone): Promise<void> {
  await abrirIos(page, 'principal', tamanho);
  await botao(page, 'Menu').click();
  await expect(page.getByRole('menu', { name: 'Menu' })).toBeVisible();
}

async function abrirContatos(page: Page): Promise<void> {
  await page.getByRole('navigation', { name: 'Seções' }).getByRole('button', { name: 'Contatos', exact: true }).click();
  await expect(page.getByRole('main', { name: 'Contatos' })).toBeVisible();
}

/** (iPhone 1.0) O iPhone ligado ao chat de uma empresa nova do servidor de teste, como a Recepção (2001). */
async function ligadoAoChat(page: Page, tamanho: TamanhoIphone): Promise<void> {
  const { codigo } = await novaEmpresa('ACME Comércio Ltda');
  const { chave } = await ligarCelular(codigo, 'iPhone');
  await abrirIos(page, 'chat', tamanho, { parametros: { chat: baseDoChat(), chave, ramal: '2001', nome: 'Recepção' } });
}

/**
 * (iPhone 1.0) O iPhone ligado ao chat, no Teclado, com a `localizacao` de quem manda a posição no expediente (e o que
 * muda por cima): a explicação, o aviso e a seção "Para a localização".
 */
async function comALocalizacao(page: Page, tamanho: TamanhoIphone, mais: Record<string, unknown>): Promise<void> {
  await ligadoAoChat(page, tamanho);
  await page.getByRole('navigation', { name: 'Seções' }).locator('.tab-teclado').click();
  const localizacao = {
    ligada: true,
    manda: true,
    pausada: false,
    expediente: 'de segunda a sexta, das 8:00 às 18:00',
    localizando: false,
    faltaPrecisa: false,
    faltaSempre: false,
    desligadaNoIphone: false,
    explicada: false,
    ...mais,
  };
  await mudarEstado(page, (s) => ({ ...s, localizacao }));
}

/**
 * (iPhone 1.0) O iPhone ligado ao chat como a Recepção (2001), com a Ana Souza (2003) e o Bruno Lima (2005) em PCs: o grupo
 * Comercial, que o iPhone criou (ele cuida do grupo: nos membros, o Tirar e o Pôr pessoas), com uma mensagem do Bruno; e
 * a conversa a dois com a Ana, com um texto, uma foto e um arquivo dela. Na aba Chat, com as duas conversas na lista.
 */
async function noChatComOsColegas(page: Page, tamanho: TamanhoIphone) {
  const { codigo, pessoas } = await empresaComPessoas('ACME Comércio Ltda', [
    { ramal: '2003', nome: 'Ana Souza' },
    { ramal: '2005', nome: 'Bruno Lima' },
  ]);
  const [ana, bruno] = pessoas;
  const { chave } = await ligarCelular(codigo, 'iPhone');
  const iphone = new ApiDeTeste(chave);
  const recepcao = await iphone.entrar('2001', 'Recepção');
  const grupo = await iphone.criarGrupo('Comercial', [ana.pessoa.id, bruno.pessoa.id]);
  await bruno.api.enviarTexto(grupo, 'O pedido da ACME saiu ontem.');
  const dupla = await ana.api.criarDupla(recepcao.id);
  await ana.api.enviarTexto(dupla, 'Bom dia! Segue a foto da vitrine.');
  await ana.api.enviarFoto(dupla, await imagemDaPagina(page, 1200, 900, 'image/png'), 'Vitrine da loja.png', await imagemDaPagina(page, 480, 360));
  await ana.api.enviarArquivo(dupla, Buffer.from('pedido de teste'), 'Pedido 4471.pdf', 'application/pdf');
  await abrirIos(page, 'chat', tamanho, { parametros: { chat: baseDoChat(), chave, ramal: '2001', nome: 'Recepção' } });
  await expect(page.locator('.chat-linha')).toHaveCount(2);
  return { codigo, ana, dupla, grupo };
}

/** (iPhone 1.0) O POST das mensagens de uma conversa no servidor do chat de teste. */
const envios = (conversa: number) => `${baseDoChat()}/api/v1/conversas/${conversa}/mensagens`;

/** (iPhone 1.0) O menu do "+" da lista do chat aberto. */
async function abrirOMaisDoChat(page: Page): Promise<Locator> {
  await botao(page, 'Nova conversa ou novo grupo').click();
  const menu = page.getByRole('menu', { name: 'Nova conversa ou novo grupo' });
  await expect(menu).toBeVisible();
  return menu;
}

async function naLigacao(page: Page, tamanho: TamanhoIphone, cenario: string, abrirPainel?: string): Promise<Locator> {
  await abrirIos(page, cenario, tamanho);
  if (abrirPainel) await botao(page, abrirPainel).click();
  return page.locator('body');
}

const TELAS: Array<[nome: string, abrir: AbrirTela]> = [
  [
    'Entrar',
    async (page, t) => {
      await abrirIos(page, 'entrar', t);
      return page.locator('body');
    },
  ],
  [
    'Editar conta',
    async (page, t) => {
      await abrirMenu(page, t);
      await page.getByRole('menuitem', { name: 'Editar conta' }).click();
      await expect(page.getByRole('heading', { name: 'Editar conta' })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Teclado',
    async (page, t) => {
      await abrirIos(page, 'principal', t);
      // Com uma sugestão da agenda.
      await page.getByRole('textbox', { name: 'Número' }).fill('988');
      await expect(page.locator('.suggest')).toHaveCount(1);
      return page.locator('body');
    },
  ],
  [
    'Recentes',
    async (page, t) => {
      await abrirIos(page, 'recentes', t);
      await expect(page.getByRole('main', { name: 'Recentes' })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Contatos',
    async (page, t) => {
      await abrirIos(page, 'principal', t);
      await abrirContatos(page);
      await expect(page.locator('main li.row').first()).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Contatos sem a permissão',
    async (page, t) => {
      await abrirIos(page, 'principal', t, { agenda: 'negada' });
      await abrirContatos(page);
      await expect(botao(page, 'Permitir')).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Contatos (com a lista da empresa)',
    async (page, t) => {
      await abrirIos(page, 'principal', t);
      await novaListaDaEmpresa(page, LISTA_DA_EMPRESA_DE_EXEMPLO);
      await abrirContatos(page);
      await expect(page.locator('main .filters')).toBeVisible();
      // Os filtros e uma linha da empresa: com a busca, a lista cabe na tela (uma linha cortada pela borda da lista que
      // rola tem a área do toque cortada junto, e é medida inteira quando chega à vista; as da agenda ficam no "Contatos").
      await page.getByRole('searchbox', { name: 'Buscar contato' }).fill('Helena');
      await expect(page.locator('main .etiqueta')).toHaveCount(1);
      return page.locator('body');
    },
  ],
  [
    'Explicação da localização',
    async (page, t) => {
      await comALocalizacao(page, t, {});
      await expect(page.getByRole('button', { name: 'Continuar', exact: true })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Teclado com o aviso da localização',
    async (page, t) => {
      await comALocalizacao(page, t, { explicada: true, faltaSempre: true });
      await expect(page.locator('.aviso-localizacao')).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Chat da empresa (com a localização)',
    async (page, t) => {
      await comALocalizacao(page, t, { explicada: true, faltaPrecisa: true });
      await page.getByRole('button', { name: 'Menu' }).click();
      await page.getByRole('menuitem', { name: 'Configurações' }).click();
      await page.getByRole('button', { name: /^Chat da empresa/ }).click();
      await expect(page.getByRole('region', { name: 'Para a localização' })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'a escolha do número',
    async (page, t) => {
      await abrirIos(page, 'principal', t);
      await abrirContatos(page);
      await botao(page, 'Ligar para Ana Souza').click();
      const dialogo = page.getByRole('dialog', { name: 'Ana Souza' });
      await expect(dialogo).toBeVisible();
      return dialogo;
    },
  ],
  [
    'Configurações',
    async (page, t) => {
      await abrirIos(page, 'configuracoes', t);
      return page.locator('body');
    },
  ],
  [
    'Sobre',
    async (page, t) => {
      await abrirIos(page, 'sobre', t);
      return page.locator('body');
    },
  ],
  [
    'Avisos de licença',
    async (page, t) => {
      await abrirIos(page, 'sobre', t);
      await botao(page, 'Avisos de licença').click();
      await expect(page.getByRole('heading', { name: 'Avisos de licença', level: 1 })).toBeVisible();
      await expect(page.getByRole('region', { name: 'Avisos de licença' })).toContainText('baresip');
      return page.locator('body');
    },
  ],
  [
    'o Menu aberto',
    async (page, t) => {
      await abrirMenu(page, t);
      return page.getByRole('menu', { name: 'Menu' });
    },
  ],
  [
    'a confirmação do Sair',
    async (page, t) => {
      await abrirMenu(page, t);
      await page.getByRole('menuitem', { name: 'Sair' }).click();
      const dialogo = page.getByRole('dialog', { name: 'Sair da conta?' });
      await expect(dialogo).toBeVisible();
      return dialogo;
    },
  ],
  ['a ligação', (page, t) => naLigacao(page, t, 'ligacao')],
  ['o teclado da ligação', (page, t) => naLigacao(page, t, 'ligacao', 'Teclado')],
  ['o Transferir', (page, t) => naLigacao(page, t, 'ligacao', 'Transferir')],
  ['a Nova ligação', (page, t) => naLigacao(page, t, 'ligacao', 'Nova ligação')],
  ['a segunda que toca', (page, t) => naLigacao(page, t, 'ligacao-segunda')],
  ['duas ligações', (page, t) => naLigacao(page, t, 'duas-ligacoes')],
  ['a consulta', (page, t) => naLigacao(page, t, 'consulta')],
  ['a conferência', (page, t) => naLigacao(page, t, 'conferencia')],
  [
    'Chat (convite)',
    async (page, t) => {
      await abrirIos(page, 'chat-desligado', t);
      await expect(page.getByRole('main', { name: 'Chat' }).getByRole('button', { name: 'Ligar ao chat', exact: true })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Chat da empresa',
    async (page, t) => {
      await abrirIos(page, 'chat-desligado', t);
      await page.getByRole('main', { name: 'Chat' }).getByRole('button', { name: 'Ligar ao chat', exact: true }).click();
      await expect(page.getByLabel('Código da empresa', { exact: true })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Chat da empresa (ligado)',
    async (page, t) => {
      await ligadoAoChat(page, t);
      await botao(page, 'Menu').click();
      await page.getByRole('menuitem', { name: 'Configurações' }).click();
      await page.getByRole('button', { name: /^Chat da empresa/ }).click();
      await expect(page.getByText('Para tirar o iPhone do chat, fale com a Starsonic.', { exact: true })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Chat (lista)',
    async (page, t) => {
      const { codigo, ana, dupla } = await noChatComOsColegas(page, t);
      // A faixa do computador novo, com o "×": com os eventos no ar (a mensagem nova chega por eles, ou pela releitura de
      // quando eles ligam), a Recepção entra num PC.
      await ana.api.enviarTexto(dupla, 'Pode me mandar a proposta da ACME?');
      await expect(page.locator('.chat-linha').filter({ hasText: 'Ana Souza' }).locator('.chat-numero')).toHaveText('4');
      const outro = await ligarComputador(codigo, 'RECEPCAO-02');
      await new ApiDeTeste(outro.chave).entrar('2001', 'Recepção');
      await expect(page.getByRole('status').filter({ hasText: 'RECEPCAO-02' })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Chat (o menu do +)',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      return abrirOMaisDoChat(page);
    },
  ],
  [
    'Conversa',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      await abrirAConversa(page, 'Ana Souza');
      await expect(page.getByRole('log', { name: 'Mensagens com Ana Souza' }).locator('.balao-foto img')).toHaveCount(1);
      await escolher(page, [{ name: 'Proposta ACME.pdf', mimeType: 'application/pdf', buffer: Buffer.from('proposta de teste') }]);
      await expect(page.locator('.anexo')).toHaveCount(1);
      return page.locator('body');
    },
  ],
  [
    'Conversa (grupo)',
    async (page, t) => {
      const { grupo } = await noChatComOsColegas(page, t);
      // Um envio que não sai: o "Não enviada" com o "Tentar de novo".
      await page.route(envios(grupo), (rota) => (rota.request().method() === 'POST' ? rota.abort() : rota.continue()));
      await abrirAConversa(page, 'Comercial');
      const campo = page.getByRole('textbox', { name: 'Mensagem para o grupo Comercial' });
      await campo.fill('Confirmei com o cliente agora.');
      await botao(page, 'Enviar').click();
      await expect(page.getByRole('button', { name: 'Tentar de novo' })).toBeVisible();
      return page.locator('body');
    },
  ],
  [
    'Nova conversa',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      await (await abrirOMaisDoChat(page)).getByRole('menuitem', { name: 'Nova conversa' }).click();
      await expect(page.locator('.chat-colegas .chat-pessoa')).toHaveCount(2);
      return page.locator('body');
    },
  ],
  [
    'Novo grupo',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      await (await abrirOMaisDoChat(page)).getByRole('menuitem', { name: 'Novo grupo' }).click();
      await expect(page.locator('.escolher-pessoa')).toHaveCount(2);
      return page.locator('body');
    },
  ],
  [
    'Membros do grupo',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      await abrirAConversa(page, 'Comercial');
      await botao(page, 'Ver os membros do grupo Comercial').click();
      await expect(page.getByRole('heading', { name: 'Membros do grupo', level: 1 })).toBeVisible();
      await expect(page.locator('.membros-lista .chat-pessoa')).toHaveCount(3);
      return page.locator('body');
    },
  ],
  [
    'Foto grande',
    async (page, t) => {
      await noChatComOsColegas(page, t);
      await abrirAConversa(page, 'Ana Souza');
      await page.locator('.balao-foto').click();
      const dialogo = page.getByRole('dialog', { name: 'Vitrine da loja.png' });
      await expect(dialogo.locator('img')).toHaveCount(1);
      return dialogo;
    },
  ],
];

for (const tamanho of TAMANHOS_IPHONE) {
  test.describe(`os alvos de toque no iPhone ${tamanho.largura}×${tamanho.altura}`, () => {
    test.use(noIphone(tamanho));

    for (const [tela, abrir] of TELAS) {
      test(`${tela}: every tap target is at least 44×44 px`, async ({ page }) => {
        const raiz = await abrir(page, tamanho);
        const areas = await medirAreas(await alvosDeToque(raiz));
        expect(areas.length, `${tela}: algum alvo na tela`).toBeGreaterThan(0);
        const isentos = SEM_44.filter((s) => s.tela === tela).map((s) => s.alvo);
        expect(menoresQue44(areas.filter((a) => !isentos.includes(a.nome))), `${tela}: os alvos menores que 44×44 px`).toEqual([]);
        expect(areasQueSeCobrem(areas), `${tela}: as áreas do toque que se cobrem`).toEqual([]);
      });
    }
  });
}
