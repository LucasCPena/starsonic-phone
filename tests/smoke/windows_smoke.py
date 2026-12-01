#!/usr/bin/env python3
"""Teste de fumaça do app novo instalado no Windows (spec da W1, 11.2), pelo DevTools (CDP) do WebView2.

Fumaça (padrão), contra o StarsonicPhone.exe instalado do build de teste (STARSONIC_TEST_HOOKS; o mesmo instalador):
1. sobe o registrador falso (tests/smoke/fake_registrar.py, UDP e TCP na 5060, ramal 2001, e a PORTA do vídeo na 40002);
2. abre o app com os argumentos do WebView2 --remote-debugging-port=9333 e o --autoplay-policy do próprio app, pela
   política da máquina (o valor StarsonicPhone.exe da chave
   HKLM\\Software\\Policies\\Microsoft\\Edge\\WebView2\\AdditionalBrowserArguments, escrito antes de cada abertura e
   desfeito no fim: o WebView2 150 e os seguintes ignoram a variável WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS num
   processo elevado, e o do runner do GitHub é elevado), o perfil de teste (STARSONIC_PERFIL: o registrador falso na
   5060 por UDP), o dispositivo de som nulo (STARSONIC_SOM_NULO: o runner não tem placa de som) e
   "--dados <pasta nova>", e liga o Playwright pelo CDP;
3. entra no registrador falso por UDP (servidor 127.0.0.1, ramal 2001) e confere "Conectado · 127.0.0.1"; captura
   janela-principal.png;
4. liga para 2002, confere "Em ligação" e o 200 no registrador; captura ligacao.png; desliga (o BYE chega);
5. minimiza a janela, o registrador manda um RING: confere o aviso (a janela "Starsonic Phone Aviso" visível, com
   "Cliente Teste") e que a janela em primeiro plano não muda só por ele aparecer; captura aviso.png; atende pelo
   aviso (o 200 chega ao registrador, a janela principal volta e mostra "Em ligação") e desliga;
6. fecha com --sair, baixa a área de trabalho para 640 lógicos (SPI_SETWORKAREA; a de um notebook de 1920x1080 a 150%
   tem uns 672) e abre de novo: a janela fica inteira dentro da área de trabalho, com 400 de largura e a altura dela,
   e o teclado, o Ligar e a navegação ficam inteiros na interface, sem um cobrir o outro; captura
   janela-principal-curta.png; a área de trabalho volta e a janela volta aos 720; fecha com --sair;
7. abre de novo e confere que a página do app leva a versão na URL (index.html?v=..., aviso.html?v=...: o cache do
   WebView2 nunca serve a interface de outra versão); manda WM_DEVICECHANGE (DBT_DEVNODES_CHANGED) três vezes seguidas
   à janela: o motor relê os dispositivos de som uma vez só ("som: os dispositivos foram relidos" no diagnostico.log);
   derruba a página (Page.crash do CDP) e depois o processo do navegador do WebView2 (o msedgewebview2.exe filho do
   app): a cada vez a interface volta ("interface pronta" de novo; no navegador, "navegador reiniciado") e um RING
   ainda mostra o aviso, recusado pelo aviso;
8. com STARSONIC_TRAVAR_SAIR (build de teste: o Sair trava a thread de comandos), o Sair do menu da interface fecha
   o app mesmo assim, em até 25 s ("fechamento forcado" no diagnostico.log, código 0), e o app abre de novo.
6b. (rc.2) o tamanho da janela: o WM_NCHITTEST nas bordas e nos cantos de baixo responde HTLEFT, HTRIGHT, HTBOTTOM,
   HTBOTTOMLEFT e HTBOTTOMRIGHT, e o canto de baixo a direita é da janela, não do WebView2 (WindowFromPoint); a faixa de
   cima e o canto do desenho (zonas da interface, em cima do WebView2) redimensionam com um arrasto de verdade do mouse
   (SendInput: o "resize" chega ao C++ e a janela muda de tamanho; se o SendInput não chegar à página no runner, um
   mousedown pelo CDP na zona e o "redimensionar: <borda>" no diagnostico.log); SetWindowPos para 340x560 e 300x440 (a área da interface): o layout Compacto e o Mínimo pelo CDP,
   com o teclado, o Rediscar, o Ligar e a navegação inteiros, e as capturas janela-compacta.png e janela-minima.png;
   abaixo de 300x440 a janela fica nos 300x440 (WM_GETMINMAXINFO); o 340x560 volta depois de fechar e abrir (o
   config.json); e volta aos 400x720;
9. (rc.3) abre de novo com a senha de teste do administrador (STARSONIC_SENHA_ADMIN_TESTE: só o build de teste a
   aceita, e a senha de verdade nunca vai ao CI): o Ctrl + P pelo teclado de verdade, com a janela na frente, abre o
   diálogo "Área do administrador" sem imprimir (o beforeprint da página não dispara); a senha de teste abre a área
   (captura admin.png) e liga o BLF nos atalhos; um atalho para 2002 com o BLF mostra Livre, Ocupado com o
   "BLF 2002 confirmed" do registrador falso (captura atalhos.png) e Livre de novo; o gancho de teste
   "--teste-internet off" deixa a bolinha cinza com "Sem internet · tentando de novo" e a bandeja sem conexão
   ("bandeja: sem conexao" no diagnostico.log; captura sem-internet.png), e o "--teste-internet on" mostra
   "Conectando…" e depois o verde ("bandeja: conectado"); com uma ligação tocando, o Ctrl + P mandado pelo CDP à página
   do aviso não abre nada nem imprime (o CDP não passa pelo AcceleratorKeyPressed do executável: confere só a página);
10. (rc.3, Ruling 16) uma sessão com o servidor por nome, o caminho do DNS de toda conta de produção: o nome
   sip.fumaca-starsonic.test vai para o arquivo hosts do runner (127.0.0.1; o arquivo volta no fim) e a conta entra
   nele, com o teste DNS do monitor a cada STARSONIC_TESTE_DNS_MS (só o build de teste, cada resultado no
   diagnostico.log): registra verde, os testes DNS rodam e respondem, a bolinha fica verde por mais de dois intervalos e
   nenhum "o DNS nao respondeu" aparece. O código do DNS fica no resultado (0: o hosts valeu; 9003: o nome foi ao DNS).
11. (rc.4) a lista da empresa de um arquivo num caminho local e as janelas de arquivo: grava
   contatos-empresa-teste.csv ("Nome;Número", "Empresa Teste;3001", UTF-8) numa pasta temporária com acento no nome
   (fora do repositório) e abre o app na pasta de dados de antes; em Configurações → Contatos, o caminho em "Planilha da
   empresa" e o Salvar, com o arquivo aberto como o Excel o abre (os outros só leem), mostram "Atualizada às … · 1
   contato"; um arquivo que não existe dá "Não achei o arquivo…" com a "Última lista", e um de 15 MB, o "grande demais";
   o caminho bom de novo; nos Contatos, "Empresa Teste" com a etiqueta "Empresa" (captura contatos-empresa.png); um RING
   do registrador falso (que liga como o 3001, "Cliente Teste") mostra "Empresa Teste" na recebida (Recusar); o "⋯" abre
   a janela de abrir do Windows ("Importar planilha…": dona da janela principal, com "Planilhas (*.xlsx, *.csv)") e a de
   salvar ("Exportar planilha…": "Contatos Starsonic.xlsx" e "Planilha do Excel (*.xlsx)"), e fechadas (o Cancelar) nada
   acontece ("a janela foi cancelada" no diagnostico.log); por fim, o --sair com a janela de importar aberta fecha o app
   (código 0), sem o fechamento forçado. Fica por último: os RING de antes esperam o nome da central.
12. (0.4.0) a sala de vídeo de verdade, depois do download do H.264: o registrador falso manda a cor de cada convidado
   (VIDEO SOURCE <número> color, o 2002 e o 2004); pela interface, o Teclado com 2002 e o Ligar com vídeo e, com o Adicionar
   pessoa ativo, o 2004 e o Adicionar; a sala (o grupo "Mosaico da sala" com os quadros 2002 e 2004, o do 2004 sem o
   "Chamando…" em até 30 s; captura sala.png); o mosaico no remoto: um ouvinte do sharedbufferreceived (add_init_script) e a
   página recarregada (o ready faz o executável entregar de novo as memórias) guardam a memória do remoto, e o cabeçalho
   (a marca, o seq, a largura e a altura) é lido duas vezes, com 1 s entre as duas (1280x720, o seq par, maior que 0 e
   crescendo); com o H.264 instalado, o meio de cada "Vídeo de <número>" fica perto da cor dele (± 8) numa captura; o
   Desligar, a pergunta e o Encerrar: o bye-in do 2002 e do 2004 chega ao registrador em até 15 s; o diagnostico.log
   tem as linhas "sala:" (comecou, entrou e acabou) sem nenhum dos números. O resultado vai na chave "sala".
13. (0.5.0) a reunião dentro da janela do app, aberta pelo link starsonic://reuniao/<código> na vista de verdade, com a
   conta do ramal no registrador falso, o computador ligado ao chat (o comando chatLink da ponte), o "Copiar link" da
   aba (a área de transferência do Windows), o "Entrar" da página e as sondas das regras do quadro (o microfone, a
   mensagem ao executável, a janela nova, a janela de cima e a tela cheia)
   (tests/smoke/reuniao_fumaca.py), depois do item 11: o programa do chat
   (--chat) em modo de teste, atrás de uma frente TLS no endereço privado da máquina e na porta 8443, com uma
   autoridade feita na hora na lista do Windows (certutil) e o nome do chat no hosts; antes de abrir o app, o nome
   leva só à frente e um pedido https por ele, que só confia nessa autoridade, responde 200 por ela. Em aberturas
   novas do app, cada uma numa pasta de dados nova, a fumaça abre a reunião pelo link do app (o quadro é o da vista):
   a principal (a entrada do colega, a câmera e o microfone de mentira no quadro, a câmera pedida depois dele pela
   página do app, que não vem, uma mensagem do quadro ao executável, o alto-falante, a captura reuniao-entrada.png
   e a tela, com a captura que escolhe a tela inteira sozinha: a que capturou no WebView2 de verdade), uma com a
   proteção Local Network Access ligada (só registra) e, por último, as recusas (a câmera e a tela pedidas pela
   página do app, três quadros que não entram, um quadro do app sem endereço, que não ganha a câmera nem a tela, e
   o quadro da reunião mandado para outro endereço do chat: fora da reunião, a câmera e a tela pedidas por ele não
   vêm). Cada linha das regras do quadro que fecha a prova é procurada inteira no diagnostico.log da abertura que
   tem de escrevê-la (a de outra abertura não responde por ela), e a principal e a das recusas fecham com o --sair.
   O hosts e a lista do Windows voltam ao que eram. O resultado vai na chave "reuniao", sem o código, o passe nem a
   chave.
Os itens 7 a 11 juntam o que falhou e reprovam no fim (um não esconde o outro); o 13 também, ao fim dele.
O item 12 fica à parte: junta os problemas dele (um não esconde o outro) e reprova ao fim dele mesmo, antes dos itens
seguintes (o app já foi fechado e reaberto neles).
Na escala de 100%, a área da interface tem 400x720 lógicos (as bordas invisíveis de redimensionar ficam fora dela). A escala de 150% de verdade (outro DPI) não dá para mudar no runner.

Ensaio da atualização (--ensaio): o app já foi aberto pelo instalador (por cima da rc.7, com a variável do CDP no
ambiente do instalador). Confere "Conectado · 127.0.0.1" (a conta e a senha que vieram da rc.7) e o contato na tela
Contatos; captura ensaio-conectado.png e ensaio-contatos.png; fecha com --sair. O registrador falso é de quem chama
(--controle: a porta de controle dele).

Grava <capturas>/resultado-<modo>.json (o modo: fumaca, ensaio ou reuniao; o que foi visto) e imprime o
diagnostico.log no fim. Código 0 = passou.

Uso: python tests/smoke/windows_smoke.py --exe <pasta>\\StarsonicPhone.exe --capturas capturas-windows
                                         --chat <pasta>\\starsonic-chat.exe
     python tests/smoke/windows_smoke.py --reuniao --exe <pasta>\\StarsonicPhone.exe --chat <pasta>\\starsonic-chat.exe
                                         --capturas capturas-windows\\webview2-atual   (só o item 13)
     python tests/smoke/windows_smoke.py --ensaio --exe <pasta>\\StarsonicPhone.exe --controle 5070
                                         --contato "Ana Ensaio" --capturas capturas-windows
Precisa do Playwright para Python (tests/smoke/requirements-windows.txt); o Chromium dele não é usado.
"""
import argparse
import json
import os
import pathlib
import re
import socket
import struct
import subprocess
import sys
import tempfile
import time
import urllib.request
import zlib

HERE = pathlib.Path(__file__).resolve().parent
CDP_PORT = 9333
CDP_URL = "http://127.0.0.1:%d" % CDP_PORT
DEBUG_ARGUMENT = "--remote-debugging-port=%d" % CDP_PORT
# Os argumentos do WebView2 da fumaça vão pela política da máquina, e não pela variável
# WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: desde o WebView2 150, um processo elevado (o do runner do GitHub) ignora a
# variável e a política do usuário (HKCU); a da máquina (HKLM) continua valendo. O valor tem o nome do arquivo do exe
# (o app não tem um Application User Model ID próprio) e vai depois dos argumentos que o app passa; o do toque
# (windows/app/src/WebViewHost.cpp) vai junto mesmo assim, como ia quando a variável tomava o lugar deles.
APP_ARGUMENT = "--autoplay-policy=no-user-gesture-required"
BROWSER_ARGUMENTS_VARIABLE = "WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS"
WEBVIEW2_POLICY_KEY = "Software\\Policies\\Microsoft\\Edge\\WebView2\\AdditionalBrowserArguments"
POLICY_WAY = "politica da maquina"
SHORT_HEIGHT = 640   # a área de trabalho baixa da fumaça, em pixels lógicos
WINDOW_CLASS = "Starsonic Phone"
NOTICE_CLASS = "Starsonic Phone Aviso"
LOGICAL_SIZE = (400, 720)
SERVER = "127.0.0.1"
RAMAL = "2001"
SENHA = "senha-certa"
DESTINO = "2002"
CALLER_NAME = "Cliente Teste"   # o RING do registrador falso
CONNECTED = "Conectado · " + SERVER
# O perfil de teste (STARSONIC_PERFIL, só no build de teste): o registrador falso na 5060 por UDP, sem STUN e sem
# SRTP, com os codecs que ele responde. STARSONIC_SOM_NULO: o dispositivo nulo do PJSIP (o runner não tem placa de som).
TEST_PROFILE = "\r\n".join([
    "[geral]", "stun=", "codecs=PCMU,PCMA", "dtmf=rfc2833", "",
    "[conta]", "porta=5060", "transporte=udp", "proxy=", "srtp=desativado", "keepalive=15", "ddi=55",
    "prefixo_externo=", "",
])
IN_CALL = "Em ligação"
# rc.3. A área do administrador entra com uma senha descartável, que só o build de teste aceita no lugar da de verdade
# (STARSONIC_SENHA_ADMIN_TESTE, Ruling 11): a senha de verdade nunca vai ao CI nem a este arquivo.
ADMIN_PASSWORD_VARIABLE = "STARSONIC_SENHA_ADMIN_TESTE"
TEST_ADMIN_PASSWORD = "fumaca-administrador-descartavel"
SHORTCUT_NAME = "Ana Ramal"
NO_INTERNET = "Sem internet · tentando de novo"
CONNECTING = "Conectando…"
# O gancho de teste da internet (só no build de teste): a instância única entrega "--teste-internet off|on" ao app
# aberto, que força a visão do monitor de rede.
INTERNET_HOOK = "--teste-internet"
TRAY_OFFLINE = "bandeja: sem conexao"
TRAY_CONNECTED = "bandeja: conectado"
# Ruling 16: a sessão com o servidor por nome (o arquivo hosts do runner aponta o nome para o registrador falso) e o
# intervalo curto do teste DNS do monitor (só o build de teste; com ele, cada resultado vai ao diagnostico.log).
DNS_NAME = "sip.fumaca-starsonic.test"
DNS_PERIOD_VARIABLE = "STARSONIC_TESTE_DNS_MS"
DNS_PERIOD_MS = 2000
DNS_ANSWERED = "rede: o DNS respondeu pelo servidor " + DNS_NAME
DNS_FAILED = "o DNS nao respondeu"
HOSTS_FILE = pathlib.Path(os.environ.get("SystemRoot", "C:\\Windows")) / "System32" / "drivers" / "etc" / "hosts"
# rc.4. A lista da empresa: a planilha da fumaça (o cabeçalho com acento, em UTF-8) tem o número de quem o RING liga
# (o 3001), e fica numa pasta temporária com acento no nome (o caminho vai da interface ao CreateFileW sem perder o "ç").
COMPANY_FOLDER_PREFIX = "starsonic-fumaça-planilha-"
COMPANY_FILE = "contatos-empresa-teste.csv"
COMPANY_SHEET = "Nome;N\u00famero\r\nEmpresa Teste;3001\r\n"
COMPANY_NAME = "Empresa Teste"
COMPANY_TAG = "Empresa"
COMPANY_UPDATED = "Atualizada às"
COMPANY_ONE = "· 1 contato"
COMPANY_LAST = "Última lista: às"
COMPANY_NOT_FOUND = "Não achei o arquivo. Confira o caminho e se este computador tem acesso à pasta."
COMPANY_TOO_LARGE = "A planilha é grande demais (o máximo é 10.000 contatos)."
COMPANY_BIG_BYTES = 15 * 1024 * 1024   # mais que os 10 MB: o "grande demais" sem ler
# As janelas de arquivo do Windows (IFileOpenDialog e IFileSaveDialog): a classe, os itens do "⋯" e os textos da spec.
DIALOG_CLASS = "#32770"
IMPORT_ITEM = "Importar planilha…"
EXPORT_ITEM = "Exportar planilha…"
IMPORT_TYPE = "Planilhas (*.xlsx, *.csv)"
EXPORT_TYPE = "Planilha do Excel (*.xlsx)"
# Com "ocultar as extensões dos tipos conhecidos", a janela pode mostrar o nome sem o ".xlsx".
EXPORT_NAME = "Contatos Starsonic"
IMPORT_CANCELLED = "importar: a janela foi cancelada"
EXPORT_CANCELLED = "exportar: a janela foi cancelada"
# (0.3.0) O vídeo: a memória de uma vista (o cabeçalho de 64 bytes e dois lugares de 1920x1080 em I420), o aviso com a
# oferta de vídeo (222 pixels lógicos de altura) e as linhas do diagnóstico do download do H.264 da Cisco.
VIDEO_BUFFER_BYTES = 6220864
VIDEO_CALLER = "3001"
VIDEO_NOTICE_HEIGHT = 222
# A PORTA do vídeo do registrador falso (--video-port, a do uso dele): o RINGVIDEO do aviso com vídeo precisa dela. Nada
# mais na fumaça usa essa porta, e o RTP do app fica bem abaixo dela (a partir da 4000).
REGISTRAR_VIDEO_PORT = 40002
H264_INSTALLED = "h264: instalado"
H264_FAILED = "h264: download falhou"
H264_WAIT = 90

