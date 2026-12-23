// (iPhone 1.0) A foto sai do iPhone sem o lugar onde foi tirada (spec das telas novas do iPhone, 6.2; a porta do
// chat/Fotos.kt do Android, regra por regra): os dados de GPS saem dos bytes da foto, sem decodificar a imagem (nada da
// imagem muda), e nada fica depois do fim dela. São os bytes, e não o tipo que o arquivo declara, que dizem o que é uma
// foto. O cliente do chat no modo iPhone passa cada arquivo por aqui antes do upload (o `preparar` dos envios).

/**
 * O tipo da foto que os primeiros bytes de um arquivo mostram: "image/jpeg", "image/png", "image/webp" ou "image/gif";
 * null para o resto. É ele, e não o tipo que o arquivo declarou ("image/jpg", "application/octet-stream"…), que decide
 * com que tipo uma foto sobe; o que não é foto sobe com o tipo declarado.
 */
export function tipoDaFoto(bytes: Uint8Array): 'image/jpeg' | 'image/png' | 'image/webp' | 'image/gif' | null {
  if (comeca(bytes, ASSINATURA_JPEG)) return 'image/jpeg';
  if (comeca(bytes, ASSINATURA_PNG)) return 'image/png';
  if (comeca(bytes, RIFF) && comeca(bytes, WEBP, 8)) return 'image/webp';
  if (comeca(bytes, GIF87A) || comeca(bytes, GIF89A)) return 'image/gif';
  return null;
}

/**
 * A foto `bytes` sem os dados do lugar onde foi tirada, e sem nada depois do fim da imagem. O formato vem dos bytes
 * (tipoDaFoto):
 * - o JPEG: os segmentos até o SOS. No APP1 do Exif, o IFD de GPS fica vazio: os valores de cada entrada (os que passam
 *   de 4 bytes, no offset deles) e as entradas são zerados, e a contagem vai a 0; o resto do Exif (a orientação) fica. Um
 *   Exif que não se lê inteiro (um offset para fora, um tipo que não existe no IFD de GPS) sai todo. O APP1 do XMP sai, o
 *   APP13 do Photoshop (o IPTC, com a cidade e o país, e os blocos de Exif e de XMP dele) também, e o índice MPF (das
 *   imagens que vêm depois do fim) também. Do SOS até o EOI da imagem, os bytes ficam iguais; o fim é achado pelos
 *   segmentos (nos dados da varredura, o 0xFF 0x00 e os RSTn são dados, e um segmento entre as varreduras é pulado pelo
 *   tamanho dele), e o que vem depois do EOI sai: o vídeo de uma foto com movimento, o mapa de ganho do Ultra HDR,
 *   qualquer resto. Os metadados entre as varreduras passam pela mesma regra. Antes da imagem, o lixo e os 0xFF antes de
 *   um marcador são pulados, como o decodificador os pula.
 * - o PNG: chunk por chunk. Saem o `eXIf` e os textos do XMP (`XML:com.adobe.xmp`) e os do Exif que o ImageMagick guarda
 *   ("Raw profile type …"). O que vem depois do IEND sai.
 * - o WebP: chunk por chunk do RIFF. Saem o `EXIF` e o `XMP `, as marcas deles no VP8X são zeradas, o que passa do tamanho
 *   do RIFF sai, e o tamanho é refeito.
 * Um segmento ou chunk que passa do fim sai, com o que vem depois dele (o arquivo acabou no meio dele); no JPEG, a imagem
 * cortada no meio, sem o EOI, fica como está. Um GIF e os bytes que não são de uma foto saem como estão. Os `bytes` não
 * mudam: a foto limpa é outra.
 */
export function semGps<T extends ArrayBufferLike>(bytes: Uint8Array<T>): Uint8Array<T> | Uint8Array<ArrayBuffer> {
  switch (tipoDaFoto(bytes)) {
    case 'image/jpeg':
      return jpegSemGps(bytes);
    case 'image/png':
      return pngSemGps(bytes);
    case 'image/webp':
      return webpSemGps(bytes);
    default:
      return bytes;
  }
}

/** Os pedaços da foto limpa, na ordem, e a foto inteira no fim (o ByteArrayOutputStream do Android). */
class Saida {
  private readonly pedacos: Uint8Array[] = [];
  private tamanho = 0;

  escrever(b: Uint8Array, inicio = 0, bytes = b.length - inicio): void {
    if (bytes <= 0) return;
    this.pedacos.push(b.subarray(inicio, inicio + bytes));
    this.tamanho += bytes;
  }

