#!/usr/bin/env python3
"""O chat falso do teste da localização no emulador (LocationFlowTest): as quatro rotas que o celular usa no protocolo
do chat (docs/chat-protocolo.md, seções 2, 5 e 13) e uma rota de controle para o teste. Só a biblioteca padrão do
Python 3; o CI o roda com python3 -I.

Só dados inventados: o código STAR-TEST-0001 e a empresa ACME Comércio Ltda. Nada daqui escreve uma posição, uma chave
ou um corpo de pedido: a saída tem a linha de pronto e, de cada pedido (menos o GET do controle, a espera do teste), só
o método, a rota e o status (uma rota que o chat falso não conhece sai como "?"); um erro do próprio chat falso responde
500 e escreve só o tipo dele e a linha.

As rotas do celular (JSON em UTF-8; a chave vai no cabeçalho Authorization: Bearer <chave>):
- POST /api/v1/computadores, sem chave: {"codigo", "computador", "tipo"}. O código STAR-TEST-0001 (sem diferença de
  maiúsculas, espaços e hífens, como o servidor confere) -> 201 {"chave": <43 caracteres base64url, uma nova a cada
  vez>, "empresa": {"nome": "ACME Comércio Ltda"}}; outro código -> 404 codigo; o computador (1 a 64 caracteres, sem os
  de controle) ou o tipo (computador, celular ou null) fora da regra -> 400 invalido, com o campo.
- POST /api/v1/pessoas/eu: {"ramal", "nome"}, com as regras da seção 3 do protocolo -> 200 {"pessoa": <Pessoa>}; o
  aparelho passa a agir como essa pessoa.
- GET /api/v1/localizacao -> 200 com o estado do controle (abaixo) e o expediente padrão do servidor (de segunda a
  sexta, das 08:00 às 18:00). Sem pessoa no aparelho, manda e pausada são falsos; com a localização desligada,
  expediente e muda são null e dentro é falso. Quem diz se é expediente é o dentro do controle, nunca o relógio.
- PUT /api/v1/localizacao/posicao, na ordem do protocolo 13: 409 pessoa (ninguém entrou no aparelho); 403 proibido (o
  aparelho não é um celular); 400 invalido (sem campo: um corpo que não dá para ler ou um campo do tipo errado; com o
  campo: lat, lon, precisao ou idadeMs faltando ou fora do limite, o que o "semLocalizacao": true dispensa); o estado
  do controle, também com o semLocalizacao: 409 desligada, 409 naoManda, 409 pausada e 409 foraDoExpediente (pelo
  dentro: o idadeMs não conta); e, passando por tudo, a resposta que o controle escolheu (204 ou 409 pausada). O corpo
  de cada PUT com uma chave que vale fica guardado.
- As três últimas, sem a chave ou com uma que o chat falso não deu -> 401 chave. Outra rota -> 404 naoEncontrado; um
  corpo de mais de 64 KiB -> 413 grande.

A rota de controle /controle, sem chave:
- POST {"zerar", "ligada", "dentro", "manda", "pausada", "muda", "put"} (todos opcionais) -> 204. O zerar (true) vem
  primeiro e volta ao começo: o estado padrão (ligada, dentro e manda verdadeiros, pausada falso, muda null e put
  "204"), sem as chaves dadas, os PUTs e os pedidos. Cada outro campo presente muda só ele. O ligada, o dentro, o manda
  e o pausada valem na consulta e no PUT, como no servidor, e o muda só na consulta; o put é a resposta, daqui em
  diante, dos PUTs que passam pelo estado: "204" ou "409 pausada" (uma pausa que só o PUT conhece). Um campo
  desconhecido ou de outro tipo -> 400 invalido, com o campo, e nada muda.
- GET -> 200 {"estado": {...}, "puts": [<o corpo de cada PUT, na ordem>], "pedidos": ["<método> <rota> <status>"...]};
  os pedidos são os das rotas do celular, também os recusados (os do controle ficam de fora).

Uso: fake_chat.py [--host 127.0.0.1] [--port 8090]
"""
import argparse
import http.server
import json
import os
import secrets
import sys
import threading
import traceback
import unicodedata
import urllib.parse

