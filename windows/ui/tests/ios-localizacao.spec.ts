// A localização na interface do iPhone (spec das telas novas do iPhone, 4.5, 6.2 e 16), contra a ponte falsa no modo
// iPhone, ligada ao chat com a chave de um celular do servidor de teste (uma chave inventada não serve: o cliente do chat a
// usaria, o servidor responderia 401, e o iPhone sairia do chat). A `localizacao` do estado vem pelo mudarEstado, como o
// núcleo a manda: a segunda linha do Chat da empresa (o expediente, ou a pausa), a explicação que toma a tela principal uma
// vez por pessoa (e nunca cobre as Configurações, uma tela do chat ou a ligação; Review Focus 2; sem a confirmação do
// núcleo, ela sai 5 s depois do Continuar), o aviso do alto da tela com o primeiro que falta, e a seção "Para a
// localização", com as fotos, o axe e a área segura nos tamanhos e nos temas.
import { expect, test, type Page } from '@playwright/test';
import { baseDoChat, ligarCelular, novaEmpresa } from './chat/servidor';
import { comandos, depoisDoQueChegou, esperarComando, mudarEstado } from './helpers';
import { SEM_VIDEO } from '../src/video/estado';
import { abrirIos, capturarIos, dentroDaAreaSegura, noIphone, semViolacoesSerias, TAMANHOS_IPHONE, type TamanhoIphone } from './ios-helpers';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const IPHONE = TAMANHOS_IPHONE[1];
const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const EXPEDIENTE = 'de segunda a sexta, das 8:00 às 18:00';
const LIGADO = 'Ligado ao chat da ACME Comércio Ltda.';
const NO_EXPEDIENTE = `Localização no expediente: ${EXPEDIENTE}.`;
const TITULO = 'A sua empresa ligou a localização';
const ITENS = [
  `No expediente, ${EXPEDIENTE}, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.`,
  'Os gerentes da ACME Comércio Ltda veem a posição num mapa, no PC.',
  'Fora do expediente, o iPhone não manda nada.',
  'A Starsonic guarda só a última posição e a apaga no fim do expediente.',
  'Se você fechar o app de vez, arrastando para cima na lista de apps abertos, a localização para até você abrir o app de novo.',
];
const PEDIDO = 'Para isso, o iPhone vai pedir a sua permissão duas vezes: permita durante o uso do app e, depois, "Sempre".';
const AVISO_DESLIGADA = 'Ligue a localização do iPhone para mandar a posição no expediente.';
const AVISO_PRECISA = 'Permita a localização precisa para mandar a posição no expediente.';
const AVISO_SEMPRE = 'Permita a localização "Sempre" para mandar a posição com o app fora da tela.';

/** A `localizacao` de fábrica do núcleo: tudo desligado e o expediente vazio. */
const DE_FABRICA = {
  ligada: false,
  manda: false,
  pausada: false,
  expediente: '',
  localizando: false,
  faltaPrecisa: false,
  faltaSempre: false,
  desligadaNoIphone: false,
  explicada: false,
};
type Localizacao = typeof DE_FABRICA;
/** A pessoa que manda a posição no expediente. */
const MANDA: Partial<Localizacao> = { ligada: true, manda: true, expediente: EXPEDIENTE };

const nav = (page: Page) => page.getByRole('navigation', { name: 'Seções' });
const explicacao = (page: Page) => page.getByRole('main', { name: TITULO });
const aviso = (page: Page) => page.locator('.aviso-localizacao');
const itemDoChat = (page: Page) => page.getByRole('button', { name: /^Chat da empresa/ });
const linhasDaTela = (page: Page) => page.locator('.chat-empresa-linhas .chat-empresa-linha');
const secao = (page: Page) => page.getByRole('region', { name: 'Para a localização' });
const vezes = async (page: Page, cmd: string) => (await comandos(page)).filter((c) => c.cmd === cmd).length;

/** O iPhone ligado ao chat de uma empresa nova (a ponte falsa a chama de ACME Comércio Ltda), no Teclado. */
async function ligadoAoChat(page: Page, tamanho: TamanhoIphone = IPHONE): Promise<void> {
  const { codigo } = await novaEmpresa('ACME Comércio Ltda');
  const { chave } = await ligarCelular(codigo, 'iPhone');
  await abrirIos(page, 'chat', tamanho, { parametros: { chat: baseDoChat(), chave, ...RECEPCAO } });
  await nav(page).locator('.tab-teclado').click();
  await expect(page.getByRole('main', { name: 'Teclado' })).toBeVisible();
}

