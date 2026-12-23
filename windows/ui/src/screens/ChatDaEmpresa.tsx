// Configurações → Chat da empresa, no iPhone (spec das telas novas do iPhone, 3, 4.1 e 6.2): a tela do Android
// (settings/CompanyChatScreen.kt), com os textos dele e "este iPhone".
// - Fora do chat: o texto, o campo "Código da empresa" (o formato STAR-XXXX-XXXX no placeholder), a ajuda, o erro (o
//   triângulo e o texto, como o do Entrar) e, no fim, o "Ligar ao chat". O botão vale com o campo vazio: o vazio diz que o
//   código não existe sem sair do iPhone (o servidor conta as tentativas erradas). Um pedido por vez. Os erros são os do
//   Android (chat/ChatLinker.kt); o texto do servidor nunca chega aqui. O código só fica no campo: ele sai do campo assim
//   que o iPhone liga, e o teclado não o aprende (sem a correção, a capitalização em maiúsculas).
// - Ligado: as linhas do linhasDoChat (Task 6: com a da localização), (Task 4) a linha da lista da empresa (com a lista: a hora da última leitura boa
//   desta abertura do app, quando a versão é a do estado; senão, a do estado) e "Para tirar o iPhone do chat, fale com a
//   Starsonic.", sem um "Desligar do chat" (o Android também não tem: quem tira o aparelho é o técnico, na página de
//   administração). (Task 6) Para quem manda a posição e já viu a explicação, a seção "Para a localização" no fim.
// O POST /api/v1/computadores e o chatLink são do cliente do chat (cliente.ts, ligarComputador): a tela que sai no meio do
// pedido não impede a ligação.
import { useEffect, useRef, useState } from 'preact/hooks';
import { BackBar } from '../components/BackBar';
import { ErroChat } from '../chat/api';
import type { ChatCliente } from '../chat/cliente';
import type { LidaDaLista } from '../chat/listaDaEmpresa';
import {
  CHAT_DA_EMPRESA,
  CODIGO_DA_EMPRESA,
  CODIGO_ERRADO,
  CODIGO_NAO_FICA_NO_IPHONE,
  ESTE_IPHONE_NAO_ESTA_LIGADO,
  FORMATO_DO_CODIGO,
  LIGAR_AO_CHAT,
  LIGUE_ESTE_IPHONE_COM_O_CODIGO,
  ligadoAoChatDa,
  linhaDaLista,
  NAO_DEU_PARA_LIGAR,
  PARA_TIRAR_O_IPHONE,
  SEM_INTERNET_TENTE,
  TENTATIVAS_ERRADAS,
} from '../chat/textos';
import { IconAlert } from '../icons';
import { mandaAPosicao } from '../localizacao/regras';
import { ParaALocalizacao } from '../localizacao/ParaALocalizacao';
import { LOCALIZACAO_PAUSADA, localizacaoNoExpediente } from '../localizacao/textos';
import type { AppState } from '../state';
import type { Send } from '../types';

/**
 * As linhas do item "Chat da empresa" das Configurações e da tela dele (o linhasDoChat do Android): fora do chat, "Este
 * iPhone não está ligado ao chat."; ligado, "Ligado ao chat da <empresa>." e (Task 6) a da localização, só com a da
 * empresa ligada e a marca da pessoa: a pausa do gerente primeiro, ou o expediente (só com o texto dele).
 */
export function linhasDoChat(state: Pick<AppState, 'chat' | 'localizacao'>): string[] {
  const chat = state.chat;
  if (!chat?.ligado) return [ESTE_IPHONE_NAO_ESTA_LIGADO];
  const linhas = [ligadoAoChatDa(chat.empresa)];
  const l = state.localizacao;
  if (l?.ligada && l.manda) {
    if (l.pausada) linhas.push(LOCALIZACAO_PAUSADA);
    else if (l.expediente) linhas.push(localizacaoNoExpediente(l.expediente));
  }
  return linhas;
}

/**
 * (iPhone 1.0) A linha da lista da empresa da tela (a do Android): só com a lista (a `empresa.situacao` "ok"), com o
 * `lidaEm` da última leitura boa desta abertura do app quando a versão dela é a do estado, e com o `atualizadaEm` do
 * estado quando não é (a lista guardada de antes, ou a leitura que ainda não chegou ao estado). null sem lista.
 */
export function linhaDaListaDoChat(state: Pick<AppState, 'empresa'>, lida: LidaDaLista | null, agora?: number): string | null {
  const empresa = state.empresa;
  if (empresa.situacao !== 'ok') return null;
  const lidaEm = lida !== null && lida.versao === (empresa.versao ?? '') ? lida.lidaEm : empresa.atualizadaEm;
  return linhaDaLista(empresa.quantos, lidaEm, agora);
}

