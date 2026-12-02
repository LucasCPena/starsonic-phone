// Os textos da lista e do aviso do mapa dos motoristas, como no quadro do plano.

export const AGORA = 'agora';
export const FORA_DO_EXPEDIENTE = 'Fora do expediente';
export const DESLIGADA_NO_CELULAR = 'localização desligada no celular';
export const AINDA_SEM_POSICAO = 'ainda sem posição hoje';
export const AVISO_FORA_DO_EXPEDIENTE =
  'Fora do expediente, ninguém aparece no mapa. Dá para pausar quem vai folgar amanhã.';

/** Os dias da semana, pelo índice de `Date.getUTCDay` (0 é o domingo). */
export const DIAS_DA_SEMANA = [
  'domingo',
  'segunda-feira',
  'terça-feira',
  'quarta-feira',
  'quinta-feira',
  'sexta-feira',
  'sábado',
] as const;

export const haMinutos = (n: number) => `há ${n} min`;
export const semPosicaoHaMinutos = (n: number) => `sem posição há ${n} min`;
export const pausadaPor = (nome: string, hora: string) => `pausada por ${nome} às ${hora}`;
export const noExpedienteAte = (hora: string) => `no expediente até as ${hora}`;
export const aLocalizacaoVolta = (quando: string, hora: string) => `A localização volta ${quando} às ${hora}.`;

export const MAPA = 'Mapa';
export const VER_TODOS = 'Ver todos';
export const MOTORISTAS = 'Motoristas';
export const O_MAPA = 'O mapa';
export const APROXIMAR = 'Aproximar';
export const AFASTAR = 'Afastar';
export const LIGAR = 'Ligar';
export const PAUSAR = 'Pausar';
export const RETOMAR = 'Retomar';
export const PAUSAR_FALHOU = 'Não deu para pausar. Tente de novo.';
export const RETOMAR_FALHOU = 'Não deu para retomar. Tente de novo.';

export const ligarPara = (nome: string) => `Ligar para ${nome}`;
export const pausarMotorista = (nome: string) => `Pausar ${nome}`;
export const retomarMotorista = (nome: string) => `Retomar ${nome}`;