FORCED_CLOSE = "fechamento forcado"
LATE_QUIT = "o Sair nao terminou"


class SmokeFailure(Exception):
    pass


def browser_arguments():
    """Os argumentos do WebView2 de uma abertura da fumaça: o CDP na 9333 e o argumento do app."""
    return " ".join([DEBUG_ARGUMENT, APP_ARGUMENT])


def policy_value_name(exe):
    """O nome do valor da política dos argumentos para este exe: o nome do arquivo ("StarsonicPhone.exe")."""
    return pathlib.PureWindowsPath(str(exe)).name


def launch_environment(inherited, extra_environment):
    """(o ambiente do app, os argumentos do WebView2): os argumentos vêm da WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS do
    extra_environment, quando ela está lá (o item 13), ou do browser_arguments(); a variável não fica no ambiente,
    nem a herdada (ela iria por cima da política num WebView2 antigo)."""
    extra = dict(extra_environment or {})
    arguments = extra.pop(BROWSER_ARGUMENTS_VARIABLE, None) or browser_arguments()
    environment = {key: value for key, value in inherited.items() if key.upper() != BROWSER_ARGUMENTS_VARIABLE}
    environment["STARSONIC_PERFIL"] = TEST_PROFILE
    environment["STARSONIC_SOM_NULO"] = "1"
    environment.update(extra)
    return environment, arguments


# O que havia na política antes da primeira escrita da fumaça, em cada vista do registro: {vista: estado}.
_POLICY_BEFORE = {}
_POLICY_NAME = []


def _policy_views():
    import winreg
    # As duas vistas do registro (a de 64 bits e a de 32 bits): o app é de 32 bits e o Python, de 64, e não se sabe em
    # qual delas o WebView2 lê a política; se a chave for compartilhada pelas duas, as duas escritas caem no mesmo lugar.
    return {"64": winreg.KEY_WOW64_64KEY, "32": winreg.KEY_WOW64_32KEY}


def _policy_state(view, name):
    """(as partes do caminho da chave que existem, (o valor, o tipo) ou None)."""
    import winreg
    parts = WEBVIEW2_POLICY_KEY.split("\\")
    existing = 0
    for depth in range(1, len(parts) + 1):
        try:
            winreg.CloseKey(winreg.OpenKeyEx(winreg.HKEY_LOCAL_MACHINE, "\\".join(parts[:depth]), 0,
                                             winreg.KEY_READ | view))
        except OSError:
            break
        existing = depth
    value = None
    if existing == len(parts):
        with winreg.OpenKeyEx(winreg.HKEY_LOCAL_MACHINE, WEBVIEW2_POLICY_KEY, 0, winreg.KEY_READ | view) as key:
            try:
                value = winreg.QueryValueEx(key, name)
            except OSError:
                value = None
    return existing, value


def write_browser_policy(exe, arguments):
    """Os argumentos do WebView2 na política da máquina, para este exe; o estado de antes fica guardado na primeira
    vez."""
    import winreg
    name = policy_value_name(exe)
    views = _policy_views()
    # Todas as vistas lidas antes de qualquer escrita: numa chave compartilhada, a escrita numa apareceria na outra.
    for label, view in views.items():
        if label not in _POLICY_BEFORE:
            _POLICY_BEFORE[label] = _policy_state(view, name)
    # O nome antes da primeira escrita: uma escrita que falha no meio (a segunda vista, um PermissionError) ainda é
    # desfeita e conferida pelo undo_browser_policy.
    if name not in _POLICY_NAME:
        _POLICY_NAME.append(name)
    for view in views.values():
        with winreg.CreateKeyEx(winreg.HKEY_LOCAL_MACHINE, WEBVIEW2_POLICY_KEY, 0,
                                winreg.KEY_SET_VALUE | view) as key:
            winreg.SetValueEx(key, name, 0, winreg.REG_SZ, arguments)


def undo_browser_policy(result):
    """A política de volta ao que era (o valor, ou a falta dele, e as chaves que a fumaça criou), conferida pela
    leitura: result["argumentos_do_webview2"] = {"por", "desfeito"}."""
    record = result["argumentos_do_webview2"] = {"por": POLICY_WAY, "desfeito": True}
    if not _POLICY_NAME:
        return
    import winreg
    name = _POLICY_NAME[0]
    parts = WEBVIEW2_POLICY_KEY.split("\\")
    done = True
    for label, view in _policy_views().items():
        existing, value = _POLICY_BEFORE.get(label, (len(parts), None))
        try:
            if existing == len(parts) and value is not None:
                with winreg.OpenKeyEx(winreg.HKEY_LOCAL_MACHINE, WEBVIEW2_POLICY_KEY, 0,
                                      winreg.KEY_SET_VALUE | view) as key:
                    winreg.SetValueEx(key, name, 0, value[1], value[0])
            else:
                try:
                    with winreg.OpenKeyEx(winreg.HKEY_LOCAL_MACHINE, WEBVIEW2_POLICY_KEY, 0,
                                          winreg.KEY_SET_VALUE | view) as key:
                        winreg.DeleteValue(key, name)
                except FileNotFoundError:
                    pass
                # As chaves que a fumaça criou, da mais funda para cima, só se ficaram vazias.
                for depth in range(len(parts), existing, -1):
                    path = "\\".join(parts[:depth])
                    try:
                        with winreg.OpenKeyEx(winreg.HKEY_LOCAL_MACHINE, path, 0, winreg.KEY_READ | view) as key:
                            subkeys, values, _ = winreg.QueryInfoKey(key)
                        if subkeys or values:
                            break
                        winreg.DeleteKeyEx(winreg.HKEY_LOCAL_MACHINE, path, view, 0)
                    except FileNotFoundError:
                        continue
        except OSError as error:
            log("a politica do WebView2 (vista de %s bits) nao foi desfeita: %s" % (label, type(error).__name__))
        try:
            now = _policy_state(view, name)
        except OSError:
            now = None
        if now != (existing, value):
            done = False
    record["desfeito"] = done
    log("a politica do WebView2 da maquina: desfeita %s" % done)


def short_work_area(work, logical_height, dpi):
    """A área de trabalho (left, top, right, bottom) com a altura cortada em logical_height pixels lógicos."""
    left, top, right, bottom = work
    return (left, top, right, min(bottom, top + round(logical_height * dpi / 96.0)))


def inside(box, area):
    """A janela (x, y, largura, altura) inteira dentro da área (left, top, right, bottom)."""
    x, y, width, height = box
    left, top, right, bottom = area
    return x >= left and y >= top and x + width <= right and y + height <= bottom


# Os códigos do WM_NCHITTEST.
HIT_NAMES = {1: "HTCLIENT", 2: "HTCAPTION", 10: "HTLEFT", 11: "HTRIGHT", 12: "HTTOP", 13: "HTTOPLEFT", 14: "HTTOPRIGHT",
             15: "HTBOTTOM", 16: "HTBOTTOMLEFT", 17: "HTBOTTOMRIGHT", -1: "HTTRANSPARENT", 0: "HTNOWHERE"}


def border_points(outer, client):
    """Os pontos (da tela) das bordas e dos cantos de baixo e o código do WM_NCHITTEST esperado em cada um.

    outer: a janela (x, y, largura, altura) do GetWindowRect, com as bordas invisíveis; client: a área cliente na tela.
    Os lados e o pé ficam nas bordas invisíveis (fora da área cliente). A borda de cima fica dentro da área cliente,
    em cima do WebView2: ela vale pela zona da interface (zone_points), conferida com um arrasto de verdade."""
    x, y, width, height = outer
    right = x + width - 3
    bottom = y + height - 3
    middle_y = y + height // 2
    middle_x = x + width // 2
    return {
        "canto de baixo a direita": ((right, bottom), 17),
        "canto de baixo a esquerda": ((x + 2, bottom), 16),
        "esquerda": ((x + 2, middle_y), 10),
        "direita": ((right, middle_y), 11),
        "baixo": ((middle_x, bottom), 15),
    }


def zone_points(client):
    """Os pontos (da tela) das zonas de redimensionar da interface: o meio da faixa de cima e o canto do desenho."""
    cx, cy, cwidth, cheight = client
    return {"cima": (cx + cwidth // 2, cy + 2), "baixo-direita": (cx + cwidth - 6, cy + cheight - 6)}


def absolute_mouse(x, y, screen):
    """O ponto (x, y) da tela nas coordenadas absolutas do SendInput (0 a 65535 na tela principal)."""
    width, height = screen
    return (round(x * 65535 / max(1, width - 1)), round(y * 65535 / max(1, height - 1)))


def window_size_for(client_logical, dpi, frame):
    """O tamanho da janela (físico, para o SetWindowPos) com a área da interface de client_logical pixels lógicos.

    frame: quanto a janela tem a mais que a área cliente (largura, altura), em pixels físicos."""
    width, height = client_logical
    return (round(width * dpi / 96.0) + frame[0], round(height * dpi / 96.0) + frame[1])


def logical_size(width, height, dpi):
    """O tamanho em pixels lógicos (96 DPI = 100%) de uma janela de width x height pixels físicos."""
    if dpi <= 0:
        raise ValueError("DPI invalido: %r" % dpi)
    return (round(width * 96.0 / dpi), round(height * 96.0 / dpi))


def near(actual, expected, tolerance=1):
    return all(abs(a - e) <= tolerance for a, e in zip(actual, expected))


def has_event(events, prefix):
    return any(event == prefix or event.startswith(prefix + " ") for event in events)


def count_events(events, name):
    return sum(1 for event in events if event == name or event.startswith(name + " "))


def log(text):
    print("[fumaca] " + text, flush=True)


def wait_for(condition, timeout, interval=0.25, pump=None):
    """Repete condition() até ela devolver algo verdadeiro ou o tempo acabar; pump(ms) espera (o Playwright precisa
    receber os eventos enquanto espera)."""
    deadline = time.monotonic() + timeout
    while True:
        value = condition()
        if value:
            return value
        if time.monotonic() >= deadline:
            return value
        if pump:
            pump(int(interval * 1000))
        else:
            time.sleep(interval)


# ---- Registrador falso ----

def registrar_command(python, port, control_port, log_file, video_port=REGISTRAR_VIDEO_PORT):
    """A linha de comando do registrador falso: a porta SIP, os ramais, a senha, a porta de controle, o arquivo do
    User-Agent e a PORTA do vídeo (sem ela, o RINGVIDEO responde "ERR no-video")."""
    return [python, str(HERE / "fake_registrar.py"), "--port", str(port), "--user", RAMAL + "," + DESTINO,
            "--password", SENHA, "--control-port", str(control_port), "--log", str(log_file),
            "--video-port", str(video_port)]


class Registrar:
    """O registrador falso (fake_registrar.py) e a porta de controle dele."""

    def __init__(self, control_port, port=5060, python=sys.executable, start=True, log_dir=None,
                 video_port=REGISTRAR_VIDEO_PORT):
        self.control_port = control_port
        self.process = None
        if start:
            log_dir = pathlib.Path(log_dir or tempfile.mkdtemp(prefix="starsonic-registrador-"))
            command = registrar_command(python, port, control_port, log_dir / "user-agent.txt", video_port)
            self.process = subprocess.Popen(command)
            if not wait_for(self._listening, 15):
                self.stop()
                raise SmokeFailure("o registrador falso nao abriu a porta de controle %d" % control_port)

    def _listening(self):
        if self.process and self.process.poll() is not None:
            raise SmokeFailure("o registrador falso saiu com o codigo %s" % self.process.returncode)
        try:
            with socket.create_connection(("127.0.0.1", self.control_port), timeout=1):
                return True
        except OSError:
            return False

    def command(self, line):
        """Manda um comando e devolve as linhas da resposta (o LOG vai até o END, que fica de fora)."""
        with socket.create_connection(("127.0.0.1", self.control_port), timeout=5) as connection:
            connection.sendall((line + "\n").encode("utf-8"))
            reader = connection.makefile("r", encoding="utf-8", newline="\n")
            if line.split()[0] != "LOG":
                return [reader.readline().rstrip("\r\n")]
            lines = []
            while True:
                current = reader.readline()
                if not current or current.rstrip("\r\n") == "END":
                    return lines
                lines.append(current.rstrip("\r\n"))

    def events(self):
        return self.command("LOG")

    def stop(self):
        if self.process and self.process.poll() is None:
            self.process.terminate()
            try:
                self.process.wait(10)
            except subprocess.TimeoutExpired:
                self.process.kill()


# ---- Win32 (só no Windows) ----

class Win32:
    def __init__(self):
        import ctypes
        from ctypes import wintypes
        self.ctypes = ctypes
        self.wintypes = wintypes
        self.user32 = ctypes.WinDLL("user32", use_last_error=True)
        # As medidas em pixels físicos (sem a virtualização do DPI para este processo).
        try:
            self.user32.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))   # PER_MONITOR_AWARE_V2
        except AttributeError:
            pass
        self.user32.GetForegroundWindow.restype = wintypes.HWND
        self.user32.GetDpiForWindow.argtypes = [wintypes.HWND]
        self.user32.GetDpiForWindow.restype = wintypes.UINT
        self.enum_proc = ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)

    def windows(self, class_name, pid=None):
        found = []
        wintypes = self.wintypes

        def callback(hwnd, _):
            name = self.ctypes.create_unicode_buffer(256)
            self.user32.GetClassNameW(hwnd, name, 256)
            if name.value == class_name:
                owner = wintypes.DWORD()
                self.user32.GetWindowThreadProcessId(hwnd, self.ctypes.byref(owner))
                if pid is None or owner.value == pid:
                    found.append(hwnd)
            return True

        self.user32.EnumWindows(self.enum_proc(callback), 0)
        return found

    def rect(self, hwnd):
        value = self.wintypes.RECT()
        self.user32.GetWindowRect(hwnd, self.ctypes.byref(value))
        return (value.left, value.top, value.right - value.left, value.bottom - value.top)

    def client(self, hwnd):
        value = self.wintypes.RECT()
        self.user32.GetClientRect(hwnd, self.ctypes.byref(value))
        return (value.right - value.left, value.bottom - value.top)

    def client_box(self, hwnd):
        """A área cliente na tela: (x, y, largura, altura)."""
        origin = self.wintypes.POINT(0, 0)
        self.user32.ClientToScreen(hwnd, self.ctypes.byref(origin))
        width, height = self.client(hwnd)
        return (origin.x, origin.y, width, height)

    def hit_test(self, hwnd, x, y):
        """O WM_NCHITTEST da janela no ponto (x, y) da tela."""
        result = self.ctypes.c_size_t()
        lparam = ((y & 0xFFFF) << 16) | (x & 0xFFFF)
        self.user32.SendMessageTimeoutW.argtypes = [self.wintypes.HWND, self.wintypes.UINT, self.wintypes.WPARAM,
                                                    self.wintypes.LPARAM, self.wintypes.UINT, self.wintypes.UINT,
                                                    self.ctypes.POINTER(self.ctypes.c_size_t)]
        if not self.user32.SendMessageTimeoutW(hwnd, 0x0084, 0, lparam, 0x0002, 5000, self.ctypes.byref(result)):
            return None
        value = result.value & 0xFFFFFFFF
        return value - (1 << 32) if value >= (1 << 31) else value

    def window_from_point(self, x, y):
        self.user32.WindowFromPoint.argtypes = [self.wintypes.POINT]
        self.user32.WindowFromPoint.restype = self.wintypes.HWND
        return self.user32.WindowFromPoint(self.wintypes.POINT(x, y)) or 0

    def root(self, hwnd):
        self.user32.GetAncestor.argtypes = [self.wintypes.HWND, self.wintypes.UINT]
        self.user32.GetAncestor.restype = self.wintypes.HWND
        return self.user32.GetAncestor(hwnd, 2) or 0   # GA_ROOT

    def screen_size(self):
        return (int(self.user32.GetSystemMetrics(0)), int(self.user32.GetSystemMetrics(1)))

    def mouse(self, flags, x=None, y=None):
        """Um evento do mouse pelo SendInput (MOUSEEVENTF_*); com (x, y), absoluto na tela."""
        ctypes, wintypes = self.ctypes, self.wintypes

        class MOUSEINPUT(ctypes.Structure):
            _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD),
                        ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ctypes.c_size_t)]

        class INPUT(ctypes.Structure):
            _fields_ = [("type", wintypes.DWORD), ("mi", MOUSEINPUT)]

        dx = dy = 0
        if x is not None:
            dx, dy = absolute_mouse(x, y, self.screen_size())
            flags |= 0x0001 | 0x8000   # MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE
        event = INPUT(0, MOUSEINPUT(dx, dy, 0, flags, 0, 0))   # INPUT_MOUSE
        return int(self.user32.SendInput(1, ctypes.byref(event), ctypes.sizeof(INPUT)))

    def drag(self, start, end, steps=10):
        """Um arrasto de verdade com o botão esquerdo: aperta em start, anda até end e solta."""
        sent = self.mouse(0, *start)
        time.sleep(0.3)
        sent += self.mouse(0x0002)   # MOUSEEVENTF_LEFTDOWN
        time.sleep(0.6)               # o mousedown vai pela ponte até a janela, que começa o redimensionar
        for step in range(1, steps + 1):
            x = start[0] + (end[0] - start[0]) * step // steps
            y = start[1] + (end[1] - start[1]) * step // steps
            sent += self.mouse(0, x, y)
            time.sleep(0.05)
        time.sleep(0.3)
        sent += self.mouse(0x0004)   # MOUSEEVENTF_LEFTUP
        time.sleep(0.5)
        return sent

    def keys(self, events):
        """Teclas de verdade pelo SendInput: (código virtual, solta?) para cada evento. Devolve quantos entraram."""
        ctypes, wintypes = self.ctypes, self.wintypes

        class MOUSEINPUT(ctypes.Structure):
            _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD),
                        ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ctypes.c_size_t)]

        class KEYBDINPUT(ctypes.Structure):
            _fields_ = [("wVk", wintypes.WORD), ("wScan", wintypes.WORD), ("dwFlags", wintypes.DWORD),
                        ("time", wintypes.DWORD), ("dwExtraInfo", ctypes.c_size_t)]

        # O INPUT é uma união: o tamanho que o SendInput confere é o do maior (o do mouse).
        class EVENT(ctypes.Union):
            _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT)]

        class INPUT(ctypes.Structure):
            _fields_ = [("type", wintypes.DWORD), ("u", EVENT)]

        sent = 0
        for vk, up in events:
            scan = int(self.user32.MapVirtualKeyW(vk, 0)) & 0xFFFF   # MAPVK_VK_TO_VSC
            key = KEYBDINPUT(vk, scan, 0x0002 if up else 0, 0, 0)    # KEYEVENTF_KEYUP
            event = INPUT(1, EVENT(ki=key))                           # INPUT_KEYBOARD
            sent += int(self.user32.SendInput(1, ctypes.byref(event), ctypes.sizeof(INPUT)))
            time.sleep(0.05)
        return sent

    def focus(self):
        """A janela com o foco do teclado na thread em primeiro plano (GetGUIThreadInfo)."""
        ctypes, wintypes = self.ctypes, self.wintypes

        class GUITHREADINFO(ctypes.Structure):
            _fields_ = [("cbSize", wintypes.DWORD), ("flags", wintypes.DWORD), ("hwndActive", wintypes.HWND),
                        ("hwndFocus", wintypes.HWND), ("hwndCapture", wintypes.HWND), ("hwndMenuOwner", wintypes.HWND),
                        ("hwndMoveSize", wintypes.HWND), ("hwndCaret", wintypes.HWND), ("rcCaret", wintypes.RECT)]

        info = GUITHREADINFO()
        info.cbSize = ctypes.sizeof(GUITHREADINFO)
        if not self.user32.GetGUIThreadInfo(0, ctypes.byref(info)):
            return 0
        return info.hwndFocus or 0

    def ctrl_key(self, letter):
        """Ctrl + a letra, pelo teclado de verdade (na janela em primeiro plano)."""
        vk = ord(letter.upper())
        return self.keys([(0x11, False), (vk, False), (vk, True), (0x11, True)])   # VK_CONTROL

    def set_size(self, hwnd, width, height):
        """SetWindowPos com o tamanho (físico) da janela inteira, sem mover."""
        flags = 0x0002 | 0x0004 | 0x0010   # SWP_NOMOVE | SWP_NOZORDER | SWP_NOACTIVATE
        return bool(self.user32.SetWindowPos(hwnd, None, 0, 0, width, height, flags))

    def dpi(self, hwnd):
        return int(self.user32.GetDpiForWindow(hwnd))

    def visible(self, hwnd):
        return bool(self.user32.IsWindowVisible(hwnd))

    def minimized(self, hwnd):
        return bool(self.user32.IsIconic(hwnd))

    def foreground(self):
        return self.user32.GetForegroundWindow() or 0

    def minimize(self, hwnd):
        self.user32.ShowWindow(hwnd, 6)   # SW_MINIMIZE

    def restore(self, hwnd):
        self.user32.ShowWindow(hwnd, 9)   # SW_RESTORE

    def device_change(self, hwnd):
        """WM_DEVICECHANGE com DBT_DEVNODES_CHANGED (o que o Windows manda quando um headset entra ou sai)."""
        result = self.wintypes.DWORD()
        self.user32.SendMessageTimeoutW.argtypes = [self.wintypes.HWND, self.wintypes.UINT, self.wintypes.WPARAM,
                                                    self.wintypes.LPARAM, self.wintypes.UINT, self.wintypes.UINT,
                                                    self.ctypes.POINTER(self.wintypes.DWORD)]
        # SMTO_ABORTIFHUNG, 5 s.
        return bool(self.user32.SendMessageTimeoutW(hwnd, 0x0219, 0x0007, 0, 0x0002, 5000, self.ctypes.byref(result)))

    def work_area(self):
        value = self.wintypes.RECT()
        self.user32.SystemParametersInfoW(0x0030, 0, self.ctypes.byref(value), 0)   # SPI_GETWORKAREA
        return (value.left, value.top, value.right, value.bottom)

    def set_work_area(self, area):
        value = self.wintypes.RECT(*area)
        # SPI_SETWORKAREA, com o WM_SETTINGCHANGE para as janelas abertas (SPIF_SENDCHANGE).
        if not self.user32.SystemParametersInfoW(0x002F, 0, self.ctypes.byref(value), 0x0002):
            raise SmokeFailure("SPI_SETWORKAREA %s recusado (erro %d)" % (area, self.ctypes.get_last_error()))

    def system_dpi(self):
        try:
            return int(self.user32.GetDpiForSystem())
        except AttributeError:
            return 96

    def describe(self, hwnd):
        if not hwnd:
            return "nenhuma"
        name = self.ctypes.create_unicode_buffer(256)
        self.user32.GetClassNameW(hwnd, name, 256)
        title = self.ctypes.create_unicode_buffer(256)
        self.user32.GetWindowTextW(hwnd, title, 256)
        return "0x%x [%s] '%s'" % (hwnd, name.value, title.value)

    def owner(self, hwnd):
        """A dona da janela (GW_OWNER); 0 sem dona."""
        self.user32.GetWindow.argtypes = [self.wintypes.HWND, self.wintypes.UINT]
        self.user32.GetWindow.restype = self.wintypes.HWND
        return self.user32.GetWindow(hwnd, 4) or 0   # GW_OWNER

    def child_texts(self, hwnd):
        """Os textos das janelas filhas, as de outro processo também (o WM_GETTEXT, que o Windows leva de um processo ao
        outro): (classe, texto) de cada uma com texto."""
        ctypes, wintypes = self.ctypes, self.wintypes
        children = []

        def callback(child, _):
            children.append(child)
            return True

        self.user32.EnumChildWindows(hwnd, self.enum_proc(callback), 0)
        self.user32.SendMessageTimeoutW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM,
                                                    wintypes.UINT, wintypes.UINT, ctypes.POINTER(ctypes.c_size_t)]
        found = []
        for child in children:
            name = ctypes.create_unicode_buffer(256)
            self.user32.GetClassNameW(child, name, 256)
            text = ctypes.create_unicode_buffer(1024)
            copied = ctypes.c_size_t()
            # WM_GETTEXT, com SMTO_ABORTIFHUNG e 2 s.
            if self.user32.SendMessageTimeoutW(child, 0x000D, 1024, ctypes.addressof(text), 0x0002, 2000,
                                               ctypes.byref(copied)) and text.value:
                found.append((name.value, text.value))
        return found

    def close(self, hwnd):
        """WM_CLOSE pela fila da janela (numa janela de arquivo do Windows, o Cancelar)."""
        return bool(self.user32.PostMessageW(hwnd, 0x0010, 0, 0))

    def hold_file(self, path):
        """Abre o arquivo como o Excel abre uma planilha aberta nele: para ler e escrever, e os outros só podem ler
        (FILE_SHARE_READ). Devolve o handle, para o release_file."""
        ctypes, wintypes = self.ctypes, self.wintypes
        kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
        kernel32.CreateFileW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, wintypes.LPVOID,
                                         wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE]
        kernel32.CreateFileW.restype = wintypes.HANDLE
        # GENERIC_READ | GENERIC_WRITE, FILE_SHARE_READ, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL.
        handle = kernel32.CreateFileW(str(path), 0x80000000 | 0x40000000, 0x00000001, None, 3, 0x80, None)
        if not handle or handle == ctypes.c_void_p(-1).value:
            raise SmokeFailure("o arquivo %s nao abriu como no Excel (erro %d)" % (path, ctypes.get_last_error()))
        return handle

    def release_file(self, handle):
        kernel32 = self.ctypes.WinDLL("kernel32", use_last_error=True)
        kernel32.CloseHandle.argtypes = [self.wintypes.HANDLE]
        kernel32.CloseHandle(handle)


