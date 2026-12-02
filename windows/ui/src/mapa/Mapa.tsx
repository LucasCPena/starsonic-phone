// O mapa da aba Mapa (os quadros MapaJanela e MapaGrande): a Leaflet com as imagens do servidor do chat
// (camadaDoChat.ts) e um pino por motorista que está no mapa (`estadoDoMotorista(...).noMapa`).
// - Os pinos são `L.divIcon` (o ponto ciano, ou cinza com 10 min sem posição, e o rótulo): nenhuma imagem de
//   marcador da Leaflet entra. Na janela normal o rótulo é o primeiro nome; na grande, o nome inteiro, e o cinza
//   leva "· há N min".
// - A vista de começo é o "Ver todos" (com pinos) ou o centro do Brasil. Uma `vez` nova no `foco` com um `id` leva o
//   mapa ao pino dele, no zoom 16 (também o mesmo nome de novo, depois de a pessoa mexer no mapa); com `id` null é o
//   "Ver todos". O foco num motorista que não está no mapa não muda a vista.
// - A posição só existe aqui como pino na tela: nunca vai ao console, a um registro, a uma mensagem nem a um arquivo.
import * as L from 'leaflet';
import { useEffect, useRef } from 'preact/hooks';
import type { MapaCliente } from './cliente';
import { criarCamadaDoChat, ZOOM_MAXIMO } from './camadaDoChat';
import { estadoDoMotorista } from './estado';
import { AFASTAR, APROXIMAR, haMinutos } from './textos';
import type { Foco, VistaMapa } from './tipos';

/** O centro do Brasil, no zoom 4: a vista sem pinos. */
const CENTRO_DO_BRASIL: L.LatLngTuple = [-15.79, -47.88];
const ZOOM_DO_BRASIL = 4;
/** O zoom em que o clique num nome abre o pino (e o máximo do "Ver todos" com um pino só). */
const ZOOM_DO_MOTORISTA = 16;

interface Pino {
  marcador: L.Marker;
  /** O que o ícone mostra: só troca o ícone quando muda. */
  chave: string;
}

/**
 * O que o mapa que sai deixa para o que entra (a janela troca de normal para grande e o `Mapa` é refeito): a vista da
 * pessoa, e até que `vez` do foco já foi aplicada (um foco ainda não aplicado continua valendo).
 */
export interface Memoria {
  centro: L.LatLng;
  zoom: number;
  enquadrou: boolean;
  vez: number;
}

interface Props {
  vista: VistaMapa;
  grande: boolean;
  foco: Foco;
  agora: number;
  /** As imagens do mapa (MapaCliente.imagem). */
  imagem: MapaCliente['imagem'];
  /** Guardada pela `Aba`: leva a vista de um `Mapa` ao seguinte. */
  memoria: { current: Memoria | null };
}

const fusoDoPc = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

function iconeDoPino(rotulo: string, cinza: boolean): L.DivIcon {
  const dentro = document.createElement('span');
  dentro.className = 'pino-dentro';
  const ponto = document.createElement('span');
  ponto.className = 'pino-ponto';
  const nome = document.createElement('span');
  nome.className = 'pino-nome';
  nome.textContent = rotulo;
  dentro.append(ponto, nome);
  // O tamanho 0×0: o ponto de ancoragem é o canto, e o `.pino-dentro` se centra no ponto (app.css).
  const className = cinza ? 'pino pino-cinza' : 'pino';
  return L.divIcon({ html: dentro, className, iconSize: [0, 0], iconAnchor: [0, 0] });
}

