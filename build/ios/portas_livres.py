"""Duas portas livres no 127.0.0.1, cada uma no TCP e no UDP ao mesmo tempo: a do registrador falso e a de controle
dele (o build/ios/testar.sh). Imprime as duas, separadas por um espaço."""
import socket


def livre():
    # Livre no TCP e no UDP ao mesmo tempo (o registrador usa os dois).
    while True:
        tcp = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        tcp.bind(("127.0.0.1", 0))
        porta = tcp.getsockname()[1]
        udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            udp.bind(("127.0.0.1", porta))
            return porta
        except OSError:
            pass
        finally:
            udp.close()
            tcp.close()


sip = livre()
controle = livre()
while controle == sip:
    controle = livre()
print(sip, controle)
