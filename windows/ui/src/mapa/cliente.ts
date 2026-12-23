// O cliente do mapa dos motoristas (docs/chat-protocolo.md, seção 13). Ele mora ao lado do ChatCliente e do
// ReunioesCliente e usa a sessão do chat (pedir e assinarSessao): a pessoa da vez, os eventos e as paradas.
// - A aba é do PC, e não da conta em uso: ela aparece quando o GET /localizacao diz `ligada` e `mostraMapa`, e some
//   com o 403 `semMapa` (o PC sem a marca "Mostra o mapa"). A pergunta se repete a cada 5 minutos, com a aba à vista
//   ou escondida (a rede de segurança de um evento `localizacao` perdido), e a cada conexão dos eventos. Quando a
//   resposta muda a aba, a lista acompanha: lê os motoristas quando a aba aparece e os esquece quando ela some. Uma
//   leitura que falha por outra razão (sem rede, um 5xx) deixa tudo como estava e tenta de novo em 30 s (60 s, 2 min e,
//   daí em diante, 5 min).
// - A cada conexão dos eventos (a primeira e as voltas) o cliente relê a localização e a lista dos motoristas: o que
//   houve enquanto o canal caiu vira o estado do servidor, sem pino velho. Os eventos que chegam durante uma leitura
//   da lista são aplicados por cima dela quando ela termina.
// - Os eventos: `motorista` troca o motorista pelo `pessoa.id` (e põe no fim um que não estava); `motoristaSaiu` o
//   tira; `localizacao` relê os dois (também o do PC que acabou de perder a marca).
// - A parada da sessão (a pessoa trocou, o chat desligou) esquece tudo e esconde a aba.
// - (iPhone 1.0) No iPhone o mapa não sobe: o desligar (de mão única) deixa a sessão do chat, para o relógio e nenhum
//   pedido sai mais.
// - A posição só existe na memória da vista: nunca vai ao console, a um registro, a uma mensagem de erro nem a um
//   arquivo. O código do app não escreve nada no console, nem na `imagem` (o Chromium, num 503, escreve o endereço da
//   imagem, com o z, o x e o y, no console do DevTools; o app não escreve isso, e o hospedeiro não captura esse console).
import { ErroChat, type ApiChat } from '../chat/api';
import { ehParado, type ChatCliente, type EventoDaSessao } from '../chat/cliente';
import type { EventoDoMapa, Motorista, VistaMapa } from './tipos';

export type { Expediente, Motorista, VistaMapa } from './tipos';

/** A pergunta que a aba escondida repete (e a espera mais longa depois de falhas seguidas). */
export const PERGUNTA_DE_NOVO_MS = 300_000;
/** As esperas da nova tentativa depois da 1ª, da 2ª e da 3ª leitura que falha em seguida (da 4ª em diante, 5 min). */
const ESPERAS_DA_FALHA_MS = [30_000, 60_000, 120_000];

export const ehSemMapa = (e: unknown): boolean => e instanceof ErroChat && e.status === 403 && e.erro === 'semMapa';

const VISTA_ESCONDIDA = {
  aba: false,
  credito: '',
  motoristas: [] as Motorista[],
  dentro: false,
  muda: null,
  expediente: null,
};

export class MapaCliente {
  private readonly chat: ChatCliente;
  private readonly ouvintes = new Set<() => void>();
  private v: VistaMapa;
  /** O que a leitura da lista traz, por cima de `v` (sem os `pendentes`, que mudam à parte). */
  private estado: Omit<VistaMapa, 'pendentes'> = VISTA_ESCONDIDA;
  private pendentes = new Set<number>();
  /** Sobe a cada parada da sessão: a resposta de antes dela não vale. */
  private vez = 0;
  /** Sobe a cada leitura: só a última a sair vale. */
  private leitura = 0;
  /** Quantas leituras falharam em seguida (a espera da nova tentativa). */
  private falhas = 0;
  /** Os eventos que chegaram durante a leitura da lista: valem por cima dela. */
  private durante: EventoDoMapa[] | null = null;
  private relogio: ReturnType<typeof setTimeout> | undefined;

