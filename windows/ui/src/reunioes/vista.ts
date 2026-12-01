// A reunião dentro da janela do app (o plano 3b): o controlador da vista, sem tela. O "Entrar" da lista pede o passe
// (o ReunioesCliente.pedirPasse) e, com ele, abre a vista: a fase `carregando`, o iframe da página da reunião
// (`<chat>/r/<código>`, sem o passe no endereço) e o tamanho grande da janela (o `videoWindow` `grande`).
// - A conversa com a página é por postMessage (docs/chat-protocolo.md, seção 10): objetos com `"starsonic": 1` e o
//   `tipo`. O app só aceita a mensagem que vem do `contentWindow` do iframe montado e da origem do chat; um `tipo`
//   desconhecido é ignorado. As do app vão com o `postMessage(m, <origem do chat>)`.
// - O passe pedido no Entrar é o primeiro a ir, no primeiro `pronta`; cada `pronta` seguinte (a página que entra de
//   novo sozinha, no meio da reunião) pede um passe novo e o manda, e nada mais muda na vista. Um passe que falha nesse
//   momento não vai: a página espera os 15 s dela. O passe só existe aqui entre a resposta e o `pronta` que o leva.
// - Sem o primeiro `pronta` em 15 s (PRONTA_MS) a fase é `naoAbriu`: no lugar do iframe, o Tentar de novo, o Fechar e o
//   Abrir no navegador (a Reuniao.tsx).
// - O `estado` da página muda a fase (`entrada`, `naReuniao`, `fora`) e o `microfone`. O `link` vai ao `reuniaoLink`
//   (só http e https, até 2.048 caracteres; o núcleo confere de novo).
// - Os `aparelhos` das Configurações vão no `passe` e, depois, a cada mudança deles.
// - O "Telefone" esconde a vista (`escondida`: o iframe fica no documento, a reunião continua) e mostra o app de sempre
//   com a faixa da tela 14; o "Voltar para a reunião" mostra a vista de novo, no tamanho em que ela
//   estava. A reunião da vista é dita ao ReunioesCliente (reuniaoNoApp), com o `escondida`, pelo main.tsx.
// - Com o WebView2 abaixo do mínimo (WEBVIEW2_MINIMO), o Entrar abre no navegador e diz por quê.
// - As ligações de agora (o CallState) servem ao Entrar, que recusa com uma ligação (também tocando, ou a sala de vídeo
//   de pé) e com outra reunião na vista; a reunião que já está na vista só é mostrada.
// - (Task 6) A pausa da reunião é o haPausa das ligações, com o `emEspera`: quando ela começa, o `pausar` à página, a
//   vista escondida (a tela da ligação por cima, com a faixa da tela 13) e a janela normal; quando acaba, o `retomar`
//   e a vista de volta, no tamanho em que ela estava. Enquanto ela dura, o `pausar` vai de novo a cada `estado` em que
//   a fase passa a `naReuniao`. Antes de a pessoa entrar, a ligação atendida ou feita fecha a vista, sem pausa. O
//   "Voltar para a reunião" da faixa da tela 13 põe a ligação em espera (o `hold`) e guarda o id dela no `emEspera`;
//   o "Voltar à ligação" a tira da espera.
// - O tamanho da janela (o `videoWindow`): o grande e a tela cheia da reunião vão com o `fixo` (nenhuma ligação os
//   pediu, e o núcleo não os põe no normal quando a última ligação acaba): uma ligação que acaba sem pausa (a que só
//   tocou, ou a que o Voltar pôs em espera) não mexe na janela. Com a janela fora da frente (a mensagem `janela` com o
//   `frente` false: minimizada, ou atrás de outra), o tamanho fixo pedido espera a próxima `janela` com o `frente`
//   true: só ele traria de volta a janela minimizada. O normal vai na hora, como sempre (o executável segura o normal
//   de uma janela minimizada), e tira o tamanho fixo que esperava (o pedido mais novo vale).
// - O `soVoz` ao núcleo: ligado enquanto a fase é `naReuniao` (também com a vista escondida pelo Telefone ou pela
//   pausa), desligado fora dela. Ele vai quando muda e, de novo, no primeiro estado depois do `ready` da janela
//   principal (o núcleo guarda o último que recebeu); no iPhone, que o recusa, nunca. Com ele ligado, o núcleo atende e
//   liga sem o vídeo, e as telas (também o aviso do canto) não oferecem o vídeo.
// - (Task 7) As saídas. O `sair` (a pessoa na reunião) manda o `sair` à página e resolve no `fim` dela, ou em SAIR_MS.
//   O `fim` da página fecha a vista (a janela normal, se ela estava à vista) e guarda o aviso curto do motivo (`fim`:
//   o texto e uma `vez` nova a cada fim; o `saiu` não diz nada), e a lista é lida de novo. O `estado` `entrada` que a
//   página manda logo antes de cada `fim` não é um fim. A queda (o `estado` `fora`): com a vista à vista, a página
//   mostra o "Você saiu da reunião" dela (o main.tsx tira a reunião do app); escondida (o "Telefone" ou a pausa), a
//   vista fecha com o aviso da conexão que caiu. A sessão do chat que para (a troca de conta, o chat desligado) manda
//   o `sair` e fecha a vista com o aviso do motivo. A sessão do Windows bloqueada vai à página como o `bloqueio`, na
//   entrada e na reunião, e de novo a cada fase que passa a `naReuniao` com ela bloqueada.
// Nada da reunião (o código, o passe, o link, o assunto) vai ao console.
import type { Bridge } from '../bridge';
import { isIos } from '../plataforma';
import type { CallState, IncomingMessage, VideoJanela } from '../state';
import type { ChatCliente, SituacaoChat } from '../chat/cliente';
import type { ReunioesCliente, ResultadoSemPasse } from './cliente';
import { haPausa } from './pausa';
import {
  A_CONEXAO_CAIU,
  A_REUNIAO_ACABOU,
  COMPUTADOR_SAIU_DO_CHAT,
  DESLIGUE_PARA_ENTRAR,
  LINK_SEM_VALOR,
  SAIA_PARA_ENTRAR_EM_OUTRA,
  VOCE_FOI_TIRADO,
  VOCE_SAIU_PORQUE_A_CONTA_MUDOU,
  WEBVIEW2_ANTIGO,
} from './textos';

