// A aba Contatos do iPhone (spec do iPhone, 4.1; docs/ponte-windows.md, "O modo iPhone"): a agenda do iPhone (a mensagem
// `agenda`), só para ver e ligar, como no Android 0.2.0-rc.3 (contacts/ContactsScreen.kt), com o desenho da aba Contatos
// do Windows. A busca ("Buscar contato") e a lista em ordem alfabética do português, nos grupos pela letra, com as
// iniciais, o nome (sem nome, o primeiro número) e os números; a linha e o botão redondo ligam. Um contato de um número
// liga direto (o `dial` com a regra dos contatos); com mais de um, a escolha do número. Sem o "+" e sem o "⋯": a agenda
// muda só no iPhone. Sem a permissão (pendente ou negada), só o aviso e o Permitir (`allowContacts`); a permissão dada
// depois (nos Ajustes do iPhone) mostra a lista na aba aberta. A cada vez que a aba abre, o `contactsOpened`: o
// hospedeiro lê a agenda de novo e, na primeira vez, pede a permissão.
// (iPhone 1.0) Com a lista da empresa (a do servidor do chat: a `empresa.situacao` "ok"), os filtros Todos, Meus e
// Empresa (as pílulas do PC; o Todos é o padrão, e a lista que sai leva de volta a ele) e as linhas da empresa, com a
// etiqueta "Empresa", o número com a observação e o ligar (agenda-com-a-empresa.ts tem a regra das linhas). Sem a
// permissão, como no Android: o Meus mostra o aviso; o Todos, o aviso numa linha com o Permitir, em cima da lista da
// empresa; o Empresa, a lista.
// A agenda pode ter milhares de contatos, e a lista da empresa 10.000: a ordem e a busca são as do format.ts e do
// agenda-com-a-empresa.ts (a ordem, uma vez por lista), e a linha de cada contato é montada uma vez e reaproveitada (o
// Preact pula o mesmo vnode), como na aba Contatos do Windows: a busca, um filtro e um estado novo não redesenham a lista
// inteira. Com mais de 1.000 linhas na tela, as de fora da tela ficam sem o estilo e o layout (a classe agenda-grande, no
// app.css; desde o iPhone 1.0, em blocos de 100 linhas): a aba abre e a busca volta a todos sem montar o layout de
// milhares delas. Sem o content-visibility (o iPhone com iOS 16 e 17), essas linhas vão em pedaços (PRIMEIRO_PEDACO).
import type { JSX, VNode } from 'preact';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { linhasDaAgenda, type FiltroDaAgenda, type LinhaDaAgenda } from '../agenda-com-a-empresa';
import { agendaName, contactNumberLine, initials, searchAgenda } from '../format';
import { IconPhone, IconSearch } from '../icons';
import type { AgendaContact, AgendaSummary, CompanyContact } from '../state';
import type { Send } from '../types';

interface Props {
  /** A permissão e a contagem da última lista (o `agenda` do estado). */
  agenda: AgendaSummary;
  /** A última lista (a mensagem `agenda` de `vez` mais alta), na ordem da agenda. */
  contatos: AgendaContact[];
  /** (iPhone 1.0) A última lista da empresa (a contatosEmpresa de `vez` mais alta), na ordem da planilha. */
  daEmpresa: CompanyContact[];
  /** (iPhone 1.0) Há uma lista da empresa (a `empresa.situacao` "ok"): os filtros aparecem. */
  comLista: boolean;
  send: Send;
}