  /** O intervalo da pergunta repetida (5 minutos; só os testes o mudam). */
  private readonly perguntaMs: number;
  /** O cancelar da assinatura da sessão do chat (o desligar). */
  private readonly sairDaSessao: () => void;
  /** (iPhone 1.0) Desligado de vez (o desligar): nenhum pedido sai mais. */
  private desligado = false;

  constructor(o: { chat: ChatCliente; base: string; perguntaMs?: number }) {
    this.chat = o.chat;
    this.perguntaMs = o.perguntaMs ?? PERGUNTA_DE_NOVO_MS;
    this.v = this.montar();
    this.sairDaSessao = o.chat.assinarSessao({
      evento: (e) => this.evento(e),
      conectou: () => {
        this.falhas = 0;
        void this.ler();
      },
      parou: () => this.parou(),
    });
  }

  /**
   * (iPhone 1.0) O mapa não sobe no iPhone (spec das telas novas, 6.2): o main.tsx chama o desligar no primeiro estado
   * do modo iPhone. O cliente deixa a sessão do chat, o relógio para e nenhum pedido sai mais. De mão única, como o modo
   * iPhone.
   */
  desligar(): void {
    if (this.desligado) return;
    this.desligado = true;
    this.sairDaSessao();
    this.parou();
  }

  vista(): VistaMapa {
    return this.v;
  }

  assinar(f: () => void): () => void {
    this.ouvintes.add(f);
    return () => {
      this.ouvintes.delete(f);
    };
  }

  /** Pausa o motorista. false: falhou (a tela diz a falha); o 404 e o 403 `semMapa` relêem o que o servidor sabe. */
  pausar(id: number): Promise<boolean> {
    return this.mudarAPausa(id, (api) => api.pausarMotorista(id));
  }

  /** Tira a pausa do motorista. false: falhou. */
  retomar(id: number): Promise<boolean> {
    return this.mudarAPausa(id, (api) => api.retomarMotorista(id));
  }

  /**
   * Uma imagem do mapa, pela sessão do chat e com a chave. O Blob (um PNG) no 200; null em qualquer falha (o 503
   * `mapa`, a rede, o pedido cancelado, a sessão que parou): nunca rejeita, e não escreve nada, nem o z, o x e o y.
   */
  async imagem(z: number, x: number, y: number, sinal: AbortSignal): Promise<Blob | null> {
    if (![z, x, y].every(Number.isInteger) || sinal.aborted) return null;
    try {
      return await this.chat.pedir((api) => api.imagemDoMapa(z, x, y, sinal));
    } catch {
      return null;
    }
  }

  private async mudarAPausa(id: number, f: (api: ApiChat) => Promise<void>): Promise<boolean> {
    const vez = this.vez;
    this.pendentes = new Set(this.pendentes).add(id);
    this.publicar();
    try {
      await this.chat.pedir(f);
      return true;
    } catch (e) {
      // O 403 `semMapa` (o PC perdeu a marca) e o 404 (a pessoa não é mais motorista): a leitura traz o que vale.
      if (ehSemMapa(e) || (e instanceof ErroChat && e.status === 404)) void this.ler();
      return false;
    } finally {
      if (vez === this.vez) {
        const resto = new Set(this.pendentes);
        resto.delete(id);
        this.pendentes = resto;
        this.publicar();
      }
    }
  }

  private montar(): VistaMapa {
    return { ...this.estado, pendentes: this.pendentes };
  }

  /** Diz às telas, se a vista mudou. */
  private publicar(): void {
    const nova = this.montar();
    const igual = (Object.keys(nova) as Array<keyof VistaMapa>).every((k) => nova[k] === this.v[k]);
    if (igual) return;
    this.v = nova;
    for (const f of [...this.ouvintes]) f();
  }

  private mudar(parte: Partial<Omit<VistaMapa, 'pendentes'>>): void {
    this.estado = { ...this.estado, ...parte };
    this.publicar();
  }

