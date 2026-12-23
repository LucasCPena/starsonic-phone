// (iPhone 1.0) A lista da empresa no iPhone (spec das telas novas do iPhone, 4.4; docs/ponte-windows.md, "A lista da
// empresa no iPhone"): a conferência do GET /api/v1/empresa/contatos (docs/chat-protocolo.md, seção 14) e o companyList
// que entrega ao núcleo a lista nova. O cliente fica parado até o primeiro `atualizar` com o chat ligado, e só o iPhone
// chama o `atualizar` (o main.tsx, com o `chat.ligado` e a `empresa.versao` do estado).
// - O CORS do servidor não deixa a página mandar o If-None-Match nem ler o ETag e o Lista-Lida-Em: a conferência baixa a
//   lista inteira e compara a `versao` do corpo com a `empresa.versao` do estado. Só uma versão diferente vai ao núcleo
//   (o companyList, com a chave com que a lista foi baixada); com a mesma, nada vai, e só a hora da leitura muda.
// - Os quatro momentos, sempre com o chat ligado: o `atualizar` que liga o chat (a abertura, o primeiro estado ligado e
//   o Ligar ao chat); a `janela` na frente, se a última conferência começou há 15 minutos ou mais; o evento
//   `listaDeContatos` com uma versão diferente da última que o servidor deu; e cada conexão dos eventos (o `conectou`),
//   se a última conferência falhou (sem rede, um 5xx, a resposta fora da regra).
// - Uma conferência por vez: a pedida no meio de outra roda uma vez só, depois dela.
// - O 401 é o da chave: o chaveRecusada do cliente do chat (no iPhone, o chatUnlink). O 404 (um servidor sem a lista) e
//   o 429 não fazem nada até a próxima conferência.
// - O `atualizar` que desliga o chat esquece tudo: a última leitura, a falha e a resposta a caminho (uma resposta de
//   antes não manda nada).
// - O `lida` é a última leitura boa desta abertura do app (a `versao` e o `lidaEm` do corpo): a tela Chat da empresa
//   mostra a hora dela quando a versão é a do estado.
// Nada da lista vai ao console.
import { useLayoutEffect, useState } from 'preact/hooks';
import type { Bridge } from '../bridge';
import { criarApi, ehChave, ErroChat } from './api';
import type { ChatCliente } from './cliente';

/** A `janela` na frente confere de novo se a última conferência começou há 15 minutos ou mais. */
export const ESPERA_DA_FRENTE_MS = 900_000;

export interface LidaDaLista {
  versao: string;
  lidaEm: number;
}

export class ListaDaEmpresaCliente {
  private readonly chat: ChatCliente;
  private readonly bridge: Bridge;
  private readonly base: string;
  private readonly agora: () => number;
  private readonly ouvintes = new Set<() => void>();
  /** O chat ligado e a `empresa.versao` do último `atualizar`. */
  private ligado = false;
  private versao = '';
  /** A última leitura boa (null: nenhuma desde que o chat ligou). */
  private ultima: LidaDaLista | null = null;
  /** A última conferência falhou (a rede, um 5xx, a resposta fora da regra): o próximo `conectou` confere de novo. */
  private falhou = false;
  /** Quando a última conferência começou (null: nenhuma desde que o chat ligou). */
  private comecouEm: number | null = null;
  private conferindo = false;
  private deNovo = false;
  /** Sobe a cada desligar do chat: a resposta de antes dele não vale. */
  private vez = 0;

  constructor(o: { chat: ChatCliente; bridge: Bridge; base: string; agora?: () => number }) {
    this.chat = o.chat;
    this.bridge = o.bridge;
    this.base = o.base;
    this.agora = o.agora ?? (() => Date.now());
    o.bridge.subscribe((msg) => {
      if (msg.type === 'janela' && msg.frente) this.naFrente();
    });
    o.chat.assinarSessao({
      evento: (e) => {
        if (e.tipo === 'listaDeContatos' && this.ligado && e.versao !== this.ultima?.versao) void this.conferir();
      },
      conectou: () => {
        if (this.ligado && this.falhou) void this.conferir();
      },
      parou: () => {},
    });
  }

  /** (Só o iPhone) O chat do estado: o `ligado` e a `empresa.versao`. */
  atualizar(p: { ligado: boolean; versao: string }): void {
    this.versao = p.versao;
    if (p.ligado === this.ligado) return;
    this.ligado = p.ligado;
    if (p.ligado) {
      void this.conferir();
      return;
    }
    this.vez += 1;
    this.ultima = null;
    this.falhou = false;
    this.comecouEm = null;
    this.conferindo = false;
    this.deNovo = false;
    this.publicar();
  }

  /** A última leitura boa desta abertura do app (null: nenhuma desde que o chat ligou). */
  lida(): LidaDaLista | null {
    return this.ultima;
  }

  assinar(f: () => void): () => void {
    this.ouvintes.add(f);
    return () => {
      this.ouvintes.delete(f);
    };
  }

  private naFrente(): void {
    if (!this.ligado) return;
    if (this.comecouEm === null || this.agora() - this.comecouEm >= ESPERA_DA_FRENTE_MS) void this.conferir();
  }

  private async conferir(): Promise<void> {
    if (!this.ligado) return;
    if (this.conferindo) {
      this.deNovo = true;
      return;
    }
    const vez = this.vez;
    this.conferindo = true;
    this.comecouEm = this.agora();
    try {
      await this.uma(vez);
    } finally {
      if (vez === this.vez) {
        this.conferindo = false;
        if (this.deNovo) {
          this.deNovo = false;
          void this.conferir();
        }
      }
    }
  }

  /** Uma conferência: a chave, o GET e o que a resposta pede. */
  private async uma(vez: number): Promise<void> {
    const chave = await this.chat.chaveDaLigacao();
    if (vez !== this.vez || chave === '') return;
    try {
      const lista = await criarApi(this.base, chave).listaDaEmpresa();
      if (vez !== this.vez) return;
      this.falhou = false;
      if (lista.versao !== this.versao) {
        this.bridge.send({ cmd: 'companyList', chave, versao: lista.versao, lidaEm: lista.lidaEm, contatos: lista.contatos });
      }
      this.ultima = { versao: lista.versao, lidaEm: lista.lidaEm };
      this.publicar();
    } catch (e) {
      if (vez !== this.vez) return;
      const status = e instanceof ErroChat ? e.status : 0;
      this.falhou = !ehChave(e) && status !== 404 && status !== 429;
      if (ehChave(e)) this.chat.chaveRecusada(chave);
    }
  }

  private publicar(): void {
    for (const f of [...this.ouvintes]) f();
  }
}

/** A última leitura boa da lista (o `lida` do cliente), a cada mudança. */
export function useLidaDaLista(c: ListaDaEmpresaCliente): LidaDaLista | null {
  const [lida, setLida] = useState(() => c.lida());
  useLayoutEffect(() => {
    const parar = c.assinar(() => setLida(c.lida()));
    // O que mudou entre o primeiro desenho e a assinatura.
    setLida(c.lida());
    return parar;
  }, [c]);
  return lida;
}
