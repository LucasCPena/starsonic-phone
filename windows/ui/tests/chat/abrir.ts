// Abre a interface com a ponte falsa ligada ao servidor do chat de teste (servidor.ts): o `chat=` troca o endereço do
// chat (só com a ponte falsa), a `chave` é a que o C++ de mentira guarda (sem ela, o computador fica fora do chat), e o
// `ramal` e o `nome` são os da conta em uso. O `extra` vai como mais parâmetros (o `plataforma=ios`, o `computador`).
// (Task 6) A página conta os WebSockets abertos (o esperarOsEventos espera os eventos do chat no ar), o
// abrirAConversa abre uma conversa pela linha dela na lista, e o pararORelogio deixa o relógio só com o runFor.
// (iPhone 1.0) O eventosPelaRota derruba os eventos e os deixa voltar, o semSorteio põe cada espera na da tabela, e o
// eventosNoAr conta os WebSockets abertos agora.
import { expect, type Page, type WebSocketRoute } from '@playwright/test';
import { baseDoChat } from './servidor';

/** As páginas que já contam os WebSockets abertos (o script vale para cada abertura da página). */
const vigiadas = new WeakSet<Page>();

/**
 * Conta os WebSockets abertos da página (o window.__eventosNoAr). Vai antes de a página abrir; com o
 * page.routeWebSocket (sem-conexao.spec.ts), depois dele: assim conta também o WebSocket da rota.
 */
async function vigiarOsEventos(page: Page): Promise<void> {
  if (vigiadas.has(page)) return;
  vigiadas.add(page);
  await page.addInitScript(() => {
    const w = window as unknown as { __eventosNoAr?: number };
    if (w.__eventosNoAr !== undefined) return;
    w.__eventosNoAr = 0;
    const Base = window.WebSocket;
    window.WebSocket = class extends Base {
      constructor(endereco: string | URL, protocolos?: string | string[]) {
        super(endereco, protocolos);
        let aberto = false;
        this.addEventListener('open', () => {
          aberto = true;
          w.__eventosNoAr! += 1;
        });
        this.addEventListener('close', () => {
          if (aberto) w.__eventosNoAr! -= 1;
          aberto = false;
        });
      }
    };
  });
}

export async function abrirNoChat(
  page: Page,
  o: {
    chave: string;
    ramal: string;
    nome: string;
    empresa?: string;
    cenario?: 'chat' | 'chat-desligado' | 'chat-sem-conta' | 'chat-duas-contas' | 'mapa';
    extra?: Record<string, string>;
  },
): Promise<void> {
  const parametros = new URLSearchParams({ fake: o.cenario ?? 'chat', chat: baseDoChat(), chave: o.chave, ramal: o.ramal, nome: o.nome });
  if (o.empresa !== undefined) parametros.set('empresa', o.empresa);
  for (const [nome, valor] of Object.entries(o.extra ?? {})) parametros.set(nome, valor);
  await vigiarOsEventos(page);
  await page.goto(`/index.html?${parametros}`);
  await expect(page.locator('body[data-pronto]')).toHaveCount(1);
}

/**
 * Os eventos do chat no ar: um WebSocket da página aberto. O servidor põe o computador no hub antes de aceitar a
 * conexão (chat-servidor/internal/api/eventos.go): uma mensagem mandada daqui em diante chega pelo evento.
 */
export async function esperarOsEventos(page: Page): Promise<void> {
  await expect.poll(() => page.evaluate(() => (window as unknown as { __eventosNoAr?: number }).__eventosNoAr ?? 0)).toBe(1);
}

/**
 * O relógio da página parado (depois do page.clock.install e de a página abrir): daqui em diante, ele só anda pelo
 * runFor. Com ele parado, nenhum prazo de um pedido (os 20 s do api.ts) passa sozinho, numa máquina lenta.
 */
export async function pararORelogio(page: Page): Promise<void> {
  await page.clock.pauseAt((await page.evaluate(() => Date.now())) + 1000);
}

/**
 * O chat acabou de entrar: à vista o título "Nenhuma conversa ainda" ou a busca "Procurar conversa", que só existem
 * com o chat dentro (a situação `pronto` do src/chat/telas/Lista.tsx). Um teste que abre o "+" espera por aqui antes
 * (o abrirOMais já espera): é o que garante a lista pronta. A lista não é mais recriada quando o chat acaba de entrar
 * (a chave dela no main.tsx só muda com outra pessoa), então a espera já não é por causa do menu.
 */
export async function chatDentro(page: Page): Promise<void> {
  const vazia = page.getByRole('heading', { name: 'Nenhuma conversa ainda' });
  await expect(vazia.or(page.getByRole('searchbox', { name: 'Procurar conversa' }))).toBeVisible();
}

/** Abre o menu do "+" da lista do chat, com o chat já dentro (o chatDentro diz por quê). */
export async function abrirOMais(page: Page): Promise<void> {
  await chatDentro(page);
  await page.getByRole('button', { name: 'Nova conversa ou novo grupo' }).click();
}

/** O texto inteiro, sem mais nada antes ou depois. */
export function exato(texto: string): RegExp {
  return new RegExp(`^${texto.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`);
}

/** Abre a conversa pela linha dela na lista da aba Chat (o nome como a lista mostra). */
export async function abrirAConversa(page: Page, nome: string): Promise<void> {
  await page.locator('.chat-linha').filter({ has: page.locator('.chat-nome', { hasText: exato(nome) }) }).click();
}

/** (iPhone 1.0) Os WebSockets da página abertos agora (o window.__eventosNoAr do abrirNoChat). */
export const eventosNoAr = (page: Page): Promise<number> =>
  page.evaluate(() => (window as unknown as { __eventosNoAr?: number }).__eventosNoAr ?? 0);

/**
 * (iPhone 1.0) O fator aleatório das esperas em 1 (0,5 + 0,5): a primeira nova tentativa dos eventos sai 1 s depois da
 * queda. Vai antes de a página abrir.
 */
export async function semSorteio(page: Page): Promise<void> {
  await page.addInitScript(() => {
    Math.random = () => 0.5;
  });
}

/**
 * (iPhone 1.0) Os eventos pela rota (antes de a página abrir): cada WebSocket passa até o servidor de verdade, até o
 * derrubar, que fecha os que estão no ar e recusa os próximos, até o voltar.
 */
export async function eventosPelaRota(page: Page): Promise<{ derrubar(): Promise<void>; voltar(): void }> {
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
