// A camada das imagens do mapa: uma GridLayer da Leaflet cujas imagens vêm do servidor do chat (MapaCliente.imagem, com
// a chave), nunca do OpenStreetMap. Cada imagem vira um `blob:` no <img>, e o endereço é revogado quando a imagem sai
// do mapa (`tileunload`). A imagem que falha (a `imagem` devolve null) fica um quadrado cinza e não é pedida de novo
// enquanto estiver no mapa: a Leaflet só pede o mesmo quadrado outra vez depois de ele sair e voltar, e isso só
// acontece quando a vista muda. Nada daqui vai ao console: nem o z, o x e o y, nem a posição.
import * as L from 'leaflet';
import type { MapaCliente } from './cliente';

/** O zoom mais alto que o servidor entrega (chat-servidor/internal/mapa). */
export const ZOOM_MAXIMO = 19;

interface Pedido {
  sinal: AbortController;
  /** O `blob:` do <img>, enquanto ele existe. */
  endereco: string | null;
}

class CamadaDoChat extends L.GridLayer {
  private readonly pedidos = new WeakMap<HTMLElement, Pedido>();

  constructor(private readonly imagem: MapaCliente['imagem']) {
    super({ tileSize: 256, maxZoom: ZOOM_MAXIMO, noWrap: true, className: 'mapa-imagens' });
    this.on('tileunload', (e) => {
      const pedido = this.pedidos.get((e as L.TileEvent).tile);
      if (!pedido) return;
      pedido.sinal.abort();
      if (pedido.endereco) URL.revokeObjectURL(pedido.endereco);
      pedido.endereco = null;
    });
  }

  protected override createTile(coords: L.Coords, pronto: L.DoneCallback): HTMLElement {
    const tile = document.createElement('img');
    tile.alt = '';
    tile.setAttribute('role', 'presentation');
    const pedido: Pedido = { sinal: new AbortController(), endereco: null };
    this.pedidos.set(tile, pedido);
    void this.imagem(coords.z, coords.x, coords.y, pedido.sinal.signal).then((blob) => {
      if (pedido.sinal.signal.aborted) return; // a imagem já saiu do mapa
      if (blob) {
        pedido.endereco = URL.createObjectURL(blob);
        tile.src = pedido.endereco;
      } else {
        tile.classList.add('mapa-quadrado-cinza');
      }
      // Sem erro nos dois casos: o quadrado cinza também é "pronto" (a Leaflet esconde o que deu erro).
      pronto(undefined, tile);
    });
    return tile;
  }
}

export function criarCamadaDoChat(imagem: MapaCliente['imagem']): L.GridLayer {
  return new CamadaDoChat(imagem);
}