/** O estado com a `localizacao` de fábrica e o que muda por cima. */
async function comALocalizacao(page: Page, l: Partial<Localizacao>): Promise<void> {
  await mudarEstado(page, (s) => ({ ...s, localizacao: { ...DE_FABRICA, ...l } }));
}

/** Menu → Configurações. */
async function abrirConfiguracoes(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Menu' }).click();
  await page.getByRole('menuitem', { name: 'Configurações' }).click();
  await expect(page.getByRole('heading', { name: 'Configurações' })).toBeVisible();
}

/** Menu → Configurações → Chat da empresa. */
async function abrirChatDaEmpresa(page: Page): Promise<void> {
  await abrirConfiguracoes(page);
  await itemDoChat(page).click();
  await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
}

test.describe('a localização no iPhone', () => {
  test.use(noIphone(IPHONE));

  test('the Chat da empresa lines carry the location of the person', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, { ...MANDA, explicada: true });
    await abrirConfiguracoes(page);
    await expect(itemDoChat(page).locator('.row-sub')).toHaveText([LIGADO, NO_EXPEDIENTE]);
    await itemDoChat(page).click();
    await expect(linhasDaTela(page)).toHaveText([LIGADO, NO_EXPEDIENTE]);
    // A pausa do gerente vem no lugar do expediente.
    await comALocalizacao(page, { ...MANDA, pausada: true, explicada: true });
    await expect(linhasDaTela(page)).toHaveText([LIGADO, 'Localização pausada pela empresa.']);
    // Sem a marca, sem a localização da empresa ou sem o expediente: só a primeira.
    for (const l of [{ ...MANDA, manda: false }, { ...MANDA, ligada: false }, { ...MANDA, expediente: '' }]) {
      await comALocalizacao(page, { ...l, explicada: true });
      await expect(linhasDaTela(page)).toHaveText([LIGADO]);
    }
  });

  test('the explanation comes once on the main screen when the person sends the position', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, MANDA);
    // A explicação toma a tela: sem o cabeçalho e sem as abas.
    await expect(explicacao(page)).toBeVisible();
    await expect(explicacao(page).getByRole('heading', { name: TITULO, level: 1 })).toBeVisible();
    await expect(page.locator('header.brand')).toHaveCount(0);
    await expect(nav(page)).toHaveCount(0);
    await expect(explicacao(page).locator('li')).toHaveText(ITENS);
    await expect(explicacao(page).getByText(PEDIDO, { exact: true })).toBeVisible();
    // O Continuar manda o locationExplained uma vez (um segundo toque não manda de novo), e a ponte falsa liga a
    // `explicada`: o Teclado volta.
    const continuar = page.getByRole('button', { name: 'Continuar', exact: true });
    await continuar.click();
    await esperarComando(page, { cmd: 'locationExplained' });
    await expect(page.getByRole('main', { name: 'Teclado' })).toBeVisible();
    await expect(explicacao(page)).toHaveCount(0);
    await expect(nav(page)).toBeVisible();
    expect(await vezes(page, 'locationExplained')).toBe(1);
  });

  test('the Continuar of the explanation goes once', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, MANDA);
    // O núcleo lento: o estado com a `explicada` ainda não veio; o Continuar fica desligado depois do primeiro toque.
    await page.evaluate(() => (window as unknown as { __fake: { segurar(): void } }).__fake.segurar());
    const continuar = page.getByRole('button', { name: 'Continuar', exact: true });
    await continuar.click();
    await expect(continuar).toBeDisabled();
    await continuar.click({ force: true });
    expect(await vezes(page, 'locationExplained')).toBe(1);
    await page.evaluate(() => (window as unknown as { __fake: { soltar(): void } }).__fake.soltar());
    await expect(explicacao(page)).toHaveCount(0);
  });

  test('the explanation lets the person through when the core does not confirm the Continuar', async ({ page }) => {
    await page.clock.install();
    await ligadoAoChat(page);
    await comALocalizacao(page, MANDA);
    // O núcleo que não grava a marca (o iPhone sem espaço): o estado com a `explicada` não vem.
    await page.evaluate(() => (window as unknown as { __fake: { segurar(): void } }).__fake.segurar());
    const continuar = page.getByRole('button', { name: 'Continuar', exact: true });
    // O relógio parado desde antes do toque (nenhum quadro é desenhado até o teste avançar o tempo, como num aparelho
    // lento): os 5 s contam do toque, e não de um quadro depois dele.
    await page.clock.pauseAt(await page.evaluate(() => Date.now() + 10));
    await continuar.click();
    await expect(continuar).toBeDisabled();
    // Depois de 5 s sem a `explicada`, a explicação sai mesmo assim, e o Teclado volta.
    await page.clock.fastForward(5_100);
    await expect(explicacao(page)).toHaveCount(0);
    await page.clock.resume();
    await expect(page.getByRole('main', { name: 'Teclado' })).toBeVisible();
    await expect(nav(page)).toBeVisible();
    // Um estado de depois, ainda sem a `explicada`, não a traz de volta para a mesma pessoa.
    await comALocalizacao(page, { ...MANDA, faltaSempre: true });
    await expect(page.getByRole('main', { name: 'Teclado' })).toBeVisible();
    await expect(explicacao(page)).toHaveCount(0);
    expect(await vezes(page, 'locationExplained')).toBe(1);
  });

  test('the explanation without the working hours', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, { ...MANDA, expediente: '' });
    await expect(explicacao(page).locator('li').first()).toHaveText(
      'No expediente, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.',
    );
  });

  test('the explanation never covers Configurações, a chat screen or a call', async ({ page }) => {
    await ligadoAoChat(page);
    // As Configurações e a tela Chat da empresa, abertas antes de a explicação ficar devida, continuam na tela.
    await abrirChatDaEmpresa(page);
    await comALocalizacao(page, MANDA);
    await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
    await expect(explicacao(page)).toHaveCount(0);
    await page.getByRole('button', { name: 'Voltar', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Configurações' })).toBeVisible();
    await expect(explicacao(page)).toHaveCount(0);
    // De volta a uma aba: a explicação.
    await page.getByRole('button', { name: 'Voltar', exact: true }).click();
    await expect(explicacao(page)).toBeVisible();
    // Uma ligação a tira da tela; sem a ligação, ela volta.
    const top = { id: 11, number: '2003', name: 'Ana Souza', incoming: false, phase: 'active', activeSinceMs: Date.now(), held: false, video: SEM_VIDEO };
    await mudarEstado(page, (s) => ({
      ...s,
      ligacao: { top, second: null, secondKind: 'none', muted: false, conference: false, conferenceSinceMs: 0, consulting: false, colleagueActive: false, sala: null },
    }));
    await expect(explicacao(page)).toHaveCount(0);
    await expect(page.locator('.win.call')).toBeVisible();
    await mudarEstado(page, (s) => ({ ...s, ligacao: null }));
    await expect(explicacao(page)).toBeVisible();
  });

  test('the explanation comes again for another person', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, MANDA);
    await page.getByRole('button', { name: 'Continuar', exact: true }).click();
    await expect(page.getByRole('main', { name: 'Teclado' })).toBeVisible();
    // O Editar para o ramal 2002: o núcleo manda o estado da outra pessoa com a `explicada` falsa.
    await mudarEstado(page, (s) => ({
      ...s,
      conta: { ...s.conta, ramal: '2002', nome: 'Caixa 2' },
      localizacao: { ...DE_FABRICA, ...MANDA, explicada: false },
    }));
    await expect(explicacao(page)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Continuar', exact: true })).toBeEnabled();
  });

  test('the location banner shows the first thing missing and opens the Settings', async ({ page }) => {
    await ligadoAoChat(page);
    const faltas = { faltaPrecisa: true, faltaSempre: true, desligadaNoIphone: true };
    await comALocalizacao(page, { ...MANDA, ...faltas, explicada: true });
    // Embaixo do cabeçalho do Teclado, com o triângulo: com as três faltas, a localização desligada.
    await expect(aviso(page).locator('.aviso-localizacao-texto')).toHaveText(AVISO_DESLIGADA);
    await expect(aviso(page).getByRole('img', { name: 'Atenção' })).toBeVisible();
    const fimDoCabecalho = await page.locator('header.brand').evaluate((e) => e.getBoundingClientRect().bottom);
    expect(await aviso(page).evaluate((e) => e.getBoundingClientRect().top)).toBeGreaterThanOrEqual(fimDoCabecalho - 0.5);
    // Sem a desligada, a precisa; só com a do "Sempre", ela.
    await comALocalizacao(page, { ...MANDA, faltaPrecisa: true, faltaSempre: true, explicada: true });
    await expect(aviso(page).locator('.aviso-localizacao-texto')).toHaveText(AVISO_PRECISA);
    await comALocalizacao(page, { ...MANDA, faltaSempre: true, explicada: true });
    await expect(aviso(page).locator('.aviso-localizacao-texto')).toHaveText(AVISO_SEMPRE);
    // O "Abrir Ajustes" manda o locationSettings; o aviso fica nas outras abas.
    await aviso(page).getByRole('button', { name: 'Abrir Ajustes', exact: true }).click();
    await esperarComando(page, { cmd: 'locationSettings' });
    for (const aba of ['recentes', 'contatos', 'chat']) {
      await nav(page).locator(`.tab-${aba}`).click();
      await expect(aviso(page)).toHaveCount(1);
    }
    // Nas Configurações, não.
    await abrirConfiguracoes(page);
    await expect(aviso(page)).toHaveCount(0);
    await page.getByRole('button', { name: 'Voltar', exact: true }).click();
    await expect(aviso(page)).toHaveCount(1);
    // Sem a `explicada`, sem o `manda` ou sem falta nenhuma, nenhum aviso.
    await comALocalizacao(page, { ...MANDA, faltaSempre: true, manda: false, explicada: true });
    await expect(aviso(page)).toHaveCount(0);
    await comALocalizacao(page, { ...MANDA, explicada: true });
    await expect(aviso(page)).toHaveCount(0);
    await comALocalizacao(page, { ...MANDA, faltaSempre: true });
    await expect(explicacao(page)).toBeVisible();
    await expect(aviso(page)).toHaveCount(0);
  });

  test('Para a localização shows each permission with Abrir Ajustes or Permitida', async ({ page }) => {
    await ligadoAoChat(page);
    await comALocalizacao(page, { ...MANDA, faltaPrecisa: true, explicada: true });
    await abrirChatDaEmpresa(page);
    const precisa = secao(page).locator('.set-row').nth(0);
    const sempre = secao(page).locator('.set-row').nth(1);
    await expect(secao(page).getByRole('heading', { name: 'Para a localização' })).toBeVisible();
    await expect(precisa.locator('.row-title')).toHaveText('Localização precisa');
    await expect(precisa.locator('.row-sub')).toHaveText('Para o mapa mostrar a rua em que o iPhone está.');
    await expect(sempre.locator('.row-title')).toHaveText('Localização "Sempre"');
    await expect(sempre.locator('.row-sub')).toHaveText('Nos Ajustes do iPhone, escolha "Sempre".');
    // Com a falta, o Abrir Ajustes; sem ela, o "Permitida".
    await expect(precisa.getByRole('button', { name: 'Abrir Ajustes', exact: true })).toBeVisible();
    await expect(sempre.getByRole('img', { name: 'Permitida' })).toBeVisible();
    await expect(sempre.getByRole('button')).toHaveCount(0);
    await precisa.getByRole('button', { name: 'Abrir Ajustes', exact: true }).click();
    await esperarComando(page, { cmd: 'locationSettings' });
    await comALocalizacao(page, { ...MANDA, faltaSempre: true, explicada: true });
    await expect(precisa.getByRole('img', { name: 'Permitida' })).toBeVisible();
    await expect(sempre.getByRole('button', { name: 'Abrir Ajustes', exact: true })).toBeVisible();
    // Sem a `explicada` ou sem o `manda`, a seção não aparece.
    await comALocalizacao(page, { ...MANDA, manda: false, explicada: true });
    await expect(secao(page)).toHaveCount(0);
    await comALocalizacao(page, { ...MANDA, faltaSempre: true });
    await expect(page.getByRole('heading', { name: 'Chat da empresa' })).toBeVisible();
    await expect(secao(page)).toHaveCount(0);
    await depoisDoQueChegou(page);
  });
});