export type FaseNoApp = 'nenhuma' | 'carregando' | 'naoAbriu' | 'entrada' | 'naReuniao' | 'fora';

export interface VistaNoApp {
  fase: FaseNoApp;
  /** A reunião da vista; null com a fase 'nenhuma'. O assunto é o da resposta do passe ('' sem assunto). */
  reuniao: { codigo: string; assunto: string } | null;
  /** O src do iframe (`<chat>/r/<código>`); null sem iframe. */
  endereco: string | null;
  /** Muda a cada abertura e a cada "Tentar de novo": a chave do iframe (um documento novo). */
  quadro: number;
  /** O microfone do último `estado` da página (false antes do primeiro). */
  microfone: boolean;
  /** O tamanho da janela da reunião. */
  janela: 'grande' | 'telaCheia';
  /** A reunião está escondida dentro do app: o "Telefone", ou a tela de uma ligação por cima (Task 6). */
  escondida: boolean;
  /** A reunião está em pausa por uma ligação (o `pausar` foi à página): a vista fica escondida, com a tela da ligação
   *  e a faixa da tela 13 por cima. */
  pausada: boolean;
  /** O id da ligação que o "Voltar para a reunião" pôs em espera, ou null. */
  emEspera: number | null;
  /** O último fim que a tela tem de dizer (o texto do aviso curto; null não diz nada), com uma `vez` nova a cada fim;
   *  null sem nenhum. Sobrevive ao fechar da vista. */
  fim: { texto: string | null; vez: number } | null;
}

/**
 * O "Voltar para a reunião" da faixa da tela 13 vale com uma ligação só, já atendida: sem a segunda, fora da
 * conferência e da consulta, e sem a sala de vídeo (que não vai para a espera).
 */
export function podeVoltarDaLigacao(l: CallState | null): l is CallState {
  return l !== null && l.second === null && !l.conference && !l.consulting && !l.sala && l.top.phase === 'active';
}

