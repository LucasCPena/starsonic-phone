// A foto sem o lugar (spec das telas novas do iPhone, 6.2; os casos do FotosTest.kt do Android, menos o ehPacote, que é
// do Android): os dados de GPS saem dos bytes do JPEG, do PNG e do WebP, sem decodificar a imagem, e nada fica depois do
// fim da imagem; os bytes decidem o que é uma foto. Só no Node (sem página): os bytes de cada caso são montados aqui, com
// os ajudantes do teste do Android. O envio do iPhone de ponta a ponta fica no chat/iphone.spec.ts.
import { expect, test } from '@playwright/test';
import { semGps, tipoDaFoto } from '../../src/chat/semLugar';
import { exif, IFD_GPS, juntar, latin1, ORIENTATION, segmento, tiff, TAMANHO_DO_TIFF, tiffSemGps } from './fotos-de-teste';

const FF = 0xff;
const SOI = Uint8Array.of(FF, 0xd8);
const EOI = Uint8Array.of(FF, 0xd9);
const EXIF_ID = latin1('Exif\u0000\u0000');
const XMP_ID = latin1('http://ns.adobe.com/xap/1.0/');
/** Um segmento quantizador qualquer, que fica. */
const DQT = segmento(0xdb, Uint8Array.from({ length: 65 }, (_, i) => i));
/** O SOS, os dados da imagem (com um 0xFF 0x00 e um RST0) e o EOI. */
const IMAGEM = juntar(segmento(0xda, Uint8Array.of(1, 1, 0, 0, 0x3f, 0)), Uint8Array.of(0x12, FF, 0, 0x34, FF, 0xd0, 0x56), EOI);
const PNG = Uint8Array.of(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a);
// As marcas do VP8X.
const ICC = 0x20;
const EXIF = 0x08;
const XMP = 0x04;

/** Uma varredura: o SOS e os `dados` dela, sem o EOI. */
function varredura(...dados: number[]): Uint8Array {
  return juntar(segmento(0xda, Uint8Array.of(1, 1, 0, 0, 0x3f, 0)), Uint8Array.from(dados));
}

function xmp(): Uint8Array {
  return segmento(0xe1, juntar(XMP_ID, Uint8Array.of(0), latin1('<x:xmpmeta><exif:GPSLatitude>23,32S</x:xmpmeta>')));
}

/** O SOI, os segmentos e a imagem. */
function jpeg(...segmentos: Uint8Array[]): Uint8Array {
  return juntar(SOI, ...segmentos, IMAGEM);
}

function indiceDe(bytes: Uint8Array, procura: Uint8Array): number {
  for (let i = 0; i + procura.length <= bytes.length; i++) {
    if (procura.every((b, j) => bytes[i + j] === b)) return i;
  }
  return -1;
}

/** Do SOS até o fim: os dados da imagem. */
function doSos(bytes: Uint8Array): Uint8Array {
  return bytes.slice(indiceDe(bytes, Uint8Array.of(FF, 0xda)));
}

/** O CRC-32 do PNG (o do zlib). */
function crc32(bytes: Uint8Array): number {
  let crc = 0xffffffff;
  for (const b of bytes) {
    crc ^= b;
    for (let k = 0; k < 8; k++) crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1;
  }
  return (crc ^ 0xffffffff) >>> 0;
}

/** Um chunk do PNG: o tamanho, o tipo, os dados e o CRC. */
function chunk(tipo: string, dados: Uint8Array): Uint8Array {
  const t = latin1(tipo);
  const b = new DataView(new ArrayBuffer(12 + dados.length));
  b.setUint32(0, dados.length);
  new Uint8Array(b.buffer).set(t, 4);
  new Uint8Array(b.buffer).set(dados, 8);
  b.setUint32(8 + dados.length, crc32(juntar(t, dados)));
  return new Uint8Array(b.buffer);
}

/** O IHDR de 2×2 (o allocate(13).putInt(2).putInt(2).put(8).put(2) do Android). */
const IHDR = chunk('IHDR', Uint8Array.of(0, 0, 0, 2, 0, 0, 0, 2, 8, 2, 0, 0, 0));

