"""As bibliotecas do iPhone (build/ios/deps_ios.py e a chave ios do build/deps.lock).

O build/ios/build-deps.sh lê o deps.lock e confere os módulos do baresip por este módulo; o teste roda no Linux, sem o
Mac, com os textos do nm escritos aqui.
"""
import json
import pathlib
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
LOCK = ROOT / "build" / "deps.lock"
sys.path.insert(0, str(ROOT / "build" / "ios"))

import deps_ios  # noqa: E402

# O nm -gU de um libstarsonic-deps.a do Mac: o cabeçalho de cada membro e os símbolos com o sublinhado.
NM_COMPLETO = """
libstarsonic-deps.a(g711.c.o):
0000000000000000 D _exports_g711

libstarsonic-deps.a(libg722.c.o):
0000000000000000 D _exports_libg722

libstarsonic-deps.a(opus.c.o):
0000000000000000 D _exports_opus

libstarsonic-deps.a(srtp.c.o):
0000000000000000 D _exports_srtp

libstarsonic-deps.a(stun.c.o):
0000000000000000 D _exports_stun

libstarsonic-deps.a(mixminus.c.o):
0000000000000000 D _exports_mixminus

libstarsonic-deps.a(audiounit.c.o):
0000000000000000 D _exports_audiounit
0000000000000040 T _audiounit_init
"""
NM_SEM_AUDIOUNIT = NM_COMPLETO.replace("0000000000000000 D _exports_audiounit\n", "")
NM_COM_G722 = NM_COMPLETO + "\nlibstarsonic-deps.a(g722.c.o):\n0000000000000000 D _exports_g722\n"


# O pedaço do CMakeLists.txt da libre 4.12.0 com as fontes da cifra e do TLS.
LIBRE_FONTES = """if(USE_OPENSSL)
  list(APPEND SRCS
    src/main/openssl.c
    src/tls/openssl/tls.c
  )
elseif(APPLE)
  list(APPEND SRCS
    src/aes/apple/aes.c
    src/hmac/apple/hmac.c
  )
else()
  list(APPEND SRCS
    src/aes/stub.c
    src/hmac/hmac.c
    src/tls/stub.c
  )
endif()
"""


class DepsIosTest(unittest.TestCase):
    def setUp(self):
        self.lock = json.loads(LOCK.read_text(encoding="utf-8"))

    def test_modules_are_the_linux_ones_plus_audiounit(self):
        self.assertEqual(deps_ios.modulos(self.lock),
                         ["g711", "libg722", "opus", "srtp", "stun", "mixminus", "audiounit"])

    def test_ios_reuses_the_commits_of_the_linux_engine(self):
        fontes = dict((nome, commit) for nome, _repo, commit in deps_ios.fontes(self.lock))
        self.assertEqual([nome for nome, _repo, _commit in deps_ios.fontes(self.lock)],
                         ["re", "baresip", "libg722", "opus"])
        self.assertEqual(fontes["re"], self.lock["baresip"]["re"]["commit"])
        self.assertEqual(fontes["baresip"], self.lock["baresip"]["baresip"]["commit"])
        self.assertEqual(fontes["libg722"], self.lock["baresip"]["libg722"]["commit"])
        self.assertEqual(fontes["opus"], "22244de5a79bd1d6d623c32e72bf1954b56235be")

    def test_nm_with_every_module_passes(self):
        self.assertEqual(deps_ios.conferir_modulos(NM_COMPLETO, deps_ios.modulos(self.lock)), [])

    def test_missing_module_is_named(self):
        self.assertEqual(deps_ios.conferir_modulos(NM_SEM_AUDIOUNIT, deps_ios.modulos(self.lock)),
                         ["falta o módulo audiounit"])

    def test_lgpl_g722_or_any_extra_module_is_refused(self):
        self.assertEqual(deps_ios.conferir_modulos(NM_COM_G722, deps_ios.modulos(self.lock)),
                         ["sobra o módulo g722, que não está no build/deps.lock"])

    def test_symbols_with_and_without_the_mac_underscore(self):
        mac = "libstarsonic-deps.a(g711.c.o):\n0000000000000000 D _exports_g711\n                 U _exports_opus\n"
        linux = "0000000000000000 D exports_g711\n"
        self.assertEqual(deps_ios.conferir_modulos(mac, ["g711"]), [])  # o U (só usado) não conta
        self.assertEqual(deps_ios.conferir_modulos(linux, ["g711"]), [])
        self.assertEqual(deps_ios.conferir_modulos(mac, ["g711", "opus"]), ["falta o módulo opus"])

    def test_pinned_tools_have_url_and_sha256(self):
        self.assertEqual(deps_ios.ferramenta(self.lock, "node", "x64"),
                         ("https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-x64.tar.gz",
                          "c31d8e8e0312aa534472f9bbc08745cc00df11ec32038a29a52c34a486478741"))
        self.assertEqual(deps_ios.ferramenta(self.lock, "node", "arm64"),
                         ("https://nodejs.org/dist/v22.24.0/node-v22.24.0-darwin-arm64.tar.gz",
                          "3c50870c74752340f1413be9b5005f1b1d71dbbe8e1a890a9425568614a75b5b"))
        self.assertEqual(deps_ios.ferramenta(self.lock, "cmake", None),
                         ("https://github.com/Kitware/CMake/releases/download/v4.5.2/cmake-4.5.2-macos-universal.tar.gz",
                          "55d0cc30ab949dfa074a84cce5b90b45554ed035e032cd6470bc8dae09e86778"))
        self.assertEqual(deps_ios.ferramenta(self.lock, "xcodegen", None),
                         ("https://github.com/yonaskolb/XcodeGen/releases/download/2.49.1/xcodegen.zip",
                          "85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b"))

    def test_unknown_tool_or_arch_fails(self):
        with self.assertRaises(KeyError):
            deps_ios.ferramenta(self.lock, "ninja", None)
        with self.assertRaises(KeyError):
            deps_ios.ferramenta(self.lock, "node", "ppc")
        with self.assertRaises(KeyError):
            deps_ios.ferramenta(self.lock, "node", None)

    def test_ios_targets_iphone_16_and_xcode_26_3(self):
        self.assertEqual(self.lock["ios"]["deploymentTarget"], "16.0")
        self.assertEqual(self.lock["ios"]["xcode"], "26.3")

    def test_libre_on_apple_gets_the_tls_stub(self):
        texto = deps_ios.com_stub_tls(LIBRE_FONTES)
        apple = texto.split("elseif(APPLE)")[1].split("else()")[0]
        self.assertIn("    src/tls/stub.c\n", apple)
        self.assertIn("src/hmac/apple/hmac.c", apple)
        self.assertEqual(texto.count("src/tls/stub.c"), 2)

    def test_the_tls_stub_goes_in_once(self):
        uma_vez = deps_ios.com_stub_tls(LIBRE_FONTES)
        self.assertEqual(deps_ios.com_stub_tls(uma_vez), uma_vez)

    def test_another_libre_layout_fails_loudly(self):
        with self.assertRaises(ValueError):
            deps_ios.com_stub_tls("project(re)\nlist(APPEND SRCS src/main/main.c)\n")


if __name__ == "__main__":
    unittest.main()