  bytes(): Uint8Array<ArrayBuffer> {
    const tudo = new Uint8Array(this.tamanho);
    let p = 0;
    for (const pedaco of this.pedacos) {
      tudo.set(pedaco, p);
      p += pedaco.length;
    }
    return tudo;
  }
}

// --- O JPEG ---

// O SOI e o começo do primeiro marcador (a assinatura de um JPEG, como a do `file`).
const ASSINATURA_JPEG = Uint8Array.of(0xff, 0xd8, 0xff);
const SOI = 0xd8;
const SOS = 0xda;
const EOI = 0xd9;
const APP1 = 0xe1;
const APP2 = 0xe2;
const APP13 = 0xed;
const ehRst = (m: number) => m >= 0xd0 && m <= 0xd7;
const ehApp = (m: number) => m >= 0xe0 && m <= 0xef;

// O APP1 do Exif começa com "Exif\0\0", e o TIFF vem depois; o do XMP, com o endereço dele (o estendido também); o APP2
// do índice MPF, com "MPF\0".
const EXIF = latin1('Exif\u0000');
const TIFF_NO_APP1 = 4 + 6;
const XMP = latin1('http://ns.adobe.com/xap/1.0/');
const XMP_ESTENDIDO = latin1('http://ns.adobe.com/xmp/extension/');
const MPF = latin1('MPF\u0000');

function jpegSemGps(b: Uint8Array): Uint8Array<ArrayBuffer> {
  const saida = new Saida();
  saida.escrever(b, 0, 2);
  let p = 2;
  // A primeira varredura (o SOS) já começou: o que não é um marcador é dado da imagem, e fica.
  let naImagem = false;
  for (;;) {
    if (naImagem) {
      const proximo = proximoMarcador(b, p);
      saida.escrever(b, p, proximo - p);
      p = proximo;
      // Sem o EOI (a imagem cortada no meio), o resto já ficou.
      if (p >= b.length) break;
    } else {
      // Antes da imagem, o lixo antes de um marcador e os 0xFF de preenchimento ficam de fora.
      while (p < b.length && b[p] !== 0xff) p++;
      while (p + 1 < b.length && b[p + 1] === 0xff) p++;
      if (p + 1 >= b.length) break;
    }
    const marcador = b[p + 1];
    if (marcador === EOI) {
      // O fim da imagem: o que vem depois dele sai.
      saida.escrever(b, p, 2);
      break;
    } else if (marcador === 0x00) {
      p += 2;
    } else if (marcador === 0x01 || marcador === SOI || ehRst(marcador)) {
      saida.escrever(b, p, 2);
      p += 2;
    } else {
      const fim = fimDoSegmento(b, p);
      if (fim === null) {
        // O segmento passa do fim: antes da imagem, não há nada depois dele; na imagem, ela foi cortada no meio, e o resto
        // fica, menos um segmento de metadados.
        if (naImagem && !ehApp(marcador)) saida.escrever(b, p, b.length - p);
        break;
      }
      if (marcador === APP13) {
        // O APP13 do Photoshop (o IPTC, com a cidade e o país, e os blocos de Exif e de XMP) sai inteiro.
      } else if (marcador === APP1 || marcador === APP2) {
        const limpo = segmentoSemLugar(b.slice(p, fim));
        if (limpo) saida.escrever(limpo);
      } else {
        saida.escrever(b, p, fim - p);
      }
      if (marcador === SOS) naImagem = true;
      p = fim;
    }
  }
  return saida.bytes();
}

// Na imagem, a partir de `inicio`: onde começa o próximo marcador (o 0xFF dele), ou o fim. Nos dados da varredura, o
// 0xFF 0x00 e os RSTn são dados, e um 0xFF antes de outro 0xFF é enchimento.
function proximoMarcador(b: Uint8Array, inicio: number): number {
  for (let q = inicio; q + 1 < b.length; q++) {
    if (b[q] === 0xff) {
      const depois = b[q + 1];
      if (depois !== 0x00 && depois !== 0xff && !ehRst(depois)) return q;
    }
  }
  return b.length;
}

// O fim do segmento do marcador em `p`, pelo tamanho dele; null se ele passa do fim.
function fimDoSegmento(b: Uint8Array, p: number): number | null {
  if (p + 4 > b.length) return null;
  const fim = p + 2 + u16(b, p + 2, false);
  return fim < p + 4 || fim > b.length ? null : fim;
}

