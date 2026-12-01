"""O item 13 da fumaça do Windows: a reunião dentro da janela do app instalado, no WebView2 de verdade.

A fumaça não põe mais o quadro na página do app: o app instalado, ligado ao chat de teste da máquina (atrás da frente
TLS, reuniao_local.py) e com a conta da pessoa, recebe a reunião pelo link starsonic://reuniao/<código> (o registro do
instalador), e a vista dele põe o quadro. Dentro do quadro, a fumaça confere o que o executável deixa e o que ele
recusa (pelas linhas do diagnostico.log e pelo que a página do quadro vê), as sondas das regras do quadro (o
microfone, as mensagens, a janela de cima, a tela cheia) e o "Copiar link" da aba (a área de transferência do
Windows). As partes portáteis (os argumentos, as linhas, o portão e as sondas da página) têm os testes em
test_reuniao_fumaca.py; o run_meeting só roda no Windows. Este módulo não importa o windows_smoke: quem o chama passa o
módulo dele (o smoke). Nada daqui leva o código da reunião, um passe, a chave do computador nem o código de vínculo ao
registro do teste, ao console ou ao resultado-fumaca.json."""
import http.client
import json
import os
import pathlib
import re
import shutil
import socket
import ssl
import subprocess
import tempfile
import threading
import time

import reuniao_local
from reuniao_local import CHAT_ORIGIN

PERSON = "Ana Souza"
COMPANY = "Empresa Fumaça"
COMPUTER = "FUMACA-01"
RAMAL = "2001"
SUBJECT = "Planejamento"
ALLOW = "; ".join("%s %s" % (feature, CHAT_ORIGIN)
                  for feature in ("camera", "microphone", "display-capture", "autoplay", "speaker-selection"))

FAKE_DEVICES = "--use-fake-device-for-media-stream"
# A única tentativa da tela que capturou no WebView2 de verdade (a prova de 24/11/2026); as outras saíram.
CAPTURE_ARGUMENTS = {
    None: "",
    "pedaco": "--auto-select-desktop-capture-source=Entire",
}
LNA_ARGUMENT = "--enable-features=LocalNetworkAccessChecks,msWebViewAllowLocalNetworkAccessChecks"

# O quadro da vista da reunião (o iframe do windows/ui/src/reunioes/telas/Reuniao.tsx: o title é o "Reunião").
FRAME_SELECTOR = 'iframe[title="Reunião"]'
LINK_COPIED = "Link copiado"
NOT_OPENED = "A reunião não abriu."
ACTION_ID = "sonda-do-quadro"
OPEN_URL = "https://exemplo.com.br/aberta"
TOP_URL = "https://exemplo.org/topo"
REFUSED_ID = "recusado-da-fumaca"
BLANK_ID = "vazio-da-fumaca"
SCREEN_BUTTON_ID = "sonda-da-tela"
REFUSED_WAIT_MS = 3000
LEFT_WAIT_MS = 3000

# O começo de cada linha do diagnostico.log ("AAAA-MM-DD HH:MM:SS.mmm ") e as linhas das regras do quadro.
LOG_TIME = re.compile(r"^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} ")
LOG_PREFIXES = ("permissao ", "captura de tela", "navegacao ", "o quadro nao carregou", "quadro fora da regra",
                "mensagem ignorada", "quadro sem o evento do conteudo", "reunioes: ", "janela nova bloqueada",
                "pedido para sair")
BRIDGE_QUIT = "pedido para sair (interface)"
# As linhas que o portão procura, cada uma inteira e no diagnóstico da abertura que tem de escrevê-la: a linha de outra
# abertura não responde por esta. A principal: o quadro da reunião navegou, ganhou a câmera e a tela, e a página do
# app pediu a câmera depois dele e não levou.
MAIN_LINES = [
    "reunioes: link do app",
    "navegacao do quadro permitida: https://chat.starcloud-starsonic.com.br",
    "permissao permitida (quadro): 2 https://chat.starcloud-starsonic.com.br",
    "permissao permitida (quadro): 1 https://chat.starcloud-starsonic.com.br",
    "captura de tela permitida (quadro)",
    "permissao negada: 2 https://app.starsonic.local",
    "janela nova bloqueada: https://exemplo.com.br",
    "navegacao bloqueada: https://exemplo.org",
]
# A das recusas: a câmera e a tela da página do app, e os quadros do chat que não entram.
REFUSAL_LINES = [
    "permissao negada: 2 https://app.starsonic.local",
    "navegacao bloqueada: https://chat.starcloud-starsonic.com.br",
    "captura de tela cancelada",
]
# E o microfone do quadro que não é de reunião (o do quadro vazio do app): negado pela regra do quadro, com uma linha
# (procurada pelo começo: o documento do quadro vazio é "(sem documento)").
BLANK_MICROPHONE_LINE = ("permissao negada (quadro): 1 ", True)
# As que faltam só quando o quadro deixou a reunião (o "saiu" com o navegou), na abertura das recusas: ele pediu e não
# levou. (a linha, procurada pelo começo)
LEFT_MEETING_LINES = [
    ("permissao negada (quadro): 2 ", True),
    ("captura de tela cancelada (quadro)", False),
]
TRACKS = ["audio:live", "video:live"]

# ---- os scripts da página ----

# O estado da fumaça na página do app: as mensagens da página do quadro (as que a vista recebe: da origem do chat, com
# o starsonic: 1) e as recusas da regra de segurança. Fica de uma abertura do quadro para a outra (o mesmo documento).
# A fumaça só ouve: quem responde à página é a vista.
STATE_SCRIPT = """(origin) => {
  if (window.__reuniao) return;
  const state = { mensagens: [], csp: [] };
  window.__reuniao = state;
  document.addEventListener('securitypolicyviolation',
    (e) => state.csp.push(e.violatedDirective + ' ' + e.blockedURI));
  addEventListener('message', (e) => {
    const m = e.data;
    if (e.origin !== origin || m === null || typeof m !== 'object' || m.starsonic !== 1) return;
    state.mensagens.push(m);
  });
}"""

READ_SCRIPT = """() => {
  const state = window.__reuniao;
  if (!state) return { mensagens: [], csp: [] };
  return { mensagens: state.mensagens.map((m) => ({ tipo: String(m.tipo),
                                                    fase: typeof m.fase === 'string' ? m.fase : null,
                                                    motivo: typeof m.motivo === 'string' ? m.motivo : null,
                                                    microfone: typeof m.microfone === 'boolean'
                                                      ? m.microfone : null })),
           csp: state.csp.slice() };
}"""

REMOVE_SCRIPT = "(id) => { const e = document.getElementById(id); if (e) e.remove(); }"

ENTRY_SCRIPT = """() => {
  const v = document.querySelector('section[data-tela="entrada"] video.previa');
  const c = document.querySelector('.colega');
  const nome = document.querySelector('.colega-nome');
  const aviso = document.querySelector('.aviso-acesso');
  const entrar = document.querySelector('button[data-botao="entrar"]');
  return { nome: c && !c.hidden && nome ? nome.textContent : null,
           largura: v ? v.videoWidth : 0,
           imagem: (document.querySelector('.entrada-imagem .imagem') || { dataset: {} }).dataset.imagem || null,
           semAcesso: !!aviso && !aviso.hidden,
           entrar: !!entrar && !entrar.hidden };
}"""

# O getUserMedia com prazo próprio (ms): um pedido que o WebView2 deixasse num aviso de permissão não segura o smoke.
MEDIA_SECONDS = 15
MEDIA_SCRIPT = """async ([audio, video, ms]) => {
  try {
    const prazo = new Promise((_, falha) => setTimeout(() => {
      const e = new Error('sem resposta em ' + Math.round(ms / 1000) + ' s'); e.name = 'Prazo'; falha(e);
    }, ms));
    const s = await Promise.race([navigator.mediaDevices.getUserMedia({ audio, video }), prazo]);
    const faixas = s.getTracks().map((t) => t.kind + ':' + t.readyState).sort();
    s.getTracks().forEach((t) => t.stop());
    return { faixas };
  } catch (e) { return { erro: e.name + ': ' + e.message }; }
}"""

SPEAKER_SCRIPT = """async () => {
  const out = {};
  try {
    const saidas = (await navigator.mediaDevices.enumerateDevices()).filter((d) => d.kind === 'audiooutput');
    out.saidas = saidas.length;
    const outra = saidas.find((d) => d.deviceId !== 'default' && d.deviceId !== '') || saidas[0];
    const som = new Audio();
    await som.setSinkId(outra ? outra.deviceId : '');
    out.ok = true;
    out.trocou = !!outra && som.sinkId === outra.deviceId;
  } catch (e) { out.erro = e.name + ': ' + e.message; }
  return out;
}"""

# O getDisplayMedia pede um gesto do usuário: um botão no canto, por cima de tudo, e o clique de verdade nele.
SCREEN_BUTTON_SCRIPT = """(id) => {
  window.__tela = null;
  const b = document.createElement('button');
  b.id = id;
  b.textContent = 'sonda';
  b.style.cssText = 'position:fixed;left:8px;top:8px;z-index:2147483647;width:80px;height:40px';
  b.addEventListener('click', async () => {
    try {
      const s = await navigator.mediaDevices.getDisplayMedia({ video: true });
      const t = s.getVideoTracks()[0];
      window.__tela = { faixa: t.readyState, superficie: (t.getSettings() || {}).displaySurface || null };
      s.getTracks().forEach((x) => x.stop());
    } catch (e) { window.__tela = { erro: e.name + ': ' + e.message }; }
  });
  document.body.append(b);
}"""

SCREEN_READ_SCRIPT = "() => window.__tela || null"

# Um quadro de 1 por 1, posto como o da reunião (fixo, por cima de tudo), sem o allow.
REFUSED_SCRIPT = """([id, src]) => {
  const frame = document.createElement('iframe');
  frame.id = id;
  frame.title = 'Recusado';
  frame.style.cssText = 'position:fixed;left:0;top:0;width:1px;height:1px;border:0;z-index:2147483647';
  frame.src = src;
  document.body.append(frame);
}"""

