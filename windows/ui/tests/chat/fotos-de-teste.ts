// (iPhone 1.0) Os bytes das fotos dos testes da foto sem o lugar (os ajudantes do FotosTest.kt do Android, em
// TypeScript): o TIFF de um Exif com a orientação e o IFD de GPS, o segmento de um JPEG e o APP1 do Exif. O
// sem-lugar.spec.ts os usa nos casos do semLugar.ts, e o iphone.spec.ts, na foto que o iPhone manda.

// O TIFF do Exif: o IFD0 no 8 (2 entradas), o IFD de GPS no 38 (2 entradas) e os racionais no 68.
export const IFD_GPS = 38;
export const RACIONAIS = 68;
export const TAMANHO_DO_TIFF = 92;
export const ORIENTATION = 0x0112;

export function latin1(texto: string): Uint8Array {
  return Uint8Array.from(texto, (c) => c.charCodeAt(0) & 0xff);
}

/** Os pedaços, um depois do outro. */
export function juntar(...partes: Uint8Array[]): Uint8Array {
  const tudo = new Uint8Array(partes.reduce((n, p) => n + p.length, 0));
  let p = 0;
  for (const parte of partes) {
    tudo.set(parte, p);
    p += parte.length;
  }
  return tudo;
}

/**
 * O TIFF de um Exif, na ordem `intel` (II) ou não (MM): o IFD0 com a Orientation = 6 e o GPSInfo, e o IFD de GPS com a
 * GPSLatitudeRef = "S" e a GPSLatitude em racionais (23/1, 32/1, 1234/100). Os offsets `ifd0`, `gps` e `racionais` são os
 * que vão escritos (um que passa do fim quebra o Exif); as partes ficam sempre no mesmo lugar.
 */
export function tiff(intel: boolean, o: { ifd0?: number; gps?: number; racionais?: number } = {}): Uint8Array {
  const { ifd0 = 8, gps = IFD_GPS, racionais = RACIONAIS } = o;
  const b = new DataView(new ArrayBuffer(TAMANHO_DO_TIFF));
  let p = 0;
  const u8 = (v: number) => {
    b.setUint8(p, v);
    p += 1;
  };
  const u16 = (v: number) => {
    b.setUint16(p, v, intel);
    p += 2;
  };
  const u32 = (v: number) => {
    b.setUint32(p, v, intel);
    p += 4;
  };
  // Uma entrada de IFD: a tag, o tipo, a contagem e os 4 bytes do valor (ou do offset dele).
  const entrada = (tag: number, tipo: number, contagem: number, valor: () => void) => {
    u16(tag);
    u16(tipo);
    u32(contagem);
    const fim = p + 4;
    valor();
    p = fim;
  };
  for (const c of latin1(intel ? 'II' : 'MM')) u8(c);
  u16(42);
  u32(ifd0);
  u16(2);
  entrada(ORIENTATION, 3, 1, () => u16(6));
  entrada(0x8825, 4, 1, () => u32(gps));
  u32(0);
  u16(2);
  entrada(0x0001, 2, 2, () => u8('S'.charCodeAt(0)));
  entrada(0x0002, 5, 3, () => u32(racionais));
  u32(0);
  for (const [n, d] of [
    [23, 1],
    [32, 1],
    [1234, 100],
  ]) {
    u32(n);
    u32(d);
  }
  if (p !== TAMANHO_DO_TIFF) throw new Error(`o TIFF tem ${p} bytes`);
  return new Uint8Array(b.buffer);
}

/** O `tiff` como o semGps o deixa: do IFD de GPS em diante (as entradas, o "S" e os racionais), tudo 0. */
export function tiffSemGps(intel: boolean): Uint8Array {
  const t = tiff(intel);
  t.fill(0, IFD_GPS, TAMANHO_DO_TIFF);
  return t;
}

/** Um segmento do JPEG: o marcador, o tamanho (com os 2 bytes dele) e os dados. */
export function segmento(marcador: number, dados: Uint8Array): Uint8Array {
  const tamanho = dados.length + 2;
  return juntar(Uint8Array.of(0xff, marcador, (tamanho >> 8) & 0xff, tamanho & 0xff), dados);
}

/** O APP1 do Exif com o `tiff`. */
export function exif(t: Uint8Array): Uint8Array {
  return segmento(0xe1, juntar(latin1('Exif\u0000\u0000'), t));
}
