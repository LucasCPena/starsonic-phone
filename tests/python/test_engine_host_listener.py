"""O EngineHost (windows/app/src) e o ouvinte do motor que o Windows usa: ele repassa cada evento do motor ao
DesktopApp, um por um, e um metodo do EngineListener que ele nao sobrescreve cai no corpo vazio do motor (o evento
some, sem erro). Este teste le o EngineListener de starsonic/phone/SipEngine.h e confere que o EngineHost.h sobrescreve
cada metodo On... e o EngineHost.cpp o repassa ao listener. O windows/app/src nao compila no Linux: so o GitHub
(o job do Windows) o compila, e este teste e o que pega o esquecimento aqui.
"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
ENGINE_HEADER = ROOT / "starsonic" / "phone" / "SipEngine.h"
HOST_HEADER = ROOT / "windows" / "app" / "src" / "EngineHost.h"
HOST_SOURCE = ROOT / "windows" / "app" / "src" / "EngineHost.cpp"
MAIN_SOURCE = ROOT / "windows" / "app" / "src" / "main.cpp"

# Os metodos do EngineListener que o EngineHost nao repassa ao listener do app, e por que.
NOT_FORWARDED = {
    "OnLog": "vai direto ao diagnostico (EngineHost::OnLog), sem passar pela fila do app",
}


def listener_methods():
    text = ENGINE_HEADER.read_text(encoding="utf-8")
    start = text.index("class EngineListener {")
    end = text.index("\n};", start)
    body = text[start:end]
    return re.findall(r"virtual\s+\w[\w:<>]*\s+(On\w+)\s*\(", body)


class EngineHostListenerTest(unittest.TestCase):
    def test_the_listener_methods_are_found(self):
        methods = listener_methods()
        self.assertIn("OnCameraProblem", methods)
        self.assertIn("OnLog", methods)
        self.assertGreaterEqual(len(methods), 10)

    def test_the_host_overrides_every_listener_method(self):
        header = HOST_HEADER.read_text(encoding="utf-8")
        missing = [m for m in listener_methods() if not re.search(r"\b%s\s*\([^)]*\)\s*override" % m, header)]
        self.assertEqual(missing, [], "EngineHost.h nao sobrescreve (o evento do motor some): %s" % missing)

    def test_the_host_forwards_every_listener_method_to_the_app(self):
        source = HOST_SOURCE.read_text(encoding="utf-8")
        missing = [
            m
            for m in listener_methods()
            if m not in NOT_FORWARDED
            and not re.search(r"listener->%s\(" % m, source)
        ]
        self.assertEqual(missing, [], "EngineHost.cpp nao repassa ao listener: %s" % missing)

    def test_the_windows_app_turns_on_the_other_microphones(self):
        # O Android nao liga (o motor segue o caminho de antes); o Windows e quem monta o EngineConfig do app.
        self.assertRegex(MAIN_SOURCE.read_text(encoding="utf-8"), r"engineConfig\.tryOtherMicrophones\s*=\s*true")


if __name__ == "__main__":
    unittest.main()