/** O erro do Ligar ao chat (o do Android); `doCodigo`: o campo fica inválido. */
function erroDoLigar(e: unknown): { texto: string; doCodigo: boolean } {
  if (e instanceof ErroChat && e.status === 404 && e.erro === 'codigo') return { texto: CODIGO_ERRADO, doCodigo: true };
  if (e instanceof ErroChat && e.status === 429 && e.erro === 'tentativas') return { texto: TENTATIVAS_ERRADAS, doCodigo: false };
  if (e instanceof ErroChat && e.status === 0) return { texto: SEM_INTERNET_TENTE, doCodigo: false };
  return { texto: NAO_DEU_PARA_LIGAR, doCodigo: false };
}

/** Depois de o servidor ligar, o botão espera o estado chegar ligado; sem ele nesse tempo (o núcleo não gravou a chave, e
 *  o toast diz), o botão volta. */
const ESPERA_DO_ESTADO_MS = 5000;

const ID_DA_AJUDA = 'chat-empresa-ajuda';
const ID_DO_ERRO = 'chat-empresa-erro';

interface Props {
  state: AppState;
  cliente: ChatCliente;
  /** (Task 4) A última leitura boa da lista da empresa desta abertura do app (o useLidaDaLista). */
  lida: LidaDaLista | null;
  /** (Task 6) Os comandos da seção "Para a localização". */
  send: Send;
  onBack(): void;
}

export function ChatDaEmpresa({ state, cliente, lida, send, onBack }: Props) {
  const ligado = state.chat?.ligado === true;
  const [codigo, setCodigo] = useState('');
  const [esperando, setEsperando] = useState(false);
  const [erro, setErro] = useState<{ texto: string; doCodigo: boolean } | null>(null);
  const campo = useRef<HTMLInputElement>(null);
  // O pedido em curso, também para um segundo toque antes de o botão ser desenhado desligado: um código, um aparelho.
  const emCurso = useRef(false);
  const [ligou, setLigou] = useState(0);

  useEffect(() => {
    if (ligado) setEsperando(false);
  }, [ligado]);
  useEffect(() => {
    if (ligou === 0) return;
    const espera = setTimeout(() => setEsperando(false), ESPERA_DO_ESTADO_MS);
    return () => clearTimeout(espera);
  }, [ligou]);

  const lista = ligado ? linhaDaListaDoChat(state, lida) : null;

  const ligar = async (e: Event) => {
    e.preventDefault();
    if (emCurso.current) return;
    if (!codigo.trim()) {
      setErro({ texto: CODIGO_ERRADO, doCodigo: true });
      return;
    }
    emCurso.current = true;
    setEsperando(true);
    setErro(null);
    try {
      await cliente.ligarComputador(codigo);
      setCodigo('');
      setLigou((n) => n + 1);
    } catch (falha) {
      setErro(erroDoLigar(falha));
      setEsperando(false);
      // O botão desligado perdeu o foco: ele volta ao campo, para corrigir o código (e não se a pessoa o levou a outro lugar).
      if (!document.activeElement || document.activeElement === document.body) campo.current?.focus();
    } finally {
      emCurso.current = false;
    }
  };

  return (
    <>
      <BackBar title={CHAT_DA_EMPRESA} onBack={onBack} />
      <div class="body scroll chat-empresa">
        {ligado ? (
          <>
            <div class="chat-empresa-linhas">
              {linhasDoChat(state).map((linha) => (
                <p key={linha} class="chat-empresa-linha">
                  {linha}
                </p>
              ))}
              {lista !== null && <p class="chat-empresa-linha chat-empresa-lista">{lista}</p>}
            </div>
            <p class="chat-empresa-ajuda">{PARA_TIRAR_O_IPHONE}</p>
            {state.localizacao && mandaAPosicao(state) && state.localizacao.explicada && (
              <ParaALocalizacao localizacao={state.localizacao} send={send} />
            )}
          </>
        ) : (
          <form class="chat-empresa-form" onSubmit={ligar} noValidate>
            <p class="chat-empresa-linha">{LIGUE_ESTE_IPHONE_COM_O_CODIGO}</p>
            <div class="field">
              <label class="label" for="chat-empresa-codigo">
                {CODIGO_DA_EMPRESA}
              </label>
              <input
                ref={campo}
                id="chat-empresa-codigo"
                class="input"
                autocomplete="off"
                autocapitalize="characters"
                autocorrect="off"
                spellcheck={false}
                enterkeyhint="go"
                placeholder={FORMATO_DO_CODIGO}
                value={codigo}
                aria-invalid={erro?.doCodigo ? 'true' : undefined}
                aria-describedby={erro ? `${ID_DA_AJUDA} ${ID_DO_ERRO}` : ID_DA_AJUDA}
                onInput={(e) => {
                  setCodigo(e.currentTarget.value);
                  setErro(null);
                }}
              />
              <p class="chat-empresa-ajuda" id={ID_DA_AJUDA}>
                {CODIGO_NAO_FICA_NO_IPHONE}
              </p>
              {erro && (
                <p class="field-error" id={ID_DO_ERRO} role="alert">
                  <IconAlert size="sm" />
                  <span>{erro.texto}</span>
                </p>
              )}
            </div>
            <button type="submit" class="btn btn-cyan btn-block chat-empresa-ligar" disabled={esperando}>
              {LIGAR_AO_CHAT}
            </button>
          </form>
        )}
      </div>
    </>
  );
}
