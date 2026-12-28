"""Formato dos arquivos da marca que entram no build (ícones, logos e imagem do instalador).

Os arquivos são gerados por branding/fontes/gerar_marca.py; o teste só lê cabeçalhos
(biblioteca padrão), para rodar no CI sem dependências.
"""
import json
import pathlib
import struct
import unittest
import xml.etree.ElementTree as ElementTree

ROOT = pathlib.Path(__file__).resolve().parents[2]
ICONS = ROOT / "branding" / "overlay" / "microsip" / "res"
ANDROID_RES = ROOT / "android" / "app" / "src" / "main" / "res"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
IOS_ASSETS = ROOT / "ios" / "Starsonic" / "Assets.xcassets"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def ico_entries(path):
    """Lista de (largura, altura, é_png, bits) de cada imagem de um .ico."""
    data = path.read_bytes()
    reserved, kind, count = struct.unpack_from("<HHH", data, 0)
    if reserved != 0 or kind != 1:
        raise ValueError("%s não é um .ico" % path)
    entries = []
    for index in range(count):
        width, height, _colors, _reserved, _planes, bits, size, offset = struct.unpack_from(
            "<BBBBHHII", data, 6 + 16 * index)
        image = data[offset:offset + size]
        is_png = image.startswith(PNG_SIGNATURE)
        if not is_png:
            header_size, dib_width, dib_height, _planes2, dib_bits = struct.unpack_from("<IiiHH", image, 0)
            if header_size != 40 or dib_width != (width or 256) or dib_height != 2 * (height or 256):
                raise ValueError("%s: cabeçalho DIB inesperado na imagem %d" % (path, index))
            bits = dib_bits
        entries.append((width or 256, height or 256, is_png, bits))
    return entries


def png_header(path):
    """(largura, altura, profundidade, tipo de cor) do IHDR de um .png."""
    data = path.read_bytes()
    if not data.startswith(PNG_SIGNATURE) or data[12:16] != b"IHDR":
        raise ValueError("%s não é um .png" % path)
    return struct.unpack_from(">IIBB", data, 16)


def vector_colors(path):
    """Cores (fillColor e strokeColor, em maiúsculas) de um vetor do Android; ValueError se não for <vector>."""
    root = ElementTree.parse(path).getroot()
    if root.tag != "vector":
        raise ValueError("%s não é um <vector> (é <%s>)" % (path, root.tag))
    colors = set()
    for element in root.iter():
        for attribute in ("fillColor", "strokeColor"):
            value = element.get(ANDROID_NS + attribute)
            if value:
                colors.add(value.upper())
    return colors


