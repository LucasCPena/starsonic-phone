// Os cartões da ligação por cima da reunião dentro do app, no alto e no meio da página (o quadro, tela 12). O da
// ligação que toca: o avatar, "Ligação de <nome ou número>", "<ramal ou número> · tocando" (só "tocando" sem o nome,
// como o cartão da segunda na tela da ligação), o "Recusar" (o reject) e o "Atender" (o answer sem o vídeo: numa
// reunião, as ligações são só de voz), com esses nomes para o leitor de tela, e a linha "Atender tira você da reunião
// enquanto a ligação durar.". Com duas tocando, o cartão é o da de cima. O da ligação que o "Voltar para a reunião" pôs
// em espera: "<nome ou número> em espera", o "Voltar à ligação" e o "Desligar" (o hangup dela). Cada cartão é uma seção
// com o nome do título. Os botões mudam a tela: eles ignoram o segundo clique de um clique duplo (o semSegundoClique),
// como os da tela da ligação (a reunião é só do Windows). Quem liga é dito ao leitor de tela pela região da vista
// (o avisoDaLigacao, na Reuniao.tsx), fora do cartão: o foco costuma estar na página da reunião. O cartão que sai com
// o foco dentro dele (o Recusar e o Desligar o tiram com o foco no botão) manda o foco para a página da reunião (o
// onSaiuComOFoco), e não para o fundo.
import type { RefObject, VNode } from 'preact';
import { useLayoutEffect, useRef } from 'preact/hooks';
import { contactNumberLine, nameOrNumber } from '../../format';
import { IconPhone } from '../../icons';
import { semSegundoClique } from '../../plataforma';
import { Avatar } from '../../screens/controlesDaLigacao';
import type { CallCard, CallState } from '../../state';
import type { Send } from '../../types';
import {
  ATENDER,
  ATENDER_TIRA_DA_REUNIAO,
  DESLIGAR,
  emEsperaDe,
  ligacaoDe,
  RECUSAR,
  tocando,
  VOLTAR_A_LIGACAO,
} from '../textos';

/** A recebida que toca: a de cima, ou a segunda (fora da conferência), como o answer e o reject do núcleo a acham. */
function aQueToca(l: CallState): CallCard | null {
  if (l.top.incoming && l.top.phase === 'ringing') return l.top;
  return !(l.conference && l.second !== null) && l.secondKind === 'ringing' ? l.second : null;
}

/** A linha de baixo do cartão que toca: "<ramal ou número> · tocando" (só "tocando" sem o nome). */
function linhaDoToque(c: CallCard): string {
  return tocando(c.name ? contactNumberLine(c.number) : null);
}

/**
 * O que a região da vista anuncia: "Ligação de <nome ou número>, <a linha de baixo>" com uma ligação tocando no
 * cartão; '' sem ela (também com o cartão da espera).
 */
export function avisoDaLigacao(l: CallState | null): string {
  const toca = l === null ? null : aQueToca(l);
  return toca === null ? '' : `${ligacaoDe(nameOrNumber(toca))}, ${linhaDoToque(toca)}`;
}

interface Props {
  ligacao: CallState;
  /** O id da ligação que o "Voltar para a reunião" pôs em espera, ou null. */
  emEspera: number | null;
  send: Send;
  /** O "Voltar à ligação" (o ReuniaoNoApp.voltarALigacao). */
  onVoltarALigacao(): void;
  /** O cartão saiu do documento com o foco dentro dele: o foco vai para a página da reunião. */
  onSaiuComOFoco(): void;
}

