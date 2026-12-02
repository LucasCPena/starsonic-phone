"""Testes do chat falso (fake_chat.py), por HTTP: o servidor sobe no 127.0.0.1, numa porta livre, e os testes falam com
ele como o app e como o LocationFlowTest (http.client: nenhum proxy no caminho). Rodar da raiz do repositório:
python3 -m unittest tests/smoke/test_fake_chat.py"""
import http.client
import json
import pathlib
import sys
import unittest
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import fake_chat  # noqa: E402

CODIGO = "STAR-TEST-0001"
POSICAO = {"lat": -23.5505, "lon": -46.6333, "precisao": 12, "idadeMs": 3000}
LIGAR = "/api/v1/computadores"
ENTRAR = "/api/v1/pessoas/eu"
CONSULTA = "/api/v1/localizacao"
MANDAR = "/api/v1/localizacao/posicao"
TURNO = {"inicio": "08:00", "fim": "18:00"}


class FakeChatTest(unittest.TestCase):
    def setUp(self):
        self.linhas = []
        self.server = fake_chat.start_server("127.0.0.1", 0, log=self.linhas.append)
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        self.porta = self.server.server_address[1]

    def pedir(self, metodo, rota, corpo=None, chave=None):
        """(status, o corpo da resposta lido como JSON, ou None sem corpo). [corpo]: um valor (vai em JSON) ou bytes."""
        conexao = http.client.HTTPConnection("127.0.0.1", self.porta, timeout=5)
        try:
            cabecalhos = {}
            if chave is not None:
                cabecalhos["Authorization"] = "Bearer " + chave
            dados = None
            if corpo is not None:
                dados = corpo if isinstance(corpo, bytes) else json.dumps(corpo).encode("utf-8")
                cabecalhos["Content-Type"] = "application/json"
            conexao.request(metodo, rota, body=dados, headers=cabecalhos)
            resposta = conexao.getresponse()
            texto = resposta.read()
            return resposta.status, (json.loads(texto.decode("utf-8")) if texto else None)
        finally:
            conexao.close()

    def ligar(self, codigo=CODIGO, tipo="celular"):
        return self.pedir("POST", LIGAR, {"codigo": codigo, "computador": "Celular de teste", "tipo": tipo})

    def entrar(self, chave, ramal="2001", nome="Bruno Lima"):
        return self.pedir("POST", ENTRAR, {"ramal": ramal, "nome": nome}, chave)

    def ligado(self, tipo="celular", entra=True):
        """A chave de um aparelho ligado ao chat (que entrou como o ramal 2001, com [entra])."""
        status, corpo = self.ligar(tipo=tipo)
        self.assertEqual(status, 201)
        if entra:
            self.assertEqual(self.entrar(corpo["chave"])[0], 200)
        return corpo["chave"]

    def controle(self, **campos):
        self.assertEqual(self.pedir("POST", "/controle", campos), (204, None))

    def registro(self):
        status, corpo = self.pedir("GET", "/controle")
        self.assertEqual(status, 200)
        return corpo

    def test_liga_e_entra(self):
        status, corpo = self.ligar()
        self.assertEqual(status, 201)
        self.assertRegex(corpo["chave"], r"^[A-Za-z0-9_-]{43}$")
        self.assertEqual(corpo["empresa"], {"nome": "ACME Comércio Ltda"})
        # O código vale como o servidor o confere (sem diferença de maiúsculas, espaços e hífens); cada ligação, uma
        # chave.
        status, outro = self.ligar(" star test 0001 ")
        self.assertEqual(status, 201)
        self.assertNotEqual(outro["chave"], corpo["chave"])
        self.assertEqual(self.ligar("STAR-TEST-0002"), (404, {"erro": "codigo"}))
        # Sem a chave, ou com uma que o chat não deu, as outras rotas recusam.
        for chave in (None, "chave-inventada"):
            with self.subTest(chave=chave):
                self.assertEqual(self.entrar(chave), (401, {"erro": "chave"}))
                self.assertEqual(self.pedir("GET", CONSULTA, chave=chave), (401, {"erro": "chave"}))
                self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (401, {"erro": "chave"}))
        # Com a chave, o aparelho entra como a pessoa do ramal, e a consulta traz o estado do controle (o padrão).
        status, entrada = self.entrar(corpo["chave"])
        self.assertEqual(status, 200)
        pessoa = entrada["pessoa"]
        self.assertIsInstance(pessoa["id"], int)
        self.assertEqual({k: pessoa[k] for k in ("ramal", "nome", "saiu")},
                         {"ramal": "2001", "nome": "Bruno Lima", "saiu": False})
        self.assertEqual(self.pedir("GET", CONSULTA, chave=corpo["chave"]), (200, {
            "ligada": True,
            "expediente": {"fuso": "America/Sao_Paulo", "dias": [None, TURNO, TURNO, TURNO, TURNO, TURNO, None]},
            "dentro": True, "muda": None, "manda": True, "pausada": False, "mostraMapa": False,
            "creditoMapa": "© OpenStreetMap",
        }))
        # Um ramal ou um nome fora da regra (seção 3) diz o campo.
        self.assertEqual(self.entrar(corpo["chave"], ramal="20 01"), (400, {"erro": "invalido", "campo": "ramal"}))
        self.assertEqual(self.entrar(corpo["chave"], nome=" "), (400, {"erro": "invalido", "campo": "nome"}))

    def test_guarda_os_puts(self):
        chave = self.ligado()
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (204, None))
        registro = self.registro()
        self.assertEqual(registro["puts"], [POSICAO])
        self.assertEqual(registro["pedidos"], [
            "POST " + LIGAR + " 201", "POST " + ENTRAR + " 200", "PUT " + MANDAR + " 204"])
        # O controle troca a resposta dos PUTs daqui em diante; a pausa vale também na consulta.
        self.controle(pausada=True, put="409 pausada")
        sem = {"semLocalizacao": True}
        self.assertEqual(self.pedir("PUT", MANDAR, sem, chave), (409, {"erro": "pausada"}))
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (409, {"erro": "pausada"}))
        self.assertTrue(self.pedir("GET", CONSULTA, chave=chave)[1]["pausada"])
        registro = self.registro()
        self.assertEqual(registro["puts"], [POSICAO, sem, POSICAO])
        self.assertEqual(registro["pedidos"][-3:], ["PUT " + MANDAR + " 409", "PUT " + MANDAR + " 409",
                                                    "GET " + CONSULTA + " 200"])
        self.assertEqual(registro["estado"]["put"], "409 pausada")
        # O zerar volta ao começo: o estado padrão, sem PUTs, sem pedidos e sem as chaves dadas.
        self.controle(zerar=True)
        self.assertEqual(self.registro(), {"estado": {"ligada": True, "dentro": True, "manda": True, "pausada": False,
                                                      "muda": None, "put": "204"}, "puts": [], "pedidos": []})
        self.assertEqual(self.pedir("GET", CONSULTA, chave=chave), (401, {"erro": "chave"}))

    def test_confere_o_put(self):
        # Ninguém entrou no aparelho: 409 pessoa, e a consulta diz manda e pausada falsos.
        chave = self.ligado(entra=False)
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (409, {"erro": "pessoa"}))
        estado = self.pedir("GET", CONSULTA, chave=chave)[1]
        self.assertEqual((estado["manda"], estado["pausada"]), (False, False))
        # Um aparelho ligado como computador não manda posição.
        computador = self.ligado(tipo="computador")
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, computador), (403, {"erro": "proibido"}))
        # O corpo: um campo faltando ou fora do limite diz qual; um corpo que não dá para ler, não.
        self.assertEqual(self.entrar(chave)[0], 200)
        for campo, valor in (("lat", 90.5), ("lon", -180.5), ("precisao", -1), ("idadeMs", 600001), ("idadeMs", None)):
            with self.subTest(campo=campo, valor=valor):
                corpo = dict(POSICAO)
                if valor is None:
                    del corpo[campo]
                else:
                    corpo[campo] = valor
                self.assertEqual(self.pedir("PUT", MANDAR, corpo, chave), (400, {"erro": "invalido", "campo": campo}))
        for corpo in (b"nao e json", [POSICAO], dict(POSICAO, lat="x"), {"semLocalizacao": "sim"}):
            with self.subTest(corpo=corpo):
                self.assertEqual(self.pedir("PUT", MANDAR, corpo, chave), (400, {"erro": "invalido"}))
        # Sem localização, os outros campos não contam, nem fora do limite.
        self.assertEqual(self.pedir("PUT", MANDAR, {"semLocalizacao": True, "lat": 999}, chave), (204, None))
        # Os PUTs com uma chave que vale ficam guardados, também os recusados.
        self.assertEqual(len(self.registro()["puts"]), 12)

    def test_o_controle_muda_a_consulta(self):
        chave = self.ligado()
        self.controle(dentro=False, muda=1793790000000, manda=False)
        estado = self.pedir("GET", CONSULTA, chave=chave)[1]
        self.assertEqual((estado["dentro"], estado["muda"], estado["manda"]), (False, 1793790000000, False))
        # Com a localização desligada: sem expediente, fora dele e sem muda (protocolo 13).
        self.controle(ligada=False, dentro=True)
        estado = self.pedir("GET", CONSULTA, chave=chave)[1]
        self.assertEqual((estado["ligada"], estado["expediente"], estado["dentro"], estado["muda"]),
                         (False, None, False, None))
        # O PUT responde o mesmo estado, na ordem do protocolo 13, também ao semLocalizacao: o primeiro que vale de
        # desligada, naoManda, pausada e foraDoExpediente. As conferências do corpo vêm antes.
        self.controle(manda=False, pausada=True, dentro=False)
        for mudanca, erro in (({}, "desligada"), ({"ligada": True}, "naoManda"), ({"manda": True}, "pausada"),
                              ({"pausada": False}, "foraDoExpediente")):
            self.controle(**mudanca)
            for corpo in (POSICAO, {"semLocalizacao": True}):
                with self.subTest(erro=erro, corpo=corpo):
                    self.assertEqual(self.pedir("PUT", MANDAR, corpo, chave), (409, {"erro": erro}))
        self.assertEqual(self.pedir("PUT", MANDAR, dict(POSICAO, lat=91), chave),
                         (400, {"erro": "invalido", "campo": "lat"}))
        # Com o estado em ordem, vale o put do controle: o 409 pausada que só o PUT conhece.
        self.controle(dentro=True)
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (204, None))
        self.controle(put="409 pausada")
        self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (409, {"erro": "pausada"}))
        self.assertFalse(self.pedir("GET", CONSULTA, chave=chave)[1]["pausada"])
        # O que o controle não conhece, ou fora do tipo, volta com o campo, e nada muda.
        for campos, campo in (({"put": "500"}, "put"), ({"ligada": "sim"}, "ligada"), ({"muda": "amanhã"}, "muda"),
                              ({"outro": 1}, "outro"), ({"pausada": True, "zerar": 1}, "zerar")):
            with self.subTest(campos=campos):
                self.assertEqual(self.pedir("POST", "/controle", campos), (400, {"erro": "invalido", "campo": campo}))
        self.assertFalse(self.registro()["estado"]["pausada"])
        self.assertEqual(self.pedir("POST", "/controle", b"[]"), (400, {"erro": "invalido"}))
        self.assertEqual(self.pedir("GET", "/api/v1/outra", chave=chave), (404, {"erro": "naoEncontrado"}))

    def test_o_registro_tem_so_rota_e_status(self):
        chave = self.ligado()
        self.pedir("PUT", MANDAR, POSICAO, chave)
        self.controle(pausada=False)
        self.registro()   # o GET do controle é a espera do teste, várias vezes por segundo: fica de fora do registro
        self.pedir("GET", "/outra/rota?lat=-23.5505")
        # Um erro do chat falso responde 500 e escreve só o tipo dele e onde foi.
        with mock.patch.object(self.server.chat, "handle", side_effect=RuntimeError("-23.5505")):
            self.assertEqual(self.pedir("PUT", MANDAR, POSICAO, chave), (500, {"erro": "servidor"}))
        self.assertEqual(self.linhas[:6], ["POST " + LIGAR + " 201", "POST " + ENTRAR + " 200",
                                           "PUT " + MANDAR + " 204", "POST /controle 204", "GET ? 404",
                                           "PUT " + MANDAR + " 500"])
        self.assertEqual(len(self.linhas), 7)
        self.assertRegex(self.linhas[6], r"^erro: RuntimeError \(fake_chat\.py, linha \d+\)$")
        # Um erro fora da resposta (a conexão que caiu no meio do pedido) também: sem o endereço de quem pediu.
        try:
            raise ConnectionResetError("-23.5505")
        except ConnectionResetError:
            self.server.handle_error(None, ("10.0.2.15", 40000))
        self.assertRegex(self.linhas[7], r"^erro: ConnectionResetError \(test_fake_chat\.py, linha \d+\)$")
        texto = "\n".join(self.linhas)
        self.assertNotIn(chave, texto)
        self.assertNotIn("23.55", texto)


if __name__ == "__main__":
    unittest.main()