def webview_processes():
    """Quantos msedgewebview2.exe do app (a pasta de dados ...\\Starsonic Phone\\WebView2) estão abertos."""
    script = ("@(Get-CimInstance Win32_Process -Filter \"Name='msedgewebview2.exe'\" | Where-Object { "
              "$_.CommandLine -like '*Starsonic Phone\\WebView2*' }).Count")
    output = subprocess.run(["powershell", "-NoProfile", "-Command", script], capture_output=True, text=True,
                            timeout=60).stdout.strip()
    try:
        return int(output or "0")
    except ValueError:
        return 0


def count_lines(text, phrase):
    """Quantas linhas do diagnostico.log têm o texto."""
    return sum(1 for line in text.splitlines() if phrase in line)


def has_version_query(url):
    """A página do app aberta com a versão na URL (index.html?v=<versão>)."""
    query = url.split("#")[0].partition("?")[2]
    return any(part.startswith("v=") and len(part) > 2 for part in query.split("&"))


def browser_process(rows, app_pid):
    """O processo do navegador do WebView2 do app: o msedgewebview2.exe filho dele, sem --type= (os outros são os da
    página, da GPU...). rows: (pid, pid do pai, linha de comando)."""
    for pid, parent, command in rows:
        if parent == app_pid and "--type=" not in command:
            return pid
    return None


def webview_process_rows():
    """(pid, pid do pai, linha de comando) de cada msedgewebview2.exe do app."""
    script = ("Get-CimInstance Win32_Process -Filter \"Name='msedgewebview2.exe'\" | Where-Object { "
              "$_.CommandLine -like '*Starsonic Phone\\WebView2*' } | ForEach-Object { "
              "'{0}|{1}|{2}' -f $_.ProcessId, $_.ParentProcessId, $_.CommandLine }")
    output = subprocess.run(["powershell", "-NoProfile", "-Command", script], capture_output=True, text=True,
                            timeout=60).stdout
    rows = []
    for line in output.splitlines():
        parts = line.strip().split("|", 2)
        if len(parts) == 3 and parts[0].isdigit() and parts[1].isdigit():
            rows.append((int(parts[0]), int(parts[1]), parts[2]))
    return rows


def wait_app_gone(exe, timeout=40):
    """Fecha o app aberto (o que o instalador abriu, por exemplo) e espera o WebView2 dele sair: os argumentos da
    política só valem para um WebView2 que ainda não está aberto."""
    subprocess.run([str(exe), "--sair"], timeout=30)
    if not wait_for(lambda: webview_processes() == 0, timeout, interval=1):
        raise SmokeFailure("o WebView2 de um app anterior continua aberto")


def cdp_ready():
    try:
        with urllib.request.urlopen(CDP_URL + "/json/version", timeout=2) as response:
            return json.loads(response.read().decode("utf-8"))
    except (OSError, ValueError):
        return None


def page_url(page):
    """A URL de agora da página. O Playwright só atualiza o page.url quando processa os eventos do CDP (o time.sleep
    não processa): uma página pega no meio da navegação ficaria about:blank para sempre; o location.href pergunta à
    página."""
    try:
        return page.evaluate("() => location.href")
    except Exception:   # noqa: BLE001 - a página ainda carregando, ou caindo
        return page.url


def find_page(browser, suffix, timeout, pump):
    def look():
        for context in browser.contexts:
            for page in context.pages:
                if page.url.split("?")[0].endswith(suffix) or page_url(page).split("?")[0].endswith(suffix):
                    return page
        return None

    page = wait_for(look, timeout, interval=0.5, pump=pump)
    if not page:
        urls = [page.url for context in browser.contexts for page in context.pages]
        raise SmokeFailure("a pagina %s nao abriu no WebView2 (paginas: %s)" % (suffix, urls))
    return page


class App:
    """O StarsonicPhone.exe aberto por este teste, com o CDP."""

    def __init__(self, exe, data_dir, extra_environment=None):
        self.exe = pathlib.Path(exe)
        environment, arguments = launch_environment(os.environ, extra_environment)
        # Os argumentos pela política da máquina, logo antes do processo (o WebView2 a lê quando o app o abre).
        write_browser_policy(self.exe, arguments)
        log("abrindo %s --dados %s (%s)" % (self.exe, data_dir, arguments))
        self.process = subprocess.Popen([str(self.exe), "--dados", str(data_dir)], env=environment,
                                        cwd=str(self.exe.parent))

    def quit(self):
        result = subprocess.run([str(self.exe), "--sair"], timeout=30)
        if result.returncode != 0:
            raise SmokeFailure("--sair terminou com o codigo %d" % result.returncode)
        try:
            code = self.process.wait(30)
        except subprocess.TimeoutExpired:
            raise SmokeFailure("o app nao fechou 30 s depois do --sair")
        if code != 0:
            raise SmokeFailure("o app fechou com o codigo %d" % code)

    def kill(self):
        if self.process.poll() is None:
            self.process.kill()


def connect(pw, timeout=90):
    if not wait_for(cdp_ready, timeout, interval=0.5):
        raise SmokeFailure("o DevTools do WebView2 nao respondeu em %s (%d s)" % (CDP_URL, timeout))
    log("CDP: %s" % cdp_ready().get("Browser"))
    return pw.chromium.connect_over_cdp(CDP_URL, timeout=30000)


def screenshot(page, folder, name, result):
    path = pathlib.Path(folder) / name
    page.screenshot(path=str(path), timeout=20000)
    result.setdefault("capturas", []).append(name)
    log("captura %s" % path)


def measure(win, hwnd, page):
    x, y, width, height = win.rect(hwnd)
    dpi = win.dpi(hwnd)
    client = win.client(hwnd)
    view = page.evaluate("() => ({dpr: window.devicePixelRatio, w: window.innerWidth, h: window.innerHeight})")
    return {
        "janela": [width, height],
        "posicao": [x, y],
        "cliente": list(client),
        "dpi": dpi,
        # O tamanho da janela é o da área da interface (a área cliente): as bordas de redimensionar ficam fora dela.
        "logicos": list(logical_size(client[0], client[1], dpi)),
        "area_cliente": list(win.client_box(hwnd)),
        "devicePixelRatio": view["dpr"],
        "viewport": [view["w"], view["h"]],
    }


def check_size(info, label, logical=LOGICAL_SIZE):
    if not near(info["logicos"], logical):
        raise SmokeFailure("%s: a janela tem %sx%s logicos (esperado %dx%d): %s"
                           % (label, info["logicos"][0], info["logicos"][1], logical[0], logical[1], info))
    # A interface ocupa a janela inteira: o viewport, na escala do WebView2, é a área cliente (sem moldura).
    drawn = [round(value * info["devicePixelRatio"]) for value in info["viewport"]]
    if not near(drawn, info["cliente"], tolerance=2):
        raise SmokeFailure("%s: a interface (%s pixels) nao ocupa a janela (%s): %s" % (label, drawn, info["cliente"], info))


LAYOUT_SCRIPT = """() => {
  const box = (e) => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.width, r.height]; };
  const keys = Array.from(document.querySelectorAll('.keys .key')).map(box);
  const middle = document.querySelector('.teclado-meio');
  return {
    viewport: [innerWidth, innerHeight],
    keys,
    middle: box(middle),
    middleScrolls: middle.scrollHeight > middle.clientHeight + 0.5,
    call: box(document.querySelector('button.btn-call')),
    redial: document.querySelector('button.btn-redial') ? box(document.querySelector('button.btn-redial')) : null,
    layout: document.querySelector('.win').dataset.layout || null,
    nav: box(document.querySelector('nav.nav')),
  };
}"""


def check_keypad_layout(layout, label):
    """As 12 teclas, o Rediscar, o Ligar e a navegação inteiros na interface, nessa ordem, sem um cobrir o outro."""
    width, height = layout["viewport"]

    def visible(box):
        x, y, w, h = box
        return x >= -0.5 and y >= -0.5 and x + w <= width + 0.5 and y + h <= height + 0.5

    keys = layout["keys"]
    if len(keys) != 12 or not all(visible(key) for key in keys):
        raise SmokeFailure("%s: as teclas nao estao inteiras na interface: %s" % (label, layout))
    if layout["middleScrolls"]:
        raise SmokeFailure("%s: as teclas so aparecem rolando: %s" % (label, layout))
    for name in ("call", "redial", "nav"):
        if not layout.get(name) or not visible(layout[name]):
            raise SmokeFailure("%s: %s fora da interface: %s" % (label, name, layout))
    keys_bottom = max(key[1] + key[3] for key in keys)
    call, redial, nav = layout["call"], layout["redial"], layout["nav"]
    if keys_bottom > call[1] + 0.5 or call[1] + call[3] > nav[1] + 0.5:
        raise SmokeFailure("%s: o teclado, o Ligar e a navegacao se cobrem: %s" % (label, layout))
    if keys_bottom > redial[1] + 0.5 or redial[1] + redial[3] > nav[1] + 0.5 or redial[0] + redial[2] > call[0] + 0.5:
        raise SmokeFailure("%s: o Rediscar cobre o teclado, o Ligar ou a navegacao: %s" % (label, layout))


def main_window(win, pid, timeout=30):
    hwnd = wait_for(lambda: next(iter(win.windows(WINDOW_CLASS, pid)), None), timeout)
    if not hwnd:
        raise SmokeFailure("a janela de classe '%s' nao apareceu" % WINDOW_CLASS)
    return hwnd


def meeting_inputs(args, exe):
    """O programa do chat do --chat, conferido com a interface instalada ao lado do exe. O item 13 precisa dele: sem
    ele, a fumaça falha logo, antes de abrir qualquer coisa."""
    if not args.chat:
        raise SmokeFailure("falta o --chat: o programa do chat da fumaca")
    chat = pathlib.Path(args.chat)
    if not chat.is_file():
        raise SmokeFailure("o programa do chat da fumaca nao existe: %s" % chat)
    if not (exe.parent / "ui" / "index.html").is_file():
        raise SmokeFailure("a interface nao foi instalada: falta %s" % (exe.parent / "ui" / "index.html"))
    return chat


