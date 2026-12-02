// A lista dos motoristas da aba Mapa (os quadros MapaJanela, MapaGrande e MapaFora): na ordem da vista (a do servidor,
// por nome), o nome e o ramal, o estado (estado.ts) e os botões. Na janela normal, o Ligar e o Pausar são redondos; na
// grande, escritos. O Retomar é sempre escrito. Fora do expediente, só o Pausar ou o Retomar (sem o Ligar e sem estado,
// a não ser o da pausa), com a nota em cima. O Pausar e o Retomar ficam desligados (aria-disabled, que não tira o foco)
// enquanto o pedido do motorista vai. A posição nunca sai daqui: só o nome, o ramal e o estado são texto.
import { IconPause, IconPhone } from '../icons';
import { semSegundoClique } from '../plataforma';
import { estadoDoMotorista } from './estado';
import {
  AVISO_FORA_DO_EXPEDIENTE,
  LIGAR,
  ligarPara,
  PAUSAR,
  pausarMotorista,
  RETOMAR,
  retomarMotorista,
} from './textos';
import type { Foco, Motorista } from './tipos';

interface Props {
  motoristas: Motorista[];
  dentro: boolean;
  fuso: string;
  agora: number;
  pendentes: Set<number>;
  grande: boolean;
  foco: Foco;
  onFocar(id: number): void;
  onLigar(ramal: string): void;
  /** O Pausar (ou, com a pausa, o Retomar) do motorista. */
  onPausa(m: Motorista): void;
}

export function Lista({ motoristas, dentro, fuso, agora, pendentes, grande, foco, onFocar, onLigar, onPausa }: Props) {
  return (
    <div class={dentro ? 'mapa-lista-caixa' : 'mapa-lista-caixa mapa-lista-caixa-fora'}>
      {!dentro && <p class="mapa-nota">{AVISO_FORA_DO_EXPEDIENTE}</p>}
      <ul class="mapa-lista">
        {motoristas.map((m) => {
          const { id, nome, ramal } = m.pessoa;
          const estado = estadoDoMotorista(m, agora, dentro, fuso);
          const pausada = m.pausa !== null;
          const ocupado = pendentes.has(id);
          // O Pausar é escrito na janela grande e fora do expediente; na normal, dentro dele, é redondo.
          const escrito = grande || !dentro;
          const nomeEramal = `${nome} · ${ramal}`;
          // Só a linha de quem está no mapa: o foco em quem saiu dele (pausa, fora do expediente) não pinta nada.
          const selecionada = grande && estado.noMapa && foco.id === id;
          const texto = (
            <>
              <span class={estado.cinza ? 'mapa-nome-texto mapa-cinza' : 'mapa-nome-texto'}>{nomeEramal}</span>
              {estado.texto !== '' && <span class="mapa-sub">{estado.texto}</span>}
            </>
          );
          return (
            <li key={id} class={selecionada ? 'mapa-linha mapa-linha-sel' : 'mapa-linha'}>
              {estado.noMapa ? (
                <button type="button" class="mapa-nome" onClick={() => onFocar(id)}>
                  {texto}
                </button>
              ) : (
                <div class="mapa-nome">{texto}</div>
              )}
              <div class="mapa-acoes">
                {dentro &&
                  (grande ? (
                    <button
                      type="button"
                      class="mapa-botao"
                      aria-label={ligarPara(nome)}
                      onClick={semSegundoClique(true, () => onLigar(ramal))}
                    >
                      {LIGAR}
                    </button>
                  ) : (
                    <button
                      type="button"
                      class="mapa-redondo"
                      aria-label={ligarPara(nome)}
                      onClick={semSegundoClique(true, () => onLigar(ramal))}
                    >
                      <IconPhone />
                    </button>
                  ))}
                {/* Um só botão: o Pausar vira o Retomar no mesmo lugar (o foco fica nele). */}
                <button
                  type="button"
                  class={pausada ? 'mapa-botao mapa-botao-ciano' : escrito ? 'mapa-botao' : 'mapa-redondo'}
                  aria-label={pausada ? retomarMotorista(nome) : pausarMotorista(nome)}
                  aria-disabled={ocupado ? 'true' : undefined}
                  onClick={() => !ocupado && onPausa(m)}
                >
                  {pausada ? RETOMAR : escrito ? PAUSAR : <IconPause />}
                </button>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