/** Um chunk do RIFF, com o byte de enchimento de um tamanho ímpar. */
function riff(tipo: string, dados: Uint8Array): Uint8Array {
  const tamanho = new Uint8Array(4);
  new DataView(tamanho.buffer).setUint32(0, dados.length, true);
  return juntar(latin1(tipo), tamanho, dados, new Uint8Array(dados.length % 2));
}

function vp8x(marcas: number): Uint8Array {
  return riff('VP8X', Uint8Array.of(marcas, 0, 0, 0, 1, 0, 0, 1, 0, 0));
}

function webp(...chunks: Uint8Array[]): Uint8Array {
  const corpo = juntar(latin1('WEBP'), ...chunks);
  const tamanho = new Uint8Array(4);
  new DataView(tamanho.buffer).setUint32(0, corpo.length, true);
  return juntar(latin1('RIFF'), tamanho, corpo);
}

const preenchido = (tamanho: number, valor: (i: number) => number) => Uint8Array.from({ length: tamanho }, (_, i) => valor(i));

// --- O JPEG ---

test('jpeg: the GPS IFD is emptied, the orientation stays, the XMP goes and the image stays the same', () => {
  for (const intel of [true, false]) {
    const original = jpeg(exif(tiff(intel)), xmp(), DQT);
    const limpo = semGps(original);
    // Só o XMP saiu: o Exif fica no lugar, com o mesmo tamanho.
    expect(limpo.length).toBe(original.length - xmp().length);
    expect(indiceDe(limpo, XMP_ID)).toBe(-1);
    const antes = indiceDe(original, EXIF_ID) + EXIF_ID.length;
    const inicio = indiceDe(limpo, EXIF_ID) + EXIF_ID.length;
    const b = new DataView(limpo.buffer, limpo.byteOffset, limpo.byteLength);
    // O IFD de GPS tem 0 entradas, e as entradas (com o "S") e os racionais ficaram zerados.
    expect(b.getUint16(inicio + IFD_GPS, intel)).toBe(0);
    for (let i = IFD_GPS; i < TAMANHO_DO_TIFF; i++) expect(limpo[inicio + i], `byte ${i} do TIFF`).toBe(0);
    // O cabeçalho e o IFD0 ficam iguais: a Orientation continua 6, e o GPSInfo aponta para o IFD vazio.
    expect([...limpo.slice(inicio, inicio + IFD_GPS)]).toEqual([...original.slice(antes, antes + IFD_GPS)]);
    expect(b.getUint16(inicio + 10, intel)).toBe(ORIENTATION);
    expect(b.getUint16(inicio + 18, intel)).toBe(6);
    // Os outros segmentos ficam, e os dados da imagem, do SOS até o EOI, são iguais (e são o fim).
    expect(indiceDe(limpo, DQT)).toBeGreaterThan(0);
    expect([...doSos(limpo)]).toEqual([...doSos(original)]);
    expect([...limpo.slice(inicio, inicio + TAMANHO_DO_TIFF)]).toEqual([...tiffSemGps(intel)]);
  }
});

test('jpeg: an Exif with an offset out of bounds goes whole', () => {
  const quebrados = [
    tiff(true, { gps: 5_000 }), // o IFD de GPS
    tiff(false, { racionais: TAMANHO_DO_TIFF - 8 }), // os racionais passam do fim
    tiff(true, { ifd0: 70_000 }), // o IFD0
    tiff(false).slice(0, IFD_GPS + 10), // o TIFF cortado no IFD de GPS
  ];
  for (const t of quebrados) {
    expect([...semGps(jpeg(exif(t), DQT))]).toEqual([...juntar(SOI, DQT, IMAGEM)]);
  }
});

test('jpeg: padding and junk before a marker do not hide the Exif', () => {
  // Os 0xFF de preenchimento antes de um marcador valem no JPEG; o lixo, o decodificador pula (e ele sai).
  const original = jpeg(DQT, juntar(Uint8Array.of(0x12, 0x34, FF, FF), exif(tiff(false))));
  expect([...semGps(original)]).toEqual([...juntar(SOI, DQT, exif(tiffSemGps(false)), IMAGEM)]);
});

