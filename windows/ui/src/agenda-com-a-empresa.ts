// (iPhone 1.0) A aba Contatos do iPhone com a lista da empresa (spec das telas novas do iPhone, 4.4): as linhas de cada
// filtro, com a regra do Android (contacts/ContactsList.kt, o contactsRows):
// - Meus: a agenda achada pela busca. Empresa: a lista da empresa inteira achada pela busca. Todos: as duas, sem o da
//   empresa repetido: o que tem o mesmo nome (sem acento e sem caixa) e os mesmos dígitos de um dos números de um
//   contato da agenda achado (fica o da agenda, como no PC e no Android). Basta olhar os achados: um da empresa repetido
//   que a busca acha tem um da agenda que ela também acha.
// - A busca é a da agenda nas duas (o searchAgenda do format.ts): o nome sem acento e sem caixa, para qualquer texto, e,
//   num texto sem letras, os dígitos dentro do número; a observação não entra; "" acha todos.
// - A ordem é a da aba (o agendaOrder: o "#" primeiro, depois as letras e, no grupo, a do português), as duas listas
//   juntas numa passada só (o merged do Android), com a da agenda antes no empate.
// A lista da empresa pode ter 10.000 contatos: ela fica pronta uma vez por lista (a contatosEmpresa traz outra lista a
// cada vez), com a letra, o nome da busca, os dígitos e a ordem já calculados, como a agenda (o agendaPronta). Os
// contatos sem nome ou sem número ficam de fora (o núcleo já os tira).
import { agendaName, agendaOrder, digitsOnly, fold, groupLetter, searchAgenda } from './format';
import type { AgendaContact, CompanyContact } from './state';

export type FiltroDaAgenda = 'todos' | 'meus' | 'empresa';

/** Uma linha da aba: um contato da agenda, ou um da lista da empresa (com a chave da linha, única na lista). */
export type LinhaDaAgenda =
  | { tipo: 'agenda'; contato: AgendaContact; letra: string }
  | { tipo: 'empresa'; contato: CompanyContact; chave: string; letra: string };

type DaAgenda = { tipo: 'agenda'; contato: AgendaContact; letra: string; nome: string };
type DaEmpresa = { tipo: 'empresa'; contato: CompanyContact; chave: string; letra: string; nome: string; nomeBusca: string; digitos: string };

/** A lista da empresa pronta de cada lista (a mesma lista não é preparada de novo a cada tecla ou filtro). */
const EMPRESAS_PRONTAS = new WeakMap<CompanyContact[], DaEmpresa[]>();

/**
 * Os contatos da empresa com nome e número, em ordem (no empate, a da planilha), cada um com a chave da linha: o nome, o
 * número e quantas vezes o mesmo par já apareceu antes (uma planilha pode repetir uma linha).
 */
function empresaPronta(lista: CompanyContact[]): DaEmpresa[] {
  const pronta = EMPRESAS_PRONTAS.get(lista);
  if (pronta) return pronta;
  const vezes = new Map<string, number>();
  const linhas: DaEmpresa[] = [];
  for (const contato of lista) {
    const nome = contato.nome.trim();
    const numero = contato.numero.trim();
    if (!nome || !numero) continue;
    const par = JSON.stringify([nome, numero]);
    const n = vezes.get(par) ?? 0;
    vezes.set(par, n + 1);
    linhas.push({ tipo: 'empresa', contato, chave: `empresa:${par}#${n}`, letra: groupLetter(nome), nome, nomeBusca: fold(nome), digitos: digitsOnly(numero) });
  }
  linhas.sort(agendaOrder);
  EMPRESAS_PRONTAS.set(lista, linhas);
  return linhas;
}

/**
 * Prepara a lista da empresa (a ordem e o que a busca usa) quando ela chega, e não na abertura da aba Contatos: o main.tsx
 * chama com cada lista nova do iPhone (o Android também prepara as linhas da lista por fora das abas).
 */
export function prepararAListaDaEmpresa(lista: CompanyContact[]): void {
  empresaPronta(lista);
}

/**
 * As linhas da aba no `filtro`, com a busca `texto` (ver o começo do arquivo). A `agenda` é a última lista da mensagem
 * `agenda`; a `empresa`, a última da contatosEmpresa.
 */
export function linhasDaAgenda(agenda: AgendaContact[], empresa: CompanyContact[], filtro: FiltroDaAgenda, texto: string): LinhaDaAgenda[] {
  const meus: DaAgenda[] =
    filtro === 'empresa'
      ? []
      : searchAgenda(agenda, texto).map((contato) => {
          const nome = agendaName(contato);
          return { tipo: 'agenda', contato, letra: groupLetter(nome), nome };
        });
  if (filtro === 'meus') return meus;
  const procurado = texto.trim();
  const nomeProcurado = fold(procurado);
  // Um texto sem letras e sem dígitos (o "-", o "(") vale só pelo nome, como no searchAgenda.
  const digitosProcurados = /\p{L}/u.test(procurado) ? '' : digitsOnly(procurado);
  const acha = (l: DaEmpresa) =>
    procurado === '' || l.nomeBusca.includes(nomeProcurado) || (digitosProcurados !== '' && l.digitos.includes(digitosProcurados));
  let daEmpresa = empresaPronta(empresa);
  if (filtro === 'empresa') return procurado === '' ? daEmpresa : daEmpresa.filter(acha);
  // O Todos: os dígitos de cada número da agenda achada, pelo nome sem acento e sem caixa.
  const numeros = new Map<string, Set<string>>();
  for (const m of meus) {
    const nome = fold(m.contato.nome);
    let deles = numeros.get(nome);
    if (!deles) numeros.set(nome, (deles = new Set()));
    for (const numero of m.contato.numeros) deles.add(digitsOnly(numero));
  }
  daEmpresa = daEmpresa.filter((l) => acha(l) && numeros.get(l.nomeBusca)?.has(l.digitos) !== true);
  return juntar(meus, daEmpresa);
}

/** As duas listas, cada uma já em ordem, numa só (o merge do merge sort): no empate da ordem, o da agenda antes. */
function juntar(meus: DaAgenda[], daEmpresa: DaEmpresa[]): LinhaDaAgenda[] {
  if (daEmpresa.length === 0) return meus;
  if (meus.length === 0) return daEmpresa;
  const linhas: LinhaDaAgenda[] = [];
  let i = 0;
  let j = 0;
  while (i < meus.length || j < daEmpresa.length) {
    const daAgendaAntes = j === daEmpresa.length || (i < meus.length && agendaOrder(meus[i], daEmpresa[j]) <= 0);
    linhas.push(daAgendaAntes ? meus[i++] : daEmpresa[j++]);
  }
  return linhas;
}