// Um APP1 ou APP2 inteiro (do marcador ao fim, uma cópia), como ele fica: o Exif sem o GPS; o XMP e o índice MPF (das
// imagens que vêm depois do fim, que saem) fora (null); o resto como está.
function segmentoSemLugar(segmento: Uint8Array): Uint8Array | null {
  const app1 = segmento[1] === APP1;
  if (app1 && comeca(segmento, EXIF, 4)) return exifSemGps(segmento);
  if (app1 && (comeca(segmento, XMP, 4) || comeca(segmento, XMP_ESTENDIDO, 4))) return null;
  if (!app1 && comeca(segmento, MPF, 4)) return null;
  return segmento;
}

/** A tag do GPSInfo no IFD0: o offset do IFD de GPS. */
const GPS_INFO = 0x8825;

/** Os bytes de um valor de cada tipo do TIFF (o índice é o tipo; 0, um tipo que não existe). */
const BYTES_DO_TIPO = [0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4];

// O Exif do `segmento` (um APP1, que muda aqui mesmo) com o IFD de GPS vazio. null: ele não se lê inteiro.
function exifSemGps(segmento: Uint8Array): Uint8Array | null {
  if (segmento.length < TIFF_NO_APP1 + 8) return null;
  const ordem = latin1De(segmento, TIFF_NO_APP1, 2);
  if (ordem !== 'II' && ordem !== 'MM') return null;
  const tiff = new Tiff(segmento, TIFF_NO_APP1, ordem === 'II');
  if (tiff.curto(2) !== 42) return null;
  const ifd0 = tiff.longo(4);
  if (!tiff.cabe(ifd0, 2)) return null;
  const entradas = tiff.curto(ifd0);
  if (!tiff.cabe(ifd0 + 2, entradas * 12)) return null;
  for (let i = 0; i < entradas; i++) {
    const entrada = ifd0 + 2 + i * 12;
    if (tiff.curto(entrada) === GPS_INFO && !tiff.esvaziar(tiff.longo(entrada + 8))) return null;
  }
  return segmento;
}

/**
 * O TIFF de um Exif dentro de `b`, a partir de `inicio` e até o fim: os offsets contam do `inicio`, e os números (o SHORT,
 * `curto`, e o LONG, `longo`) vêm na ordem do cabeçalho (`intel`: II, o byte menor primeiro).
 */
class Tiff {
  private readonly tamanho: number;

  constructor(
    private readonly b: Uint8Array,
    private readonly inicio: number,
    private readonly intel: boolean,
  ) {
    this.tamanho = b.length - inicio;
  }

  /** Os `bytes` a partir do `offset` estão dentro do TIFF. */
  cabe(offset: number, bytes: number): boolean {
    return offset >= 0 && bytes >= 0 && offset + bytes <= this.tamanho;
  }

  curto(offset: number): number {
    return u16(this.b, this.inicio + offset, this.intel);
  }

  longo(offset: number): number {
    return u32(this.b, this.inicio + offset, this.intel);
  }

  /**
   * O IFD de GPS do `ifd` fica vazio: o valor de cada entrada que passa de 4 bytes (no offset dele) e as entradas são
   * zerados, e a contagem vai a 0 (o "próximo IFD", logo depois dela, fica 0). Tudo é conferido antes de zerar. false: ele
   * não se lê inteiro.
   */
  esvaziar(ifd: number): boolean {
    if (!this.cabe(ifd, 2)) return false;
    const entradas = this.curto(ifd);
    if (!this.cabe(ifd + 2, entradas * 12)) return false;
    const valores: Array<[offset: number, bytes: number]> = [];
    for (let i = 0; i < entradas; i++) {
      const entrada = ifd + 2 + i * 12;
      const porValor = BYTES_DO_TIPO[this.curto(entrada + 2)] ?? 0;
      if (porValor === 0) return false;
      const bytes = porValor * this.longo(entrada + 4);
      if (bytes <= 4) continue;
      const offset = this.longo(entrada + 8);
      if (!this.cabe(offset, bytes)) return false;
      valores.push([offset, bytes]);
    }
    for (const [offset, bytes] of valores) this.zerar(offset, bytes);
    this.zerar(ifd, 2 + entradas * 12);
    return true;
  }

  private zerar(offset: number, bytes: number): void {
    this.b.fill(0, this.inicio + offset, this.inicio + offset + bytes);
  }
}

// --- O PNG ---

const ASSINATURA_PNG = Uint8Array.of(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a);
const TEXTOS_DO_PNG = new Set(['tEXt', 'zTXt', 'iTXt']);