  /** Esquece a lista e esconde a aba. */
  private esconder(): void {
    this.estado = VISTA_ESCONDIDA;
    this.publicar();
  }

  /** Lê a localização (a aba) e, com a aba, a lista dos motoristas. */
  private async ler(): Promise<void> {
    if (this.desligado) return;
    const vez = this.vez;
    const n = ++this.leitura;
    clearTimeout(this.relogio);
    this.durante = [];
    const vale = () => vez === this.vez && n === this.leitura;
    let falhou = false;
    let escondida = false;
    try {
      const l = await this.chat.pedir((api) => api.localizacao(), { lendo: true });
      if (!vale()) return;
      if (l.ligada && l.mostraMapa) {
        // O 403 `semMapa` da lista (a marca saiu entre as duas leituras) cai no catch: a aba escondida.
        const lista = await this.chat.pedir((api) => api.motoristas(), { lendo: true });
        if (!vale()) return;
        let motoristas = lista.motoristas;
        for (const e of this.durante) motoristas = aplicar(motoristas, e);
        this.mudar({
          aba: true,
          credito: l.creditoMapa,
          motoristas,
          dentro: lista.dentro,
          muda: lista.muda,
          expediente: lista.expediente,
        });
      } else {
        escondida = true;
      }
    } catch (e) {
      if (!vale() || ehParado(e)) return;
      if (ehSemMapa(e)) escondida = true;
      // A releitura que falha (também depois de uma conexão nova) deixa a última lista e tenta de novo em pouco
      // tempo; a idade vem do `posicao.em`, e o pino velho mostra a idade e fica cinza aos 10 minutos.
      else falhou = true;
    }
    this.durante = null;
    if (escondida) this.esconder();
    this.falhas = falhou ? this.falhas + 1 : 0;
    this.armar(falhou);
  }

  /** A próxima leitura: a pergunta de 5 minutos (aba à vista ou escondida), ou a nova tentativa depois de uma falha. */
  private armar(falhou: boolean): void {
    clearTimeout(this.relogio);
    const ms = falhou ? (ESPERAS_DA_FALHA_MS[this.falhas - 1] ?? PERGUNTA_DE_NOVO_MS) : this.perguntaMs;
    this.relogio = setTimeout(() => void this.ler(), ms);
  }

  private evento(e: EventoDaSessao): void {
    switch (e.tipo) {
      case 'motorista':
      case 'motoristaSaiu':
        // Durante a leitura da lista, o evento vale por cima dela; fora dela, por cima da lista de agora. Sem a aba,
        // nada: o PC não é marcado (ou a leitura ainda não deu certo), e ela traz o estado do servidor.
        this.durante?.push(e);
        if (this.estado.aba) this.mudar({ motoristas: aplicar(this.estado.motoristas, e) });
        break;
      case 'localizacao':
        void this.ler();
        break;
    }
  }

  /** A sessão parou: tudo é esquecido, e a aba só volta com uma leitura que dá certo na sessão seguinte. */
  private parou(): void {
    this.vez += 1;
    this.leitura += 1;
    this.falhas = 0;
    this.durante = null;
    clearTimeout(this.relogio);
    this.relogio = undefined;
    this.pendentes = new Set();
    this.esconder();
  }
}

/** A lista com um evento do mapa: o motorista troca o do mesmo `pessoa.id` (ou vai para o fim), ou sai. */
function aplicar(lista: Motorista[], e: EventoDoMapa): Motorista[] {
  if (e.tipo === 'motoristaSaiu') {
    return lista.some((m) => m.pessoa.id === e.pessoa) ? lista.filter((m) => m.pessoa.id !== e.pessoa) : lista;
  }
  if (e.tipo !== 'motorista') return lista;
  return lista.some((m) => m.pessoa.id === e.motorista.pessoa.id)
    ? lista.map((m) => (m.pessoa.id === e.motorista.pessoa.id ? e.motorista : m))
    : [...lista, e.motorista];
}
