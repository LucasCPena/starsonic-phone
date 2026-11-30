// O fechar da janela (e o "Atualizar agora") com a pessoa na reunião (plano 3b, Task 7): "Sair da reunião?", o que
// acontece ("Fechar a janela tira você da reunião."), o "Continuar na reunião" e o "Sair da reunião". Um <dialog> modal
// (o showModal, como o EncerrarSala), montado na camada do app, fora da vista (inerte quando escondida) e da tela de
// baixo (inerte quando a vista cobre). O foco começa no "Continuar na reunião", e o Esc é ele; os dois fecham com o
// close() antes de avisar, para o foco voltar a quem o tinha. Com o `sair` no ar, o "Sair da reunião" fica
// `aria-disabled` e ignora o clique (um `disabled` com o foco o jogaria para o fundo); a pergunta continua até a vista
// fechar.
import type { VNode } from 'preact';
import { useLayoutEffect, useRef } from 'preact/hooks';
import { CONTINUAR_NA_REUNIAO, FECHAR_TIRA_DA_REUNIAO, SAIR_DA_REUNIAO, SAIR_DA_REUNIAO_PERGUNTA } from '../textos';

interface Props {
  /** O `sair` está no ar: o segundo clique não faz nada. */
  saindo: boolean;
  /** O "Continuar na reunião" e o Esc. */
  onContinuar(): void;
  onSair(): void;
}

export function Fechar({ saindo, onContinuar, onSair }: Props): VNode {
  const ref = useRef<HTMLDialogElement>(null);
  // O continuar de agora para o `cancel` do Esc, que o efeito ouve uma vez só.
  const continuarRef = useRef<() => void>(() => {});
  const continuar = () => {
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
    return () => dialogo.removeEventListener('cancel', esc);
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
        <button type="button" class="encerrar-cancelar" autofocus onClick={continuar}>
          {CONTINUAR_NA_REUNIAO}
        </button>
        <button
          type="button"
          class="encerrar-ok"
          aria-disabled={saindo ? 'true' : undefined}
          onClick={() => {
            if (!saindo) onSair();
          }}
        >
          {SAIR_DA_REUNIAO}
        </button>
      </div>
    </dialog>
  );
}
