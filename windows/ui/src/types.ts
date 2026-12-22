// Tipos da navegação da interface (o que não vem do C++).
import type { Command, Contact, Shortcut } from './state';

export type Send = (command: Command) => void;

/** As abas, na ordem da navegação (Ctrl+1 a 7). (0.2.0) O Chat só aparece com o computador ligado ao chat; as
 *  Reuniões, também com as reuniões liberadas para a empresa. */
export type Tab = 'teclado' | 'atalhos' | 'recentes' | 'contatos' | 'chat' | 'reunioes' | 'mapa';

export type View =
  /** `foco`: o que volta a ter o foco quando a aba volta de uma edição (o `data-foco` do botão que a abriu); vale uma vez. */
  | { kind: 'tab'; tab: Tab; foco?: string }
  | { kind: 'configuracoes' }
  | { kind: 'sobre' }
  /** Adicionar (sem contaId) ou Editar conta: a tela Entrar como formulário. */
  | { kind: 'conta'; contaId?: string; back: View }
  /** Novo contato (com o número e o nome dos Recentes, se vier de lá) ou Editar. */
  | { kind: 'contato'; contato?: Contact; numero?: string; nome?: string; back: View }
  /** rc.3: Adicionar (sem atalho) ou Editar atalho; `posicao` é o "<n> de 8" do alto. */
  | { kind: 'atalho'; atalho?: Shortcut; posicao: number; back: View }
  /** rc.3: a área do administrador (só com ela aberta no C++). */
  | { kind: 'admin'; back: View }
  /** (iPhone) Os avisos de licença, abertos pelo Sobre. */
  | { kind: 'licencas'; back: View }
  /** (0.2.0) O chat: a conversa (Task 6), a nova conversa, o novo grupo, os membros e o pôr pessoas no grupo (Task 5).
   *  As de uma conversa só valem com ela na lista: sem ela, o main.tsx vai para a aba Chat. */
  | { kind: 'chatConversa'; conversa: number; back: View }
  | { kind: 'chatNova'; back: View }
  | { kind: 'chatNovoGrupo'; back: View }
  | { kind: 'chatMembros'; conversa: number; back: View }
  | { kind: 'chatPor'; conversa: number; back: View }
  /** (Reuniões) A Nova reunião, no lugar das abas. */
  | { kind: 'reuniaoNova'; back: View }
  /** (iPhone 1.0) Configurações → Chat da empresa (também pelo convite da aba Chat). */
  | { kind: 'chatEmpresa'; back: View };