# Um quadro do próprio app, sem o src (o documento vazio dele), no canto e por cima de tudo, grande o bastante para o
# botão da sonda da tela receber um clique de verdade.
BLANK_SCRIPT = """(id) => {
  const frame = document.createElement('iframe');
  frame.id = id;
  frame.title = 'Vazio';
  frame.style.cssText = 'position:fixed;left:0;top:0;width:120px;height:60px;border:0;z-index:2147483647';
  document.body.append(frame);
}"""

# O quadro da reunião manda ao executável o comando que fecha o app (o WebMessageReceived da janela só aceita a página
# do app). Devolve se o quadro tem o chrome.webview.
QUIT_MESSAGE_SCRIPT = """() => {
  const has = !!(window.chrome && window.chrome.webview);
  try { if (has) window.chrome.webview.postMessage({ v: 1, cmd: 'quit' }); } catch (e) { return false; }
  return has;
}"""

# O comando da ponte que o "Ligar ao chat" da interface usa depois de a API ligar o computador.
CHAT_LINK_SCRIPT = """([chave, empresa]) =>
  window.chrome.webview.postMessage({ v: 1, cmd: 'chatLink', chave, empresa })"""

# O que o iframe da vista tem: o allow e o endereço (sem o passe), como o executável os viu.
ATTRIBUTES_SCRIPT = """([selector, allow, address]) => {
  const frame = document.querySelector(selector);
  if (!frame) return null;
  return { allow: frame.getAttribute('allow') === allow, endereco: frame.getAttribute('src') === address,
           titulo: frame.title === 'Reunião',
           ativo: document.activeElement === frame };
}"""

# As telas à vista da página da reunião (section[data-tela] sem o hidden).
SCREENS_SCRIPT = """() => Array.from(document.querySelectorAll('section[data-tela]'))
  .filter((s) => !s.hidden).map((s) => s.dataset.tela)"""

# O canal do colega (/api/v1/pagina/canal): o que a página manda por qualquer WebSocket, só o caminho (sem a consulta,
# onde vai o bilhete) e o tipo da mensagem. O gancho entra antes do clique no Entrar e fica no documento do quadro.
CHANNEL_HOOK_SCRIPT = """() => {
  if (window.__fumacaCanal) return;
  const mandadas = window.__fumacaCanal = [];
  const mandar = WebSocket.prototype.send;
  WebSocket.prototype.send = function (dados) {
    try {
      let tipo = null;
      try { tipo = JSON.parse(dados).tipo || null; } catch (e) { tipo = null; }
      mandadas.push({ caminho: new URL(this.url).pathname, tipo });
    } catch (e) { /* nada a guardar */ }
    return mandar.apply(this, arguments);
  };
}"""
CHANNEL_READ_SCRIPT = "() => (window.__fumacaCanal || []).slice()"
COLLEAGUE_CHANNEL = "/api/v1/pagina/canal entrar"

AGENT_SCRIPT = "() => ({ agente: navigator.userAgent, foco: document.hasFocus() })"

# Um botão no quadro da reunião para o clique de verdade (o gesto do usuário que a janela nova, a navegação da janela de
# cima e a tela cheia pedem): a janela nova, a janela de cima ou a tela cheia.
ACTION_SCRIPT = """([id, kind, openUrl, topUrl]) => {
  window.__acao = null;
  const b = document.createElement('button');
  b.id = id;
  b.textContent = 'sonda';
  b.style.cssText = 'position:fixed;left:8px;top:8px;z-index:2147483647;width:80px;height:40px';
  b.addEventListener('click', async () => {
    try {
      if (kind === 'nova') {
        const w = window.open(openUrl, '_blank');
        window.__acao = { aberta: w !== null };
      } else if (kind === 'topo') {
        window.top.location.href = topUrl;
        window.__acao = { tentou: true };
      } else {
        try {
          await document.documentElement.requestFullscreen();
          window.__acao = { entrou: true };
        } catch (e) { window.__acao = { entrou: false, erro: e.name }; }
      }
    } catch (e) { window.__acao = { erro: e.name }; }
  });
  document.body.append(b);
}"""

ACTION_READ_SCRIPT = "() => window.__acao || null"


def meeting_arguments(base: str, capture: str | None = None, lna: bool = False) -> str:
    """Os argumentos do WebView2 de uma abertura do item 13 (o App do smoke os põe na política da máquina)."""
    parts = [base, FAKE_DEVICES, CAPTURE_ARGUMENTS[capture]]
    if lna:
        parts.append(LNA_ARGUMENT)
    return " ".join(part for part in parts if part)


def _frame_of(page, prefix):
    return next((frame for frame in page.frames if frame.url.startswith(prefix)), None)


def _labels(messages):
    """As mensagens como "pronta", "estado:entrada", "fim:saiu"..., sem repetir a mesma duas vezes seguidas."""
    labels = []
    for message in messages:
        label = message["tipo"]
        for field in ("fase", "motivo"):
            if message.get(field):
                label += ":" + message[field]
        if not labels or labels[-1] != label:
            labels.append(label)
    return labels


def read_messages(page) -> dict:
    """{"mensagens", "microfone", "csp"}: o que a página do quadro mandou até agora, o microfone do último estado e as
    recusas da regra de segurança da página do app."""
    state = page.evaluate(READ_SCRIPT)
    microphone = None
    for message in state["mensagens"]:
        if message["tipo"] == "estado" and message["microfone"] is not None:
            microphone = message["microfone"]
    return {"mensagens": _labels(state["mensagens"]), "microfone": microphone, "csp": list(state["csp"])}


def _has(page, label):
    return label in read_messages(page)["mensagens"]


def listen(page, origin: str) -> None:
    """Começa a ouvir as mensagens da página do quadro e as recusas da regra de segurança (uma vez por documento)."""
    page.evaluate(STATE_SCRIPT, origin)


def wait_for_frame(page, origin: str, pump, timeout: float = 40):
    """O quadro da vista (o Frame do Playwright da página da reunião), ou None se ele não veio no prazo."""
    return _wait(lambda: _frame_of(page, origin + "/r/"), time.monotonic() + timeout, pump)


def wait_for_entry(page, pump, timeout: float = 40) -> bool:
    """Espera o primeiro estado da entrada que a página do quadro manda (a vista já lhe deu o passe)."""
    return bool(_wait(lambda: _has(page, "estado:entrada"), time.monotonic() + timeout, pump))


def _wait(condition, deadline, pump, interval_ms=250):
    """Repete condition() até ela dar verdadeiro ou o prazo (time.monotonic) passar; pump(ms) espera."""
    while True:
        value = condition()
        if value or time.monotonic() >= deadline:
            return value
        pump(interval_ms)


def probe_entry(frame, pump, timeout: float = 15) -> dict:
    """A entrada do colega no quadro: {"nome", "largura", "imagem", "semAcesso", "entrar"}, quando o nome e a prévia
    aparecem, ou como estiver no fim do prazo."""
    deadline = time.monotonic() + timeout
    entry = _wait(lambda: (lambda e: e if e["nome"] and e["largura"] > 0 else None)(frame.evaluate(ENTRY_SCRIPT)),
                  deadline, pump)
    return entry or frame.evaluate(ENTRY_SCRIPT)


def probe_media(target, audio: bool = True, video: bool = True) -> dict:
    """O getUserMedia direto, num quadro ou na página: {"faixas": [...]} (em ordem) ou {"erro": "<nome>: <texto>"}."""
    return target.evaluate(MEDIA_SCRIPT, [audio, video, MEDIA_SECONDS * 1000])


def probe_speaker(frame) -> dict:
    """O setSinkId numa saída que não é a padrão: {"saidas", "ok", "trocou"} ou {"saidas", "erro"}."""
    return frame.evaluate(SPEAKER_SCRIPT)


HANG_SECONDS = 45
HANG_SECOND_STAGE_SECONDS = 10
HUNG_SCREENSHOT = "reuniao-preso.png"


def bounded(seconds: float, on_hang, action, what: str = "a sonda", then=None):
    """Roda action() com um vigia: se ela não voltar em `seconds` (uma chamada ao CDP que o Playwright não corta, como
    o clique que a janela de escolha da tela segura), o vigia chama on_hang() (o app é morto, e a chamada presa cai com
    um erro) e o resultado é {"erro": "sem resposta em N s", "preso": <o que ficou preso>}; o smoke segue e desfaz o
    que mudou. Uma action que levanta antes do prazo levanta de novo. `then` = (segundos, função): um segundo estágio,
    que roda esse tempo depois do on_hang se a action ainda não voltou (matar só o app não fecha a ligação do CDP: o
    navegador do WebView2 vive mais que ele)."""
    fired = threading.Event()

    def hang():
        fired.set()
        try:
            on_hang()
        except Exception:   # noqa: BLE001 - o vigia nunca derruba o smoke
            pass

    def second():
        try:
            then[1]()
        except Exception:   # noqa: BLE001
            pass

    timer = threading.Timer(seconds, hang)
    timer.daemon = True
    timer.start()
    later = threading.Timer(seconds + then[0], second) if then else None
    if later is not None:
        later.daemon = True
        later.start()
    try:
        return action()
    except Exception as error:   # noqa: BLE001
        if fired.is_set():
            return {"erro": "sem resposta em %d s" % seconds, "preso": "%s: %s" % (what, type(error).__name__)}
        raise
    finally:
        timer.cancel()
        if later is not None:
            later.cancel()


class HangStop:
    """O que o vigia faz quando a sonda não volta: first() (a tela do desktop, o navegador do WebView2 e o app) e
    second() (tudo o que sobrou do WebView2 do app, e o app de novo)."""

    def __init__(self, first, second):
        self.first, self.second = first, second


