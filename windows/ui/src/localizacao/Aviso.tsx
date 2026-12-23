// (iPhone 1.0) O aviso da localização no alto da tela principal (spec das telas novas do iPhone, 4.5 e 16), embaixo do
// cabeçalho das abas, como a faixa do Android (permissions/PermissionsScreen.kt, o WarningBanner): o fundo do aviso, o
// triângulo de atenção, o texto do que falta e o "Abrir Ajustes" (o `locationSettings`: o hospedeiro abre os Ajustes do
// app). Um aviso por vez, o primeiro que falta (o primeiroAviso); o main.tsx decide quando ele aparece.
import { IconWarning } from '../icons';
import type { Send } from '../types';
import { ABRIR_AJUSTES, AVISO_DESLIGADA, AVISO_PRECISA, AVISO_SEMPRE } from './textos';

const TEXTOS = { desligada: AVISO_DESLIGADA, precisa: AVISO_PRECISA, sempre: AVISO_SEMPRE } as const;

export function Aviso({ qual, send }: { qual: 'desligada' | 'precisa' | 'sempre'; send: Send }) {
  return (
    <div class="aviso-localizacao">
      <IconWarning />
      <p class="aviso-localizacao-texto">{TEXTOS[qual]}</p>
      <button type="button" class="aviso-localizacao-ajustes" onClick={() => send({ cmd: 'locationSettings' })}>
        {ABRIR_AJUSTES}
      </button>
    </div>
  );
}
