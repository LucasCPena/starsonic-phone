// A aba Mapa (os quadros MapaJanela, MapaGrande e MapaFora; docs/chat-protocolo.md, seção 13). Na janela normal: o
// título com o "Ver todos", a área do mapa de 262 px e a lista embaixo. Na grande (720 px ou mais): a lista à esquerda,
// com 380 px, e a área do mapa à direita, com o "Ver todos" no canto de cima e a linha do foco com o fundo ciano.
// Fora do expediente, o cartão "Fora do expediente" com a volta da localização fica por cima da área do mapa, e a lista
// só tem o Pausar e o Retomar. A área do mapa é o `Mapa` (Mapa.tsx); o "Ver todos" e o cartão ficam por cima.
// - O foco é do `Foco` (tipos.ts): um clique num nome ou no "Ver todos" dá uma `vez` nova.
// - Um relógio só, a cada 15 s: o `agora` das idades da lista (e, depois, do mapa).
// - O Pausar e o Retomar dizem a falha num toast (o `avisar` do app). A posição não vai a lugar nenhum além da vista.
import { useCallback, useEffect, useRef, useState } from 'preact/hooks';
import { useJanelaGrande } from '../layout';
import type { Send } from '../types';
import type { MapaCliente } from './cliente';
import { linhaDoExpediente, voltaDaLocalizacao } from './estado';
import { Lista } from './Lista';
import { Mapa, type Memoria } from './Mapa';
import {
  FORA_DO_EXPEDIENTE,
  MAPA,
  MOTORISTAS,
  O_MAPA,
  PAUSAR_FALHOU,
  RETOMAR_FALHOU,
  VER_TODOS,
} from './textos';
import type { Foco, Motorista, VistaMapa } from './tipos';

export type { Foco } from './tipos';

/** De quanto em quanto tempo o `agora` da lista anda. */
const RELOGIO_MS = 15_000;
const FUSO_DO_PC = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

interface Props {
  vista: VistaMapa;
  cliente: Pick<MapaCliente, 'pausar' | 'retomar' | 'imagem'>;
  send: Send;
  /** O toast do app. */
  avisar(texto: string): void;
}

export function Aba({ vista, cliente, send, avisar }: Props) {
  const grande = useJanelaGrande();
  const [foco, setFoco] = useState<Foco>({ id: null, vez: 0 });
  const [agora, setAgora] = useState(() => Date.now());
  useEffect(() => {
    const t = setInterval(() => setAgora(Date.now()), RELOGIO_MS);
    return () => clearInterval(t);
  }, []);
  // Uma vista nova (uma posição que chegou) refaz o `agora`: sem isto, a idade sairia menor do que é, até 15 s.
  useEffect(() => setAgora(Date.now()), [vista]);

  // A vista do mapa passa de um `Mapa` ao seguinte quando a janela troca de forma (o mapa é refeito).
  const memoria = useRef<Memoria | null>(null);
  const focar = useCallback((id: number | null) => setFoco((f) => ({ id, vez: f.vez + 1 })), []);
  const pausa = async (m: Motorista) => {
    const { id } = m.pessoa;
    const retomando = m.pausa !== null;
    const ok = await (retomando ? cliente.retomar(id) : cliente.pausar(id));
    if (!ok) avisar(retomando ? RETOMAR_FALHOU : PAUSAR_FALHOU);
  };

  // A `imagem` usa o `this` do cliente.
  const imagem = useCallback<MapaCliente['imagem']>((z, x, y, sinal) => cliente.imagem(z, x, y, sinal), [cliente]);
  const fuso = vista.expediente?.fuso ?? FUSO_DO_PC();
  const lista = (
    <Lista
      motoristas={vista.motoristas}
      dentro={vista.dentro}
      fuso={fuso}
      agora={agora}
      pendentes={vista.pendentes}
      grande={grande}
      foco={foco}
      onFocar={focar}
      onLigar={(ramal) => send({ cmd: 'dial', numero: ramal, contato: true })}
      onPausa={(m) => void pausa(m)}
    />
  );
  const verTodos = vista.dentro && (
    <button type="button" class="mapa-botao mapa-ver-todos" onClick={() => focar(null)}>
      {VER_TODOS}
    </button>
  );
  const volta = vista.dentro ? null : voltaDaLocalizacao(vista.muda, fuso, agora);
  const area = (
    <>
      <Mapa vista={vista} grande={grande} foco={foco} agora={agora} imagem={imagem} memoria={memoria} />
      {!vista.dentro && (
        <div class="mapa-cartao">
          <div class="mapa-cartao-titulo">{FORA_DO_EXPEDIENTE}</div>
          {volta && <div class="mapa-cartao-texto">{volta}</div>}
        </div>
      )}
    </>
  );

  if (grande) {
    const ate = linhaDoExpediente(vista.dentro, vista.muda, fuso, agora);
    return (
      <div class="mapa-aba mapa-aba-grande">
        <aside class="mapa-painel" aria-label={MOTORISTAS}>
          <div class="mapa-cab">
            <h1 class="mapa-titulo">{MAPA}</h1>
            {ate && <span class="mapa-expediente">{ate}</span>}
          </div>
          {lista}
        </aside>
        <section class={vista.dentro ? 'mapa-area' : 'mapa-area mapa-area-fora'} aria-label={O_MAPA}>
          {area}
          {verTodos && <div class="mapa-canto">{verTodos}</div>}
        </section>
      </div>
    );
  }
  return (
    <div class="mapa-aba">
      <div class="mapa-cab">
        <h1 class="mapa-titulo">{MAPA}</h1>
        {verTodos}
      </div>
      <div class={vista.dentro ? 'mapa-area' : 'mapa-area mapa-area-fora'}>{area}</div>
      {lista}
    </div>
  );
}