CODIGO = "STARTEST0001"   # o STAR-TEST-0001 como o servidor o confere: em maiúsculas, sem espaços nem hífens
EMPRESA = "ACME Comércio Ltda"
# O expediente da primeira vez que a empresa liga a localização (protocolo 13); o índice 0 dos dias é o domingo.
EXPEDIENTE = {"fuso": "America/Sao_Paulo", "dias": [None] + [{"inicio": "08:00", "fim": "18:00"}] * 5 + [None]}
CREDITO_DO_MAPA = "© OpenStreetMap"
PADRAO = {"ligada": True, "dentro": True, "manda": True, "pausada": False, "muda": None, "put": "204"}
RESPOSTAS_DO_PUT = {"204": (204, None), "409 pausada": (409, {"erro": "pausada"})}
LIMITES = (("lat", -90, 90), ("lon", -180, 180), ("precisao", 0, 100000), ("idadeMs", 0, 600000))
CORPO_MAXIMO = 64 * 1024
TEXTO_GUARDADO = 200   # de um corpo de PUT que não é um objeto JSON, só o começo fica guardado

LIGAR = "/api/v1/computadores"
ENTRAR = "/api/v1/pessoas/eu"
CONSULTA = "/api/v1/localizacao"
MANDAR = "/api/v1/localizacao/posicao"
CONTROLE = "/controle"
ROTAS = (LIGAR, ENTRAR, CONSULTA, MANDAR, CONTROLE)


def _erro(status, codigo, campo=None):
    corpo = {"erro": codigo}
    if campo is not None:
        corpo["campo"] = campo
    return status, corpo


def _objeto(corpo):
    """O corpo lido como um objeto JSON, ou None (vazio, fora do UTF-8, fora do JSON ou outro valor)."""
    try:
        dados = json.loads(corpo.decode("utf-8"))
    except ValueError:   # o UnicodeDecodeError e o JSONDecodeError são ValueError
        return None
    return dados if isinstance(dados, dict) else None


def _numero(valor):
    return isinstance(valor, (int, float)) and not isinstance(valor, bool)


def _texto_valido(valor, maximo):
    """Um texto que, sem os espaços das pontas, tem de 1 a [maximo] caracteres e nenhum de controle."""
    if not isinstance(valor, str):
        return False
    texto = valor.strip()
    return 1 <= len(texto) <= maximo and not any(unicodedata.category(c) == "Cc" for c in texto)


def _tipos_validos(dados):
    """Os campos do PUT que vieram têm o tipo do protocolo (um tipo errado é um corpo que não dá para ler)."""
    sem = dados.get("semLocalizacao")
    if sem is not None and not isinstance(sem, bool):
        return False
    return all(dados.get(campo) is None or _numero(dados.get(campo)) for campo, _, _ in LIMITES)


def _controle_valido(campo, valor):
    if campo in ("zerar", "ligada", "dentro", "manda", "pausada"):
        return isinstance(valor, bool)
    if campo == "muda":
        return valor is None or (isinstance(valor, int) and not isinstance(valor, bool))
    if campo == "put":
        return isinstance(valor, str) and valor in RESPOSTAS_DO_PUT
    return False


