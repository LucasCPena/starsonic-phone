// O servidor do chat de teste (subido pelo global-setup.ts) visto pelas specs: a página de administração, para criar
// empresas e tirar pessoas, e a ApiDeTeste, que fala a API do protocolo (docs/chat-protocolo.md) como um computador.

export const CHAT_PORTA = 4180;

export function baseDoChat(): string {
  return `http://127.0.0.1:${CHAT_PORTA}`;
}

export interface Pessoa {
  id: number;
  ramal: string;
  nome: string;
  saiu: boolean;
}

// --- A página de administração -------------------------------------------------------------------------------------

// Os cookies da sessão da administração, na memória: uma sessão por processo (uma entrada errada conta para a trava
// do endereço, então só se entra uma vez).
const cookies = new Map<string, string>();
let sessao: Promise<void> | null = null;

function guardarCookies(r: Response): void {
  for (const c of r.headers.getSetCookie()) {
    const [par, ...atributos] = c.split(';').map((p) => p.trim());
    const i = par.indexOf('=');
    const nome = par.slice(0, i);
    const valor = par.slice(i + 1);
    const apagar = valor === '' || atributos.some((a) => /^max-age=(0|-\d+)$/i.test(a));
    if (apagar) cookies.delete(nome);
    else cookies.set(nome, valor);
  }
}

/** Um pedido à página de administração, com os cookies; os redirecionamentos ficam para quem chama. */
async function admin(metodo: string, caminho: string, form?: Record<string, string>): Promise<Response> {
  const r = await fetch(baseDoChat() + caminho, {
    method: metodo,
    redirect: 'manual',
    headers: {
      cookie: [...cookies].map(([n, v]) => `${n}=${v}`).join('; '),
      ...(form ? { 'content-type': 'application/x-www-form-urlencoded' } : {}),
    },
    body: form ? new URLSearchParams(form).toString() : undefined,
  });
  guardarCookies(r);
  return r;
}

/** O token do formulário da página (o campo escondido csrf). */
async function csrfDe(r: Response): Promise<string> {
  const html = await r.text();
  const m = /name="csrf" value="([^"]+)"/.exec(html);
  if (!m) throw new Error(`a página de administração veio sem o csrf (status ${r.status})`);
  return m[1];
}

function entrarNaAdministracao(): Promise<void> {
  sessao ??= (async () => {
    const senha = process.env.CHAT_ADMIN_SENHA;
    if (!senha) throw new Error('falta o CHAT_ADMIN_SENHA (o global-setup do chat não rodou)');
    const csrf = await csrfDe(await admin('GET', '/admin/entrar'));
    const r = await admin('POST', '/admin/entrar', { csrf, usuario: 'teste', senha });
    if (r.status !== 303) throw new Error(`a entrada na administração respondeu ${r.status}`);
  })();
  // Uma entrada que falhou não fica guardada: a próxima chamada tenta de novo.
  sessao.catch(() => {
    sessao = null;
  });
  return sessao;
}

export async function novaEmpresa(nome: string): Promise<{ id: number; codigo: string }> {
  await entrarNaAdministracao();
  const csrf = await csrfDe(await admin('GET', '/admin/empresas/nova'));
  const r = await admin('POST', '/admin/empresas', { csrf, nome });
  const local = r.headers.get('location') ?? '';
  const m = /^\/admin\/empresas\/(\d+)$/.exec(local);
  if (r.status !== 303 || !m) throw new Error(`criar a empresa respondeu ${r.status} (Location ${local})`);
  const pagina = await (await admin('GET', local)).text();
  const codigo = /STAR-[A-Z0-9]{4}-[A-Z0-9]{4}/.exec(pagina)?.[0];
  if (!codigo) throw new Error('a página da empresa não mostra o código');
  return { id: Number(m[1]), codigo };
}

export async function tirarPessoa(empresaId: number, pessoaId: number): Promise<void> {
  await entrarNaAdministracao();
  const csrf = await csrfDe(await admin('GET', `/admin/empresas/${empresaId}`));
  const r = await admin('POST', `/admin/empresas/${empresaId}/pessoas/${pessoaId}/tirar`, { csrf });
  if (r.status !== 303) throw new Error(`tirar a pessoa respondeu ${r.status}`);
}

