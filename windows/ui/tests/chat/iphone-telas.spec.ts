// As telas do chat no modo iPhone (spec das telas novas do iPhone, 6.2), contra o servidor do chat de teste e a ponte
// falsa no modo iPhone, com a Ana num PC e a Recepção (2001) num iPhone ligado como celular: a lista e a conversa na área
// segura (o gradiente do alto da conversa por baixo da barra de status), com o axe e as fotos; o campo de escrever logo
// acima do teclado do iPhone (Review Focus 4: o visualViewport trocado por um de mentira, que o teste muda); a conversa
// que abre sem o foco no campo, o return do teclado que pula linha (só o Enviar envia), o Enviar que não tira o foco do
// campo e o "×" de um anexo, que só o devolve ao campo que o tinha; a foto grande com o Salvar e o Compartilhar (o chatDownload com a `acao`); o toque num arquivo, pelo núcleo; e o
// clipe, com a escolha do iPhone. As áreas do toque das telas do chat ficam no ios-toque.spec.ts; o foco do Windows ao
// abrir a conversa, no conversa.spec.ts.
import { expect, test, type Page } from '@playwright/test';
import { comandos, esperarComando } from '../helpers';
import { abrirIos, capturarIos, dentroDaAreaSegura, noIphone, semViolacoesSerias, TAMANHOS_IPHONE, type TamanhoIphone } from '../ios-helpers';
import { escolher, imagemDaPagina } from './anexar';
import { ApiDeTeste, baseDoChat, empresaComPessoas, ligarCelular } from './servidor';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const ANA = { ramal: '2003', nome: 'Ana Souza' };
const FOTO = 'Vitrine da loja.png';

const linhaDaAna = (page: Page) => page.locator('.chat-linha').filter({ has: page.locator('.chat-nome', { hasText: 'Ana Souza' }) });
const conversa = (page: Page) => page.getByRole('log', { name: 'Mensagens com Ana Souza' });
const campo = (page: Page) => page.getByRole('textbox', { name: 'Mensagem para Ana Souza' });
const enviar = (page: Page) => page.getByRole('button', { name: 'Enviar', exact: true });
const downloads = async (page: Page) => (await comandos(page)).filter((c) => c.cmd === 'chatDownload');

/**
 * A Ana num PC e a Recepção num iPhone, com uma dupla e uma mensagem da Ana (e, com a `foto`, uma foto dela depois); o
 * iPhone aberto na aba Chat, com a conversa na lista. Devolve a Ana, a dupla e o arquivo da foto.
 */
async function noChatDoIphone(page: Page, tamanho: TamanhoIphone, o: { foto?: boolean } = {}) {
  const { codigo, pessoas } = await empresaComPessoas('ACME Comércio Ltda', [ANA]);
  const [ana] = pessoas;
  const { chave } = await ligarCelular(codigo, 'iPhone');
  const recepcao = await new ApiDeTeste(chave).entrar(RECEPCAO.ramal, RECEPCAO.nome);
  const dupla = await ana.api.criarDupla(recepcao.id);
  await ana.api.enviarTexto(dupla, 'Bom dia! Segue a foto da vitrine.');
  const foto = o.foto
    ? await ana.api.enviarFoto(dupla, await imagemDaPagina(page, 1200, 900, 'image/png'), FOTO, await imagemDaPagina(page, 480, 360))
    : null;
  await abrirIos(page, 'chat', tamanho, { parametros: { chat: baseDoChat(), chave, ...RECEPCAO } });
  await expect(linhaDaAna(page)).toHaveCount(1);
  return { ana, dupla, arquivo: foto?.arquivo ?? '' };
}

/** Abre a conversa com a Ana pela lista. */
async function abrirAConversa(page: Page): Promise<void> {
  await linhaDaAna(page).click();
  await expect(conversa(page)).toBeVisible();
}

/**
 * Troca o window.visualViewport (antes de a página abrir) por um de mentira, com a `height`, o `offsetTop`, o `width` e o
 * `scale` que o teste muda pelo `__areaVisivel(altura, topo)`, que também manda o `resize`.
 */
async function tecladoDeMentira(page: Page): Promise<void> {
  await page.addInitScript(() => {
    const area = new EventTarget() as EventTarget & { height: number; offsetTop: number; offsetLeft: number; width: number; scale: number };
    area.height = window.innerHeight;
    area.width = window.innerWidth;
    area.offsetTop = 0;
    area.offsetLeft = 0;
    area.scale = 1;
    Object.defineProperty(window, 'visualViewport', { configurable: true, get: () => area });
    (window as unknown as { __areaVisivel(altura: number, topo: number): void }).__areaVisivel = (altura, topo) => {
      area.height = altura;
      area.offsetTop = topo;
      area.dispatchEvent(new Event('resize'));
    };
  });
}

const areaVisivel = (page: Page, altura: number, topo: number) =>
  page.evaluate(([a, t]) => (window as unknown as { __areaVisivel(a: number, t: number): void }).__areaVisivel(a, t), [altura, topo]);
