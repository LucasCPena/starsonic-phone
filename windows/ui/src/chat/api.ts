// A API do chat (docs/chat-protocolo.md, seções 5 e 6): um método para cada operação. A chave vai só no Authorization e
// só para o endereço do chat (a `base`); nenhum pedido leva cookies, nenhum pedido do fetch segue um redirecionamento
// (o `redirect: 'error'`), e nenhum espera mais de 20 s pela resposta. Os erros vêm como ErroChat, com o status e o
// `erro` do protocolo (seção 2). (Task 7) Os arquivos: o upload vai pelo XMLHttpRequest (ele manda o Content-Length e
// dá o progresso), que segue um redirecionamento sozinho e só depois recusa a resposta (ver o enviarComProgresso), e a
// miniatura e os downloads pelo fetch; nos três, os 20 s contam desde o último pedaço que andou (um arquivo de 25 MB
// numa rede lenta leva mais que isso, mas nunca 20 s parado).
import type { EstadoDoRamal } from './ramal';
import type { Reuniao, Participante, Pedido } from '../reunioes/tipos';
import { ehListaDeMotoristas, type ListaDeMotoristas, type Localizacao } from '../mapa/tipos';
import type { Arquivo, Conversa, ListaDaEmpresa, Membro, Mensagem, Pessoa } from './tipos';

/** As mensagens vêm em páginas de 50 (o máximo do protocolo). */
const POR_PAGINA = 50;

/**
 * Um pedido sem a resposta inteira em 20 s desiste, como a abertura do WebSocket (eventos.ts): um servidor ou um proxy
 * que segura a conexão aberta sem responder vira a falta de rede, com a faixa e outra tentativa (R14).
 */
export const PRAZO_DA_RESPOSTA_MS = 20_000;

/** Um erro da API. Status 0 com o `erro` 'rede': o pedido não teve resposta. */
export class ErroChat extends Error {
  readonly status: number;
  readonly erro: string;
  readonly campo?: string;
  readonly esperarSegundos?: number;

  constructor(status: number, erro: string, extra: { campo?: string; esperarSegundos?: number } = {}) {
    super(`chat: ${status} ${erro}`);
    this.name = 'ErroChat';
    this.status = status;
    this.erro = erro;
    this.campo = extra.campo;
    this.esperarSegundos = extra.esperarSegundos;
  }
}

/** O 401: a chave não vale mais (em qualquer pedido, ou no bilhete), e o computador sai do chat. */
export const ehChave = (e: unknown): boolean => e instanceof ErroChat && e.status === 401;