/** O texto de um trecho do HTML da administração, com os sinais que o servidor escapa de volta. */
function textoDoHtml(trecho: string): string {
  return trecho
    .replace(/&#39;/g, "'")
    .replace(/&#34;/g, '"')
    .replace(/&#43;/g, '+')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&');
}

/** O estado de uma pessoa na página de administração do chat de teste: o nome do estado e a segunda linha. */
export async function estadoNaAdministracao(empresaId: number, nome: string): Promise<{ estado: string; detalhe: string }> {
  await entrarNaAdministracao();
  const r = await admin('GET', `/admin/empresas/${empresaId}`);
  if (r.status !== 200) throw new Error(`a página da empresa ${empresaId} respondeu ${r.status}`);
  // Cada linha da tabela das pessoas: o nome (a célula `forte`) e, na célula do estado, as duas linhas dele.
  for (const linha of (await r.text()).split('<tr>').slice(1)) {
    const quem = /<td class="forte">([^<]*)<\/td>/.exec(linha);
    if (!quem || textoDoHtml(quem[1]) !== nome) continue;
    const estado = /<span class="estado-nome">([^<]*)<\/span>/.exec(linha);
    const detalhe = /<span class="estado-detalhe">([^<]*)<\/span>/.exec(linha);
    if (!estado || !detalhe) break;
    return { estado: textoDoHtml(estado[1]), detalhe: textoDoHtml(detalhe[1]) };
  }
  throw new Error(`a página da empresa ${empresaId} não mostra o estado de ${nome}`);
}

// --- A API do chat -------------------------------------------------------------------------------------------------

/** Liga um computador à empresa pelo código. Só com códigos certos: os errados contam para o limite de 10 por hora. */
export async function ligarComputador(
  codigo: string,
  computador: string,
  tipo?: 'computador' | 'celular',
): Promise<{ chave: string; empresa: string }> {
  const r = await fetch(`${baseDoChat()}/api/v1/computadores`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ codigo, computador, ...(tipo ? { tipo } : {}) }),
  });
  if (r.status !== 201) throw new Error(`ligar o computador respondeu ${r.status}`);
  const j = await r.json();
  return { chave: j.chave, empresa: j.empresa.nome };
}

export class ApiDeTeste {
  constructor(private readonly chave: string) {}

  async pedir(metodo: string, caminho: string, corpo?: unknown): Promise<{ status: number; json: any }> {
    const r = await fetch(baseDoChat() + caminho, {
      method: metodo,
      headers: {
        authorization: `Bearer ${this.chave}`,
        ...(corpo !== undefined ? { 'content-type': 'application/json' } : {}),
      },
      body: corpo !== undefined ? JSON.stringify(corpo) : undefined,
    });
    const texto = await r.text();
    return { status: r.status, json: texto ? JSON.parse(texto) : null };
  }

  private async certo(metodo: string, caminho: string, corpo: unknown, esperados: number[]): Promise<any> {
    const r = await this.pedir(metodo, caminho, corpo);
    if (!esperados.includes(r.status)) {
      throw new Error(`${metodo} ${caminho} respondeu ${r.status}: ${JSON.stringify(r.json)}`);
    }
    return r.json;
  }

  async entrar(ramal: string, nome: string): Promise<Pessoa> {
    return (await this.certo('POST', '/api/v1/pessoas/eu', { ramal, nome }, [200])).pessoa;
  }

  async criarDupla(com: number): Promise<number> {
    return (await this.certo('POST', '/api/v1/conversas', { tipo: 'dupla', com }, [200, 201])).conversa.id;
  }

  async criarGrupo(nome: string, pessoas: number[]): Promise<number> {
    return (await this.certo('POST', '/api/v1/conversas', { tipo: 'grupo', nome, pessoas }, [201])).conversa.id;
  }

  async enviarTexto(conversa: number, texto: string, idLocal: string = crypto.randomUUID()): Promise<number> {
    return (await this.certo('POST', `/api/v1/conversas/${conversa}/mensagens`, { idLocal, texto }, [200, 201]))
      .mensagem.id;
  }

  /** O POST /arquivos: o id do arquivo. */
  private async subirArquivo(bytes: Buffer, nome: string, tipo: string): Promise<string> {
    const up = await fetch(`${baseDoChat()}/api/v1/arquivos`, {
      method: 'POST',
      headers: {
        authorization: `Bearer ${this.chave}`,
        'content-type': tipo,
        'x-arquivo-nome': encodeURIComponent(nome),
      },
      body: new Uint8Array(bytes),
    });
    if (up.status !== 201) throw new Error(`enviar o arquivo respondeu ${up.status}`);
    return (await up.json()).arquivo.id;
  }

