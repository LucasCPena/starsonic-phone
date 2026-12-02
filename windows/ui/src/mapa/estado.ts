// O que a lista do mapa diz de cada motorista e do expediente: contas puras, sem página.
import type { Motorista } from './tipos';
import {
  AGORA,
  AINDA_SEM_POSICAO,
  aLocalizacaoVolta,
  DESLIGADA_NO_CELULAR,
  DIAS_DA_SEMANA,
  haMinutos,
  noExpedienteAte,
  pausadaPor,
  semPosicaoHaMinutos,
} from './textos';

/** 10 min sem posição: o cinza. */
export const CINZA_MS = 600_000;

export interface EstadoNaLista {
  texto: string;
  cinza: boolean;
  noMapa: boolean;
}

/** A hora no relógio de 24 h do fuso, sem o zero da frente: "9:12", "18:00", "0:05". */
export function hora(ms: number, fuso: string): string {
  const partes = new Intl.DateTimeFormat('pt-BR', {
    timeZone: fuso,
    hour: 'numeric',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(ms);
  const pega = (tipo: string) => partes.find((p) => p.type === tipo)?.value ?? '0';
  return `${Number(pega('hour')) % 24}:${pega('minute')}`;
}

/** O dia do calendário no fuso, como um instante UTC à meia-noite (para contar dias e achar o dia da semana). */
function diaNoFuso(ms: number, fuso: string): number {
  const partes = new Intl.DateTimeFormat('en-US', {
    timeZone: fuso,
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
  }).formatToParts(ms);
  const n = (tipo: string) => Number(partes.find((p) => p.type === tipo)?.value);
  return Date.UTC(n('year'), n('month') - 1, n('day'));
}

export function estadoDoMotorista(m: Motorista, agora: number, dentro: boolean, fuso: string): EstadoNaLista {
  if (m.pausa) {
    return { texto: pausadaPor(m.pausa.por, hora(m.pausa.em, fuso)), cinza: false, noMapa: false };
  }
  if (!dentro) return { texto: '', cinza: false, noMapa: false };
  if (m.semLocalizacao) return { texto: DESLIGADA_NO_CELULAR, cinza: false, noMapa: false };
  if (!m.posicao) return { texto: AINDA_SEM_POSICAO, cinza: false, noMapa: false };
  const idade = Math.max(0, agora - m.posicao.em);
  const minutos = Math.floor(idade / 60_000);
  if (idade >= CINZA_MS) return { texto: semPosicaoHaMinutos(minutos), cinza: true, noMapa: true };
  return { texto: minutos < 1 ? AGORA : haMinutos(minutos), cinza: false, noMapa: true };
}

/** "no expediente até as 18:00" dentro do expediente; null fora dele ou sem hora para o fim. */
export function linhaDoExpediente(dentro: boolean, muda: number | null, fuso: string, _agora: number): string | null {
  if (!dentro || muda === null) return null;
  return noExpedienteAte(hora(muda, fuso));
}

/** "A localização volta hoje às 8:00." (ou "amanhã", ou o dia da semana); null sem hora marcada. */
export function voltaDaLocalizacao(muda: number | null, fuso: string, agora: number): string | null {
  if (muda === null) return null;
  const dia = diaNoFuso(muda, fuso);
  const dias = Math.round((dia - diaNoFuso(agora, fuso)) / 86_400_000);
  const quando = dias <= 0 ? 'hoje' : dias === 1 ? 'amanhã' : DIAS_DA_SEMANA[new Date(dia).getUTCDay()];
  return aLocalizacaoVolta(quando, hora(muda, fuso));
}
