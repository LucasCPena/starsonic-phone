// O cliente do mapa (Task 1 do plano da aba Mapa): a aba, a lista dos motoristas, os eventos, o pausar e as imagens,
// no Node, com o ChatCliente de verdade contra o chat de teste do global-setup (tests/mapa/ajuda.ts). Os celulares são
// da ApiDeTeste; a marca do PC e a do motorista, da página de administração de teste.
import { expect, test } from '@playwright/test';
import { marcarManda, marcarMapa, ligarLocalizacao } from '../chat/servidor';
import { abrirPc, cenario, esperarAVista, falharAsImagens, imagensNormais, OPERADORA, type PcDeTeste } from './ajuda';

const EMPRESA = 'ACME Comércio Ltda';
const BRUNO = { ramal: '3001', nome: 'Bruno Lima' };
const DIEGO = { ramal: '3002', nome: 'Diego Rocha' };

const abertos: PcDeTeste[] = [];
async function abrir(c: { chave: string; empresa: string }, perguntaMs?: number): Promise<PcDeTeste> {
  const pc = await abrirPc({ chave: c.chave, empresa: c.empresa, perguntaMs, ...OPERADORA });
  abertos.push(pc);
  return pc;
}

test.afterEach(() => {
  imagensNormais();
  for (const pc of abertos.splice(0)) pc.fechar();
});

test('a aba só no PC marcado', async () => {
  // O PC sem a marca: a empresa está ligada, mas a aba fica escondida.
  const sem = await cenario(`${EMPRESA} sem marca`, [BRUNO], { mapa: false });
  const pcSem = await abrir({ chave: sem.operador.chave, empresa: sem.empresa });
  await expect.poll(() => pcSem.leiturasDaAba()).toBeGreaterThan(0);
  expect(pcSem.mapa.vista()).toMatchObject({ aba: false, motoristas: [] });

  // Marcado e com a empresa ligada: a aba, com o crédito que o servidor manda.
  const com = await cenario(`${EMPRESA} com marca`, [BRUNO]);
  const credito = (await com.operador.api.pedir('GET', '/api/v1/localizacao')).json.creditoMapa;
  expect(credito).toBeTruthy();
  const pc = await abrir({ chave: com.operador.chave, empresa: com.empresa });
  const v = await esperarAVista(pc, (x) => x.aba);
  expect(v.credito).toBe(credito);

  // Marcado, mas com a localização da empresa desligada: sem aba.
  const desligada = await cenario(`${EMPRESA} desligada`, [], { ligada: false });
  const pcDesligada = await abrir({ chave: desligada.operador.chave, empresa: desligada.empresa });
  await expect.poll(() => pcDesligada.leiturasDaAba()).toBeGreaterThan(0);
  expect(pcDesligada.mapa.vista().aba).toBe(false);
});

test('a lista vem na conexão', async () => {
  const c = await cenario(`${EMPRESA} lista`, [BRUNO, DIEGO]);
  expect((await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63, 12, 3000)).status).toBe(204);
  expect((await c.motoristas[1].celular.semLocalizacao()).status).toBe(204);
  const doServidor = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json;
  expect(doServidor.motoristas).toHaveLength(2);

  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  const v = await esperarAVista(pc, (x) => x.motoristas.length === 2);
  expect(v.motoristas.map((m) => m.pessoa.id)).toEqual(doServidor.motoristas.map((m: any) => m.pessoa.id));
  const bruno = v.motoristas.find((m) => m.pessoa.nome === BRUNO.nome)!;
  expect(bruno.posicao).toMatchObject({ lat: -23.55, lon: -46.63, precisao: 12 });
  expect(typeof bruno.posicao!.em).toBe('number');
  const diego = v.motoristas.find((m) => m.pessoa.nome === DIEGO.nome);
  expect(diego).toMatchObject({ posicao: null, semLocalizacao: true });
  expect(v.dentro).toBe(true);
  expect(v.muda).toBe(doServidor.muda);
  expect(v.expediente).toEqual(doServidor.expediente);
  expect(v.expediente!.fuso).toBe('America/Sao_Paulo');
  expect(v.expediente!.dias).toHaveLength(7);
  expect(v.pendentes.size).toBe(0);
});

