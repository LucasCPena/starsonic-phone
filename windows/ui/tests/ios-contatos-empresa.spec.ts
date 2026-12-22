// A aba Contatos do iPhone com a lista da empresa (spec das telas novas do iPhone, 4.4), contra a ponte falsa no modo
// iPhone, com a agenda de exemplo: os filtros Todos, Meus e Empresa (os do PC e do Android), só com a lista; o Todos com
// as duas listas juntas na ordem do português, com a etiqueta "Empresa" e sem o da empresa repetido (o mesmo nome e os
// mesmos dígitos de um número da agenda: fica o da agenda); a busca pelo nome e pelos dígitos nas duas, sem a
// observação; o ligar de uma linha da empresa; a aba sem a permissão dos contatos, com a lista; o filtro que volta ao
// Todos quando a lista sai; as sugestões da ligação, só com a agenda; e a foto `contatos-empresa`, com o axe e a área
// segura. A lista chega como o núcleo a manda (a contatosEmpresa e o estado com a `empresa` "ok"), pelo empurrar. A lista
// grande (Review Focus 5) fica em ios-contatos-lista-grande.spec.ts.
import { expect, test, type Locator, type Page } from '@playwright/test';
import { comandos, esperarComando } from './helpers';
import {
  abrirIos,
  capturarIos,
  dentroDaAreaSegura,
  LISTA_DA_EMPRESA_DE_EXEMPLO,
  noIphone,
  novaListaDaEmpresa,
  semListaDaEmpresa,
  semViolacoesSerias,
  TAMANHOS_IPHONE,
} from './ios-helpers';

const IPHONE = TAMANHOS_IPHONE[1];
const AGENDA_EM_ORDEM = ['Ana Souza', 'Ângela Prado', 'Beatriz Ramos', 'Cecília Duarte', 'Élcio Matos', 'Íris Lopes', 'Otávio Nunes', 'Portaria'];
/** O Todos: as duas listas na ordem do português, a da agenda antes no empate; a Ana Souza da empresa (a mesma da agenda) fica de fora. */
const TODOS: Array<[nome: string, daEmpresa: boolean]> = [
  ['Ana Souza', false],
  ['Ângela Prado', false],
  ['Beatriz Ramos', false],
  ['Bruno Lima', true],
  ['Cecília Duarte', false],
  ['Élcio Matos', false],
  ['Élcio Matos', true],
  ['Helena Costa', true],
  ['Igor Mendes', true],
  ['Íris Lopes', false],
  ['Otávio Nunes', false],
  ['Portaria', false],
];
const AVISO = 'Permita o acesso aos contatos para ligar pelo nome.';

const nomes = (page: Page): Locator => page.locator('main li.row .row-title');
const filtro = (page: Page, nome: string): Locator => page.locator('main .filters').getByRole('button', { name: nome, exact: true });
const busca = (page: Page): Locator => page.getByRole('searchbox', { name: 'Buscar contato' });
/** A linha da empresa de um contato (a que tem a etiqueta). */
const daEmpresa = (page: Page, nome: string): Locator =>
  page.locator('main li.row').filter({ has: page.locator('.etiqueta') }).filter({ has: page.locator('.row-title').getByText(nome, { exact: true }) });

/** Abre a aba Contatos pela navegação de baixo. */
async function abrirContatos(page: Page): Promise<void> {
  await page.getByRole('navigation', { name: 'Seções' }).getByRole('button', { name: 'Contatos', exact: true }).click();
  await expect(page.getByRole('main', { name: 'Contatos' })).toBeVisible();
}

/** O iPhone com a agenda de exemplo e a lista da empresa de exemplo, na aba Contatos. */
async function comALista(page: Page, opcoes: { agenda?: 'negada' } = {}): Promise<void> {
  await abrirIos(page, 'principal', IPHONE, opcoes);
  await novaListaDaEmpresa(page, LISTA_DA_EMPRESA_DE_EXEMPLO);
  await abrirContatos(page);
}

