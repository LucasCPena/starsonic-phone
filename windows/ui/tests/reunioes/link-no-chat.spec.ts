// O link de reunião numa conversa do chat (plano 3b, Task 8): a palavra que é exatamente o link deste chat vira um
// botão que leva à entrada da reunião no app (o caminho do link do app); outros endereços, e a empresa sem as
// reuniões, ficam como texto.
import { expect, test, type Page } from '@playwright/test';
import { esperarComando } from '../helpers';
import { abrirAConversa, abrirNoChat } from '../chat/abrir';
import { baseDoChat, empresaComPessoas, empresaComReunioes } from '../chat/servidor';
import { marcar, meioDiaDeHoje, noRelogioDaPagina, paginaFalsa } from './abrir';

// O CSP da página só deixa falar com o endereço do chat de verdade; o servidor de teste fica no 127.0.0.1:4180.
test.use({ bypassCSP: true });

const EMPRESA = 'ACME Comércio Ltda';
const RECEPCAO = { ramal: '2001', nome: 'Recepção' };
const ANA = { ramal: '2003', nome: 'Ana Souza' };
const PLANEJAMENTO = 'Planejamento de dezembro';

const quadro = (page: Page) => page.locator('iframe[title="Reunião"]');
const campo = (page: Page) => page.getByRole('textbox', { name: 'Entrar com o link de uma reunião' });
const baloes = (page: Page) => page.locator('.balao-texto');

test.afterEach(async ({ page }) => {
  await page.unrouteAll({ behavior: 'ignoreErrors' });
});

test('o link de reunião numa conversa leva à entrada no app', async ({ page }) => {
  const { pessoas } = await empresaComReunioes(EMPRESA, [RECEPCAO, ANA]);
  const [eu, ana] = pessoas;
  const criada = await marcar(eu.api, noRelogioDaPagina(0, 14, 0), PLANEJAMENTO);
  const link = `${baseDoChat()}/r/${criada.codigo}`;
  const conversa = await ana.api.criarDupla(eu.pessoa.id);
  await ana.api.enviarTexto(conversa, `Reunião às 14h: ${link}`);
  const pagina = await paginaFalsa(page, criada.codigo);
  let passes = 0;
  await page.route(
    (url) => url.pathname.endsWith('/passe'),
    (rota) => {
      passes += 1;
      return rota.continue();
    },
  );
  await page.clock.setFixedTime(meioDiaDeHoje());
  await abrirNoChat(page, { chave: eu.chave, ...RECEPCAO });
  await expect(page.locator('nav.nav button.tab-reunioes')).toBeVisible();
  await page.getByRole('navigation', { name: 'Seções' }).locator('.tab-chat').click();
  await abrirAConversa(page, ANA.nome);
  // O texto do balão segue inteiro; o link é um botão com o texto do próprio link.
  await expect(baloes(page)).toHaveText(`Reunião às 14h: ${link}`);
  const botao = page.getByRole('button', { name: link, exact: true });
  await expect(botao).toHaveCount(1);
  await botao.click();
  // A aba Reuniões, o link no campo, o POST do passe e a vista; o navegador nunca abre.
  await expect(page.getByRole('heading', { name: 'Reuniões', level: 1 })).toBeVisible();
  await esperarComando(page, { cmd: 'videoWindow', modo: 'grande', fixo: true });
  await expect(quadro(page)).toHaveAttribute('src', link);
  await expect.poll(async () => (await pagina.recebidas()).length).toBe(1);
  expect(passes).toBe(1);
  await expect(campo(page)).toHaveValue('');
  expect(page.url()).not.toContain('#');
});

test('outros endereços numa conversa continuam texto', async ({ page }) => {
  const { pessoas } = await empresaComReunioes(EMPRESA, [RECEPCAO, ANA]);
  const [eu, ana] = pessoas;
  const link = `${baseDoChat()}/r/abcdefghjk`;
  const textos = [
    'https://outro.exemplo.test/r/abcdefghjk',
    `${baseDoChat()}/r/abcdefghj`,
    `${link}?x=1`,
    `${link}.`,
    'https://exemplo.test/ajuda',
  ];
  const conversa = await ana.api.criarDupla(eu.pessoa.id);
  for (const t of textos) await ana.api.enviarTexto(conversa, t);
  await abrirNoChat(page, { chave: eu.chave, ...RECEPCAO });
  await expect(page.locator('nav.nav button.tab-reunioes')).toBeVisible();
  await page.getByRole('navigation', { name: 'Seções' }).locator('.tab-chat').click();
  await abrirAConversa(page, ANA.nome);
  await expect(baloes(page)).toHaveText(textos);
  await expect(page.locator('.balao-texto a, .balao-texto button')).toHaveCount(0);
});

test('sem as reuniões na empresa, o link continua texto', async ({ page }) => {
  const { pessoas } = await empresaComPessoas(EMPRESA, [RECEPCAO, ANA]);
  const [eu, ana] = pessoas;
  const link = `${baseDoChat()}/r/abcdefghjk`;
  const conversa = await ana.api.criarDupla(eu.pessoa.id);
  await ana.api.enviarTexto(conversa, `Reunião: ${link}`);
  await abrirNoChat(page, { chave: eu.chave, ...RECEPCAO });
  await expect(page.locator('nav.nav button.tab-reunioes')).toHaveCount(0);
  await page.getByRole('navigation', { name: 'Seções' }).locator('.tab-chat').click();
  await abrirAConversa(page, ANA.nome);
  await expect(baloes(page)).toHaveText(`Reunião: ${link}`);
  await expect(page.locator('.balao-texto a, .balao-texto button')).toHaveCount(0);
});
