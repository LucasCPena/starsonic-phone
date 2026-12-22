// (iPhone 1.0) A explicação da localização (spec das telas novas do iPhone, 4.5 e 16), como o ExplainScreen do Android
// (location/ExplainScreen.kt): ela toma a tela principal (sem o cabeçalho e sem as abas) quando a pessoa passa a mandar a
// posição e ainda não a viu nesta ligação ao chat (o `explicada` do estado; o main.tsx decide quando). O título, os cinco
// itens com os ícones (o relógio, o mapa, o X, o cadeado e a saída), a frase do pedido (o texto rola quando não cabe) e,
// fixo no fim da tela, o Continuar: ele manda o `locationExplained` (o núcleo grava a marca e o hospedeiro pede a
// permissão em dois passos) e fica desligado depois do primeiro toque, até o estado com o `explicada` tirar a explicação
// da tela.
import { useState } from 'preact/hooks';
import { IconClock, IconClose, IconExit, IconLock, IconMapa } from '../icons';
import type { Send } from '../types';
import { A_SUA_EMPRESA_LIGOU, CONTINUAR, itensDaExplicacao, PEDIDO_DAS_PERMISSOES } from './textos';

/** Os ícones dos cinco itens, na ordem deles. */
const ICONES = [IconClock, IconMapa, IconClose, IconLock, IconExit];
const ID_DO_TITULO = 'explicacao-titulo';

export function Explicacao({ empresa, expediente, send }: { empresa: string; expediente: string; send: Send }) {
  const [continuou, setContinuou] = useState(false);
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
        }}
      >
        {CONTINUAR}
      </button>
    </main>
  );
}