export interface ApiChat {
  desligar(): Promise<void>;
  entrar(ramal: string, nome: string): Promise<Pessoa>;
  colegas(): Promise<Pessoa[]>;
  conversas(): Promise<Conversa[]>;
  criarDupla(com: number): Promise<Conversa>;
  criarGrupo(nome: string, pessoas: number[]): Promise<Conversa>;
  membros(conversa: number): Promise<Membro[]>;
  porMembros(conversa: number, pessoas: number[]): Promise<void>;
  tirarMembro(conversa: number, pessoa: number): Promise<void>;
  mensagens(conversa: number, q: { antes?: number; depois?: number }): Promise<{ mensagens: Mensagem[]; temMais: boolean }>;
  enviar(conversa: number, corpo: { idLocal: string; texto: string } | { idLocal: string; arquivo: string }): Promise<Mensagem>;
  marcarLida(conversa: number, ate: number): Promise<void>;
  /**
   * (Task 7) O upload de um arquivo (o POST /arquivos), com o nome e o tipo: o `progresso` vai de 0 a 1, e o `sinal`
   * desiste do upload (vira o ErroChat `rede`).
   */
  enviarArquivo(dados: Blob, nome: string, tipo: string, progresso?: (fracao: number) => void, sinal?: AbortSignal): Promise<Arquivo>;
  /** (Task 7) O PUT da miniatura JPEG de uma foto que a pessoa mandou. */
  enviarMiniatura(id: string, jpeg: Blob): Promise<void>;
  /** (Task 7) A miniatura de uma foto (um JPEG). */
  baixarMiniatura(id: string): Promise<Blob>;
  /** (Task 7) Os bytes do arquivo (o servidor manda todo arquivo como application/octet-stream). */
  baixarArquivo(id: string): Promise<Blob>;
  bilhete(): Promise<string>;
  /** O PUT /api/v1/computadores/eu/ramal. O 204 resolve; o resto rejeita com o ErroChat. */
  dizerRamal(estado: EstadoDoRamal, segundos: number): Promise<void>;
  /** GET /reunioes: as reuniões marcadas que a pessoa criou e que ainda valem (docs/chat-protocolo.md, seção 9). */
  reunioes(): Promise<Reuniao[]>;
  /** POST /reunioes. */
  criarReuniao(corpo: { assunto?: string; inicio: number; valeAte: number }): Promise<Reuniao>;
  /** DELETE /reunioes/{codigo}. */
  cancelarReuniao(codigo: string): Promise<void>;
  /** POST /reunioes/{codigo}/passe: o passe de uso único com que a página da reunião entra. */
  passeDaReuniao(codigo: string): Promise<{ passe: string; reuniao: Reuniao }>;
  /** POST /reunioes/{codigo}/aceitar. */
  aceitarPedido(codigo: string, pedido: string): Promise<void>;
  /** POST /reunioes/{codigo}/recusar. */
  recusarPedido(codigo: string, pedido: string): Promise<void>;
  /** POST /reunioes/{codigo}/pausa: a reunião do navegador entra em pausa (ou sai dela); o `vez` é de cada pausa. */
  pausarReuniao(codigo: string, pausada: boolean, vez: string): Promise<void>;
  /** GET /reunioes/{codigo}/participantes: quem está na reunião e quem pede para entrar. */
  participantesDaReuniao(codigo: string): Promise<{ participantes: Participante[]; pedidos: Pedido[] }>;
  /** GET /localizacao: as escolhas da empresa e o estado deste aparelho (seção 13). */
  localizacao(): Promise<Localizacao>;
  /** GET /localizacao/motoristas: a lista do mapa (403 `semMapa` sem a marca "Mostra o mapa"). */
  motoristas(): Promise<ListaDeMotoristas>;
  /** POST /localizacao/motoristas/{id}/pausa. */
  pausarMotorista(id: number): Promise<void>;
  /** DELETE /localizacao/motoristas/{id}/pausa. */
  retomarMotorista(id: number): Promise<void>;
  /** GET /mapa/{z}/{x}/{y}.png: a imagem do mapa (um PNG); o `sinal` desiste do pedido (vira o ErroChat `rede`). */
  imagemDoMapa(z: number, x: number, y: number, sinal: AbortSignal): Promise<Blob>;
  /**
   * (iPhone 1.0) GET /empresa/contatos: a lista da empresa (seção 14), sem o If-None-Match (o CORS do servidor não o
   * deixa passar, nem deixa ler o ETag). Um 200 fora da regra do companyList (docs/ponte-windows.md) é o ErroChat 500.
   */
  listaDaEmpresa(): Promise<ListaDaEmpresa>;
}

/** (iPhone 1.0) A versão da lista: "" (sem lista) ou 32 de [0-9a-f]. */
const VERSAO_DA_LISTA = /^(?:[0-9a-f]{32})?$/;
/** (iPhone 1.0) Os contatos de uma lista, no máximo (o limite do companyList). */
const MAX_CONTATOS_DA_LISTA = 10_000;

/** (iPhone 1.0) O corpo do GET /empresa/contatos na regra do companyList. */
function ehListaDaEmpresa(v: unknown): v is ListaDaEmpresa {
  if (typeof v !== 'object' || v === null) return false;
  const r = v as Record<string, unknown>;
  return (
    typeof r.versao === 'string' &&
    VERSAO_DA_LISTA.test(r.versao) &&
    typeof r.lidaEm === 'number' &&
    Number.isSafeInteger(r.lidaEm) &&
    r.lidaEm >= 0 &&
    Array.isArray(r.contatos) &&
    r.contatos.length <= MAX_CONTATOS_DA_LISTA &&
    r.contatos.every((c: unknown) => {
      if (typeof c !== 'object' || c === null) return false;
      const x = c as Record<string, unknown>;
      return typeof x.nome === 'string' && typeof x.numero === 'string' && (x.obs === undefined || typeof x.obs === 'string');
    })
  );
}