/** Os nomes dos aparelhos das Configurações do app (`""` é o padrão do sistema). */
export interface Aparelhos {
  microfone: string;
  altoFalante: string;
  camera: string;
}

/** Sem o primeiro `pronta` neste tempo, a reunião não abriu. */
export const PRONTA_MS = 15_000;
/** Sem o `fim` neste tempo depois do `sair`, a vista fecha assim mesmo (a Task 7). */
export const SAIR_MS = 2_000;
/** O mínimo do WebView2 para a reunião dentro do app (a escolha 1 da spec). */
export const WEBVIEW2_MINIMO = 131;
/** O mais que o `reuniaoLink` aceita. */
const LINK_MAXIMO = 2048;

/** A versão do WebView2 pelo `Edg/<n>` do userAgent; null sem ele (o Chromium dos testes, por exemplo). */
export function versaoDoWebView2(userAgent: string): number | null {
  const m = /\bEdg\/(\d+)/.exec(userAgent);
  return m === null ? null : Number(m[1]);
}

export type ResultadoDoEntrar = { ok: true } | ResultadoSemPasse;

const SEM_RESULTADO: ResultadoSemPasse = { ok: false, erro: null, outraEmpresa: false };
const FECHADA: Omit<VistaNoApp, 'quadro' | 'fim'> = {
  fase: 'nenhuma',
  reuniao: null,
  endereco: null,
  microfone: false,
  janela: 'grande',
  escondida: false,
  pausada: false,
  emEspera: null,
};
const SEM_APARELHOS: Aparelhos = { microfone: '', altoFalante: '', camera: '' };
const FASES_DA_PAGINA: readonly FaseNoApp[] = ['entrada', 'naReuniao', 'fora'];

/** Os campos de uma mensagem da página, antes de a conferirmos. */
type Mensagem = {
  starsonic?: unknown;
  tipo?: unknown;
  fase?: unknown;
  microfone?: unknown;
  url?: unknown;
  motivo?: unknown;
};

/** O aviso curto de cada motivo do `fim`: o `saiu` não diz nada. */
const AVISO_DO_FIM = new Map<string, string | null>([
  ['saiu', null],
  ['tirado', VOCE_FOI_TIRADO],
  ['acabou', A_REUNIAO_ACABOU],
  ['linkInvalido', LINK_SEM_VALOR],
]);

export class ReuniaoNoApp {
  private readonly reunioes: ReunioesCliente;
  private readonly bridge: Bridge;
  /** O endereço do chat, sem a barra do fim; a origem dele é o `targetOrigin` e a única que a página pode ter. */
  private readonly base: string;
  private readonly origem: string;
  private readonly ouvintes = new Set<() => void>();
  private v: VistaNoApp = { ...FECHADA, quadro: 0, fim: null };
  private elemento: HTMLIFrameElement | null = null;
  /** O passe do Entrar (ou do Tentar de novo), até o primeiro `pronta` que o leva. */
  private passe: string | null = null;
  /** O primeiro `pronta` deste documento já chegou. */
  private jaPronta = false;
  /** A página já recebeu um passe: os `aparelhos` trocados depois vão a ela. */
  private passeEnviado = false;
  private relogio: ReturnType<typeof setTimeout> | undefined;
  /** O pedido do passe do Entrar ou do Tentar de novo está no ar: outro igual não faz nada. */
  private pedindo = false;
  /** Sobe a cada abertura e a cada fechamento: o que volta de um pedido de antes não vale. */
  private abertura = 0;
  private ligacao: CallState | null = null;
  private aparelhosAgora: Aparelhos | null = null;
  /** Um estado já mostrou a ligação do `emEspera` em espera: daí em diante, sair dela tira o `emEspera`. */
  private esperaVista = false;
  /** A janela principal está na frente (a última mensagem `janela`; antes da primeira, false). */
  private frente = false;
  /** O tamanho fixo pedido com a janela fora da frente: vai com a próxima `janela` com o `frente` true. */
  private tamanhoQueEspera: Exclude<VideoJanela, 'normal'> | null = null;
  /** O último `soVoz` que foi ao núcleo; null antes do primeiro estado (e sempre no iPhone). */
  private soVozMandado: boolean | null = null;
  /** O `sair` mandado e ainda sem o `fim`: quem espera, o aviso do fim `saiu` e o relógio dos SAIR_MS. */
  private saindo: { promessa: Promise<void>; resolver: () => void; aviso: string | null } | null = null;
  private relogioDoSair: ReturnType<typeof setTimeout> | undefined;
  /** A sessão do Windows está bloqueada (a última mensagem `sessao`). */
  private bloqueada = false;

