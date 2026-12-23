// (iPhone 1.0) As regras da localização na interface do iPhone (spec das telas novas do iPhone, 4.5 e 6.2): quem decide
// tudo é o núcleo (o campo `localizacao` do estado, docs/ponte-windows.md, "A localização no iPhone"); aqui, só quando as
// telas da localização aparecem.
import type { AppState, LocationSummary } from '../state';

/**
 * A pessoa da conta em uso manda a posição: o iPhone ligado ao chat, a localização da empresa ligada e a marca da
 * pessoa ("Manda a localização"). É quando a explicação, o aviso e a seção "Para a localização" podem aparecer.
 */
export function mandaAPosicao(state: Pick<AppState, 'chat' | 'localizacao'>): boolean {
  const l = state.localizacao;
  return state.chat?.ligado === true && l?.ligada === true && l.manda === true;
}

/**
 * O aviso do alto da tela principal: o primeiro que falta, nesta ordem (a localização do iPhone desligada, a precisa e
 * o "Sempre"); null sem falta. Sem os serviços de localização, nenhuma das outras duas adianta.
 */
export function primeiroAviso(l: LocationSummary): 'desligada' | 'precisa' | 'sempre' | null {
  if (l.desligadaNoIphone) return 'desligada';
  if (l.faltaPrecisa) return 'precisa';
  if (l.faltaSempre) return 'sempre';
  return null;
}