function pngSemGps(b: Uint8Array): Uint8Array<ArrayBuffer> {
  const saida = new Saida();
  saida.escrever(b, 0, ASSINATURA_PNG.length);
  let p = ASSINATURA_PNG.length;
  // Cada chunk: o tamanho dos dados, o tipo, os dados e o CRC (os que ficam vão inteiros, com o CRC deles).
  while (p + 12 <= b.length) {
    const fim = p + 12 + u32(b, p, false);
    if (fim > b.length) break;
    const tipo = latin1De(b, p + 4, 4);
    if (!pngComLugar(tipo, b, p + 8, fim - 4)) saida.escrever(b, p, fim - p);
    p = fim;
    if (tipo === 'IEND') break;
  }
  return saida.bytes();
}

// O chunk do PNG que pode ter o lugar: o Exif, e os textos do XMP e do Exif do ImageMagick (os dados de `inicio` a `fim`
// começam com a palavra-chave do texto, até o primeiro 0).
function pngComLugar(tipo: string, b: Uint8Array, inicio: number, fim: number): boolean {
  if (tipo === 'eXIf') return true;
  if (!TEXTOS_DO_PNG.has(tipo)) return false;
  let zero = inicio;
  while (zero < fim && b[zero] !== 0) zero++;
  // A palavra-chave tem no máximo 79 bytes (a do PNG); um texto sem o 0 nesse começo não é nenhuma das duas.
  const palavra = latin1De(b, inicio, Math.min(zero - inicio, 80));
  return palavra === 'XML:com.adobe.xmp' || palavra.startsWith('Raw profile type');
}

// --- O WebP ---

const RIFF = latin1('RIFF');
const WEBP = latin1('WEBP');

// --- O GIF (ele não tem GPS, e sai como está) ---

const GIF87A = latin1('GIF87a');
const GIF89A = latin1('GIF89a');

// As marcas do Exif e do XMP no VP8X (o primeiro byte dos dados dele).
const MARCA_EXIF = 0x08;
const MARCA_XMP = 0x04;

function webpSemGps(b: Uint8Array): Uint8Array<ArrayBuffer> {
  // O que passa do tamanho do RIFF não é do WebP, e sai.
  const fimDoRiff = Math.min(b.length, 8 + u32(b, 4, true));
  const saida = new Saida();
  saida.escrever(b, 0, 12);
  let p = 12;
  // Cada chunk: o tipo, o tamanho dos dados, os dados e um byte de enchimento depois de um tamanho ímpar.
  while (p + 8 <= fimDoRiff) {
    const tamanho = u32(b, p + 4, true);
    const fimDosDados = p + 8 + tamanho;
    if (fimDosDados > fimDoRiff) break;
    const fim = Math.min(fimDosDados + (tamanho % 2), fimDoRiff);
    const tipo = latin1De(b, p, 4);
    if (tipo.toUpperCase() === 'EXIF' || tipo.toUpperCase() === 'XMP ') {
      // Sai.
    } else if (tipo === 'VP8X' && tamanho > 0) {
      const chunk = b.slice(p, fim);
      chunk[8] = chunk[8] & ~(MARCA_EXIF | MARCA_XMP);
      saida.escrever(chunk);
    } else {
      saida.escrever(b, p, fim - p);
    }
    p = fim;
  }
  const limpo = saida.bytes();
  const tamanhoDoRiff = limpo.length - 8;
  for (let i = 0; i < 4; i++) limpo[4 + i] = (tamanhoDoRiff >>> (8 * i)) & 0xff;
  return limpo;
}

// --- Os bytes ---

function latin1(texto: string): Uint8Array {
  return Uint8Array.from(texto, (c) => c.charCodeAt(0) & 0xff);
}

function latin1De(b: Uint8Array, inicio: number, bytes: number): string {
  return String.fromCharCode(...b.subarray(inicio, inicio + Math.max(0, bytes)));
}

function comeca(b: Uint8Array, prefixo: Uint8Array, em = 0): boolean {
  if (b.length < em + prefixo.length) return false;
  for (let i = 0; i < prefixo.length; i++) if (b[em + i] !== prefixo[i]) return false;
  return true;
}

function u16(b: Uint8Array, i: number, intel: boolean): number {
  return intel ? b[i] | (b[i + 1] << 8) : (b[i] << 8) | b[i + 1];
}

function u32(b: Uint8Array, i: number, intel: boolean): number {
  const alto = u16(b, intel ? i + 2 : i, intel);
  const baixo = u16(b, intel ? i : i + 2, intel);
  return alto * 0x10000 + baixo;
}
