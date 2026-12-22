// A janela principal: recebe o estado do C++ pela ponte e desenha a tela que ele pede (Entrar ou a principal, com
// as abas Teclado, Atalhos, Recentes e Contatos, as Configurações, o Sobre, os formulários e a área do administrador).
// Não decide nenhuma regra. Com uma ligação (`ligacao`), a tela da ligação toma a janela; quando a última acaba, volta
// o Teclado. O `ring` toca aqui, também o bipe do fim da ligação (o aviso do canto, aviso.tsx, recebe as mesmas
// mensagens e não toca). O Ctrl + P (rc.3) é só desta janela: abre o diálogo da área do administrador, um por vez e
// nunca por cima da ligação, de outro diálogo ou de um menu aberto; com a área aberta, vai direto para ela. O app não
// imprime: o Ctrl + P nunca chega ao imprimir do navegador. (rc.4) A lista da empresa (a contatosEmpresa) fica guardada
// aqui, a de `vez` mais alta, também a que chega antes do primeiro estado, e vai à tela Contatos e (rc.6) ao Teclado e à
// tela da ligação, onde o contato também se acha pelo nome (lista-de-contatos.ts).
// (iPhone) O estado com `plataforma: "ios"` liga o modo iPhone (plataforma.ts): o .win leva o data-plataforma="ios" (a
// área segura e o toque do app.css), o viewport vai até as bordas da tela, e saem a barra de título (com as zonas de
// redimensionar), os atalhos de teclado (Ctrl+1 a 4 e Ctrl + P), a pergunta da atualização, a área do administrador, o
// toque (o `ring` e o `update` são ignorados) e a aba Atalhos. A mensagem `abrir` (o toque no aviso da perdida) leva aos
// Recentes, como a última ligação que acaba volta ao Teclado. A agenda do iPhone (a mensagem `agenda`) fica guardada
// aqui, como a lista da empresa (a de `vez` mais alta): vai à aba Contatos do iPhone (Agenda.tsx) e às sugestões do
// Teclado, do Transferir e da Nova ligação, no lugar dos `contatos`. As teclas do Teclado bipam com o Bipe ao digitar (o
// `config.bipeTecla`), e o Sobre abre os avisos de licença (Licencas.tsx; no Windows, os do OpenH264, da libvpx e da libyuv).
// (0.2.0) O chat (chat/): o cliente é criado uma vez, junto com a ponte, e recebe o `chat` do estado e a conta em uso a
// cada mudança. A aba Chat entra nas abas do Windows só com o computador ligado ao chat (o `chat.ligado`), com o Ctrl+5.
// O cartão Chat fica na área do administrador. (Task 6) A conversa (a vista chatConversa) toma o lugar das abas; o Esc,
// sem diálogo nem menu aberto, volta dela para a lista. O clique no aviso do chat (o `abrir` com a tela "chat") leva à
// conversa dele; com a conversa 0, ou uma que não está na lista quando ela chega, à aba Chat. Com outra pessoa no chat
// (a troca de conta), as telas do chat da de antes saem para a aba Chat. (Task 5) A nova conversa, o novo grupo, os
// membros e o pôr pessoas (as vistas chatNova, chatNovoGrupo, chatMembros e chatPor) também tomam o lugar das abas; a
// conversa que elas criam abre com o Voltar para a lista. As de uma conversa (a conversa, os membros e o pôr pessoas)
// saem para a aba Chat quando ela sai da lista (R26), e todas, quando a pessoa não está mais no chat. O toast delas é
// o mesmo da ponte (R31), também o dos arquivos da conversa (Task 7). Um arquivo arrastado para a janela nunca navega
// (R39).
// (Mapa) A sétima aba (Ctrl+7) é do mapa/: o MapaCliente (mapa/cliente.ts) usa a sessão do chat; ela aparece com o PC marcado
// "Mostra o mapa" e a localização da empresa ligada, e some (a vista volta ao Teclado) quando uma das duas acaba.
// (Reuniões) A sexta aba (Ctrl+6) é do reunioes/: o cliente das reuniões (reunioes/cliente.ts) usa a sessão do cliente
// do chat, e a aba só aparece depois da primeira leitura que dá certo (as reuniões liberadas para a empresa).
// (3b) A reunião dentro do app (reunioes/vista.ts e telas/Reuniao.tsx): a vista é montada uma vez, junto da tela de
// agora e fora da raiz dela (o `comVista`): enquanto a reunião está na vista, a tela de baixo fica inerte e o aviso
// curto vai para a vista. Ao fechar, a aba Reuniões. (Task 6) A ligação que toca com a vista à vista é o cartão da tela
// 12, por cima da página (telas/CartaoDaLigacao.tsx), e a janela não muda; na pausa (a vista escondida), a tela da
// ligação de sempre, só de voz e sem o grande, com a faixa da tela 13; com a ligação em espera pelo "Voltar para a
// reunião", o cartão da espera. As ligações e o emEspera vão às duas pausas: a da vista e a do navegador.
// (0.3.0) O vídeo: as memórias das vistas desta página (video/vistas.ts) são guardadas uma vez, junto com a ponte, e vão
// às vistas de vídeo pelo VideoContexto. Os avisos do vídeo (os toasts do AVISOS_DE_5_S) ficam 5 s na tela; os outros,
// os 2 s de sempre. (Task 8) O chat na ligação: numa ligação com um colega do chat (video/chatDaLigacao.ts), o Chat da
// tela da ligação e do grande abre a conversa com ele (a dupla, criada se ainda não existe), só para a ligação de cima de
// agora e só com ela sozinha. Na janela normal, a tela é a barra da ligação, a faixa dela (FaixaDaLigacao.tsx) e a
// conversa; no grande, o painel da direita. No fim da ligação com a conversa na tela, ela fica (a vista chatConversa,
// com o Voltar para a aba Chat); sem ela, o Teclado, como sempre. (0.4.0) A sala de vídeo em cima (o `salaDe` e o
// `salaEmCima`, só no Windows) toma o lugar da tela da ligação na janela normal (sala/TelaDaSala.tsx). Com você fora dela
// (a ligação de fora atendida, ou a sala de volta ainda em espera: o `foraDaSala`), a faixa "Você está fora da sala"
// (sala/FaixaForaDaSala.tsx) fica entre a barra da ligação e a tela; com a sala embaixo, a tela é a de uma ligação, sem o Chat.
// (iPhone 1.0) O chat no iPhone (spec das telas novas do iPhone, 6.2): o primeiro estado do iPhone liga o modo iPhone do
// cliente do chat (o modoIphone, antes do primeiro atualizar). A aba Chat é a quarta, também fora do chat: aí ela mostra
// o convite (chat/telas/Convite.tsx), cujo "Ligar ao chat" abre Configurações → Chat da empresa (a vista chatEmpresa,
// screens/ChatDaEmpresa.tsx), como o item dela nas Configurações. No mesmo primeiro estado, o cliente das reuniões e o do
// mapa são desligados de vez (o desligar: eles não sobem no iPhone e nunca pedem nada). O `abrir` com a tela "chat" (o
// toque no aviso do chat) vale como no Windows: a conversa, ou a aba Chat. (Task 4) O ListaDaEmpresaCliente
// (chat/listaDaEmpresa.ts) é criado com os outros clientes e só o iPhone o atualiza (o `chat.ligado` e a
// `empresa.versao`): ele confere a lista da empresa no servidor do chat e manda a nova no companyList; a tela Chat da
// empresa mostra a hora da última leitura boa. (Task 6) A localização (localizacao/): a explicação toma a tela principal
// (sem o cabeçalho e sem as abas) quando a pessoa manda a posição e ainda não a viu, só numa aba e sem ligação (nunca
// por cima das Configurações, de uma tela do chat ou da ligação); depois dela, o aviso do primeiro que falta fica
// embaixo do cabeçalho das abas, e a tela Chat da empresa ganha a seção "Para a localização".
import { render, type JSX } from 'preact';
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { prepararAListaDaEmpresa } from './agenda-com-a-empresa';
import { createBridge } from './bridge';
import { ChatCliente } from './chat/cliente';
import { enderecoDoChat } from './chat/endereco';
import { ListaDaEmpresaCliente, useLidaDaLista } from './chat/listaDaEmpresa';
import { Conversa } from './chat/telas/Conversa';
import { Convite } from './chat/telas/Convite';
import { Lista } from './chat/telas/Lista';
import { Membros } from './chat/telas/Membros';
import { NovaConversa } from './chat/telas/NovaConversa';
import { NovoGrupo } from './chat/telas/NovoGrupo';
import { PorPessoas } from './chat/telas/PorPessoas';
import type { Conversa as ConversaDaLista } from './chat/tipos';
import { useAcao, useVistaChat } from './chat/usarChat';
import { MapaCliente } from './mapa/cliente';
import { Aba as AbaMapa } from './mapa/Aba';
import { useVistaMapa } from './mapa/usarMapa';
import { ReunioesCliente } from './reunioes/cliente';
import { podeVoltarDaLigacao, ReuniaoNoApp } from './reunioes/vista';
import { Aba as AbaReunioes, type LinkDoApp } from './reunioes/telas/Aba';
import { SEM_CHAT_ENTRE_PELO_NAVEGADOR, SERVIDOR_NAO_RESPONDEU } from './reunioes/textos';
import { Fechar } from './reunioes/telas/Fechar';
import { Nova as NovaReuniao } from './reunioes/telas/Nova';
import { avisoDaLigacao, CartaoDaLigacao } from './reunioes/telas/CartaoDaLigacao';
import { FaixaDoTelefone, FaixaForaDaReuniao } from './reunioes/telas/Faixas';
import { Reuniao, useVistaDaReuniao } from './reunioes/telas/Reuniao';
import { useVistaReunioes } from './reunioes/usarReunioes';
import { AdminLogin } from './components/AdminLogin';
import { Atualizacao } from './components/Atualizacao';
import { BackBar } from './components/BackBar';
import { Header } from './components/Header';
import { Nav, TABS } from './components/Nav';
import { TitleBar } from './components/TitleBar';
import { Toast } from './components/Toast';
import { Admin } from './screens/Admin';
import { Agenda } from './screens/Agenda';
import { AtalhoForm } from './screens/AtalhoForm';
import { Atalhos, FOCO_TITULO } from './screens/Atalhos';
import { ChatDaEmpresa } from './screens/ChatDaEmpresa';
import { Aviso as AvisoDaLocalizacao } from './localizacao/Aviso';
import { Explicacao } from './localizacao/Explicacao';
import { mandaAPosicao, primeiroAviso } from './localizacao/regras';
import { Configuracoes } from './screens/Configuracoes';
import { ContatoForm } from './screens/ContatoForm';
import { Contatos } from './screens/Contatos';
import { Entrar } from './screens/Entrar';
import { Licencas } from './screens/Licencas';
import { Ligacao } from './screens/Ligacao';
import { foraDaSala, salaDe, salaEmbaixo, salaEmCima } from './sala/estado';
import { FaixaForaDaSala } from './sala/FaixaForaDaSala';
import { TelaDaSala } from './sala/TelaDaSala';
import { Grande } from './video/Grande';
import { Recentes } from './screens/Recentes';
import { Sobre } from './screens/Sobre';
import { Teclado } from './screens/Teclado';
import { createRinger } from './ring';
import type { AgendaContact, AgendaSummary, AppState, CompanyContact } from './state';
import { accountDot, accountTitle, agendaSuggestions } from './format';
import { useLayout } from './layout';
import { applyIphoneViewport, IPHONE_TABS, isIos } from './plataforma';
import { acompanharAAreaVisivel } from './areaVisivel';
import type { Send, Tab, View } from './types';
import { useColegaDaLigacao } from './video/chatDaLigacao';
import { soVozDoApp, videoDoApp } from './video/estado';
import { FaixaDaLigacao } from './video/FaixaDaLigacao';
import { AvisoOuvindo } from './reunioes/AvisoOuvindo';
import { AVISOS_DE_5_S } from './video/textos';
import { criarVideoDaPagina, VideoContexto } from './video/vistas';