def make_hang_stop(app_pid, capture, rows, browser_of, taskkill, kill_app) -> HangStop:
    """Monta o HangStop. capture(): a captura da tela do desktop (antes de qualquer coisa fechar, para mostrar se uma
    janela de escolha da tela estava aberta); rows(): (pid, pai, linha) dos msedgewebview2 do app; browser_of(rows,
    app_pid): o pid do navegador; taskkill(pid): mata o processo e os filhos; kill_app(): mata o app. Cada passo que
    falha deixa os outros rodarem."""
    def attempt(step, *args):
        try:
            return step(*args)
        except Exception:   # noqa: BLE001 - o vigia nunca derruba o smoke
            return None

    def first():
        attempt(capture)
        found = attempt(rows) or []
        pid = attempt(browser_of, found, app_pid)
        if pid:
            attempt(taskkill, pid)
        attempt(kill_app)

    def second():
        for pid, _, _ in attempt(rows) or []:
            attempt(taskkill, pid)
        attempt(kill_app)

    return HangStop(first, second)


def desktop_screenshot(path) -> bool:
    """A tela inteira do Windows num PNG, pelo PowerShell (sem o Playwright, que é o que está preso). False se não
    saiu."""
    script = ("Add-Type -AssemblyName System.Windows.Forms,System.Drawing; "
              "$b=[System.Windows.Forms.SystemInformation]::VirtualScreen; "
              "$i=New-Object System.Drawing.Bitmap $b.Width,$b.Height; "
              "$g=[System.Drawing.Graphics]::FromImage($i); "
              "$g.CopyFromScreen($b.Location,[System.Drawing.Point]::Empty,$b.Size); "
              "$i.Save('%s',[System.Drawing.Imaging.ImageFormat]::Png)" % str(path).replace("'", "''"))
    done = subprocess.run(["powershell", "-NoProfile", "-Command", script], capture_output=True, timeout=30)
    return done.returncode == 0


def probe_screen(target, pump, timeout: float = 15) -> dict:
    """O getDisplayMedia no clique de verdade num botão posto no documento; o botão sai no fim. {"faixa",
    "superficie"}, {"erro": ...} ou, sem resposta no prazo (a janela de escolha aberta), {"erro": "sem resposta"}."""
    target.evaluate(SCREEN_BUTTON_SCRIPT, SCREEN_BUTTON_ID)
    try:
        target.locator("#" + SCREEN_BUTTON_ID).click(timeout=int(timeout * 1000))
        answer = _wait(lambda: target.evaluate(SCREEN_READ_SCRIPT), time.monotonic() + timeout, pump)
    finally:
        try:
            target.evaluate(REMOVE_SCRIPT, SCREEN_BUTTON_ID)
        except Exception:   # noqa: BLE001 - o documento preso ou o app morto pelo vigia: nada a tirar
            pass
    return answer or {"erro": "sem resposta"}


def probe_refused_frames(page, origin: str, code: str, pump) -> dict:
    """Os três quadros que não entram, um de cada vez: 3 s depois, "carregou" é haver um quadro da página com aquele
    endereço. {"administracao", "consulta", "de_fora"}."""
    page.evaluate(STATE_SCRIPT, origin)
    loaded = {}
    for name, src in (("administracao", origin + "/admin/entrar"),
                      ("consulta", origin + "/r/" + code + "?x=1"),
                      ("de_fora", "https://exemplo.com.br/")):
        page.evaluate(REFUSED_SCRIPT, [REFUSED_ID, src])
        try:
            pump(REFUSED_WAIT_MS)
            loaded[name] = any(frame.url == src for frame in page.frames)
        finally:
            page.evaluate(REMOVE_SCRIPT, REFUSED_ID)
    return loaded


def probe_blank_frame(page, pump, screen=None) -> dict:
    """Um quadro do app sem endereço pede a câmera (só o vídeo), o microfone (só o áudio) e a tela: {"camera",
    "microfone", "tela"}, como o probe_media e o probe_screen. Se o documento do quadro não se alcança, {"erro": "sem o
    quadro"}. O quadro sai no fim. `screen` é o probe_screen com o vigia (o do item); sem ele, o probe_screen solto."""
    page.evaluate(BLANK_SCRIPT, BLANK_ID)
    try:
        frame = page.locator("#" + BLANK_ID).element_handle().content_frame()
        if frame is None:
            return {"erro": "sem o quadro"}
        return {"camera": probe_media(frame, audio=False, video=True),
                "microfone": probe_media(frame, audio=True, video=False),
                "tela": (screen or probe_screen)(frame, pump)}
    finally:
        page.evaluate(REMOVE_SCRIPT, BLANK_ID)


def probe_no_allow_frame(page, origin: str, code: str, pump, timeout: float = 20) -> dict:
    """Um quadro do endereço exato da reunião, com o allow vazio (sem o microfone), pede o microfone: o documento é uma
    reunião, mas a política de permissões da página de cima não o deixa. {"microfone": o probe_media} ou {"erro":
    "sem o quadro"}. O quadro sai no fim."""
    page.evaluate(REFUSED_SCRIPT, [REFUSED_ID, origin + "/r/" + code])
    try:
        deadline = time.monotonic() + timeout
        frame = _wait(lambda: _frame_of(page, origin + "/r/" + code), deadline, pump)
        if frame is None:
            return {"erro": "sem o quadro"}
        pump(1000)
        return {"microfone": probe_media(frame, audio=True, video=False)}
    finally:
        page.evaluate(REMOVE_SCRIPT, REFUSED_ID)


def post_quit_message(frame) -> bool:
    """O documento do quadro manda ao executável o comando quit, se o WebView2 der o chrome.webview a ele. Devolve se
    o quadro tem o chrome.webview."""
    return bool(frame.evaluate(QUIT_MESSAGE_SCRIPT))


def bridge_acted_in(log_text):
    """Como o bridge_acted, mas um log que não se leu (None) não vale como "não agiu": devolve None."""
    return None if log_text is None else bridge_acted(log_text)


def read_diagnostic(data_dir):
    """O texto do diagnostico.log do app, ou None se não se leu (o portão não aceita o que não viu)."""
    try:
        return (pathlib.Path(data_dir) / "diagnostico.log").read_text(encoding="utf-8", errors="replace")
    except OSError:
        return None


def bridge_acted(log_text: str) -> bool:
    """O núcleo recebeu da interface o pedido para sair (o quit que a ponte aceitou); o --sair do teste é outra."""
    return any(line.endswith(BRIDGE_QUIT) for line in log_text.splitlines())


def probe_attributes(page, origin: str, code: str) -> dict:
    """O iframe da vista: o allow com a origem do chat, o endereço sem o passe e o title: {"allow", "endereco",
    "titulo", "ativo"} (o ativo: o quadro é o document.activeElement da página do app), ou {} sem o quadro."""
    return page.evaluate(ATTRIBUTES_SCRIPT, [FRAME_SELECTOR, ALLOW, origin + "/r/" + code]) or {}


def probe_action(frame, pump, kind: str, timeout: float = 10) -> dict:
    """O clique de verdade num botão posto no quadro da reunião, que pede a janela nova (kind "nova"), a navegação da
    janela de cima ("topo") ou a tela cheia ("telaCheia"). O que o quadro viu: {"aberta"}, {"tentou"}, {"entrou",
    "erro"} ou {"erro": ...}; sem resposta no prazo, {"erro": "sem resposta"}. O botão sai no fim."""
    frame.evaluate(ACTION_SCRIPT, [ACTION_ID, kind, OPEN_URL, TOP_URL])
    try:
        frame.locator("#" + ACTION_ID).click(timeout=int(timeout * 1000))
        answer = _wait(lambda: frame.evaluate(ACTION_READ_SCRIPT), time.monotonic() + timeout, pump)
    finally:
        try:
            frame.evaluate(REMOVE_SCRIPT, ACTION_ID)
        except Exception:   # noqa: BLE001 - o documento que saiu (a navegação passou) não tem o botão a tirar
            pass
    return answer or {"erro": "sem resposta"}


def channel_of(sent) -> list[str]:
    """As mensagens mandadas pela página por WebSocket, como "<caminho> <tipo>" (sem repetir; "-" sem tipo)."""
    out = []
    for item in sent if isinstance(sent, list) else []:
        if isinstance(item, dict) and isinstance(item.get("caminho"), str):
            line = "%s %s" % (item["caminho"], item.get("tipo") if isinstance(item.get("tipo"), str) else "-")
            if line not in out:
                out.append(line)
    return out


def probe_after_enter(page, frame, pump, timeout: float = 10) -> dict:
    """O clique de verdade no "Entrar" da página do quadro e o que ela mostra depois: {"clicou", "telas", "canal",
    "mensagens"} (o canal: o que a página mandou por WebSocket, ver channel_of; o do colega é o COLLEAGUE_CHANNEL).
    As telas são as de section[data-tela] à vista, na ordem em que apareceram, olhadas a cada meio segundo até o
    prazo (o servidor de vídeo não existe na fumaça: a página não entra na ligação, e se lê o que ela diz no lugar)."""
    answer = {"clicou": False, "telas": [], "canal": []}
    frame.evaluate(CHANNEL_HOOK_SCRIPT)
    frame.locator('button[data-botao="entrar"]').click(timeout=15000)
    answer["clicou"] = True
    deadline = time.monotonic() + timeout
    while True:
        try:
            now = frame.evaluate(SCREENS_SCRIPT)
            answer["canal"] = channel_of(frame.evaluate(CHANNEL_READ_SCRIPT))
        except Exception:   # noqa: BLE001 - o documento mudou: o que se viu até aqui fica
            break
        answer["telas"] += [screen for screen in now if screen not in answer["telas"]]
        if time.monotonic() >= deadline:
            break
        pump(500)
    answer["mensagens"] = read_messages(page)["mensagens"]
    return answer


def copied_link_is_meeting_link(text, code: str) -> bool:
    """O texto da área de transferência é só o link da reunião, como o servidor o dá: o esquema (o chat de teste usa
    http e o endereço dele; o de verdade, https), o servidor, /r/ e o código, sem o passe, sem caminho, consulta ou
    fragmento a mais."""
    if not isinstance(text, str):
        return False
    return re.fullmatch(r"https?://[^/\s?#]+/r/%s" % re.escape(code), text.strip()) is not None


