// Os estados dos motoristas e os textos do mapa: contas puras, no Node, sem página.
import { expect, test } from '@playwright/test';
import { CINZA_MS, estadoDoMotorista, hora, linhaDoExpediente, voltaDaLocalizacao } from '../../src/mapa/estado';
import type { Motorista } from '../../src/mapa/tipos';

const SP = 'America/Sao_Paulo';
const MANAUS = 'America/Manaus';
const MIN = 60_000;

/** Um instante pelo relógio de São Paulo (UTC-3, sem horário de verão): o mês de 1 a 12. */
const sp = (ano: number, mes: number, dia: number, h = 0, min = 0) => Date.UTC(ano, mes - 1, dia, h + 3, min);

const AGORA = sp(2026, 11, 27, 12, 0); // uma sexta-feira

function motorista(extra: Partial<Motorista> = {}): Motorista {
  return {
    pessoa: { id: 7, ramal: '2003', nome: 'Bruno Lima', saiu: false },
    posicao: { lat: -23.5, lon: -46.6, precisao: 10, em: AGORA },
    semLocalizacao: false,
    pausa: null,
    ...extra,
  };
}

const comPosicaoHa = (ms: number) => motorista({ posicao: { lat: 0, lon: 0, precisao: 5, em: AGORA - ms } });

test('agora e há N min', () => {
  expect(estadoDoMotorista(comPosicaoHa(0), AGORA, true, SP)).toEqual({ texto: 'agora', cinza: false, noMapa: true });
  expect(estadoDoMotorista(comPosicaoHa(59_000), AGORA, true, SP).texto).toBe('agora');
  expect(estadoDoMotorista(comPosicaoHa(60_000), AGORA, true, SP).texto).toBe('há 1 min');
  const nove = estadoDoMotorista(comPosicaoHa(9 * MIN + 59_000), AGORA, true, SP);
  expect(nove).toEqual({ texto: 'há 9 min', cinza: false, noMapa: true });
});

test('um relógio adiantado dá agora, nunca um número negativo', () => {
  expect(estadoDoMotorista(comPosicaoHa(-5 * MIN), AGORA, true, SP)).toEqual({
    texto: 'agora',
    cinza: false,
    noMapa: true,
  });
});

test('o cinza', () => {
  expect(CINZA_MS).toBe(10 * MIN);
  expect(estadoDoMotorista(comPosicaoHa(10 * MIN), AGORA, true, SP)).toEqual({
    texto: 'sem posição há 10 min',
    cinza: true,
    noMapa: true,
  });
  expect(estadoDoMotorista(comPosicaoHa(25 * MIN + 30_000), AGORA, true, SP).texto).toBe('sem posição há 25 min');
});

test('desligada no celular', () => {
  const m = motorista({ posicao: null, semLocalizacao: true });
  expect(estadoDoMotorista(m, AGORA, true, SP)).toEqual({
    texto: 'localização desligada no celular',
    cinza: false,
    noMapa: false,
  });
  // com uma posição velha e o aviso ligado, o aviso vale e o ponto sai do mapa
  const velha = motorista({ semLocalizacao: true });
  expect(estadoDoMotorista(velha, AGORA, true, SP).noMapa).toBe(false);
});

test('ainda sem posição hoje', () => {
  const m = motorista({ posicao: null });
  expect(estadoDoMotorista(m, AGORA, true, SP)).toEqual({
    texto: 'ainda sem posição hoje',
    cinza: false,
    noMapa: false,
  });
});

test('pausada', () => {
  const m = motorista({ posicao: null, pausa: { por: 'Ana Souza', em: sp(2026, 11, 27, 9, 12) } });
  expect(estadoDoMotorista(m, AGORA, true, SP)).toEqual({
    texto: 'pausada por Ana Souza às 9:12',
    cinza: false,
    noMapa: false,
  });
});

test('fora do expediente', () => {
  expect(estadoDoMotorista(motorista(), AGORA, false, SP)).toEqual({ texto: '', cinza: false, noMapa: false });
  const m = motorista({ posicao: null, semLocalizacao: true });
  expect(estadoDoMotorista(m, AGORA, false, SP).texto).toBe('');
  const pausada = motorista({ posicao: null, pausa: { por: 'Ana Souza', em: sp(2026, 11, 27, 9, 12) } });
  expect(estadoDoMotorista(pausada, AGORA, false, SP)).toEqual({
    texto: 'pausada por Ana Souza às 9:12',
    cinza: false,
    noMapa: false,
  });
});

test('o fuso da empresa', () => {
  const m = motorista({ posicao: null, pausa: { por: 'Ana Souza', em: sp(2026, 11, 27, 9, 12) } });
  expect(estadoDoMotorista(m, AGORA, true, MANAUS).texto).toBe('pausada por Ana Souza às 8:12');
});

test('a hora: relógio de 24 h sem o zero da frente', () => {
  expect(hora(sp(2026, 11, 27, 9, 12), SP)).toBe('9:12');
  expect(hora(sp(2026, 11, 27, 18, 0), SP)).toBe('18:00');
  expect(hora(sp(2026, 11, 27, 0, 5), SP)).toBe('0:05');
  expect(hora(sp(2026, 11, 27, 23, 59), SP)).toBe('23:59');
});

test('a linha do expediente', () => {
  const muda = sp(2026, 11, 27, 18, 0);
  expect(linhaDoExpediente(true, muda, SP, AGORA)).toBe('no expediente até as 18:00');
  expect(linhaDoExpediente(false, muda, SP, AGORA)).toBeNull();
  expect(linhaDoExpediente(true, null, SP, AGORA)).toBeNull();
});

test('a volta', () => {
  expect(voltaDaLocalizacao(sp(2026, 11, 27, 18, 0), SP, AGORA)).toBe('A localização volta hoje às 18:00.');
  expect(voltaDaLocalizacao(sp(2026, 11, 28, 8, 0), SP, AGORA)).toBe('A localização volta amanhã às 8:00.');
  // daqui a 3 dias, uma segunda-feira
  expect(voltaDaLocalizacao(sp(2026, 11, 30, 8, 0), SP, AGORA)).toBe('A localização volta segunda-feira às 8:00.');
  expect(voltaDaLocalizacao(null, SP, AGORA)).toBeNull();
});

test('a volta conta os dias do calendário no fuso da empresa', () => {
  // 23:30 em São Paulo ainda é sexta; a volta às 0:30 do sábado é amanhã, embora falte uma hora
  const tarde = sp(2026, 11, 27, 23, 30);
  expect(voltaDaLocalizacao(sp(2026, 11, 28, 0, 30), SP, tarde)).toBe('A localização volta amanhã às 0:30.');
  // a mesma volta, vista de Manaus (UTC-4): são 22:30 de sexta e 23:30 de sexta: hoje
  expect(voltaDaLocalizacao(sp(2026, 11, 28, 0, 30), MANAUS, tarde)).toBe('A localização volta hoje às 23:30.');
  // dois dias à frente já tem o nome do dia
  expect(voltaDaLocalizacao(sp(2026, 11, 29, 8, 0), SP, AGORA)).toBe('A localização volta domingo às 8:00.');
});

test('o aviso de fora do expediente', async () => {
  const { AVISO_FORA_DO_EXPEDIENTE, FORA_DO_EXPEDIENTE } = await import('../../src/mapa/textos');
  expect(FORA_DO_EXPEDIENTE).toBe('Fora do expediente');
  expect(AVISO_FORA_DO_EXPEDIENTE).toBe(
    'Fora do expediente, ninguém aparece no mapa. Dá para pausar quem vai folgar amanhã.',
  );
});
