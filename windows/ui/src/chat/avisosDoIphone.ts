// (iPhone 1.0) As notificações do chat que o iPhone tira da tela (o chatClearNotices; spec das telas novas do iPhone,
// 4.3 e 6.2). O ChatCliente, só no modo iPhone, passa a cada vista nova e a cada `janela` a pessoa da vez, as conversas
// e o `frente`:
// - com o app na frente, cada conversa lida (as não lidas em 0) com uma última mensagem mais nova que a guardada (sem
//   guardada, qualquer última) manda o id dela, e a última fica guardada: a conversa lida aqui (a aberta com o app na
//   frente) ou em outro aparelho (o evento `lida`) e, na primeira lista, cada conversa já lida, uma vez só;
// - fora da frente, nada: fica para a próxima `janela` na frente;
// - a pessoa que sai (para outra, ou para nenhuma: o Sair, o chat desligado ou tirado) manda o 0 (todas as do chat) e
//   esquece o que guardou; a primeira pessoa (a abertura do app) não manda.
import type { Conversa } from './tipos';

export class AvisosDoIphone {
  /** A pessoa da vez (null: nenhuma). */
  private eu: number | null = null;
  /** Por conversa, o id da última mensagem até onde as notificações dela já saíram. */
  private readonly tiradas = new Map<number, number>();

  constructor(private readonly mandar: (conversa: number) => void) {}

  vista(eu: number | null, conversas: Conversa[], frente: boolean): void {
    if (eu !== this.eu) {
      if (this.eu !== null) this.mandar(0);
      this.eu = eu;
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
