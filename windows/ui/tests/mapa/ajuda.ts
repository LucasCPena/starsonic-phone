// Os ajudantes dos testes do cliente do mapa, no Node, sem página: um ChatCliente de verdade (com a ponte falsa mínima
// que entrega a chave) contra o chat de teste do global-setup, e o MapaCliente em cima dele. Nenhum teste fala com o
// chat de verdade nem com o OpenStreetMap: o servidor de teste devolve a imagem de teste.
import { expect } from '@playwright/test';
import type { Bridge, MessageListener } from '../../src/bridge';
import { ChatCliente } from '../../src/chat/cliente';
import { MapaCliente } from '../../src/mapa/cliente';
import type { VistaMapa } from '../../src/mapa/tipos';
import {
  ApiDeTeste,
  baseDoChat,
  expedienteSempre,
  guardarExpediente,
  idDoComputador,
  ligarCelular,
  ligarComputador,
  ligarLocalizacao,
  marcarMapa,
  marcarManda,
  novaEmpresa,
  type Pessoa,
} from '../chat/servidor';

/** Um pedido que o cliente fez (só o caminho e o cabeçalho de autorização: nada de posição). */
export interface PedidoVisto {
  metodo: string;
  caminho: string;
  autorizacao: string | null;
  status: number;
}

/** Um PC ligado ao chat de teste, com o ChatCliente e o MapaCliente dele. */
export interface PcDeTeste {
  chat: ChatCliente;
  mapa: MapaCliente;
  chave: string;
  pedidos: PedidoVisto[];
  /** As GET /localizacao (a leitura da aba) que já terminaram. */
  leiturasDaAba(): number;
  fechar(): void;
}

const fetchDeVerdade = globalThis.fetch;
let abertos = 0;
const vigias = new Set<(p: PedidoVisto) => void>();
let respostaDasImagens: (() => Response) | null = null;

/** O fetch do Node, vigiado: cada pedido ao chat de teste vira um PedidoVisto, e as imagens podem ser trocadas. */
function vigiar(): void {
  if (abertos++ > 0) return;
  globalThis.fetch = async (entrada: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const url = new URL(typeof entrada === 'string' || entrada instanceof URL ? entrada : entrada.url);
    const doMapa = url.pathname.startsWith('/api/v1/mapa/');
    const r = doMapa && respostaDasImagens ? respostaDasImagens() : await fetchDeVerdade(entrada, init);
    const cab = new Headers(init?.headers);
    const metodo = init?.method ?? 'GET';
    const visto = { metodo, caminho: url.pathname, autorizacao: cab.get('authorization'), status: r.status };
    for (const f of vigias) f(visto);
    return r;
  };
}

function soltar(): void {
  if (--abertos === 0) globalThis.fetch = fetchDeVerdade;
}

/** As imagens do mapa respondem o 503 `mapa` (o servidor de teste nunca falha: a falha é do teste). */
export function falharAsImagens(): void {
  const cabecalhos = { 'content-type': 'application/json' };
  respostaDasImagens = () => new Response(JSON.stringify({ erro: 'mapa' }), { status: 503, headers: cabecalhos });
}

export function imagensNormais(): void {
  respostaDasImagens = null;
}

/** A ponte mínima: só entrega a chave que o ChatCliente pede. */
function ponteFalsa(chave: string, empresa: string): Bridge {
  const ouvintes = new Set<MessageListener>();
  return {
    send(c) {
      if (c.cmd !== 'chatKey') return;
      const msg = { v: 1, type: 'chatChave', chave, empresa } as never;
      queueMicrotask(() => ouvintes.forEach((f) => f(msg)));
    },
    subscribe(f) {
      ouvintes.add(f);
      return () => ouvintes.delete(f);
    },
    available: true,
    initialView: undefined,
    onVersionMismatch: () => {},
    subscribeBuffers: () => () => {},
    releaseBuffer: () => {},
  };
}