class BrandingAssetsTest(unittest.TestCase):
    def assert_icon(self, name, required_sizes):
        entries = ico_entries(ICONS / name)
        sizes = {width for width, height, _png, _bits in entries}
        self.assertTrue(set(required_sizes) <= sizes, "%s tem %s" % (name, sorted(sizes)))
        for width, height, is_png, bits in entries:
            self.assertEqual(width, height, name)
            if width < 256:
                # Imagens pequenas em DIB de 32 bits: o NSIS e o Windows antigo não leem PNG nelas.
                self.assertFalse(is_png, "%s %dpx em PNG" % (name, width))
                self.assertEqual(bits, 32, "%s %dpx com %d bits" % (name, width, bits))

    def test_app_icon_has_every_size_the_windows_shell_asks_for(self):
        self.assert_icon("microsip.ico", [16, 20, 24, 32, 40, 48, 64, 256])
        big = [entry for entry in ico_entries(ICONS / "microsip.ico") if entry[0] == 256]
        self.assertTrue(big[0][2], "a imagem de 256 px deve ser PNG")

    def test_tray_icons_have_small_sizes(self):
        for name in ("tray_inactive.ico", "tray_missed.ico"):
            self.assert_icon(name, [16, 20, 24, 32])

    def test_band_logo_is_a_wide_transparent_png(self):
        width, height, depth, color = png_header(ROOT / "branding" / "logo-faixa.png")
        self.assertEqual((depth, color), (8, 6), "logo da faixa precisa ser RGBA de 8 bits")
        # A faixa desenha o logo com até 5x a altura de largura.
        self.assertTrue(4.0 <= width / height <= 5.0, "proporção %.2f" % (width / height))
        self.assertGreaterEqual(height, 64)

    def test_login_logo_fills_the_login_screen_area(self):
        width, height, depth, color = png_header(ROOT / "branding" / "logo-entrar.png")
        self.assertEqual((depth, color), (8, 6), "logo da tela Entrar precisa ser RGBA de 8 bits")
        # Área do logo na tela Entrar: 160x40 DLU, cerca de 3,7 vezes mais larga que alta.
        self.assertTrue(3.4 <= width / height <= 4.0, "proporção %.2f" % (width / height))
        self.assertGreaterEqual(height, 130)

    def test_installer_welcome_bitmap_is_164x314(self):
        data = (ROOT / "branding" / "installer" / "boas-vindas.bmp").read_bytes()
        self.assertEqual(data[:2], b"BM")
        width, height, _planes, bits = struct.unpack_from("<iiHH", data, 18)
        self.assertEqual((width, abs(height)), (164, 314))
        self.assertEqual(bits, 24)


