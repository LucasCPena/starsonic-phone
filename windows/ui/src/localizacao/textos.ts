// (iPhone 1.0) Os textos da localização no iPhone, letra por letra: os da seção 16 da spec das telas novas do iPhone
// (docs/superpowers/specs/2026-12-21-iphone-telas-novas-design.md), os do Android adaptados ao iPhone (a ajuda da seção
// "Para a localização", permissions/PermissionsScreen.kt) e os da linha do expediente (settings/SettingsFormat.kt).

/** O título da explicação. */
export const A_SUA_EMPRESA_LIGOU = 'A sua empresa ligou a localização';

/** Os cinco itens da explicação, nesta ordem. Sem o expediente (`""`), o primeiro não diz as horas. */
export function itensDaExplicacao(empresa: string, expediente: string): string[] {
  return [
    expediente
      ? `No expediente, ${expediente}, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.`
      : 'No expediente, este iPhone manda onde ele está a cada minuto ou dois, também com o app fora da tela.',
    `Os gerentes da ${empresa} veem a posição num mapa, no PC.`,
    'Fora do expediente, o iPhone não manda nada.',
    'A Starsonic guarda só a última posição e a apaga no fim do expediente.',
    'Se você fechar o app de vez, arrastando para cima na lista de apps abertos, a localização para até você abrir o app de novo.',
  ];
}

/** A frase do pedido, depois dos itens. */
export const PEDIDO_DAS_PERMISSOES = 'Para isso, o iPhone vai pedir a sua permissão duas vezes: permita durante o uso do app e, depois, "Sempre".';
export const CONTINUAR = 'Continuar';
export const ABRIR_AJUSTES = 'Abrir Ajustes';

/** Os avisos no alto da tela principal. */
export const AVISO_DESLIGADA = 'Ligue a localização do iPhone para mandar a posição no expediente.';
export const AVISO_PRECISA = 'Permita a localização precisa para mandar a posição no expediente.';
export const AVISO_SEMPRE = 'Permita a localização "Sempre" para mandar a posição com o app fora da tela.';

/** A seção "Para a localização" da tela Chat da empresa. */
export const PARA_A_LOCALIZACAO = 'Para a localização';
export const LOCALIZACAO_PRECISA = 'Localização precisa';
export const LOCALIZACAO_SEMPRE = 'Localização "Sempre"';
export const AJUDA_DA_PRECISA = 'Para o mapa mostrar a rua em que o iPhone está.';
export const AJUDA_DO_SEMPRE = 'Nos Ajustes do iPhone, escolha "Sempre".';
/** O nome do sinal de feito (o leitor de tela o lê no lugar do Abrir Ajustes). */
export const PERMITIDA = 'Permitida';

/** A segunda linha do Chat da empresa: a pausa do gerente, ou o expediente. */
export const LOCALIZACAO_PAUSADA = 'Localização pausada pela empresa.';
export function localizacaoNoExpediente(expediente: string): string {
  return `Localização no expediente: ${expediente}.`;
}