const bridge = createBridge();
const chatCliente = new ChatCliente({ bridge, base: enderecoDoChat() });
const reunioesCliente = new ReunioesCliente({ chat: chatCliente, bridge, base: enderecoDoChat() });
const mapaCliente = new MapaCliente({ chat: chatCliente, base: enderecoDoChat() });
// (iPhone 1.0) Parado até o primeiro `atualizar` com o chat ligado: só o iPhone o atualiza.
const listaDaEmpresaCliente = new ListaDaEmpresaCliente({ chat: chatCliente, bridge, base: enderecoDoChat() });
const reuniaoNoApp = new ReuniaoNoApp({ reunioes: reunioesCliente, chat: chatCliente, bridge, base: enderecoDoChat() });
const videoDaPagina = criarVideoDaPagina(bridge, 'principal');
// (0.2.0, R39) Um arquivo arrastado para a janela nunca navega, em lugar nenhum dela: sem isto, o WebView2 abriria o
// file:// do arquivo (e o núcleo gravaria o caminho dele no diagnóstico). Só a conversa que recebe arquivos (com o
// lugar de escrever) os põe como anexos; um texto arrastado fica com o navegador.
for (const tipo of ['dragover', 'drop'] as const) {
  document.addEventListener(tipo, (e) => {
    if (e.dataTransfer?.types.includes('Files')) e.preventDefault();
  });
}
const ringer = createRinger();
const ORIGEM_DO_CHAT = new URL(enderecoDoChat()).origin;
const TOAST_MS = 2000;
/** (vídeo, etapa 2) Os avisos do vídeo (a câmera, o H.264, a recusa) ficam mais tempo: dizem o que fazer. */
const TOAST_DO_VIDEO_MS = 5000;
/** As abas do Windows, na ordem da navegação: com o computador ligado ao chat, também o Chat e, com as reuniões
 *  liberadas, as Reuniões. */
function abasDoWindows(chatLigado: boolean, reunioes: boolean, mapa: boolean): Tab[] {
  const quais = (t: Tab) =>
    t === 'chat' ? chatLigado : t === 'reunioes' ? chatLigado && reunioes : t === 'mapa' ? chatLigado && mapa : true;
  return TABS.map((t) => t.tab).filter(quais);
}
/** Ctrl+1 a 7: as abas na ordem da navegação (o 5, o Chat, só com o computador ligado ao chat; o 6, as Reuniões, e o
 *  7, o Mapa, só com a aba à vista). */
const TECLA_ABA: Record<string, Tab> = Object.fromEntries(TABS.map((t, i) => [String(i + 1), t.tab]));

/**
 * (rc.4) A mesma lista da empresa (cada leitura boa vem com outra `vez`, também a de uma planilha que não mudou): a de
 * antes fica, e a tela Contatos não refaz uma lista que pode ter 10.000 contatos.
 */
function mesmaLista(a: CompanyContact[], b: CompanyContact[]): boolean {
  return a.length === b.length && a.every((c, i) => c.nome === b[i].nome && c.numero === b[i].numero && c.observacao === b[i].observacao);
}

/**
 * (iPhone) A mesma agenda (a aba Contatos que abre lê a agenda de novo, e a lista vem com outra `vez`): a de antes fica, e
 * nem a aba nem as sugestões refazem uma lista que pode ter milhares de contatos.
 */
function mesmaAgenda(a: AgendaContact[], b: AgendaContact[]): boolean {
  return (
    a.length === b.length &&
    a.every((c, i) => c.nome === b[i].nome && c.numeros.length === b[i].numeros.length && c.numeros.every((n, j) => n === b[i].numeros[j]))
  );
}

/** (iPhone) Um estado do iPhone sem o `agenda` (fora do contrato): a aba fica como sem a permissão. */
const SEM_AGENDA: AgendaSummary = { permissao: 'pendente', vez: 0, quantos: 0 };
/** (iPhone 1.0) A lista da empresa da tela da ligação do iPhone: nenhuma. */
const SEM_LISTA_DA_EMPRESA: CompanyContact[] = [];

function initialView(): View {
  const v = bridge.initialView;
  if (v === 'configuracoes' || v === 'sobre') return { kind: v };
  return { kind: 'tab', tab: v ?? 'teclado' };
}

/** A área do administrador por cima da tela de agora (Voltar volta para ela). */
function comAdmin(v: View): View {
  return v.kind === 'admin' ? v : { kind: 'admin', back: v };
}

/** (0.2.0) As telas do chat fora da aba (a conversa, a nova conversa, o novo grupo, os membros e o pôr pessoas). */
function telaDoChat(v: View): boolean {
  return v.kind === 'chatConversa' || v.kind === 'chatNova' || v.kind === 'chatNovoGrupo' || v.kind === 'chatMembros' || v.kind === 'chatPor';
}

/** (0.2.0) A conversa de uma tela do chat que é de uma conversa (a conversa, os membros e o pôr pessoas); senão, null. */
function conversaDaTela(v: View): number | null {
  return v.kind === 'chatConversa' || v.kind === 'chatMembros' || v.kind === 'chatPor' ? v.conversa : null;
}

const ABA_CHAT: View = { kind: 'tab', tab: 'chat' };
const ABA_REUNIOES: View = { kind: 'tab', tab: 'reunioes' };

/** O mais que o link do app espera o chat decidir se a aba Reuniões aparece. */
const ESPERA_DO_LINK_MS = 30_000;