/** Liga o PC (com a pessoa da conta em uso) e espera o chat pronto com os eventos no ar. */
export async function abrirPc(o: {
  chave: string;
  empresa: string;
  ramal: string;
  nome: string;
  perguntaMs?: number;
}): Promise<PcDeTeste> {
  vigiar();
  const pedidos: PedidoVisto[] = [];
  const ver = (p: PedidoVisto) => {
    if (p.autorizacao === `Bearer ${o.chave}`) pedidos.push(p);
  };
  vigias.add(ver);
  const chat = new ChatCliente({ bridge: ponteFalsa(o.chave, o.empresa), base: baseDoChat() });
  const mapa = new MapaCliente({ chat, base: baseDoChat(), perguntaMs: o.perguntaMs });
  chat.atualizar({
    chat: { ligado: true, empresa: o.empresa, computador: `PC-${o.ramal}`, contaConectada: true },
    conta: { id: o.ramal, ramal: o.ramal, nome: o.nome, estado: 'conectado' },
  });
  await expect.poll(() => chat.vista().situacao, { timeout: 15_000 }).toBe('pronto');
  await expect.poll(() => chat.vista().conectado, { timeout: 15_000 }).toBe(true);
  return {
    chat,
    mapa,
    chave: o.chave,
    pedidos,
    leiturasDaAba: () => pedidos.filter((p) => p.metodo === 'GET' && p.caminho === '/api/v1/localizacao').length,
    fechar() {
      chat.atualizar({ chat: undefined, conta: null });
      vigias.delete(ver);
      soltar();
    },
  };
}

/** Espera a vista do mapa ter o que o teste quer (a vista muda por eventos, sem relógio do teste). */
export async function esperarAVista(
  pc: PcDeTeste,
  quando: (v: VistaMapa) => boolean,
  o = 'a vista do mapa',
): Promise<VistaMapa> {
  await expect.poll(() => quando(pc.mapa.vista()), { message: o, timeout: 15_000 }).toBe(true);
  return pc.mapa.vista();
}

/** Uma empresa com a localização ligada, o expediente que vale agora e um celular de cada motorista que manda. */
export interface Cenario {
  empresaId: number;
  codigo: string;
  empresa: string;
  /** O PC do operador (Ana Souza), com a marca do mapa se o cenário pediu. */
  operador: { chave: string; pessoa: Pessoa; api: ApiDeTeste; computador: string; computadorId: number };
  motoristas: Array<{ pessoa: Pessoa; celular: ApiDeTeste }>;
}

export const OPERADORA = { ramal: '2001', nome: 'Ana Souza' };

export async function cenario(
  nome: string,
  motoristas: Array<{ ramal: string; nome: string }>,
  o: { mapa?: boolean; ligada?: boolean } = {},
): Promise<Cenario> {
  const { id, codigo } = await novaEmpresa(nome);
  const computador = `PC-${OPERADORA.ramal}`;
  const { chave } = await ligarComputador(codigo, computador);
  const api = new ApiDeTeste(chave);
  const pessoa = await api.entrar(OPERADORA.ramal, OPERADORA.nome);
  if (o.ligada !== false) {
    await ligarLocalizacao(id);
    await guardarExpediente(id, expedienteSempre());
  }
  const computadorId = await idDoComputador(id, computador);
  if (o.mapa !== false) await marcarMapa(id, computadorId);
  const lista: Cenario['motoristas'] = [];
  for (const m of motoristas) {
    const { chave: chaveDoCelular } = await ligarCelular(codigo, `Celular ${m.ramal}`);
    const celular = new ApiDeTeste(chaveDoCelular);
    const p = await celular.entrar(m.ramal, m.nome);
    await marcarManda(id, p.id);
    lista.push({ pessoa: p, celular });
  }
  const operador = { chave, pessoa, api, computador, computadorId };
  return { empresaId: id, codigo, empresa: nome, operador, motoristas: lista };
}