def run_smoke(args, result):
    from playwright.sync_api import sync_playwright

    win = Win32()
    exe = pathlib.Path(args.exe).resolve()
    chat = meeting_inputs(args, exe)
    data_dir = pathlib.Path(tempfile.mkdtemp(prefix="starsonic-fumaca-"))
    result["dados"] = str(data_dir)
    capturas = pathlib.Path(args.capturas)
    wait_app_gone(exe)
    registrar = Registrar(args.controle, python=args.python)
    app = None
    try:
        with sync_playwright() as pw:
            # 1. Primeira abertura, a 100%.
            app = App(exe, data_dir)
            browser = connect(pw)
            page = find_page(browser, "/index.html", 60, lambda ms: time.sleep(ms / 1000.0))
            context_pump = page.wait_for_timeout
            hwnd = main_window(win, app.process.pid)
            result["janela"] = win.describe(hwnd)

            page.locator("#entrar-servidor").wait_for(timeout=60000)
            page.locator("#entrar-servidor").fill(SERVER)
            page.locator("#entrar-ramal").fill(RAMAL)
            page.locator("#entrar-senha").fill(SENHA)
            page.locator("form button[type=submit]").click()
            page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
            log("entrou: '%s'" % CONNECTED)
            info = measure(win, hwnd, page)
            result["escala_100"] = info
            log("100%%: %s" % info)
            check_size(info, "100%")
            check_keypad_layout(page.evaluate(LAYOUT_SCRIPT), "100%")
            screenshot(page, capturas, "janela-principal.png", result)

            # 2. Ligação feita para 2002.
            page.locator('input[aria-label="Número"]').fill(DESTINO)
            page.locator("button.btn-call").click()
            page.get_by_text(IN_CALL, exact=True).first.wait_for(timeout=30000)
            if not wait_for(lambda: has_event(registrar.events(), "inv-in %s 200" % DESTINO), 20, pump=context_pump):
                raise SmokeFailure("o registrador nao atendeu a ligacao para %s: %s" % (DESTINO, registrar.events()))
            page.wait_for_timeout(1500)   # o cronômetro da ligação já corre
            screenshot(page, capturas, "ligacao.png", result)
            page.get_by_role("button", name="Desligar", exact=True).click()
            if not wait_for(lambda: count_events(registrar.events(), "bye-in") >= 1, 20, pump=context_pump):
                raise SmokeFailure("o BYE da ligacao para %s nao chegou: %s" % (DESTINO, registrar.events()))
            page.locator("button.btn-call").wait_for(timeout=20000)
            log("ligacao para %s: Em ligacao, o 200 e o BYE" % DESTINO)

            # 3. Ligação recebida com a janela minimizada: o aviso, o foco e o Atender do aviso.
            notice_page = find_page(browser, "/aviso.html", 30, context_pump)
            win.minimize(hwnd)
            if not wait_for(lambda: win.minimized(hwnd), 10, pump=context_pump):
                raise SmokeFailure("a janela principal nao minimizou")
            page.wait_for_timeout(1000)
            before = win.foreground()
            reply = registrar.command("RING " + RAMAL)
            if reply != ["OK"]:
                raise SmokeFailure("RING %s: %s" % (RAMAL, reply))
            notice = wait_for(lambda: next((h for h in win.windows(NOTICE_CLASS, app.process.pid) if win.visible(h)),
                                           None), 20, pump=context_pump)
            if not notice:
                raise SmokeFailure("o aviso de ligacao recebida nao apareceu")
            notice_page.locator('[role="alertdialog"]').wait_for(timeout=15000)
            name = notice_page.locator(".aviso-nome").inner_text()
            if name != CALLER_NAME:
                raise SmokeFailure("o aviso mostra '%s' (esperado '%s')" % (name, CALLER_NAME))
            page.wait_for_timeout(1000)
            after = win.foreground()
            notice_rect = win.rect(notice)
            result["aviso"] = {
                "janela": win.describe(notice),
                "posicao_tamanho": list(notice_rect),
                "primeiro_plano_antes": win.describe(before),
                "primeiro_plano_com_o_aviso": win.describe(after),
            }
            log("aviso %s em %s; primeiro plano antes %s, com o aviso %s"
                % (win.describe(notice), notice_rect, win.describe(before), win.describe(after)))
            if after != before:
                raise SmokeFailure("o aviso mudou a janela em primeiro plano: antes %s, depois %s"
                                   % (win.describe(before), win.describe(after)))
            screenshot(notice_page, capturas, "aviso.png", result)
            notice_page.get_by_role("button", name="Atender").click()
            if not wait_for(lambda: has_event(registrar.events(), "inv-out %s 200" % RAMAL), 20, pump=context_pump):
                raise SmokeFailure("a ligacao recebida nao foi atendida pelo aviso: %s" % registrar.events())
            restored = wait_for(lambda: win.visible(hwnd) and not win.minimized(hwnd), 10, pump=context_pump)
            page.get_by_text(IN_CALL, exact=True).first.wait_for(timeout=20000)
            hidden = wait_for(lambda: not win.visible(notice), 10, pump=context_pump)
            answered = win.foreground()
            result["aviso"].update({
                "primeiro_plano_depois_de_atender": win.describe(answered),
                "janela_principal_na_frente": answered == hwnd,
                "janela_principal_restaurada": bool(restored),
                "aviso_escondido_depois_de_atender": bool(hidden),
            })
            log("depois do Atender: primeiro plano %s, principal restaurada %s, aviso escondido %s"
                % (win.describe(answered), bool(restored), bool(hidden)))
            if not restored:
                raise SmokeFailure("a janela principal nao voltou depois do Atender do aviso")
            if not hidden:
                raise SmokeFailure("o aviso continua visivel depois do Atender")
            page.get_by_role("button", name="Desligar", exact=True).click()
            if not wait_for(lambda: count_events(registrar.events(), "bye-in") >= 2, 20, pump=context_pump):
                raise SmokeFailure("o BYE da ligacao recebida nao chegou: %s" % registrar.events())
            page.locator("button.btn-call").wait_for(timeout=20000)

            # 3b. (0.3.0) Os avisos de licença do Windows pelo fetch da página (a tela de Licenças), o aviso com a oferta
            # de vídeo (222 de altura) e o download do H.264 da Cisco.
            problems = []
            check_license_notices(page, result.setdefault("video", {}), problems)
            check_video_notice(win, hwnd, browser, page, registrar, result["video"], problems)
            check_h264_download(data_dir, result["video"], problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: os avisos de licenca vieram inteiros, o aviso com video tem 222 de altura e o Atender com video, "
                "e o H.264 da Cisco foi tratado")

            # 3c. (0.4.0) A sala de vídeo de verdade: dois convidados, o mosaico na memória do remoto e as linhas do log.
            check_room(page, registrar, data_dir, capturas, result, result.setdefault("sala", {}), problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: a sala de video montou com 2 convidados, o mosaico chegou a memoria do remoto e o Encerrar desligou os dois")
            result["registrador"] = registrar.events()
            browser.close()
            app.quit()
            log("fechou com --sair")

            # 4. A área de trabalho baixa (a de 1920x1080 a 150% tem uns 672 lógicos; aqui, 640): a janela cabe nela.
            if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
                raise SmokeFailure("o WebView2 da primeira abertura nao saiu")
            original = win.work_area()
            short = short_work_area(original, SHORT_HEIGHT, win.system_dpi())
            try:
                win.set_work_area(short)
                log("area de trabalho %s -> %s" % (original, win.work_area()))
                app = App(exe, data_dir)
                browser = connect(pw)
                page = find_page(browser, "/index.html", 60, lambda ms: time.sleep(ms / 1000.0))
                hwnd = main_window(win, app.process.pid)
                page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
                page.wait_for_timeout(500)
                info = measure(win, hwnd, page)
                layout = page.evaluate(LAYOUT_SCRIPT)
                result["area_curta"] = dict(info, area_de_trabalho=list(short), interface=layout)
                log("area curta: %s" % info)
                if not inside(tuple(info["area_cliente"]), short):
                    raise SmokeFailure("a janela %s nao cabe na area de trabalho %s" % (info, short))
                check_size(info, "area curta", (LOGICAL_SIZE[0], SHORT_HEIGHT))
                check_keypad_layout(layout, "area curta")
                screenshot(page, capturas, "janela-principal-curta.png", result)
                # A área de trabalho volta (o WM_SETTINGCHANGE): a janela volta aos 720.
                win.set_work_area(original)
                if not wait_for(lambda: near(logical_size(*win.client(hwnd), win.dpi(hwnd)), LOGICAL_SIZE), 10,
                                pump=page.wait_for_timeout):
                    raise SmokeFailure("a janela nao voltou aos 720 com a area de trabalho de volta: %s"
                                       % measure(win, hwnd, page))
                page.wait_for_timeout(500)
                info = measure(win, hwnd, page)
                result["area_restaurada"] = info
                log("area de volta: %s" % info)
                check_size(info, "area de volta")
            finally:
                win.set_work_area(original)
            browser.close()
            app.quit()
            app = None
            log("OK: entrou, ligou, desligou, recebeu pelo aviso e coube na area de trabalho baixa")

            # 6b. O tamanho da janela (rc.2).
            problems = []
            run_resize(pw, win, exe, data_dir, capturas, result, problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: as bordas redimensionam, o Compacto e o Minimo cabem, o minimo segura e o tamanho volta")

            # 7 e 8. A recuperação do WebView2, os dispositivos de som e o fechamento com o Sair travado.
            app = run_recovery(pw, win, exe, data_dir, registrar, capturas, result, problems)
            app = None
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: versao na URL, dispositivos relidos, o WebView2 voltou duas vezes e o Sair travado fechou")

            # 9. (rc.3) O Ctrl + P, o administrador, o BLF de um atalho e a internet que cai e volta.
            run_rc3(pw, win, exe, data_dir, registrar, capturas, result, problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: o Ctrl + P abriu o administrador sem imprimir, o BLF mostrou Livre e Ocupado, a bolinha ficou "
                "cinza sem internet e voltou ao verde, e a pagina do aviso ignorou o Ctrl + P")

            # 10. (Ruling 16) O servidor por nome: o teste DNS de verdade.
            run_dns_name(pw, exe, capturas, result, problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: a conta pelo nome %s registrou, o teste DNS respondeu e a bolinha ficou verde" % DNS_NAME)

            # 11. (rc.4) A lista da empresa de um caminho local e as janelas de arquivo. Por último: os RING de antes
            # esperam o nome da central ("Cliente Teste"), e com a lista o nome seria o da empresa.
            run_rc4(pw, win, exe, data_dir, registrar, capturas, result, problems)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: a lista da empresa veio do caminho (tambem aberto como no Excel), os erros do caminho apareceram, "
                "o nome dela chegou a recebida, as janelas de arquivo abriram e cancelaram, e o --sair fechou com uma "
                "delas aberta")

            # 13. (0.5.0) A reunião dentro da janela do app (reuniao_fumaca.py recebe este módulo: um import daria uma
            # segunda cópia dele, com outra SmokeFailure).
            from reuniao_fumaca import run_meeting
            run_meeting(sys.modules[__name__], pw, win, exe, capturas, result, problems, chat)
            if problems:
                raise SmokeFailure("; ".join(problems))
            log("OK: a pagina da reuniao abriu no quadro da janela do app, a camera, o microfone, o alto-falante e a "
                "tela chegaram a ela pela regra do app, e as recusas aconteceram")
    finally:
        if app:
            app.kill()
        registrar.stop()
        show_log(data_dir / "diagnostico.log")
        undo_browser_policy(result)


PAGE_STATE_SCRIPT = """() => ({
  url: location.href,
  viewport: [innerWidth, innerHeight],
  dpr: devicePixelRatio,
  layout: (document.querySelector('.win') || {dataset: {}}).dataset.layout || null,
  pronto: document.body.dataset.pronto || null,
  texto: (document.querySelector('header') || document.body).innerText.slice(0, 300),
})"""


def wait_connected(page, capturas, result, label, timeout=40000):
    """Espera o "Conectado" na interface; sem ele, guarda o que a página mostrava (e uma captura) antes de falhar."""
    try:
        page.get_by_text(CONNECTED).first.wait_for(timeout=timeout)
    except Exception:
        try:
            state = page.evaluate(PAGE_STATE_SCRIPT)
        except Exception as error:   # noqa: BLE001
            state = {"erro": str(error)}
        result.setdefault("sem_conectado", {})[label] = state
        log("%s: sem '%s' na interface: %s" % (label, CONNECTED, state))
        try:
            screenshot(page, capturas, "sem-conectado-%s.png" % label.replace(" ", "-"), result)
        except Exception:   # noqa: BLE001
            pass
        raise


def resize_to(win, hwnd, page, client_logical):
    """Muda a janela para a área da interface de client_logical lógicos e espera o viewport seguir."""
    x, y, width, height = win.rect(hwnd)
    client = win.client(hwnd)
    frame = (width - client[0], height - client[1])
    target = window_size_for(client_logical, win.dpi(hwnd), frame)
    if not win.set_size(hwnd, *target):
        raise SmokeFailure("SetWindowPos %s recusado" % (target,))
    wanted = list(client_logical)
    wait_for(lambda: near(measure(win, hwnd, page)["viewport"], wanted), 10, pump=page.wait_for_timeout)
    page.wait_for_timeout(700)   # o layout novo e o tamanho gravado (500 ms depois do último WM_SIZE)
    return measure(win, hwnd, page)


def drag_zone(win, hwnd, page, data_dir, edge, delta, record, problems):
    """Arrasta a zona `edge` da interface por `delta` pixels e confere que a janela mudou de tamanho.

    Se o SendInput nem chega à página (nenhum "redimensionar: <borda>" no diagnóstico), o mousedown vai pelo CDP na
    zona e só a chegada do "resize" ao C++ é conferida (o tamanho não muda sem o botão apertado de verdade)."""
    client = win.client_box(hwnd)
    start = zone_points(client)[edge]
    end = (start[0] + delta[0], start[1] + delta[1])
    owner = win.window_from_point(*start)
    line = "redimensionar: %s" % edge
    before = count_lines(read_log(data_dir), line)
    sent = win.drag(start, end)
    page.wait_for_timeout(500)
    after = win.client_box(hwnd)
    reached = count_lines(read_log(data_dir), line) > before
    info = {"ponto": list(start), "janela_no_ponto": win.describe(owner), "da_janela": win.root(owner) == hwnd,
            "sendinput": sent, "antes": list(client), "depois": list(after), "resize_chegou": reached}
    record[edge] = info
    log("arrasto %s: %s" % (edge, info))
    if win.root(owner) != hwnd:
        problems.append("o ponto da zona %s %s e de %s, nao da janela do app" % (edge, start, win.describe(owner)))
    changed_width = abs(after[2] - client[2]) >= 20
    changed_height = abs(after[3] - client[3]) >= 20
    changed = changed_height if edge == "cima" else (changed_width and changed_height)
    if reached:
        if not changed:
            problems.append("o arrasto na zona %s chegou ao C++ e a janela nao mudou de tamanho: %s -> %s"
                            % (edge, client, after))
        return
    # O SendInput não chegou à página no runner: o mousedown pelo CDP.
    zone = page.locator('[data-resize="%s"]' % edge)
    box = zone.bounding_box()
    page.mouse.move(box["x"] + box["width"] / 2, box["y"] + box["height"] / 2)
    page.mouse.down()
    page.mouse.up()
    arrived = wait_for(lambda: count_lines(read_log(data_dir), line) > before, 10, pump=page.wait_for_timeout)
    info.update({"pelo_cdp": True, "resize_chegou_pelo_cdp": bool(arrived)})
    log("arrasto %s: o SendInput nao chegou a pagina; pelo CDP: %s" % (edge, bool(arrived)))
    if not arrived:
        problems.append("o mousedown na zona %s nao mandou o resize ao C++ ('%s' no diagnostico.log)" % (edge, line))


def run_resize(pw, win, exe, data_dir, capturas, result, problems):
    """O item 6b: as bordas, os layouts Compacto e Mínimo, o mínimo e o tamanho gravado. Os problemas vão para
    problems."""
    sleep = lambda ms: time.sleep(ms / 1000.0)   # noqa: E731
    resize = result.setdefault("tamanho", {})
    app = App(exe, data_dir)
    try:
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        hwnd = main_window(win, app.process.pid)
        page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
        page.wait_for_timeout(500)

        # As bordas e os cantos: o WM_NCHITTEST e quem está no canto de baixo a direita.
        outer = win.rect(hwnd)
        client = win.client_box(hwnd)
        hits = {}
        for name, ((x, y), expected) in border_points(outer, client).items():
            code = win.hit_test(hwnd, x, y)
            hits[name] = HIT_NAMES.get(code, str(code))
            if code != expected:
                problems.append("WM_NCHITTEST %s (%d, %d): %s (esperado %s)"
                                % (name, x, y, hits[name], HIT_NAMES[expected]))
        corner = border_points(outer, client)["canto de baixo a direita"][0]
        owner = win.window_from_point(*corner)
        resize["bordas"] = dict(hits, janela=list(outer), area_cliente=list(client),
                                canto_de_baixo_a_direita=win.describe(owner))
        log("bordas: %s" % resize["bordas"])
        if owner != hwnd:
            problems.append("o canto de baixo a direita e de %s, nao da janela %s (o WebView2 engole a borda)"
                            % (win.describe(owner), win.describe(hwnd)))

        # A faixa de cima e o canto do desenho: zonas da interface, em cima do WebView2, com um arrasto de verdade.
        resize["arrastos"] = {}
        for edge, delta in (("cima", (0, 50)), ("baixo-direita", (-40, -40))):
            drag_zone(win, hwnd, page, data_dir, edge, delta, resize["arrastos"], problems)
        resize_to(win, hwnd, page, LOGICAL_SIZE)

        # O Compacto e o Mínimo.
        for size, expected, name in (((340, 560), "compacto", "janela-compacta.png"),
                                     ((300, 440), "minimo", "janela-minima.png")):
            info = resize_to(win, hwnd, page, size)
            layout = page.evaluate(LAYOUT_SCRIPT)
            resize["%dx%d" % size] = dict(info, interface=layout)
            log("%dx%d: %s, layout %s" % (size[0], size[1], info, layout.get("layout")))
            if not near(info["logicos"], size):
                problems.append("a janela pedida em %dx%d ficou com %s logicos" % (size[0], size[1], info["logicos"]))
            if layout.get("layout") != expected:
                problems.append("em %dx%d o layout e %s (esperado %s)" % (size[0], size[1], layout.get("layout"), expected))
            try:
                check_keypad_layout(layout, "%dx%d" % size)
            except SmokeFailure as error:
                problems.append(str(error))
            screenshot(page, capturas, name, result)

        # Abaixo do mínimo: a janela fica nos 300x440.
        info = resize_to(win, hwnd, page, (200, 300))
        resize["abaixo_do_minimo"] = info
        log("pedido 200x300: %s" % info)
        if not near(info["logicos"], (300, 440)):
            problems.append("a janela foi abaixo do minimo de 300x440: %s logicos" % info["logicos"])

        # O tamanho gravado volta depois de fechar e abrir.
        resize_to(win, hwnd, page, (340, 560))
        page.wait_for_timeout(1000)
        browser.close()
        app.quit()
        app = None
        if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
            problems.append("o WebView2 antes de abrir de novo nao saiu")
        app = App(exe, data_dir)
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        hwnd = main_window(win, app.process.pid)
        page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
        page.wait_for_timeout(500)
        info = measure(win, hwnd, page)
        resize["depois_de_abrir_de_novo"] = info
        log("aberto de novo: %s" % info)
        if not near(info["logicos"], (340, 560)):
            problems.append("o tamanho gravado (340x560) nao voltou: %s logicos" % info["logicos"])
        # De volta ao padrão para o resto da fumaça.
        info = resize_to(win, hwnd, page, LOGICAL_SIZE)
        if not near(info["logicos"], LOGICAL_SIZE):
            problems.append("a janela nao voltou aos 400x720: %s" % info["logicos"])
        page.wait_for_timeout(1000)
        browser.close()
        app.quit()
        app = None
        if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
            problems.append("o WebView2 do teste do tamanho nao saiu")
    finally:
        if app:
            app.kill()


def read_log(data_dir):
    try:
        return (pathlib.Path(data_dir) / "diagnostico.log").read_text(encoding="utf-8", errors="replace")
    except OSError:
        return ""


def ring_and_reject(win, hwnd, browser, registrar, pump, label, problems):
    """Um RING com a janela minimizada: o aviso aparece e o Recusar dele recusa (486). False se nao deu."""
    notice_page = find_page(browser, "/aviso.html", 30, pump)
    win.minimize(hwnd)
    wait_for(lambda: win.minimized(hwnd), 10, pump=pump)
    refused_before = count_events(registrar.events(), "inv-out %s 486" % RAMAL)
    reply = registrar.command("RING " + RAMAL)
    if reply != ["OK"]:
        problems.append("%s: RING %s: %s" % (label, RAMAL, reply))
        return False
    notice = wait_for(lambda: next((h for h in win.windows(NOTICE_CLASS) if win.visible(h)), None), 20, pump=pump)
    if not notice:
        problems.append("%s: o aviso de ligacao recebida nao apareceu" % label)
        return False
    try:
        notice_page.locator('[role="alertdialog"]').wait_for(timeout=15000)
        notice_page.get_by_role("button", name="Recusar").click(timeout=10000)
    except Exception as error:   # noqa: BLE001
        problems.append("%s: o aviso nao recusou: %s" % (label, error))
        return False
    if not wait_for(lambda: count_events(registrar.events(), "inv-out %s 486" % RAMAL) > refused_before, 20, pump=pump):
        problems.append("%s: o Recusar do aviso nao chegou ao registrador: %s" % (label, registrar.events()))
        return False
    wait_for(lambda: not win.visible(notice), 10, pump=pump)
    # A janela volta do minimizado: o WebView2 que abrir depois (o navegador novo) pega o tamanho de verdade da área
    # da interface, e não o da janela minimizada (com ele, a interface cairia no layout Mínimo).
    win.restore(hwnd)
    wait_for(lambda: not win.minimized(hwnd), 10, pump=pump)
    log("%s: o RING mostrou o aviso e o Recusar dele recusou" % label)
    return True


# ---- (0.3.0) O vídeo: as memórias das vistas, o aviso com a oferta de vídeo e o download do H.264 ----

# Guarda a primeira memória que chegar à página daqui em diante: o additionalData e o tamanho dela.
VIDEO_BUFFER_LISTEN_SCRIPT = """() => {
  window.__fumacaMemoria = null;
  window.chrome.webview.addEventListener('sharedbufferreceived', (evento) => {
    if (window.__fumacaMemoria === null) {
      window.__fumacaMemoria = {dados: evento.additionalData, bytes: evento.getBuffer().byteLength};
    }
  });
}"""

VIDEO_BUFFER_READ_SCRIPT = "() => window.__fumacaMemoria"

VIDEO_VIEWS_SCRIPT = """([pagina, vistas]) => window.chrome.webview.postMessage({v: 1, cmd: 'videoViews', pagina, vistas})"""


def video_buffer_problems(label, vista, info):
    """Os problemas de uma memória de vídeo que chegou à página (a lista vazia: está certa). `info` é o que o
    VIDEO_BUFFER_LISTEN_SCRIPT guardou ({"dados": o additionalData, "bytes": o tamanho}), ou None se ela não chegou."""
    if info is None:
        return ["%s: a memoria da vista %s nao chegou em 15 s" % (label, vista)]
    problems = []
    dados = info.get("dados")
    esperado = {"v": 1, "type": "videoBuffer", "vista": vista, "bytes": VIDEO_BUFFER_BYTES}
    if dados != esperado:
        problems.append("%s: o additionalData da memoria da vista %s e %s (esperado %s)" % (label, vista, dados, esperado))
    size = info.get("bytes")
    if not isinstance(size, int) or size < VIDEO_BUFFER_BYTES:
        problems.append("%s: a memoria da vista %s tem %s bytes (esperado pelo menos %d)"
                        % (label, vista, size, VIDEO_BUFFER_BYTES))
    return problems


# (Ruling 20) Os avisos de licença do Windows como a tela de Licenças os lê: o fetch do arquivo, do mesmo lugar da
# página, no WebView2 de verdade (o primeiro fetch local da página). A condição da licença da Cisco depende do texto
# inteiro: ele começa com o OpenH264 e tem a libvpx e a libyuv.
LICENSE_NOTICES_FILE = "assets/licencas-windows.txt"
LICENSE_NOTICES_START = "OpenH264 2.6.0"
LICENSE_NOTICES_PARTS = ("libvpx 1.16.0", "libyuv 1678")
LICENSE_NOTICES_SCRIPT = """async (arquivo) => {
  const resposta = await fetch(arquivo);
  return {ok: resposta.ok, status: resposta.status, texto: await resposta.text()};
}"""


def license_notice_problems(result):
    """Os problemas dos avisos de licença que a página leu (a lista vazia: estão certos). `result` é o que o
    LICENSE_NOTICES_SCRIPT devolveu ({"ok", "status", "texto"}), ou None se o evaluate falhou."""
    if not isinstance(result, dict):
        return ["os avisos de licenca (%s) nao foram lidos pela pagina" % LICENSE_NOTICES_FILE]
    problems = []
    if result.get("ok") is not True or result.get("status") != 200:
        problems.append("o fetch de %s respondeu ok=%s e status %s (esperado 200)"
                        % (LICENSE_NOTICES_FILE, result.get("ok"), result.get("status")))
    text = result.get("texto")
    text = text if isinstance(text, str) else ""
    if not text.startswith(LICENSE_NOTICES_START):
        problems.append("%s nao comeca com '%s'" % (LICENSE_NOTICES_FILE, LICENSE_NOTICES_START))
    for part in LICENSE_NOTICES_PARTS:
        if part not in text:
            problems.append("%s nao tem '%s'" % (LICENSE_NOTICES_FILE, part))
    return problems


def check_license_notices(page, record, problems):
    """Lê os avisos de licença do Windows pelo fetch da página principal, como a tela de Licenças, e confere o texto."""
    try:
        result = page.evaluate(LICENSE_NOTICES_SCRIPT, LICENSE_NOTICES_FILE)
    except Exception as error:   # noqa: BLE001
        log("avisos de licenca: o fetch da pagina falhou: %s" % error)
        result = None
    if isinstance(result, dict):
        text = result.get("texto")
        record["licencas"] = {"ok": result.get("ok"), "status": result.get("status"),
                              "caracteres": len(text) if isinstance(text, str) else None}
    else:
        record["licencas"] = None
    log("avisos de licenca: %s" % record["licencas"])
    problems.extend(license_notice_problems(result))


def h264_download_result(log_text):
    """O fim do download do H.264 da Cisco pelo diagnóstico: "instalado", "falhou" (a última das duas linhas que
    aparecer) ou None (nenhuma: o download não ligou)."""
    result = None
    for line in log_text.splitlines():
        if H264_INSTALLED in line:
            result = "instalado"
        elif H264_FAILED in line:
            result = "falhou"
    return result


def check_video_buffers(page, notice_page, label, record, problems):
    """Pede ao executavel, pelo CDP, a memoria de uma vista em cada pagina (o `local` na principal e o `porteiro` no
    aviso), confere o additionalData e o tamanho do que chega, e tira a vista de novo."""
    for target, name, vista in ((page, "principal", "local"), (notice_page, "aviso", "porteiro")):
        where = "%s (%s)" % (label, name)
        try:
            target.evaluate(VIDEO_BUFFER_LISTEN_SCRIPT)
            target.evaluate(VIDEO_VIEWS_SCRIPT, [name, [vista]])
            info = wait_for(lambda: target.evaluate(VIDEO_BUFFER_READ_SCRIPT), 15, pump=target.wait_for_timeout)
            info = info or None
            record["memoria_%s_%s" % (name, label.replace(" ", "_"))] = info
            log("memoria da vista %s na pagina %s (%s): %s" % (vista, name, label, info))
            problems.extend(video_buffer_problems(label + " na pagina " + name, vista, info))
        except Exception as error:   # noqa: BLE001
            problems.append("%s: a memoria da vista %s: %s" % (where, vista, error))
        finally:
            try:
                target.evaluate(VIDEO_VIEWS_SCRIPT, [name, []])
            except Exception:   # noqa: BLE001
                pass


def check_video_notice(win, hwnd, browser, page, registrar, record, problems):
    """Com a janela principal minimizada, o RINGVIDEO (uma oferta de VP8) mostra o aviso com o Atender com vídeo, a área
    da janela do aviso tem 222 pixels lógicos de altura (a da janela principal é medida do mesmo jeito) e o Recusar encerra."""
    notice_page = find_page(browser, "/aviso.html", 30, page.wait_for_timeout)
    win.minimize(hwnd)
    wait_for(lambda: win.minimized(hwnd), 10, pump=page.wait_for_timeout)
    refused_before = count_events(registrar.events(), "inv-out %s 486" % RAMAL)
    reply = registrar.command("RINGVIDEO %s %s VP8" % (RAMAL, VIDEO_CALLER))
    if reply != ["OK"]:
        problems.append("aviso com video: RINGVIDEO %s %s VP8: %s" % (RAMAL, VIDEO_CALLER, reply))
        return
    try:
        notice = wait_for(lambda: next((h for h in win.windows(NOTICE_CLASS) if win.visible(h)), None), 20,
                          pump=page.wait_for_timeout)
        if not notice:
            problems.append("aviso com video: o aviso de ligacao recebida nao apareceu")
            return
        notice_page.locator('[role="alertdialog"]').wait_for(timeout=15000)
        try:
            notice_page.get_by_role("button", name="Atender com vídeo", exact=True).wait_for(timeout=10000)
        except Exception as error:   # noqa: BLE001
            problems.append("aviso com video: o aviso nao tem o Atender com video: %s" % error)
        # A página pede a altura (o noticeHeight) depois de desenhar: espera o executável dar a ela.
        measure_notice = lambda: logical_size(*win.client(notice), win.dpi(notice))   # noqa: E731
        wait_for(lambda: abs(measure_notice()[1] - VIDEO_NOTICE_HEIGHT) <= 1, 10, pump=page.wait_for_timeout)
        size = measure_notice()
        record["aviso_com_video"] = {"logicos": list(size), "dpi": win.dpi(notice), "cliente": list(win.client(notice))}
        log("aviso com video: %sx%s logicos" % size)
        if abs(size[1] - VIDEO_NOTICE_HEIGHT) > 1:
            problems.append("o aviso com video tem %s pixels logicos de altura (esperado %d)" % (size[1], VIDEO_NOTICE_HEIGHT))
        notice_page.get_by_role("button", name="Recusar").click(timeout=10000)
        if not wait_for(lambda: count_events(registrar.events(), "inv-out %s 486" % RAMAL) > refused_before, 20,
                        pump=page.wait_for_timeout):
            problems.append("aviso com video: o Recusar nao chegou ao registrador: %s" % registrar.events())
        wait_for(lambda: not win.visible(notice), 10, pump=page.wait_for_timeout)
    finally:
        if count_events(registrar.events(), "inv-out %s 486" % RAMAL) <= refused_before:
            registrar.command("HANGUP " + RAMAL)
        win.restore(hwnd)
        wait_for(lambda: not win.minimized(hwnd), 10, pump=page.wait_for_timeout)


def check_h264_download(data_dir, record, problems):
    """Espera ate 90 s uma linha `h264:` no diagnostico. O "instalado" vai para o registro; o "falhou" e so um aviso no
    log (a Cisco fora do ar nao derruba o CI); nenhuma das duas e um problema: o download nao ligou."""
    result = wait_for(lambda: h264_download_result(read_log(data_dir)), H264_WAIT, interval=1)
    record["h264"] = result
    if result == "instalado":
        log("H.264 da Cisco: instalado")
    elif result == "falhou":
        log("AVISO: o download do H.264 da Cisco falhou (a Cisco fora do ar nao derruba a fumaca)")
    else:
        problems.append("o diagnostico.log nao tem nenhuma linha 'h264:' em %d s: o download do H.264 nao ligou" % H264_WAIT)


# ---- (0.4.0) A sala de vídeo: o mosaico na memória do `remoto`, as cores dos convidados e as linhas `sala:` ----

ROOM_GUESTS = ("2002", "2004")   # a ligação com vídeo e o convidado que o Adicionar chama
# A cor de cada convidado (Y, U, V: o VIDEO SOURCE aceita de 16 a 235), e o que o mosaico desenha com elas: o 2002 em
# verde e o 2004 em branco.
ROOM_COLORS = {"2002": (145, 54, 34), "2004": (235, 128, 128)}
ROOM_MARK = 0x31565353
ROOM_WIDTH, ROOM_HEIGHT = 1280, 720
ROOM_COLOR_TOLERANCE = 8
ROOM_MOSAIC = "Mosaico da sala"
ROOM_CALLING = "Chamando…"
ROOM_WAIT = 30    # s: a sala montada com os dois convidados
ROOM_BYE_WAIT = 15   # s: o bye-in de cada convidado
ROOM_LOG_LINES = ("sala: comecou", "sala: entrou (2 na sala)", "sala: acabou")

# O init script fica instalado até o fim da sessão e guarda uma referência à última memória do `remoto` (`__fumacaSala`):
# é inofensivo, porque a sessão é curta, a memória é de um buffer pequeno e o runner é jogado fora logo depois.
# Guarda a memória mais nova do `remoto` que chegar à página (também depois de recarregada: o init script roda a cada
# carga) e lê o cabeçalho dela (u32 little-endian: a marca no byte 0, o seq no 4, a largura no 12, a altura no 16).
ROOM_BUFFER_INIT_SCRIPT = """(() => {
  window.__fumacaSala = null;
  try {
    window.chrome.webview.addEventListener('sharedbufferreceived', (evento) => {
      const dados = evento.additionalData;
      if (dados && dados.vista === 'remoto') window.__fumacaSala = {dados: dados, buffer: evento.getBuffer()};
    });
  } catch (erro) {}
})();"""

ROOM_BUFFER_READ_SCRIPT = """() => {
  const memoria = window.__fumacaSala;
  if (!memoria) return null;
  const d = new DataView(memoria.buffer);
  return {dados: memoria.dados, bytes: memoria.buffer.byteLength, marca: d.getUint32(0, true), seq: d.getUint32(4, true),
          largura: d.getUint32(12, true), altura: d.getUint32(16, true)};
}"""


def room_buffer_problems(info):
    """Os problemas do mosaico na memória do `remoto` (a lista vazia: está certo). `info` é o cabeçalho lido (o
    additionalData, os bytes, a marca, a largura e a altura) com os dois seq lidos 1 s um do outro em `seqs`, ou None se a
    memória não chegou."""
    if info is None:
        return ["sala: a memoria da vista remoto nao chegou em 15 s"]
    problems = []
    dados = info.get("dados")
    esperado = {"v": 1, "type": "videoBuffer", "vista": "remoto", "bytes": VIDEO_BUFFER_BYTES}
    if dados != esperado:
        problems.append("sala: o additionalData da memoria da vista remoto e %s (esperado %s)" % (dados, esperado))
    size = info.get("bytes")
    if not isinstance(size, int) or size < VIDEO_BUFFER_BYTES:
        problems.append("sala: a memoria da vista remoto tem %s bytes (esperado pelo menos %d)" % (size, VIDEO_BUFFER_BYTES))
    if info.get("marca") != ROOM_MARK:
        problems.append("sala: a marca do cabecalho e %s (esperado %s)" % (info.get("marca"), hex(ROOM_MARK)))
    if (info.get("largura"), info.get("altura")) != (ROOM_WIDTH, ROOM_HEIGHT):
        problems.append("sala: o mosaico e de %sx%s (esperado %dx%d)"
                        % (info.get("largura"), info.get("altura"), ROOM_WIDTH, ROOM_HEIGHT))
    seqs = info.get("seqs")
    if (not isinstance(seqs, (list, tuple)) or len(seqs) != 2
            or not all(isinstance(value, int) and value > 0 and value % 2 == 0 for value in seqs)):
        problems.append("sala: os seq do mosaico (%s) nao sao dois numeros pares maiores que 0" % (seqs,))
    elif seqs[1] <= seqs[0]:
        problems.append("sala: o seq do mosaico parou em %s (lido de novo 1 s depois: %s)" % (seqs[0], seqs[1]))
    return problems


def room_log_problems(log_text, numbers):
    """Os problemas das linhas `sala:` do diagnóstico: cada uma das três (começou, entrou com 2 na sala e acabou) tem de
    estar, e nenhuma linha `sala:` leva um dos `numbers` (o diagnóstico não guarda número de ninguém)."""
    lines = [line for line in log_text.splitlines() if "sala:" in line]
    problems = []
    for wanted in ROOM_LOG_LINES:
        if not any(wanted in line for line in lines):
            problems.append("o diagnostico.log nao tem a linha '%s'" % wanted)
    for line in lines:
        for number in numbers:
            if number in line:
                problems.append("a linha do diagnostico '%s' leva o numero %s" % (line.strip(), number))
    return problems


def i420_to_rgb(y, u, v):
    """A conversão BT.601 de faixa limitada que a página faz (windows/ui/src/video/desenho.ts)."""
    c = 1.164 * (y - 16)
    d, e = u - 128, v - 128
    clamp = lambda value: min(255, max(0, int(value + 0.5)))   # noqa: E731
    return (clamp(c + 1.596 * e), clamp(c - 0.392 * d - 0.813 * e), clamp(c + 2.017 * d))


def png_pixel(path, x, y):
    """O (R, G, B) do pixel (x, y) de um PNG de 8 bits sem entrelaçamento (o que o screenshot do Playwright grava), só
    com a zlib: o Pillow não vai ao runner. Devolve também a largura e a altura: ((R, G, B), largura, altura)."""
    data = pathlib.Path(path).read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("nao e um PNG: %s" % path)
    position, header, idat = 8, None, []
    while position < len(data):
        size, kind = struct.unpack(">I4s", data[position:position + 8])
        body = data[position + 8:position + 8 + size]
        position += 12 + size
        if kind == b"IHDR":
            header = struct.unpack(">IIBBBBB", body)
        elif kind == b"IDAT":
            idat.append(body)
    width, height, depth, color_type, _compression, _filter, interlace = header
    channels = {2: 3, 6: 4}.get(color_type)
    if depth != 8 or channels is None or interlace != 0:
        raise ValueError("PNG nao suportado: profundidade %d, tipo %d, entrelacamento %d" % (depth, color_type, interlace))
    raw = zlib.decompress(b"".join(idat))
    stride = width * channels
    previous = bytearray(stride)
    for row in range(y + 1):
        start = row * (stride + 1)
        kind, line = raw[start], bytearray(raw[start + 1:start + 1 + stride])
        for i in range(stride):
            left = line[i - channels] if i >= channels else 0
            up = previous[i]
            upper_left = previous[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + left) & 255
            elif kind == 2:
                line[i] = (line[i] + up) & 255
            elif kind == 3:
                line[i] = (line[i] + ((left + up) >> 1)) & 255
            elif kind == 4:
                p = left + up - upper_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upper_left)
                line[i] = (line[i] + (left if pa <= pb and pa <= pc else up if pb <= pc else upper_left)) & 255
        previous = line
    return (tuple(previous[x * channels:x * channels + 3]), width, height)


def read_room_header(page, timeout=15):
    """O cabeçalho da memória do `remoto` com o seq par (o escritor do executável grava o seq ímpar enquanto escreve), ou
    None se a memória não chegou."""
    def read():
        info = page.evaluate(ROOM_BUFFER_READ_SCRIPT)
        return info if info and info["seq"] % 2 == 0 and info["seq"] > 0 else None
    return wait_for(read, timeout, interval=0.05, pump=page.wait_for_timeout) or None


def room_guest(page, number):
    return page.get_by_role("group", name=ROOM_MOSAIC, exact=True).get_by_role("group", name=number, exact=True)


def room_video_counts(registrar):
    """O que o registrador viu do vídeo de cada convidado (os datagramas e os quadros-chave que o app mandou a ele) e o
    fim do log dele: o que a fumaça anota quando a imagem de um convidado não chega."""
    counts = {}
    for number in ROOM_GUESTS:
        counts[number] = {"datagramas": registrar.command("VIDEO PACKETS " + number),
                          "quadros_chave": registrar.command("VIDEO KEYFRAMES " + number)}
    counts["registrador"] = registrar.events()[-12:]
    return counts


def check_room_colors(page, registrar, capturas, h264_installed, record, problems):
    """Com o H.264 instalado, o meio de cada `Vídeo de <número>` fica perto da cor do convidado (± 8) numa captura."""
    if not h264_installed:
        log("AVISO: sem o H.264 da Cisco, a sala so confere o cabecalho da memoria (as cores ficam de fora)")
        return
    # O quadro de um convidado só ganha a imagem (o "Vídeo de <número>") quando o primeiro quadro dele chega ao núcleo: até
    # lá o quadro mostra "Sem vídeo".
    images = {number: page.get_by_role("img", name="Vídeo de " + number, exact=True) for number in ROOM_COLORS}
    if not wait_for(lambda: all(image.count() == 1 for image in images.values()), ROOM_WAIT, pump=page.wait_for_timeout):
        missing = [number for number, image in images.items() if image.count() != 1]
        page.screenshot(path=str(pathlib.Path(capturas) / "sala-sem-imagem.png"), timeout=20000)
        record["sem_imagem"] = room_video_counts(registrar)
        log("sala: sem imagem de %s: %s" % (", ".join(missing), record["sem_imagem"]))
        problems.append("sala: sem o 'Vídeo de %s' em %d s (o quadro do convidado segue sem imagem): %s"
                        % (" nem de ".join(missing), ROOM_WAIT, page.get_by_role("group", name=ROOM_MOSAIC, exact=True).inner_text()))
        return
    page.wait_for_timeout(1000)   # alguns quadros desenhados na imagem
    path = pathlib.Path(capturas) / "sala-cores.png"
    page.screenshot(path=str(path), timeout=20000)
    scale = None
    seen = {}
    for number, color in ROOM_COLORS.items():
        box = images[number].bounding_box(timeout=10000)
        if box is None:
            problems.append("sala: o 'Vídeo de %s' nao esta na tela" % number)
            continue
        centre = (box["x"] + box["width"] / 2, box["y"] + box["height"] / 2)
        if scale is None:
            width = page.evaluate("() => window.innerWidth")
            scale = png_pixel(path, 0, 0)[1] / float(width)
        pixel, _, _ = png_pixel(path, int(centre[0] * scale), int(centre[1] * scale))
        wanted = i420_to_rgb(*color)
        seen[number] = {"visto": list(pixel), "esperado": list(wanted)}
        if any(abs(a - b) > ROOM_COLOR_TOLERANCE for a, b in zip(pixel, wanted)):
            problems.append("sala: o meio do 'Vídeo de %s' e %s (esperado perto de %s)" % (number, pixel, wanted))
    record["cores"] = seen
    log("sala: cores no meio dos quadros: %s" % seen)


def check_room(page, registrar, data_dir, capturas, result, record, problems):
    """A sala de vídeo de verdade (item 12 da docstring). No `finally`, as cores voltam ao padrão no registrador."""
    h264_installed = result.get("video", {}).get("h264") == "instalado"
    try:
        # 1. O registrador manda a cor de cada convidado.
        for number, (y, u, v) in ROOM_COLORS.items():
            reply = registrar.command("VIDEO SOURCE %s color %d %d %d" % (number, y, u, v))
            if reply != ["OK"]:
                problems.append("sala: VIDEO SOURCE %s color %d %d %d: %s" % (number, y, u, v, reply))
                return
        page.add_init_script(ROOM_BUFFER_INIT_SCRIPT)

        # 2. A videochamada para o 2002 e o Adicionar pessoa para o 2004, pela interface.
        page.locator('input[aria-label="Número"]').fill(ROOM_GUESTS[0])
        page.get_by_role("button", name="Ligar com vídeo", exact=True).click(timeout=20000)
        add = page.get_by_role("button", name="Adicionar pessoa", exact=True)
        if not wait_for(lambda: add.count() == 1 and add.is_enabled(), ROOM_WAIT, pump=page.wait_for_timeout):
            problems.append("sala: o Adicionar pessoa nao ficou ativo em %d s" % ROOM_WAIT)
            return
        add.click(timeout=10000)
        field = page.get_by_role("combobox", name="Adicionar à sala", exact=True)
        field.fill(ROOM_GUESTS[1], timeout=10000)
        page.get_by_role("button", name="Adicionar", exact=True).click(timeout=10000)

        # 3. A sala: o mosaico com os dois quadros, o do 2004 sem o "Chamando…".
        mosaic = page.get_by_role("group", name=ROOM_MOSAIC, exact=True)
        mosaic.wait_for(timeout=ROOM_WAIT * 1000)
        for number in ROOM_GUESTS:
            room_guest(page, number).wait_for(timeout=ROOM_WAIT * 1000)
        if not wait_for(lambda: room_guest(page, ROOM_GUESTS[1]).get_by_text(ROOM_CALLING, exact=True).count() == 0,
                        ROOM_WAIT, pump=page.wait_for_timeout):
            problems.append("sala: o %s continua com o '%s' depois de %d s" % (ROOM_GUESTS[1], ROOM_CALLING, ROOM_WAIT))
            return
        log("sala: o mosaico com %s" % " e ".join(ROOM_GUESTS))
        screenshot(page, capturas, "sala.png", result)

        # 4. O mosaico na memória do remoto: recarrega a página (o ready entrega de novo as memórias, e ela volta à sala).
        page.reload(timeout=60000)
        mosaic.wait_for(timeout=ROOM_WAIT * 1000)
        for number in ROOM_GUESTS:
            room_guest(page, number).wait_for(timeout=ROOM_WAIT * 1000)
        first = read_room_header(page)
        info = None
        if first is not None:
            page.wait_for_timeout(1000)
            second = read_room_header(page)
            info = dict(first, seqs=[first["seq"], second["seq"] if second else None])
        record["mosaico"] = info
        log("sala: a memoria do remoto: %s" % info)
        problems.extend(room_buffer_problems(info))
        check_room_colors(page, registrar, capturas, h264_installed, record, problems)

        # 5. O Desligar, a pergunta e o Encerrar: o bye-in dos dois convidados.
        byes_before = count_events(registrar.events(), "bye-in")
        page.get_by_role("button", name="Desligar", exact=True).click(timeout=10000)
        page.get_by_role("alertdialog", name="Encerrar a sala para todos?").get_by_role(
            "button", name="Encerrar", exact=True).click(timeout=10000)
        for number in ROOM_GUESTS:
            if not wait_for(lambda: has_event(registrar.events(), "bye-in " + number), ROOM_BYE_WAIT,
                            pump=page.wait_for_timeout):
                problems.append("sala: o bye-in do %s nao chegou em %d s" % (number, ROOM_BYE_WAIT))
        record["byes"] = count_events(registrar.events(), "bye-in") - byes_before
        page.locator("button.btn-call").wait_for(timeout=20000)

        # 6. O diagnostico.log: as três linhas sala: e nenhum número nelas.
        wait_for(lambda: not room_log_problems(read_log(data_dir), ROOM_GUESTS), 10, interval=0.5)
        log_problems = room_log_problems(read_log(data_dir), ROOM_GUESTS)
        record["log"] = [line for line in read_log(data_dir).splitlines() if "sala:" in line]
        problems.extend(log_problems)
    except Exception as error:   # noqa: BLE001
        problems.append("sala: %s" % error)
    finally:
        # 7. Cada cor volta ao padrão, e uma sala que ficou de pé (a fumaça falhou no meio) é desligada.
        for number in ROOM_COLORS:
            try:
                registrar.command("VIDEO SOURCE %s default" % number)
            except Exception:   # noqa: BLE001
                pass
        try:
            if page.locator("button.btn-call").count() == 0:
                page.get_by_role("button", name="Desligar", exact=True).click(timeout=3000)
                page.get_by_role("alertdialog", name="Encerrar a sala para todos?").get_by_role(
                    "button", name="Encerrar", exact=True).click(timeout=3000)
                page.locator("button.btn-call").wait_for(timeout=10000)
        except Exception:   # noqa: BLE001
            pass


def wait_interface_again(data_dir, ready_before, timeout):
    """Espera o diagnostico.log ter mais um "interface pronta" que antes."""
    return wait_for(lambda: count_lines(read_log(data_dir), "interface pronta") > ready_before, timeout, interval=0.5)


def run_recovery(pw, win, exe, data_dir, registrar, capturas, result, problems):
    """Os itens 7 e 8 da fumaça. Os problemas vão para problems; devolve None (o app já fechou)."""
    sleep = lambda ms: time.sleep(ms / 1000.0)   # noqa: E731
    recovery = result.setdefault("recuperacao", {})
    app = App(exe, data_dir)
    try:
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        hwnd = main_window(win, app.process.pid)
        page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
        notice_page = find_page(browser, "/aviso.html", 30, page.wait_for_timeout)
        recovery["urls"] = [page.url, notice_page.url]
        log("paginas: %s" % recovery["urls"])
        for url in recovery["urls"]:
            if not has_version_query(url):
                problems.append("a pagina %s abriu sem a versao na URL (?v=)" % url)
        # (0.3.0) A memoria de cada vista chega a pagina dela, antes do navegador refeito.
        video = result.setdefault("video", {})
        check_video_buffers(page, notice_page, "antes do navegador refeito", video, problems)

        # Os dispositivos de som: tres avisos seguidos viram uma releitura so, fora da thread da janela.
        before = count_lines(read_log(data_dir), "som: os dispositivos foram relidos")
        for _ in range(3):
            if not win.device_change(hwnd):
                problems.append("WM_DEVICECHANGE nao foi entregue a janela")
            page.wait_for_timeout(200)
        page.wait_for_timeout(3000)
        rereads = count_lines(read_log(data_dir), "som: os dispositivos foram relidos") - before
        recovery["releituras_de_som"] = rereads
        log("WM_DEVICECHANGE x3: %d releitura(s) dos dispositivos de som" % rereads)
        if rereads != 1:
            problems.append("tres WM_DEVICECHANGE seguidos releram os dispositivos de som %d vez(es) (esperado 1)"
                            % rereads)

        # A pagina cai (o processo dela): ela volta e o aviso ainda aparece.
        ready_before = count_lines(read_log(data_dir), "interface pronta")
        try:
            page.context.new_cdp_session(page).send("Page.crash")
        except Exception as error:   # noqa: BLE001 - a sessao cai junto com a pagina
            log("Page.crash: %s" % type(error).__name__)
        if not wait_interface_again(data_dir, ready_before, 45):
            problems.append("a interface nao voltou depois de a pagina cair (Page.crash)")
        else:
            # A pagina que caiu fica marcada no Playwright: liga de novo pelo CDP para ver a que voltou.
            try:
                browser.close()
            except Exception:   # noqa: BLE001
                pass
            browser = connect(pw)
            page = find_page(browser, "/index.html", 30, sleep)
            page.get_by_text(CONNECTED).first.wait_for(timeout=30000)
            recovery["pagina_caiu"] = ring_and_reject(win, hwnd, browser, registrar, page.wait_for_timeout,
                                                      "depois do Page.crash", problems)

        # O navegador do WebView2 sai (o processo morto): o app abre outro, e a interface e o aviso voltam.
        rows = webview_process_rows()
        pid = browser_process(rows, app.process.pid)
        recovery["navegador"] = pid
        if not pid:
            problems.append("o processo do navegador do WebView2 do app nao foi achado: %s" % rows)
        else:
            ready_before = count_lines(read_log(data_dir), "interface pronta")
            restarts_before = count_lines(read_log(data_dir), "navegador reiniciado")
            try:
                browser.close()
            except Exception:   # noqa: BLE001
                pass
            subprocess.run(["taskkill", "/F", "/PID", str(pid)], capture_output=True, timeout=30)
            log("navegador do WebView2 (PID %d) encerrado" % pid)
            back = wait_for(lambda: count_lines(read_log(data_dir), "navegador reiniciado") > restarts_before and
                            count_lines(read_log(data_dir), "interface pronta") > ready_before, 60, interval=0.5)
            if not back:
                problems.append("a interface nao voltou depois de o navegador do WebView2 sair")
            elif app.process.poll() is not None:
                problems.append("o app fechou depois de o navegador do WebView2 sair (codigo %s)" % app.process.returncode)
            else:
                browser = connect(pw)
                page = find_page(browser, "/index.html", 60, sleep)
                wait_connected(page, capturas, result, "navegador novo")
                if not has_version_query(page.url):
                    problems.append("depois do navegador novo, a pagina abriu sem a versao na URL: %s" % page.url)
                # (0.3.0) E de novo, nas paginas achadas outra vez.
                check_video_buffers(page, find_page(browser, "/aviso.html", 30, page.wait_for_timeout),
                                    "depois do navegador refeito", result.setdefault("video", {}), problems)
                recovery["navegador_saiu"] = ring_and_reject(win, hwnd, browser, registrar, page.wait_for_timeout,
                                                             "depois do navegador novo", problems)
                screenshot(page, capturas, "navegador-reiniciado.png", result)
        try:
            browser.close()
        except Exception:   # noqa: BLE001
            pass
        app.quit()
        log("fechou com --sair")

        # 8. O Sair do menu da interface com a thread de comandos travada: o app fecha mesmo assim.
        if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
            problems.append("o WebView2 da abertura anterior nao saiu")
        forced_before = count_lines(read_log(data_dir), "fechamento forcado")
        app = App(exe, data_dir, {"STARSONIC_TRAVAR_SAIR": "1"})
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
        page.locator('button[aria-label="Menu"]').click()
        page.get_by_role("menuitem", name="Sair").click()
        started = time.monotonic()
        try:
            code = app.process.wait(40)
        except subprocess.TimeoutExpired:
            code = None
        took = time.monotonic() - started
        recovery["sair_travado"] = {"codigo": code, "segundos": round(took, 1)}
        log("Sair com a thread de comandos travada: codigo %s em %.1f s" % (code, took))
        try:
            browser.close()
        except Exception:   # noqa: BLE001
            pass
        if code is None:
            problems.append("o app nao fechou 40 s depois do Sair com a thread de comandos travada")
            app.kill()
            app.process.wait(30)
        else:
            if code != 0:
                problems.append("o Sair travado fechou com o codigo %s" % code)
            if took > 25:
                problems.append("o Sair travado levou %.1f s para fechar (limite 25)" % took)
        if count_lines(read_log(data_dir), "fechamento forcado") <= forced_before:
            problems.append("o diagnostico.log nao tem o 'fechamento forcado' do Sair travado")
        # Abre de novo: o mutex saiu junto com o processo.
        if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
            problems.append("o WebView2 do app travado nao saiu")
        app = App(exe, data_dir)
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        page.get_by_text(CONNECTED).first.wait_for(timeout=40000)
        log("o app abriu de novo depois do Sair travado")
        browser.close()
        app.quit()
        app = None
    finally:
        if app:
            app.kill()
    return None


# ---- rc.3: o Ctrl + P, a área do administrador, o BLF e a internet ----

# Conta os beforeprint da página (o começo de uma impressão): o Ctrl + P nunca imprime (spec 6.1 da rc.3).
PRINT_PROBE_SCRIPT = """() => {
  if (window.__fumacaImpressoes === undefined) {
    window.__fumacaImpressoes = 0;
    window.addEventListener('beforeprint', () => { window.__fumacaImpressoes += 1; });
  }
  return window.__fumacaImpressoes;
}"""

# A linha do estado da conta no cabeçalho e as classes da bolinha.
ACCOUNT_STATUS_SCRIPT = """() => {
  const sub = document.querySelector('header button.account .account-sub');
  const dot = document.querySelector('header button.account .dot');
  return {texto: sub ? sub.textContent : null, bolinha: dot ? dot.className : null};
}"""

# Guarda cada texto que a linha do estado mostra daqui em diante (o "Conectando…" dura pouco no registrador falso).
STATUS_HISTORY_SCRIPT = """() => {
  const read = () => {
    const sub = document.querySelector('header button.account .account-sub');
    return sub ? sub.textContent : null;
  };
  window.__fumacaEstados = [read()];
  new MutationObserver(() => {
    const seen = window.__fumacaEstados;
    const text = read();
    if (text !== seen[seen.length - 1]) seen.push(text);
  }).observe(document.body, {subtree: true, childList: true, characterData: true});
  return window.__fumacaEstados;
}"""


def account_dot(status):
    """A cor da bolinha da conta pelas classes dela (o accountDot da interface): "cinza" (dot-off), "verde"
    (dot-online), "vermelha" (dot-busy), "ciano" (só dot: conectando) ou None (sem a bolinha)."""
    names = ((status or {}).get("bolinha") or "").split()
    if "dot-off" in names:
        return "cinza"
    if "dot-online" in names:
        return "verde"
    if "dot-busy" in names:
        return "vermelha"
    return "ciano" if "dot" in names else None


def print_count(page, timeout=5000):
    """Quantas impressões a página começou (o PRINT_PROBE_SCRIPT, que passa a contar na primeira vez); None se a página
    não responde (presa numa impressão)."""
    try:
        page.wait_for_function("() => true", timeout=timeout)
        return page.evaluate(PRINT_PROBE_SCRIPT)
    except Exception:   # noqa: BLE001
        return None


def run_rc3(pw, win, exe, data_dir, registrar, capturas, result, problems):
    """O item 9 (rc.3). Os problemas vão para problems (um passo que quebra não esconde os outros); o app fecha no fim."""
    sleep = lambda ms: time.sleep(ms / 1000.0)   # noqa: E731
    record = result.setdefault("rc3", {})
    app = App(exe, data_dir, {ADMIN_PASSWORD_VARIABLE: TEST_ADMIN_PASSWORD})
    try:
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        hwnd = main_window(win, app.process.pid)
        wait_connected(page, capturas, result, "rc3")
        steps = (
            ("Ctrl + P na janela principal", lambda: check_ctrl_p(win, exe, hwnd, page, record, problems)),
            ("area do administrador", lambda: open_admin_with_blf(page, capturas, result, record, problems)),
            ("BLF do atalho", lambda: check_blf_shortcut(page, registrar, capturas, result, record, problems)),
            ("internet", lambda: check_internet_hook(exe, page, data_dir, capturas, result, record, problems)),
            ("Ctrl + P na pagina do aviso (CDP)",
             lambda: check_ctrl_p_notice_page(win, hwnd, browser, page, registrar, record, problems)),
        )
        for name, step in steps:
            try:
                step()
            except Exception as error:   # noqa: BLE001
                problems.append("%s: %s: %s" % (name, type(error).__name__, error))
                log("%s quebrou: %s: %s" % (name, type(error).__name__, error))
        try:
            browser.close()
        except Exception:   # noqa: BLE001
            pass
        app.quit()
        app = None
    finally:
        if app:
            app.kill()


def check_ctrl_p(win, exe, hwnd, page, record, problems):
    """O Ctrl + P na janela principal abre o diálogo "Área do administrador" e não imprime. Pelo teclado de verdade,
    com a janela na frente (o caminho do WebView2 que imprimiria); se o runner não a deixar vir para a frente, pelo CDP."""
    before = print_count(page)
    # Uma abertura sem argumentos: a instância única traz a janela para a frente, com o direito de vir para a frente.
    subprocess.run([str(exe)], timeout=30)
    in_front = bool(wait_for(lambda: win.foreground() == hwnd, 10, pump=page.wait_for_timeout))
    dialog = page.locator("dialog.dialog-adm[open]")
    info = {"na_frente": in_front, "primeiro_plano": win.describe(win.foreground())}
    opened = False
    if in_front:
        page.wait_for_timeout(500)   # o foco chega ao WebView2 (o WM_ACTIVATE)
        info["foco"] = win.describe(win.focus())
        info["sendinput"] = win.ctrl_key("P")
        opened = bool(wait_for(lambda: dialog.count() > 0, 5, pump=page.wait_for_timeout))
        info["pelo_teclado"] = opened
        if not opened:
            problems.append("o Ctrl + P do teclado de verdade, com a janela na frente, nao abriu a area do "
                            "administrador: %s" % info)
    if not opened:
        page.keyboard.press("Control+KeyP")
        opened = bool(wait_for(lambda: dialog.count() > 0, 5, pump=page.wait_for_timeout))
        info["pelo_cdp"] = opened
    page.wait_for_timeout(1000)   # uma impressão começaria aqui
    info["impressoes"] = print_count(page)
    record["ctrl_p"] = info
    log("Ctrl + P na janela principal: %s" % info)
    if not opened:
        problems.append("o Ctrl + P nao abriu o dialogo 'Area do administrador' na janela principal: %s" % info)
    if info["impressoes"] != before:
        problems.append("o Ctrl + P na janela principal comecou uma impressao (beforeprint): %s" % info)


def open_admin_with_blf(page, capturas, result, record, problems):
    """A senha de teste no diálogo abre a área do administrador (captura admin.png), que liga o BLF nos atalhos; Sair."""
    dialog = page.locator("dialog.dialog-adm[open]")
    if dialog.count() == 0:
        problems.append("a area do administrador: o dialogo do Ctrl + P nao estava aberto")
        return
    page.locator("#adm-senha").fill(TEST_ADMIN_PASSWORD)
    dialog.locator("button[type=submit]").click()
    blf = page.get_by_role("switch", name="BLF nos atalhos")
    try:
        blf.wait_for(timeout=15000)
    except Exception:   # noqa: BLE001
        error = page.locator("#adm-erro")
        text = error.inner_text() if error.count() else ""
        record["admin"] = {"abriu": False, "erro": text}
        problems.append("a senha de teste (%s) nao abriu a area do administrador: '%s'" % (ADMIN_PASSWORD_VARIABLE, text))
        page.keyboard.press("Escape")
        page.wait_for_timeout(500)
        return
    if blf.get_attribute("aria-checked") != "true":
        blf.click()
    on = bool(wait_for(lambda: blf.get_attribute("aria-checked") == "true", 10, pump=page.wait_for_timeout))
    page.wait_for_timeout(300)
    screenshot(page, capturas, "admin.png", result)
    record["admin"] = {"abriu": True, "blf": on}
    log("area do administrador: %s" % record["admin"])
    if not on:
        problems.append("o BLF nos atalhos nao ligou na area do administrador (adminSet)")
    page.get_by_role("button", name="Sair da área do administrador").click()
    page.locator("nav.nav").wait_for(timeout=10000)


def check_blf_shortcut(page, registrar, capturas, result, record, problems):
    """Um atalho para 2002 com o BLF: Livre (o NOTIFY da assinatura), Ocupado com o "BLF 2002 confirmed" do registrador
    falso (captura atalhos.png) e Livre de novo com o "terminated"."""
    page.locator("nav.nav button", has_text="Atalhos").click()
    page.locator("button.atalho-novo").first.click()
    page.locator("#atalho-nome").fill(SHORTCUT_NAME)
    page.locator("#atalho-numero").fill(DESTINO)
    switch = page.locator('[role="switch"][aria-labelledby="atalho-blf"]')
    if switch.is_enabled() and switch.get_attribute("aria-checked") != "true":
        switch.click()
    info = {"chave_ativa": switch.is_enabled(), "chave": switch.get_attribute("aria-checked")}
    page.get_by_role("button", name="Salvar atalho").click()
    card = page.locator("li.atalho").filter(has_text=SHORTCUT_NAME).first
    card.wait_for(timeout=15000)
    word = card.locator(".blf-palavra")

    def shows(text):
        return bool(wait_for(lambda: word.count() > 0 and word.inner_text() == text, 20, pump=page.wait_for_timeout))

    info["livre"] = shows("Livre")
    if info["livre"]:
        info["confirmed"] = registrar.command("BLF %s confirmed" % DESTINO)
        info["ocupado"] = shows("Ocupado")
    screenshot(page, capturas, "atalhos.png", result)
    if info.get("ocupado"):
        info["terminated"] = registrar.command("BLF %s terminated" % DESTINO)
        info["livre_de_novo"] = shows("Livre")
    info["assinaturas"] = [event for event in registrar.events() if event.startswith("sub-in %s " % DESTINO)]
    record["blf"] = info
    log("BLF do atalho %s: %s" % (DESTINO, info))
    if not info["livre"]:
        problems.append("o atalho para %s com o BLF nao mostrou Livre: %s" % (DESTINO, info))
    elif not info.get("ocupado"):
        problems.append("o atalho para %s nao mostrou Ocupado com o BLF %s confirmed: %s" % (DESTINO, DESTINO, info))
    elif not info.get("livre_de_novo"):
        problems.append("o atalho para %s nao voltou a Livre com o BLF %s terminated: %s" % (DESTINO, DESTINO, info))


def check_internet_hook(exe, page, data_dir, capturas, result, record, problems):
    """O gancho de teste da internet: off deixa a bolinha cinza com "Sem internet · tentando de novo" e a bandeja sem
    conexão (captura sem-internet.png); on mostra "Conectando…" e depois o verde, e a bandeja conectada."""
    def status():
        return page.evaluate(ACCOUNT_STATUS_SCRIPT)

    offline_before = count_lines(read_log(data_dir), TRAY_OFFLINE)
    online_before = count_lines(read_log(data_dir), TRAY_CONNECTED)
    info = {"off": subprocess.run([str(exe), INTERNET_HOOK, "off"], timeout=30).returncode}
    gray = bool(wait_for(lambda: (lambda s: s["texto"] == NO_INTERNET and account_dot(s) == "cinza")(status()), 20,
                         pump=page.wait_for_timeout))
    info["sem_internet"] = status()
    info["bandeja_sem_conexao"] = bool(wait_for(lambda: count_lines(read_log(data_dir), TRAY_OFFLINE) > offline_before,
                                                10, pump=page.wait_for_timeout))
    screenshot(page, capturas, "sem-internet.png", result)
    page.evaluate(STATUS_HISTORY_SCRIPT)
    info["on"] = subprocess.run([str(exe), INTERNET_HOOK, "on"], timeout=30).returncode
    green = bool(wait_for(lambda: (lambda s: s["texto"] == CONNECTED and account_dot(s) == "verde")(status()), 40,
                          pump=page.wait_for_timeout))
    info["de_volta"] = status()
    info["estados"] = page.evaluate("() => window.__fumacaEstados")
    info["bandeja_conectado"] = bool(wait_for(lambda: count_lines(read_log(data_dir), TRAY_CONNECTED) > online_before,
                                              10, pump=page.wait_for_timeout))
    record["internet"] = info
    log("internet: %s" % info)
    if info["off"] != 0 or info["on"] != 0:
        problems.append("o %s terminou com o codigo %s/%s" % (INTERNET_HOOK, info["off"], info["on"]))
    if not gray:
        problems.append("'%s off' nao deixou a bolinha cinza com '%s': %s" % (INTERNET_HOOK, NO_INTERNET, info["sem_internet"]))
    if not info["bandeja_sem_conexao"]:
        problems.append("sem internet, a bandeja nao ficou sem conexao ('%s' no diagnostico.log)" % TRAY_OFFLINE)
    if not green:
        problems.append("'%s on' nao voltou ao verde com '%s': %s" % (INTERNET_HOOK, CONNECTED, info["de_volta"]))
    elif CONNECTING not in (info["estados"] or []):
        problems.append("a internet de volta nao mostrou '%s' antes do verde: %s" % (CONNECTING, info["estados"]))
    if not info["bandeja_conectado"]:
        problems.append("com a internet de volta, a bandeja nao voltou ao conectado ('%s' no diagnostico.log)"
                        % TRAY_CONNECTED)


def check_ctrl_p_notice_page(win, hwnd, browser, page, registrar, record, problems):
    """Com uma ligação tocando e o aviso na tela, o Ctrl + P mandado pelo CDP à página do aviso não abre nada (nem na
    janela principal), não imprime e o aviso continua com a ligação; o Recusar dele recusa. O CDP entrega a tecla direto
    à página, sem passar pelo AcceleratorKeyPressed do WebView2 do executável: confere só a página do aviso (o teclado de
    verdade não chega ao aviso, que nunca fica ativo)."""
    notice_page = find_page(browser, "/aviso.html", 30, page.wait_for_timeout)
    win.minimize(hwnd)
    wait_for(lambda: win.minimized(hwnd), 10, pump=page.wait_for_timeout)
    refused_before = count_events(registrar.events(), "inv-out %s 486" % RAMAL)
    reply = registrar.command("RING " + RAMAL)
    if reply != ["OK"]:
        problems.append("Ctrl + P no aviso: RING %s: %s" % (RAMAL, reply))
        return
    try:
        notice = wait_for(lambda: next((h for h in win.windows(NOTICE_CLASS) if win.visible(h)), None), 20,
                          pump=page.wait_for_timeout)
        if not notice:
            problems.append("Ctrl + P no aviso: o aviso de ligacao recebida nao apareceu")
            return
        notice_page.locator('[role="alertdialog"]').wait_for(timeout=15000)
        notice_before = print_count(notice_page)
        main_before = print_count(page)
        notice_page.keyboard.press("Control+KeyP")
        page.wait_for_timeout(1500)
        info = {
            "impressoes_no_aviso": print_count(notice_page),
            "impressoes_na_principal": print_count(page),
            "dialogos_no_aviso": notice_page.locator("dialog[open]").count(),
            "dialogo_do_administrador": page.locator("dialog.dialog-adm[open]").count(),
            "aviso_com_a_ligacao": notice_page.locator('[role="alertdialog"]').is_visible(),
        }
        record["ctrl_p_pagina_do_aviso"] = info
        log("Ctrl + P na pagina do aviso (pelo CDP, sem o AcceleratorKeyPressed do executavel): %s" % info)
        if info["impressoes_no_aviso"] != notice_before or info["impressoes_na_principal"] != main_before:
            problems.append("o Ctrl + P (CDP) na pagina do aviso comecou uma impressao (beforeprint): %s" % info)
        if info["dialogos_no_aviso"] or info["dialogo_do_administrador"]:
            problems.append("o Ctrl + P (CDP) na pagina do aviso abriu um dialogo: %s" % info)
        if not info["aviso_com_a_ligacao"]:
            problems.append("depois do Ctrl + P (CDP), a pagina do aviso nao mostra mais a ligacao: %s" % info)
        notice_page.get_by_role("button", name="Recusar").click(timeout=10000)
        if not wait_for(lambda: count_events(registrar.events(), "inv-out %s 486" % RAMAL) > refused_before, 20,
                        pump=page.wait_for_timeout):
            problems.append("Ctrl + P no aviso: o Recusar do aviso nao chegou ao registrador: %s" % registrar.events())
        wait_for(lambda: not win.visible(notice), 10, pump=page.wait_for_timeout)
    finally:
        if count_events(registrar.events(), "inv-out %s 486" % RAMAL) <= refused_before:
            registrar.command("HANGUP " + RAMAL)
        win.restore(hwnd)
        wait_for(lambda: not win.minimized(hwnd), 10, pump=page.wait_for_timeout)


def hosts_with(original, address, name):
    """O arquivo hosts (os bytes dele) com a linha "<address> <name>" no fim, numa linha própria."""
    text = original
    if text and not text.endswith(b"\n"):
        text += b"\r\n"
    return text + ("%s %s\r\n" % (address, name)).encode("ascii")


def flush_dns():
    subprocess.run(["ipconfig", "/flushdns"], capture_output=True, timeout=60)


def run_dns_name(pw, exe, capturas, result, problems):
    """O item 10 (Ruling 16): uma conta no servidor por nome (o hosts do runner o aponta para o registrador falso), com o
    teste DNS do monitor a cada DNS_PERIOD_MS. Os problemas vão para problems; o hosts volta como era."""
    sleep = lambda ms: time.sleep(ms / 1000.0)   # noqa: E731
    record = result.setdefault("dns_por_nome", {"servidor": DNS_NAME, "intervalo_ms": DNS_PERIOD_MS})
    # Os argumentos do CDP so valem para um WebView2 que ainda nao esta aberto.
    if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
        problems.append("servidor por nome: o WebView2 da abertura anterior nao saiu")
    data_dir = pathlib.Path(tempfile.mkdtemp(prefix="starsonic-fumaca-dns-"))
    original = HOSTS_FILE.read_bytes()
    HOSTS_FILE.write_bytes(hosts_with(original, SERVER, DNS_NAME))
    flush_dns()
    app = None
    try:
        app = App(exe, data_dir, {DNS_PERIOD_VARIABLE: str(DNS_PERIOD_MS)})
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        page.locator("#entrar-servidor").wait_for(timeout=60000)
        page.locator("#entrar-servidor").fill(DNS_NAME)
        page.locator("#entrar-ramal").fill(RAMAL)
        page.locator("#entrar-senha").fill(SENHA)
        page.locator("form button[type=submit]").click()
        connected = "Conectado · " + DNS_NAME
        page.get_by_text(connected).first.wait_for(timeout=40000)
        log("entrou pelo nome: '%s'" % connected)
        # A bolinha por mais de dois intervalos do teste DNS (e ate dois testes responderem).
        colors = {}
        texts = set()
        started = time.monotonic()
        while True:
            status = page.evaluate(ACCOUNT_STATUS_SCRIPT)
            colors[account_dot(status)] = colors.get(account_dot(status), 0) + 1
            texts.add(status["texto"])
            elapsed = time.monotonic() - started
            answered = count_lines(read_log(data_dir), DNS_ANSWERED)
            if (elapsed >= 2.5 * DNS_PERIOD_MS / 1000.0 and answered >= 2) or elapsed >= 30:
                break
            page.wait_for_timeout(250)
        text = read_log(data_dir)
        record.update({
            "cores": colors,
            "textos": sorted(texts),
            "segundos": round(time.monotonic() - started, 1),
            "respostas": count_lines(text, DNS_ANSWERED),
            "falhas": count_lines(text, DNS_FAILED),
            # 0: o DnsQuery_W leu o hosts; 9003 (o nome nao existe): a pergunta foi ao DNS da rede.
            "codigos": sorted(set(re.findall(re.escape(DNS_ANSWERED) + r" \((-?\d+)\)", text))),
        })
        log("servidor por nome: %s" % record)
        if set(colors) != {"verde"}:
            problems.append("com o servidor por nome, a bolinha nao ficou so verde: %s" % record)
        if record["respostas"] < 2:
            problems.append("com o servidor por nome, o teste DNS nao respondeu duas vezes ('%s' no diagnostico.log): %s"
                            % (DNS_ANSWERED, record))
        if record["falhas"]:
            problems.append("com o servidor por nome, o diagnostico.log tem '%s': %s" % (DNS_FAILED, record))
        browser.close()
        app.quit()
        app = None
    finally:
        if app:
            app.kill()
        HOSTS_FILE.write_bytes(original)
        flush_dns()
        show_log(data_dir / "diagnostico.log")


# ---- rc.4: a lista da empresa e as janelas de arquivo ----

def run_rc4(pw, win, exe, data_dir, registrar, capturas, result, problems):
    """O item 11 (rc.4), na pasta de dados de antes (a conta já entra). Os problemas vão para problems (um passo que
    quebra não esconde os outros); o app fecha no fim, pelo --sair com a janela de importar aberta."""
    sleep = lambda ms: time.sleep(ms / 1000.0)   # noqa: E731
    record = result.setdefault("rc4", {})
    folder = pathlib.Path(tempfile.mkdtemp(prefix=COMPANY_FOLDER_PREFIX))
    (folder / COMPANY_FILE).write_bytes(COMPANY_SHEET.encode("utf-8"))
    record["pasta"] = str(folder)
    # Os argumentos do CDP so valem para um WebView2 que ainda nao esta aberto.
    if not wait_for(lambda: webview_processes() == 0, 40, interval=1):
        problems.append("rc4: o WebView2 da abertura anterior nao saiu")
    app = App(exe, data_dir)
    try:
        browser = connect(pw)
        page = find_page(browser, "/index.html", 60, sleep)
        hwnd = main_window(win, app.process.pid)
        wait_connected(page, capturas, result, "rc4")
        pid = app.process.pid
        steps = (
            ("planilha da empresa", lambda: check_company_sheet(win, page, folder, record, problems)),
            ("Contatos com a lista da empresa", lambda: check_company_contacts(page, capturas, result, record, problems)),
            ("recebida com o nome da empresa", lambda: check_company_caller(page, registrar, record, problems)),
            ("janelas de importar e exportar", lambda: check_file_dialogs(win, pid, hwnd, page, data_dir, record, problems)),
        )
        for name, step in steps:
            try:
                step()
            except Exception as error:   # noqa: BLE001
                problems.append("%s: %s: %s" % (name, type(error).__name__, error))
                log("%s quebrou: %s: %s" % (name, type(error).__name__, error))
        quit_with_file_dialog_open(win, exe, app, hwnd, page, browser, data_dir, record, problems)
        app = None
    finally:
        if app:
            app.kill()


def save_company_link(page, text, wanted, timeout=20):
    """Escreve o texto em "Planilha da empresa" (Configurações → Contatos), clica no Salvar e espera a situação ter
    wanted (o texto que só a leitura nova traz). Devolve (se apareceu, a situação)."""
    page.locator("#cfg-planilha").fill(text)
    page.locator("form.cfg-planilha button[type=submit]").click()
    status = page.locator("#cfg-planilha-situacao")
    found = bool(wait_for(lambda: wanted in status.inner_text(), timeout, pump=page.wait_for_timeout))
    return found, status.inner_text().strip()


def check_company_sheet(win, page, folder, record, problems):
    """Configurações → Contatos, com os caminhos na pasta com acento: a planilha aberta como no Excel (os outros só
    leem) é lida ("Atualizada às … · 1 contato"); um arquivo que não existe dá o erro do caminho, e a lista de antes
    fica ("Última lista"); um de 15 MB, o "grande demais"; e a planilha de novo, lida."""
    page.locator('button[aria-label="Menu"]').click()
    page.get_by_role("menuitem", name="Configurações").click()
    page.locator("#cfg-planilha").wait_for(timeout=15000)
    sheet = folder / COMPANY_FILE
    info = record.setdefault("planilha", {})
    handle = win.hold_file(sheet)
    try:
        read, info["aberta_como_no_excel"] = save_company_link(page, str(sheet), COMPANY_UPDATED, timeout=30)
    finally:
        win.release_file(handle)
    if not read or COMPANY_ONE not in info["aberta_como_no_excel"]:
        problems.append("a planilha da empresa num caminho local (aberta como no Excel) nao mostrou '%s … %s': '%s'"
                        % (COMPANY_UPDATED, COMPANY_ONE, info["aberta_como_no_excel"]))
    found, info["arquivo_que_nao_existe"] = save_company_link(page, str(folder / "nao-existe.csv"), COMPANY_NOT_FOUND)
    if not found or COMPANY_LAST not in info["arquivo_que_nao_existe"]:
        problems.append("um caminho sem o arquivo nao mostrou '%s' com a '%s': '%s'"
                        % (COMPANY_NOT_FOUND, COMPANY_LAST, info["arquivo_que_nao_existe"]))
    big = folder / "contatos-grande.csv"
    with open(big, "wb") as stream:
        stream.truncate(COMPANY_BIG_BYTES)
    found, info["arquivo_de_15_mb"] = save_company_link(page, str(big), COMPANY_TOO_LARGE)
    if not found:
        problems.append("um arquivo de 15 MB nao mostrou '%s': '%s'" % (COMPANY_TOO_LARGE, info["arquivo_de_15_mb"]))
    found, info["de_novo"] = save_company_link(page, str(sheet), COMPANY_UPDATED)
    if not found:
        problems.append("a planilha da empresa de novo nao mostrou '%s': '%s'" % (COMPANY_UPDATED, info["de_novo"]))
    log("planilha da empresa: %s" % info)
    page.get_by_role("button", name="Voltar", exact=True).click()
    page.locator("nav.nav").wait_for(timeout=10000)


def check_company_contacts(page, capturas, result, record, problems):
    """Nos Contatos, "Empresa Teste" com a etiqueta "Empresa" (captura contatos-empresa.png)."""
    page.locator("nav.nav button", has_text="Contatos").click()
    row = page.locator("li.row-empresa").filter(has_text=COMPANY_NAME).first
    info = {}
    try:
        row.wait_for(timeout=15000)
        # O texto da página (o CSS mostra a etiqueta em maiúsculas: o inner_text daria "EMPRESA").
        info["etiqueta"] = (row.locator(".etiqueta").text_content() or "").strip()
    except Exception as error:   # noqa: BLE001
        info["erro"] = "%s: %s" % (type(error).__name__, error)
    info["nomes"] = page.locator("li.row .row-title").all_inner_texts()
    page.wait_for_timeout(300)
    screenshot(page, capturas, "contatos-empresa.png", result)
    record["contatos"] = info
    log("Contatos com a lista da empresa: %s" % info)
    if info.get("etiqueta") != COMPANY_TAG:
        problems.append("os Contatos nao mostram '%s' com a etiqueta '%s': %s" % (COMPANY_NAME, COMPANY_TAG, info))


def check_company_caller(page, registrar, record, problems):
    """Um RING do registrador falso (que liga como o 3001, "Cliente Teste"): a recebida mostra o nome da lista da
    empresa (o meu contato, depois o da empresa, depois o da central); o Recusar recusa."""
    refused_before = count_events(registrar.events(), "inv-out %s 486" % RAMAL)
    reply = registrar.command("RING " + RAMAL)
    if reply != ["OK"]:
        problems.append("recebida com o nome da empresa: RING %s: %s" % (RAMAL, reply))
        return
    info = {}
    shown = False
    try:
        name = page.locator(".who-name").first
        name.wait_for(timeout=20000)
        shown = bool(wait_for(lambda: name.inner_text() == COMPANY_NAME, 10, pump=page.wait_for_timeout))
        info["nome"] = name.inner_text()
        page.locator(".call-actions").get_by_role("button", name="Recusar").click(timeout=10000)
        info["recusou"] = bool(wait_for(lambda: count_events(registrar.events(), "inv-out %s 486" % RAMAL) > refused_before,
                                        20, pump=page.wait_for_timeout))
    finally:
        if count_events(registrar.events(), "inv-out %s 486" % RAMAL) <= refused_before:
            registrar.command("HANGUP " + RAMAL)
        record["recebida"] = info
        log("recebida da lista da empresa: %s" % info)
    if not shown:
        problems.append("a recebida do RING mostra '%s' (esperado '%s', o da lista da empresa)"
                        % (info.get("nome"), COMPANY_NAME))
    if not info.get("recusou"):
        problems.append("o Recusar da recebida nao chegou ao registrador: %s" % registrar.events())
    page.locator("button.btn-call").wait_for(timeout=20000)   # de volta ao Teclado


def open_file_dialog(win, pid, hwnd, page, item, timeout=30):
    """Os Contatos, o "⋯" e o item: a janela de arquivo do Windows (classe #32770) do app, visível e dona da janela
    principal; None se ela não abriu."""
    page.locator("nav.nav button", has_text="Contatos").click()
    page.get_by_role("button", name="Mais opções", exact=True).click()
    page.get_by_role("menuitem", name=item).click()
    return wait_for(lambda: next((h for h in win.windows(DIALOG_CLASS, pid) if win.visible(h) and win.owner(h) == hwnd),
                                 None), timeout, interval=0.5, pump=page.wait_for_timeout)


def check_file_dialogs(win, pid, hwnd, page, data_dir, record, problems):
    """O "Importar planilha…" abre a janela de abrir do Windows, dona da janela principal, com o tipo "Planilhas (*.xlsx,
    *.csv)"; o "Exportar planilha…", a de salvar, com o nome "Contatos Starsonic.xlsx" e o tipo "Planilha do Excel
    (*.xlsx)". Fechadas (o Cancelar), nada acontece ("a janela foi cancelada" no diagnostico.log)."""
    windows = record.setdefault("janelas", {})
    for label, item, wanted, cancelled in (("importar", IMPORT_ITEM, (IMPORT_TYPE,), IMPORT_CANCELLED),
                                           ("exportar", EXPORT_ITEM, (EXPORT_NAME, EXPORT_TYPE), EXPORT_CANCELLED)):
        info = windows.setdefault(label, {})
        before = count_lines(read_log(data_dir), cancelled)
        dialog = open_file_dialog(win, pid, hwnd, page, item)
        info["abriu"] = bool(dialog)
        if not dialog:
            problems.append("o '%s' nao abriu a janela de arquivo do Windows (dona da janela principal)" % item)
            continue
        texts = [text for _, text in win.child_texts(dialog)]
        info.update({"janela": win.describe(dialog), "textos": texts})
        missing = [text for text in wanted if not any(text in shown for shown in texts)]
        if missing:
            problems.append("a janela do '%s' nao tem %s: %s" % (item, missing, texts))
        win.close(dialog)
        info["fechou"] = bool(wait_for(lambda: not win.visible(dialog), 10, pump=page.wait_for_timeout))
        info["cancelada"] = bool(wait_for(lambda: count_lines(read_log(data_dir), cancelled) > before, 10,
                                          pump=page.wait_for_timeout))
        log("janela do '%s': %s" % (item, info))
        if not info["fechou"]:
            problems.append("a janela do '%s' nao fechou com o WM_CLOSE (o Cancelar)" % item)
        elif not info["cancelada"]:
            problems.append("a janela do '%s' fechada nao chegou ao app como cancelada ('%s')" % (item, cancelled))


def quit_with_file_dialog_open(win, exe, app, hwnd, page, browser, data_dir, record, problems):
    """O --sair com a janela de importar aberta (o Sair da bandeja vai pelo mesmo WM_CLOSE da janela principal): a janela
    de arquivo sai junto com a principal, e o app fecha (código 0), sem o fechamento forçado."""
    text = read_log(data_dir)
    forced_before = count_lines(text, FORCED_CLOSE)
    late_before = count_lines(text, LATE_QUIT)
    info = {}
    dialog = None
    try:
        dialog = open_file_dialog(win, app.process.pid, hwnd, page, IMPORT_ITEM)
    except Exception as error:   # noqa: BLE001
        info["erro"] = "%s: %s" % (type(error).__name__, error)
    info["janela_aberta"] = win.describe(dialog) if dialog else None
    try:
        browser.close()
    except Exception:   # noqa: BLE001
        pass
    started = time.monotonic()
    info["sair"] = subprocess.run([str(exe), "--sair"], timeout=30).returncode
    try:
        info["codigo"] = app.process.wait(40)
    except subprocess.TimeoutExpired:
        info["codigo"] = None
    info["segundos"] = round(time.monotonic() - started, 1)
    text = read_log(data_dir)
    info["fechamento_forcado"] = count_lines(text, FORCED_CLOSE) > forced_before
    info["sair_atrasado"] = count_lines(text, LATE_QUIT) > late_before
    record["sair_com_a_janela_aberta"] = info
    log("--sair com a janela de importar aberta: %s" % info)
    if not dialog:
        problems.append("o --sair com a janela de importar aberta: a janela nao abriu")
    if info["codigo"] is None:
        problems.append("o app nao fechou 40 s depois do --sair com a janela de importar aberta")
        app.kill()
        app.process.wait(30)
    elif info["codigo"] != 0 or info["sair"] != 0:
        problems.append("o --sair com a janela de importar aberta: o --sair deu %s e o app fechou com %s"
                        % (info["sair"], info["codigo"]))
    if info["fechamento_forcado"] or info["sair_atrasado"]:
        problems.append("o --sair com a janela de importar aberta nao fechou sozinho: %s" % info)


def run_meeting_only(args, result):
    """--reuniao: só o item 13 (a reunião dentro da janela do app), como na fumaça inteira. O job windows o roda de novo
    depois de atualizar o WebView2 da máquina."""
    from playwright.sync_api import sync_playwright
    from reuniao_fumaca import run_meeting

    win = Win32()
    exe = pathlib.Path(args.exe).resolve()
    chat = meeting_inputs(args, exe)
    capturas = pathlib.Path(args.capturas)
    problems = []
    registrar = None
    try:
        wait_app_gone(exe)
        # A conta da pessoa (o ramal 2001) entra no registrador falso: o chat só conhece a pessoa de uma conta conectada.
        registrar = Registrar(args.controle, python=args.python)
        with sync_playwright() as pw:
            # reuniao_fumaca.py recebe este módulo: um import daria uma segunda cópia dele, com outra SmokeFailure.
            run_meeting(sys.modules[__name__], pw, win, exe, capturas, result, problems, chat)
        if problems:
            raise SmokeFailure("; ".join(problems))
        log("OK: a pagina da reuniao abriu no quadro da janela do app, a camera, o microfone, o alto-falante e a "
            "tela chegaram a ela pela regra do app, e as recusas aconteceram")
    finally:
        if registrar is not None:
            registrar.stop()
        undo_browser_policy(result)


def run_rehearsal(args, result):
    from playwright.sync_api import sync_playwright

    exe = pathlib.Path(args.exe).resolve()
    data_dir = pathlib.Path(os.environ["APPDATA"]) / "Starsonic Phone"
    capturas = pathlib.Path(args.capturas)
    registrar = Registrar(args.controle, start=False)
    try:
        with sync_playwright() as pw:
            browser = connect(pw, timeout=120)
            page = find_page(browser, "/index.html", 60, lambda ms: time.sleep(ms / 1000.0))
            page.get_by_text(CONNECTED).first.wait_for(timeout=60000)
            log("o app novo abriu '%s' com a conta da rc.7" % CONNECTED)
            # O registro do app novo (os de antes, args.registros_antes, são da rc.7).
            if not wait_for(lambda: int(registrar.command("REGISTERS " + RAMAL)[0]) > args.registros_antes, 30,
                            pump=page.wait_for_timeout):
                raise SmokeFailure("o registrador nao recebeu o registro do app novo (so os %d da rc.7)"
                                   % args.registros_antes)
            screenshot(page, capturas, "ensaio-conectado.png", result)
            page.locator("nav.nav button", has_text="Contatos").click()
            page.get_by_text(args.contato, exact=True).first.wait_for(timeout=20000)
            log("o contato '%s' veio da rc.7" % args.contato)
            screenshot(page, capturas, "ensaio-contatos.png", result)
            result["ensaio"] = {"conectado": True, "contato": args.contato,
                                "registros": registrar.command("REGISTERS " + RAMAL)[0]}
            browser.close()
        result_quit = subprocess.run([str(exe), "--sair"], timeout=30)
        if result_quit.returncode != 0:
            raise SmokeFailure("--sair terminou com o codigo %d" % result_quit.returncode)
    finally:
        show_log(data_dir / "diagnostico.log")


def show_log(path):
    path = pathlib.Path(path)
    print("--- %s ---" % path, flush=True)
    try:
        print(path.read_text(encoding="utf-8", errors="replace"), flush=True)
    except OSError as error:
        print("(sem o log: %s)" % error, flush=True)
    print("--- fim do diagnostico.log ---", flush=True)


def main(argv):
    parser = argparse.ArgumentParser(description="Fumaca do app novo pelo CDP do WebView2.")
    parser.add_argument("--exe", required=True, help="o StarsonicPhone.exe instalado")
    parser.add_argument("--capturas", default="capturas-windows")
    parser.add_argument("--controle", type=int, default=5070, help="porta de controle do registrador falso")
    parser.add_argument("--python", default=sys.executable, help="o Python que roda o registrador falso")
    parser.add_argument("--chat", default="", help="o programa do chat da fumaca (starsonic-chat.exe), para o item 13")
    parser.add_argument("--ensaio", action="store_true", help="o ensaio da atualizacao da rc.7 (app ja aberto)")
    parser.add_argument("--reuniao", action="store_true", help="so o item 13: a reuniao dentro da janela do app")
    parser.add_argument("--contato", default="Ana Ensaio", help="no ensaio: o contato que veio da rc.7")
    parser.add_argument("--registros-antes", type=int, default=0,
                        help="no ensaio: quantos REGISTER do ramal o registrador aceitou antes do app novo (os da rc.7)")
    args = parser.parse_args(argv)
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(errors="replace")   # o console do Windows pode não ter os acentos
        except AttributeError:
            pass
    pathlib.Path(args.capturas).mkdir(parents=True, exist_ok=True)
    result = {"modo": "ensaio" if args.ensaio else "reuniao" if args.reuniao else "fumaca"}
    code = 0
    try:
        {"ensaio": run_rehearsal, "reuniao": run_meeting_only, "fumaca": run_smoke}[result["modo"]](args, result)
        result["ok"] = True
    except Exception as error:   # noqa: BLE001 - qualquer falha reprova o teste com a mensagem
        result["ok"] = False
        result["erro"] = "%s: %s" % (type(error).__name__, error)
        print("FALHOU: " + result["erro"], flush=True)
        if os.environ.get("GITHUB_ACTIONS") == "true":
            text = str(error).replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
            print("::error title=windows_smoke::" + text, flush=True)
        code = 1
    # A política da máquina que não voltou ao que era reprova, depois de tudo.
    if (result.get("argumentos_do_webview2") or {}).get("desfeito") is False:
        sentence = "a politica dos argumentos do WebView2 nao voltou ao que era na maquina"
        result["erro"] = (result["erro"] + "; " + sentence) if result.get("erro") else sentence
        result["ok"] = False
        print("FALHOU: " + sentence, flush=True)
        if os.environ.get("GITHUB_ACTIONS") == "true":
            print("::error title=windows_smoke::" + sentence, flush=True)
        code = 1
    (pathlib.Path(args.capturas) / ("resultado-%s.json" % result["modo"])).write_text(
        json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2), flush=True)
    return code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
