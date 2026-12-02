// A camada das imagens do mapa: uma GridLayer da Leaflet cujas imagens vêm do servidor do chat (MapaCliente.imagem, com
// a chave), nunca do OpenStreetMap. Cada imagem vira um `blob:` no <img>, e o endereço é revogado quando a imagem sai
// do mapa (`tileunload`). A imagem que falha (a `imagem` devolve null) fica um quadrado cinza e ganha UMA nova
// tentativa, uns 40 s depois (o servidor do chat responde `503 mapa` por 30 s depois de uma busca que falhou), só se
// ela ainda estiver no mapa: a `tileunload` cancela a espera. Se falhar de novo, fica cinza até a vista mudar (a
// Leaflet só pede o mesmo quadrado outra vez depois de ele sair e voltar). O código do app não escreve nada no
// console (o Chromium, num 503, escreve o endereço da imagem no console do DevTools; isso não é do app).
import * as L from 'leaflet';
import type { MapaCliente } from './cliente';

/** O zoom mais alto que o servidor entrega (chat-servidor/internal/mapa). */
export const ZOOM_MAXIMO = 19;

/** A espera da nova tentativa de uma imagem que falhou (depois dos 30 s de pausa do servidor). */
export const RETENTATIVA_MS = 40_000;

interface Pedido {
  sinal: AbortController;
  /** A espera da nova tentativa, enquanto ela existe. */
  espera: ReturnType<typeof setTimeout> | null;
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
      if (pedido.espera !== null) clearTimeout(pedido.espera);
      pedido.espera = null;
      if (pedido.endereco) URL.revokeObjectURL(pedido.endereco);
      pedido.endereco = null;
    });
  }

  protected override createTile(coords: L.Coords, pronto: L.DoneCallback): HTMLElement {
    const tile = document.createElement('img');
    tile.alt = '';
    tile.setAttribute('role', 'presentation');
    const pedido: Pedido = { sinal: new AbortController(), espera: null, endereco: null };
    this.pedidos.set(tile, pedido);
    const pedir = (nova: boolean) => {
      void this.imagem(coords.z, coords.x, coords.y, pedido.sinal.signal).then((blob) => {
        if (pedido.sinal.signal.aborted) return; // a imagem já saiu do mapa
        if (blob) {
          pedido.endereco = URL.createObjectURL(blob);
          tile.src = pedido.endereco;
          tile.classList.remove('mapa-quadrado-cinza');
        } else {
          tile.classList.add('mapa-quadrado-cinza');
          // Uma só nova tentativa: a segunda falha deixa o quadrado cinza até a vista mudar.
          if (!nova) {
            pedido.espera = setTimeout(() => {
              pedido.espera = null;
              pedir(true);
            }, RETENTATIVA_MS);
          }
        }
        // Sem erro nos dois casos: o quadrado cinza também é "pronto" (a Leaflet esconde o que deu erro).
        if (!nova) pronto(undefined, tile);
      });
    };
    pedir(false);
    return tile;
  }
}

export function criarCamadaDoChat(imagem: MapaCliente['imagem']): L.GridLayer {
  return new CamadaDoChat(imagem);
}