/** O ErroChat de uma resposta fora dos 2xx, com o `erro` do corpo (`servidor` sem ele: o corpo de um proxy). */
function erroDaResposta(status: number, json: unknown): ErroChat {
  const e = (json ?? {}) as { erro?: unknown; campo?: unknown; esperarSegundos?: unknown };
  return new ErroChat(status, typeof e.erro === 'string' ? e.erro : 'servidor', {
    campo: typeof e.campo === 'string' ? e.campo : undefined,
    esperarSegundos: typeof e.esperarSegundos === 'number' ? e.esperarSegundos : undefined,
  });
}

/** Um prazo de 20 s que recomeça a cada pedaço que anda (`andou`); o `parar` o desliga. */
function prazoQueRecomeca(desistir: () => void): { andou(): void; parar(): void } {
  let prazo = setTimeout(desistir, PRAZO_DA_RESPOSTA_MS);
  return {
    andou() {
      clearTimeout(prazo);
      prazo = setTimeout(desistir, PRAZO_DA_RESPOSTA_MS);
    },
    parar() {
      clearTimeout(prazo);
    },
  };
}

/**
 * Um pedido à API: o JSON da resposta (null num 204), ou o ErroChat. O prazo vale até o corpo inteiro chegar, num
 * setTimeout (o relógio dos testes o controla); o pedido que passa dele é cancelado e vira `rede`.
 */
async function pedir(base: string, chave: string | null, metodo: string, caminho: string, corpo?: object): Promise<unknown> {
  const cabecalhos: Record<string, string> = {};
  if (chave !== null) cabecalhos.Authorization = `Bearer ${chave}`;
  if (corpo !== undefined) cabecalhos['Content-Type'] = 'application/json; charset=utf-8';
  const cancelar = new AbortController();
  const prazo = setTimeout(() => cancelar.abort(), PRAZO_DA_RESPOSTA_MS);
  try {
    let resposta: Response;
    try {
      resposta = await fetch(`${base}/api/v1${caminho}`, {
        method: metodo,
        headers: cabecalhos,
        body: corpo === undefined ? undefined : JSON.stringify(corpo),
        redirect: 'error',
        credentials: 'omit',
        cache: 'no-store',
        signal: cancelar.signal,
      });
    } catch {
      throw new ErroChat(0, 'rede');
    }
    let json: unknown = null;
    try {
      const texto = await resposta.text();
      json = texto ? JSON.parse(texto) : null;
    } catch {
      // O corpo que não chegou inteiro (também o do prazo), ou que não é o JSON do chat (o de um proxy): sem resposta.
      if (resposta.ok) throw new ErroChat(0, 'rede');
    }
    if (resposta.ok) return json;
    throw erroDaResposta(resposta.status, json);
  } finally {
    clearTimeout(prazo);
  }
}

/**
 * (Task 7) O upload de um arquivo (o POST /arquivos), pelo XMLHttpRequest: ele manda o Content-Length (o servidor
 * reserva a cota da hora por ele) e dá o progresso do envio. O nome vai no X-Arquivo-Nome, em percent-encoding. O
 * XMLHttpRequest não tem o `redirect: 'error'` do fetch: ele segue um redirecionamento sozinho (num 307 ou 308, com o
 * arquivo de novo, para o outro endereço), e só depois, no `onload`, a resposta que veio de outro endereço (o
 * `responseURL`) é recusada. A chave não vaza assim: num redirecionamento para outra origem, o Chromium (o do WebView2)
 * tira o Authorization do pedido.
 */