const caixa = (page: Page, seletor: string) => page.locator(seletor).evaluate((e) => e.getBoundingClientRect().toJSON() as DOMRect);

for (const tamanho of TAMANHOS_IPHONE) {
  for (const tema of ['light', 'dark'] as const) {
    test.describe(`as telas do chat em ${tamanho.largura}×${tamanho.altura} (${tema})`, () => {
      test.use({ ...noIphone(tamanho), colorScheme: tema });

      test('the chat list and the conversation keep the safe area and pass axe', async ({ page }) => {
        await noChatDoIphone(page, tamanho, { foto: true });
        await expect(linhaDaAna(page).locator('.chat-previa')).toHaveText('Foto');
        await dentroDaAreaSegura(page, ['.brand', '.chat-linha', '.nav']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'chat-lista', tamanho, tema);

        await abrirAConversa(page);
        await expect(conversa(page).locator('.balao-foto img')).toHaveCount(1);
        await dentroDaAreaSegura(page, ['.conversa-topo', '.conversa-log', '.escrever']);
        // O gradiente do alto da conversa começa no alto da tela, por baixo da barra de status (como o do .bar).
        const fundo = await page.locator('.conversa-topo').evaluate((e) => {
          const antes = getComputedStyle(e, '::before');
          return { top: antes.top, imagem: antes.backgroundImage, proprio: getComputedStyle(e).backgroundImage };
        });
        expect(fundo.top).toBe(`${-tamanho.topo}px`);
        expect(fundo.imagem).toContain('gradient');
        expect(fundo.proprio).toBe('none');
        await semViolacoesSerias(page);
        await capturarIos(page, 'conversa', tamanho, tema);

        await conversa(page).locator('.balao-foto').click();
        const dialogo = page.getByRole('dialog', { name: FOTO });
        await expect(dialogo.locator('img')).toHaveCount(1);
        await dentroDaAreaSegura(page, ['dialog[open]']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'foto-grande', tamanho, tema);
      });
    });
  }
}

for (const tamanho of [TAMANHOS_IPHONE[0], TAMANHOS_IPHONE[1]]) {
  test.describe(`o teclado do iPhone em ${tamanho.largura}×${tamanho.altura}`, () => {
    test.use(noIphone(tamanho));

    test('the compose field stays right above the iPhone keyboard', async ({ page }) => {
      await tecladoDeMentira(page);
      await noChatDoIphone(page, tamanho);
      await abrirAConversa(page);
      // O teclado aberto: a área visível de 360 px, no alto e depois rolada 120 px para baixo.
      for (const topo of [0, 120]) {
        await areaVisivel(page, 360, topo);
        await expect(page.locator('html')).toHaveAttribute('data-teclado', '');
        await expect.poll(async () => (await caixa(page, '.escrever')).bottom).toBeCloseTo(topo + 360, 0);
        const topoDaConversa = await caixa(page, '.conversa-topo');
        expect(topoDaConversa.top).toBeGreaterThanOrEqual(topo - 0.5);
        expect(topoDaConversa.bottom).toBeLessThanOrEqual(topo + 360 + 0.5);
      }
      // O teclado fechado: a altura da tela, sem o data-teclado, e o campo no fim da área segura.
      await areaVisivel(page, tamanho.altura, 0);
      await expect(page.locator('html')).not.toHaveAttribute('data-teclado');
      await expect.poll(async () => (await caixa(page, '.escrever')).bottom).toBeCloseTo(tamanho.altura - tamanho.base, 0);
    });
  });
}

