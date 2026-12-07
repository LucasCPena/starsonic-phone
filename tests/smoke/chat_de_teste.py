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
5. Com --planilha-porta, sobe o servidor do CSV de teste num processo próprio (numa sessão própria, com a entrada e as
   saídas em /dev/null), que continua no ar depois do script: http://127.0.0.1:<porta>/contatos.csv dá o CSV de teste
   (três contatos) e, depois do POST /trocar, o CSV trocado (com o Diego Rocha). O /trocar também faz o "Atualizar
   agora" da página da empresa, com a sessão da administração, que o script passa a esse processo pela entrada dele (e
   nunca por argumento, ambiente ou arquivo). O script cola o link na página da empresa (o Salvar) e espera a página
   dizer "· 3 contatos" (até 30 s). A planilha que continua no ar deixa o teste trocá-la no meio do caminho.
6. Grava o código da empresa (o STAR-XXXX-XXXX da página dela) no arquivo do --codigo-em, com a permissão 600.
7. Diz só "chat de teste em 127.0.0.1:<porta>".

O link da planilha nunca vai à saída. A senha só existe na memória do script e na entrada do admin-criar; a sessão da
administração (o cookie), na memória do script e na entrada do processo da planilha; e o código, só no arquivo. Nada
disso vai para a saída ou para um erro: um erro diz o passo e o status (nunca a saída do
programa do chat nem uma página), e um erro inesperado diz só o tipo e a linha. Um passo que falha depois de o chat subir o para, e a planilha também: nada fica rodando.

Uso: chat_de_teste.py --bin <starsonic-chat> --dados <pasta> --porta 8091 --codigo-em <arquivo> --registro <log>
     [--planilha-porta <porta>]