  constructor(o: { reunioes: ReunioesCliente; chat: ChatCliente; bridge: Bridge; base: string }) {
    this.reunioes = o.reunioes;
    this.bridge = o.bridge;
    this.base = o.base.replace(/\/+$/, '');
    this.origem = new URL(o.base).origin;
    window.addEventListener('message', (e) => this.aoReceber(e));
    this.bridge.subscribe((msg) => this.daPonte(msg));
    o.chat.assinarSessao({
      evento: () => {},
      conectou: () => {},
      parou: (situacao) => this.sessaoDoChatParou(situacao),
    });
  }

  vista(): VistaNoApp {
    return this.v;
  }

  assinar(f: () => void): () => void {
    this.ouvintes.add(f);
    return () => this.ouvintes.delete(f);
  }

  /** O "Entrar": confere se pode, pede o passe e, com ele, abre a vista e pede o tamanho grande. */
  async entrar(codigo: string): Promise<ResultadoDoEntrar> {
    // O WebView2 antigo não abre a reunião dentro do app: ela abre no navegador (como o "Abrir no navegador"), e o
    // aviso curto diz por quê. Os erros do passe voltam como os de quem abre no navegador.
    const versao = versaoDoWebView2(navigator.userAgent);
    if (versao !== null && versao < WEBVIEW2_MINIMO) {
      const r = await this.reunioes.abrirNoNavegador(codigo);
      if (r.ok) this.reunioes.avisar(WEBVIEW2_ANTIGO);
      return r;
    }
    if (this.ligacao !== null) {
      this.reunioes.avisar(DESLIGUE_PARA_ENTRAR);
      return SEM_RESULTADO;
    }
    if (this.v.reuniao !== null) {
      if (this.v.reuniao.codigo === codigo) {
        this.voltar();
        return { ok: true };
      }
      this.reunioes.avisar(SAIA_PARA_ENTRAR_EM_OUTRA);
      return SEM_RESULTADO;
    }
    if (this.pedindo) return SEM_RESULTADO;
    this.pedindo = true;
    let r;
    try {
      r = await this.reunioes.pedirPasse(codigo);
    } finally {
      this.pedindo = false;
    }
    if (!r.ok) return r;
    // A ligação que chegou enquanto o passe vinha.
    if (this.ligacao !== null) {
      this.reunioes.avisar(DESLIGUE_PARA_ENTRAR);
      return SEM_RESULTADO;
    }
    if (this.v.reuniao !== null) return SEM_RESULTADO;
    this.passe = r.passe;
    this.abrir(codigo, r.reuniao.assunto ?? '');
    this.mandarJanela('grande');
    return { ok: true };
  }

  /** O iframe da vista entrou no documento (o elemento) ou saiu (null). */
  quadroMontado(el: HTMLIFrameElement | null): void {
    this.elemento = el;
  }

  /** "Tentar de novo": outro passe, um documento novo (o `quadro` novo) e os 15 s de novo. */
  async tentarDeNovo(): Promise<void> {
    const reuniao = this.v.reuniao;
    if (this.v.fase !== 'naoAbriu' || reuniao === null || this.pedindo) return;
    this.pedindo = true;
    const abertura = this.abertura;
    await this.reunioes.pedirPasse(reuniao.codigo).then((r) => {
      // Fechada no meio: o fechar já soltou o `pedindo`, e a resposta é de uma abertura que acabou.
      if (abertura !== this.abertura) return;
      this.pedindo = false;
      if (this.v.fase !== 'naoAbriu') return;
      if (!r.ok) {
        if (r.erro !== null) this.reunioes.avisar(r.erro);
        return;
      }
      this.passe = r.passe;
      this.abrir(reuniao.codigo, reuniao.assunto);
    });
  }

