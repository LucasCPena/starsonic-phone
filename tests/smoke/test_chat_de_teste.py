"""Testes do chat de teste (chat_de_teste.py): o achar do csrf e do código em páginas de exemplo (o HTML das páginas de
administração do chat-servidor), a entrada e a empresa contra uma administração falsa, o código gravado só para o dono,
e os erros, que nunca trazem a senha. O programa do chat de mentira é um script com #! e o bit de execução (estes testes
rodam no Linux, aqui e no GitHub), e nenhum pedido sai do 127.0.0.1. Rodar da raiz do repositório:
python3 -m unittest tests/smoke/test_chat_de_teste.py"""
import contextlib
import http.client
import http.server
import io
import os
import pathlib
import socket
import stat
import sys
import tempfile
import threading
import unittest
import urllib.parse
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import chat_de_teste  # noqa: E402

# O navegador de verdade, para os testes que o apontam para a administração falsa.
NAVEGADOR = chat_de_teste.Navegador

CODIGO = "STAR-7KQ4-9XWP"
TOKEN_DA_ENTRADA = "ZW50cmFkYS1kby10ZXN0ZS0wMTIzNDU2Nzg5YWJjZGVm"
TOKEN_DA_SESSAO = "c2Vzc2FvLWRvLXRlc3RlLTAxMjM0NTY3ODlhYmNkZWZn"
SESSAO = "Y29va2llLWRhLXNlc3Nhby0wMTIzNDU2Nzg5YWJjZGVm"

# Os trechos das páginas (os de chat-servidor/internal/admin/paginas, como o servidor os manda).
ENTRAR = """<section class="cartao entrada-cartao" aria-labelledby="entrar-titulo">
  <h1 class="titulo" id="entrar-titulo">Entrar</h1>
  <form method="post" action="/admin/entrar" class="pilha">
    <input type="hidden" name="csrf" value="{csrf}">
    <label class="rotulo-campo" for="usuario">Usuário</label>
    <input class="entrada" id="usuario" name="usuario" value="" required autofocus autocomplete="username">
    <label class="rotulo-campo" for="senha">Senha</label>
    <input class="entrada" id="senha" name="senha" type="password" required autocomplete="current-password">
    <button type="submit" class="botao botao-acao botao-largo">Entrar</button>
  </form>
</section>"""
NOVA = """<h1 class="titulo">Nova empresa</h1>
<section class="cartao formulario">
  <form method="post" action="/admin/empresas" class="pilha">
    <input type="hidden" name="csrf" value="{csrf}">
    <label class="rotulo-campo" for="nome">Nome da empresa</label>
    <input class="entrada" id="nome" name="nome" value="" maxlength="80" required autofocus autocomplete="off">
  </form>
</section>"""
EMPRESA = """<div class="cabeca">
  <h1 class="titulo">ACME Comércio Ltda</h1>
  <span class="resumo">Nenhuma pessoa no chat</span>
</div>
<section class="cartao codigo-cartao" aria-labelledby="codigo-titulo">
  <div class="codigo-texto">
    <h2 class="rotulo" id="codigo-titulo">CÓDIGO DE ENTRADA</h2>
    <span class="codigo" id="codigo">{codigo}</span>
    <span class="ajuda">O técnico cola este código na área do administrador do app.</span>
  </div>
  <div class="botoes">
    <form method="post" action="/admin/empresas/7/codigo">
      <input type="hidden" name="csrf" value="{csrf}">
      <button type="submit" class="botao botao-secundario">Trocar o código</button>
    </form>
  </div>
</section>
<form method="post" action="/admin/empresas/7/localizacao">
  <input type="hidden" name="csrf" value="{csrf}">
  <input type="hidden" name="ligar" value="1">
</form>"""