test.describe('o chat no iPhone 390×844', () => {
  test.use(noIphone(TAMANHOS_IPHONE[1]));

  test('opening a conversation on the iPhone does not focus the field, and Enviar keeps it', async ({ page }) => {
    const { ana, dupla } = await noChatDoIphone(page, TAMANHOS_IPHONE[1]);
    await abrirAConversa(page);
    // A conversa abre sem o foco no campo (o teclado do iPhone não sobe sozinho).
    await expect(campo(page)).not.toBeFocused();
    // Com o foco no campo, o toque no Enviar manda, e o foco nunca sai do campo (o teclado fica aberto).
    await campo(page).tap();
    await expect(campo(page)).toBeFocused();
    await campo(page).fill('Recebi, obrigada!');
    await campo(page).evaluate((el) => {
      const w = window as unknown as { __saidasDoCampo: number };
      w.__saidasDoCampo = 0;
      el.addEventListener('blur', () => (w.__saidasDoCampo += 1));
    });
    await enviar(page).tap();
    await expect(conversa(page).locator('.balao-meu .balao-texto')).toHaveText(['Recebi, obrigada!']);
    await expect(campo(page)).toBeFocused();
    expect(await page.evaluate(() => (window as unknown as { __saidasDoCampo: number }).__saidasDoCampo)).toBe(0);
    await expect.poll(async () => (await ana.api.mensagens(dupla)).map((m) => m.texto)).toContain('Recebi, obrigada!');
    // Sem o foco no campo, o Enviar de um anexo não o põe lá.
    await escolher(page, [{ name: 'Pedido 4471.txt', mimeType: 'text/plain', buffer: Buffer.from('pedido de teste') }]);
    await expect(page.locator('.anexo .anexo-nome')).toHaveText(['Pedido 4471.txt']);
    await page.evaluate(() => (document.activeElement as HTMLElement | null)?.blur());
    await expect(campo(page)).not.toBeFocused();
    await enviar(page).tap();
    await expect.poll(async () => (await ana.api.mensagens(dupla)).filter((m) => m.arquivo).length).toBe(1);
    await expect(campo(page)).not.toBeFocused();
  });

  test('the return key on the iPhone breaks the line and does not send', async ({ page }) => {
    const { ana, dupla } = await noChatDoIphone(page, TAMANHOS_IPHONE[1]);
    await abrirAConversa(page);
    await campo(page).tap();
    await page.keyboard.type('Linha 1');
    await page.keyboard.press('Enter');
    await page.keyboard.type('Linha 2');
    // O teclado do iPhone pula linha (como o do Android): nada sai.
    await expect(campo(page)).toHaveValue('Linha 1\nLinha 2');
    await expect(conversa(page).locator('.balao-meu')).toHaveCount(0);
    // Só o Enviar envia, com a linha quebrada.
    await enviar(page).tap();
    await expect(conversa(page).locator('.balao-meu')).toHaveCount(1);
    await expect.poll(async () => (await ana.api.mensagens(dupla)).map((m) => m.texto)).toContain('Linha 1\nLinha 2');
    await expect(campo(page)).toHaveValue('');
  });

  test('the × of an attachment on the iPhone gives the focus back only when the field had it', async ({ page }) => {
    await noChatDoIphone(page, TAMANHOS_IPHONE[1]);
    await abrirAConversa(page);
    const anexo = { name: 'Pedido 4471.txt', mimeType: 'text/plain', buffer: Buffer.from('pedido de teste') };
    const tirar = page.getByRole('button', { name: 'Tirar Pedido 4471.txt', exact: true });
    // Com o foco no campo no começo do toque: ele volta ao campo depois do "×".
    await escolher(page, [anexo]);
    await campo(page).tap();
    await tirar.tap();
    await expect(page.locator('.anexo')).toHaveCount(0);
    await expect(campo(page)).toBeFocused();
    // Sem o foco no campo: o "×" não o põe lá (o teclado do iPhone não sobe).
    await escolher(page, [anexo]);
    await page.evaluate(() => (document.activeElement as HTMLElement | null)?.blur());
    await tirar.tap();
    await expect(page.locator('.anexo')).toHaveCount(0);
    await expect(campo(page)).not.toBeFocused();
  });

  test('the big photo on the iPhone saves to Photos and shares', async ({ page }) => {
    const { arquivo } = await noChatDoIphone(page, TAMANHOS_IPHONE[1], { foto: true });
    await abrirAConversa(page);
    await conversa(page).locator('.balao-foto').click();
    const dialogo = page.getByRole('dialog', { name: FOTO });
    // O Fechar, o Compartilhar e o Salvar, sem o Baixar.
    await expect(dialogo.locator('.dialog-actions button')).toHaveText(['Fechar', 'Compartilhar', 'Salvar']);
    await expect(dialogo.getByRole('button', { name: /Baixar/ })).toHaveCount(0);
    await dialogo.getByRole('button', { name: `Salvar ${FOTO} nas Fotos`, exact: true }).click();
    await esperarComando(page, { cmd: 'chatDownload', arquivo, nome: FOTO, acao: 'salvarNasFotos' });
    await dialogo.getByRole('button', { name: `Compartilhar ${FOTO}`, exact: true }).click();
    await esperarComando(page, { cmd: 'chatDownload', arquivo, nome: FOTO, acao: 'compartilhar' });
    expect(await downloads(page)).toHaveLength(2);
  });

  test('a file tap on the iPhone opens it through the core', async ({ page }) => {
    const { ana, dupla } = await noChatDoIphone(page, TAMANHOS_IPHONE[1]);
    await ana.api.enviarArquivo(dupla, Buffer.from('planilha de teste'), 'Pedido 4471.xlsx', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
    await abrirAConversa(page);
    await conversa(page).getByRole('button', { name: /^Abrir Pedido 4471\.xlsx/ }).click();
    await expect.poll(() => downloads(page)).toHaveLength(1);
    const [download] = await downloads(page);
    expect(download).toEqual({ v: 1, cmd: 'chatDownload', arquivo: expect.any(String), nome: 'Pedido 4471.xlsx' });
  });

  test('the clip opens the iPhone picker', async ({ page }) => {
    await noChatDoIphone(page, TAMANHOS_IPHONE[1]);
    await abrirAConversa(page);
    const seletor = page.locator('.escrever input[type="file"]');
    await expect(seletor).toHaveAttribute('multiple', '');
    await expect(seletor).not.toHaveAttribute('accept');
    await expect(seletor).not.toHaveAttribute('capture');
  });
});
