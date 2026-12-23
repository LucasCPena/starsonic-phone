// Os objetos do chat, como o servidor os manda (docs/chat-protocolo.md, seção 4) e os eventos do WebSocket (seção 7).
// As horas são milissegundos desde 1970 (UTC).
import type { EventoDoMapa } from '../mapa/tipos';
import type { EventoDaReuniao } from '../reunioes/tipos';

export interface Pessoa {
  id: number;
  ramal: string;
  nome: string;
  /** A pessoa foi tirada do chat: o nome aparece com " (saiu)". */
  saiu: boolean;
}

export interface Arquivo {
  /** 32 caracteres hexadecimais. */
  id: string;
  nome: string;
  tipo: string;
  tamanho: number;
  foto: boolean;
  miniatura: boolean;
  expirado: boolean;
}

/** `quem` é quem fez; o `alvo` é null no `criou` e no `saiu`. */
export interface AvisoDeGrupo {
  acao: 'criou' | 'pos' | 'tirou' | 'saiu';
  quem: Pessoa;
  alvo: Pessoa | null;
}

export interface Mensagem {
  id: number;
  conversa: number;
  autor: Pessoa | null;
  tipo: 'texto' | 'arquivo' | 'aviso';
  /** Só no tipo texto. */
  texto?: string;
  /** Só no tipo arquivo. */
  arquivo?: Arquivo;
  /** Só no tipo aviso. */
  aviso?: AvisoDeGrupo;
  idLocal: string | null;
  criadaEm: number;
}

/** A conversa a dois (`com` é a outra pessoa) ou o grupo (`cuida`: se eu cuido dele). */
export type Conversa =
  | { id: number; tipo: 'dupla'; com: Pessoa; ultima: Mensagem | null; naoLidas: number; atualizadaEm: number }
  | { id: number; tipo: 'grupo'; nome: string; pessoas: number; cuida: boolean; ultima: Mensagem | null; naoLidas: number; atualizadaEm: number };

export interface Membro {
  pessoa: Pessoa;
  cuida: boolean;
  criou: boolean;
}

export type Evento =
  | { tipo: 'mensagem'; mensagem: Mensagem }
  | { tipo: 'lida'; conversa: number; ate: number }
  | { tipo: 'conversa'; conversa: Conversa }
  | { tipo: 'conversaSaiu'; conversa: number }
  | { tipo: 'computadorNovo'; computador: string }
  | { tipo: 'fora' }
  /** Os eventos das reuniões (seção 11): só quem assinou a sessão (assinarSessao) os recebe. */
  | EventoDaReuniao
  /** Os eventos do mapa (seção 13): só quem assinou a sessão (assinarSessao) os recebe. */
  | EventoDoMapa
  /** (iPhone 1.0) O aviso de que a lista da empresa mudou (seção 14): só quem assinou a sessão o recebe. */
  | EventoDaLista;

/** (iPhone 1.0) O aviso de que a lista da empresa mudou (docs/chat-protocolo.md, seção 14): a versão de agora. */
export type EventoDaLista = { tipo: 'listaDeContatos'; versao: string };

/**
 * (iPhone 1.0) A lista da empresa do servidor (docs/chat-protocolo.md, seção 14): a `versao` ("" sem lista), a hora da
 * última leitura boa e os contatos na ordem da planilha (o `obs` só quando a observação não é vazia).
 */
export interface ListaDaEmpresa {
  versao: string;
  lidaEm: number;
  contatos: Array<{ nome: string; numero: string; obs?: string }>;
}