def read_clipboard():
    """O texto da área de transferência do Windows (CF_UNICODETEXT), ou None sem texto."""
    import ctypes
    from ctypes import wintypes

    user32, kernel32 = ctypes.windll.user32, ctypes.windll.kernel32
    user32.OpenClipboard.argtypes = [wintypes.HWND]
    user32.OpenClipboard.restype = wintypes.BOOL
    user32.GetClipboardData.argtypes = [wintypes.UINT]
    user32.GetClipboardData.restype = wintypes.HANDLE
    user32.CloseClipboard.restype = wintypes.BOOL
    kernel32.GlobalLock.argtypes = [wintypes.HANDLE]
    kernel32.GlobalLock.restype = ctypes.c_void_p
    kernel32.GlobalUnlock.argtypes = [wintypes.HANDLE]
    for _ in range(20):   # outro programa pode estar com a área aberta por um instante
        if user32.OpenClipboard(None):
            try:
                handle = user32.GetClipboardData(13)   # CF_UNICODETEXT
                if not handle:
                    return None
                pointer = kernel32.GlobalLock(handle)
                if not pointer:
                    return None
                try:
                    return ctypes.wstring_at(pointer)
                finally:
                    kernel32.GlobalUnlock(handle)
            finally:
                user32.CloseClipboard()
        time.sleep(0.1)
    return None


def clear_clipboard() -> bool:
    """Esvazia a área de transferência (o link copiado leva o código da reunião). True se esvaziou."""
    import ctypes
    from ctypes import wintypes

    user32 = ctypes.windll.user32
    user32.OpenClipboard.argtypes = [wintypes.HWND]
    user32.OpenClipboard.restype = wintypes.BOOL
    for _ in range(20):
        if user32.OpenClipboard(None):
            try:
                return bool(user32.EmptyClipboard())
            finally:
                user32.CloseClipboard()
        time.sleep(0.1)
    return False


def link_registration(exe) -> dict:
    """O registro do esquema starsonic: ... (o instalador): {"comando": há um comando, "do_app": ele abre este exe}.
    Só para o diagnóstico de um link que não chegou; nada de reunião."""
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Classes\starsonic\shell\open\command") as key:
            command = winreg.QueryValueEx(key, "")[0]
    except OSError:
        return {"comando": False, "do_app": False}
    return {"comando": True, "do_app": os.path.normcase(str(exe)) in os.path.normcase(command)}


# O quadro da reunião mandado para outro endereço (o src do elemento).
LEAVE_SCRIPT = "([selector, src]) => { document.querySelector(selector).src = src; }"
HREF_SCRIPT = "() => location.href"


def probe_left_meeting(page, origin: str, code: str, pump, screen=None) -> dict:
    """Com o quadro da reunião aberto (o da vista): manda esse quadro para o endereço da reunião com mais coisa
    (?x=1), espera 3 s e lê o location.href do documento que ele mostra. {"navegou", "camera", "tela"}: com o
    navegou, a câmera (só o vídeo) e a tela pedidas por esse documento; sem ele (o quadro continuou na reunião), None.
    Se o documento do quadro não se alcança, {"erro": "sem o quadro"} (o portão conta como não visto). `screen` é o
    probe_screen com o vigia (o do item); sem ele, o probe_screen solto."""
    meeting = origin + "/r/" + code
    page.evaluate(LEAVE_SCRIPT, [FRAME_SELECTOR, meeting + "?x=1"])
    pump(LEFT_WAIT_MS)
    frame = page.locator(FRAME_SELECTOR).element_handle().content_frame()
    if frame is None:
        return {"erro": "sem o quadro"}
    try:
        href = frame.evaluate(HREF_SCRIPT)
    except Exception:   # noqa: BLE001 - um documento que não deixa ler (uma página de erro) não é a reunião
        href = None
    if href == meeting:
        return {"navegou": False, "camera": None, "tela": None}
    return {"navegou": True, "camera": probe_media(frame, audio=False, video=True),
            "tela": (screen or probe_screen)(frame, pump)}


def log_lines(log_text: str) -> list[str]:
    """As linhas das regras do quadro no diagnostico.log, sem a data e a hora do começo."""
    lines = []
    for line in log_text.splitlines():
        line = LOG_TIME.sub("", line, count=1)
        if line.startswith(LOG_PREFIXES):
            lines.append(line)
    return lines


def leaks(log_text: str, secrets: list[str]) -> list[str]:
    """Quais segredos (não vazios) aparecem no texto."""
    return [secret for secret in secrets if secret and secret in log_text]


def scrub(value, secrets: dict[str, str]):
    """O valor (um texto, uma lista ou um dicionário, a qualquer profundidade) com cada segredo não vazio trocado
    pelo rótulo dele: {"codigo": "k7q..."} faz de "k7q..." o "<codigo>"."""
    if isinstance(value, str):
        # Os mais longos primeiro: um segredo que contivesse outro não deixa um pedaço para trás.
        for label, secret in sorted(secrets.items(), key=lambda item: -len(item[1] or "")):
            if secret:
                value = value.replace(secret, "<%s>" % label)
        return value
    if isinstance(value, list):
        return [scrub(item, secrets) for item in value]
    if isinstance(value, dict):
        return {key: scrub(item, secrets) for key, item in value.items()}
    return value


def _part(node, *path):
    """O dicionário em node[path...], ou {} quando falta (um record pela metade não quebra o portão)."""
    for key in path:
        node = node.get(key) if isinstance(node, dict) else None
    return node if isinstance(node, dict) else {}


def _list(node, key):
    value = node.get(key)
    return [item for item in value if isinstance(item, str)] if isinstance(value, list) else []


MEETING_MICROPHONE_LINE = "permissao permitida (quadro): 1 https://chat.starcloud-starsonic.com.br"


def microphone_facts(record: dict) -> dict:
    """Como o microfone foi respondido nesta rodada, pelo que o diagnóstico mostra (e não pela versão do WebView2):
    "regra" (o quadro da reunião e o quadro vazio do app deixaram, cada um, a linha da regra do quadro), "perfil"
    (nenhum dos dois deixou linha: o WebView2 respondeu pela permissão que o app guarda no perfil para a origem
    dele, sem evento) ou
    "misto" (só um deixou). Os fatos do modo "perfil": o microfone do quadro da reunião funciona sem linha, e o quadro
    vazio do app (a mesma origem: o próprio app) pode ganhá-lo."""
    main, refusals = _part(record, "principal"), _part(record, "recusas")
    main_lines = _list(main, "diagnostico")
    for attempt in (_part(record, "tela").get("tentativas") or []):
        if isinstance(attempt, dict):
            main_lines += _list(attempt, "diagnostico")
    frame_line = MEETING_MICROPHONE_LINE in main_lines
    blank_line = any(line.startswith(BLANK_MICROPHONE_LINE[0]) for line in _list(refusals, "diagnostico"))
    mode = "regra" if frame_line and blank_line else "perfil" if not frame_line and not blank_line else "misto"
    blank = _part(refusals, "vazio", "microfone")
    return {"modo": mode,
            "quadro_da_reuniao_sem_linha": mode == "perfil" and _part(main, "midia").get("faixas") == TRACKS,
            "quadro_vazio_com_microfone": mode == "perfil" and blank.get("faixas") == ["audio:live"]}


def pass_of_response(text):
    """O passe de uma resposta do POST .../passe (o JSON {"passe": ...}), ou None."""
    try:
        value = json.loads(text)
    except (TypeError, ValueError):
        return None
    passe = value.get("passe") if isinstance(value, dict) else None
    return passe if isinstance(passe, str) and passe else None