for (const tamanho of TAMANHOS_IPHONE) {
  for (const tema of ['light', 'dark'] as const) {
    test.describe(`a localização em ${tamanho.largura}×${tamanho.altura} (${tema})`, () => {
      test.use({ ...noIphone(tamanho), colorScheme: tema });

      test('the location screens keep the safe area and pass axe', async ({ page }) => {
        await ligadoAoChat(page, tamanho);
        // A explicação.
        await comALocalizacao(page, { ...MANDA, faltaSempre: true });
        await expect(explicacao(page)).toBeVisible();
        await dentroDaAreaSegura(page, ['.explicacao-titulo', '.explicacao-continuar']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'explicacao', tamanho, tema);
        // O aviso no Teclado.
        await comALocalizacao(page, { ...MANDA, faltaSempre: true, explicada: true });
        await expect(aviso(page)).toBeVisible();
        await dentroDaAreaSegura(page, ['.brand', '.aviso-localizacao', '.nav']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'aviso-da-localizacao', tamanho, tema);
        // A tela Chat da empresa com a linha do expediente e a seção.
        await abrirChatDaEmpresa(page);
        await expect(secao(page)).toBeVisible();
        await dentroDaAreaSegura(page, ['.bar', '.chat-empresa']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'chat-da-empresa-localizacao', tamanho, tema);
      });
    });
  }
}