  /** O POST da mensagem com o arquivo: o id da mensagem. */
  private async mensagemComArquivo(conversa: number, arquivo: string): Promise<number> {
    const idLocal = crypto.randomUUID();
    return (await this.certo('POST', `/api/v1/conversas/${conversa}/mensagens`, { idLocal, arquivo }, [201])).mensagem
      .id;
  }

  /** O POST /arquivos e o POST da mensagem com o arquivo. */
  async enviarArquivo(conversa: number, bytes: Buffer, nome: string, tipo: string): Promise<number> {
    return this.mensagemComArquivo(conversa, await this.subirArquivo(bytes, nome, tipo));
  }

  /**
   * (Task 8) Uma foto com a miniatura, como um app a manda: o POST /arquivos da foto, o PUT da miniatura (um JPEG) e o
   * POST da mensagem com o arquivo.
   */
  async enviarFoto(
    conversa: number,
    foto: Buffer,
    nome: string,
    miniatura: Buffer,
    tipo = 'image/png',
  ): Promise<{ arquivo: string; mensagem: number }> {
    const arquivo = await this.subirArquivo(foto, nome, tipo);
    const mini = await fetch(`${baseDoChat()}/api/v1/arquivos/${arquivo}/miniatura`, {
      method: 'PUT',
      headers: { authorization: `Bearer ${this.chave}`, 'content-type': 'image/jpeg' },
      body: new Uint8Array(miniatura),
    });
    if (mini.status !== 204) throw new Error(`enviar a miniatura respondeu ${mini.status}`);
    return { arquivo, mensagem: await this.mensagemComArquivo(conversa, arquivo) };
  }

  /** (Task 7) Um GET binário (a miniatura, o arquivo): os bytes da resposta 200. */
  async baixar(caminho: string): Promise<Buffer> {
    const r = await fetch(baseDoChat() + caminho, { headers: { authorization: `Bearer ${this.chave}` } });
    if (r.status !== 200) throw new Error(`GET ${caminho} respondeu ${r.status}`);
    return Buffer.from(await r.arrayBuffer());
  }

  /** Todas as mensagens visíveis da conversa, da mais antiga para a mais nova (em ordem de id). */
  async mensagens(conversa: number): Promise<any[]> {
    let todas: any[] = [];
    let antes: number | null = null;
    for (;;) {
      const q = `limite=50${antes === null ? '' : `&antes=${antes}`}`;
      const j = await this.certo('GET', `/api/v1/conversas/${conversa}/mensagens?${q}`, undefined, [200]);
      const lote: any[] = j.mensagens;
      todas = [...lote, ...todas];
      if (!j.temMais || lote.length === 0) break;
      antes = lote[0].id;
    }
    return todas.sort((x, y) => x.id - y.id);
  }

  async marcarLida(conversa: number, ate: number): Promise<void> {
    await this.certo('POST', `/api/v1/conversas/${conversa}/lida`, { ate }, [204]);
  }

  /** (Task 5) As conversas da pessoa, como o servidor as manda. */
  async conversas(): Promise<any[]> {
    return (await this.certo('GET', '/api/v1/conversas', undefined, [200])).conversas;
  }

  /** (Task 5) Os membros do grupo: quem cuida primeiro, e o resto em ordem de nome. */
  async membros(conversa: number): Promise<any[]> {
    return (await this.certo('GET', `/api/v1/conversas/${conversa}/membros`, undefined, [200])).membros;
  }

  /** (Task 5) Põe as pessoas no grupo (só quem cuida). */
  async porNoGrupo(conversa: number, pessoas: number[]): Promise<void> {
    await this.certo('POST', `/api/v1/conversas/${conversa}/membros`, { pessoas }, [204]);
  }

  /** (Task 5) Tira a pessoa do grupo (só quem cuida); com o próprio id, sai dele. */
  async tirarDoGrupo(conversa: number, pessoa: number): Promise<void> {
    await this.certo('DELETE', `/api/v1/conversas/${conversa}/membros/${pessoa}`, undefined, [204]);
  }