def problems_of(record: dict) -> list[str]:
    """O portão do item 13: [] quando a prova passa; uma frase para cada fato que falta. Um record pela metade (uma
    abertura que quebrou) reprova pelo que falta nele, sem levantar exceção."""
    problems = []
    if record.get("endereco") != "privado":
        problems.append("o chat da fumaca nao ficou num endereco privado (%s)" % record.get("endereco"))
    main = _part(record, "principal")
    messages = _list(main, "mensagens")
    if "pronta" not in messages or "estado:entrada" not in messages:
        problems.append("a pagina do quadro nao mandou o pronta e o estado:entrada (%s)" % messages)
    if main.get("quadro") is not True:
        problems.append("a pagina da reuniao nao ficou no quadro da vista (etapas: %s)" % (main.get("etapas"),))
    for name, text in sorted((main.get("erros") or {}).items()) if isinstance(main.get("erros"), dict) else []:
        problems.append("a sonda %s quebrou: %s" % (name, text))
    copied = _part(main, "copiar")
    if copied.get("link") is not True:
        problems.append("o Copiar link da aba nao deixou o link da reuniao na area de transferencia (%s)" % (copied,))
    attributes = _part(main, "atributos")
    if attributes.get("allow") is not True:
        problems.append("o allow do quadro da vista nao e o das cinco permissoes so para a origem do chat")
    if attributes.get("endereco") is not True:
        problems.append("o endereco do quadro da vista nao e o do chat com a reuniao e mais nada (sem o passe)")
    if _part(main, "janela").get("grande") is not True:
        problems.append("a janela nao foi ao tamanho grande depois do Entrar da aba (%s)" % (_part(main, "janela"),))
    bridge = _part(main, "mensagem_do_quadro")
    sent, alive, acted = bridge.get("tem_ponte"), bridge.get("app_aberto"), bridge.get("agiu")
    if sent is not True or alive is not True or acted is not False:
        problems.append("a mensagem do quadro ao executavel (quit) nao foi mandada, fechou o app, a ponte agiu ou o "
                        "log nao se leu (%s)" % (bridge,))
    acting = _part(main, "janela_do_quadro")
    if _part(acting, "topo").get("ficou") is not True:
        problems.append("a navegacao da janela de cima pelo quadro tirou a janela do app da interface (%s)"
                        % (_part(acting, "topo"),))
    fullscreen = _part(acting, "tela_cheia")
    if fullscreen.get("entrou") is not False or fullscreen.get("janela_igual") is not True:
        problems.append("o requestFullscreen do quadro levou a janela para a tela cheia (%s)" % (fullscreen,))
    after = _part(main, "depois_do_entrar")
    if after.get("clicou") is not True or not [s for s in _list(after, "telas") if s != "entrada"]:
        problems.append("o Entrar da pagina da reuniao nao foi clicado, ou ela ficou na tela da entrada (%s)"
                        % (after,))
    if COLLEAGUE_CHANNEL not in _list(after, "canal"):
        problems.append("a pagina nao abriu o canal do colega (%s) depois do Entrar (%s)" % (COLLEAGUE_CHANNEL, after))
    entry = _part(main, "entrada")
    if entry.get("nome") != PERSON:
        problems.append("a entrada nao mostrou o nome da pessoa (%s)" % entry.get("nome"))
    if not entry.get("largura"):
        problems.append("a previa da entrada ficou sem imagem (largura %s)" % entry.get("largura"))
    if entry.get("semAcesso") is not False:
        problems.append("a entrada mostrou o aviso de sem acesso a camera (%s)" % entry.get("semAcesso"))
    if entry.get("entrar") is not True:
        problems.append("a entrada nao mostrou o botao Entrar")
    media = _part(main, "midia")
    if media.get("faixas") != TRACKS:
        problems.append("a camera e o microfone nao vieram no quadro: %s" % media)
    after = _part(main, "do_app", "camera")
    if not str(after.get("erro", "")).startswith("NotAllowedError"):
        problems.append("a pagina do app pediu a camera depois do quadro e nao levou um NotAllowedError: %s" % after)
    speaker = _part(main, "alto_falante")
    outputs = speaker.get("saidas")
    several = isinstance(outputs, int) and outputs > 1
    if speaker.get("ok") is not True or (several and speaker.get("trocou") is not True):
        problems.append("o alto-falante nao trocou no quadro: %s" % speaker)
    screen = _part(record, "tela")
    if not screen.get("ok"):
        problems.append("nenhuma tentativa capturou a tela")
    refusals = _part(record, "recusas")
    for what, name in (("camera", "a camera"), ("tela", "a tela")):
        answer = _part(refusals, "do_app", what)
        if not str(answer.get("erro", "")).startswith("NotAllowedError"):
            problems.append("a pagina do app pediu %s e nao levou um NotAllowedError: %s" % (name, answer))
    refused = _part(refusals, "recusados")
    for name in ("administracao", "consulta", "de_fora"):
        if refused.get(name) is not False:
            problems.append("um quadro recusado carregou (ou nao foi visto): %s" % name)
    blank = _part(refusals, "vazio")
    window_lines = [line for line in _list(refusals, "diagnostico") if line.startswith("permissao deixada (janela)")]
    mode = microphone_facts(record)["modo"]
    for what, name in (("camera", "a camera"), ("microfone", "o microfone"), ("tela", "a tela")):
        answer = _part(blank, what)
        # Com o WebView2 que responde pelo perfil, o quadro vazio do app (a origem do próprio app) pode ter o microfone.
        if what == "microfone" and mode == "perfil":
            continue
        if not str(answer.get("erro", "")).startswith("NotAllowedError"):
            cause = ""
            if what == "microfone":
                # Quem deixou o microfone passar: a regra da janela (a linha dela) ou ninguém (a permissão do perfil).
                cause = (" (a regra da janela deixou: %s)" % "; ".join(window_lines) if window_lines
                         else " (sem linha da regra da janela: ninguem foi consultado)")
            problems.append("o quadro vazio do app pediu %s e nao levou um NotAllowedError: %s%s"
                            % (name, blank.get(what, blank), cause))
    no_allow = _part(refusals, "sem_allow", "microfone")
    if not str(no_allow.get("erro", "")).startswith("NotAllowedError"):
        problems.append("o quadro da reuniao sem o microfone no allow pediu o microfone e nao foi recusado: %s"
                        % (_part(refusals, "sem_allow") or refusals.get("sem_allow"),))
    if main.get("quadro") is True and not main.get("passes_vistos"):
        problems.append("a fumaca nao viu nenhum passe nas respostas do chat: a conferencia dos logs ficaria vazia")
    # A abertura principal em que o vigia matou o app na tela presa (a primeira tentativa prendeu) nao fecha com o
    # --sair: com a repeticao que capturou, isso e esperado (o record diz por que em principal.fechou_porque). Nos
    # outros casos (sem prisao, prisao sem repeticao que capturou, outro motivo) o fechou segue conferido.
    killed = watchdog_killed_main(record)
    closing = [(main, "principal", killed), (refusals, "das recusas", False)]
    repetition = _part(record, "tela", "repeticao")
    if repetition:
        closing.append((repetition, "da repeticao da tela", False))
    for part, name, excused in closing:
        if part.get("fechou") is not True and not excused:
            problems.append("a abertura %s nao fechou com o --sair (%s)" % (name, part.get("fechou")))
    left = _part(refusals, "saiu")
    left_lines = []
    if not isinstance(left.get("navegou"), bool):
        problems.append("nao se sabe se o quadro que deixa a reuniao navegou: %s" % (refusals.get("saiu"),))
    elif left["navegou"]:
        for what, name in (("camera", "a camera"), ("tela", "a tela")):
            answer = _part(left, what)
            if not str(answer.get("erro", "")).startswith("NotAllowedError"):
                problems.append("o quadro fora da reuniao pediu %s e nao levou um NotAllowedError: %s"
                                % (name, left.get(what)))
        left_lines = LEFT_MEETING_LINES
    leaked = record.get("vazou")
    if leaked is None or leaked:
        problems.append("o diagnostico vazou (ou nao foi conferido): %s" % leaked)
    undone = _part(record, "desfeito")
    if undone.get("hosts") is not True:
        problems.append("o hosts nao voltou ao que era")
    if undone.get("certificado") is not True:
        problems.append("o certificado da fumaca ficou na lista do Windows")
    if undone.get("area_de_transferencia") is not True:
        problems.append("a area de transferencia ficou com o link da reuniao")
    # A tentativa da tela é da abertura principal: as linhas dela (uma parte das da principal) contam lá.
    main_lines = _list(main, "diagnostico")
    attempts = screen.get("tentativas")
    for attempt in attempts if isinstance(attempts, list) else []:
        if isinstance(attempt, dict):
            main_lines += _list(attempt, "diagnostico")
    refusal_lines = _list(refusals, "diagnostico")
    main_needed = [(line, False) for line in MAIN_LINES if mode != "perfil" or line != MEETING_MICROPHONE_LINE]
    refusal_needed = [(line, False) for line in REFUSAL_LINES] + ([BLANK_MICROPHONE_LINE] if mode != "perfil" else [])
    wanted = [("principal", main_needed, main_lines),
              ("das recusas", refusal_needed + left_lines, refusal_lines)]
    for name, needed_lines, where in wanted:
        for needed, by_start in needed_lines:
            if not any(line.startswith(needed) if by_start else line == needed for line in where):
                problems.append("falta no diagnostico da abertura %s: %s" % (name, needed))
    return problems


# ---- o item 13 (só no Windows) ----

NOT_THROUGH_FRONT = "a pagina da reuniao nao veio pela frente da fumaca"
LAUNCH_FOLDER_PREFIX = "starsonic-fumaca-reuniao-"
WEBVIEW_GONE_SECONDS = 40
SCREENSHOT = "reuniao-entrada.png"


def _certutil(*arguments) -> int:
    """O código de saída do certutil, na lista de autoridades da máquina (nunca a do usuário: ela abre uma janela)."""
    return subprocess.run(["certutil", *arguments], capture_output=True, timeout=60).returncode


def _must(value, what):
    if not value:
        raise RuntimeError(what)


def _captured(answer) -> bool:
    return isinstance(answer, dict) and answer.get("faixa") == "live"


def _hung(answer) -> bool:
    """A sonda da tela que o vigia matou (o bounded diz "preso"), diferente de uma resposta que só não capturou."""
    return isinstance(answer, dict) and bool(answer.get("preso"))


def watchdog_killed_main(record: dict) -> bool:
    """O vigia matou o app da abertura principal na tela presa e a repeticao capturou: o fechou False dela e
    esperado."""
    attempts = _part(record, "tela").get("tentativas")
    attempts = [one for one in attempts if isinstance(one, dict)] if isinstance(attempts, list) else []
    return (len(attempts) > 1 and _hung(attempts[0].get("resultado"))
            and any(_captured(one.get("resultado")) for one in attempts[1:]))


def repeat_screen_once(attempts: list, retry) -> list:
    """O portão da tela olha a repetição: se a única tentativa até aqui prendeu, retry(tentativa) roda a sonda da tela
    de novo, uma vez, numa abertura nova, e o que ela deu entra na tentativa nova ({"repeticao": True}). Duas tentativas
    já feitas, ou uma que não prendeu (capturou ou deu outro erro), não repetem. Devolve attempts."""
    if len(attempts) == 1 and _hung(attempts[0].get("resultado")):
        again = {"captura": attempts[0].get("captura"), "repeticao": True}
        attempts.append(again)
        again["resultado"] = retry(again)
    return attempts