  /** O "Abrir no navegador" de "A reunião não abriu.": dando certo, a vista fecha; os erros vão ao aviso curto. */
  async abrirNoNavegador(): Promise<void> {
    const codigo = this.v.reuniao?.codigo;
    if (this.v.fase !== 'naoAbriu' || codigo === undefined) return;
    const abertura = this.abertura;
    const r = await this.reunioes.abrirNoNavegador(codigo);
    if (r.ok) {
      if (abertura === this.abertura) this.fechar();
    } else if (r.erro !== null) {
      this.reunioes.avisar(r.erro);
    }
  }

  /** Fecha a vista sem o `sair` (o "Fechar" de "A reunião não abriu."). A janela volta ao normal. */
  fechar(): void {
    this.fecharCom(undefined);
  }

  /**
   * O "Sair da reunião" com a pessoa na reunião: manda o `sair` e resolve no `fim` da página, ou em SAIR_MS (a vista
   * fecha assim mesmo). Fora da reunião, só fecha a vista. Um segundo `sair` espera o primeiro.
   */
  sair(): Promise<void> {
    return this.sairCom(null);
  }

  /**
   * A sessão do Windows bloqueada ou desbloqueada (a mensagem `sessao`): o `bloqueio` vai à página quando muda, com ela
   * na entrada ou na reunião; a fase que passa a `naReuniao` com a sessão bloqueada o manda de novo (oEstadoDaPagina).
   */
  sessao(bloqueada: boolean): void {
    if (bloqueada === this.bloqueada) return;
    this.bloqueada = bloqueada;
    if (this.v.fase === 'entrada' || this.v.fase === 'naReuniao') this.postar({ tipo: 'bloqueio', ligado: bloqueada });
  }

  private sairCom(aviso: string | null): Promise<void> {
    if (this.saindo !== null) return this.saindo.promessa;
    if (this.v.fase !== 'naReuniao') {
      this.fecharCom(aviso);
      return Promise.resolve();
    }
    let resolver = () => {};
    const promessa = new Promise<void>((r) => {
      resolver = r;
    });
    this.saindo = { promessa, resolver, aviso };
    this.postar({ tipo: 'sair' });
    this.relogioDoSair = setTimeout(() => this.encerrar(null), SAIR_MS);
    return promessa;
  }

  /**
   * O fim da reunião (o `fim` da página, ou os SAIR_MS sem ele): a vista fecha, com o aviso do motivo (o `saiu` e o
   * tempo que acaba dizem o do `sair`, se ele pediu um), e a lista é lida de novo.
   */
  private encerrar(aviso: string | null): void {
    this.fecharCom(aviso ?? this.saindo?.aviso ?? null);
    this.reunioes.reler();
  }

  /**
   * A sessão do chat parou: com a vista aberta, o `sair` e o aviso do motivo. O motivo é o da própria parada: o
   * computador fora do chat (desligado pelo cartão, pela chave recusada, ou com o chat desligado) ou a troca de conta.
   */
  private sessaoDoChatParou(situacao: SituacaoChat): void {
    if (this.v.fase === 'nenhuma') return;
    const saiuDoChat = situacao === 'desligado' || situacao === 'fora';
    void this.sairCom(saiuDoChat ? COMPUTADOR_SAIU_DO_CHAT : VOCE_SAIU_PORQUE_A_CONTA_MUDOU);
  }

  /**
   * Fecha a vista. O `fim` é o aviso curto que a tela diz (null: o fim não diz nada; sem ele, o último fica). Só a
   * vista à vista manda a janela ao normal: escondida, a janela já está nele, e a tela por cima é de uma ligação.
   */
  private fecharCom(fim: string | null | undefined): void {
    if (this.v.fase === 'nenhuma') return;
    const aVista = !this.v.escondida;
    this.abertura += 1;
    this.pedindo = false;
    clearTimeout(this.relogio);
    this.relogio = undefined;
    clearTimeout(this.relogioDoSair);
    this.relogioDoSair = undefined;
    const saindo = this.saindo;
    this.saindo = null;
    this.passe = null;
    this.jaPronta = false;
    this.passeEnviado = false;
    this.esperaVista = false;
    const vez = (this.v.fim?.vez ?? 0) + 1;
    this.mudar({ ...FECHADA, ...(fim === undefined ? {} : { fim: { texto: fim, vez } }) });
    if (aVista) this.mandarJanela('normal');
    saindo?.resolver();
  }