test('jpeg: nothing after the end of the image, neither the video nor the gain map', () => {
  // O índice MPF aponta para as imagens que vêm depois do fim (o mapa de ganho do Ultra HDR), e sai com elas; o perfil de
  // cor (também um APP2) fica.
  const mpf = segmento(0xe2, juntar(latin1('MPF\u0000'), preenchido(16, () => 1)));
  const icc = segmento(0xe2, juntar(latin1('ICC_PROFILE\u0000'), preenchido(8, () => 2)));
  // Depois do EOI: outra imagem, com o Exif dela (e o GPS), e o vídeo de uma foto com movimento.
  const mapaDeGanho = jpeg(exif(tiff(false)));
  const video = juntar(latin1('\u0000\u0000\u0000\u0018ftypmp42'), preenchido(40, () => 3));
  const original = juntar(jpeg(exif(tiff(true)), icc, mpf, DQT), mapaDeGanho, video);
  expect([...semGps(original)]).toEqual([...juntar(SOI, exif(tiffSemGps(true)), icc, DQT, IMAGEM)]);
});

test('jpeg: with two scans the end comes from the segments, not from an FF D9 in the middle', () => {
  // Uma imagem progressiva: a primeira varredura, uma tabela (DHT) com os bytes FF D9 dentro, a segunda (com um FF 00, um
  // RST e um FF de enchimento antes do fim) e o EOI. Depois dele, mais um FF D9, que não é dela.
  const dht = segmento(0xc4, Uint8Array.of(0x10, FF, 0xd9, 1, 2, 3));
  const imagem = juntar(varredura(0x11, FF, 0, 0x22), dht, varredura(0x33, FF, 0, FF, 0xd3, 0x44, FF), EOI);
  const original = juntar(SOI, DQT, imagem, latin1('RESTO'), EOI);
  expect([...semGps(original)]).toEqual([...juntar(SOI, DQT, imagem)]);
  // Sem o EOI (o arquivo cortado na segunda varredura), o resto fica como está.
  const cortado = juntar(SOI, DQT, varredura(0x11, FF, 0, 0x22), dht, varredura(0x33, FF, 0));
  expect([...semGps(cortado)]).toEqual([...cortado]);
});

test('jpeg: the Photoshop APP13 goes whole and the image stays the same', () => {
  // O APP13 ("Photoshop 3.0") guarda o IPTC (a cidade, o estado e o país: aqui, a cidade 2:90) e pode levar um Exif
  // (0x0422) ou um XMP (0x0424) com o GPS. Ele sai inteiro, antes da imagem e entre as varreduras.
  const iptc = segmento(
    0xed,
    juntar(latin1('Photoshop 3.0'), Uint8Array.of(0), latin1('8BIM'), Uint8Array.of(4, 4, 0, 0, 0, 0, 0, 13, 0x1c, 2, 90, 0, 8), latin1('Curitiba')),
  );
  const primeira = varredura(0x11, FF, 0, 0x22);
  const segunda = varredura(0x33, 0x44);
  const original = juntar(SOI, iptc, DQT, primeira, iptc, segunda, EOI);
  expect([...semGps(original)]).toEqual([...juntar(SOI, DQT, primeira, segunda, EOI)]);
});

test('jpeg: the metadata between the scans also go without the place', () => {
  const primeira = varredura(0x11, FF, 0, 0x22);
  const segunda = varredura(0x33, 0x44);
  const original = juntar(SOI, DQT, primeira, xmp(), exif(tiff(false)), segunda, EOI);
  expect([...semGps(original)]).toEqual([...juntar(SOI, DQT, primeira, exif(tiffSemGps(false)), segunda, EOI)]);
});

// --- O PNG ---

test('png: the Exif and the XMP go and the other chunks stay the same', () => {
  const texto = chunk('tEXt', latin1('Software\u0000Starsonic'));
  const comentario = chunk('iTXt', latin1('Comment\u0000\u0000\u0000\u0000\u0000Bom dia'));
  const idat = chunk('IDAT', Uint8Array.of(0x78, 0x9c, 0x63, 0x60, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01));
  const iend = chunk('IEND', new Uint8Array(0));
  const doXmp = chunk('iTXt', latin1('XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000<x:xmpmeta/>'));
  const original = juntar(PNG, IHDR, chunk('eXIf', tiff(false)), texto, doXmp, comentario, idat, iend);
  expect([...semGps(original)]).toEqual([...juntar(PNG, IHDR, texto, comentario, idat, iend)]);
});

