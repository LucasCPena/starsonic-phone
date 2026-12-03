#!/usr/bin/env python3
"""O chat de teste do ChatFlowTest (o chat de ponta a ponta no emulador): o servidor do chat de verdade (o
starsonic-chat, de chat-servidor/) no modo de teste, no 127.0.0.1, com a empresa de teste ACME Comércio Ltda. O emulador
o vê em 10.0.2.2:<porta>. Só a biblioteca padrão do Python 3; o CI o roda com python3 -I.

Os passos, na ordem:
1. Sorteia a senha do administrador de teste (secrets.token_urlsafe) e roda `admin-criar teste --dados <pasta>`, com a
   senha duas vezes na entrada. A pasta de dados é criada, se falta.
2. Sobe `servir --teste --escutar 127.0.0.1:<porta> --dados <pasta>` num processo que continua depois do script (numa
   sessão própria), com a saída no registro (--registro).
3. Espera o GET /admin/entrar responder 200, por até 30 s.
4. Entra na administração (o csrf da página, com o cookie dela) e cria a empresa "ACME Comércio Ltda", como o
   novaEmpresa de windows/ui/tests/chat/servidor.ts.
5. Grava o código da empresa (o STAR-XXXX-XXXX da página dela) no arquivo do --codigo-em, com a permissão 600.
6. Diz só "chat de teste em 127.0.0.1:<porta>".

A senha só existe na memória do script e na entrada do admin-criar, e o código, só no arquivo. Nenhum dos dois vai para
a saída ou para um erro: um erro diz o passo e o status (nunca a saída do programa do chat nem uma página), e um erro
inesperado diz só o tipo e a linha. Um passo que falha depois de o chat subir o para: nada fica rodando.

Uso: chat_de_teste.py --bin <starsonic-chat> --dados <pasta> --porta 8091 --codigo-em <arquivo> --registro <log>
"""
import argparse
import http.client
import os
import re
import secrets
import subprocess
import sys
import time
import traceback
import urllib.parse

USUARIO = "teste"                 # o administrador de teste
EMPRESA = "ACME Comércio Ltda"    # a empresa de teste (um nome inventado)
ESPERA_NO_AR = 30                 # segundos até o chat responder
TEMPO_DO_PEDIDO = 30              # segundos de cada pedido à administração
TEMPO_DO_ADMIN_CRIAR = 60         # segundos do admin-criar (o argon2id da senha)
TEMPO_PARA_PARAR = 10             # segundos entre o SIGTERM e o SIGKILL

_CSRF = re.compile(r'name="csrf" value="([^"]+)"')
_CODIGO = re.compile(r"STAR-[A-Z0-9]{4}-[A-Z0-9]{4}")
_EMPRESA_CRIADA = re.compile(r"/admin/empresas/\d+")


class ErroDoChat(Exception):
    """Um passo que não deu certo. A mensagem diz o passo e o status: nunca a senha, o código, uma página ou a saída do
    programa do chat."""


def achar_csrf(pagina, caminho):
    """O token do formulário (o campo escondido csrf) da [pagina] do [caminho]."""
    achado = _CSRF.search(pagina)
    if not achado:
        raise ErroDoChat("a página %s veio sem o csrf" % caminho)
    return achado.group(1)


def achar_codigo(pagina):
    """O código de entrada (STAR-XXXX-XXXX) que a página da empresa mostra."""
    achado = _CODIGO.search(pagina)
    if not achado:
        raise ErroDoChat("a página da empresa não mostra o código")
    return achado.group(0)


class Navegador:
    """A página de administração como um navegador a usa: direto no 127.0.0.1 (o http.client nunca olha o proxy), com os
    cookies dela e sem seguir os redirecionamentos."""

    def __init__(self, porta):
        self.porta = porta
        self.cookies = {}

    def pedir(self, metodo, caminho, campos=None):
        """(status, Location, a página em texto). [campos]: o formulário de um POST."""
        cabecalhos = {}
        corpo = None
        if campos is not None:
            corpo = urllib.parse.urlencode(campos).encode("ascii")
            cabecalhos["Content-Type"] = "application/x-www-form-urlencoded"
        if self.cookies:
            cabecalhos["Cookie"] = "; ".join("%s=%s" % par for par in self.cookies.items())
        conexao = http.client.HTTPConnection("127.0.0.1", self.porta, timeout=TEMPO_DO_PEDIDO)
        try:
            conexao.request(metodo, caminho, body=corpo, headers=cabecalhos)
            resposta = conexao.getresponse()
            pagina = resposta.read().decode("utf-8", errors="replace")
            self._guardar(resposta.msg.get_all("Set-Cookie") or [])
            return resposta.status, resposta.getheader("Location") or "", pagina
        finally:
            conexao.close()

    def _guardar(self, linhas):
        for linha in linhas:
            par, *atributos = [parte.strip() for parte in linha.split(";")]
            nome, _, valor = par.partition("=")
            apagar = valor == "" or any(re.fullmatch(r"max-age=(0|-\d+)", a, re.I) for a in atributos)
            if apagar:
                self.cookies.pop(nome, None)
            else:
                self.cookies[nome] = valor


def criar_o_administrador(binario, dados, senha):
    """O admin-criar do administrador de teste, com a [senha] duas vezes na entrada. A saída dele não é lida."""
    try:
        feito = subprocess.run([binario, "admin-criar", USUARIO, "--dados", dados], input=(senha + "\n") * 2,
                               text=True, capture_output=True, timeout=TEMPO_DO_ADMIN_CRIAR)
    except (OSError, subprocess.TimeoutExpired) as e:
        raise ErroDoChat("o admin-criar não rodou (%s)" % type(e).__name__) from None
    if feito.returncode != 0:
        raise ErroDoChat("o admin-criar falhou (status %d)" % feito.returncode)