  /** O "Telefone": na reunião, mostra o app de sempre e esconde a vista; antes de entrar, fecha a vista. */
  telefone(): void {
    if (this.v.fase === 'nenhuma') return;
    if (this.v.fase !== 'naReuniao') return this.fechar();
    if (this.v.escondida) return;
    this.mudar({ escondida: true });
    this.mandarJanela('normal');
  }

  /**
   * O "Voltar para a reunião" da faixa da tela 14: a vista de novo, no tamanho em que ela estava. Na pausa de uma
   * ligação, nada: a tela da ligação fica por cima (a volta é a da faixa da tela 13, o voltarDaLigacao).
   */
  voltar(): void {
    if (!this.v.escondida || this.v.pausada) return;
    this.mudar({ escondida: false });
    this.mandarOTamanho();
  }

  /** O "Voltar para a reunião" da faixa da tela 13: a ligação em espera e a reunião de volta. */
  voltarDaLigacao(): void {
    const l = this.ligacao;
    if (!this.v.pausada || !podeVoltarDaLigacao(l)) return;
    this.bridge.send({ cmd: 'hold', on: true });
    // A reunião volta com o estado que mostra a ligação em espera (o haPausa); já em espera, na hora.
    this.esperaVista = l.top.held;
    this.mudar({ emEspera: l.top.id });
    this.acertarAPausa();
  }

  /** O "Voltar à ligação" do cartão da espera: a ligação sai da espera, e a pausa volta (a janela normal, a tela). */
  voltarALigacao(): void {
    if (this.v.emEspera === null) return;
    this.bridge.send({ cmd: 'hold', on: false });
    this.esperaVista = false;
    this.mudar({ emEspera: null });
    this.acertarAPausa();
  }

  telaCheia(ligada: boolean): void {
    if (this.v.fase === 'nenhuma') return;
    this.mandarJanela(ligada ? 'telaCheia' : 'grande');
    this.mudar({ janela: ligada ? 'telaCheia' : 'grande' });
  }

  /** Os aparelhos das Configurações, a cada estado do app: o `aparelhos` vai à página quando eles mudam. */
  aparelhos(a: Aparelhos): void {
    const antes = this.aparelhosAgora;
    this.aparelhosAgora = a;
    const igual = antes?.microfone === a.microfone && antes.altoFalante === a.altoFalante && antes.camera === a.camera;
    if (igual) return;
    if (this.passeEnviado) this.postar({ tipo: 'aparelhos', aparelhos: a });
  }

  /**
   * As ligações de agora (o CallState), a cada estado: o "Entrar" recusa com uma; a pausa começa e acaba com o
   * haPausa (com o `emEspera`, que some quando a ligação dele sai da espera por outro caminho ou acaba). Uma ligação
   * que acaba sem pausa não mexe na janela: o tamanho da reunião é fixo.
   */
  ligacoes(l: CallState | null): void {
    this.ligacao = l;
    this.acertarAEspera();
    this.acertarAPausa();
  }

  /** O `emEspera` some quando a ligação dele acaba, ou quando ela sai da espera depois de um estado a mostrar nela. */
  private acertarAEspera(): void {
    const id = this.v.emEspera;
    if (id === null) return;
    const l = this.ligacao;
    const c = l === null ? null : ([l.top, l.second].find((x) => x !== null && x.id === id) ?? null);
    if (c?.held) {
      this.esperaVista = true;
    } else if (c === null || this.esperaVista) {
      this.esperaVista = false;
      this.mudar({ emEspera: null });
    }
  }