/** O cartão de agora por cima da reunião: o da ligação que toca, ou o da ligação em espera; sem os dois, nenhum. */
export function CartaoDaLigacao({ ligacao: l, emEspera, send, onVoltarALigacao, onSaiuComOFoco }: Props): VNode | null {
  const toca = aQueToca(l);
  if (toca) return <CartaoQueToca card={toca} send={send} onSaiuComOFoco={onSaiuComOFoco} />;
  const espera = emEspera === null ? null : ([l.top, l.second].find((c) => c !== null && c.id === emEspera) ?? null);
  if (!espera) return null;
  return (
    <CartaoDaEspera card={espera} send={send} onVoltarALigacao={onVoltarALigacao} onSaiuComOFoco={onSaiuComOFoco} />
  );
}

/**
 * O cartão que sai do documento com o foco dentro dele: o `aoSair` (o foco iria para o fundo). A limpeza do efeito
 * roda antes de a seção sair do documento, com o foco ainda nela; cada cartão é um componente, e a troca de um pelo
 * outro também conta.
 */
function useFocoQueSai(secao: RefObject<HTMLElement>, aoSair: () => void): void {
  const saida = useRef(aoSair);
  saida.current = aoSair;
  useLayoutEffect(() => {
    const el = secao.current;
    return () => {
      if (el !== null && el.contains(document.activeElement)) saida.current();
    };
  }, []);
}

interface PropsDoCartao {
  card: CallCard;
  send: Send;
  onSaiuComOFoco(): void;
}

/** O cartão da ligação que toca (o quadro, tela 12). */
function CartaoQueToca({ card, send, onSaiuComOFoco }: PropsDoCartao): VNode {
  const secao = useRef<HTMLElement>(null);
  useFocoQueSai(secao, onSaiuComOFoco);
  const titulo = ligacaoDe(nameOrNumber(card));
  return (
    <section ref={secao} class="cartao-ligacao" aria-label={titulo}>
      <div class="cartao-ligacao-linha">
        <Avatar card={card} />
        <span class="cartao-ligacao-textos">
          <span class="cartao-ligacao-titulo">{titulo}</span>
          <span class="cartao-ligacao-sub">{linhaDoToque(card)}</span>
        </span>
        <button
          type="button"
          class="cartao-ligacao-redondo cartao-ligacao-recusar"
          aria-label={RECUSAR}
          title={RECUSAR}
          onClick={semSegundoClique(true, () => send({ cmd: 'reject' }))}
        >
          <IconPhone class="ic-hang" />
        </button>
        <button
          type="button"
          class="cartao-ligacao-redondo cartao-ligacao-atender"
          aria-label={ATENDER}
          title={ATENDER}
          onClick={semSegundoClique(true, () => send({ cmd: 'answer' }))}
        >
          <IconPhone />
        </button>
      </div>
      <p class="cartao-ligacao-nota">{ATENDER_TIRA_DA_REUNIAO}</p>
    </section>
  );
}

/** O cartão da ligação que o "Voltar para a reunião" pôs em espera: o nome em espera e os dois botões. */
function CartaoDaEspera(p: PropsDoCartao & { onVoltarALigacao(): void }): VNode {
  const { card, send, onSaiuComOFoco, onVoltarALigacao } = p;
  const secao = useRef<HTMLElement>(null);
  useFocoQueSai(secao, onSaiuComOFoco);
  const titulo = emEsperaDe(nameOrNumber(card));
  return (
    <section ref={secao} class="cartao-ligacao" aria-label={titulo}>
      <div class="cartao-ligacao-linha">
        <Avatar card={card} />
        <span class="cartao-ligacao-textos">
          <span class="cartao-ligacao-titulo">{titulo}</span>
        </span>
      </div>
      <div class="cartao-ligacao-botoes">
        <button type="button" class="cartao-ligacao-voltar" onClick={semSegundoClique(true, onVoltarALigacao)}>
          {VOLTAR_A_LIGACAO}
        </button>
        <button
          type="button"
          class="cartao-ligacao-desligar"
          onClick={semSegundoClique(true, () => send({ cmd: 'hangup', id: card.id }))}
        >
          {DESLIGAR}
        </button>
      </div>
    </section>
  );
}
