// (iPhone 1.0) A explicação da localização (spec das telas novas do iPhone, 4.5 e 16), como o ExplainScreen do Android
// (location/ExplainScreen.kt): ela toma a tela principal (sem o cabeçalho e sem as abas) quando a pessoa passa a mandar a
// posição e ainda não a viu nesta ligação ao chat (o `explicada` do estado; o main.tsx decide quando). O título, os cinco
// itens com os ícones (o relógio, o mapa, o X, o cadeado e a saída), a frase do pedido (o texto rola quando não cabe) e,
// fixo no fim da tela, o Continuar: ele manda o `locationExplained` (o núcleo grava a marca e o hospedeiro pede a
// permissão em dois passos) e fica desligado depois do primeiro toque, até o estado com o `explicada` tirar a explicação
// da tela. Sem esse estado em 5 s (o núcleo não gravou a marca: o iPhone sem espaço), ela sai mesmo assim (o
// `onPassou`): a tela principal nunca fica presa atrás de um botão desligado.
import { useEffect, useRef, useState } from 'preact/hooks';
import { IconClock, IconClose, IconExit, IconLock, IconMapa } from '../icons';
import type { Send } from '../types';
import { A_SUA_EMPRESA_LIGOU, CONTINUAR, itensDaExplicacao, PEDIDO_DAS_PERMISSOES } from './textos';

/** Os ícones dos cinco itens, na ordem deles. */
const ICONES = [IconClock, IconMapa, IconClose, IconLock, IconExit];
const ID_DO_TITULO = 'explicacao-titulo';
/** Sem o estado com a `explicada` nesse tempo depois do Continuar (o núcleo não gravou a marca), a explicação sai. */
const ESPERA_DA_MARCA_MS = 5000;

interface Props {
  empresa: string;
  expediente: string;
  send: Send;
  /** O Continuar sem o estado com a `explicada` em 5 s: a explicação sai para a pessoa, até o app abrir de novo. */
  onPassou(): void;
}

export function Explicacao({ empresa, expediente, send, onPassou }: Props) {
  const [continuou, setContinuou] = useState(false);
  // A espera conta do toque (ela começa no clique, e não num efeito depois do quadro seguinte) e sai com a explicação:
  // a que vence depois de a explicação sair (o estado com a `explicada`) não deixa marca para uma ligação nova.
  const espera = useRef<ReturnType<typeof setTimeout>>();
  useEffect(() => () => clearTimeout(espera.current), []);
  return (
    <main class="explicacao" aria-labelledby={ID_DO_TITULO}>
      {/* O texto rola pelo teclado também (o tabIndex), quando não cabe em cima do Continuar. */}
      <div class="explicacao-texto" tabIndex={0}>
        <h1 class="explicacao-titulo" id={ID_DO_TITULO}>
          {A_SUA_EMPRESA_LIGOU}
        </h1>
        <ul class="explicacao-itens">
          {itensDaExplicacao(empresa, expediente).map((item, i) => {
            const Icone = ICONES[i];
            return (
              <li key={i} class="explicacao-item">
                <Icone size="sm" />
                <span>{item}</span>
              </li>
            );
          })}
        </ul>
        <p class="explicacao-pedido">{PEDIDO_DAS_PERMISSOES}</p>
      </div>
      <button
        type="button"
        class="btn btn-cyan btn-block explicacao-continuar"
        disabled={continuou}
        onClick={() => {
          setContinuou(true);
          send({ cmd: 'locationExplained' });
          espera.current = setTimeout(onPassou, ESPERA_DA_MARCA_MS);
        }}
      >
        {CONTINUAR}
      </button>
    </main>
  );
}