  /**
   * A pausa segue o haPausa. O começo, com a pessoa na reunião: o `pausar`, a vista escondida e a janela normal (no
   * "Telefone", ela já está); antes de a pessoa entrar (a página carregando, "A reunião não abriu.", a entrada ou o
   * `fora`), a ligação fecha a vista, sem faixa e sem pausa. O fim: o `retomar` e a vista de volta, no tamanho em que
   * ela estava (a janela estava no normal, a da tela da ligação).
   */
  private acertarAPausa(): void {
    if (this.v.fase === 'nenhuma') return;
    const ha = haPausa(this.ligacao, this.v.emEspera);
    if (ha === this.v.pausada) return;
    if (ha) {
      if (this.v.fase !== 'naReuniao') {
        this.fechar();
        return;
      }
      this.postar({ tipo: 'pausar' });
      const jaEscondida = this.v.escondida;
      this.mudar({ pausada: true, escondida: true });
      if (!jaEscondida) this.mandarJanela('normal');
      return;
    }
    this.postar({ tipo: 'retomar' });
    this.mudar({ pausada: false, escondida: false });
    this.mandarOTamanho();
  }

  /** O tamanho em que a reunião estava: o grande ou a tela cheia. */
  private mandarOTamanho(): void {
    this.mandarJanela(this.v.janela);
  }

  /**
   * O tamanho da janela que a vista pede. O normal vai na hora, sem o `fixo`, e o fixo que esperava sai. O grande e a
   * tela cheia vão com o `fixo`; com a janela fora da frente, eles esperam a próxima `janela` com o `frente` true (o
   * último vale): eles restaurariam a janela minimizada.
   */
  private mandarJanela(modo: VideoJanela): void {
    this.tamanhoQueEspera = null;
    if (modo === 'normal') {
      this.bridge.send({ cmd: 'videoWindow', modo });
      return;
    }
    if (!this.frente) {
      this.tamanhoQueEspera = modo;
      return;
    }
    this.bridge.send({ cmd: 'videoWindow', modo, fixo: true });
  }

  /**
   * As mensagens do núcleo. O primeiro estado (o do `ready` da janela principal): o `soVoz` de agora, fora do iPhone. A
   * `janela` diz se a janela principal está na frente; com ela de volta, o tamanho fixo que esperava vai.
   */
  private daPonte(msg: IncomingMessage): void {
    if (msg.type === 'state') {
      if (this.soVozMandado === null && !isIos(msg.state)) this.mandarSoVoz();
      return;
    }
    if (msg.type === 'sessao') {
      this.sessao(msg.bloqueada);
      return;
    }
    if (msg.type !== 'janela') return;
    this.frente = msg.frente;
    const modo = this.tamanhoQueEspera;
    if (msg.frente && modo !== null) this.mandarJanela(modo);
  }

  /** O `soVoz` de agora ao núcleo: ligado na fase `naReuniao`, e desligado fora dela. */
  private mandarSoVoz(): void {
    const ligado = this.v.fase === 'naReuniao';
    this.soVozMandado = ligado;
    this.bridge.send({ cmd: 'soVoz', ligado });
  }

  /** A vista abre (ou abre de novo): o documento novo, a fase `carregando` e os 15 s. */
  private abrir(codigo: string, assunto: string): void {
    this.abertura += 1;
    this.jaPronta = false;
    this.passeEnviado = false;
    this.mudar({
      fase: 'carregando',
      reuniao: { codigo, assunto },
      endereco: `${this.base}/r/${codigo}`,
      quadro: this.v.quadro + 1,
      microfone: false,
    });
    clearTimeout(this.relogio);
    this.relogio = setTimeout(() => this.semPronta(), PRONTA_MS);
  }

  private semPronta(): void {
    this.relogio = undefined;
    if (this.v.fase !== 'carregando' || this.jaPronta) return;
    this.passe = null;
    this.mudar({ fase: 'naoAbriu', endereco: null, microfone: false });
  }