test.describe('Contatos com a lista da empresa', () => {
  test.use(noIphone(IPHONE));

  test('without the company list the tab stays as before', async ({ page }) => {
    await abrirIos(page, 'principal', IPHONE);
    await abrirContatos(page);
    await expect(nomes(page)).toHaveText(AGENDA_EM_ORDEM);
    await expect(page.locator('main .filters')).toHaveCount(0);
    await expect(page.locator('main .etiqueta')).toHaveCount(0);
  });

  test('Todos merges the agenda and the company list in order, with the Empresa tag, without the duplicate', async ({ page }) => {
    await comALista(page);
    await expect(page.locator('main .filters button')).toHaveText(['Todos', 'Meus', 'Empresa']);
    await expect(filtro(page, 'Todos')).toHaveAttribute('aria-pressed', 'true');
    await expect(nomes(page)).toHaveText(TODOS.map(([nome]) => nome));
    const etiquetas = await page.locator('main li.row').evaluateAll((linhas) => linhas.map((l) => l.querySelector('.etiqueta')?.textContent ?? null));
    expect(etiquetas).toEqual(TODOS.map(([, empresa]) => (empresa ? 'Empresa' : null)));
    await expect(page.locator('main h2.group')).toHaveText(['A', 'B', 'C', 'E', 'H', 'I', 'O', 'P']);
    // A Ana Souza da empresa (o ramal 2003, que a da agenda também tem) não aparece no Todos.
    await expect(daEmpresa(page, 'Ana Souza')).toHaveCount(0);
    // O número da linha da empresa, com a observação.
    await expect(daEmpresa(page, 'Bruno Lima').locator('.row-sub')).toHaveText('Ramal 3005');
    await expect(daEmpresa(page, 'Élcio Matos').locator('.row-sub')).toHaveText('Ramal 3010 · Compras');
    await expect(daEmpresa(page, 'Helena Costa').locator('.row-sub')).toHaveText('11911112222 · Financeiro');
    await expect(daEmpresa(page, 'Igor Mendes').locator('.row-sub')).toHaveText('11933334444');
    await expect(daEmpresa(page, 'Helena Costa').locator('.avatar')).toHaveText('HC');
  });

  test('Meus is the agenda and Empresa is the whole company list', async ({ page }) => {
    await comALista(page);
    await filtro(page, 'Meus').click();
    await expect(filtro(page, 'Meus')).toHaveAttribute('aria-pressed', 'true');
    await expect(nomes(page)).toHaveText(AGENDA_EM_ORDEM);
    await expect(page.locator('main .etiqueta')).toHaveCount(0);
    await filtro(page, 'Empresa').click();
    await expect(nomes(page)).toHaveText(['Ana Souza', 'Bruno Lima', 'Élcio Matos', 'Helena Costa', 'Igor Mendes']);
    await expect(page.locator('main .etiqueta')).toHaveCount(5);
    await expect(daEmpresa(page, 'Ana Souza').locator('.row-sub')).toHaveText('Ramal 2003 · Comercial');

    // As listas vazias: a agenda sem contatos (o Todos e o Meus) e a empresa sem contatos (o Empresa).
    await novaListaDaEmpresa(page, []);
    await expect(page.locator('main .empty')).toHaveText('Nenhum contato da empresa.');
    await page.evaluate(() => {
      const fake = (window as unknown as { __fake: { state(): Record<string, any>; push(m: unknown): void } }).__fake;
      const s = fake.state();
      const vez = s.agenda.vez + 1;
      fake.push({ v: 1, type: 'agenda', vez, contatos: [] });
      fake.push({ v: 1, type: 'state', state: { ...s, agenda: { ...s.agenda, vez, quantos: 0 } } });
    });
    await filtro(page, 'Meus').click();
    await expect(page.locator('main .empty')).toHaveText('Nenhum contato com número no iPhone.');
    await filtro(page, 'Todos').click();
    await expect(page.locator('main .empty')).toHaveText('Nenhum contato com número no iPhone.');
  });

  test('the search finds the name or the digits in both, not the observation', async ({ page }) => {
    await comALista(page);
    await busca(page).fill('hel');
    await expect(nomes(page)).toHaveText(['Helena Costa']);
    await busca(page).fill('3005');
    await expect(nomes(page)).toHaveText(['Bruno Lima']);
    await busca(page).fill('élcio');
    await expect(nomes(page)).toHaveText(['Élcio Matos', 'Élcio Matos']);
    await busca(page).fill('Financeiro');
    await expect(nomes(page)).toHaveCount(0);
    await expect(page.locator('main .empty')).toHaveText('Nenhum contato encontrado.');
    // No Empresa, a mesma busca: a Ana Souza da empresa pelo ramal.
    await filtro(page, 'Empresa').click();
    await busca(page).fill('2003');
    await expect(nomes(page)).toHaveText(['Ana Souza']);
    await expect(page.locator('main .etiqueta')).toHaveCount(1);
  });

  test('a company row calls its number', async ({ page }) => {
    await comALista(page);
    await daEmpresa(page, 'Helena Costa').locator('.row-hit').click();
    await esperarComando(page, { cmd: 'dial', numero: '11911112222', contato: true });
    await daEmpresa(page, 'Helena Costa').getByRole('button', { name: 'Ligar para Helena Costa', exact: true }).click();
    await expect.poll(async () => (await comandos(page)).filter((c) => c.cmd === 'dial')).toEqual([
      { v: 1, cmd: 'dial', numero: '11911112222', contato: true },
      { v: 1, cmd: 'dial', numero: '11911112222', contato: true },
    ]);
    await expect(page.getByRole('dialog')).toHaveCount(0);
  });

  test('without the contacts permission the company list still shows', async ({ page }) => {
    await comALista(page, { agenda: 'negada' });
    const aviso = page.locator('main .agenda-permissao');
    const permitir = page.getByRole('button', { name: 'Permitir', exact: true });
    const daLista = ['Ana Souza', 'Bruno Lima', 'Élcio Matos', 'Helena Costa', 'Igor Mendes'];
    // O Todos: o aviso numa linha, com o Permitir, em cima da lista da empresa (inteira: sem a agenda, nada se repete).
    await expect(aviso).toContainText(AVISO);
    await expect(aviso.getByRole('button', { name: 'Permitir', exact: true })).toBeVisible();
    await expect(nomes(page)).toHaveText(daLista);
    // O Meus: só o aviso, com o Permitir.
    await filtro(page, 'Meus').click();
    await expect(page.getByText(AVISO, { exact: true })).toBeVisible();
    await expect(permitir).toHaveCount(1);
    await expect(nomes(page)).toHaveCount(0);
    await expect(page.locator('main .empty')).toHaveCount(0);
    // O Empresa: a lista, sem o aviso.
    await filtro(page, 'Empresa').click();
    await expect(nomes(page)).toHaveText(daLista);
    await expect(page.getByText(AVISO, { exact: true })).toHaveCount(0);
    // O Permitir do Todos: o allowContacts, e a agenda que chega (a ponte falsa dá a permissão) entra no Todos.
    await filtro(page, 'Todos').click();
    await aviso.getByRole('button', { name: 'Permitir', exact: true }).click();
    await esperarComando(page, { cmd: 'allowContacts' });
    await expect(aviso).toHaveCount(0);
    await expect(nomes(page)).toHaveText(TODOS.map(([nome]) => nome));
  });

  test('the filter goes back to Todos when the list goes away', async ({ page }) => {
    await comALista(page);
    await filtro(page, 'Empresa').click();
    await expect(page.locator('main .etiqueta')).toHaveCount(5);
    // A lista sai: a aba sem os filtros, só com a agenda.
    await semListaDaEmpresa(page);
    await expect(page.locator('main .filters')).toHaveCount(0);
    await expect(nomes(page)).toHaveText(AGENDA_EM_ORDEM);
    // Uma lista nova: o Todos.
    await novaListaDaEmpresa(page, LISTA_DA_EMPRESA_DE_EXEMPLO);
    await expect(filtro(page, 'Todos')).toHaveAttribute('aria-pressed', 'true');
    await expect(nomes(page)).toHaveText(TODOS.map(([nome]) => nome));
  });

  test('the call panels on the iPhone suggest only the agenda', async ({ page }) => {
    await abrirIos(page, 'ligacao', IPHONE);
    await novaListaDaEmpresa(page, LISTA_DA_EMPRESA_DE_EXEMPLO);
    await page.getByRole('button', { name: 'Transferir', exact: true }).click();
    const numero = page.getByLabel('Número para transferir', { exact: true });
    // O número do iPhone só aceita dígitos: os do celular da Helena Costa (da empresa) não sugerem nada...
    await numero.fill('1191111');
    await expect(numero).toHaveValue('1191111');
    await expect(page.locator('.call-suggest')).toHaveCount(0);
    // ...e os do celular da Ana Souza (da agenda) sugerem a da agenda.
    await numero.fill('988');
    await expect(page.locator('.call-suggest .row-title')).toHaveText(['Ana Souza']);
  });
});

for (const tamanho of TAMANHOS_IPHONE) {
  for (const tema of ['light', 'dark'] as const) {
    test.describe(`Contatos com a lista da empresa em ${tamanho.largura}×${tamanho.altura} (${tema})`, () => {
      test.use({ ...noIphone(tamanho), colorScheme: tema });

      test('Contatos with the company list keeps the safe area and passes axe', async ({ page }) => {
        await abrirIos(page, 'principal', tamanho);
        await novaListaDaEmpresa(page, LISTA_DA_EMPRESA_DE_EXEMPLO);
        await abrirContatos(page);
        await expect(nomes(page)).toHaveCount(TODOS.length);
        await dentroDaAreaSegura(page, ['.brand', 'main label.search', 'main .filters', '.nav']);
        await semViolacoesSerias(page);
        await capturarIos(page, 'contatos-empresa', tamanho, tema);
      });
    });
  }
}