class FakeChat:
    """O estado do chat falso e as respostas. Os pedidos chegam das threads do servidor, um de cada vez (a trava)."""

    def __init__(self):
        self._lock = threading.Lock()
        self._zerar()

    def _zerar(self):
        self.estado = dict(PADRAO)
        self.aparelhos = {}   # chave -> {"tipo": "celular" ou "computador", "pessoa": <Pessoa> ou None}
        self.pessoas = {}     # ramal -> id
        self.puts = []
        self.pedidos = []

    def handle(self, metodo, rota, autorizacao, corpo):
        """A resposta a um pedido: (status, o objeto JSON da resposta ou None, sem corpo)."""
        with self._lock:
            if rota == CONTROLE:
                return self._controle(metodo, corpo)
            status, resposta = self._api(metodo, rota, autorizacao, corpo)
            self.pedidos.append("%s %s %d" % (metodo, rota if rota in ROTAS else "?", status))
            return status, resposta

    def _api(self, metodo, rota, autorizacao, corpo):
        if (metodo, rota) == ("POST", LIGAR):
            return self._ligar(corpo)
        if (metodo, rota) not in (("POST", ENTRAR), ("GET", CONSULTA), ("PUT", MANDAR)):
            return _erro(404, "naoEncontrado")
        chave = autorizacao[len("Bearer "):].strip() if (autorizacao or "").startswith("Bearer ") else None
        aparelho = self.aparelhos.get(chave)
        if aparelho is None:
            return _erro(401, "chave")
        if rota == ENTRAR:
            return self._entrar(aparelho, corpo)
        if rota == CONSULTA:
            return 200, self._consulta(aparelho)
        return self._mandar(aparelho, corpo)

    def _ligar(self, corpo):
        dados = _objeto(corpo)
        if dados is None:
            return _erro(400, "invalido")
        if not _texto_valido(dados.get("computador"), 64):
            return _erro(400, "invalido", "computador")
        tipo = dados.get("tipo")
        if tipo not in (None, "computador", "celular"):
            return _erro(400, "invalido", "tipo")
        codigo = dados.get("codigo")
        if not isinstance(codigo, str):
            return _erro(400, "invalido", "codigo")
        if codigo.upper().replace(" ", "").replace("-", "") != CODIGO:
            return _erro(404, "codigo")
        chave = secrets.token_urlsafe(32)   # 43 caracteres base64url, como a do servidor
        self.aparelhos[chave] = {"tipo": tipo or "computador", "pessoa": None}
        return 201, {"chave": chave, "empresa": {"nome": EMPRESA}}

    def _entrar(self, aparelho, corpo):
        dados = _objeto(corpo)
        if dados is None:
            return _erro(400, "invalido")
        ramal = dados.get("ramal")
        if not _texto_valido(ramal, 32) or any(c in " \t@:" for c in ramal.strip()):
            return _erro(400, "invalido", "ramal")
        nome = dados.get("nome")
        if not _texto_valido(nome, 80):
            return _erro(400, "invalido", "nome")
        ramal = ramal.strip()
        identificador = self.pessoas.setdefault(ramal, len(self.pessoas) + 1)
        aparelho["pessoa"] = {"id": identificador, "ramal": ramal, "nome": nome.strip(), "saiu": False}
        return 200, {"pessoa": aparelho["pessoa"]}

    def _consulta(self, aparelho):
        estado = self.estado
        ligada = estado["ligada"]
        com_pessoa = aparelho["pessoa"] is not None
        return {
            "ligada": ligada,
            "expediente": EXPEDIENTE if ligada else None,
            "dentro": ligada and estado["dentro"],
            "muda": estado["muda"] if ligada else None,
            "manda": com_pessoa and estado["manda"],
            "pausada": com_pessoa and estado["pausada"],
            "mostraMapa": False,
            "creditoMapa": CREDITO_DO_MAPA,
        }

    def _mandar(self, aparelho, corpo):
        dados = _objeto(corpo)
        self.puts.append(dados if dados is not None else corpo.decode("utf-8", "replace")[:TEXTO_GUARDADO])
        if aparelho["pessoa"] is None:
            return _erro(409, "pessoa")
        if aparelho["tipo"] != "celular":
            return _erro(403, "proibido")
        if dados is None or not _tipos_validos(dados):
            return _erro(400, "invalido")
        if dados.get("semLocalizacao") is not True:
            for campo, menor, maior in LIMITES:
                valor = dados.get(campo)
                if valor is None or not menor <= valor <= maior:   # um NaN também cai aqui
                    return _erro(400, "invalido", campo)
        # O estado do controle, na ordem do protocolo 13, também com o semLocalizacao: o PUT responde o que a consulta
        # diz. Passando por ele, vale o put do controle.
        estado = self.estado
        if not estado["ligada"]:
            return _erro(409, "desligada")
        if not estado["manda"]:
            return _erro(409, "naoManda")
        if estado["pausada"]:
            return _erro(409, "pausada")
        if not estado["dentro"]:
            return _erro(409, "foraDoExpediente")
        return RESPOSTAS_DO_PUT[estado["put"]]

    def _controle(self, metodo, corpo):
        if metodo == "GET":
            return 200, {"estado": dict(self.estado), "puts": list(self.puts), "pedidos": list(self.pedidos)}
        if metodo != "POST":
            return _erro(404, "naoEncontrado")
        dados = _objeto(corpo)
        if dados is None:
            return _erro(400, "invalido")
        for campo, valor in dados.items():
            if not _controle_valido(campo, valor):
                return _erro(400, "invalido", campo)
        if dados.get("zerar"):
            self._zerar()
        for campo, valor in dados.items():
            if campo != "zerar":
                self.estado[campo] = valor
        return 204, None