function enviarComProgresso(
  base: string,
  chave: string,
  dados: Blob,
  nome: string,
  tipo: string,
  progresso?: (fracao: number) => void,
  sinal?: AbortSignal,
): Promise<Arquivo> {
  const url = `${base}/api/v1/arquivos`;
  if (sinal?.aborted) return Promise.reject(new ErroChat(0, 'rede'));
  return new Promise((pronto, falhou) => {
    const xhr = new XMLHttpRequest();
    const desistir = () => xhr.abort();
    const prazo = prazoQueRecomeca(desistir);
    const acabar = () => {
      prazo.parar();
      sinal?.removeEventListener('abort', desistir);
    };
    const semResposta = () => {
      acabar();
      falhou(new ErroChat(0, 'rede'));
    };
    xhr.open('POST', url);
    xhr.setRequestHeader('Authorization', `Bearer ${chave}`);
    xhr.setRequestHeader('Content-Type', tipo);
    xhr.setRequestHeader('X-Arquivo-Nome', encodeURIComponent(nome));
    xhr.upload.onprogress = (e) => {
      prazo.andou();
      if (e.lengthComputable && e.total > 0) progresso?.(e.loaded / e.total);
    };
    xhr.onprogress = () => prazo.andou();
    xhr.onerror = semResposta;
    xhr.onabort = semResposta;
    xhr.onload = () => {
      acabar();
      if (new URL(xhr.responseURL || url).href !== new URL(url).href) return falhou(new ErroChat(0, 'rede'));
      const ok = xhr.status >= 200 && xhr.status < 300;
      let json: unknown = null;
      try {
        json = xhr.responseText ? JSON.parse(xhr.responseText) : null;
      } catch {
        // O corpo que não é o JSON do chat (o de um proxy): sem resposta.
        if (ok) return falhou(new ErroChat(0, 'rede'));
      }
      if (!ok) return falhou(erroDaResposta(xhr.status, json));
      const arquivo = (json as { arquivo?: Arquivo } | null)?.arquivo;
      if (arquivo) pronto(arquivo);
      else falhou(new ErroChat(500, 'servidor'));
    };
    sinal?.addEventListener('abort', desistir);
    xhr.send(dados);
  });
}

/**
 * (Task 7) Um pedido de bytes (o PUT da miniatura, o GET da miniatura e o do arquivo): o corpo da resposta num Blob,
 * com o tipo que veio, ou o ErroChat. O prazo recomeça a cada pedaço que chega: o arquivo de uma foto grande, numa
 * rede lenta, pode levar mais de 20 s.
 */
async function pedirBytes(
  base: string,
  chave: string,
  metodo: 'GET' | 'PUT',
  caminho: string,
  corpo?: Blob,
  sinal?: AbortSignal,
): Promise<Blob> {
  const cancelar = new AbortController();
  const prazo = prazoQueRecomeca(() => cancelar.abort());
  const desistir = () => cancelar.abort();
  if (sinal?.aborted) cancelar.abort();
  sinal?.addEventListener('abort', desistir);
  try {
    let resposta: Response;
    try {
      resposta = await fetch(`${base}/api/v1${caminho}`, {
        method: metodo,
        headers: corpo === undefined ? { Authorization: `Bearer ${chave}` } : { Authorization: `Bearer ${chave}`, 'Content-Type': corpo.type },
        body: corpo,
        redirect: 'error',
        credentials: 'omit',
        cache: 'no-store',
        signal: cancelar.signal,
      });
    } catch {
      throw new ErroChat(0, 'rede');
    }
    const pedacos: BlobPart[] = [];
    try {
      const leitor = resposta.body?.getReader();
      for (;;) {
        prazo.andou();
        const lido = await leitor?.read();
        if (!lido || lido.done) break;
        pedacos.push(lido.value);
      }
    } catch {
      // O corpo que não chegou inteiro (também o do prazo).
      throw new ErroChat(0, 'rede');
    }
    const dados = new Blob(pedacos, { type: resposta.headers.get('Content-Type') ?? '' });
    if (resposta.ok) return dados;
    let json: unknown = null;
    try {
      json = JSON.parse(await dados.text());
    } catch {
      // O corpo de um proxy: o erro sem o `erro` do protocolo.
    }
    throw erroDaResposta(resposta.status, json);
  } finally {
    prazo.parar();
    sinal?.removeEventListener('abort', desistir);
  }
}

