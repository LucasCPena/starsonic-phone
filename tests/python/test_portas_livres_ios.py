"""As portas do registrador falso do build/ios/testar.sh (build/ios/portas_livres.py)."""
import pathlib
import socket
import subprocess
import sys
import unittest

RAIZ = pathlib.Path(__file__).resolve().parents[2]
SCRIPT = RAIZ / "build" / "ios" / "portas_livres.py"


class PortasLivresTest(unittest.TestCase):
    def test_two_different_ports_free_for_tcp_and_udp(self):
        saida = subprocess.run([sys.executable, "-I", str(SCRIPT)], capture_output=True, text=True, check=True)
        sip, controle = (int(p) for p in saida.stdout.split())
        self.assertNotEqual(sip, controle)
        for porta in (sip, controle):
            for tipo in (socket.SOCK_STREAM, socket.SOCK_DGRAM):
                with socket.socket(socket.AF_INET, tipo) as s:
                    s.bind(("127.0.0.1", porta))


if __name__ == "__main__":
    unittest.main()
