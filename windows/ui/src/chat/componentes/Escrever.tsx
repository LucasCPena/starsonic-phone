// O lugar de escrever da conversa (os quadros Conversa e Grupo): um textarea que cresce até 5 linhas (depois, rola por
// dentro) e o Enviar. O Enter envia, e o Shift+Enter pula linha; o texto fica em até 4.000 caracteres, contados como o
// servidor conta (pontos de código: um emoji conta 1), e "Faltam <n>" aparece com 200 ou menos. Um texto só de espaços
// não sai. O foco vai ao campo quando a conversa abre e volta a ele depois do Enviar. (Task 7) O clipe (o seletor de
// arquivos do Windows, com vários de uma vez) e, em cima do campo, os anexos, cada um com o "×", até o Enviar; com
// algum anexo, o Enviar vale também sem texto. Os anexos e o arrastar e o colar são da conversa (Conversa.tsx).
// (iPhone 1.0) No iPhone, o return do teclado pula linha e só o Enviar envia (como no Android: o teclado do celular não
// tem o Shift+Enter), o campo não ganha o foco quando a conversa abre (o teclado do iPhone não sobe sozinho), o toque no
// Enviar não tira o foco do campo (o pointerdown dele sem o padrão: o teclado fica aberto), e o foco só volta ao campo,
// depois do Enviar e do "×" de um anexo, se o campo o tinha no começo do toque.
import { useLayoutEffect, useRef, useState } from 'preact/hooks';
import { limitCharacters } from '../../format';
import { IconArrowRight, IconClipe } from '../../icons';
import { ANEXAR, ENVIAR, faltam } from '../textos';
import { Anexos, type Anexo } from './Anexos';

/** O texto de uma mensagem tem até 4.000 caracteres (docs/chat-protocolo.md, seção 3). */
const MAX_TEXTO = 4000;
/** O "Faltam <n>" aparece com 200 ou menos. */
const FALTAM_A_PARTIR_DE = 200;
const ID_DO_FALTAM = 'escrever-faltam';

interface Props {
  /** O nome do campo para o leitor de tela ("Mensagem para Ana Souza"). */
  rotulo: string;
  placeholder: string;
  /** (Task 7) Os arquivos que vão no próximo Enviar. */
  anexos: Anexo[];
  onAnexar(arquivos: File[]): void;
  onTirar(chave: number): void;
  onEnviar(texto: string): void;
  /** (iPhone 1.0) No modo iPhone: o foco no campo só pelo toque nele (o teclado do iPhone). */
  noIphone?: boolean;
}

export function Escrever({ rotulo, placeholder, anexos, onAnexar, onTirar, onEnviar, noIphone = false }: Props) {
  const [texto, setTexto] = useState('');
  const campo = useRef<HTMLTextAreaElement>(null);
  const seletor = useRef<HTMLInputElement>(null);
  /** (iPhone 1.0) O campo tinha o foco no começo do último toque no lugar de escrever (antes de o foco mudar). */
  const tinhaOFoco = useRef(false);
  const restam = MAX_TEXTO - [...texto].length;

  useLayoutEffect(() => {
    if (!noIphone) campo.current?.focus();
  }, []);
  // A altura acompanha o texto, até o max-height do app.css (5 linhas).
  useLayoutEffect(() => {
    const el = campo.current;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = `${el.scrollHeight + el.offsetHeight - el.clientHeight}px`;
  }, [texto]);

  const enviar = () => {
    if (!texto.trim() && anexos.length === 0) return;
    onEnviar(texto);
    setTexto('');
  };
  /** O foco de volta ao campo (depois do Enviar e do "×" de um anexo); no iPhone, só se ele o tinha. */
  const voltarAoCampo = () => {
    if (!noIphone || tinhaOFoco.current) campo.current?.focus();
  };

  return (
    <div
      class="escrever"
      onPointerDownCapture={
        noIphone
          ? () => {
              tinhaOFoco.current = document.activeElement === campo.current;
            }
          : undefined
      }
    >
      {anexos.length > 0 && (
        <Anexos
          anexos={anexos}
          onTirar={(chave) => {
            onTirar(chave);
            voltarAoCampo();
          }}
        />
      )}
      <div class="escrever-linha">
        <button type="button" class="escrever-anexar" aria-label={ANEXAR} title={ANEXAR} onClick={() => seletor.current?.click()}>
          <IconClipe />
        </button>
        <input
          ref={seletor}
          type="file"
          multiple
          hidden
          onChange={(e) => {
            const el = e.currentTarget;
            const escolhidos = [...(el.files ?? [])];
            // O mesmo arquivo escolhido de novo também conta.
            el.value = '';
            onAnexar(escolhidos);
          }}
        />
        <div class="escrever-texto">
          <textarea
            ref={campo}
            class="escrever-campo"
            rows={1}
            aria-label={rotulo}
            aria-describedby={restam <= FALTAM_A_PARTIR_DE ? ID_DO_FALTAM : undefined}
            placeholder={placeholder}
            value={texto}
            onInput={(e) => {
              const el = e.currentTarget;
              const cabe = limitCharacters(el.value, MAX_TEXTO);
              // No limite, o que passa sai também do campo (o estado igual não desenharia de novo).
              if (cabe !== el.value) el.value = cabe;
              setTexto(cabe);
            }}
            onKeyDown={(e) => {
              // (iPhone 1.0) No iPhone, o return pula linha (o padrão do campo), e só o Enviar envia.
              if (noIphone || e.key !== 'Enter' || e.shiftKey || e.isComposing) return;
              e.preventDefault();
              enviar();
            }}
          />
          {restam <= FALTAM_A_PARTIR_DE && (
            <span id={ID_DO_FALTAM} class="escrever-faltam">
              {faltam(restam)}
            </span>
          )}
        </div>
        <button
          type="button"
          class="escrever-enviar"
          aria-label={ENVIAR}
          title={ENVIAR}
          // (iPhone 1.0) O toque não tira o foco do campo: o teclado do iPhone fica aberto.
          onPointerDown={noIphone ? (e) => e.preventDefault() : undefined}
          onClick={() => {
            enviar();
            voltarAoCampo();
          }}
        >
          <IconArrowRight />
        </button>
      </div>
    </div>
  );
}