function App() {
  const [state, setState] = useState<AppState | null>(null);
  const [view, setView] = useState<View>(initialView);
  const [toast, setToast] = useState<{ texto: string; vez: number } | null>(null);
  // (Reuniões) O link do app que espera a aba Reuniões pôr no campo e entrar.
  // Ele espera no App até o chat responder (`pronto` falso) e então vai à aba, que o serve uma vez. A `vez` nunca
  // volta.
  const [linkDoApp, setLinkDoApp] = useState<(LinkDoApp & { conta: string | null; pronto: boolean }) | null>(null);
  const contadorDoLink = useRef(0);
  // O último toast e quantos chegaram (nunca volta a zero): a edição do atalho sabe que o C++ recusou (o motivo vem num
  // toast, com o texto da loja) e distingue essa resposta de um aviso de outra coisa.
  const [toasts, setToasts] = useState({ n: 0, texto: '' });
  const [reinstalar, setReinstalar] = useState(false);
  // A pergunta da atualização aberta (o `update` do C++), até a resposta.
  const [atualizacao, setAtualizacao] = useState<{ versao: string; notas: string; vez: number } | null>(null);
  // (3b) A pergunta "Sair da reunião?" (o fechar da janela e o "Atualizar agora" com a pessoa na reunião): `saindo` é o
  // `sair` no ar.
  const [pergunta, setPergunta] = useState<{ para: 'fechar' | 'atualizar'; saindo: boolean } | null>(null);
  // (rc.4) A lista da empresa da última contatosEmpresa (a de `vez` mais alta: uma mais velha que chega atrasada não vale).
  const [daEmpresa, setDaEmpresa] = useState<{ vez: number; contatos: CompanyContact[] }>({ vez: 0, contatos: [] });
  // (iPhone) A agenda da última mensagem `agenda` (a de `vez` mais alta, como a da empresa) e as sugestões dela.
  const [daAgenda, setDaAgenda] = useState<{ vez: number; contatos: AgendaContact[] }>({ vez: 0, contatos: [] });
  const sugestoesDaAgenda = useMemo(() => agendaSuggestions(daAgenda.contatos), [daAgenda.contatos]);
  // O diálogo da área do administrador (o Ctrl + P).
  const [adminLogin, setAdminLogin] = useState(false);
  // (iPhone 1.0) A pessoa (a chave da conta) que tocou no Continuar da explicação da localização e esperou 5 s sem o
  // estado com a `explicada` (o núcleo não gravou a marca): para ela, a explicação sai até o app abrir de novo.
  const [passouDaExplicacao, setPassouDaExplicacao] = useState<string | null>(null);
  const [numero, setNumero] = useState('');
  const tecladoVez = useRef(0);
  // As saídas de som de agora (o `ring` vem logo depois do estado): o Toque e o alto-falante da ligação.
  const saidas = useRef({ toque: '', altoFalante: '' });
  // O estado de agora para os atalhos de teclado (registrados uma vez).
  const atual = useRef<AppState | null>(null);
  atual.current = state;
  // (iPhone) O modo do último estado que chegou, para as mensagens que vêm logo depois dele (o toque, a atualização, o
  // `abrir` que o `ready` traz depois do estado) e para as teclas.
  const noIphone = useRef(false);

  const send = useCallback<Send>((command) => bridge.send(command), []);
  const layout = useLayout();
  const ios = isIos(state);

  useEffect(() => {
    bridge.onVersionMismatch(() => setReinstalar(true));
    const parar = bridge.subscribe((msg) => {
      if (msg.type === 'state') {
        const iphone = isIos(msg.state);
        // (iPhone) No primeiro estado do modo iPhone, antes de a primeira tela dele ser desenhada, a página vai até as
        // bordas da tela e fica sem o zoom.
        if (iphone && !noIphone.current) {
          applyIphoneViewport();
          // (iPhone 1.0) A janela na área visível (com o teclado aberto, acima dele).
          acompanharAAreaVisivel();
          chatCliente.modoIphone();
          // (iPhone 1.0) As reuniões e o mapa não sobem no iPhone.
          reunioesCliente.desligar();
          mapaCliente.desligar();
        }
        noIphone.current = iphone;
        saidas.current = { toque: msg.state.audio.toque, altoFalante: msg.state.audio.altoFalante };
        setState(msg.state);
      } else if (msg.type === 'toast') {
        setToast((t) => ({ texto: msg.texto, vez: (t?.vez ?? 0) + 1 }));
        setToasts((t) => ({ n: t.n + 1, texto: msg.texto }));
      } else if (msg.type === 'ring') {
        // (iPhone) Quem toca é a tela de chamada do iPhone, e o bipe do fim é do hospedeiro.
        if (!noIphone.current) ringer.play(msg.tipo, saidas.current);
      } else if (msg.type === 'update') {
        // (iPhone) A atualização é a da App Store.
        if (!noIphone.current) setAtualizacao((a) => ({ versao: msg.versao, notas: msg.notas, vez: (a?.vez ?? 0) + 1 }));
      } else if (msg.type === 'contatosEmpresa') {
        setDaEmpresa((atual) =>
          msg.vez > atual.vez ? { vez: msg.vez, contatos: mesmaLista(atual.contatos, msg.contatos) ? atual.contatos : msg.contatos } : atual,
        );
        // (iPhone 1.0) A lista fica pronta para a aba Contatos (a ordem de até 10.000 contatos) quando chega, e não quando a
        // aba abre.
        if (noIphone.current) prepararAListaDaEmpresa(msg.contatos);
      } else if (msg.type === 'agenda') {
        // (iPhone) Uma lista mais velha que chega atrasada não vale.
        setDaAgenda((atual) =>
          msg.vez > atual.vez ? { vez: msg.vez, contatos: mesmaAgenda(atual.contatos, msg.contatos) ? atual.contatos : msg.contatos } : atual,
        );
      } else if (msg.type === 'abrir') {
        // (iPhone) O toque no aviso da perdida. (0.2.0, Windows; iPhone 1.0) O clique no aviso do chat: a conversa dele (a
        // lista ainda chegando mostra a aba Chat até ela), ou, com a conversa 0, a aba Chat.
        if (noIphone.current && msg.tela === 'recentes') setView({ kind: 'tab', tab: 'recentes' });
        else if (msg.tela === 'chat') {
          setView(msg.conversa > 0 ? { kind: 'chatConversa', conversa: msg.conversa, back: ABA_CHAT } : ABA_CHAT);
        } else if (!noIphone.current && msg.tela === 'reunioes') {
          // (Reuniões) O clique fora dos botões do aviso do pedido: a aba Reuniões, se ela existe (a tecla Ctrl + 6 tem
          // a mesma regra). Sem ela, a pessoa fica onde estava.
          // A reunião do app, escondida pelo "Telefone" e sem ligação: o clique volta para ela.
          if (reuniaoNoApp.vista().fase === 'naReuniao' && !atual.current?.ligacao) reuniaoNoApp.voltar();
          else if (atual.current?.chat?.ligado && reunioesCliente.vista().aba) setView(ABA_REUNIOES);
        } else if (!noIphone.current && msg.tela === 'reuniao') {
          // (Reuniões) O link do app (starsonic://reuniao/<código>): espera o chat responder (o efeito do `linkDoApp`)
          // e então vai à aba Reuniões, com o link no campo e o "Entrar" dele. Um link novo toma o lugar do que espera.
          const conta = atual.current?.conta?.id ?? null;
          setLinkDoApp({ codigo: msg.codigo, vez: ++contadorDoLink.current, conta, pronto: false });
        }
      } else if (msg.type === 'reuniaoResposta') {
        // (Reuniões) A resposta do aviso ao pedido que ele mostra: o cliente tira o pedido e chama a rota.
        if (!noIphone.current) void reunioesCliente.responder(msg.pedido, msg.resposta);
      }
    });
    bridge.send({ cmd: 'ready' });
    return parar;
  }, []);

  useEffect(() => {
    if (state) document.body.dataset.pronto = '1';
  }, [state !== null]);

  // (0.2.0) O chat: a vista dele, e o `chat` do estado e a conta em uso passados ao cliente a cada mudança. Os dois são
  // efeitos de layout: a vista que esvazia numa troca de conta entra no mesmo desenho do cabeçalho com a conta nova, e a
  // lista da pessoa de antes nunca aparece com ela (Review Focus 1).
  const vistaChat = useVistaChat(chatCliente);
  const resumoDoChat = state?.chat;
  const contaEmUso = state?.conta ?? null;
  useLayoutEffect(() => {
    chatCliente.atualizar({
      chat: resumoDoChat,
      conta: contaEmUso && { id: contaEmUso.id, ramal: contaEmUso.ramal, nome: contaEmUso.nome, estado: contaEmUso.status },
    });
  }, [
    resumoDoChat?.ligado,
    resumoDoChat?.contaConectada,
    resumoDoChat?.computador,
    contaEmUso?.id,
    contaEmUso?.ramal,
    contaEmUso?.nome,
    contaEmUso?.status,
  ]);
  // (iPhone 1.0) A lista da empresa do servidor do chat: o chat ligado e a versão da lista que o núcleo tem. Depois do
  // atualizar do chat (a conferência pede a chave a ele).
  const versaoDaLista = state?.empresa.versao ?? '';
  useLayoutEffect(() => {
    if (ios) listaDaEmpresaCliente.atualizar({ ligado: resumoDoChat?.ligado === true, versao: versaoDaLista });
  }, [ios, resumoDoChat?.ligado, versaoDaLista]);
  const lidaDaLista = useLidaDaLista(listaDaEmpresaCliente);

  // As reuniões: a aba só existe com o chat ligado e depois de uma leitura que deu certo (vistaReunioes.aba). Com ela
  // na vista (a aba aberta, sem ligação nem tela por cima), o cliente lê a lista na hora e a cada 30 s.
  const vistaReunioes = useVistaReunioes(reunioesCliente);
  const vistaMapa = useVistaMapa(mapaCliente);
  const vistaDaReuniao = useVistaDaReuniao(reuniaoNoApp);
  const reuniaoAberta = vistaDaReuniao.fase !== 'nenhuma';
  // (vídeo, etapa 2) O Ligar com vídeo das telas: só com o vídeo ligado (neutro no iPhone). (3b) Com a reunião aberta
  // dentro do app (e com o soVoz do núcleo), nenhum: as ligações são só de voz, e a câmera é da reunião.
  const comVideo = state !== null && videoDoApp(state).ligado && !soVozDoApp(state) && !reuniaoAberta;
  // A vista cobre a janela (e a tela de baixo fica inerte) enquanto não está escondida pelo "Telefone".
  const reuniaoCobre = reuniaoAberta && !vistaDaReuniao.escondida;
  const reunioesNaVista =
    !ios &&
    !reuniaoCobre &&
    resumoDoChat?.ligado === true &&
    vistaReunioes.aba &&
    view.kind === 'tab' &&
    view.tab === 'reunioes' &&
    !state?.ligacao &&
    state?.tela !== 'entrar';
  // Um efeito de layout: a leitura sai na hora que a aba entra na vista (o useEffect espera o próximo quadro).
  useLayoutEffect(() => {
    reunioesCliente.abaAVista(reunioesNaVista);
  }, [reunioesNaVista]);
  // As ligações do estado vão à reunião do app (a pausa dela e o emEspera do "Voltar para a reunião") e, com o emEspera
  // dela, à pausa da reunião aberta no navegador: a mesma regra. O emEspera também muda sem estado novo (o Voltar e o
  // Voltar à ligação). Um efeito de layout: o useEffect não roda com o relógio da página parado nos testes.
  const ligacaoDoEstado = state?.ligacao ?? null;
  const emEsperaNoApp = vistaDaReuniao.emEspera;
  useLayoutEffect(() => {
    if (!ios) {
      reuniaoNoApp.ligacoes(ligacaoDoEstado);
      reunioesCliente.ligacoes(ligacaoDoEstado, reuniaoNoApp.vista().emEspera);
    }
  }, [ligacaoDoEstado, emEsperaNoApp]);
  // A reunião da vista é dita ao cliente das reuniões: os pedidos dela vão ao aviso com o `escondida`, e ela fica
  // fora da pausa do navegador. Um efeito de layout: o useEffect não roda com o relógio da página parado nos testes.
  // Com a página no `fora` (a queda, a vista à vista), a pessoa deixa de estar na reunião para o app: o aviso do canto
  // e a pausa do navegador a esquecem.
  const codigoNoApp = vistaDaReuniao.fase === 'fora' ? null : (vistaDaReuniao.reuniao?.codigo ?? null);
  const escondidaNoApp = vistaDaReuniao.escondida;
  useLayoutEffect(() => {
    reunioesCliente.reuniaoNoApp(codigoNoApp === null ? null : { codigo: codigoNoApp, escondida: escondidaNoApp });
  }, [codigoNoApp, escondidaNoApp]);
  // Os aparelhos das Configurações vão à reunião no app: no passe e, depois, a cada troca.
  const microfoneDoEstado = state?.audio.microfone;
  const altoFalanteDoEstado = state?.audio.altoFalante;
  const cameraDoEstado = state?.video?.camera;
  useLayoutEffect(() => {
    if (microfoneDoEstado === undefined || altoFalanteDoEstado === undefined) return;
    reuniaoNoApp.aparelhos({
      microfone: microfoneDoEstado,
      altoFalante: altoFalanteDoEstado,
      camera: cameraDoEstado ?? '',
    });
  }, [microfoneDoEstado, altoFalanteDoEstado, cameraDoEstado]);
  // A aba some com a pessoa nela (o semReunioes, o chat desligado): a vista vai para o Teclado de fato, e não só a
  // tela.
  // Sem isto, a aba que volta (as reuniões liberadas de novo) puxaria a pessoa de volta para ela sozinha.
  const abaDasReunioes = !ios && resumoDoChat?.ligado === true && vistaReunioes.aba;
  useLayoutEffect(() => {
    if (abaDasReunioes) return;
    setView((v) => {
      const daAba = v.kind === 'tab' && v.tab === 'reunioes';
      return daAba || v.kind === 'reuniaoNova' ? { kind: 'tab', tab: 'teclado' } : v;
    });
  }, [abaDasReunioes]);
  // (Mapa) A aba some com a pessoa nela (a marca do PC saiu, a localização foi desligada): o Teclado. Quem nunca viu a
  // aba (o cenário do mapa da ponte falsa abre nela antes da primeira leitura) fica onde está.
  const abaDoMapa = !ios && resumoDoChat?.ligado === true && vistaMapa.aba;
  const mapaJaFoiVisto = useRef(false);
  useLayoutEffect(() => {
    if (abaDoMapa) {
      mapaJaFoiVisto.current = true;
      return;
    }
    if (!mapaJaFoiVisto.current) return;
    setView((v) => (v.kind === 'tab' && v.tab === 'mapa' ? { kind: 'tab', tab: 'teclado' } : v));
  }, [abaDoMapa]);
  // O link que ainda espera a aba é largado 30 s depois de chegar, com o aviso do sem chat (o chat fica em
  // `precisaConta` enquanto a conta do telefone não conecta, sem prazo). O efeito sai (e o relógio com ele) quando o
  // link é decidido.
  const vezDoLinkQueEspera = linkDoApp !== null && !linkDoApp.pronto ? linkDoApp.vez : null;
  useEffect(() => {
    if (vezDoLinkQueEspera === null) return;
    const relogio = setTimeout(() => {
      reunioesCliente.avisar(SEM_CHAT_ENTRE_PELO_NAVEGADOR);
      setLinkDoApp((x) => (x?.vez === vezDoLinkQueEspera ? null : x));
    }, ESPERA_DO_LINK_MS);
    return () => clearTimeout(relogio);
  }, [vezDoLinkQueEspera]);
  // O clique num link de reunião numa conversa do chat segue o caminho do link do app: o mesmo `linkDoApp`, servido
  // uma vez pelo efeito de baixo para a conta do momento (um clique novo toma o lugar do que espera).
  const entrarPelaConversa = useCallback((codigo: string) => {
    setLinkDoApp({ codigo, vez: ++contadorDoLink.current, conta: atual.current?.conta?.id ?? null, pronto: false });
  }, []);
  // O link do app (starsonic://reuniao/<código>) espera o chat responder pela primeira vez e é servido ou largado uma
  // única vez, só para a pessoa de quando chegou (a troca de conta o larga, sem aviso). O app nunca entra sozinho:
  // largado, ele não volta quando a conexão voltar.
  const situacaoDoChat = vistaChat.situacao;
  useEffect(() => {
    const l = linkDoApp;
    if (ios || l === null || l.pronto) return;
    const largar = (aviso?: string) => {
      if (aviso !== undefined) reunioesCliente.avisar(aviso);
      setLinkDoApp((x) => (x?.vez === l.vez ? null : x));
    };
    // Um link que chegou sem conta conhecida (o primeiro estado ainda não desenhado, ou a conta que aparece depois)
    // adota a primeira conta que aparecer; entre duas contas conhecidas, a troca larga o link, sem aviso.
    if (l.conta === null && contaEmUso !== null) return setLinkDoApp({ ...l, conta: contaEmUso.id });
    if (l.conta !== null && contaEmUso?.id !== l.conta) return largar();
    if (resumoDoChat?.ligado !== true) return largar(SEM_CHAT_ENTRE_PELO_NAVEGADOR);
    if (situacaoDoChat === 'fora') return largar(SERVIDOR_NAO_RESPONDEU);
    if (situacaoDoChat !== 'pronto' || !vistaReunioes.respondeu) return;
    // A leitura que falhou (ou a lista sem conexão) é o chat que não respondeu; sem a aba e sem falha, é o chat sem as
    // reuniões (o 403 semReunioes).
    if (!vistaReunioes.conectado) return largar(SERVIDOR_NAO_RESPONDEU);
    if (!vistaReunioes.aba) return largar(SEM_CHAT_ENTRE_PELO_NAVEGADOR);
    if (state?.ligacao) {
      // A aba não é desenhada com a tela da ligação por cima: o Entrar recusa direto, e o erro dele vai ao aviso curto.
      void reuniaoNoApp.entrar(l.codigo).then((r) => {
        if (!r.ok && r.erro !== null) reunioesCliente.avisar(r.erro);
      });
      return largar();
    }
    setView(ABA_REUNIOES);
    setLinkDoApp({ ...l, pronto: true });
  }, [
    linkDoApp,
    contaEmUso?.id,
    resumoDoChat?.ligado,
    situacaoDoChat,
    vistaReunioes.respondeu,
    vistaReunioes.aba,
    vistaReunioes.conectado,
    state?.ligacao != null,
  ]);
  // A vista da reunião fechou: a aba Reuniões (e, com ela de volta à vista, a lista lida de novo). Sem a aba (ela sumiu
  // com a vista aberta), o Teclado: a pessoa não é puxada para a aba quando ela voltar.
  // (Task 7) A vista que fecha escondida (o fim ou a queda no "Telefone" ou na pausa de uma ligação) deixa a pessoa
  // onde está, com o aviso curto.
  const reuniaoEstavaAberta = useRef(false);
  const reuniaoCobriaAntes = useRef(false);
  useLayoutEffect(() => {
    if (reuniaoEstavaAberta.current && !reuniaoAberta && reuniaoCobriaAntes.current) {
      setView(abaDasReunioes ? ABA_REUNIOES : { kind: 'tab', tab: 'teclado' });
    }
    reuniaoEstavaAberta.current = reuniaoAberta;
    reuniaoCobriaAntes.current = reuniaoCobre;
  }, [reuniaoAberta, reuniaoCobre]);
  // A pergunta de sair some se a pessoa deixa a reunião sozinha (o fim, a queda) sem ter escolhido; com o `sair` no ar,
  // ela fica até ele terminar.
  useLayoutEffect(() => {
    if (pergunta && !pergunta.saindo && vistaDaReuniao.fase !== 'naReuniao') setPergunta(null);
  }, [pergunta, vistaDaReuniao.fase]);
  // A pergunta dá lugar a uma ligação que começa a tocar (o "Atender" do cartão fica sob a pergunta modal) e, a da
  // atualização, a qualquer ligação (o núcleo não atualiza com uma). Com o `sair` no ar, ela fica.
  const tocandoAgora = state?.ligacao?.top.phase === 'ringing';
  const comLigacao = state?.ligacao != null;
  const tocavaAntes = useRef(false);
  useLayoutEffect(() => {
    const comecouATocar = tocandoAgora && !tocavaAntes.current;
    tocavaAntes.current = tocandoAgora;
    if (pergunta && !pergunta.saindo && (comecouATocar || (pergunta.para === 'atualizar' && comLigacao))) {
      setPergunta(null);
    }
  }, [pergunta, tocandoAgora, comLigacao]);

  // (0.2.0) A conversa das vistas chatConversa, chatMembros e chatPor, quando a lista já a tem. Uma que não está nela
  // com a lista já lida (o aviso de uma conversa que saiu, ou que não existe; o grupo de que a pessoa saiu ou foi tirada,
  // R26) leva à aba Chat; as telas do chat fora da aba também vão para ela quando a pessoa não está mais no chat.
  const idDaVista = conversaDaTela(view);
  const conversaDaVista = idDaVista === null ? null : (vistaChat.conversas.find((c) => c.id === idDaVista) ?? null);
  const semATela =
    telaDoChat(view) && vistaChat.situacao !== 'entrando' && (vistaChat.situacao !== 'pronto' || (idDaVista !== null && conversaDaVista === null));
  useEffect(() => {
    if (semATela) setView(ABA_CHAT);
  }, [semATela]);
  // (0.2.0) O toast das telas do chat (R31): o mesmo da ponte, sem contar como um toast do C++ (os `toasts` da edição do
  // atalho são só os dele).
  const avisarNaTela = useCallback((texto: string) => setToast((t) => ({ texto, vez: (t?.vez ?? 0) + 1 })), []);
  // (Reuniões) O aviso curto do cliente das reuniões (o erro do "Abrir no navegador" do menu) é um toast como os
  // outros: cada `vez` nova é um aviso novo (o da vista de quando a tela abriu já passou).
  const avisoDasReunioes = useRef(vistaReunioes.avisoCurto?.vez ?? 0);
  useLayoutEffect(() => {
    const aviso = vistaReunioes.avisoCurto;
    if (aviso && aviso.vez !== avisoDasReunioes.current) {
      avisoDasReunioes.current = aviso.vez;
      avisarNaTela(aviso.texto);
    }
  }, [vistaReunioes.avisoCurto, avisarNaTela]);
  // (Task 7) O aviso curto do fim da reunião (cada `vez` nova é um fim; o que não diz nada vem com o texto null).
  const fimDaReuniao = useRef(vistaDaReuniao.fim?.vez ?? 0);
  useLayoutEffect(() => {
    const fim = vistaDaReuniao.fim;
    if (fim && fim.vez !== fimDaReuniao.current) {
      fimDaReuniao.current = fim.vez;
      if (fim.texto !== null) avisarNaTela(fim.texto);
    }
  }, [vistaDaReuniao.fim, avisarNaTela]);
  // (vídeo, etapa 2) O chat na ligação: o colega da ligação de cima no chat (o Chat), a ação do Chat (a falha do pedido é
  // o toast das telas do chat), a conversa que ele abriu, com o id da ligação de cima (ela sai quando a de cima muda), e a
  // conversa da ligação na tela no último desenho com a ligação (no fim dela, ela fica).
  const colegaDaLigacao = useColegaDaLigacao(chatCliente, vistaChat, state);
  const acaoDoChat = useAcao(avisarNaTela);
  const [chatDaLigacao, setChatDaLigacao] = useState<{ conversa: number; ligacao: number } | null>(null);
  const conversaNaLigacao = useRef<number | null>(null);
  const idDeCima = state?.ligacao?.top.id ?? 0;
  useEffect(() => {
    setChatDaLigacao((c) => (c !== null && c.ligacao !== idDeCima ? null : c));
  }, [idDeCima]);
  // Outra pessoa no chat (a troca de conta, o chat que desligou ou saiu): as telas do chat da de antes saem.
  const euNoChat = vistaChat.eu?.id ?? null;
  // A chave da lista segue o último id da pessoa: do chat entrando (sem pessoa) para o primeiro id não muda (a lista
  // não nasce de novo, o menu do "+" aberto fica aberto); de um id para outro, muda.
  const daLista = useRef<{ ultimo: number | null; chave: number }>({ ultimo: null, chave: 0 });
  if (euNoChat !== null) {
    if (daLista.current.ultimo !== null && daLista.current.ultimo !== euNoChat) daLista.current.chave += 1;
    daLista.current.ultimo = euNoChat;
  }
  const chaveDaLista = daLista.current.chave;
  const euAntes = useRef<number | null>(null);
  useEffect(() => {
    if (euAntes.current !== null && euAntes.current !== euNoChat) {
      // A Nova reunião é da pessoa de antes: com outra, a aba (ou o Teclado, se a aba sumiu: o efeito acima).
      setView((v) => (telaDoChat(v) ? ABA_CHAT : v.kind === 'reuniaoNova' ? ABA_REUNIOES : v));
    }
    euAntes.current = euNoChat;
  }, [euNoChat]);
  // O Esc, sem diálogo nem menu aberto (e fora da ligação), volta da conversa para a lista.
  const vistaAtual = useRef(view);
  vistaAtual.current = view;
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const v = vistaAtual.current;
      if (e.key !== 'Escape' || e.isComposing || v.kind !== 'chatConversa' || atual.current?.ligacao) return;
      if (document.querySelector('dialog[open], [role="menu"]')) return;
      setView(v.back);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  // Um link tel:/sip:/callto: põe o número no Teclado (a cada vez que `tecladoVez` muda; nunca liga sozinho).
  useEffect(() => {
    if (!state || state.tecladoVez === tecladoVez.current) return;
    tecladoVez.current = state.tecladoVez;
    setNumero(state.teclado);
    setView({ kind: 'tab', tab: 'teclado' });
  }, [state?.tecladoVez]);

  // O Toque ou o alto-falante trocado com o toque tocando: o toque passa para a saída nova.
  useEffect(() => {
    if (state) ringer.setOutputs({ toque: state.audio.toque, altoFalante: state.audio.altoFalante });
  }, [state?.audio.toque, state?.audio.altoFalante]);

  // A última ligação acabou: volta ao Teclado (spec da W1, 7.2); (vídeo, etapa 2) com a conversa da ligação na tela, a
  // vista vira a chatConversa dela, com o Voltar para a aba Chat. Uma ligação que chega fecha o diálogo do administrador
  // (ele não volta sozinho depois dela).
  const emLigacao = state?.ligacao != null;
  const estavaEmLigacao = useRef(false);
  useEffect(() => {
    if (estavaEmLigacao.current && !emLigacao) {
      const fica = conversaNaLigacao.current;
      setView(fica !== null ? { kind: 'chatConversa', conversa: fica, back: ABA_CHAT } : { kind: 'tab', tab: 'teclado' });
      conversaNaLigacao.current = null;
    }
    if (emLigacao) setAdminLogin(false);
    estavaEmLigacao.current = emLigacao;
  }, [emLigacao]);

  // (vídeo, etapa 2) O núcleo só volta a janela a `normal` quando a última ligação acaba: se a do vídeo acabou e a que
  // tocava ficou sozinha (ainda tocando), o grande não serve (sem Recusar nem Atender). A página mostra a tela da
  // ligação e pede o `normal` uma vez por ligação que toca.
  // (0.4.0) O mesmo com a ligação de fora atendida (a sala embaixo): você fica fora dela, só com a voz, e o grande não serve
  // (um grande escuro, sem o Voltar para a sala). A tela da ligação, com a faixa "Você está fora da sala", aparece na hora, e a
  // página pede o `normal` uma vez por ligação de fora (o id da de cima).
  const toqueNoGrande = state?.ligacao != null && state.ligacao.top.phase === 'ringing' && state.video != null && videoDoApp(state).janela !== 'normal';
  const foraDaSalaNoGrande =
    state?.ligacao != null && state.video != null && salaEmbaixo(state.ligacao, salaDe(state)) && videoDoApp(state).janela !== 'normal';
  // (3b) Com a reunião aberta dentro do app, o tamanho da janela é o dela: a ligação que toca aparece no cartão por
  // cima da página (a tela 12), sem mudar a janela, e a pausa pede a janela normal.
  const idQueToca = !reuniaoAberta && (toqueNoGrande || foraDaSalaNoGrande) ? state!.ligacao!.top.id : null;
  useEffect(() => {
    if (idQueToca !== null) send({ cmd: 'videoWindow', modo: 'normal' });
  }, [idQueToca, send]);

  // O foco de volta (`foco` da aba) vale uma vez: a aba que o recebeu já o aplicou, no efeito da montagem dela, e uma
  // tela guardada em `back` por outro lugar (o Menu, o Ctrl + P) não o repete.
  useEffect(() => {
    if (view.kind === 'tab' && view.foco !== undefined) setView({ kind: 'tab', tab: view.tab });
  }, [view]);

  // A área do administrador fechou no C++ (Sair, 10 min sem uso, a janela fechou): a tela dela sai.
  const adminAberto = state?.admin.aberto === true;
  useEffect(() => {
    if (state && !adminAberto && view.kind === 'admin') setView(view.back);
  }, [adminAberto, view.kind, state !== null]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), AVISOS_DE_5_S.has(toast.texto) ? TOAST_DO_VIDEO_MS : TOAST_MS);
    return () => clearTimeout(t);
  }, [toast]);

  // Ctrl+1 a 7 trocam a aba (o 5, o Chat, só com o computador ligado ao chat; o 6, as Reuniões, e o 7, o Mapa, só com
  // a aba à vista); Ctrl + P abre a área do administrador.
  // (iPhone) Nenhum dos dois.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (noIphone.current || !e.ctrlKey || e.altKey || e.metaKey || e.shiftKey) return;
      if (e.code === 'KeyP' || (e.key ?? '').toLowerCase() === 'p') {
        e.preventDefault();
        const s = atual.current;
        // Nada por cima da ligação, de outro diálogo ou de um menu aberto (o Menu, as contas, o ⋯ de um atalho).
        if (!s || s.ligacao || document.querySelector('dialog[open], [role="menu"]')) return;
        // Nem por cima da vista da reunião: o diálogo iria para a camada de cima, sobre ela, e o login poria a área do
        // administrador por baixo dela.
        const vista = reuniaoNoApp.vista();
        if (vista.fase !== 'nenhuma' && !vista.escondida) return;
        if (s.admin.aberto) setView(comAdmin);
        else setAdminLogin(true);
        return;
      }
      const aba = TECLA_ABA[e.key];
      if (!aba || document.querySelector('dialog[open]')) return;
      if (aba === 'chat' && !atual.current?.chat?.ligado) return;
      if (aba === 'reunioes' && !(atual.current?.chat?.ligado && reunioesCliente.vista().aba)) return;
      if (aba === 'mapa' && !(atual.current?.chat?.ligado && mapaCliente.vista().aba)) return;
      e.preventDefault();
      setView({ kind: 'tab', tab: aba });
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const mudarNumero = useCallback((update: (atual: string) => string) => setNumero(update), []);
  const responderAtualizacao = useCallback((agora: boolean) => {
    // (3b) Atualizar tira a pessoa da reunião: pergunta antes, e a pergunta da atualização fica por baixo.
    if (agora && reuniaoNoApp.vista().fase === 'naReuniao') {
      setPergunta((p) => p ?? { para: 'atualizar', saindo: false });
      return;
    }
    setAtualizacao(null);
    bridge.send({ cmd: agora ? 'updateNow' : 'updateLater' });
  }, []);
  // O "Sair da reunião" da pergunta: o `sair` à página e, depois dele (o `fim`, ou os 2 s), o que a pessoa pediu.
  const sairDaReuniao = useCallback(async (para: 'fechar' | 'atualizar') => {
    setPergunta((p) => p && { ...p, saindo: true });
    await reuniaoNoApp.sair();
    setPergunta(null);
    if (para === 'atualizar') setAtualizacao(null);
    bridge.send({ cmd: para === 'fechar' ? 'closeToTray' : 'updateNow' });
  }, []);
  const fecharAdminLogin = useCallback(() => setAdminLogin(false), []);
  const adminAbriu = useCallback(() => {
    setAdminLogin(false);
    setView(comAdmin);
  }, []);

  // A barra de título do Windows (com as zonas de redimensionar); no iPhone, nenhuma (a de cima é a do próprio iPhone).
  // Antes do primeiro estado a plataforma não se sabe: a janela é a do Windows.
  const plataforma = ios ? 'ios' : undefined;
  // (3b) O fechar da barra com a pessoa na reunião (também no "Telefone" e na pausa de uma ligação) pergunta antes;
  // com a vista aberta em outra fase, fecha a vista e vai à bandeja sem perguntar.
  const sendDaBarra = useCallback<Send>((command) => {
    if (command.cmd !== 'closeToTray') return bridge.send(command);
    const fase = reuniaoNoApp.vista().fase;
    if (fase === 'naReuniao') {
      setPergunta((p) => p ?? { para: 'fechar', saindo: false });
      return;
    }
    reuniaoNoApp.fechar();
    bridge.send(command);
  }, []);
  const barraSemFaixa = (props: Omit<Parameters<typeof TitleBar>[0], 'send'> = {}) =>
    ios ? null : <TitleBar send={sendDaBarra} {...props} />;
  // (3b) A reunião escondida: a faixa vai logo abaixo da barra de qualquer tela do app de sempre. Com a pausa de uma
  // ligação (a tela da ligação por cima), a da tela 13, com o "Voltar para a reunião" só com uma ligação, já atendida;
  // no "Telefone", a da tela 14 (também com uma ligação que só toca: a reunião continua ouvindo a pessoa).
  const ligacaoAgora = state?.ligacao ?? null;
  const faixaDaReuniao = !vistaDaReuniao.escondida ? null : vistaDaReuniao.pausada ? (
    <FaixaForaDaReuniao
      assunto={vistaDaReuniao.reuniao?.assunto ?? ''}
      onVoltar={podeVoltarDaLigacao(ligacaoAgora) ? () => reuniaoNoApp.voltarDaLigacao() : null}
    />
  ) : (
    <FaixaDoTelefone microfone={vistaDaReuniao.microfone} onVoltar={() => reuniaoNoApp.voltar()} />
  );
  // No Compacto e no Mínimo, sem o "Starsonic Phone · ", para a conta caber ao lado do estado (no Mínimo, só o ramal).
  const tituloDaConta = (conta: NonNullable<AppState['conta']>) =>
    layout === 'normal'
      ? `Starsonic Phone · ${accountTitle(conta)}`
      : layout === 'compacto'
        ? accountTitle(conta)
        : conta.ramal;
  // No "Telefone" a barra de título diz "Ocupado · em reunião" e a conta (a tela 14), em qualquer tela do app, também
  // na tela de uma ligação que só toca ou que o Voltar pôs em espera (a pessoa segue na reunião); na pausa, a tela da
  // ligação diz "Ocupado · em ligação" (a tela 13).
  const daReuniaoEscondida: Omit<Parameters<typeof TitleBar>[0], 'send'> =
    faixaDaReuniao && state?.conta
      ? {
          title: tituloDaConta(state.conta),
          status: accountDot(state.conta, vistaDaReuniao.pausada, state.naoPerturbe, true),
        }
      : {};
  const barra = (props: Omit<Parameters<typeof TitleBar>[0], 'send'> = {}) => (
    <>
      {barraSemFaixa({ ...daReuniaoEscondida, ...props })}
      {faixaDaReuniao}
    </>
  );
  // Na reunião, a barra da vista diz "Ocupado · em reunião", também com a ligação que toca no cartão (a tela 12) ou em
  // espera; antes de a pessoa entrar, "Ocupado · em ligação" com uma ligação, como a tela da ligação.
  const naReuniao = vistaDaReuniao.fase === 'naReuniao';
  // A ligação do cartão e da região que a anuncia: só com a vista à vista.
  const ligacaoNaVista = vistaDaReuniao.escondida ? null : ligacaoAgora;
  // (3b) A reunião no app fica fora da raiz de cada tela: a tela de agora é sempre o primeiro filho (a vista, o
  // segundo, não é recriada por uma troca de tela), e inerte enquanto a vista cobre a janela. O aviso curto vai para
  // a vista.
  const vistaDaJanela =
    state && reuniaoAberta ? (
      <Reuniao
        controle={reuniaoNoApp}
        vista={vistaDaReuniao}
        origem={ORIGEM_DO_CHAT}
        barra={(acoes) =>
          barraSemFaixa({
            title: state.conta ? `Starsonic Phone · ${accountTitle(state.conta)}` : undefined,
            status: state.conta
              ? accountDot(state.conta, state.ligacao != null && !naReuniao, state.naoPerturbe, naReuniao)
              : undefined,
            semRedimensionar: true,
            acoes,
          })
        }
        layout={layout}
        plataforma={plataforma}
        toast={<Toast texto={vistaDaReuniao.escondida ? null : (toast?.texto ?? null)} vez={toast?.vez ?? 0} />}
        aviso={avisoDaLigacao(ligacaoNaVista)}
        cartao={
          ligacaoNaVista
            ? (focarAPagina) => (
                <CartaoDaLigacao
                  ligacao={ligacaoNaVista}
                  emEspera={vistaDaReuniao.emEspera}
                  send={send}
                  onVoltarALigacao={() => reuniaoNoApp.voltarALigacao()}
                  onSaiuComOFoco={focarAPagina}
                />
              )
            : null
        }
      />
    ) : null;
  const comVista = (tela: JSX.Element) => (
    <>
      <div class="tela-de-baixo" inert={reuniaoCobre}>
        {tela}
      </div>
      {vistaDaJanela}
      {/* A camada do app: as perguntas modais, fora da tela de baixo e da vista (as duas ficam inertes). A da
          atualização nunca cobre a tela da ligação. */}
      {state && atualizacao && !state.ligacao && (
        <Atualizacao
          key={atualizacao.vez}
          versao={atualizacao.versao}
          notas={atualizacao.notas}
          onAnswer={responderAtualizacao}
        />
      )}
      {pergunta && (
        <Fechar
          saindo={pergunta.saindo}
          noWindows={!ios}
          onContinuar={() => setPergunta(null)}
          onSair={() => void sairDaReuniao(pergunta.para)}
        />
      )}
    </>
  );

  if (!bridge.available) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra()}
        <p class="fatal" role="alert">
          Não foi possível iniciar a interface. Reinstale o Starsonic Phone.
        </p>
      </div>
    );
  }
  if (reinstalar) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra()}
        <p class="fatal" role="alert">
          Reinstale o Starsonic Phone.
        </p>
      </div>
    );
  }
  if (!state) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra()}
      </div>
    );
  }

  // As sugestões do número (o Teclado, o Transferir e a Nova ligação): no iPhone, as da agenda, no lugar dos `contatos`.
  const sugestoes = ios ? sugestoesDaAgenda : state.contatos;
  // (iPhone 1.0) A tela da ligação do iPhone fica sem a lista da empresa (as sugestões só da agenda, como o Teclado e o
  // Android).
  const daEmpresaDaLigacao = ios ? SEM_LISTA_DA_EMPRESA : daEmpresa.contatos;
  const toastEl = <Toast texto={reuniaoCobre ? null : (toast?.texto ?? null)} vez={toast?.vez ?? 0} />;
  // A pergunta da atualização e o diálogo do administrador nunca cobrem a tela da ligação.
  const avisos = (
    <>
      {toastEl}
      {adminLogin && !state.ligacao && <AdminLogin entrarAdmin={state.entrarAdmin} send={send} onCancel={fecharAdminLogin} onOpened={adminAbriu} />}
    </>
  );

  // A conversa da lista na tela: a da vista chatConversa e (vídeo, etapa 2) a do Chat da ligação (o `naLigacao`, embaixo
  // da faixa ou no painel do grande). O `key` é a conversa: a que fica no fim da ligação é a mesma, com o que estava
  // escrito. A da ligação é uma conversa a dois, sem os membros.
  const telaDaConversa = (c: ConversaDaLista, o: { naLigacao?: boolean; onVoltar(): void; onMembros?(): void }) => (
    <Conversa
      key={c.id}
      vista={vistaChat}
      conversa={c}
      cliente={chatCliente}
      send={send}
      video={comVideo}
      naLigacao={o.naLigacao}
      avisar={avisarNaTela}
      onVoltar={o.onVoltar}
      onMembros={o.onMembros ?? (() => {})}
      onReuniao={abaDasReunioes ? entrarPelaConversa : undefined}
      noIphone={ios}
    />
  );

  // A ligação vem antes de tudo, também da tela Entrar (a troca para uma conta sem a senha deixa a conta em uso
  // registrada, e uma ligação dela precisa do Atender e do Desligar); a Entrar volta quando ela acaba.
  if (state.ligacao) {
    const l = state.ligacao;
    // (vídeo, etapa 2) A conversa do Chat: a da ligação de cima, com ela sozinha (com a segunda, a tela da ligação volta,
    // com o cartão dela) e na lista. O Chat pede a conversa a dois com o colega (a que já existe, ou uma nova), e ela abre
    // se a ligação dele ainda está em cima quando ela vem.
    const daLigacao =
      chatDaLigacao !== null && chatDaLigacao.ligacao === l.top.id && l.second === null
        ? (vistaChat.conversas.find((c) => c.id === chatDaLigacao.conversa) ?? null)
        : null;
    conversaNaLigacao.current = daLigacao?.id ?? null;
    const fecharOChat = () => setChatDaLigacao(null);
    const abrirOChat = () => {
      const colega = colegaDaLigacao;
      const ligacao = l.top.id;
      if (!colega) return;
      acaoDoChat.fazer(
        () => chatCliente.criarDupla(colega.id),
        (conversa) => {
          if (atual.current?.ligacao?.top.id === ligacao) setChatDaLigacao({ conversa, ligacao });
        },
      );
    };
    const conversaDaLigacao = (c: ConversaDaLista) => telaDaConversa(c, { naLigacao: true, onVoltar: fecharOChat });

    // (vídeo, etapa 2) O grande e a tela cheia (só no Windows): o vídeo toma a janela no lugar da tela da ligação. No grande
    // a barra de título é a da ligação, sem as zonas de redimensionar; na tela cheia, nenhuma barra. O Chat abre e fecha a
    // conversa no painel da direita (o Voltar dela também o fecha).
    // (0.4.0) Com a sala embaixo (a ligação de fora em cima), a janela é a normal, mesmo com a `janela` diferente dela.
    // (3b) Com a reunião aberta dentro do app, a `janela` é a da reunião, e a ligação é só de voz (sem o grande): a
    // tela da ligação de sempre, que a pausa leva à janela normal.
    const sala = salaDe(state);
    const janela = videoDoApp(state).janela;
    if (janela !== 'normal' && l.top.phase !== 'ringing' && !salaEmbaixo(l, sala) && !reuniaoAberta) {
      // A sala no grande não tem o Chat (dentro da sala só ficam os controles dela).
      const chat =
        sala === null && l.second === null && (colegaDaLigacao !== null || daLigacao !== null)
          ? { aberto: daLigacao !== null, alternar: daLigacao ? fecharOChat : abrirOChat, painel: daLigacao && conversaDaLigacao(daLigacao) }
          : null;
      return comVista(
        <div class={`win call win-${janela === 'telaCheia' ? 'tela-cheia' : 'grande'}`} data-layout={layout} data-plataforma={plataforma}>
          {janela === 'grande' &&
            barra({
              title: state.conta ? `Starsonic Phone · ${accountTitle(state.conta)}` : undefined,
              status: state.conta ? accountDot(state.conta, true, state.naoPerturbe) : undefined,
              semRedimensionar: true,
            })}
          <AvisoOuvindo ouvindo={vistaReunioes.ouvindoNoNavegador} fora />
          <Grande
            key={sala && salaEmCima(l, sala) ? `sala-${sala.id}` : 'ligacao'}
            state={state}
            ligacao={l}
            send={send}
            chat={chat}
            contatos={sugestoes}
            daEmpresa={daEmpresaDaLigacao}
          />
          {toastEl}
        </div>
      );
    }
    // Com a reunião escondida, a barra é a dela (o daReuniaoEscondida): "em reunião" no Telefone, "em ligação" na
    // pausa.
    const barraDaLigacao = barra(
      faixaDaReuniao
        ? {}
        : {
            title: state.conta ? tituloDaConta(state.conta) : undefined,
            status: state.conta ? accountDot(state.conta, true, state.naoPerturbe) : undefined,
          },
    );
    // (vídeo, etapa 2) A conversa do Chat, no tema do app, embaixo da faixa da ligação.
    if (daLigacao) {
      return comVista(
        <div class="win" data-layout={layout} data-plataforma={plataforma}>
          {barraDaLigacao}
          <FaixaDaLigacao state={state} ligacao={l} send={send} onVoltar={fecharOChat} soVoz={reuniaoAberta} />
          <AvisoOuvindo ouvindo={vistaReunioes.ouvindoNoNavegador} fora />
          {conversaDaLigacao(daLigacao)}
          {toastEl}
        </div>
      );
    }
    // (0.4.0) A sala de vídeo em cima (só no Windows, de quem montou): a tela dela, no lugar da tela da ligação. O `key` do id
    // da sala: uma sala nova começa com a tela e a pergunta do Desligar novas.
    const faixaDeFora = sala && foraDaSala(l, sala) ? <FaixaForaDaSala state={state} ligacao={l} sala={sala} send={send} /> : null;
    if (sala && salaEmCima(l, sala)) {
      return comVista(
        <div class="win call" data-layout={layout} data-plataforma={plataforma}>
          {barraDaLigacao}
          {faixaDeFora}
          <AvisoOuvindo ouvindo={vistaReunioes.ouvindoNoNavegador} fora />
          <TelaDaSala key={sala.id} state={state} ligacao={l} sala={sala} contatos={sugestoes} daEmpresa={daEmpresaDaLigacao} send={send} />
          {toastEl}
        </div>
      );
    }
    return comVista(
      <div class="win call" data-layout={layout} data-plataforma={plataforma}>
        {barraDaLigacao}
        {faixaDeFora}
        <Ligacao
          state={state}
          ligacao={l}
          contatos={sugestoes}
          daEmpresa={daEmpresaDaLigacao}
          send={send}
          chat={salaEmbaixo(l, sala) ? null : colegaDaLigacao && { abrir: abrirOChat }}
          ouvindoNoNavegador={vistaReunioes.ouvindoNoNavegador}
          soVoz={reuniaoAberta}
        />
        {toastEl}
      </div>
    );
  }

  // A área do administrador (aberta no C++), também por cima da tela Entrar (os servidores antes da primeira conta).
  if (view.kind === 'admin' && state.admin.aberto) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra({ title: 'Starsonic Phone · Administrador' })}
        <Admin
          admin={state.admin}
          send={send}
          onBack={() => setView(view.back)}
          onLeave={() => setView({ kind: 'tab', tab: 'teclado' })}
          chat={state.chat && { resumo: state.chat, cliente: chatCliente }}
          video={isIos(state) ? undefined : state.video}
        />
        {avisos}
      </div>
    );
  }

  if (state.tela === 'entrar') {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra({ closeLabel: 'Fechar' })}
        <Entrar state={state} send={send} mode="entrar" />
        {avisos}
      </div>
    );
  }

  const voltarAoTeclado = () => setView({ kind: 'tab', tab: 'teclado' });
  // (0.2.0) Uma conversa da lista (ou a que uma tela do chat acabou de criar, já na lista): o Voltar dela vai para a lista.
  const abrirConversa = (conversa: number) => setView({ kind: 'chatConversa', conversa, back: ABA_CHAT });
  let conteudo;
  switch (view.kind) {
    case 'configuracoes':
      conteudo = (
        <Configuracoes
          state={state}
          send={send}
          onBack={voltarAoTeclado}
          onEditAccount={(contaId) => setView({ kind: 'conta', contaId, back: view })}
          onAddAccount={() => setView({ kind: 'conta', back: view })}
          onChatDaEmpresa={ios ? () => setView({ kind: 'chatEmpresa', back: view }) : undefined}
        />
      );
      break;
    case 'chatEmpresa': {
      const daVista = view;
      conteudo = <ChatDaEmpresa state={state} cliente={chatCliente} lida={lidaDaLista} send={send} onBack={() => setView(daVista.back)} />;
      break;
    }
    case 'sobre':
      conteudo = <Sobre versao={state.versao} send={send} onBack={voltarAoTeclado} ios={ios} onLicencas={() => setView({ kind: 'licencas', back: view })} />;
      break;
    case 'licencas':
      conteudo = <Licencas onBack={() => setView(view.back)} ios={ios} />;
      break;
    case 'conta': {
      const conta = view.contaId ? state.contas.find((c) => c.id === view.contaId) : undefined;
      conteudo =
        view.contaId && !conta ? (
          // A conta saiu (removida em outro lugar): nada a editar.
          <BackBar title="Editar conta" onBack={() => setView(view.back)} />
        ) : (
          <Entrar
            key={view.contaId ?? 'nova'}
            state={state}
            send={send}
            mode={conta ? 'editar' : 'adicionar'}
            conta={conta}
            onClose={() => setView(view.back)}
          />
        );
      break;
    }
    case 'contato':
      conteudo = <ContatoForm contato={view.contato} numero={view.numero} nome={view.nome} send={send} onClose={() => setView(view.back)} />;
      break;
    case 'atalho':
      conteudo = (
        <AtalhoForm
          key={view.atalho?.id ?? 'novo'}
          atalho={view.atalho}
          posicao={view.posicao}
          atalhos={state.atalhos}
          toasts={toasts}
          blfDoAdmin={state.admin.blf}
          send={send}
          onClose={() => setView(view.back)}
          onRemoved={() => setView({ kind: 'tab', tab: 'atalhos', foco: FOCO_TITULO })}
        />
      );
      break;
    case 'chatConversa':
      // Sem a conversa na lista (ela ainda chegando), a aba Chat no lugar.
      if (conversaDaVista) {
        const daVista = view;
        conteudo = telaDaConversa(conversaDaVista, {
          onVoltar: () => setView(daVista.back),
          onMembros: () => setView({ kind: 'chatMembros', conversa: conversaDaVista.id, back: daVista }),
        });
      }
      break;
    case 'chatNova': {
      const daVista = view;
      conteudo = (
        <NovaConversa
          vista={vistaChat}
          cliente={chatCliente}
          avisar={avisarNaTela}
          onVoltar={() => setView(daVista.back)}
          onNovoGrupo={() => setView({ kind: 'chatNovoGrupo', back: daVista })}
          onAbrir={abrirConversa}
        />
      );
      break;
    }
    case 'chatNovoGrupo': {
      const daVista = view;
      conteudo = <NovoGrupo vista={vistaChat} cliente={chatCliente} avisar={avisarNaTela} onVoltar={() => setView(daVista.back)} onAbrir={abrirConversa} />;
      break;
    }
    case 'chatMembros':
      // Os membros e o pôr pessoas são de um grupo da lista; sem ele, a aba Chat no lugar (e o efeito leva a ela).
      if (conversaDaVista?.tipo === 'grupo') {
        const daVista = view;
        conteudo = (
          <Membros
            key={conversaDaVista.id}
            vista={vistaChat}
            conversa={conversaDaVista}
            cliente={chatCliente}
            avisar={avisarNaTela}
            onVoltar={() => setView(daVista.back)}
            onPorPessoas={() => setView({ kind: 'chatPor', conversa: conversaDaVista.id, back: daVista })}
          />
        );
      }
      break;
    case 'chatPor':
      if (conversaDaVista?.tipo === 'grupo') {
        const daVista = view;
        conteudo = (
          <PorPessoas
            key={conversaDaVista.id}
            vista={vistaChat}
            conversa={conversaDaVista}
            cliente={chatCliente}
            avisar={avisarNaTela}
            onVoltar={() => setView(daVista.back)}
          />
        );
      }
      break;
    case 'reuniaoNova': {
      // A Nova reunião só existe com a aba (o efeito acima leva ao Teclado quando ela some).
      const daVista = view;
      conteudo = <NovaReuniao cliente={reunioesCliente} onVoltar={() => setView(daVista.back)} />;
      break;
    }
    case 'tab':
    case 'admin':
      break;
  }
  // (vídeo, etapa 2) A ligação acabou com a conversa dela na tela: ela fica já neste desenho, no mesmo lugar (com o que
  // estava escrito), até o efeito do fim da ligação passar a vista para ela.
  const ficou = estavaEmLigacao.current ? vistaChat.conversas.find((c) => c.id === conversaNaLigacao.current) : undefined;
  if (ficou) conteudo = telaDaConversa(ficou, { onVoltar: () => setView(ABA_CHAT) });

  if (conteudo) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra()}
        {conteudo}
        {avisos}
      </div>
    );
  }

  // (iPhone) Sem a aba Atalhos: uma tela de antes que fosse ela (o cenário da ponte falsa) é o Teclado. (0.2.0) Sem o
  // computador ligado ao chat, sem a aba Chat (a tela que fosse ela é o Teclado). Uma tela do chat de uma conversa que a
  // lista ainda não tem (ou não tem mais) mostra a aba Chat.
  const abas = ios ? IPHONE_TABS : abasDoWindows(state.chat?.ligado === true, vistaReunioes.aba, vistaMapa.aba);
  const tab = view.kind === 'tab' && abas.includes(view.tab) ? view.tab : telaDoChat(view) && abas.includes('chat') ? 'chat' : 'teclado';
  const conta = state.conta;
  // (iPhone 1.0) A localização: a explicação no lugar da tela principal (numa aba, sem ligação), uma vez por pessoa
  // (a chave da conta: a de outra pessoa começa de novo, com o Continuar ligado); depois dela, o aviso do que falta.
  const localizacao = ios ? state.localizacao : undefined;
  const mandaAqui = localizacao !== undefined && mandaAPosicao(state);
  const pessoaDaExplicacao = `${conta?.id ?? ''}|${conta?.ramal ?? ''}`;
  const explicacaoDevida = localizacao !== undefined && mandaAqui && !localizacao.explicada && passouDaExplicacao !== pessoaDaExplicacao;
  if (localizacao && explicacaoDevida && view.kind === 'tab' && !state.ligacao) {
    return comVista(
      <div class="win" data-layout={layout} data-plataforma={plataforma}>
        {barra()}
        <Explicacao
          key={pessoaDaExplicacao}
          empresa={state.chat?.empresa ?? ''}
          expediente={localizacao.expediente}
          send={send}
          onPassou={() => setPassouDaExplicacao(pessoaDaExplicacao)}
        />
        {avisos}
      </div>
    );
  }
  const avisoDaLocalizacao = localizacao && mandaAqui && localizacao.explicada ? primeiroAviso(localizacao) : null;
  return comVista(
    <div class="win" data-layout={layout} data-plataforma={plataforma}>
      {barra()}
      {conta && <Header state={state} conta={conta} send={send} navigate={setView} current={view} layout={layout} />}
      {avisoDaLocalizacao && <AvisoDaLocalizacao qual={avisoDaLocalizacao} send={send} />}
      <main class="main" aria-label={TABS.find((t) => t.tab === tab)!.label}>
        {tab === 'teclado' && (
          <Teclado
            numero={numero}
            setNumero={mudarNumero}
            contatos={sugestoes}
            daEmpresa={ios ? null : daEmpresa.contatos}
            recentes={state.recentes}
            send={send}
            bipe={ios && state.config.bipeTecla === true}
            video={comVideo}
          />
        )}
        {tab === 'atalhos' && (
          <Atalhos
            atalhos={state.atalhos}
            ligacao={state.ligacao}
            send={send}
            puxa={state.admin.puxa === true}
            foco={view.kind === 'tab' ? view.foco : undefined}
            onNew={(posicao, foco) => setView({ kind: 'atalho', posicao, back: { kind: 'tab', tab: 'atalhos', foco } })}
            onEdit={(atalho, posicao, foco) => setView({ kind: 'atalho', atalho, posicao, back: { kind: 'tab', tab: 'atalhos', foco } })}
          />
        )}
        {/* (iPhone) Tocar numa linha liga de volta (spec 4.1), e sem o "Salvar contato": os contatos são os da agenda. */}
        {tab === 'recentes' && (
          <Recentes
            recentes={state.recentes}
            perdidas={state.perdidas}
            send={send}
            ligarAoTocar={ios}
            video={comVideo}
            onSaveContact={ios ? undefined : (n, nome) => setView({ kind: 'contato', numero: n, nome, back: view })}
          />
        )}
        {/* (iPhone) A agenda do iPhone, só para ver e ligar. */}
        {tab === 'contatos' &&
          (ios ? (
            <Agenda
              agenda={state.agenda ?? SEM_AGENDA}
              contatos={daAgenda.contatos}
              daEmpresa={daEmpresa.contatos}
              comLista={state.empresa.situacao === 'ok'}
              send={send}
            />
          ) : (
            <Contatos
              contatos={state.contatos}
              daEmpresa={daEmpresa.contatos}
              comPlanilha={state.empresa.link !== ''}
              video={comVideo}
              send={send}
              onNew={() => setView({ kind: 'contato', back: view })}
              onEdit={(contato) => setView({ kind: 'contato', contato, back: view })}
            />
          ))}
        {/* (0.2.0) A busca e o menu da lista são da pessoa: com outra pessoa (a troca de conta), a lista começa de
        novo; a chave não muda quando o chat acaba de entrar (de nenhuma pessoa para a primeira). */}
        {/* (iPhone 1.0) Fora do chat (também tirado dele, o `fora`), o convite no lugar da lista. */}
        {tab === 'chat' &&
          (ios && (state.chat?.ligado !== true || vistaChat.situacao === 'fora') ? (
            <Convite onLigar={() => setView({ kind: 'chatEmpresa', back: { kind: 'tab', tab: 'chat' } })} />
          ) : (
            <Lista
              key={chaveDaLista}
              vista={vistaChat}
              onNovaConversa={() => setView({ kind: 'chatNova', back: view })}
              onNovoGrupo={() => setView({ kind: 'chatNovoGrupo', back: view })}
              onAbrir={abrirConversa}
              onFecharAviso={() => chatCliente.dispensarComputadorNovo()}
            />
          ))}
        {tab === 'reunioes' && (
          <AbaReunioes
            vista={vistaReunioes}
            onNova={() => setView({ kind: 'reuniaoNova', back: view })}
            onCopiar={(r) => void reunioesCliente.copiar(r)}
            onCancelar={(codigo) => reunioesCliente.cancelar(codigo)}
            base={enderecoDoChat()}
            onAbrirDaLinha={(codigo) =>
              void reunioesCliente.abrirNoNavegador(codigo).then((r) => {
                if (!r.ok && r.erro !== null) reunioesCliente.avisar(r.erro);
              })
            }
            onAbrirDoCampo={(codigo) => reunioesCliente.abrirNoNavegador(codigo)}
            onAbrirComoConvidado={(codigo) => reunioesCliente.abrirComoConvidado(codigo)}
            onEntrar={(codigo) => reuniaoNoApp.entrar(codigo)}
            linkDoApp={linkDoApp?.pronto ? linkDoApp : null}
            onLinkDoApp={(vez) => setLinkDoApp((l) => (l?.vez === vez ? null : l))}
          />
        )}
        {tab === 'mapa' && <AbaMapa vista={vistaMapa} cliente={mapaCliente} send={send} avisar={avisarNaTela} />}
      </main>
      <Nav tabs={abas} tab={tab} onSelect={(t) => setView({ kind: 'tab', tab: t })} keyShortcuts={!ios} naoLidas={vistaChat.naoLidas} />
      {avisos}
    </div>
  );
}

render(
  <VideoContexto.Provider value={videoDaPagina}>
    <App />
  </VideoContexto.Provider>,
  document.getElementById('app')!,
);
