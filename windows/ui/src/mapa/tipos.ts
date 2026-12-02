// Os tipos do mapa dos motoristas (docs/chat-protocolo.md, seção 13). Os instantes são em milissegundos desde 1970.
import type { Pessoa } from '../chat/tipos';

/** O expediente da empresa: o índice de `dias` é o dia da semana (0 é o domingo); null: sem expediente nesse dia. */
export interface Expediente {
  fuso: string;
  dias: ({ inicio: string; fim: string } | null)[];
}

/** Um motorista: a posição só existe dentro do expediente e sem a pausa. */
export interface Motorista {
  pessoa: Pessoa;
  posicao: { lat: number; lon: number; precisao: number; em: number } | null;
  semLocalizacao: boolean;
  pausa: { por: string; em: number } | null;
}

export interface VistaMapa {
  /** A aba aparece: a localização da empresa ligada (`ligada`) e o PC marcado com "Mostra o mapa" (`mostraMapa`). */
  aba: boolean;
  /** O crédito do mapa (`creditoMapa`): fica sempre à vista, no canto do mapa. */
  credito: string;
  /** Os motoristas, na ordem do servidor. */
  motoristas: Motorista[];
  dentro: boolean;
  muda: number | null;
  expediente: Expediente | null;
  /** Os ids com um Pausar ou Retomar a caminho. */
  pendentes: Set<number>;
}

/** O GET /localizacao, no que o mapa usa. */
export interface Localizacao {
  ligada: boolean;
  mostraMapa: boolean;
  creditoMapa: string;
}

/** O GET /localizacao/motoristas. */
export interface ListaDeMotoristas {
  motoristas: Motorista[];
  dentro: boolean;
  muda: number | null;
  expediente: Expediente | null;
}

/** Os eventos do mapa (seção 13): só os computadores marcados com "Mostra o mapa" os recebem. */
export type EventoDoMapa =
  | { tipo: 'motorista'; motorista: Motorista }
  | { tipo: 'motoristaSaiu'; pessoa: number }
  | { tipo: 'localizacao' };

const objeto = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null;
const numero = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v);

/** O que o servidor manda como motorista confere com o protocolo (o formato, não os limites). */
export function ehMotorista(v: unknown): v is Motorista {
  if (!objeto(v) || !objeto(v.pessoa) || typeof v.semLocalizacao !== 'boolean') return false;
  const p = v.pessoa;
  const pessoaOk =
    numero(p.id) && typeof p.ramal === 'string' && typeof p.nome === 'string' && typeof p.saiu === 'boolean';
  if (!pessoaOk) return false;
  const pos = v.posicao;
  const posOk = objeto(pos) && numero(pos.lat) && numero(pos.lon) && numero(pos.precisao) && numero(pos.em);
  if (pos !== null && !posOk) return false;
  const pausa = v.pausa;
  return pausa === null || (objeto(pausa) && typeof pausa.por === 'string' && numero(pausa.em));
}

/** O expediente confere: o fuso e os 7 dias, cada um com `inicio` e `fim` ou null. */
export function ehExpediente(v: unknown): v is Expediente {
  return (
    objeto(v) &&
    typeof v.fuso === 'string' &&
    Array.isArray(v.dias) &&
    v.dias.length === 7 &&
    v.dias.every((d) => d === null || (objeto(d) && typeof d.inicio === 'string' && typeof d.fim === 'string'))
  );
}

/** A lista dos motoristas confere com a seção 13 (`muda` e `expediente` podem ser null). */
export function ehListaDeMotoristas(v: unknown): v is ListaDeMotoristas {
  return (
    objeto(v) &&
    Array.isArray(v.motoristas) &&
    v.motoristas.every(ehMotorista) &&
    typeof v.dentro === 'boolean' &&
    (v.muda === null || numero(v.muda)) &&
    (v.expediente === null || ehExpediente(v.expediente))
  );
}

/**
 * Para onde o mapa olha: `id` é o motorista (null: o "Ver todos"). A `vez` sobe a cada clique, para que um segundo
 * clique no mesmo nome centralize de novo.
 */
export interface Foco {
  id: number | null;
  vez: number;
}