test('o evento motorista troca um só', async () => {
  const c = await cenario(`${EMPRESA} evento`, [BRUNO, DIEGO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  await c.motoristas[1].celular.enviarPosicao(-22.9, -43.17);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  const antes = await esperarAVista(pc, (x) => x.motoristas.length === 2 && x.motoristas.every((m) => m.posicao));
  const diegoAntes = antes.motoristas.find((m) => m.pessoa.nome === DIEGO.nome)!;
  const ordem = antes.motoristas.map((m) => m.pessoa.id);

  expect((await c.motoristas[0].celular.enviarPosicao(-23.56, -46.64, 8)).status).toBe(204);
  const depois = await esperarAVista(pc, (x) => x.motoristas.some((m) => m.posicao?.lat === -23.56));
  expect(depois.motoristas.map((m) => m.pessoa.id)).toEqual(ordem);
  const bruno = depois.motoristas.find((m) => m.pessoa.nome === BRUNO.nome)!;
  expect(bruno.posicao).toMatchObject({ lon: -46.64, precisao: 8 });
  // O outro motorista é o mesmo objeto de antes: o evento não o refez.
  expect(depois.motoristas.find((m) => m.pessoa.nome === DIEGO.nome)).toBe(diegoAntes);
});

test('o motoristaSaiu tira da lista', async () => {
  const c = await cenario(`${EMPRESA} saiu`, [BRUNO, DIEGO]);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.motoristas.length === 2);

  // Tirar a marca da pessoa na administração: o servidor manda o motoristaSaiu.
  await marcarManda(c.empresaId, c.motoristas[0].pessoa.id, false);
  const v = await esperarAVista(pc, (x) => x.motoristas.length === 1);
  expect(v.motoristas.map((m) => m.pessoa.nome)).toEqual([DIEGO.nome]);
  expect(v.aba).toBe(true);
});

test('o evento localizacao relê', async () => {
  const c = await cenario(`${EMPRESA} marca tirada`, [BRUNO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.aba && x.motoristas.length === 1);

  // Tirar a marca do PC: o evento localizacao e o 403 semMapa escondem a aba e esquecem a lista.
  await marcarMapa(c.empresaId, c.operador.computadorId, false);
  const v = await esperarAVista(pc, (x) => !x.aba);
  expect(v).toMatchObject({ motoristas: [], dentro: false, muda: null, expediente: null });
  expect(v.pendentes.size).toBe(0);

  // Marcar de novo e desligar a localização da empresa: a leitura de volta traz a lista, e desligar a esconde.
  await marcarMapa(c.empresaId, c.operador.computadorId, true);
  await esperarAVista(pc, (x) => x.aba && x.motoristas.length === 1);
  await ligarLocalizacao(c.empresaId, false);
  await esperarAVista(pc, (x) => !x.aba && x.motoristas.length === 0);
});

test('pausar e retomar', async () => {
  const c = await cenario(`${EMPRESA} pausa`, [BRUNO, DIEGO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.motoristas.some((m) => m.posicao !== null));
  const bruno = c.motoristas[0].pessoa.id;

  const feito = pc.mapa.pausar(bruno);
  expect(pc.mapa.vista().pendentes.has(bruno)).toBe(true);
  expect(await feito).toBe(true);
  // O evento traz a pausa com o nome da pessoa da vez neste PC, e a posição sai.
  const pausado = await esperarAVista(pc, (x) => x.motoristas.find((m) => m.pessoa.id === bruno)?.pausa != null);
  expect(pausado.motoristas.find((m) => m.pessoa.id === bruno)).toMatchObject({
    pausa: { por: OPERADORA.nome },
    posicao: null,
    semLocalizacao: false,
  });
  expect(pausado.pendentes.size).toBe(0);
  // O celular pausado recebe o 409 pausada.
  expect(await c.motoristas[0].celular.enviarPosicao(-23.56, -46.64)).toEqual({ status: 409, erro: 'pausada' });

  expect(await pc.mapa.retomar(bruno)).toBe(true);
  const retomado = await esperarAVista(pc, (x) => x.motoristas.find((m) => m.pessoa.id === bruno)?.pausa === null);
  expect(retomado.motoristas.find((m) => m.pessoa.id === bruno)!.pausa).toBeNull();
  expect(retomado.pendentes.size).toBe(0);

  // Um id que o servidor não conhece: false, sem exceção e sem nada a caminho.
  expect(await pc.mapa.pausar(987654321)).toBe(false);
  expect(pc.mapa.vista().pendentes.size).toBe(0);
});

test('a imagem vem com a chave', async () => {
  const c = await cenario(`${EMPRESA} imagem`, []);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.aba);

  const blob = await pc.mapa.imagem(3, 2, 5, new AbortController().signal);
  expect(blob).not.toBeNull();
  expect(blob!.type).toBe('image/png');
  const bytes = new Uint8Array(await blob!.arrayBuffer());
  expect([...bytes.slice(0, 4)]).toEqual([0x89, 0x50, 0x4e, 0x47]);
  const pedido = pc.pedidos.find((p) => p.caminho === '/api/v1/mapa/3/2/5.png');
  expect(pedido).toMatchObject({ metodo: 'GET', status: 200, autorizacao: `Bearer ${c.operador.chave}` });
});

test('a imagem que falha', async () => {
  const c = await cenario(`${EMPRESA} imagem falha`, []);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.aba);

  const escrito: string[] = [];
  const originais = (['log', 'info', 'warn', 'error', 'debug'] as const).map((n) => [n, console[n]] as const);
  for (const [n] of originais) console[n] = (...a: unknown[]) => void escrito.push(a.map(String).join(' '));
  try {
    // O 503 `mapa` (o servidor das imagens fora): null, sem exceção. O servidor de teste nunca falha: a falha é daqui.
    falharAsImagens();
    expect(await pc.mapa.imagem(3, 2, 5, new AbortController().signal)).toBeNull();
    expect(pc.pedidos.find((p) => p.caminho === '/api/v1/mapa/3/2/5.png')).toMatchObject({ status: 503 });
    imagensNormais();
    // O pedido cancelado, e coordenadas que não são inteiros: null também.
    const cancelado = new AbortController();
    cancelado.abort();
    expect(await pc.mapa.imagem(3, 2, 5, cancelado.signal)).toBeNull();
    expect(await pc.mapa.imagem(3.5, 2, 5, new AbortController().signal)).toBeNull();
    // E a falha de uma imagem não derruba a aba nem a lista.
    expect(pc.mapa.vista().aba).toBe(true);
  } finally {
    for (const [n, f] of originais) console[n] = f;
  }
  expect(escrito.filter((t) => /3[/ ,]+2[/ ,]+5/.test(t))).toEqual([]);
});

test('o parar esquece tudo', async () => {
  const c = await cenario(`${EMPRESA} parou`, [BRUNO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.aba && x.motoristas.length === 1);

  // O chat desligado neste PC (a sessão para): nada fica, nem a aba.
  pc.chat.atualizar({ chat: { ligado: false, empresa: '', computador: '', contaConectada: false }, conta: null });
  const v = await esperarAVista(pc, (x) => !x.aba);
  expect(v).toMatchObject({ motoristas: [], dentro: false, muda: null, expediente: null, credito: '' });
  expect(v.pendentes.size).toBe(0);
});

test('a pergunta se repete com a aba à vista', async () => {
  const c = await cenario(`${EMPRESA} pergunta`, [BRUNO]);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa }, 300);
  await esperarAVista(pc, (x) => x.aba && x.motoristas.length === 1);
  // Sem nenhum evento, a leitura da localização sai de novo a cada intervalo, com a aba à vista.
  const antes = pc.leiturasDaAba();
  await expect.poll(() => pc.leiturasDaAba(), { timeout: 10_000 }).toBeGreaterThanOrEqual(antes + 3);
  expect(pc.mapa.vista()).toMatchObject({ aba: true });
  expect(pc.mapa.vista().motoristas).toHaveLength(1);
});