export function Mapa({ vista, grande, foco, agora, imagem, memoria }: Props) {
  const caixa = useRef<HTMLDivElement>(null);
  const mapa = useRef<L.Map | null>(null);
  const pinos = useRef(new Map<number, Pino>());
  const enquadrou = useRef(memoria.current?.enquadrou ?? false);
  const vezAplicada = useRef(memoria.current?.vez ?? 0);
  const creditos = useRef<L.Control.Attribution | null>(null);
  const credito = useRef('');
  // O que as funções dos efeitos leem sem refazer o mapa.
  const grandeAgora = useRef(grande);
  grandeAgora.current = grande;
  const imagemAgora = useRef(imagem);
  imagemAgora.current = imagem;

  /** O "Ver todos": enquadra os pinos. Sem pinos, o mapa fica como está. */
  const verTodos = () => {
    const m = mapa.current;
    if (!m || pinos.current.size === 0) return;
    const pontos = [...pinos.current.values()].map((p) => p.marcador.getLatLng());
    // O rótulo fica à direita do ponto: sobra mais espaço desse lado.
    const direita = grandeAgora.current ? 150 : 90;
    m.fitBounds(L.latLngBounds(pontos), {
      paddingTopLeft: [40, 40],
      paddingBottomRight: [direita, 40],
      maxZoom: ZOOM_DO_MOTORISTA,
      animate: false,
    });
  };

  // O mapa: criado uma vez, com as imagens do chat e o crédito no canto.
  useEffect(() => {
    const el = caixa.current;
    if (!el) return;
    const m = L.map(el, {
      center: memoria.current?.centro ?? CENTRO_DO_BRASIL,
      zoom: memoria.current?.zoom ?? ZOOM_DO_BRASIL,
      maxZoom: ZOOM_MAXIMO,
      attributionControl: false,
      zoomControl: false,
      worldCopyJump: false,
      maxBounds: [
        [-85.05, -180],
        [85.05, 180],
      ],
      maxBoundsViscosity: 1,
    });
    L.control.zoom({ zoomInTitle: APROXIMAR, zoomOutTitle: AFASTAR }).addTo(m);
    creditos.current = L.control.attribution({ prefix: false }).addTo(m);
    // O pedido da camada passa pelo `imagem` de agora (a prop pode trocar de função sem refazer o mapa).
    criarCamadaDoChat((z, x, y, sinal) => imagemAgora.current(z, x, y, sinal)).addTo(m);
    mapa.current = m;
    const tamanho = new ResizeObserver(() => m.invalidateSize({ animate: false }));
    tamanho.observe(el);
    return () => {
      tamanho.disconnect();
      memoria.current = {
        centro: m.getCenter(),
        zoom: m.getZoom(),
        enquadrou: enquadrou.current,
        vez: vezAplicada.current,
      };
      m.remove();
      mapa.current = null;
      pinos.current = new Map();
      creditos.current = null;
      credito.current = '';
    };
  }, []);

  // O crédito: sempre à vista, com o texto que o servidor mandou (o do mapa que acabou de abrir é lido aqui também).
  useEffect(() => {
    const controle = creditos.current;
    if (!controle || credito.current === vista.credito) return;
    if (credito.current !== '') controle.removeAttribution(credito.current);
    if (vista.credito !== '') controle.addAttribution(vista.credito);
    credito.current = vista.credito;
  }, [vista.credito]);

  // A janela mudou de tamanho: o mapa ocupa o espaço todo.
  useEffect(() => {
    mapa.current?.invalidateSize({ animate: false });
  }, [grande]);

  // Os pinos: um por motorista que está no mapa; a posição nova move o pino, sem refazer o mapa.
  useEffect(() => {
    const m = mapa.current;
    if (!m) return;
    const fuso = vista.expediente?.fuso ?? fusoDoPc();
    const vivos = new Set<number>();
    for (const mo of vista.motoristas) {
      const estado = estadoDoMotorista(mo, agora, vista.dentro, fuso);
      if (!estado.noMapa || !mo.posicao) continue;
      const { id, nome } = mo.pessoa;
      vivos.add(id);
      let rotulo = grande ? nome : (nome.split(/\s+/)[0] ?? nome);
      if (grande && estado.cinza) rotulo = `${nome} · ${haMinutos(Math.floor((agora - mo.posicao.em) / 60_000))}`;
      const chave = `${rotulo}|${estado.cinza}`;
      const ponto = L.latLng(mo.posicao.lat, mo.posicao.lon);
      const pino = pinos.current.get(id);
      if (!pino) {
        const icon = iconeDoPino(rotulo, estado.cinza);
        const marcador = L.marker(ponto, { icon, interactive: false, keyboard: false });
        marcador.addTo(m);
        pinos.current.set(id, { marcador, chave });
      } else {
        if (!pino.marcador.getLatLng().equals(ponto)) pino.marcador.setLatLng(ponto);
        if (pino.chave !== chave) {
          pino.marcador.setIcon(iconeDoPino(rotulo, estado.cinza));
          pino.chave = chave;
        }
      }
    }
    for (const [id, pino] of pinos.current) {
      if (vivos.has(id)) continue;
      pino.marcador.remove();
      pinos.current.delete(id);
    }
    // A vista de começo: o "Ver todos" assim que há pinos (uma vez só; depois a vista é da pessoa).
    if (!enquadrou.current && pinos.current.size > 0) {
      enquadrou.current = true;
      verTodos();
    }
  }, [vista.motoristas, vista.dentro, vista.expediente, agora, grande]);

  // O foco: uma `vez` nova leva o mapa ao pino (zoom 16) ou ao "Ver todos". A `vez` 0 é a vista de começo; uma `vez`
  // já aplicada (por um mapa que saiu) não se repete.
  useEffect(() => {
    if (foco.vez <= vezAplicada.current) return;
    vezAplicada.current = foco.vez;
    if (foco.id === null) {
      verTodos();
      return;
    }
    const pino = pinos.current.get(foco.id);
    if (pino) mapa.current?.setView(pino.marcador.getLatLng(), ZOOM_DO_MOTORISTA, { animate: false });
  }, [foco.vez]);

  return <div class="mapa-leaflet" ref={caixa} />;
}