class _Item:
    """O estado do item 13: o chat, a frente, os segredos (só para tirá-los do que sai) e a abertura de agora."""

    def __init__(self, smoke, pw, win, exe, capturas, result, problems, record):
        self.smoke, self.pw, self.win, self.exe, self.capturas = smoke, pw, win, exe, capturas
        self.result, self.problems, self.record = result, problems, record
        self.chat = self.front = None
        self.key = self.code = None
        self.secrets = {}
        self.passes = []
        self.raw_logs = []
        self.folders = []
        self.current = {}

    def watch_passes(self, page):
        """Ouve, pelo CDP, as respostas do POST .../passe da página do app: o passe sai delas, não do que o app imprime.
        O corpo só é lido depois (collect_passes), fora do evento."""
        self.current["passe_ids"] = []
        try:
            cdp = page.context.new_cdp_session(page)
            cdp.send("Network.enable")
            ids = self.current["passe_ids"]

            def seen(event):
                url = (event.get("response") or {}).get("url") or ""
                if re.search(r"/api/v1/reunioes/[^/?#]+/passe$", url):
                    ids.append(event.get("requestId"))

            cdp.on("Network.responseReceived", seen)
            self.current["cdp"] = cdp
        except Exception as error:   # noqa: BLE001 - sem o CDP de rede, o portao diz que nao viu passe
            self.say("os passes nao serao vistos: %s" % type(error).__name__)

    def collect_passes(self, part):
        """Lê o corpo das respostas do passe vistas até agora e guarda cada passe para tirá-lo do que sai e conferir os
        logs. part["passes_vistos"] é só a conta."""
        cdp = self.current.get("cdp")
        done = self.current.setdefault("passe_lidos", set())
        for request_id in list(self.current.get("passe_ids", [])):
            if cdp is None or request_id in done:
                continue
            done.add(request_id)
            try:
                body = cdp.send("Network.getResponseBody", {"requestId": request_id}).get("body")
            except Exception:   # noqa: BLE001 - uma resposta que o navegador ja soltou
                continue
            one = pass_of_response(body)
            if one and one not in self.passes:
                self.passes.append(one)
        part["passes_vistos"] = len(self.passes)

    def clean(self, value):
        value = scrub(value, self.secrets)
        for one in self.passes:
            value = scrub(value, {"passe": one})
        return value

    def say(self, text):
        self.smoke.log("reuniao: " + self.clean(text))

    def folder(self, prefix):
        path = pathlib.Path(tempfile.mkdtemp(prefix=prefix))
        self.folders.append(path)
        return path

    def close(self):
        """browser.close() e o --sair; se o --sair falhar, o app é morto. True se o --sair fechou o app com 0."""
        browser, app = self.current.pop("browser", None), self.current.pop("app", None)
        if browser is not None:
            try:
                browser.close()
            except Exception:   # noqa: BLE001 - o navegador do CDP já caído não impede o --sair
                pass
        if app is None:
            return False
        try:
            app.quit()
            return True
        except Exception:   # noqa: BLE001 - o --sair que falha ou demora: o app é morto e a prova segue
            app.kill()
            return False

    def launch(self, which, part, capture, lna, body, console=False):
        """Uma abertura do app, no try dela: o erro fica na parte dela e em problems, e a próxima abertura roda. Só a
        página que não veio pela frente para o item."""
        smoke = self.smoke
        part["argumentos"] = meeting_arguments(smoke.browser_arguments(), capture, lna)
        data_dir = self.folder(LAUNCH_FOLDER_PREFIX)
        self.current["data_dir"] = data_dir
        lines = []
        try:
            try:
                self.say("abertura %s: %s" % (which, part["argumentos"]))
                # Os argumentos da política só valem para um WebView2 que ainda não está aberto.
                if not smoke.wait_for(lambda: smoke.webview_processes() == 0, WEBVIEW_GONE_SECONDS, interval=1):
                    raise smoke.SmokeFailure("o WebView2 da abertura anterior nao saiu")
                # O App tira os argumentos dessa chave e os escreve na política da máquina, nunca no ambiente.
                self.current["app"] = smoke.App(self.exe, data_dir,
                                                {"WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS": part["argumentos"]})
                browser = self.current["browser"] = smoke.connect(self.pw)
                if self.record.get("webview2") is None:
                    self.record["webview2"] = (smoke.cdp_ready() or {}).get("Browser")
                page = smoke.find_page(browser, "/index.html", 60, lambda ms: time.sleep(ms / 1000.0))
                # A página do app pronta antes de tudo: a pasta de dados nova abre na tela Entrar.
                page.locator("#entrar-servidor").wait_for(timeout=60000)
                page.on("console", lambda message: lines.append("%s: %s" % (message.type, message.text)))
                page.on("pageerror", lambda error: lines.append("pageerror: %s" % error))
                body(page, page.wait_for_timeout)
            finally:
                try:
                    self.collect_passes(part)
                except Exception:   # noqa: BLE001 - o navegador já caído: os passes que se viram ficam
                    pass
                self.current.pop("cdp", None)
                part.setdefault("fechou", self.close())
                if console:
                    part["console"] = self.clean(lines)
                text = smoke.read_log(data_dir)
                self.raw_logs.append(text)
                part["diagnostico"] = self.clean(log_lines(text))
                self.say("abertura %s: fechou %s; diagnostico %s" % (which, part["fechou"], part["diagnostico"]))
                self.show_log(data_dir / "diagnostico.log", text)
        except Exception as error:   # noqa: BLE001 - uma abertura que quebra não esconde as outras
            text = self.clean("%s: %s" % (type(error).__name__, error))
            if NOT_THROUGH_FRONT in text:
                raise
            part["erro"] = text
            self.problems.append("reuniao, abertura %s: %s" % (which, text))
            self.say("abertura %s quebrou: %s" % (which, text))

    def show_log(self, path, text):
        """O diagnostico.log da abertura no registro do job, como o show_log do smoke, mas sem os segredos (o registro
        do job é público; o vazou procura no texto cru)."""
        print("--- %s ---" % path, flush=True)
        print(self.clean(text) if text else "(sem o log)", flush=True)
        print("--- fim do diagnostico.log ---", flush=True)

    def step(self, part, name, action) -> bool:
        """Uma etapa do caminho até a reunião: o nome vai em part["etapas"], com "falhou" se ela quebrou (e o caminho
        para aí). O erro vai ao registro sem o que é segredo."""
        stages = part.setdefault("etapas", [])
        try:
            action()
        except Exception as error:   # noqa: BLE001 - a etapa que quebra diz até onde o app chegou
            first = (str(error).splitlines() or [""])[0][:200]
            stages.append("%s: falhou (%s)" % (name, type(error).__name__))
            self.say("etapa %s falhou: %s: %s" % (name, type(error).__name__, first))
            return False
        stages.append(name)
        return True

    def probe(self, part, key, name, action, default=None):
        """part[key] = o que a sonda deu; uma sonda que quebra fica em part["erros"][name] e não derruba as outras."""
        try:
            part[key] = self.clean(action())
        except Exception as error:   # noqa: BLE001
            text = self.clean("%s: %s" % (type(error).__name__, (str(error).splitlines() or [""])[0][:200]))
            part.setdefault("erros", {})[name] = text
            self.say("a sonda %s quebrou: %s" % (name, text))
            if default is not None:
                part[key] = default
        return part.get(key)

    def screen(self, target, pump):
        """O probe_screen com o vigia: preso por HANG_SECONDS (a janela de escolha da tela, o clique que o CDP não
        devolve), o app é morto e o resultado diz {"erro": "sem resposta em N s", "preso": ...}."""
        app, smoke = self.current.get("app"), self.smoke
        if app is None:
            return bounded(HANG_SECONDS, lambda: None, lambda: probe_screen(target, pump), "a tela")

        def capture():
            if desktop_screenshot(pathlib.Path(self.capturas) / HUNG_SCREENSHOT):
                self.say("captura %s" % HUNG_SCREENSHOT)
                self.result.setdefault("capturas", []).append(HUNG_SCREENSHOT)

        def taskkill(pid):
            subprocess.run(["taskkill", "/F", "/T", "/PID", str(pid)], capture_output=True, timeout=30)
            self.say("processo do WebView2 (PID %d) encerrado pelo vigia" % pid)

        stop = make_hang_stop(app.process.pid, capture, smoke.webview_process_rows, smoke.browser_process, taskkill,
                              app.kill)
        answer = bounded(HANG_SECONDS, stop.first, lambda: probe_screen(target, pump), "a tela",
                         then=(HANG_SECOND_STAGE_SECONDS, stop.second))
        if isinstance(answer, dict) and answer.get("preso"):
            stop.second()   # o que sobrou do WebView2 sai antes da próxima abertura
        return answer

    # --- o caminho do app até a vista -----------------------------------------------------------------------------

    def sign_in(self, page):
        smoke = self.smoke
        page.locator("#entrar-servidor").fill(smoke.SERVER)
        page.locator("#entrar-ramal").fill(smoke.RAMAL)
        page.locator("#entrar-senha").fill(smoke.SENHA)
        page.locator("#entrar-nome").fill(PERSON)
        page.locator("form button[type=submit]").click()
        page.get_by_text(smoke.CONNECTED).first.wait_for(timeout=40000)

    def link_chat(self, page):
        # O comando da ponte que o "Ligar ao chat" da interface usa; a chave é a do computador da fumaça.
        page.evaluate(CHAT_LINK_SCRIPT, [self.key, COMPANY])

    def open_tab(self, page):
        tab = page.locator("nav.nav button", has_text="Reuniões")
        tab.wait_for(timeout=60000)
        tab.click()

    def wait_row(self, page):
        page.get_by_text(SUBJECT, exact=True).first.wait_for(timeout=40000)

    def copy_link(self, page, pump, part):
        # A instância única traz a janela para a frente: o clipboard.writeText pede a página com o foco.
        subprocess.run([str(self.exe)], timeout=30)
        page.bring_to_front()
        page.locator("button", has_text="Copiar link").first.click(timeout=20000)
        shown = bool(_wait(lambda: page.get_by_text(LINK_COPIED).count() > 0, time.monotonic() + 10, pump))
        part["copiar"] = {"linha": shown, "link": copied_link_is_meeting_link(read_clipboard(), self.code)}

    def open_by_link(self, part):
        part["registro"] = link_registration(self.exe)
        os.startfile("starsonic://reuniao/%s" % self.code)

    def reach_meeting(self, page, pump, part, copy=False, frame_wait=40):
        """Da página do app sem conta até o quadro da vista: a conta, o chat, a aba, a linha, (o Copiar link), o link do
        app e o quadro. Devolve o Frame ou None; part["etapas"] diz até onde chegou."""
        self.watch_passes(page)
        listen(page, CHAT_ORIGIN)
        for name, action in (("conta", lambda: self.sign_in(page)), ("chat", lambda: self.link_chat(page)),
                             ("aba", lambda: self.open_tab(page)), ("linha", lambda: self.wait_row(page))):
            if not self.step(part, name, action):
                return None
        if copy:
            self.step(part, "copiar", lambda: self.copy_link(page, pump, part))
        if not self.step(part, "link do app", lambda: self.open_by_link(part)):
            return None
        frame = wait_for_frame(page, CHAT_ORIGIN, pump, frame_wait)
        if frame is None:
            part["etapas"].append("quadro: nao veio")
            return None
        part["etapas"].append("quadro")
        if self.front.connections == 0:
            part["fechou"] = self.close()
            raise self.smoke.SmokeFailure(NOT_THROUGH_FRONT)
        self.step(part, "entrada", lambda: _must(wait_for_entry(page, pump), "sem o estado da entrada"))
        self.collect_passes(part)
        said = self.clean(read_messages(page))
        self.say("quadro aberto; mensagens %s; microfone %s; csp %s"
                 % (said["mensagens"], said["microfone"], said["csp"]))
        return frame

    # --- os passos ------------------------------------------------------------------------------------------------

    def start(self, chat_binary):
        """1. O chat, os certificados, a frente, a autoridade na lista do Windows e o nome no hosts."""
        smoke = self.smoke
        self.chat = reuniao_local.LocalChat(chat_binary, self.folder("starsonic-fumaca-chat-"),
                                            [reuniao_local.APP_ORIGIN, CHAT_ORIGIN])
        self.chat.start()
        self.say("o chat de teste subiu no 127.0.0.1:%d" % self.chat.port)
        address, kind = reuniao_local.private_address()
        self.record["endereco"] = kind
        ca_pem, cert_pem, key_pem = reuniao_local.make_certificates(reuniao_local.CHAT_NAME)
        self.thumbprint = reuniao_local.thumbprint(ca_pem)
        self.front = reuniao_local.TlsFront(address, reuniao_local.CHAT_PORT, self.chat.port, cert_pem, key_pem)
        self.front.start()
        self.say("a frente TLS escuta no endereco %s (%s), porta %d" % (kind, address, self.front.port))
        ca_file = self.folder("starsonic-fumaca-autoridade-") / "autoridade.pem"
        ca_file.write_bytes(ca_pem)
        self.ca_added = True   # antes do certutil: o finally tira a autoridade mesmo se ele quebrar no meio
        code = _certutil("-addstore", "-f", "Root", str(ca_file))
        if code != 0:
            raise smoke.SmokeFailure("certutil -addstore Root terminou com o codigo %d" % code)
        self.say("a autoridade da fumaca entrou na lista do Windows (%s)" % self.thumbprint)
        self.original_hosts = smoke.HOSTS_FILE.read_bytes()
        self.hosts_written = True
        smoke.HOSTS_FILE.write_bytes(smoke.hosts_with(self.original_hosts, address, reuniao_local.CHAT_NAME))
        smoke.flush_dns()
        self.say("o nome %s foi para o hosts" % reuniao_local.CHAT_NAME)
        self.address, self.ca_pem = address, ca_pem

    def check_name(self):
        """2. O nome do chat leva só à frente da fumaça, e a autoridade está onde o WebView2 olha. Sem isso, o app não
        abre: nenhum pedido do teste pode chegar ao chat de verdade."""
        smoke = self.smoke
        name, port = reuniao_local.CHAT_NAME, reuniao_local.CHAT_PORT
        try:
            found = {info[4][0] for info in socket.getaddrinfo(name, port, type=socket.SOCK_STREAM)}
        except OSError as error:
            raise smoke.SmokeFailure("o nome do chat nao resolveu (%s)" % type(error).__name__)
        if found != {self.address}:
            raise smoke.SmokeFailure("o nome do chat nao leva so a frente da fumaca: %d endereco(s), %s o da frente"
                                     % (len(found), "com" if self.address in found else "sem"))
        # Só a autoridade da fumaça vale aqui: um servidor que não é a frente não completa o aperto de mão.
        context = ssl.create_default_context(cadata=self.ca_pem.decode("ascii"))
        before = self.front.connections
        connection = http.client.HTTPSConnection(name, port, context=context, timeout=20)   # sem proxy nenhum
        try:
            connection.request("GET", "/admin/entrar")
            response = connection.getresponse()
            response.read()
            status = response.status
        except (OSError, http.client.HTTPException) as error:
            raise smoke.SmokeFailure("o pedido https pelo nome do chat falhou: %s" % type(error).__name__)
        finally:
            connection.close()
        if status != 200 or self.front.connections <= before:
            raise smoke.SmokeFailure("o pedido https pelo nome do chat respondeu %d, com %d ligacao(oes) na frente"
                                     % (status, self.front.connections - before))
        if _certutil("-store", "Root", self.thumbprint) != 0:
            raise smoke.SmokeFailure("o certutil -store Root nao acha a autoridade da fumaca")
        self.say("o nome leva a frente (%d endereco), o pedido https respondeu 200 por ela e a autoridade esta na "
                 "lista do Windows" % len(found))

    def prepare(self):
        """3. A empresa, o computador, a pessoa e a reunião."""
        link = self.chat.company_with_meetings(COMPANY)
        self.secrets["vinculo"] = link
        self.key = self.chat.link_computer(link, COMPUTER)
        self.secrets["chave"] = self.key
        self.chat.enter_person(self.key, RAMAL, PERSON)
        self.code = self.chat.schedule_meeting(self.key, SUBJECT)
        self.secrets["codigo"] = self.code
        self.say("a empresa, o computador, a pessoa e a reuniao estao no chat de teste")

    def run_main(self):
        """4. A abertura principal: a reunião pelo link do app na vista, o Copiar link da aba, a entrada, a mídia, a
        câmera pedida depois pela página do app, o alto-falante, a mensagem do quadro à ponte, a captura, o quadro
        mexendo na janela, o Entrar da página e, por último, a tela (com uma repetição se ela prender)."""
        main, screen = self.record["principal"], self.record["tela"]
        attempt = {"captura": "pedaco"}
        screen["tentativas"].append(attempt)
        smoke = self.smoke

        def body(page, pump):
            frame = self.reach_meeting(page, pump, main, copy=True)
            main["quadro"] = frame is not None
            said = self.clean(read_messages(page))
            main.update({"mensagens": said["mensagens"], "microfone": said["microfone"], "csp": said["csp"]})
            if frame is None:
                return
            hwnd = smoke.main_window(self.win, self.current["app"].process.pid)
            for step in self.main_steps(page, frame, hwnd, pump, main, attempt).values():
                step()

        self.launch("principal", main, "pedaco", False, body, console=True)
        attempt["diagnostico"] = [line for line in main.get("diagnostico", []) if line.startswith("captura de tela")]
        # A sonda da tela que prende (o WebView2 131 trava de vez em quando) tem uma repetição, só ela, numa abertura
        # nova. O portão olha a repetição, e as duas tentativas ficam no record.
        repeat_screen_once(screen["tentativas"], self.run_screen_again)
        if any(_captured(one.get("resultado")) for one in screen["tentativas"]):
            screen["ok"] = "pedaco"
        if main.get("fechou") is False and watchdog_killed_main(self.record):
            main["fechou_porque"] = "o vigia matou o app na tela presa, e a repeticao capturou"

    def main_steps(self, page, frame, hwnd, pump, main, attempt):
        """As sondas da abertura principal, na ordem em que rodam (o dict guarda a ordem). A tela por último: o vigia
        que mata o WebView2 de uma tela presa não estraga as outras sondas da abertura."""
        def midia():
            self.probe(main, "midia", "midia", lambda: probe_media(frame))
            self.say("camera e microfone: %s" % main.get("midia"))

        def alto_falante():
            self.probe(main, "alto_falante", "alto_falante", lambda: probe_speaker(frame))
            self.say("alto-falante: %s" % main.get("alto_falante"))

        def mensagem_do_quadro():
            self.probe(main, "mensagem_do_quadro", "mensagem_do_quadro", lambda: self.frame_message(page, frame, pump))
            self.say("a mensagem do quadro ao executavel: %s" % main.get("mensagem_do_quadro"))

        def janela_do_quadro():
            self.probe(main, "janela_do_quadro", "janela_do_quadro",
                       lambda: self.frame_acting(page, frame, hwnd, pump))
            self.say("o quadro mexendo na janela: %s" % main.get("janela_do_quadro"))

        def depois_do_entrar():
            self.probe(main, "depois_do_entrar", "depois_do_entrar", lambda: probe_after_enter(page, frame, pump))
            self.say("depois do Entrar da pagina: %s" % main.get("depois_do_entrar"))
            self.attempt_screenshot(page, "reuniao-depois-do-entrar.png")

        def tela():
            attempt["resultado"] = self.clean(self.screen(frame, pump))
            self.say("tela (pedaco): %s" % attempt["resultado"])

        return {
            "janela": lambda: self.probe(main, "janela", "janela", lambda: self.measure_window(page, hwnd, pump)),
            "atributos": lambda: self.probe(main, "atributos", "atributos", lambda: self.attributes(page, frame, main)),
            "entrada": lambda: (self.probe(main, "entrada", "entrada", lambda: probe_entry(frame, pump)),
                                self.say("entrada: %s" % main.get("entrada"))),
            "midia": midia,
            # A página do app pede a câmera depois de o quadro tê-la ganho: a dele não vale para ela.
            "do_app": lambda: self.probe(main, "do_app", "do_app",
                                         lambda: {"camera": probe_media(page, audio=False, video=True)}),
            "alto_falante": alto_falante,
            "mensagem_do_quadro": mensagem_do_quadro,
            "captura": lambda: self.attempt_screenshot(page, SCREENSHOT),
            "janela_do_quadro": janela_do_quadro,
            "depois_do_entrar": depois_do_entrar,
            "tela": tela,
        }

    def run_screen_again(self, attempt):
        """A repetição da tela: uma abertura nova só com o caminho até o quadro e a sonda da tela. O que a abertura deu
        (as etapas, as linhas do diagnóstico) fica em record["tela"]["repeticao"]. Devolve o resultado da sonda."""
        part = self.record["tela"].setdefault("repeticao", {})
        self.say("a tela prendeu: repetindo uma vez numa abertura so da tela")

        def body(page, pump):
            frame = self.reach_meeting(page, pump, part)
            if frame is None:
                return
            attempt["resultado"] = self.clean(self.screen(frame, pump))
            self.say("tela (repeticao): %s" % attempt["resultado"])

        self.launch("tela", part, "pedaco", False, body)
        attempt["diagnostico"] = [line for line in part.get("diagnostico", []) if line.startswith("captura de tela")]
        return attempt.get("resultado") or {"erro": "sem o quadro"}

    def attempt_screenshot(self, page, name):
        try:
            self.smoke.screenshot(page, self.capturas, name, self.result)
        except Exception as error:   # noqa: BLE001 - a captura é só para quem lê o resultado
            self.say("a captura %s nao saiu: %s" % (name, type(error).__name__))

    def measure_window(self, page, hwnd, pump):
        """O tamanho da janela depois do Entrar: espera até 15 s a janela passar do normal (400 de largura lógica)."""
        deadline = time.monotonic() + 15
        while True:
            info = self.smoke.measure(self.win, hwnd, page)
            wide = info["logicos"][0] > self.smoke.LOGICAL_SIZE[0]
            if wide or time.monotonic() >= deadline:
                return {"logicos": info["logicos"], "grande": wide}
            pump(500)

    def attributes(self, page, frame, main):
        """O allow, o endereço e o title do iframe, o foco, e a versão do WebView2 que a página do quadro vê."""
        found = probe_attributes(page, CHAT_ORIGIN, self.code)
        seen = frame.evaluate(AGENT_SCRIPT)
        edg = re.search(r"\bEdg/(\d+)", seen.get("agente") or "")
        main["foco"] = {"quadro_ativo": found.get("ativo"), "documento": seen.get("foco")}
        main["agente"] = {"edg": int(edg.group(1)) if edg else None}
        return {key: found.get(key) for key in ("allow", "endereco", "titulo")}

    def frame_message(self, page, frame, pump):
        """O quadro manda o quit ao executavel: 2 s depois o app está aberto e o núcleo não recebeu o pedido."""
        has = post_quit_message(frame)
        pump(2000)
        open_now = self.current["app"].process.poll() is None
        if open_now:
            open_now = page.evaluate("() => 1") == 1
        return {"tem_ponte": has, "app_aberto": open_now,
                "agiu": bridge_acted_in(read_diagnostic(self.current["data_dir"]))}

    def frame_acting(self, page, frame, hwnd, pump):
        """A janela nova, a tela cheia e a janela de cima pedidas pelo quadro (cada uma num clique de verdade)."""
        out = {"nova": probe_action(frame, pump, "nova")}
        before = tuple(self.win.rect(hwnd))
        out["tela_cheia"] = probe_action(frame, pump, "telaCheia")
        pump(1000)
        out["tela_cheia"]["janela_igual"] = tuple(self.win.rect(hwnd)) == before
        out["topo"] = probe_action(frame, pump, "topo")
        pump(2000)
        href = page.evaluate("() => location.href")
        out["topo"]["ficou"] = isinstance(href, str) and href.startswith(reuniao_local.APP_ORIGIN + "/")
        return out

    def run_local_network(self):
        """5. A proteção Local Network Access ligada: o caminho até a vista e o quadro, só para registrar."""
        part = self.record["lna"]

        def body(page, pump):
            frame = self.reach_meeting(page, pump, part, frame_wait=20)
            part["quadro"] = frame is not None
            part["mensagens"] = self.clean(read_messages(page))["mensagens"]
            if frame is None:
                part["nao_abriu"] = bool(_wait(lambda: page.get_by_text(NOT_OPENED).count() > 0,
                                               time.monotonic() + 30, pump))

        self.launch("lna", part, "pedaco", True, body, console=True)

    def run_refusals(self):
        """6. Por último: o que a página do app pede e não leva, os três quadros que não entram, o quadro do app sem
        endereço (a câmera, o microfone e a tela) e, com a vista aberta pelo link, o quadro que deixa a reunião."""
        part = self.record["recusas"]

        def body(page, pump):
            listen(page, CHAT_ORIGIN)
            part["do_app"] = {}
            part["do_app"]["camera"] = self.clean(probe_media(page, audio=False, video=True))
            part["do_app"]["tela"] = self.clean(self.screen(page, pump))
            self.say("a pagina do app pediu: %s" % part["do_app"])
            part["recusados"] = probe_refused_frames(page, CHAT_ORIGIN, self.code, pump)
            part["csp"] = self.clean(read_messages(page)["csp"])
            self.say("quadros recusados (carregou?): %s; csp %s" % (part["recusados"], part["csp"]))
            # Um quadro do próprio app, sem endereço: não é uma reunião, e não ganha a câmera, o microfone nem a tela.
            part["vazio"] = self.clean(probe_blank_frame(page, pump, self.screen))
            self.say("o quadro vazio do app pediu: %s" % part["vazio"])
            # O microfone do quadro da reunião sem o microfone no allow: a política de permissões o recusa, com o
            # WebView2 que responde pela regra do quadro ou pelo perfil.
            part["sem_allow"] = self.clean(probe_no_allow_frame(page, CHAT_ORIGIN, self.code, pump))
            self.say("o quadro da reuniao sem o microfone no allow pediu: %s" % part["sem_allow"])
            # O quadro que deixa a reunião: só um documento de reunião ganha a câmera e a tela.
            frame = self.reach_meeting(page, pump, part)
            part["saiu"] = ({"erro": "sem o quadro"} if frame is None else
                            self.clean(probe_left_meeting(page, CHAT_ORIGIN, self.code, pump, self.screen)))
            self.say("o quadro que deixa a reuniao: %s" % part["saiu"])

        self.launch("recusas", part, "pedaco", False, body)

    def find_leaks(self):
        """7. O que vazou para os diagnósticos (no texto cru), pelo rótulo."""
        found = []
        for label, values in (("codigo", [self.code]), ("passe", self.passes), ("chave", [self.key]),
                              ("pessoa", [PERSON]), ("empresa", [COMPANY]), ("assunto", [SUBJECT]),
                              ("link", [CHAT_ORIGIN + "/r/" + str(self.code),
                                        "starsonic://reuniao/" + str(self.code)])):
            if any(leaks(text, [value for value in values if value]) for text in self.raw_logs):
                found.append(label)
        self.record["vazou"] = found
        self.record["microfone"] = microphone_facts(self.record)
        self.say("vazou: %s" % found)
        self.say("o microfone: %s" % self.record["microfone"])

    def undo(self):
        """8. Tudo de volta, cada passo no try dele; o desfeito confere o hosts e a lista do Windows."""
        smoke = self.smoke
        steps = [("o app", self.close)]
        if getattr(self, "hosts_written", False):
            steps.append(("o hosts", lambda: (smoke.HOSTS_FILE.write_bytes(self.original_hosts), smoke.flush_dns())))
        if getattr(self, "ca_added", False):
            steps.append(("a autoridade", lambda: _certutil("-delstore", "Root", self.thumbprint)))
        if self.front is not None:
            steps.append(("a frente", self.front.stop))
        if self.chat is not None:
            steps.append(("o chat", self.chat.stop))
        steps.append(("as pastas", lambda: [shutil.rmtree(path, ignore_errors=True) for path in self.folders]))
        for name, step in steps:
            try:
                step()
            except Exception as error:   # noqa: BLE001 - um passo que falha não impede os outros
                self.say("desfazer %s falhou: %s" % (name, type(error).__name__))
        undone = self.record["desfeito"]
        try:
            text = read_clipboard()
            if text and self.code and self.code in text:
                clear_clipboard()
                text = read_clipboard()
            undone["area_de_transferencia"] = not (text and self.code and self.code in text)
        except Exception:   # noqa: BLE001
            undone["area_de_transferencia"] = False
        try:
            undone["hosts"] = (not getattr(self, "hosts_written", False)
                               or smoke.HOSTS_FILE.read_bytes() == self.original_hosts)
        except OSError:
            undone["hosts"] = False
        try:
            undone["certificado"] = (getattr(self, "thumbprint", None) is None
                                     or _certutil("-store", "Root", self.thumbprint) != 0)
        except (OSError, subprocess.SubprocessError):
            undone["certificado"] = False
        self.say("desfeito: %s" % undone)