test('png: nothing after the IEND', () => {
  const png = juntar(PNG, IHDR, chunk('IDAT', Uint8Array.of(0x78, 0x01)), chunk('IEND', new Uint8Array(0)));
  expect([...semGps(juntar(png, latin1('RESTO'), chunk('eXIf', tiff(false))))]).toEqual([...png]);
});

test('png: the ImageMagick Exif in a text also goes', () => {
  // O ImageMagick guarda o Exif (com o GPS) num texto "Raw profile type exif", em hexadecimal.
  const iend = chunk('IEND', new Uint8Array(0));
  const original = juntar(
    PNG,
    IHDR,
    chunk('zTXt', latin1('Raw profile type exif\u0000\u0000x\u009C')),
    chunk('tEXt', latin1('XML:com.adobe.xmp\u0000<x:xmpmeta/>')),
    iend,
  );
  expect([...semGps(original)]).toEqual([...juntar(PNG, IHDR, iend)]);
});

// --- O WebP ---

test('webp: the EXIF and the XMP go, the VP8X flags are cleared and the RIFF size is right', () => {
  const iccp = riff('ICCP', preenchido(5, () => 7));
  const vp8 = riff('VP8 ', preenchido(11, (i) => i));
  const original = webp(
    vp8x(ICC | EXIF | XMP),
    iccp,
    vp8,
    riff('EXIF', tiff(true)),
    riff('XMP ', latin1('<x:xmpmeta><exif:GPSLatitude>23,32S</exif:GPSLatitude></x:xmpmeta>')),
  );
  expect([...semGps(original)]).toEqual([...webp(vp8x(ICC), iccp, vp8)]);
});

test('webp: nothing after the RIFF size', () => {
  const foto = webp(vp8x(0), riff('VP8 ', preenchido(11, (i) => i)));
  expect([...semGps(juntar(foto, riff('EXIF', tiff(true)), latin1('RESTO')))]).toEqual([...foto]);
});

// --- O resto ---

test('a GIF and what is not a photo go as they are', () => {
  const gif = juntar(latin1('GIF89a'), Uint8Array.of(2, 0, 2, 0, 0, 0, 0, 0x3b));
  expect([...semGps(gif)]).toEqual([...gif]);
  const pdf = latin1('%PDF-1.4\n1 0 obj << >> endobj\n%%EOF');
  expect([...semGps(pdf)]).toEqual([...pdf]);
  const heic = juntar(latin1('\u0000\u0000\u0000\u0018ftypheic'), preenchido(12, () => 5));
  expect([...semGps(heic)]).toEqual([...heic]);
});

test('tipoDaFoto: the bytes decide, whatever the declared type', () => {
  // Um JPEG é sempre uma foto JPEG, seja qual for o tipo que o arquivo declara; um PNG, uma foto PNG.
  expect(tipoDaFoto(jpeg(exif(tiff(false))))).toBe('image/jpeg');
  expect(tipoDaFoto(juntar(PNG, chunk('IHDR', new Uint8Array(13))))).toBe('image/png');
  expect(tipoDaFoto(webp(vp8x(0)))).toBe('image/webp');
  expect(tipoDaFoto(juntar(latin1('GIF87a'), new Uint8Array(7)))).toBe('image/gif');
  expect(tipoDaFoto(juntar(latin1('GIF89a'), new Uint8Array(7)))).toBe('image/gif');
  // O resto sobe como arquivo, com o tipo declarado: um PDF, um HEIC, um RIFF que não é WebP (um WAV), o começo de um JPEG
  // sem o primeiro marcador, e o que é curto demais.
  expect(tipoDaFoto(latin1('%PDF-1.4\n'))).toBeNull();
  expect(tipoDaFoto(juntar(latin1('\u0000\u0000\u0000\u0018ftypheic'), new Uint8Array(12)))).toBeNull();
  expect(tipoDaFoto(juntar(latin1('RIFF'), new Uint8Array(4), latin1('WAVEfmt ')))).toBeNull();
  expect(tipoDaFoto(juntar(SOI, Uint8Array.of(0x12, 0x34)))).toBeNull();
  expect(tipoDaFoto(juntar(latin1('RIFF'), new Uint8Array(4), latin1('WEB')))).toBeNull();
  expect(tipoDaFoto(new Uint8Array(0))).toBeNull();
});