"""
import argparse
import http.client
import http.server
import json
import os
import re
import secrets
import subprocess
import sys
import threading
import time
import traceback
import urllib.parse

USUARIO = "teste"                 # o administrador de teste
EMPRESA = "ACME Comércio Ltda"    # a empresa de teste (um nome inventado)
ESPERA_NO_AR = 30                 # segundos até o chat responder
TEMPO_DO_PEDIDO = 30              # segundos de cada pedido à administração
TEMPO_DO_ADMIN_CRIAR = 60         # segundos do admin-criar (o argon2id da senha)
ESPERA_DA_PLANILHA = 30           # segundos até a página dizer que leu a planilha
TEMPO_PARA_PARAR = 10             # segundos entre o SIGTERM e o SIGKILL

_CSRF = re.compile(r'name="csrf" value="([^"]+)"')
_CODIGO = re.compile(r"STAR-[A-Z0-9]{4}-[A-Z0-9]{4}")
_EMPRESA_CRIADA = re.compile(r"/admin/empresas/\d+")
_LIDA = "· 3 contatos"   # o fim da linha "Atualizada às HH:MM · 3 contatos" da página da empresa

# A planilha de teste (a da Task 4): três contatos inventados, um com observação.
CSV_DE_TESTE = ("Nome;Número;Observação\nHelena Costa;2005;Financeiro\nIgor Mendes;2006;\n"
                "Carla Dias;(11) 3456-7890;\n")
# A planilha depois do POST /trocar: um contato a mais.
CSV_TROCADO = CSV_DE_TESTE + "Diego Rocha;2008;\n"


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
        self.empresa = ""   # o caminho da página da empresa, depois do criar_a_empresa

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
    navegador.empresa = local
    status, _, pagina = navegador.pedir("GET", local)
    if status != 200:
        raise ErroDoChat("a página da empresa respondeu %d" % status)
    return achar_codigo(pagina)


def atualizar_agora(navegador):
    """O "Atualizar agora" da página da empresa: o POST <empresa>/planilha/atualizar, com o csrf da página, pela sessão
    da administração. O erro diz só o passo e o status."""
    status, _, pagina = navegador.pedir("GET", navegador.empresa)
    if status != 200:
        raise ErroDoChat("a página da empresa respondeu %d" % status)
    csrf = achar_csrf(pagina, navegador.empresa)
    status, _, _ = navegador.pedir("POST", navegador.empresa + "/planilha/atualizar", {"csrf": csrf})
    if status != 303:
        raise ErroDoChat("atualizar a planilha respondeu %d" % status)


def servir_a_planilha(porta, navegador):
    """O servidor do CSV de teste, numa thread: em http://127.0.0.1:<porta>/contatos.csv dá o CSV_DE_TESTE até o POST
    /trocar e o CSV_TROCADO depois dele. O /trocar troca a planilha e faz o "Atualizar agora" pela sessão do
    [navegador]: 204, ou 500 sem corpo se a administração falhou. Qualquer outro caminho ou método: 404. Devolve o
    servidor (para o parar_a_planilha)."""
    estado = {"trocada": False}

    class Handler(http.server.BaseHTTPRequestHandler):
        def _responder(self, status, corpo=b""):
            self.send_response(status)
            self.send_header("Content-Type", "text/csv; charset=utf-8")
            self.send_header("Content-Length", str(len(corpo)))
            self.end_headers()
            if corpo:
                self.wfile.write(corpo)

        def do_GET(self):
            if self.path != "/contatos.csv":
                self._responder(404)
                return
            csv = CSV_TROCADO if estado["trocada"] else CSV_DE_TESTE
            self._responder(200, csv.encode("utf-8"))

        def do_POST(self):
            if self.path != "/trocar":
                self._responder(404)
                return
            estado["trocada"] = True
            try:
                atualizar_agora(navegador)
            except Exception:
                self._responder(500)   # nada da falha vai à saída: ela pode ter o link ou a sessão
                return
            self._responder(204)

        def log_message(self, format, *args):
            pass   # o link e os pedidos não vão à saída

    try:
        servidor = http.server.ThreadingHTTPServer(("127.0.0.1", porta), Handler)
    except OSError as e:
        raise ErroDoChat("o servidor da planilha não abriu (%s)" % type(e).__name__) from None
    threading.Thread(target=servidor.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
    return servidor


def parar_a_planilha(servidor):
    """Para o servidor do CSV e solta a porta."""
    servidor.shutdown()
    servidor.server_close()


def subir_a_planilha(porta, navegador):
    """O servidor do CSV num processo próprio (este mesmo script, com --so-planilha), numa sessão própria, com as
    saídas em /dev/null: ele continua depois do script. A sessão da administração (os cookies e o caminho da empresa)
    vai pela entrada dele, que se fecha em seguida; nunca por argumento, ambiente ou arquivo."""
    comando = [sys.executable, "-I", os.path.abspath(__file__), "--so-planilha", "--planilha-porta", str(porta),
               "--porta", str(navegador.porta)]
    try:
        processo = subprocess.Popen(comando, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                                    stderr=subprocess.DEVNULL, start_new_session=True)
    except OSError as e:
        raise ErroDoChat("o servidor da planilha não subiu (%s)" % type(e).__name__) from None
    sessao = json.dumps({"cookies": navegador.cookies, "empresa": navegador.empresa}).encode("utf-8")
    try:
        processo.stdin.write(sessao)
        processo.stdin.close()
    except OSError:
        pass   # o processo já saiu: o esperar_a_planilha diz o status
    return processo


def esperar_a_planilha(porta, processo):
    """Espera o GET /contatos.csv responder 200, por até ESPERA_NO_AR segundos. Se o processo sai, diz o status."""
    fim = time.monotonic() + ESPERA_NO_AR
    while time.monotonic() < fim:
        if processo.poll() is not None:
            raise ErroDoChat("o servidor da planilha saiu ao subir (status %d)" % processo.returncode)
        conexao = http.client.HTTPConnection("127.0.0.1", porta, timeout=2)
        try:
            conexao.request("GET", "/contatos.csv")
            if conexao.getresponse().status == 200:
                return
        except (OSError, http.client.HTTPException):
            pass   # ainda subindo
        finally:
            conexao.close()
        time.sleep(0.1)
    raise ErroDoChat("o servidor da planilha não respondeu em %d s" % ESPERA_NO_AR)


def so_a_planilha(argv):
    """O processo próprio da planilha: lê a sessão da administração da entrada (até o fim dela), serve o CSV e fica
    no ar até receber um SIGTERM. Nada vai a uma saída."""
    parser = argparse.ArgumentParser()
    parser.add_argument("--so-planilha", action="store_true")
    parser.add_argument("--planilha-porta", required=True, type=_porta)
    parser.add_argument("--porta", required=True, type=_porta)
    args = parser.parse_args(argv)
    try:
        sessao = json.loads(sys.stdin.read())
        navegador = Navegador(args.porta)
        navegador.cookies = dict(sessao["cookies"])
        navegador.empresa = sessao["empresa"]
        servidor = servir_a_planilha(args.planilha_porta, navegador)
    except Exception:
        return 1
    del servidor   # a thread dele atende; o SIGTERM (a ação de sempre) encerra o processo
    while True:
        time.sleep(3600)


def por_a_planilha(navegador, porta):
    """Cola o link do CSV de teste na página da empresa (o Salvar, com o csrf dela) e espera a página dizer "· 3
    contatos", por até ESPERA_DA_PLANILHA segundos. O link nunca vai a um erro."""
    status, _, pagina = navegador.pedir("GET", navegador.empresa)
    if status != 200:
        raise ErroDoChat("a página da empresa respondeu %d" % status)
    csrf = achar_csrf(pagina, navegador.empresa)
    link = "http://127.0.0.1:%d/contatos.csv" % porta
    status, _, _ = navegador.pedir("POST", navegador.empresa + "/planilha", {"csrf": csrf, "link": link})
    if status != 303:
        raise ErroDoChat("salvar a planilha respondeu %d" % status)
    fim = time.monotonic() + ESPERA_DA_PLANILHA
    while True:
        status, _, pagina = navegador.pedir("GET", navegador.empresa)
        if status == 200 and _LIDA in pagina:
            return
        if time.monotonic() >= fim:
            raise ErroDoChat("a planilha não foi lida em %d s" % ESPERA_DA_PLANILHA)
        time.sleep(0.2)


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
    if argv[:1] == ["--so-planilha"]:
        return so_a_planilha(argv)
    parser = argparse.ArgumentParser(description="O chat de verdade, no modo de teste, para o ChatFlowTest.")
    parser.add_argument("--bin", required=True, help="o programa do chat (starsonic-chat)")
    parser.add_argument("--dados", required=True, help="a pasta de dados do chat (criada, se falta)")
    parser.add_argument("--porta", required=True, type=_porta, help="a porta do 127.0.0.1")
    parser.add_argument("--codigo-em", required=True, help="o arquivo do código da empresa (600)")
    parser.add_argument("--registro", required=True, help="o arquivo da saída do chat")
    parser.add_argument("--planilha-porta", type=_porta,
                        help="com ela, a planilha de teste é servida nesta porta e colada na página da empresa")
    args = parser.parse_args(argv)
    processo = None
    planilha = None
    pronto = False
    try:
        os.makedirs(args.dados, mode=0o700, exist_ok=True)
        senha = secrets.token_urlsafe(24)
        criar_o_administrador(args.bin, args.dados, senha)
        processo = subir_o_chat(args.bin, args.dados, args.porta, args.registro)
        navegador = Navegador(args.porta)
        esperar_no_ar(navegador, processo)
        codigo = criar_a_empresa(navegador, senha)
        if args.planilha_porta:
            planilha = subir_a_planilha(args.planilha_porta, navegador)
            esperar_a_planilha(args.planilha_porta, planilha)
            por_a_planilha(navegador, args.planilha_porta)
        gravar_o_codigo(args.codigo_em, codigo)
        pronto = True
    except Exception as erro:
        print("chat de teste: " + _texto_do_erro(erro), file=sys.stderr)
        return 1
    finally:
        if not pronto:
            for filho in (planilha, processo):
                if filho is not None:
                    parar(filho)
    print("chat de teste em 127.0.0.1:%d" % args.porta)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