test('a conexão nova mostra o estado do servidor', async () => {
  const c = await cenario(`${EMPRESA} reconexao`, [BRUNO, DIEGO]);
  await c.motoristas[0].celular.enviarPosicao(-23.55, -46.63);
  await c.motoristas[1].celular.enviarPosicao(-22.9, -43.17);
  const pc = await abrir({ chave: c.operador.chave, empresa: c.empresa });
  await esperarAVista(pc, (x) => x.motoristas.length === 2 && x.motoristas.every((m) => m.posicao));

  // Um canal novo com a mesma chave derruba o do PC (4000). Com o canal do PC caído, o servidor muda sem que o PC
  // saiba: a posição do Bruno anda e o Diego deixa de mandar a localização.
  const canal = await c.operador.api.abrirCanal();
  try {
    expect((await c.motoristas[0].celular.enviarPosicao(-23.7, -46.7, 5)).status).toBe(204);
    await marcarManda(c.empresaId, c.motoristas[1].pessoa.id, false);
    // A volta dos eventos relê a lista: a vista fica igual à do servidor, sem o pino velho.
    const doServidor = (await c.operador.api.pedir('GET', '/api/v1/localizacao/motoristas')).json.motoristas;
    expect(doServidor).toHaveLength(1);
    const v = await esperarAVista(pc, (x) => x.motoristas.length === 1 && x.motoristas[0].posicao?.lat === -23.7);
    expect(v.motoristas).toEqual(doServidor);
    expect(v.aba).toBe(true);
  } finally {
    canal.close();
  }
});