/**
 * Liga o computador à empresa do código (o POST /api/v1/computadores, sem chave). A chave aparece só aqui. (iPhone 1.0)
 * O `tipo` `celular` liga o aparelho como celular (docs/chat-protocolo.md, seção 13); sem ele, o corpo é o de sempre.
 */
export async function ligarComputador(
  base: string,
  codigo: string,
  computador: string,
  tipo?: 'celular',
): Promise<{ chave: string; empresa: string }> {
  const corpo = tipo ? { codigo, computador, tipo } : { codigo, computador };
  const r = (await pedir(base, null, 'POST', '/computadores', corpo)) as { chave?: unknown; empresa?: { nome?: unknown } } | null;
  const chave = r?.chave;
  const empresa = r?.empresa?.nome;
  if (typeof chave !== 'string' || typeof empresa !== 'string') throw new ErroChat(500, 'servidor');
  return { chave, empresa };
}

export function criarApi(base: string, chave: string): ApiChat {
  const p = (metodo: string, caminho: string, corpo?: object) => pedir(base, chave, metodo, caminho, corpo);
  return {
    async desligar() {
      await p('DELETE', '/computadores/eu');
    },
    async entrar(ramal, nome) {
      return ((await p('POST', '/pessoas/eu', { ramal, nome })) as { pessoa: Pessoa }).pessoa;
    },
    async colegas() {
      return ((await p('GET', '/pessoas')) as { pessoas: Pessoa[] }).pessoas;
    },
    async conversas() {
      return ((await p('GET', '/conversas')) as { conversas: Conversa[] }).conversas;
    },
    async criarDupla(com) {
      return ((await p('POST', '/conversas', { tipo: 'dupla', com })) as { conversa: Conversa }).conversa;
    },
    async criarGrupo(nome, pessoas) {
      return ((await p('POST', '/conversas', { tipo: 'grupo', nome, pessoas })) as { conversa: Conversa }).conversa;
    },
    async membros(conversa) {
      return ((await p('GET', `/conversas/${conversa}/membros`)) as { membros: Membro[] }).membros;
    },
    async porMembros(conversa, pessoas) {
      await p('POST', `/conversas/${conversa}/membros`, { pessoas });
    },
    async tirarMembro(conversa, pessoa) {
      await p('DELETE', `/conversas/${conversa}/membros/${pessoa}`);
    },
    async mensagens(conversa, q) {
      const busca = new URLSearchParams({ limite: String(POR_PAGINA) });
      if (q.antes !== undefined) busca.set('antes', String(q.antes));
      if (q.depois !== undefined) busca.set('depois', String(q.depois));
      return (await p('GET', `/conversas/${conversa}/mensagens?${busca}`)) as { mensagens: Mensagem[]; temMais: boolean };
    },
    async enviar(conversa, corpo) {
      return ((await p('POST', `/conversas/${conversa}/mensagens`, corpo)) as { mensagem: Mensagem }).mensagem;
    },
    async marcarLida(conversa, ate) {
      await p('POST', `/conversas/${conversa}/lida`, { ate });
    },
    enviarArquivo(dados, nome, tipo, progresso, sinal) {
      return enviarComProgresso(base, chave, dados, nome, tipo, progresso, sinal);
    },
    async enviarMiniatura(id, jpeg) {
      await pedirBytes(base, chave, 'PUT', `/arquivos/${encodeURIComponent(id)}/miniatura`, jpeg);
    },
    baixarMiniatura(id) {
      return pedirBytes(base, chave, 'GET', `/arquivos/${encodeURIComponent(id)}/miniatura`);
    },
    baixarArquivo(id) {
      return pedirBytes(base, chave, 'GET', `/arquivos/${encodeURIComponent(id)}`);
    },
    async bilhete() {
      return ((await p('POST', '/eventos/bilhete')) as { bilhete: string }).bilhete;
    },
    async dizerRamal(estado, segundos) {
      await p('PUT', '/computadores/eu/ramal', { estado, segundos });
    },
    async reunioes() {
      return ((await p('GET', '/reunioes')) as { reunioes: Reuniao[] }).reunioes;
    },
    async criarReuniao(corpo) {
      return ((await p('POST', '/reunioes', corpo)) as { reuniao: Reuniao }).reuniao;
    },
    async cancelarReuniao(codigo) {
      await p('DELETE', `/reunioes/${encodeURIComponent(codigo)}`);
    },
    async passeDaReuniao(codigo) {
      const caminho = `/reunioes/${encodeURIComponent(codigo)}/passe`;
      const r = (await p('POST', caminho)) as { passe?: unknown; reuniao?: Reuniao } | null;
      if (typeof r?.passe !== 'string' || !r.reuniao) throw new ErroChat(500, 'servidor');
      return { passe: r.passe, reuniao: r.reuniao };
    },
    async aceitarPedido(codigo, pedido) {
      await p('POST', `/reunioes/${encodeURIComponent(codigo)}/aceitar`, { pedido });
    },
    async recusarPedido(codigo, pedido) {
      await p('POST', `/reunioes/${encodeURIComponent(codigo)}/recusar`, { pedido });
    },
    async pausarReuniao(codigo, pausada, vez) {
      await p('POST', `/reunioes/${encodeURIComponent(codigo)}/pausa`, { pausada, vez });
    },
    async participantesDaReuniao(codigo) {
      // Como o passeDaReuniao: um 200 com outro corpo é de um servidor que não é o do chat (ou de um proxy).
      const r = (await p('GET', `/reunioes/${encodeURIComponent(codigo)}/participantes`)) as {
        participantes?: unknown;
        pedidos?: unknown;
      } | null;
      const texto = (v: unknown): v is string => typeof v === 'string';
      const objeto = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null;
      const certo =
        Array.isArray(r?.participantes) &&
        r.participantes.every(
          (x) =>
            objeto(x) && texto(x.id) && texto(x.nome) && typeof x.deFora === 'boolean' && typeof x.tela === 'boolean',
        ) &&
        Array.isArray(r.pedidos) &&
        r.pedidos.every((x) => objeto(x) && texto(x.id) && texto(x.nome));
      if (!certo) throw new ErroChat(500, 'servidor');
      return { participantes: r.participantes as Participante[], pedidos: r.pedidos as Pedido[] };
    },
    async localizacao() {
      const r = (await p('GET', '/localizacao')) as Partial<Record<keyof Localizacao, unknown>> | null;
      if (typeof r?.ligada !== 'boolean' || typeof r.mostraMapa !== 'boolean' || typeof r.creditoMapa !== 'string') {
        throw new ErroChat(500, 'servidor');
      }
      return { ligada: r.ligada, mostraMapa: r.mostraMapa, creditoMapa: r.creditoMapa };
    },
    async motoristas() {
      const r = await p('GET', '/localizacao/motoristas');
      if (!ehListaDeMotoristas(r)) throw new ErroChat(500, 'servidor');
      return { motoristas: r.motoristas, dentro: r.dentro, muda: r.muda, expediente: r.expediente };
    },
    async pausarMotorista(id) {
      await p('POST', `/localizacao/motoristas/${id}/pausa`);
    },
    async retomarMotorista(id) {
      await p('DELETE', `/localizacao/motoristas/${id}/pausa`);
    },
    imagemDoMapa(z, x, y, sinal) {
      return pedirBytes(base, chave, 'GET', `/mapa/${z}/${x}/${y}.png`, undefined, sinal);
    },
    async listaDaEmpresa() {
      const r = await p('GET', '/empresa/contatos');
      if (!ehListaDaEmpresa(r)) throw new ErroChat(500, 'servidor');
      // Só os campos da regra (um campo a mais do servidor não vai ao núcleo).
      const contatos = r.contatos.map((c) => (c.obs === undefined ? { nome: c.nome, numero: c.numero } : { nome: c.nome, numero: c.numero, obs: c.obs }));
      return { versao: r.versao, lidaEm: r.lidaEm, contatos };
    },
  };
}