  private aoReceber(e: MessageEvent): void {
    const el = this.elemento;
    if (el === null || e.source === null || e.source !== el.contentWindow || e.origin !== this.origem) return;
    const m = e.data as Mensagem | null;
    if (typeof m !== 'object' || m === null || m.starsonic !== 1) return;
    switch (m.tipo) {
      case 'pronta':
        this.aPaginaEstaPronta();
        break;
      case 'estado':
        this.oEstadoDaPagina(m);
        break;
      case 'fim':
        if (typeof m.motivo === 'string' && AVISO_DO_FIM.has(m.motivo)) {
          this.encerrar(AVISO_DO_FIM.get(m.motivo) ?? null);
        }
        break;
      case 'link':
        if (typeof m.url === 'string' && m.url.length <= LINK_MAXIMO && ehHttp(m.url)) {
          this.bridge.send({ cmd: 'reuniaoLink', url: m.url });
        }
        break;
    }
  }

  private aPaginaEstaPronta(): void {
    // A vista que está saindo (o `sair` sem o `fim`, depois da troca de conta ou de qualquer fim) não dá passe: o novo
    // seria da conta de agora, e a página é a da pessoa de antes.
    if (this.v.reuniao === null || this.saindo !== null) return;
    if (!this.jaPronta && this.passe !== null) {
      this.jaPronta = true;
      clearTimeout(this.relogio);
      this.relogio = undefined;
      const passe = this.passe;
      this.passe = null;
      this.passeEnviado = true;
      this.postar({ tipo: 'passe', passe, aparelhos: this.aparelhosAgora ?? SEM_APARELHOS });
      return;
    }
    this.jaPronta = true;
    // Um `pronta` depois do primeiro (a página entra de novo sozinha): um passe novo, e mais nada muda.
    const { codigo } = this.v.reuniao;
    const quadro = this.v.quadro;
    void this.reunioes.pedirPasse(codigo).then((r) => {
      if (!r.ok || this.v.quadro !== quadro || this.v.endereco === null) return;
      this.passeEnviado = true;
      this.postar({ tipo: 'passe', passe: r.passe, aparelhos: this.aparelhosAgora ?? SEM_APARELHOS });
    });
  }

  private oEstadoDaPagina(m: Mensagem): void {
    const fase = FASES_DA_PAGINA.find((f) => f === m.fase);
    if (fase === undefined || typeof m.microfone !== 'boolean' || this.v.endereco === null) return;
    // A página só obedece ao `pausar` na reunião ou entrando nela, e não guarda nada: enquanto a pausa dura, ele vai
    // de novo a cada fase que passa a naReuniao (a página que entrou de novo sozinha, no meio da ligação).
    const entrou = fase === 'naReuniao' && this.v.fase !== 'naReuniao';
    // A reunião escondida (o "Telefone" ou a pausa) que cai: ninguém vê o "Você saiu da reunião" da página, e o app
    // diz o que houve. O `entrada` de antes de cada `fim` não é uma queda: só o `fora` é.
    if (fase === 'fora' && this.v.escondida) {
      this.fecharCom(A_CONEXAO_CAIU);
      return;
    }
    this.mudar({ fase, microfone: m.microfone });
    if (entrou && this.v.pausada) this.postar({ tipo: 'pausar' });
    if (entrou && this.bloqueada) this.postar({ tipo: 'bloqueio', ligado: true });
  }

  private postar(m: object): void {
    this.elemento?.contentWindow?.postMessage({ starsonic: 1, ...m }, this.origem);
  }

  /** Muda a vista e diz às telas, se algo mudou. */
  private mudar(parte: Partial<VistaNoApp>): void {
    const nova = { ...this.v, ...parte };
    const igual = (Object.keys(nova) as Array<keyof VistaNoApp>).every((k) =>
      k === 'reuniao'
        ? nova.reuniao?.codigo === this.v.reuniao?.codigo && nova.reuniao?.assunto === this.v.reuniao?.assunto
        : nova[k] === this.v[k],
    );
    if (igual) return;
    this.v = nova;
    // O `soVoz` vai quando muda (depois do primeiro, que vai com o primeiro estado).
    if (this.soVozMandado !== null && (nova.fase === 'naReuniao') !== this.soVozMandado) this.mandarSoVoz();
    for (const f of [...this.ouvintes]) f();
  }
}

/** O endereço tem o esquema http ou https. */
function ehHttp(url: string): boolean {
  try {
    const { protocol } = new URL(url);
    return protocol === 'http:' || protocol === 'https:';
  } catch {
    return false;
  }
}