  async desligar(): Promise<void> {
    await this.certo('DELETE', '/api/v1/computadores/eu', undefined, [204]);
  }

  /** (Mapa) O celular manda a posição (PUT /localizacao/posicao). Devolve o status e o `erro` (o 409 `pausada`...). */
  async enviarPosicao(
    lat: number,
    lon: number,
    precisao = 10,
    idadeMs = 0,
  ): Promise<{ status: number; erro: string | null }> {
    const r = await this.pedir('PUT', '/api/v1/localizacao/posicao', { lat, lon, precisao, idadeMs });
    return { status: r.status, erro: r.json?.erro ?? null };
  }

  /** (Mapa) O celular diz que está sem localização. */
  async semLocalizacao(): Promise<{ status: number; erro: string | null }> {
    const r = await this.pedir('PUT', '/api/v1/localizacao/posicao', { semLocalizacao: true });
    return { status: r.status, erro: r.json?.erro ?? null };
  }

  /**
   * Abre o canal dos eventos deste computador (o bilhete e o WebSocket) e espera abrir. O chat tem um canal por
   * computador: o que já estava aberto com a mesma chave (o de uma página, por exemplo) é fechado por ele, com 4000.
   */
  async abrirCanal(): Promise<WebSocket> {
    const { bilhete } = await this.certo('POST', '/api/v1/eventos/bilhete', undefined, [200]);
    // O WebSocket do Node não manda o cabeçalho Origin, e sem ele o chat aceita o bilhete sozinho.
    const canal = new WebSocket(`${baseDoChat().replace(/^http/, 'ws')}/api/v1/eventos?bilhete=${encodeURIComponent(bilhete)}`);
    await new Promise<void>((abriu, falhou) => {
      canal.onopen = () => abriu();
      canal.onerror = () => falhou(new Error('o canal dos eventos não abriu'));
    });
    return canal;
  }
}

/** Uma empresa nova com um computador ligado e uma pessoa entrada em cada um. */
export async function empresaComPessoas(
  nome: string,
  pessoas: Array<{ ramal: string; nome: string }>,
): Promise<{ empresaId: number; codigo: string; pessoas: Array<{ chave: string; pessoa: Pessoa; api: ApiDeTeste }> }> {
  const { id, codigo } = await novaEmpresa(nome);
  const ligadas = [];
  for (const p of pessoas) {
    const { chave } = await ligarComputador(codigo, `PC-${p.ramal}`);
    const api = new ApiDeTeste(chave);
    ligadas.push({ chave, pessoa: await api.entrar(p.ramal, p.nome), api });
  }
  return { empresaId: id, codigo, pessoas: ligadas };
}

/** Libera, ou bloqueia, as reuniões da empresa na administração (o POST /admin/reunioes/empresas/{id}). */
export async function liberarReunioes(empresaId: number, liberar = true): Promise<void> {
  await entrarNaAdministracao();
  const csrf = await csrfDe(await admin('GET', '/admin/reunioes'));
  const r = await admin('POST', `/admin/reunioes/empresas/${empresaId}`, { csrf, liberar: liberar ? '1' : '0' });
  if (r.status !== 303) throw new Error(`liberar as reuniões respondeu ${r.status}`);
}

/** O empresaComPessoas, com as reuniões liberadas. */
export async function empresaComReunioes(
  nome: string,
  pessoas: Array<{ ramal: string; nome: string }>,
): ReturnType<typeof empresaComPessoas> {
  const r = await empresaComPessoas(nome, pessoas);
  await liberarReunioes(r.empresaId);
  return r;
}

// --- (Mapa) A localização na administração e o celular --------------------------------------------------------------

/** Um POST de formulário da página da empresa (com o csrf da própria página): o 303 é o que vale. */
async function postDaEmpresa(
  empresaId: number,
  caminho: string,
  form: Record<string, string>,
  o: string,
): Promise<void> {
  await entrarNaAdministracao();
  const csrf = await csrfDe(await admin('GET', `/admin/empresas/${empresaId}`));
  const r = await admin('POST', `/admin/empresas/${empresaId}${caminho}`, { csrf, ...form });
  if (r.status !== 303) throw new Error(`${o} respondeu ${r.status}`);
}