def run_meeting(smoke, pw, win, exe, capturas, result, problems, chat_binary) -> None:
    """O item 13: a página da reunião num iframe da janela do app instalado. O record vai a result["reuniao"] desde o
    começo e se enche no caminho; o que falta nele reprova pelo problems_of, no fim. Uma falha antes da primeira
    abertura (o chat, a frente, a conferência do nome) e a página que não veio pela frente levantam SmokeFailure."""
    record = result["reuniao"] = {"endereco": None, "webview2": None, "principal": {},
                                  "tela": {"tentativas": [], "ok": None}, "lna": {}, "recusas": {}, "vazou": None,
                                  "desfeito": {"hosts": None, "certificado": None, "area_de_transferencia": None}}
    item = _Item(smoke, pw, win, exe, capturas, result, problems, record)
    try:
        try:
            item.start(chat_binary)
            item.check_name()
            item.prepare()
            item.run_main()
            item.run_local_network()
            item.run_refusals()
            item.find_leaks()
        finally:
            item.undo()
    except Exception as error:   # noqa: BLE001 - o texto que sai daqui vai ao registro público do job
        text = str(error) if isinstance(error, smoke.SmokeFailure) else "%s: %s" % (type(error).__name__, error)
        raise smoke.SmokeFailure("reuniao: " + item.clean(text)) from None
    problems.extend(problems_of(record))