# O cartão da lista de contatos da página da empresa (o de paginas/empresa.html): a linha da situação se atualiza.
LISTA = """<section class="cartao lista-cartao" aria-labelledby="lista-titulo">
  <h2 class="rotulo" id="lista-titulo">LISTA DE CONTATOS</h2>
  <form class="lista-form" method="post" action="/admin/empresas/7/planilha">
    <input type="hidden" name="csrf" value="{csrf}">
    <input class="campo campo-largo" type="text" inputmode="url" name="link" value="{link}">
    <button type="submit" class="botao botao-primario">Salvar</button>
  </form>
  <p class="ajuda situacao-lista" data-ao-vivo="lista" role="status">
    {situacao}
  </p>
</section>"""

PLANILHA_LIDA = '<span class="linha-estado">Atualizada às 14:32 · 3 contatos</span>'
PLANILHA_FECHADA = ('<span class="linha-estado">Não consegui abrir o link. Confira se a planilha está compartilhada para '
                    'qualquer pessoa com o link.</span>')


class _Administracao:
    """A administração falsa do chat, com as rotas que o chat_de_teste usa, no 127.0.0.1, numa porta livre: a entrada
    vale com o csrf do cookie "entrada" e, com [aceita], qualquer senha (ela fica guardada); as páginas de dentro pedem
    o cookie da sessão, e os POSTs dela, o csrf da sessão. Cada formulário recebido fica em [formularios]."""

    def __init__(self, aceita=True, le_a_planilha=True, recusa_a_planilha=False, recusa_a_atualizacao=False):
        self.aceita = aceita
        self.recusa_a_atualizacao = recusa_a_atualizacao   # o "Atualizar agora" responde 500
        self.le_a_planilha = le_a_planilha   # sem ele, a leitura falha, como a de um link fechado
        self.formularios = []
        self.recusa_a_planilha = recusa_a_planilha   # o Salvar responde 400, como o de um link que não vale
        self.link = ""
        self.situacao = ""
        self.planilha_lida = None
        administracao = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                administracao._get(self)

            def do_POST(self):
                administracao._post(self)

            def log_message(self, format, *args):
                pass

        self.servidor = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.porta = self.servidor.server_address[1]
        threading.Thread(target=self.servidor.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()

    def fechar(self):
        self.servidor.shutdown()
        self.servidor.server_close()

    @staticmethod
    def _cookies(pedido):
        cookies = {}
        for par in (pedido.headers.get("Cookie") or "").split(";"):
            nome, _, valor = par.strip().partition("=")
            if nome:
                cookies[nome] = valor
        return cookies

    @staticmethod
    def _responder(pedido, status, pagina="", cabecalhos=()):
        corpo = pagina.encode("utf-8")
        pedido.send_response(status)
        for nome, valor in cabecalhos:
            pedido.send_header(nome, valor)
        pedido.send_header("Content-Type", "text/html; charset=utf-8")
        pedido.send_header("Content-Length", str(len(corpo)))
        pedido.end_headers()
        pedido.wfile.write(corpo)

    def _com_sessao(self, pedido):
        return self._cookies(pedido).get("sessao") == SESSAO

    def _get(self, pedido):
        if pedido.path == "/admin/entrar":
            self._responder(pedido, 200, ENTRAR.format(csrf=TOKEN_DA_ENTRADA),
                            [("Set-Cookie", "entrada=%s; Path=/admin; HttpOnly; SameSite=Strict" % TOKEN_DA_ENTRADA)])
        elif not self._com_sessao(pedido):
            self._responder(pedido, 303, cabecalhos=[("Location", "/admin/entrar")])
        elif pedido.path == "/admin/empresas/nova":
            self._responder(pedido, 200, NOVA.format(csrf=TOKEN_DA_SESSAO))
        elif pedido.path == "/admin/empresas/7":
            pagina = EMPRESA.format(codigo=CODIGO, csrf=TOKEN_DA_SESSAO) + LISTA.format(
                csrf=TOKEN_DA_SESSAO, link=self.link, situacao=self.situacao)
            self._responder(pedido, 200, pagina)
        else:
            self._responder(pedido, 404)

    def _post(self, pedido):
        tamanho = int(pedido.headers.get("Content-Length") or 0)
        campos = dict(urllib.parse.parse_qsl(pedido.rfile.read(tamanho).decode("ascii")))
        self.formularios.append((pedido.path, campos))
        if pedido.path == "/admin/entrar":
            certo = campos.get("csrf") == TOKEN_DA_ENTRADA == self._cookies(pedido).get("entrada")
            if not certo:
                self._responder(pedido, 403)
            elif not self.aceita or campos.get("usuario") != "teste" or not campos.get("senha"):
                self._responder(pedido, 401, ENTRAR.format(csrf=TOKEN_DA_ENTRADA))
            else:
                self._responder(pedido, 303, cabecalhos=[
                    ("Location", "/admin/"),
                    ("Set-Cookie", "sessao=%s; Path=/admin; HttpOnly; SameSite=Strict" % SESSAO),
                    ("Set-Cookie", "entrada=; Path=/admin; Max-Age=0"),
                ])
        elif not self._com_sessao(pedido) or campos.get("csrf") != TOKEN_DA_SESSAO:
            self._responder(pedido, 403)
        elif pedido.path == "/admin/empresas" and campos.get("nome"):
            self._responder(pedido, 303, cabecalhos=[("Location", "/admin/empresas/7")])
        elif pedido.path == "/admin/empresas/7/planilha" and campos.get("link"):
            if self.recusa_a_planilha:
                self._responder(pedido, 400)
                return
            self.link = campos["link"]
            self._ler_a_planilha()
            self._responder(pedido, 303, cabecalhos=[("Location", "/admin/empresas/7")])
        elif pedido.path == "/admin/empresas/7/planilha/atualizar":
            if self.recusa_a_atualizacao:
                self._responder(pedido, 500)
                return
            if self.link:   # sem lista, o chat não lê nada
                self._ler_a_planilha()   # lê a planilha que está no ar agora
            self._responder(pedido, 303, cabecalhos=[("Location", "/admin/empresas/7")])
        else:
            self._responder(pedido, 404)

    def _ler_a_planilha(self):
        """A leitura do chat: abre o link (no 127.0.0.1) e, se vier o CSV, a situação diz "· 3 contatos"."""
        if not self.le_a_planilha:
            self.situacao = PLANILHA_FECHADA
            return
        endereco = urllib.parse.urlsplit(self.link)
        conexao = http.client.HTTPConnection(endereco.hostname, endereco.port, timeout=10)
        try:
            conexao.request("GET", endereco.path)
            resposta = conexao.getresponse()
            corpo = resposta.read().decode("utf-8")
        finally:
            conexao.close()
        if resposta.status == 200:
            self.planilha_lida = corpo
            self.situacao = PLANILHA_LIDA
        else:
            self.situacao = PLANILHA_FECHADA

    def senha_recebida(self):
        return next(campos["senha"] for caminho, campos in self.formularios if caminho == "/admin/entrar")


def _porta_livre():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class _Processo:
    """O processo do chat que o subir_o_chat devolveria, para o main com a administração falsa: ele nunca sai."""

    def __init__(self):
        self.parado = False

    def poll(self):
        return None

    def terminate(self):
        self.parado = True

    def wait(self, timeout=None):
        return 0


class AcharTest(unittest.TestCase):
    def test_acha_o_csrf_das_paginas(self):
        self.assertEqual(chat_de_teste.achar_csrf(ENTRAR.format(csrf=TOKEN_DA_ENTRADA), "/admin/entrar"),
                         TOKEN_DA_ENTRADA)
        # A página da empresa tem um formulário em cada ação, todos com o mesmo csrf, o da sessão.
        pagina = EMPRESA.format(codigo=CODIGO, csrf=TOKEN_DA_SESSAO)
        self.assertEqual(chat_de_teste.achar_csrf(pagina, "/admin/empresas/7"), TOKEN_DA_SESSAO)

    def test_a_pagina_sem_o_csrf_diz_qual_e_nao_a_mostra(self):
        with self.assertRaises(chat_de_teste.ErroDoChat) as falha:
            chat_de_teste.achar_csrf("<p>Pedido recusado</p>", "/admin/empresas/nova")
        self.assertEqual(str(falha.exception), "a página /admin/empresas/nova veio sem o csrf")

    def test_acha_o_codigo_da_pagina_da_empresa(self):
        self.assertEqual(chat_de_teste.achar_codigo(EMPRESA.format(codigo=CODIGO, csrf=TOKEN_DA_SESSAO)), CODIGO)

    def test_a_pagina_sem_o_codigo(self):
        for pagina in (EMPRESA.format(codigo="", csrf=TOKEN_DA_SESSAO), EMPRESA.format(codigo="STAR-7KQ4", csrf="x")):
            with self.subTest(pagina=pagina[-120:]):
                with self.assertRaises(chat_de_teste.ErroDoChat) as falha:
                    chat_de_teste.achar_codigo(pagina)
                self.assertEqual(str(falha.exception), "a página da empresa não mostra o código")


class AdministracaoTest(unittest.TestCase):
    def administracao(self, **opcoes):
        administracao = _Administracao(**opcoes)
        self.addCleanup(administracao.fechar)
        return administracao

    def test_entra_e_cria_a_empresa(self):
        administracao = self.administracao()
        navegador = chat_de_teste.Navegador(administracao.porta)
        self.assertEqual(chat_de_teste.criar_a_empresa(navegador, "senha-sorteada-0123456789"), CODIGO)
        # A entrada levou o csrf do cookie "entrada", o administrador de teste e a senha; a empresa, o csrf da sessão e
        # o nome da empresa de teste.
        self.assertEqual(administracao.formularios, [
            ("/admin/entrar", {"csrf": TOKEN_DA_ENTRADA, "usuario": "teste", "senha": "senha-sorteada-0123456789"}),
            ("/admin/empresas", {"csrf": TOKEN_DA_SESSAO, "nome": "ACME Comércio Ltda"}),
        ])
        self.assertEqual(navegador.cookies, {"sessao": SESSAO})

    def test_a_entrada_recusada_nao_diz_a_senha(self):
        administracao = self.administracao(aceita=False)
        with self.assertRaises(chat_de_teste.ErroDoChat) as falha:
            chat_de_teste.criar_a_empresa(chat_de_teste.Navegador(administracao.porta), "senha-sorteada-0123456789")
        self.assertEqual(str(falha.exception), "a entrada na administração respondeu 401")
        self.assertEqual([caminho for caminho, _ in administracao.formularios], ["/admin/entrar"])


class PlanilhaNoArTest(unittest.TestCase):
    """O servidor da planilha que continua no ar (GET /contatos.csv e POST /trocar), aqui na mesma thread do teste,
    contra a administração falsa, com a sessão da administração já no navegador."""

    def setUp(self):
        self.administracao = _Administracao()
        self.addCleanup(self.administracao.fechar)
        self.navegador = chat_de_teste.Navegador(self.administracao.porta)
        chat_de_teste.criar_a_empresa(self.navegador, "senha-sorteada-0123456789")
        self.administracao.formularios.clear()
        self.porta = _porta_livre()
        self.servidor = chat_de_teste.servir_a_planilha(self.porta, self.navegador)
        self.administracao.link = "http://127.0.0.1:%d/contatos.csv" % self.porta   # a lista que a empresa já tem
        self.addCleanup(chat_de_teste.parar_a_planilha, self.servidor)

    def pedir(self, metodo, caminho):
        conexao = http.client.HTTPConnection("127.0.0.1", self.porta, timeout=10)
        try:
            conexao.request(metodo, caminho, body=b"" if metodo == "POST" else None)
            resposta = conexao.getresponse()
            return resposta.status, resposta.read().decode("utf-8")
        finally:
            conexao.close()

    def test_trocar_serve_a_planilha_nova_e_pede_a_leitura(self):
        self.assertEqual(self.pedir("GET", "/contatos.csv"), (200, chat_de_teste.CSV_DE_TESTE))
        self.assertEqual(self.pedir("POST", "/trocar"), (204, ""))
        self.assertEqual(self.pedir("GET", "/contatos.csv"), (200, chat_de_teste.CSV_TROCADO))
        self.assertEqual(chat_de_teste.CSV_TROCADO, chat_de_teste.CSV_DE_TESTE + "Diego Rocha;2008;\n")
        # O "Atualizar agora": o POST da página da empresa, com o csrf da página, e o chat leu a planilha nova.
        self.assertEqual(self.administracao.formularios,
                         [("/admin/empresas/7/planilha/atualizar", {"csrf": TOKEN_DA_SESSAO})])
        self.assertEqual(self.administracao.planilha_lida, chat_de_teste.CSV_TROCADO)

    def test_trocar_com_a_administracao_fora_responde_500(self):
        self.administracao.recusa_a_atualizacao = True
        self.assertEqual(self.pedir("POST", "/trocar"), (500, ""))
        saida, erros = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(saida), contextlib.redirect_stderr(erros):
            self.pedir("POST", "/trocar")
        for texto in (saida.getvalue(), erros.getvalue()):
            self.assertNotIn(SESSAO, texto)
            self.assertNotIn("contatos.csv", texto)

    def test_trocar_sem_a_sessao_responde_500(self):
        self.navegador.cookies.clear()
        self.assertEqual(self.pedir("POST", "/trocar"), (500, ""))

    def test_outro_caminho_404(self):
        for metodo, caminho in (("GET", "/trocar"), ("POST", "/contatos.csv"), ("GET", "/outro"), ("POST", "/")):
            with self.subTest(metodo=metodo, caminho=caminho):
                self.assertEqual(self.pedir(metodo, caminho), (404, ""))
        self.assertEqual(self.administracao.formularios, [])
        self.assertEqual(self.pedir("GET", "/contatos.csv"), (200, chat_de_teste.CSV_DE_TESTE))


class ProcessoDaPlanilhaTest(unittest.TestCase):
    """O processo próprio da planilha (subir_a_planilha): a sessão da administração entra pela entrada dele, e ele
    continua de pé sozinho."""

    def test_o_processo_recebe_a_sessao_pela_entrada_e_atende_o_trocar(self):
        administracao = _Administracao()
        self.addCleanup(administracao.fechar)
        navegador = chat_de_teste.Navegador(administracao.porta)
        chat_de_teste.criar_a_empresa(navegador, "senha-sorteada-0123456789")
        administracao.formularios.clear()
        porta = _porta_livre()
        administracao.link = "http://127.0.0.1:%d/contatos.csv" % porta   # a lista que a empresa já tem
        processo = chat_de_teste.subir_a_planilha(porta, navegador)
        self.addCleanup(lambda: (processo.kill(), processo.wait()))
        chat_de_teste.esperar_a_planilha(porta, processo)
        # Os argumentos do processo não levam a sessão (nem a administração, nem o csrf).
        argumentos = " ".join(psutil_argumentos(processo.pid))
        self.assertNotIn(SESSAO, argumentos)
        conexao = http.client.HTTPConnection("127.0.0.1", porta, timeout=10)
        conexao.request("POST", "/trocar", body=b"")
        self.assertEqual(conexao.getresponse().status, 204)
        conexao.close()
        self.assertEqual(administracao.formularios,
                         [("/admin/empresas/7/planilha/atualizar", {"csrf": TOKEN_DA_SESSAO})])
        self.assertEqual(os.getsid(processo.pid), processo.pid, "numa sessão própria")

    def test_a_porta_ocupada_diz_que_nao_abriu(self):
        with socket.socket() as ocupada:
            ocupada.bind(("127.0.0.1", 0))
            ocupada.listen(1)
            porta = ocupada.getsockname()[1]
            navegador = chat_de_teste.Navegador(_porta_livre())
            navegador.empresa = "/admin/empresas/7"
            processo = chat_de_teste.subir_a_planilha(porta, navegador)
            self.addCleanup(lambda: (processo.kill(), processo.wait()))
            with self.assertRaises(chat_de_teste.ErroDoChat) as falha:
                chat_de_teste.esperar_a_planilha(porta, processo)
        self.assertEqual(str(falha.exception), "o servidor da planilha saiu ao subir (status 1)")


def psutil_argumentos(pid):
    """Os argumentos do processo [pid] (do /proc, no Linux)."""
    with open("/proc/%d/cmdline" % pid, "rb") as arquivo:
        return arquivo.read().decode("utf-8", errors="replace").split("\0")


class GravarOCodigoTest(unittest.TestCase):
    def test_o_codigo_fica_so_para_o_dono(self):
        with tempfile.TemporaryDirectory() as pasta:
            arquivo = os.path.join(pasta, "chat-codigo.txt")
            for antes in (None, 0o644):
                with self.subTest(antes=antes):
                    if antes is not None:
                        os.chmod(arquivo, antes)
                    chat_de_teste.gravar_o_codigo(arquivo, CODIGO)
                    self.assertEqual(stat.S_IMODE(os.stat(arquivo).st_mode), 0o600)
                    with open(arquivo, encoding="ascii") as lido:
                        self.assertEqual(lido.read(), CODIGO + "\n")


class MainTest(unittest.TestCase):
    """O main inteiro, com o programa do chat de mentira: um script que guarda a entrada do admin-criar (a senha que o
    main sorteou, duas vezes) num arquivo, e que pode mostrá-la na saída dele, para os testes acharem um vazamento. A
    porta é uma livre do 127.0.0.1, onde ninguém escuta."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.pasta = tmp.name
        self.entrada = os.path.join(self.pasta, "entrada-do-admin-criar")
        self.codigo_em = os.path.join(self.pasta, "chat-codigo.txt")
        self.registro = os.path.join(self.pasta, "chat.log")
        self.pid = os.path.join(self.pasta, "pid")
        self.porta = _porta_livre()

    def programa(self, admin_criar, servir):
        """O programa de mentira: [admin_criar] e [servir] são os comandos do shell de cada subcomando."""
        caminho = os.path.join(self.pasta, "chat-de-mentira")
        with open(caminho, "w", encoding="ascii") as script:
            script.write('#!/bin/sh\nif [ "$1" = "admin-criar" ]; then\n  cat > "%s"\n  %s\nfi\n%s\n'
                         % (self.entrada, admin_criar, servir))
        os.chmod(caminho, 0o755)
        return caminho

    def rodar(self, programa):
        """(o código de saída do main, a saída dele, os erros dele)."""
        saida, erros = io.StringIO(), io.StringIO()
        argumentos = ["--bin", programa, "--dados", os.path.join(self.pasta, "dados"), "--porta", str(self.porta),
                      "--codigo-em", self.codigo_em, "--registro", self.registro]
        with contextlib.redirect_stdout(saida), contextlib.redirect_stderr(erros):
            codigo = chat_de_teste.main(argumentos)
        return codigo, saida.getvalue(), erros.getvalue()

    def senha(self):
        """A senha que o main sorteou, como o admin-criar a recebeu (a primeira linha)."""
        with open(self.entrada, encoding="ascii") as entrada:
            linhas = entrada.read().split("\n")
        self.assertEqual(linhas[0], linhas[1], "a senha vai duas vezes")
        self.assertGreaterEqual(len(linhas[0]), 12)
        return linhas[0]

    def test_tudo_certo_diz_so_o_endereco(self):
        administracao = _Administracao()
        self.addCleanup(administracao.fechar)
        processo = _Processo()
        with mock.patch.object(chat_de_teste, "Navegador", lambda porta: NAVEGADOR(administracao.porta)), \
                mock.patch.object(chat_de_teste, "subir_o_chat", return_value=processo):
            codigo, saida, erros = self.rodar(self.programa("exit 0", "exit 9"))
        self.assertEqual((codigo, saida, erros), (0, "chat de teste em 127.0.0.1:%d\n" % self.porta, ""))
        # A senha da entrada é a do admin-criar; o código foi só para o arquivo; o chat continua de pé.
        self.assertEqual(administracao.senha_recebida(), self.senha())
        with open(self.codigo_em, encoding="ascii") as lido:
            self.assertEqual(lido.read(), CODIGO + "\n")
        self.assertFalse(processo.parado)
        self.assertTrue(os.path.isdir(os.path.join(self.pasta, "dados")))

    def test_o_admin_criar_que_falha_nao_mostra_a_senha(self):
        codigo, saida, erros = self.rodar(self.programa('cat "%s"; cat "%s" >&2; exit 3' % ((self.entrada,) * 2),
                                                        "exit 9"))
        self.assertEqual((codigo, saida, erros), (1, "", "chat de teste: o admin-criar falhou (status 3)\n"))
        self.assertNotIn(self.senha(), saida + erros)
        self.assertFalse(os.path.exists(self.codigo_em))

    def test_o_chat_que_sai_ao_subir_vai_para_o_registro(self):
        codigo, saida, erros = self.rodar(self.programa("exit 0", 'echo "o chat parou"; exit 4'))
        self.assertEqual((codigo, saida, erros), (1, "", "chat de teste: o chat saiu ao subir (status 4)\n"))
        with open(self.registro, encoding="ascii") as registro:
            self.assertEqual(registro.read(), "o chat parou\n")
        self.assertFalse(os.path.exists(self.codigo_em))

    def test_o_chat_que_nao_responde_para(self):
        # Ele nunca escuta: depois da espera, o main o para, e nada fica rodando.
        with mock.patch.object(chat_de_teste, "ESPERA_NO_AR", 1):
            codigo, saida, erros = self.rodar(self.programa("exit 0", 'echo $$ > "%s"; exec sleep 60' % self.pid))
        self.assertEqual((codigo, saida, erros), (1, "", "chat de teste: o chat não respondeu em 1 s\n"))
        with open(self.pid, encoding="ascii") as pid:
            with self.assertRaises(ProcessLookupError):
                os.kill(int(pid.read()), 0)

    def test_um_erro_inesperado_diz_so_o_tipo_e_a_linha(self):
        # A mensagem de um erro de fora pode trazer qualquer coisa, até a senha: ela não vai para a saída.
        def falha(navegador, senha):
            raise RuntimeError("a senha " + senha)

        administracao = _Administracao()
        self.addCleanup(administracao.fechar)
        processo = _Processo()
        with mock.patch.object(chat_de_teste, "Navegador", lambda porta: NAVEGADOR(administracao.porta)), \
                mock.patch.object(chat_de_teste, "subir_o_chat", return_value=processo), \
                mock.patch.object(chat_de_teste, "criar_a_empresa", falha):
            codigo, saida, erros = self.rodar(self.programa("exit 0", "exit 9"))
        self.assertEqual((codigo, saida), (1, ""))
        self.assertRegex(erros, r"^chat de teste: RuntimeError \(chat_de_teste\.py, linha \d+\)\n$")
        self.assertNotIn(self.senha(), erros)
        self.assertTrue(processo.parado, "o chat que subiu para")

    def assertNaoEscuta(self, porta):
        """Ninguém escuta na [porta] do 127.0.0.1 (a conexão é recusada): o servidor do CSV parou."""
        with socket.socket() as sock:
            self.assertNotEqual(sock.connect_ex(("127.0.0.1", porta)), 0, "a porta %d ainda escuta" % porta)

    def rodar_com_a_planilha(self, administracao, processo):
        """O main com o --planilha-porta, contra a administração falsa. Devolve (código, saída, erros, porta do CSV).
        O processo da planilha é de verdade; o teste o mata no fim."""
        porta_do_csv = _porta_livre()
        saida, erros = io.StringIO(), io.StringIO()
        argumentos = ["--bin", self.programa("exit 0", "exit 9"), "--dados", os.path.join(self.pasta, "dados"),
                      "--porta", str(self.porta), "--codigo-em", self.codigo_em, "--registro", self.registro,
                      "--planilha-porta", str(porta_do_csv)]
        subidos = []
        original = chat_de_teste.subir_a_planilha

        def subir(*args, **kwargs):
            filho = original(*args, **kwargs)
            subidos.append(filho)
            self.addCleanup(lambda: (filho.kill(), filho.wait()))
            return filho

        self.planilhas = subidos
        with mock.patch.object(chat_de_teste, "Navegador", lambda porta: NAVEGADOR(administracao.porta)), \
                mock.patch.object(chat_de_teste, "subir_o_chat", return_value=processo), \
                mock.patch.object(chat_de_teste, "subir_a_planilha", subir), \
                contextlib.redirect_stdout(saida), contextlib.redirect_stderr(erros):
            codigo = chat_de_teste.main(argumentos)
        return codigo, saida.getvalue(), erros.getvalue(), porta_do_csv

    def test_a_planilha_entra_pela_pagina_da_empresa(self):
        administracao = _Administracao()
        self.addCleanup(administracao.fechar)
        processo = _Processo()
        codigo, saida, erros, porta_do_csv = self.rodar_com_a_planilha(administracao, processo)
        self.assertEqual((codigo, saida, erros), (0, "chat de teste em 127.0.0.1:%d\n" % self.porta, ""))
        # O Salvar levou o csrf da página da empresa e o link do servidor de teste do CSV.
        link = "http://127.0.0.1:%d/contatos.csv" % porta_do_csv
        self.assertIn(("/admin/empresas/7/planilha", {"csrf": TOKEN_DA_SESSAO, "link": link}),
                      administracao.formularios)
        # O CSV que o chat leu tem as três linhas da Task 4.
        self.assertEqual(administracao.planilha_lida.splitlines()[1:],
                         ["Helena Costa;2005;Financeiro", "Igor Mendes;2006;", "Carla Dias;(11) 3456-7890;"])
        # O servidor do CSV continua no ar, num processo próprio e vivo, o chat também, e o link não foi à saída.
        self.assertEqual(len(self.planilhas), 1)
        self.assertIsNone(self.planilhas[0].poll())
        with socket.socket() as sock:
            self.assertEqual(sock.connect_ex(("127.0.0.1", porta_do_csv)), 0)
        self.assertFalse(processo.parado)
        self.assertNotIn(link, saida + erros)
        with open(self.codigo_em, encoding="ascii") as lido:
            self.assertEqual(lido.read(), CODIGO + "\n")

    def test_sem_a_porta_da_planilha_nada_muda(self):
        administracao = _Administracao()
        self.addCleanup(administracao.fechar)
        with mock.patch.object(chat_de_teste, "Navegador", lambda porta: NAVEGADOR(administracao.porta)), \
                mock.patch.object(chat_de_teste, "subir_o_chat", return_value=_Processo()):
            codigo, _, _ = self.rodar(self.programa("exit 0", "exit 9"))
        self.assertEqual(codigo, 0)
        self.assertEqual([caminho for caminho, _ in administracao.formularios], ["/admin/entrar", "/admin/empresas"])

    def test_a_planilha_que_nao_chega_para_o_chat(self):
        administracao = _Administracao(le_a_planilha=False)
        self.addCleanup(administracao.fechar)
        processo = _Processo()
        with mock.patch.object(chat_de_teste, "ESPERA_DA_PLANILHA", 1):
            codigo, saida, erros, porta_do_csv = self.rodar_com_a_planilha(administracao, processo)
        self.assertEqual((codigo, saida), (1, ""))
        self.assertEqual(erros, "chat de teste: a planilha não foi lida em 1 s\n")
        self.assertNotIn("contatos.csv", erros)
        self.assertTrue(processo.parado, "o chat que subiu para")
        self.planilhas[0].wait(timeout=10)   # o processo da planilha parou também
        self.assertNaoEscuta(porta_do_csv)
        self.assertFalse(os.path.exists(self.codigo_em))

    def test_o_salvar_recusado_diz_o_status(self):
        administracao = _Administracao(recusa_a_planilha=True)
        self.addCleanup(administracao.fechar)
        processo = _Processo()
        codigo, saida, erros, _ = self.rodar_com_a_planilha(administracao, processo)
        self.assertEqual((codigo, saida), (1, ""))
        self.assertEqual(erros, "chat de teste: salvar a planilha respondeu 400\n")
        self.assertTrue(processo.parado)
        self.planilhas[0].wait(timeout=10)


if __name__ == "__main__":
    unittest.main()
