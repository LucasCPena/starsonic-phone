// O fechar da janela (e o "Atualizar agora") com a pessoa na reunião (plano 3b, Task 7): "Sair da reunião?", o que
// acontece ("Fechar a janela tira você da reunião."), o "Continuar na reunião" e o "Sair da reunião". Um <dialog> modal
// (o showModal, como o EncerrarSala, que é o molde), montado na camada do app, fora da vista (inerte quando escondida) e
// da tela de baixo (inerte quando a vista cobre). O foco começa no "Continuar na reunião", e o Esc é ele; os dois
// fecham com o close() antes de avisar, para o foco voltar a quem o tinha. Com o `sair` no ar (`saindo`), a pergunta
// continua até a vista fechar: o "Continuar" e o Esc não fazem nada, e o "Sair da reunião" fica `aria-disabled` e
// ignora o clique (um `disabled` com o foco o jogaria para o fundo). No Windows, o segundo clique de um clique duplo é
// ignorado nos dois botões, e quem cairia na tela de baixo (a pergunta já fechou) é barrado por um instante. Se a
// pergunta some sozinha com o foco dentro (o fim da reunião, a queda), o foco vai para um controle da tela que fica.
import type { VNode } from 'preact';
import { useLayoutEffect, useRef } from 'preact/hooks';
import { semSegundoClique } from '../../plataforma';
import { CONTINUAR_NA_REUNIAO, FECHAR_TIRA_DA_REUNIAO, SAIR_DA_REUNIAO, SAIR_DA_REUNIAO_PERGUNTA } from '../textos';

/** O primeiro controle da tela que fica: a página da reunião à vista, ou o primeiro botão ou campo de um `main`. */
const CONTROLES_QUE_FICAM = [
  '.reuniao-vista:not(.reuniao-vista-escondida) iframe',
  'main :is(input, button, [tabindex]):not([disabled], [tabindex="-1"])',
];

/** O primeiro controle da tela que fica, na ordem acima, fora de uma parte inerte (a tela de baixo sob a vista). */
function controleQueFica(): HTMLElement | null {
  for (const seletor of CONTROLES_QUE_FICAM) {
    const alvo = [...document.querySelectorAll<HTMLElement>(seletor)].find((e) => e.closest('[inert]') === null);
    if (alvo) return alvo;
  }
  return null;
}
/** Quanto tempo o segundo clique de um clique duplo ainda é barrado. */
const CLIQUE_DUPLO_MS = 600;

/** Barra o segundo clique de um clique duplo (o `detail` 2 ou mais) por um instante: ele cairia na tela de baixo. */
function barrarOSegundoClique(): void {
  const barrar = (e: MouseEvent) => {
    if (e.detail > 1) {
      e.stopPropagation();
      e.preventDefault();
    }
  };
  window.addEventListener('click', barrar, true);
  setTimeout(() => window.removeEventListener('click', barrar, true), CLIQUE_DUPLO_MS);
}

interface Props {
  /** O `sair` está no ar: o segundo clique no "Sair" e o "Continuar" não fazem nada. */
  saindo: boolean;
  /** A plataforma é o Windows (não o iPhone): o segundo clique de um clique duplo é ignorado. */
  noWindows: boolean;
  /** O "Continuar na reunião" e o Esc. */
  onContinuar(): void;
  onSair(): void;
}

export function Fechar({ saindo, noWindows, onContinuar, onSair }: Props): VNode {
  const ref = useRef<HTMLDialogElement>(null);
  const saindoRef = useRef(saindo);
  saindoRef.current = saindo;
  // O continuar de agora para o `cancel` do Esc, que o efeito ouve uma vez só.
  const continuarRef = useRef<() => void>(() => {});
  const continuar = () => {
    if (saindoRef.current) return;
    if (noWindows) barrarOSegundoClique();
    ref.current?.close();
    onContinuar();
  };
  continuarRef.current = continuar;

  useLayoutEffect(() => {
    const dialogo = ref.current!;
    if (!dialogo.open) dialogo.showModal();
    const esc = (e: Event) => {
      e.preventDefault();
      continuarRef.current();
    };
    dialogo.addEventListener('cancel', esc);
    return () => {
      dialogo.removeEventListener('cancel', esc);
      // A pergunta saiu sozinha com o diálogo aberto (o fim, a queda): o foco que estava nele iria para o `body`.
      const foco = document.activeElement;
      if (dialogo.open && (dialogo.contains(foco) || foco === null || foco === document.body)) {
        requestAnimationFrame(() => controleQueFica()?.focus());
      }
    };
  }, []);

  return (
    <dialog
      ref={ref}
      class="encerrar fechar-reuniao"
      role="alertdialog"
      aria-labelledby="fechar-titulo"
      aria-describedby="fechar-texto"
    >
      <h2 id="fechar-titulo">{SAIR_DA_REUNIAO_PERGUNTA}</h2>
      <p id="fechar-texto">{FECHAR_TIRA_DA_REUNIAO}</p>
      <div class="encerrar-botoes">
        <button
          type="button"
          class="encerrar-cancelar"
          autofocus
          aria-disabled={saindo ? 'true' : undefined}
          onClick={semSegundoClique(noWindows, continuar)}
        >
          {CONTINUAR_NA_REUNIAO}
        </button>
        <button
          type="button"
          class="encerrar-ok"
          aria-disabled={saindo ? 'true' : undefined}
          onClick={semSegundoClique(noWindows, () => {
            if (saindo) return;
            if (noWindows) barrarOSegundoClique();
            onSair();
          })}
        >
          {SAIR_DA_REUNIAO}
        </button>
      </div>
    </dialog>
  );
}