const AVISO_DA_PERMISSAO = 'Permita o acesso aos contatos para ligar pelo nome.';
/** O aviso sem a permissão, no meio da aba: o texto e o Permitir (o botão azul, como no Android). */
const ESTILO_DO_AVISO: JSX.CSSProperties = { justifyContent: 'center', alignItems: 'center', textAlign: 'center', padding: '24px 28px', gap: '16px' };
/** O mesmo aviso no Meus, embaixo da busca e dos filtros (dentro da aba, sem outro enchimento dela): no meio do que sobra. */
const ESTILO_DO_AVISO_NO_MEUS: JSX.CSSProperties = { ...ESTILO_DO_AVISO, display: 'flex', flexDirection: 'column', flex: '1 0 auto', padding: '24px 8px' };
const ESTILO_DO_TEXTO: JSX.CSSProperties = { margin: 0, maxWidth: '300px', fontSize: '14px', lineHeight: 1.55, textWrap: 'balance' };
/** A escolha do número: os números e o Cancelar, um embaixo do outro. */
const ESTILO_DAS_ESCOLHAS: JSX.CSSProperties = { display: 'flex', flexDirection: 'column', gap: '10px', marginTop: '14px' };
/** O número inteiro no botão, também um comprido (em duas linhas, nunca cortado). */
const ESTILO_DO_NUMERO: JSX.CSSProperties = { height: 'auto', minHeight: '46px', padding: '10px 22px', whiteSpace: 'normal', overflowWrap: 'anywhere', lineHeight: 1.3 };
const TITULO_DA_ESCOLHA = 'escolha-numero-titulo';
/** (iPhone 1.0) Os filtros, com a lista da empresa (os do PC). */
const FILTROS: Array<{ filtro: FiltroDaAgenda; texto: string }> = [
  { filtro: 'todos', texto: 'Todos' },
  { filtro: 'meus', texto: 'Meus' },
  { filtro: 'empresa', texto: 'Empresa' },
];
/** Sem a permissão: nenhuma agenda (a mensagem `agenda` vem vazia, e uma de antes não vale). */
const SEM_AGENDA: AgendaContact[] = [];
/** Sem a lista da empresa: nenhuma linha dela. */
const SEM_EMPRESA: CompanyContact[] = [];
/**
 * Acima de tantas linhas na tela, a lista grande (a classe agenda-grande): as linhas de fora da tela ficam sem o estilo e
 * o layout, e a aba abre e a busca responde em até 1 s. O preço: no Chromium, elas saem da árvore de acessibilidade até
 * chegarem perto da tela. Até esse número, todas ficam nela (o VoiceOver confere no aparelho, na parte 2).
 */
const LISTA_GRANDE = 1000;
/**
 * (iPhone 1.0) Na lista grande com o content-visibility, as linhas de cada grupo vão em blocos de BLOCO (um <ul> cada), e
 * é o bloco de fora da tela que fica sem o estilo e o layout: o navegador cuida de umas centenas de blocos, e não de cada
 * uma das 13.000 linhas da agenda com a lista da empresa (Review Focus 5 do plano da interface das telas novas).
 */
const BLOCO = 100;
/** A altura de uma linha (a do .row), para o tamanho de um bloco antes de ele ser desenhado. */
const ALTURA_DA_LINHA = 59;
/**
 * Sem o content-visibility (o Safari antes do 18: o iPhone com iOS 16 e 17), a lista grande vai em pedaços: as primeiras
 * PRIMEIRO_PEDACO linhas logo, e as outras PEDACO de cada vez, cada pedaço numa tarefa depois de o anterior ser desenhado
 * (o setTimeout: o Safari não tem o requestIdleCallback), e a aba responde entre eles. A busca olha a agenda inteira na
 * hora; uma lista nova ou uma busca nova recomeça do primeiro pedaço. O tempo de verdade é o do aparelho (parte 2).
 */
const COM_CONTENCAO = typeof CSS !== 'undefined' && CSS.supports('content-visibility', 'auto');
const PRIMEIRO_PEDACO = 100;
const PEDACO = 200;

/** Um grupo da lista: a letra e as linhas dela, na ordem. */
interface Grupo {
  letra: string;
  itens: LinhaDaAgenda[];
}

/** As linhas de um grupo em blocos de BLOCO. */
function emBlocos(itens: LinhaDaAgenda[]): LinhaDaAgenda[][] {
  const blocos: LinhaDaAgenda[][] = [];
  for (let i = 0; i < itens.length; i += BLOCO) blocos.push(itens.slice(i, i + BLOCO));
  return blocos;
}

/** Os grupos só com as primeiras `n` linhas da lista. */
function primeiras(grupos: Grupo[], n: number): Grupo[] {
  const out: Grupo[] = [];
  for (const g of grupos) {
    if (n <= 0) break;
    out.push(g.itens.length <= n ? g : { letra: g.letra, itens: g.itens.slice(0, n) });
    n -= g.itens.length;
  }
  return out;
}

/**
 * A linha de um contato da agenda: as iniciais, o nome (sem nome, o primeiro número) e os números; a linha toda e o botão
 * redondo ligam. Sem estado e sem ouvinte: um vnode, não um componente (o toque é da lista, que acha a linha tocada), e o
 * telefone do botão é do CSS (o .row-ligar): numa lista de milhares, cada linha leva só o que precisa.
 */
