// (iPhone 1.0) A aba Chat do iPhone fora do chat (o convite do Android, chat/telas/ChatTab.kt, no desenho da primeira vez
// do PC, o quadro Vazio): o título, o ícone, "Ligue este iPhone ao chat da empresa para conversar com os colegas." e o
// "Ligar ao chat", que abre Configurações → Chat da empresa. No iPhone tirado do chat (o `fora`), também ele: o app
// esquece a ligação, e a pessoa liga de novo com o código.
import { IconMessage } from '../../icons';
import { CHAT, LIGAR_AO_CHAT, LIGUE_ESTE_IPHONE } from '../textos';

export function Convite({ onLigar }: { onLigar(): void }) {
  return (
    <div class="body scroll chat">
      <div class="chat-topo">
        <h1 class="chat-titulo">{CHAT}</h1>
      </div>
      <div class="chat-vazio">
        <span class="chat-vazio-tile" aria-hidden="true">
          <IconMessage />
        </span>
        <p class="chat-vazio-texto">{LIGUE_ESTE_IPHONE}</p>
        <button type="button" class="btn btn-cyan chat-comecar" onClick={onLigar}>
          {LIGAR_AO_CHAT}
        </button>
      </div>
    </div>
  );
}