/** Liga, ou desliga, a localização da empresa (POST /admin/empresas/{id}/localizacao, ligar=1|0). */
export async function ligarLocalizacao(empresaId: number, ligar = true): Promise<void> {
  await postDaEmpresa(empresaId, '/localizacao', { ligar: ligar ? '1' : '0' }, 'ligar a localização');
}

/** O expediente como o servidor o guarda: o índice de `dias` é o dia da semana (0 é o domingo); null: sem ele. */
export interface ExpedienteDeTeste {
  fuso: string;
  dias: ({ inicio: string; fim: string } | null)[];
}

/** Guarda o expediente da empresa (POST /admin/empresas/{id}/expediente: dia_<d>=on, inicio_<d>, fim_<d> e fuso). */
export async function guardarExpediente(empresaId: number, e: ExpedienteDeTeste): Promise<void> {
  const form: Record<string, string> = { fuso: e.fuso };
  e.dias.forEach((d, i) => {
    form[`inicio_${i}`] = d?.inicio ?? '08:00';
    form[`fim_${i}`] = d?.fim ?? '18:00';
    if (d) form[`dia_${i}`] = 'on';
  });
  await postDaEmpresa(empresaId, '/expediente', form, 'guardar o expediente');
}

/** A hora de agora, no fuso, mais `minutos`, como HH:MM. */
function horaNoFuso(fuso: string, minutos: number): string {
  const p = new Intl.DateTimeFormat('en-GB', { timeZone: fuso, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
    .format(Date.now() + minutos * 60_000);
  return p;
}

/**
 * Um expediente que vale o dia todo, todos os dias, sem depender da hora em que o teste roda: o turno de cada dia
 * começa 12 horas depois de agora e acaba 1 minuto antes (passa da meia-noite), e o único minuto de fora da semana
 * fica 12 horas longe daqui.
 */
export function expedienteSempre(fuso = 'America/Sao_Paulo'): ExpedienteDeTeste {
  const turno = { inicio: horaNoFuso(fuso, 12 * 60), fim: horaNoFuso(fuso, 12 * 60 - 1) };
  return { fuso, dias: Array.from({ length: 7 }, () => ({ ...turno })) };
}

/** Um expediente sem nenhum dia: nunca é expediente (`dentro` falso, `muda` null). */
export function expedienteNunca(fuso = 'America/Sao_Paulo'): ExpedienteDeTeste {
  return { fuso, dias: Array.from({ length: 7 }, () => null) };
}

/** Marca, ou desmarca, a pessoa como quem manda a localização (POST .../pessoas/{pid}/localizacao, manda=1|0). */
export async function marcarManda(empresaId: number, pessoaId: number, manda = true): Promise<void> {
  await postDaEmpresa(empresaId, `/pessoas/${pessoaId}/localizacao`, { manda: manda ? '1' : '0' }, 'a marca da pessoa');
}

/** O id de um computador (ou celular) da empresa pelo nome, como a página da empresa o mostra. */
export async function idDoComputador(empresaId: number, nome: string): Promise<number> {
  await entrarNaAdministracao();
  const r = await admin('GET', `/admin/empresas/${empresaId}`);
  if (r.status !== 200) throw new Error(`a página da empresa ${empresaId} respondeu ${r.status}`);
  // Cada chip é um formulário de tirar o aparelho, com o nome numa célula `<span>` própria.
  const escapado = nome.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const chip = new RegExp(`/computadores/(\\d+)/tirar"[^>]*>(?:(?!</form>)[\\s\\S])*?<span>${escapado}</span>`);
  const m = chip.exec(await r.text());
  if (!m) throw new Error(`a página da empresa ${empresaId} não mostra o aparelho ${nome}`);
  return Number(m[1]);
}

/** Marca, ou desmarca, o computador para mostrar o mapa (POST .../computadores/{cid}/mapa, mostra=1|0). */
export async function marcarMapa(empresaId: number, computadorId: number, mostra = true): Promise<void> {
  const form = { mostra: mostra ? '1' : '0' };
  await postDaEmpresa(empresaId, `/computadores/${computadorId}/mapa`, form, 'a marca do mapa');
}

/** Liga um celular à empresa pelo código (o POST /computadores com `"tipo": "celular"`). */
export async function ligarCelular(codigo: string, nome: string): Promise<{ chave: string; empresa: string }> {
  return ligarComputador(codigo, nome, 'celular');
}
