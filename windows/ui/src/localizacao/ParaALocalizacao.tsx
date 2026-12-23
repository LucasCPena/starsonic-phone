// (iPhone 1.0) A seção "Para a localização" da tela Chat da empresa (spec das telas novas do iPhone, 4.5 e 16), como a do
// Android (permissions/PermissionsScreen.kt, as LocationRow): a "Localização precisa" e a "Localização \"Sempre\"", cada
// uma com o ícone do mapa, o título e a ajuda, e, no fim, o "Abrir Ajustes" (o `locationSettings`) enquanto ela falta, ou o
// sinal de feito ("Permitida", para o leitor de tela) quando já está dada. A tela Chat da empresa a mostra só para quem
// manda a posição e já viu a explicação: o pedido do iPhone nunca vem antes dela.
import { IconCheck, IconMapa } from '../icons';
import type { LocationSummary } from '../state';
import type { Send } from '../types';
import {
  ABRIR_AJUSTES,
  AJUDA_DA_PRECISA,
  AJUDA_DO_SEMPRE,
  LOCALIZACAO_PRECISA,
  LOCALIZACAO_SEMPRE,
  PARA_A_LOCALIZACAO,
  PERMITIDA,
} from './textos';

const ID_DO_TITULO = 'para-a-localizacao-titulo';

export function ParaALocalizacao({ localizacao, send }: { localizacao: LocationSummary; send: Send }) {
  const linhas = [
    { titulo: LOCALIZACAO_PRECISA, ajuda: AJUDA_DA_PRECISA, falta: localizacao.faltaPrecisa },
    { titulo: LOCALIZACAO_SEMPRE, ajuda: AJUDA_DO_SEMPRE, falta: localizacao.faltaSempre },
  ];
  return (
    <section class="para-a-localizacao" aria-labelledby={ID_DO_TITULO}>
      <h2 class="eyebrow" id={ID_DO_TITULO}>
        {PARA_A_LOCALIZACAO}
      </h2>
      <div class="card">
        {linhas.map((l) => (
          <div key={l.titulo} class="set-row">
            <span class="tile" aria-hidden="true">
              <IconMapa size="sm" />
            </span>
            <span class="row-main">
              <span class="row-title set-title wrap">{l.titulo}</span>
              <span class="row-sub wrap">{l.ajuda}</span>
            </span>
            {l.falta ? (
              <button type="button" class="btn btn-blue para-a-localizacao-ajustes" onClick={() => send({ cmd: 'locationSettings' })}>
                {ABRIR_AJUSTES}
              </button>
            ) : (
              <span class="para-a-localizacao-permitida" role="img" aria-label={PERMITIDA}>
                <IconCheck size="sm" />
              </span>
            )}
          </div>
        ))}
      </div>
    </section>
  );
}