def subir_o_chat(binario, dados, porta, registro):
    """O chat no modo de teste, numa sessão própria (ele continua depois do script), com a saída no [registro]."""
    comando = [binario, "servir", "--teste", "--escutar", "127.0.0.1:%d" % porta, "--dados", dados]
    try:
        with open(registro, "wb") as saida:
            return subprocess.Popen(comando, stdin=subprocess.DEVNULL, stdout=saida, stderr=subprocess.STDOUT,
                                    start_new_session=True)
    except OSError as e:
        raise ErroDoChat("o chat não subiu (%s)" % type(e).__name__) from None


def esperar_no_ar(navegador, processo):
    """Espera o GET /admin/entrar responder 200, por até ESPERA_NO_AR segundos."""
    fim = time.monotonic() + ESPERA_NO_AR
    while time.monotonic() < fim:
        if processo.poll() is not None:
            raise ErroDoChat("o chat saiu ao subir (status %d)" % processo.returncode)
        try:
            if navegador.pedir("GET", "/admin/entrar")[0] == 200:
                return
        except (OSError, http.client.HTTPException):
            pass   # ainda subindo: recusado ou cortado
        time.sleep(0.1)
    raise ErroDoChat("o chat não respondeu em %d s" % ESPERA_NO_AR)


def criar_a_empresa(navegador, senha):
    """Entra na administração como o administrador de teste e cria a empresa de teste. Devolve o código dela."""
    csrf = achar_csrf(navegador.pedir("GET", "/admin/entrar")[2], "/admin/entrar")
    status, _, _ = navegador.pedir("POST", "/admin/entrar", {"csrf": csrf, "usuario": USUARIO, "senha": senha})
    if status != 303:
        raise ErroDoChat("a entrada na administração respondeu %d" % status)
    csrf = achar_csrf(navegador.pedir("GET", "/admin/empresas/nova")[2], "/admin/empresas/nova")
    status, local, _ = navegador.pedir("POST", "/admin/empresas", {"csrf": csrf, "nome": EMPRESA})
    if status != 303 or not _EMPRESA_CRIADA.fullmatch(local):
        raise ErroDoChat("criar a empresa respondeu %d" % status)
    status, _, pagina = navegador.pedir("GET", local)
    if status != 200:
        raise ErroDoChat("a página da empresa respondeu %d" % status)
    return achar_codigo(pagina)


def gravar_o_codigo(caminho, codigo):
    """O código no arquivo [caminho], só para o dono (600), também se o arquivo já existia com outra permissão."""
    arquivo = os.open(caminho, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        os.fchmod(arquivo, 0o600)   # antes do texto: um arquivo que já existia nunca o mostra a outro usuário
        os.write(arquivo, (codigo + "\n").encode("ascii"))
    finally:
        os.close(arquivo)


def parar(processo):
    """Para o chat (SIGTERM; depois de TEMPO_PARA_PARAR segundos, SIGKILL) e espera o fim dele."""
    if processo.poll() is not None:
        return
    processo.terminate()
    try:
        processo.wait(timeout=TEMPO_PARA_PARAR)
    except subprocess.TimeoutExpired:
        processo.kill()
        processo.wait()


def _texto_do_erro(erro):
    """O texto de uma falha: o do passo; de um erro inesperado, só o tipo e a última linha deste arquivo por onde ele
    passou (a mensagem dele pode ter qualquer coisa)."""
    if isinstance(erro, ErroDoChat):
        return str(erro)
    linhas = traceback.extract_tb(erro.__traceback__)
    daqui = [linha for linha in linhas if os.path.basename(linha.filename) == os.path.basename(__file__)]
    if not daqui:
        return type(erro).__name__
    return "%s (%s, linha %d)" % (type(erro).__name__, os.path.basename(daqui[-1].filename), daqui[-1].lineno)


def _porta(texto):
    porta = int(texto)
    if not 1 <= porta <= 65535:
        raise argparse.ArgumentTypeError("a porta vai de 1 a 65535")
    return porta


def main(argv):
    parser = argparse.ArgumentParser(description="O chat de verdade, no modo de teste, para o ChatFlowTest.")
    parser.add_argument("--bin", required=True, help="o programa do chat (starsonic-chat)")
    parser.add_argument("--dados", required=True, help="a pasta de dados do chat (criada, se falta)")
    parser.add_argument("--porta", required=True, type=_porta, help="a porta do 127.0.0.1")
    parser.add_argument("--codigo-em", required=True, help="o arquivo do código da empresa (600)")
    parser.add_argument("--registro", required=True, help="o arquivo da saída do chat")
    args = parser.parse_args(argv)
    processo = None
    pronto = False
    try:
        os.makedirs(args.dados, mode=0o700, exist_ok=True)
        senha = secrets.token_urlsafe(24)
        criar_o_administrador(args.bin, args.dados, senha)
        processo = subir_o_chat(args.bin, args.dados, args.porta, args.registro)
        navegador = Navegador(args.porta)
        esperar_no_ar(navegador, processo)
        gravar_o_codigo(args.codigo_em, criar_a_empresa(navegador, senha))
        pronto = True
    except Exception as erro:
        print("chat de teste: " + _texto_do_erro(erro), file=sys.stderr)
        return 1
    finally:
        if not pronto and processo is not None:
            parar(processo)
    print("chat de teste em 127.0.0.1:%d" % args.porta)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