def _onde(erro):
    """O tipo do erro e a última linha deste arquivo por onde ele passou (a mensagem fica de fora)."""
    linhas = traceback.extract_tb(erro.__traceback__)
    daqui = [linha for linha in linhas if os.path.basename(linha.filename) == os.path.basename(__file__)]
    linha = (daqui or linhas)[-1]
    return "%s (%s, linha %d)" % (type(erro).__name__, os.path.basename(linha.filename), linha.lineno)


class _Handler(http.server.BaseHTTPRequestHandler):
    """Um pedido por conexão (o HTTP/1.0 padrão): o corpo, a resposta do FakeChat e as linhas do registro."""

    def do_GET(self):
        self._serve()

    def do_POST(self):
        self._serve()

    def do_PUT(self):
        self._serve()

    def do_DELETE(self):
        self._serve()

    def _serve(self):
        rota = urllib.parse.urlsplit(self.path).path
        falha = None
        try:
            tamanho = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            tamanho = -1
        if tamanho < 0:
            status, resposta = _erro(400, "invalido")
        elif tamanho > CORPO_MAXIMO:
            status, resposta = _erro(413, "grande")
        else:
            corpo = self.rfile.read(tamanho) if tamanho else b""
            try:
                status, resposta = self.server.chat.handle(self.command, rota, self.headers.get("Authorization"), corpo)
            except Exception as e:   # o pedido recebe 500; o chat falso continua
                status, resposta = _erro(500, "servidor")
                falha = e
        # O registro vem antes da resposta: quem recebe a resposta já acha a linha dela. O GET do controle fica de fora:
        # é a espera do teste, várias vezes por segundo.
        if (self.command, rota) != ("GET", CONTROLE):
            self.server.log("%s %s %d" % (self.command, rota if rota in ROTAS else "?", status))
        if falha is not None:
            self.server.log("erro: " + _onde(falha))
        self._answer(status, resposta)

    def _answer(self, status, resposta):
        self.send_response(status)
        if resposta is None:
            self.end_headers()
            return
        dados = json.dumps(resposta, ensure_ascii=False).encode("utf-8")
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(dados)))
        self.end_headers()
        self.wfile.write(dados)

    def log_message(self, format, *args):
        """Sem o registro padrão (ele traz o endereço e a linha inteira do pedido): só o do servidor."""


class _Server(http.server.ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, log):
        super().__init__(address, _Handler)
        self.chat = FakeChat()
        self.log = log or (lambda line: None)

    def handle_error(self, request, client_address):
        """Um erro fora da resposta (a conexão que caiu no meio do pedido): como o de um pedido, só o tipo e a linha (o
        padrão escreveria o endereço de quem pediu e o traceback inteiro)."""
        self.log("erro: " + _onde(sys.exc_info()[1]))


def start_server(host, port, log=None):
    """O chat falso numa thread. Devolve o servidor (server_address traz a porta; a 0 deixa o sistema escolher). [log]
    recebe cada linha do registro; sem ele, nada é escrito."""
    server = _Server((host, port), log)
    # poll_interval curto: o shutdown() espera por ele, e os testes sobem e derrubam o servidor o tempo todo.
    threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
    return server


def main(argv):
    parser = argparse.ArgumentParser(description="Chat falso para o teste da localização no emulador.")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8090)
    args = parser.parse_args(argv)
    lock = threading.Lock()

    def log(line):
        with lock:
            sys.stdout.write(line + "\n")
            sys.stdout.flush()

    server = _Server((args.host, args.port), log)
    log("chat falso em %s:%d" % (args.host, args.port))
    server.serve_forever()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
