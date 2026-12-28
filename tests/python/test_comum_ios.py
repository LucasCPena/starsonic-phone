"""As funções do build/ios/comum.sh, no bash da máquina (no Mac, o bash 3.2)."""
import pathlib
import subprocess
import unittest

RAIZ = pathlib.Path(__file__).resolve().parents[2]
COMUM = RAIZ / "build" / "ios" / "comum.sh"

# Um programa que escreve a primeira linha, espera e escreve a segunda: com o "| head -n 1", o head já saiu quando a
# segunda chega, e o programa morre com o cano fechado (o xcodebuild -version no Mac do GitHub, com o "Broken pipe").
DUAS_LINHAS = 'import time; print("Xcode 26.3", flush=True); time.sleep(0.3); print("Build version 17C52")'


def rodar(script: str) -> subprocess.CompletedProcess:
    return subprocess.run(["bash", "-c", f'set -euo pipefail; NOME=teste; source "{COMUM}"; {script}'],
                          capture_output=True, text=True, timeout=30)


class PrimeiraLinhaTest(unittest.TestCase):
    def test_the_first_line_survives_a_program_that_writes_after_it(self):
        r = rodar(f"primeira_linha python3 -I -c '{DUAS_LINHAS}'")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(r.stdout, "Xcode 26.3\n")

    def test_the_first_line_fails_with_the_program(self):
        r = rodar("primeira_linha false; echo depois")
        self.assertNotEqual(r.returncode, 0)
        self.assertNotIn("depois", r.stdout)


if __name__ == "__main__":
    unittest.main()