function linhaDaAgenda(chave: string, c: AgendaContact): VNode {
  const nome = agendaName(c);
  return (
    <li key={chave} class="row">
      <button type="button" class="row-hit">
        <span class="avatar" aria-hidden="true">
          {initials(c.nome)}
        </span>
        <span class="row-main">
          <span class="row-title">{nome}</span>
          <span class="row-sub">{c.numeros.map((n) => contactNumberLine(n)).join(' · ')}</span>
        </span>
      </button>
      <button type="button" class="row-call row-ligar" aria-label={`Ligar para ${nome}`} />
    </li>
  );
}

/**
 * (iPhone 1.0) A linha de um contato da lista da empresa (a do PC): as iniciais, o nome com a etiqueta "Empresa", o número
 * (um ramal como "Ramal") com a observação, e o ligar; a linha toda e o botão redondo ligam para o número dele. Como a da
 * agenda, sem estado e sem ouvinte.
 */
function linhaDaEmpresa(chave: string, c: CompanyContact): VNode {
  const nome = c.nome.trim();
  const numero = c.numero.trim();
  const observacao = c.observacao.trim();
  return (
    <li key={chave} class="row">
      <button type="button" class="row-hit">
        <span class="avatar" aria-hidden="true">
          {initials(nome)}
        </span>
        <span class="row-main">
          <span class="row-nome">
            <span class="row-title">{nome}</span>
            <span class="etiqueta">Empresa</span>
          </span>
          <span class="row-sub">{observacao ? `${contactNumberLine(numero)} · ${observacao}` : contactNumberLine(numero)}</span>
        </span>
      </button>
      <button type="button" class="row-call row-ligar" aria-label={`Ligar para ${nome}`} />
    </li>
  );
}

/**
 * A escolha do número de um contato com mais de um: um <dialog> modal, como o Confirm (o foco fica nele e o Esc cancela),
 * com o nome no título, um botão por número (ligar) e o Cancelar. `onEscolha` recebe o número, ou null no Cancelar.
 */
function EscolhaDoNumero({ contato, onEscolha }: { contato: AgendaContact; onEscolha(numero: string | null): void }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialogo = ref.current!;
    if (!dialogo.open) dialogo.showModal();
    const cancelar = (e: Event) => {
      e.preventDefault();
      onEscolha(null);
    };
    dialogo.addEventListener('cancel', cancelar);
    return () => dialogo.removeEventListener('cancel', cancelar);
  }, []);
  return (
    <dialog ref={ref} class="dialog" aria-labelledby={TITULO_DA_ESCOLHA}>
      <h2 id={TITULO_DA_ESCOLHA}>{agendaName(contato)}</h2>
      <div style={ESTILO_DAS_ESCOLHAS}>
        {contato.numeros.map((numero) => (
          <button type="button" key={numero} class="btn btn-cyan btn-block" style={ESTILO_DO_NUMERO} onClick={() => onEscolha(numero)}>
            <IconPhone size="sm" />
            {contactNumberLine(numero)}
          </button>
        ))}
        <button type="button" class="btn btn-outline btn-block" onClick={() => onEscolha(null)}>
          Cancelar
        </button>
      </div>
    </dialog>
  );
}

/**
 * O aviso sem a permissão e o Permitir (`allowContacts`): no meio da aba (a `classe` body), ou no meio do espaço que sobra
 * embaixo dos filtros.
 */
function AvisoDaPermissao({ send, classe, estilo }: { send: Send; classe?: string; estilo: JSX.CSSProperties }) {
  return (
    <div class={classe} style={estilo}>
      <p class="muted" style={ESTILO_DO_TEXTO}>
        {AVISO_DA_PERMISSAO}
      </p>
      <button type="button" class="btn btn-blue" onClick={() => send({ cmd: 'allowContacts' })}>
        Permitir
      </button>
    </div>
  );
}

/**
 * A busca e a lista, com a permissão dada ou com a lista da empresa. `quantos`: a contagem da última agenda, do estado;
 * `concedida`: a permissão dos contatos (sem ela, a `contatos` vem vazia).
 */