def bmp_image(path):
    """(largura, altura, bits, pixel(x, y) -> (r, g, b)) de um BMP sem compressão de 24 bits."""
    data = path.read_bytes()
    if data[:2] != b"BM":
        raise ValueError("%s não é um BMP" % path)
    offset = struct.unpack_from("<I", data, 10)[0]
    width, height, _planes, bits, compression = struct.unpack_from("<iiHHI", data, 18)
    stride = (width * bits // 8 + 3) & ~3

    def pixel(x, y):
        row = (abs(height) - 1 - y) if height > 0 else y   # altura positiva: as linhas de baixo para cima
        start = offset + row * stride + x * 3
        blue, green, red = data[start:start + 3]
        return (red, green, blue)

    if compression != 0:
        raise ValueError("%s comprimido" % path)
    return width, abs(height), bits, pixel


def near_color(actual, expected, tolerance):
    return all(abs(a - e) <= tolerance for a, e in zip(actual, expected))


class InstallerBitmapsTest(unittest.TestCase):
    """As páginas do instalador novo (spec da W1, canvas Instalador): a lateral de 164x314 e o cabeçalho de 150x57
    no gradient-hero (#070b18 -> #0a1330 -> #0c2671, 150 graus), com o logo negativo e a frase, gerados por
    branding/fontes/gerar_instalador.py."""

    def test_side_bitmap_is_164x314_in_the_hero_gradient(self):
        width, height, bits, pixel = bmp_image(ROOT / "branding" / "installer" / "lateral.bmp")
        self.assertEqual((width, height, bits), (164, 314, 24))
        # O canto de cima à esquerda é o começo do gradiente (navy-950) e o de baixo à direita, o fim (blue).
        self.assertTrue(near_color(pixel(0, 0), (0x07, 0x0B, 0x18), 12), pixel(0, 0))
        self.assertTrue(near_color(pixel(163, 313), (0x0C, 0x26, 0x71), 40), pixel(163, 313))
        # O logo e a frase: pixels brancos e ciano (#00c2cb) na lateral.
        pixels = [pixel(x, y) for y in range(height) for x in range(width)]
        white = sum(1 for p in pixels if near_color(p, (255, 255, 255), 40))
        cyan = sum(1 for p in pixels if near_color(p, (0x00, 0xC2, 0xCB), 50))
        self.assertGreater(white, 300)
        self.assertGreater(cyan, 150)

    def test_header_bitmap_is_150x57_with_the_logo(self):
        width, height, bits, pixel = bmp_image(ROOT / "branding" / "installer" / "cabecalho.bmp")
        self.assertEqual((width, height, bits), (150, 57, 24))
        pixels = [pixel(x, y) for y in range(height) for x in range(width)]
        dark = sum(1 for p in pixels if sum(p) < 200)
        white = sum(1 for p in pixels if near_color(p, (255, 255, 255), 40))
        self.assertGreater(dark, len(pixels) // 2)
        self.assertGreater(white, 100)


class AndroidBrandingTest(unittest.TestCase):
    """Ícone adaptável (fundo, primeiro plano e monocromático), ícone da notificação e logos do app Android."""

    def drawable(self, name):
        return ANDROID_RES / "drawable" / (name + ".xml")

    def test_icon_layers_and_notification_icon_are_vectors(self):
        for name in ("ic_launcher_foreground", "ic_launcher_background", "ic_launcher_monochrome",
                     "ic_stat_starsonic"):
            with self.subTest(name=name):
                self.assertTrue(self.drawable(name).is_file(), "falta %s" % self.drawable(name))
                vector_colors(self.drawable(name))

    def test_background_is_starsonic_blue(self):
        self.assertIn("#383881", vector_colors(self.drawable("ic_launcher_background")))

    def test_foreground_has_the_cyan_ring_and_the_white_handset(self):
        self.assertLessEqual({"#3DB1CC", "#FFFFFF"}, vector_colors(self.drawable("ic_launcher_foreground")))

    def test_notification_icon_is_white_only(self):
        self.assertEqual(vector_colors(self.drawable("ic_stat_starsonic")), {"#FFFFFF"})

    def test_logos_are_copies_of_the_branding_ones(self):
        # Nome de recurso do Android não aceita hífen: logo-faixa.png vira logo_faixa.png.
        for source, copy in (("logo-faixa.png", "logo_faixa.png"), ("logo-entrar.png", "logo_entrar.png")):
            with self.subTest(copy=copy):
                target = ANDROID_RES / "drawable-nodpi" / copy
                self.assertTrue(target.is_file(), "falta %s" % target)
                self.assertEqual(target.read_bytes(), (ROOT / "branding" / source).read_bytes(),
                                 "%s difere de branding/%s (rode gerar_marca.py)" % (copy, source))


class IosBrandingTest(unittest.TestCase):
    """O ícone e a abertura do app do iPhone (branding/fontes/gerar_marca.py, make_ios)."""

    def test_ios_app_icon_is_1024_without_transparency(self):
        # A App Store recusa um ícone com transparência: RGB de 8 bits (tipo de cor 2), 1024x1024.
        self.assertEqual(png_header(IOS_ASSETS / "AppIcon.appiconset" / "icone-1024.png"), (1024, 1024, 8, 2))
        contents = json.loads((IOS_ASSETS / "AppIcon.appiconset" / "Contents.json").read_text(encoding="utf-8"))
        self.assertEqual([(image["filename"], image["size"], image["platform"]) for image in contents["images"]],
                         [("icone-1024.png", "1024x1024", "ios")])

    def test_ios_splash_logo_has_three_scales(self):
        folder = IOS_ASSETS / "LogoAbertura.imageset"
        for name, side in (("logo-abertura.png", 120), ("logo-abertura@2x.png", 240), ("logo-abertura@3x.png", 360)):
            width, height, _depth, color_type = png_header(folder / name)
            self.assertEqual((width, height), (side, side), name)
            self.assertEqual(color_type, 6, "%s precisa da transparência (RGBA)" % name)

    def test_ios_splash_background_is_navy_950(self):
        contents = json.loads((IOS_ASSETS / "FundoAbertura.colorset" / "Contents.json").read_text(encoding="utf-8"))
        components = contents["colors"][0]["color"]["components"]
        self.assertEqual((components["red"], components["green"], components["blue"]), ("0x07", "0x0B", "0x18"))


if __name__ == "__main__":
    unittest.main()
