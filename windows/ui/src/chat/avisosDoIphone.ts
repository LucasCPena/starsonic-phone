// (iPhone 1.0) As notificações do chat que o iPhone tira da tela (o chatClearNotices; spec das telas novas do iPhone,
// 4.3 e 6.2). O ChatCliente, só no modo iPhone, passa a cada vista nova e a cada `janela` a pessoa da vez, as conversas
// e o `frente`:
// - com o app na frente, cada conversa lida (as não lidas em 0) com uma última mensagem mais nova que a guardada (sem
//   guardada, qualquer última) manda o id dela, e a última fica guardada: a conversa lida aqui (a aberta com o app na
//   frente) ou em outro aparelho (o evento `lida`) e, na primeira lista, cada conversa já lida, uma vez só;
// - fora da frente, nada: fica para a próxima `janela` na frente;
// - a pessoa que sai (para outra, ou para nenhuma: o Sair, o chat desligado ou tirado) manda o 0 (todas as do chat) e
//   esquece o que guardou; outra pessoa que entra (depois da troca ou de um Sair) manda o 0 de novo: no meio, o
//   servidor ainda mandava a este iPhone as mensagens da pessoa de antes. A troca de pessoa passa sempre por nenhuma
//   (o cliente esvazia a vista antes de a outra entrar), e manda o 0 duas vezes. A primeira pessoa (a abertura do app)
//   não manda, nem a mesma pessoa que entra de novo.
import type { Conversa } from './tipos';

export class AvisosDoIphone {
  /** A pessoa da vez (null: nenhuma). */
  private eu: number | null = null;
  /** A última pessoa que entrou nesta abertura do app: a da vez ou, depois de um Sair, a de antes. */
  private ultima: number | null = null;
  /** Por conversa, o id da última mensagem até onde as notificações dela já saíram. */
  private readonly tiradas = new Map<number, number>();

  constructor(private readonly mandar: (conversa: number) => void) {}

  vista(eu: number | null, conversas: Conversa[], frente: boolean): void {
    if (eu !== this.eu) {
      const outraQueEntra = this.eu === null && eu !== null && this.ultima !== null && eu !== this.ultima;
      if (this.eu !== null || outraQueEntra) this.mandar(0);
      this.eu = eu;
      if (eu !== null) this.ultima = eu;
      this.tiradas.clear();
    }
    if (!frente || eu === null) return;
    for (const c of conversas) {
      const ultima = c.ultima?.id;
      if (ultima === undefined || c.naoLidas !== 0 || ultima <= (this.tiradas.get(c.id) ?? 0)) continue;
      this.tiradas.set(c.id, ultima);
      this.mandar(c.id);
    }
  }
}