function Lista({
  quantos,
  contatos,
  daEmpresa,
  comLista,
  concedida,
  send,
}: {
  quantos: number;
  contatos: AgendaContact[];
  daEmpresa: CompanyContact[];
  comLista: boolean;
  concedida: boolean;
  send: Send;
}) {
  const [busca, setBusca] = useState('');
  const [escolhido, setEscolhido] = useState<FiltroDaAgenda>('todos');
  // Sem a lista da empresa, sem os filtros: a agenda. A lista que sai com outro filtro escolhido volta ao Todos (o
  // padrão), também para quando uma lista voltar.
  const filtro: FiltroDaAgenda = comLista ? escolhido : 'todos';
  useEffect(() => {
    if (!comLista) setEscolhido('todos');
  }, [comLista]);
  // O contato (com mais de um número) da escolha aberta, e quem a abriu: o foco volta a ele quando ela fecha.
  const [escolha, setEscolha] = useState<AgendaContact | null>(null);
  const voltarFoco = useRef<HTMLElement | null>(null);
  useEffect(() => {
    const botao = voltarFoco.current;
    if (escolha !== null || !botao) return;
    voltarFoco.current = null;
    if (botao.isConnected) botao.focus();
  }, [escolha]);

  // A chave de cada linha da agenda: o contato (o nome, os números e quantas vezes ele já apareceu antes, numa agenda com
  // repetidos), não a posição; numa lista nova, a linha (e o foco nela) continua no mesmo contato. As da empresa vêm com
  // a chave delas (agenda-com-a-empresa.ts).
  const chaves = useMemo(() => {
    const vezes = new Map<string, number>();
    const chave = new Map<AgendaContact, string>();
    for (const c of searchAgenda(contatos, '')) {
      const contato = JSON.stringify([c.nome, c.numeros]);
      const n = vezes.get(contato) ?? 0;
      vezes.set(contato, n + 1);
      chave.set(c, `${contato}#${n}`);
    }
    return chave;
  }, [contatos]);

  const grupos = useMemo(() => {
    const lista: Grupo[] = [];
    for (const l of linhasDaAgenda(contatos, daEmpresa, filtro, busca)) {
      const ultimo = lista[lista.length - 1];
      if (ultimo && ultimo.letra === l.letra) ultimo.itens.push(l);
      else lista.push({ letra: l.letra, itens: [l] });
    }
    return lista;
  }, [contatos, daEmpresa, filtro, busca]);

  // A linha de cada contato, montada uma vez por lista.
  const linhaDe = useMemo(() => {
    const prontas = new WeakMap<AgendaContact | CompanyContact, VNode>();
    return (l: LinhaDaAgenda): VNode => {
      let pronta = prontas.get(l.contato);
      if (!pronta) {
        pronta = l.tipo === 'agenda' ? linhaDaAgenda(chaves.get(l.contato)!, l.contato) : linhaDaEmpresa(l.chave, l.contato);
        prontas.set(l.contato, pronta);
      }
      return pronta;
    };
  }, [chaves]);

  const escolher = (numero: string | null) => {
    setEscolha(null);
    if (numero) send({ cmd: 'dial', numero, contato: true });
  };

  // A agenda vazia só quando o estado também diz que ela não tem contatos com número: com o `quantos` maior que zero e
  // nenhum contato aqui, a lista está a caminho (o estado chegou antes dela), e a aba não diz que a agenda está vazia (o
  // Empresa não depende dela).
  const aCaminho = filtro !== 'empresa' && chaves.size === 0 && quantos > 0;
  const naTela = grupos.reduce((n, g) => n + g.itens.length, 0);
  const grande = naTela > LISTA_GRANDE;
  // Sem a contenção, a lista grande em pedaços: quantas linhas destes grupos já vão na tela. Uns grupos novos (uma lista
  // nova, uma busca nova ou outro filtro) recomeçam do primeiro pedaço, e o pedaço pedido para os de antes não vale para
  // eles.
  const [pedacos, setPedacos] = useState({ de: grupos, ate: PRIMEIRO_PEDACO });
  const ate = !grande || COM_CONTENCAO ? naTela : pedacos.de === grupos ? pedacos.ate : PRIMEIRO_PEDACO;
  useEffect(() => {
    if (ate >= naTela) return;
    const seguinte = setTimeout(() => setPedacos({ de: grupos, ate: ate + PEDACO }), 0);
    return () => clearTimeout(seguinte);
  }, [grupos, ate]);
  const desenhados = ate < naTela ? primeiras(grupos, ate) : grupos;
  // O toque numa linha (a linha toda ou o botão redondo), pela lista: as linhas na tela estão na ordem dos grupos desenhados.
  // Um contato da agenda com um número, ou um da empresa, liga direto (a regra dos contatos); um com mais de um número abre
  // a escolha, e o foco volta ao botão tocado quando ela fecha.
  const aoTocar = (e: JSX.TargetedMouseEvent<HTMLDivElement>) => {
    const botao = (e.target as Element).closest('li.row > button');
    if (!(botao instanceof HTMLElement) || !e.currentTarget.contains(botao)) return;
    const i = Array.prototype.indexOf.call(e.currentTarget.querySelectorAll('li.row'), botao.parentElement);
    const l = desenhados.flatMap((g) => g.itens)[i];
    if (!l) return;
    if (l.tipo === 'empresa') {
      send({ cmd: 'dial', numero: l.contato.numero.trim(), contato: true });
    } else if (l.contato.numeros.length === 1) {
      send({ cmd: 'dial', numero: l.contato.numeros[0], contato: true });
    } else {
      voltarFoco.current = botao;
      setEscolha(l.contato);
    }
  };
  const vazia = busca.trim() ? 'Nenhum contato encontrado.' : filtro === 'empresa' ? 'Nenhum contato da empresa.' : 'Nenhum contato com número no iPhone.';
  return (
    <div class={grande && COM_CONTENCAO ? 'body scroll agenda agenda-grande' : 'body scroll agenda'} style={{ gap: '10px' }} onClick={aoTocar}>
      <div style={{ display: 'flex', flex: 'none' }}>
        <label class="search">
          <IconSearch size="sm" />
          <input
            type="search"
            aria-label="Buscar contato"
            placeholder="Buscar contato"
            autocomplete="off"
            value={busca}
            onInput={(e) => setBusca(e.currentTarget.value)}
            onKeyDown={(e) => {
              if (e.key === 'Escape' && busca) {
                e.stopPropagation();
                setBusca('');
              }
            }}
          />
        </label>
      </div>
      {comLista && (
        <div class="filters">
          {FILTROS.map((f) => (
            <button
              key={f.filtro}
              type="button"
              class={filtro === f.filtro ? 'pill pill-on' : 'pill'}
              aria-pressed={filtro === f.filtro}
              onClick={() => setEscolhido(f.filtro)}
            >
              {f.texto}
            </button>
          ))}
        </div>
      )}
      {!concedida && filtro === 'meus' ? (
        <AvisoDaPermissao send={send} estilo={ESTILO_DO_AVISO_NO_MEUS} />
      ) : (
        <>
          {!concedida && filtro === 'todos' && (
            <div class="agenda-permissao">
              <p class="muted">{AVISO_DA_PERMISSAO}</p>
              <button type="button" class="btn btn-blue" onClick={() => send({ cmd: 'allowContacts' })}>
                Permitir
              </button>
            </div>
          )}
          {grupos.length === 0 && !aCaminho && <p class="empty">{vazia}</p>}
          {desenhados.map((g) => (
            <section key={g.letra} aria-label={g.letra}>
              <h2 class="group">{g.letra}</h2>
              {grande && COM_CONTENCAO ? (
                emBlocos(g.itens).map((bloco, j) => (
                  <ul key={j} class="list bloco" style={{ containIntrinsicSize: `auto ${bloco.length * ALTURA_DA_LINHA}px` }}>
                    {bloco.map(linhaDe)}
                  </ul>
                ))
              ) : (
                <ul class="list">{g.itens.map(linhaDe)}</ul>
              )}
            </section>
          ))}
        </>
      )}
      {escolha && <EscolhaDoNumero contato={escolha} onEscolha={escolher} />}
    </div>
  );
}

export function Agenda({ agenda, contatos, daEmpresa, comLista, send }: Props): VNode {
  // A cada vez que a aba abre, também sem a permissão (com a pendente, o hospedeiro pergunta na janela do iPhone).
  useEffect(() => {
    send({ cmd: 'contactsOpened' });
  }, []);
  const concedida = agenda.permissao === 'concedida';
  if (!concedida && !comLista) return <AvisoDaPermissao send={send} classe="body" estilo={ESTILO_DO_AVISO} />;
  return (
    <Lista
      quantos={concedida ? agenda.quantos : 0}
      contatos={concedida ? contatos : SEM_AGENDA}
      daEmpresa={comLista ? daEmpresa : SEM_EMPRESA}
      comLista={comLista}
      concedida={concedida}
      send={send}
    />
  );
}
