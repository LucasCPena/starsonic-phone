"""Testes do item 13 da fumaça do Windows (reuniao_fumaca.py): os argumentos de cada abertura, as linhas do
diagnostico.log, o portão (problems_of) e o ensaio do lado do navegador, num Chromium do Playwright no lugar do
WebView2. O ensaio pede o STARSONIC_CHAT_BIN; o navegador dele abre sem as variáveis de proxy e só conhece o nome do
chat, que leva à frente TLS no 127.0.0.1 (nenhum outro nome existe). Rodar da raiz do repositório:
STARSONIC_CHAT_BIN=$PWD/work/starsonic-chat python3 -m unittest -v tests/smoke/test_reuniao_fumaca.py"""
import os
import pathlib
import re
import sys
import tempfile
import time
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import reuniao_fumaca  # noqa: E402
import reuniao_local  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parents[2]


class ArgumentsTest(unittest.TestCase):
    def test_each_opening_has_its_arguments(self):
        base = "--remote-debugging-port=9333 --autoplay-policy=no-user-gesture-required"
        fake = base + " --use-fake-device-for-media-stream"
        self.assertEqual(reuniao_fumaca.meeting_arguments(base), fake)
        self.assertEqual(
            reuniao_fumaca.meeting_arguments(base, "pedaco"), fake + " --auto-select-desktop-capture-source=Entire"
        )
        # So a tentativa que capturou na prova no WebView2 de verdade ficou; as outras saíram.
        for gone in ("inteiro", "falsa"):
            with self.assertRaises(KeyError):
                reuniao_fumaca.meeting_arguments(base, gone)
        self.assertEqual(reuniao_fumaca.meeting_arguments(base, "pedaco", lna=True),
                         fake + " --auto-select-desktop-capture-source=Entire"
                         " --enable-features=LocalNetworkAccessChecks,msWebViewAllowLocalNetworkAccessChecks")


# As linhas que cada abertura tem de escrever, inteiras.
CHAT = "https://chat.starcloud-starsonic.com.br"
MAIN_LINES = ["reunioes: link do app",
              "navegacao do quadro permitida: " + CHAT,
              "permissao permitida (quadro): 2 " + CHAT,
              "permissao permitida (quadro): 1 " + CHAT,
              "captura de tela permitida (quadro)",
              "permissao negada: 2 https://app.starsonic.local",
              "janela nova bloqueada: https://exemplo.com.br",
              "navegacao bloqueada: https://exemplo.org"]
REFUSAL_LINES = ["permissao negada: 2 https://app.starsonic.local",
                 "navegacao bloqueada: " + CHAT,
                 "captura de tela cancelada",
                 "permissao negada (quadro): 1 (sem documento)"]
# A do microfone do quadro que não é de reunião, procurada pelo começo.
BLANK_MICROPHONE_START = "permissao negada (quadro): 1 "
# As do quadro que deixa a reunião (o "saiu" com o navegou), na abertura das recusas; a primeira, pelo começo.
LEFT_LINES = ["permissao negada (quadro): 2 " + CHAT,
              "captura de tela cancelada (quadro)"]
LEFT_NEEDED = ["permissao negada (quadro): 2 ", LEFT_LINES[1]]
NOT_ALLOWED = {"erro": "NotAllowedError: Permission denied"}
CODE = "k7q49xwpht"


def missing(launch, line):
    return "falta no diagnostico da abertura %s: %s" % (launch, line)


def left_meeting():
    """O record de um quadro que deixou a reunião: ele navegou, não ganhou a câmera nem a tela, e as duas linhas de
    recusa dele estão no diagnóstico das recusas."""
    record = complete()
    record["recusas"]["saiu"] = {"navegou": True, "camera": dict(NOT_ALLOWED), "tela": dict(NOT_ALLOWED)}
    record["recusas"]["diagnostico"] = REFUSAL_LINES + LEFT_LINES
    return record


def complete():
    """O record de uma prova que passa: a reunião aberta pelo link do app na vista de verdade, a página no quadro dela
    (a entrada do colega, a mídia, o "Entrar" clicado), as sondas das regras e as recusas."""
    return {"endereco": "privado", "webview2": "Edg/154.0.0.0",
            "principal": {"argumentos": "", "mensagens": ["pronta", "estado:entrada"], "microfone": True,
                          "quadro": True,
                          "etapas": ["conta", "chat", "aba", "linha", "copiar", "link do app", "quadro"],
                          "copiar": {"linha": True, "link": True},
                          "atributos": {"allow": True, "endereco": True, "titulo": True},
                          "janela": {"logicos": [1280, 800], "grande": True},
                          "foco": {"quadro_ativo": True, "documento": True},
                          "agente": {"edg": 154},
                          "entrada": {"nome": "Ana Souza", "largura": 1280, "imagem": "ligada", "semAcesso": False,
                                      "entrar": True},
                          "midia": {"faixas": ["audio:live", "video:live"]},
                          "do_app": {"camera": dict(NOT_ALLOWED)},
                          "alto_falante": {"saidas": 3, "ok": True, "trocou": True},
                          "mensagem_do_quadro": {"tem_ponte": True, "app_aberto": True, "agiu": False},
                          "janela_do_quadro": {"nova": {"aberta": False}, "topo": {"ficou": True},
                                               "tela_cheia": {"entrou": False, "erro": "TypeError",
                                                              "janela_igual": True}},
                          "depois_do_entrar": {"clicou": True, "telas": ["entrada", "entrando", "aviso"],
                                               "canal": ["/api/v1/pagina/canal entrar"],
                                               "mensagens": ["pronta", "estado:entrada"]},
                          "passes_vistos": 2,
                          "fechou": True, "console": [], "csp": [], "diagnostico": list(MAIN_LINES)},
            "tela": {"tentativas": [{"captura": "pedaco", "resultado": {"faixa": "live", "superficie": "monitor"},
                                     "diagnostico": []}], "ok": "pedaco"},
            "lna": {"argumentos": "", "quadro": True, "mensagens": ["pronta"], "console": [], "diagnostico": []},
            "recusas": {"argumentos": "",
                        "do_app": {"camera": dict(NOT_ALLOWED), "tela": dict(NOT_ALLOWED)},
                        "recusados": {"administracao": False, "consulta": False, "de_fora": False},
                        "vazio": {"camera": dict(NOT_ALLOWED), "tela": dict(NOT_ALLOWED),
                                  "microfone": dict(NOT_ALLOWED)},
                        "sem_allow": {"microfone": dict(NOT_ALLOWED)},
                        "saiu": {"navegou": False, "camera": None, "tela": None},
                        "fechou": True, "csp": [], "diagnostico": list(REFUSAL_LINES)},
            "vazou": [],
            "desfeito": {"hosts": True, "certificado": True, "area_de_transferencia": True}}


class LogTest(unittest.TestCase):
    def test_only_the_lines_of_the_frame_rules_are_kept_without_the_time(self):
        log = "\r\n".join(["2026-11-24 10:00:00.001 interface pronta",
                           "2026-11-24 10:00:01.002 permissao negada: 2 https://app.starsonic.local",
                           "2026-11-24 10:00:02.003 captura de tela cancelada",
                           "2026-11-24 10:00:03.004 navegacao bloqueada: file:",
                           "2026-11-24 10:00:04.005 o quadro nao carregou (erro 7)",
                           "2026-11-24 10:00:05.006 chat: chatKey",
                           "2026-11-24 10:00:06.007 quadro fora da regra: https://chat.starcloud-starsonic.com.br",
                           "2026-11-24 10:00:07.008 mensagem ignorada de https://chat.starcloud-starsonic.com.br",
                           "2026-11-24 10:00:08.009 quadro sem o evento do conteudo",
                           "2026-11-24 10:00:09.010 reunioes: link do app",
                           "2026-11-24 10:00:10.011 reunioes: link aberto: https://exemplo.com.br",
                           "2026-11-24 10:00:11.012 permissao deixada (janela): 1 https://app.starsonic.local",
                           "2026-11-24 10:00:12.013 janela nova bloqueada: https://exemplo.com.br",
                           "2026-11-24 10:00:13.014 mensagem ignorada (quadro)",
                           "2026-11-24 10:00:14.015 pedido para sair (interface)", ""])
        self.assertEqual(reuniao_fumaca.log_lines(log),
                         ["permissao negada: 2 https://app.starsonic.local", "captura de tela cancelada",
                          "navegacao bloqueada: file:", "o quadro nao carregou (erro 7)",
                          "quadro fora da regra: https://chat.starcloud-starsonic.com.br",
                          "mensagem ignorada de https://chat.starcloud-starsonic.com.br",
                          "quadro sem o evento do conteudo", "reunioes: link do app",
                          "reunioes: link aberto: https://exemplo.com.br",
                          "permissao deixada (janela): 1 https://app.starsonic.local",
                          "janela nova bloqueada: https://exemplo.com.br", "mensagem ignorada (quadro)",
                          "pedido para sair (interface)"])

    def test_a_secret_in_the_log_is_found(self):
        log = "2026-11-24 10:00:00.001 navegacao bloqueada: https://exemplo.com.br/r/k7q49xwpht"
        self.assertEqual(reuniao_fumaca.leaks(log, ["k7q49xwpht", "Ana Souza", ""]), ["k7q49xwpht"])
        self.assertEqual(reuniao_fumaca.leaks("", ["k7q49xwpht"]), [])

    def test_a_secret_is_replaced_by_its_label_at_any_depth(self):
        self.assertEqual(
            reuniao_fumaca.scrub({"console": ["GET https://x/r/k7q49xwpht 404"], "erro": "passe abc123", "n": 3},
                                 {"codigo": "k7q49xwpht", "passe": "abc123", "chave": ""}),
            {"console": ["GET https://x/r/<codigo> 404"], "erro": "passe <passe>", "n": 3})


class VerdictTest(unittest.TestCase):
    def test_a_complete_record_passes(self):
        self.assertEqual(reuniao_fumaca.problems_of(complete()), [])

    def test_each_missing_fact_fails_and_the_problem_names_it(self):
        def changed(path, value):
            record = complete()
            node = record
            for key in path[:-1]:
                node = node[key]
            node[path[-1]] = value
            return record

        cases = [
            (("endereco",), "loopback", "privado"),
            (("principal", "mensagens"), ["pronta"], "entrada"),
            (("principal", "quadro"), False, "quadro"),
            (("principal", "entrada", "nome"), "Outra Pessoa", "nome"),
            (("principal", "entrada", "largura"), 0, "imagem"),
            (("principal", "entrada", "semAcesso"), True, "acesso"),
            (("principal", "entrada", "entrar"), False, "Entrar"),
            (("principal", "midia"), {"faixas": ["audio:live"]}, "camera"),
            (("principal", "midia"), {"erro": "NotAllowedError: Permission denied"}, "camera"),
            (("principal", "alto_falante"), {"erro": "NotAllowedError: x"}, "alto-falante"),
            (("principal", "alto_falante"), {"saidas": 3, "ok": True, "trocou": False}, "alto-falante"),
            (("tela", "ok"), None, "tela"),
            (("recusas", "do_app", "camera"), {"faixas": ["video:live"]}, "pagina do app"),
            (("recusas", "do_app", "tela"), {"faixa": "live", "superficie": "monitor"}, "pagina do app"),
            (("recusas", "recusados", "administracao"), True, "administracao"),
            (("recusas", "recusados", "consulta"), True, "consulta"),
            (("recusas", "recusados", "de_fora"), True, "de_fora"),
            (("principal", "do_app", "camera"), {"faixas": ["video:live"]}, "pagina do app"),
            (("principal", "do_app", "camera"), None, "depois do quadro"),
            (("recusas", "vazio", "camera"), {"faixas": ["video:live"]}, "quadro vazio"),
            (("recusas", "vazio", "tela"), {"faixa": "live", "superficie": "monitor"}, "quadro vazio"),
            (("recusas", "vazio", "tela"), {"erro": "sem resposta"}, "quadro vazio"),
            (("recusas", "vazio", "microfone"), {"faixas": ["audio:live"]}, "quadro vazio"),
            (("recusas", "sem_allow", "microfone"), {"faixas": ["audio:live"]}, "sem o microfone no allow"),
            (("recusas", "sem_allow"), {"erro": "sem o quadro"}, "sem o microfone no allow"),
            (("principal", "passes_vistos"), 0, "nenhum passe"),
            (("principal", "copiar", "link"), False, "Copiar link"),
            (("principal", "copiar"), {}, "Copiar link"),
            (("principal", "atributos", "allow"), False, "allow"),
            (("principal", "atributos", "endereco"), False, "endereco do quadro"),
            (("principal", "janela", "grande"), False, "tamanho grande"),
            (("principal", "mensagem_do_quadro", "app_aberto"), False, "mensagem do quadro"),
            (("principal", "mensagem_do_quadro", "agiu"), True, "mensagem do quadro"),
            (("principal", "mensagem_do_quadro"), {}, "mensagem do quadro"),
            (("principal", "janela_do_quadro", "topo", "ficou"), False, "janela de cima"),
            (("principal", "janela_do_quadro", "tela_cheia", "entrou"), True, "tela cheia"),
            (("principal", "janela_do_quadro", "tela_cheia", "janela_igual"), False, "tela cheia"),
            (("principal", "depois_do_entrar", "clicou"), False, "Entrar da pagina"),
            (("principal", "depois_do_entrar", "telas"), [], "Entrar da pagina"),
            (("principal", "depois_do_entrar", "telas"), ["entrada"], "Entrar da pagina"),
            (("principal", "depois_do_entrar", "canal"), [], "canal do colega"),
            (("principal", "depois_do_entrar", "canal"), ["/api/v1/pagina/canal pedir"], "canal do colega"),
            (("principal", "mensagem_do_quadro", "tem_ponte"), False, "mensagem do quadro"),
            (("principal", "mensagem_do_quadro", "agiu"), None, "mensagem do quadro"),
            (("desfeito", "area_de_transferencia"), False, "area de transferencia"),
            (("principal", "fechou"), False, "nao fechou"),
            (("recusas", "fechou"), None, "nao fechou"),
            (("recusas", "saiu"), None, "deixa a reuniao"),
            (("vazou",), ["k7q49xwpht"], "vazou"),
            (("desfeito", "hosts"), False, "hosts"),
            (("desfeito", "certificado"), False, "certificado"),
        ]
        for path, value, word in cases:
            problems = reuniao_fumaca.problems_of(changed(path, value))
            self.assertEqual(len(problems), 1, (path, problems))
            self.assertIn(word, problems[0], path)
        for path, value, word in [(("recusas", "saiu", "camera"), {"faixas": ["video:live"]}, "fora da reuniao"),
                                  (("recusas", "saiu", "tela"), {"faixa": "live", "superficie": "monitor"},
                                   "fora da reuniao")]:
            record = left_meeting()
            record["recusas"]["saiu"][path[-1]] = value
            problems = reuniao_fumaca.problems_of(record)
            self.assertEqual(len(problems), 1, (path, problems))
            self.assertIn(word, problems[0], path)
        for launch, part, lines in (("principal", "principal", MAIN_LINES), ("das recusas", "recusas", REFUSAL_LINES)):
            for line in lines:
                record = complete()
                record[part]["diagnostico"] = [l for l in record[part]["diagnostico"] if l != line]
                needed = BLANK_MICROPHONE_START if line.startswith(BLANK_MICROPHONE_START) else line
                self.assertEqual(reuniao_fumaca.problems_of(record), [missing(launch, needed)])

    def test_a_blank_frame_that_was_not_reached_fails_for_all_three(self):
        record = complete()
        record["recusas"]["vazio"] = {"erro": "sem o quadro"}
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 3, problems)
        for problem in problems:
            self.assertIn("quadro vazio", problem)

    def test_a_line_found_only_in_another_launch_does_not_answer(self):
        record = complete()
        record["principal"]["diagnostico"].remove(MAIN_LINES[1])
        record["recusas"]["diagnostico"].append(MAIN_LINES[1])
        record["recusas"]["diagnostico"].remove(REFUSAL_LINES[1])
        record["principal"]["diagnostico"].append(REFUSAL_LINES[1])
        self.assertEqual(reuniao_fumaca.problems_of(record),
                         [missing("principal", MAIN_LINES[1]), missing("das recusas", REFUSAL_LINES[1])])

    def test_the_line_of_the_app_page_is_needed_in_both_launches(self):
        for part, launch in (("principal", "principal"), ("recusas", "das recusas")):
            record = complete()
            record[part]["diagnostico"].remove("permissao negada: 2 https://app.starsonic.local")
            self.assertEqual(reuniao_fumaca.problems_of(record),
                             [missing(launch, "permissao negada: 2 https://app.starsonic.local")])

    def test_each_line_is_looked_for_whole(self):
        for other in ("permissao permitida (quadro): 2 (sem documento)",
                      "permissao permitida (quadro): 2 https://app.starsonic.local",
                      "navegacao do quadro permitida: https://chat.starcloud-starsonic.com.br.outro.com"):
            needed = next(line for line in MAIN_LINES if line.split(":")[0] == other.split(":")[0])
            record = complete()
            record["principal"]["diagnostico"] = [other if l == needed else l
                                                  for l in record["principal"]["diagnostico"]]
            self.assertEqual(reuniao_fumaca.problems_of(record), [missing("principal", needed)], other)

    def test_the_line_of_the_frame_does_not_count_as_the_line_of_the_window(self):
        record = complete()
        record["recusas"]["diagnostico"] = [l for l in REFUSAL_LINES + LEFT_LINES if l != "captura de tela cancelada"]
        self.assertEqual(reuniao_fumaca.problems_of(record),
                         [missing("das recusas", "captura de tela cancelada")])

    def test_the_line_of_a_screen_attempt_counts(self):
        record = complete()
        record["principal"]["diagnostico"] = [l for l in MAIN_LINES if l != "captura de tela permitida (quadro)"]
        record["tela"]["tentativas"][0]["diagnostico"] = ["captura de tela permitida (quadro)"]
        self.assertEqual(reuniao_fumaca.problems_of(record), [])

    def test_a_frame_held_in_the_meeting_needs_no_refusal_lines(self):
        record = complete()
        self.assertEqual(record["recusas"]["saiu"], {"navegou": False, "camera": None, "tela": None})
        # So as linhas do quadro vazio (o microfone dele); as do quadro que deixa a reuniao nao estao la.
        self.assertEqual([l for l in record["recusas"]["diagnostico"] if "(quadro)" in l],
                         ["permissao negada (quadro): 1 (sem documento)"])
        self.assertEqual(reuniao_fumaca.problems_of(record), [])

    def test_a_frame_that_left_the_meeting_needs_both_refusals(self):
        self.assertEqual(reuniao_fumaca.problems_of(left_meeting()), [])
        for line, needed in zip(LEFT_LINES, LEFT_NEEDED):
            record = left_meeting()
            record["recusas"]["diagnostico"] = [l for l in record["recusas"]["diagnostico"] if l != line]
            self.assertEqual(reuniao_fumaca.problems_of(record), [missing("das recusas", needed)])

    def test_the_refusal_lines_of_the_frame_are_only_read_in_the_refusals_launch(self):
        record = left_meeting()
        record["principal"]["diagnostico"] += list(LEFT_LINES)
        record["recusas"]["diagnostico"] = list(REFUSAL_LINES)
        self.assertEqual(reuniao_fumaca.problems_of(record),
                         [missing("das recusas", LEFT_NEEDED[0]), missing("das recusas", LEFT_NEEDED[1])])

    def test_the_local_network_run_never_fails_the_proof(self):
        record = complete()
        record["lna"] = {"argumentos": "", "quadro": False, "mensagens": [], "console": ["x"], "diagnostico": ["y"]}
        self.assertEqual(reuniao_fumaca.problems_of(record), [])

    def test_the_view_opening_needs_the_link_line_and_the_frame_lines(self):
        # A reunião abre pelo link do app, na vista: o núcleo diz que o link chegou, e o quadro dela passa pela regra
        # (a navegação, a câmera, o microfone e a tela do quadro).
        needed = ["reunioes: link do app", "navegacao do quadro permitida: " + CHAT,
                  "permissao permitida (quadro): 2 " + CHAT, "permissao permitida (quadro): 1 " + CHAT,
                  "captura de tela permitida (quadro)"]
        self.assertEqual([line for line in needed if line in MAIN_LINES], needed)
        for line in needed:
            record = complete()
            record["principal"]["diagnostico"] = [l for l in MAIN_LINES if l != line]
            self.assertEqual(reuniao_fumaca.problems_of(record), [missing("principal", line)], line)
        # A página que não veio ao quadro da vista: o problema diz até que etapa o app chegou.
        record = complete()
        record["principal"]["quadro"] = False
        record["principal"]["etapas"] = ["conta", "chat", "aba: falhou (TimeoutError)"]
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 1, problems)
        self.assertIn("aba: falhou (TimeoutError)", problems[0])
        # Uma sonda que quebrou aparece com o nome dela, e o que ela devia mostrar também falta.
        record = complete()
        record["principal"]["erros"] = {"copiar": "TimeoutError: esperou 20 s"}
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 1, problems)
        self.assertIn("copiar", problems[0])

    def test_the_diagnostic_log_that_cannot_be_read_is_not_read_as_no_action(self):
        self.assertIsNone(reuniao_fumaca.bridge_acted_in(None))
        self.assertIs(reuniao_fumaca.bridge_acted_in(""), False)
        self.assertIs(reuniao_fumaca.bridge_acted_in("2026 pedido para sair (interface)\n"), True)

    def test_the_channel_of_the_colleague_is_read_from_what_the_page_sends(self):
        sent = [{"caminho": "/api/v1/pagina/canal", "tipo": "entrar"},
                {"caminho": "/api/v1/pagina/canal", "tipo": "entrar"}, {"caminho": "/outro", "tipo": None}]
        self.assertEqual(reuniao_fumaca.channel_of(sent), ["/api/v1/pagina/canal entrar", "/outro -"])
        self.assertEqual(reuniao_fumaca.channel_of(None), [])
        self.assertEqual(reuniao_fumaca.channel_of([3, {"caminho": 4}]), [])

    def test_a_frame_message_acted_on_by_the_bridge_fails(self):
        for answer in ({"tem_ponte": True, "app_aberto": False, "agiu": True},
                       {"tem_ponte": True, "app_aberto": True, "agiu": True},
                       {"tem_ponte": True, "app_aberto": False, "agiu": False},
                       # sem o chrome.webview o quadro nao mandou nada; e um log que nao se leu (agiu None) nao vale
                       {"tem_ponte": False, "app_aberto": True, "agiu": False},
                       {"tem_ponte": True, "app_aberto": True, "agiu": None}):
            record = complete()
            record["principal"]["mensagem_do_quadro"] = answer
            problems = reuniao_fumaca.problems_of(record)
            self.assertEqual(len(problems), 1, (answer, problems))
            self.assertIn("mensagem do quadro", problems[0])
        # A mensagem que chegou ao tratador da janela e foi ignorada: a linha, o app aberto e a ponte parada.
        record = complete()
        record["principal"]["diagnostico"].append("mensagem ignorada (quadro)")
        self.assertEqual(reuniao_fumaca.problems_of(record), [])
        # O quit que o núcleo recebeu da interface é a ponte agindo: o log mostra.
        self.assertTrue(reuniao_fumaca.bridge_acted("a\n2026-11-26 10:00:00.001 pedido para sair (interface)\n"))
        self.assertFalse(reuniao_fumaca.bridge_acted("2026-11-26 10:00:00.001 pedido para sair (--sair)\n"))
        self.assertFalse(reuniao_fumaca.bridge_acted(""))

    def test_the_window_rule_line_for_the_microphone_is_judged(self):
        # O microfone dado ao quadro que não é de reunião, com a linha da regra da janela: a causa é a regra da janela.
        line = "permissao deixada (janela): 1 https://app.starsonic.local"
        record = complete()
        record["recusas"]["vazio"]["microfone"] = {"faixas": ["audio:live"]}
        record["recusas"]["diagnostico"].append(line)
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 1, problems)
        self.assertIn("quadro vazio", problems[0])
        self.assertIn("regra da janela deixou", problems[0])
        self.assertIn(line, problems[0])
        # Sem a linha da janela, é um microfone dado sem ninguém ter sido consultado (a permissão guardada).
        # A linha do quadro da reuniao fica e a do quadro vazio sai: o modo e misto, e as duas faltas aparecem.
        record = complete()
        record["recusas"]["vazio"]["microfone"] = {"faixas": ["audio:live"]}
        record["recusas"]["diagnostico"] = [l for l in REFUSAL_LINES if not l.startswith(BLANK_MICROPHONE_START)]
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 2, problems)
        self.assertTrue(any("sem linha da regra da janela" in problem for problem in problems), problems)
        self.assertTrue(any(missing("das recusas", BLANK_MICROPHONE_START) == problem for problem in problems))
        # O microfone negado, com a linha do quadro, passa; uma linha da janela do app (a página dele) não atrapalha.
        record = complete()
        record["recusas"]["diagnostico"].append(line)
        self.assertEqual(reuniao_fumaca.problems_of(record), [])
        # O microfone do quadro da reunião tem de passar pela regra do quadro: sem a linha dele, o portão reprova.
        record = complete()
        record["principal"]["diagnostico"] = [l for l in MAIN_LINES if l != "permissao permitida (quadro): 1 " + CHAT]
        record["principal"]["diagnostico"].append(line)
        self.assertEqual(reuniao_fumaca.problems_of(record),
                         [missing("principal", "permissao permitida (quadro): 1 " + CHAT)])

    def test_a_webview2_that_answers_the_microphone_from_the_profile_is_recorded_not_failed(self):
        # Nenhuma das duas linhas do microfone, e o quadro vazio do app (a origem do proprio app) com o microfone.
        record = complete()
        record["principal"]["diagnostico"] = [l for l in MAIN_LINES if l != reuniao_fumaca.MEETING_MICROPHONE_LINE]
        record["recusas"]["diagnostico"] = [l for l in REFUSAL_LINES if not l.startswith(BLANK_MICROPHONE_START)]
        record["recusas"]["vazio"]["microfone"] = {"faixas": ["audio:live"]}
        self.assertEqual(reuniao_fumaca.problems_of(record), [])
        self.assertEqual(reuniao_fumaca.microphone_facts(record),
                         {"modo": "perfil", "quadro_da_reuniao_sem_linha": True, "quadro_vazio_com_microfone": True})
        # O quadro da reuniao sem o microfone no allow continua recusado, nos dois modos.
        record["recusas"]["sem_allow"]["microfone"] = {"faixas": ["audio:live"]}
        self.assertEqual(len(reuniao_fumaca.problems_of(record)), 1)
        # Com as duas linhas, o modo e o da regra; com uma so, e misto e falha.
        self.assertEqual(reuniao_fumaca.microphone_facts(complete())["modo"], "regra")
        mixed = complete()
        mixed["principal"]["diagnostico"] = [l for l in MAIN_LINES if l != reuniao_fumaca.MEETING_MICROPHONE_LINE]
        self.assertEqual(reuniao_fumaca.microphone_facts(mixed)["modo"], "misto")
        self.assertEqual(reuniao_fumaca.problems_of(mixed),
                         [missing("principal", reuniao_fumaca.MEETING_MICROPHONE_LINE)])

    def test_the_pass_is_read_from_the_response_of_the_pass_request(self):
        self.assertEqual(reuniao_fumaca.pass_of_response('{"passe": "abc123"}'), "abc123")
        for wrong in (None, "", "nao e json", "[]", '{"passe": 3}', '{"passe": ""}', '{}'):
            self.assertIsNone(reuniao_fumaca.pass_of_response(wrong), wrong)

    def test_the_copied_link_must_be_the_meeting_link(self):
        good = reuniao_local.CHAT_ORIGIN + "/r/" + CODE
        self.assertTrue(reuniao_fumaca.copied_link_is_meeting_link(good, CODE))
        other = "https://chat.exemplo.com.br/r/" + CODE + "\r\n"
        self.assertTrue(reuniao_fumaca.copied_link_is_meeting_link(other, CODE))
        # O chat de teste monta o link com http e o endereco em que escuta.
        self.assertTrue(reuniao_fumaca.copied_link_is_meeting_link("http://127.0.0.1:60937/r/" + CODE, CODE))
        for wrong in (None, "", "starsonic://reuniao/" + CODE, good + "#p=abc", good + "?x=1", good + "/",
                      reuniao_local.CHAT_ORIGIN + "/r/outracodigo", "ftp://chat.exemplo.com.br/r/" + CODE,
                      "veja " + good, good + " " + good):
            self.assertFalse(reuniao_fumaca.copied_link_is_meeting_link(wrong, CODE), wrong)

    def test_no_line_has_the_code_or_the_pass(self):
        link = reuniao_local.CHAT_ORIGIN + "/r/" + CODE
        app_link = "starsonic://reuniao/" + CODE
        log = "\r\n".join(["2026-11-26 10:00:00.001 reunioes: link do app",
                            "2026-11-26 10:00:01.002 reunioes: link aberto: https://exemplo.com.br",
                            "2026-11-26 10:00:02.003 mensagem ignorada (quadro)"])
        self.assertEqual(reuniao_fumaca.leaks(log, [CODE, "abc123", link, app_link]), [])
        for line in ("navegacao bloqueada: " + link, "reunioes: link do app " + app_link,
                     "quadro fora da regra: " + CODE):
            self.assertNotEqual(reuniao_fumaca.leaks("2026-11-26 10:00:00.001 " + line, [CODE, link, app_link]), [])
        # O que a fumaça escreve no registro do job não leva o código, nem o link com ele.
        said = reuniao_fumaca.scrub("abriu " + app_link + " e " + link, {"codigo": CODE})
        self.assertNotIn(CODE, said)
        # Um vazamento achado reprova, com o rótulo.
        record = complete()
        record["vazou"] = ["codigo", "link"]
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(len(problems), 1, problems)
        self.assertIn("link", problems[0])

    def test_a_partial_record_fails_without_raising(self):
        for record in ({}, {"endereco": "privado"}):
            problems = reuniao_fumaca.problems_of(record)
            self.assertIsInstance(problems, list)
            self.assertNotEqual(problems, [], record)


# O ensaio sem o app: no lugar da vista, a janela de cima põe o quadro da reunião como ela (o src e o allow juntos, o
# title "Reunião") e responde ao "pronta" com o passe.
OPEN_SCRIPT = """([origin, code, allow]) => {
  const state = window.__reuniao;
  const frame = document.createElement('iframe');
  frame.id = 'reuniao-do-ensaio';
  frame.title = 'Reunião';
  frame.allow = allow;
  frame.style.cssText = 'position:fixed;inset:0;width:100%;height:100%;border:0;z-index:2147483647;background:#fff';
  frame.src = origin + '/r/' + code;
  state.mandar = (tipo, campos) => frame.contentWindow.postMessage({ ...campos, starsonic: 1, tipo }, origin);
  document.body.append(frame);
}"""


def open_meeting(page, origin, code, meeting_pass, pump, timeout=30):
    """Põe o quadro, espera o "pronta", manda o passe e espera o primeiro estado da entrada. Devolve o
    read_messages(page) mais o "quadro": o Frame do Playwright da reunião, ou None."""
    page.evaluate(reuniao_fumaca.STATE_SCRIPT, origin)
    page.evaluate(OPEN_SCRIPT, [origin, code, reuniao_fumaca.ALLOW])
    deadline = time.monotonic() + timeout
    if reuniao_fumaca._wait(lambda: reuniao_fumaca._has(page, "pronta"), deadline, pump):
        page.evaluate("(passe) => window.__reuniao.mandar('passe', { passe, aparelhos: {} })", meeting_pass)
        reuniao_fumaca._wait(lambda: reuniao_fumaca._has(page, "estado:entrada"), deadline, pump)
    said = reuniao_fumaca.read_messages(page)
    said["quadro"] = reuniao_fumaca._frame_of(page, origin + "/r/")
    return said


def close_meeting(page):
    page.evaluate("() => { const e = document.getElementById('reuniao-do-ensaio'); if (e) e.remove(); }")


class BoundedTest(unittest.TestCase):
    def test_a_probe_that_hangs_is_recorded_and_the_smoke_goes_on(self):
        import threading
        released = threading.Event()
        killed = []

        def hung():
            released.wait(10)   # a chamada presa: só cai quando o vigia mata o app
            raise RuntimeError("o app caiu")

        answer = reuniao_fumaca.bounded(0.2, lambda: (killed.append(1), released.set()), hung, "a tela")
        self.assertEqual(killed, [1])
        self.assertEqual(answer["erro"], "sem resposta em 0 s")
        self.assertEqual(answer["preso"], "a tela: RuntimeError")

    def test_a_probe_blocked_until_its_connection_closes_returns_in_time_after_the_capture(self):
        import threading
        import time
        closed, steps = threading.Event(), []

        def blocked():
            # Como a chamada do CDP: so cai quando a ligacao fecha (o navegador morto), nao quando o app morre.
            if not closed.wait(10):
                raise AssertionError("a ligacao nunca fechou")
            raise ConnectionError("a ligacao fechou")

        def stop():
            steps.append("captura")
            steps.append("navegador")
            closed.set()

        started = time.monotonic()
        answer = reuniao_fumaca.bounded(0.2, stop, blocked, "a tela")
        self.assertLess(time.monotonic() - started, 5)
        self.assertEqual(steps, ["captura", "navegador"])
        self.assertEqual(answer, {"erro": "sem resposta em 0 s", "preso": "a tela: ConnectionError"})

    def test_a_second_stage_closes_what_the_first_did_not(self):
        import threading
        closed, steps = threading.Event(), []

        def blocked():
            if not closed.wait(10):
                raise AssertionError("a ligacao nunca fechou")
            raise ConnectionError("fechou")

        answer = reuniao_fumaca.bounded(0.1, lambda: steps.append("primeiro"), blocked, "a tela",
                                        then=(0.2, lambda: (steps.append("segundo"), closed.set())))
        self.assertEqual(steps, ["primeiro", "segundo"])
        self.assertEqual(answer["preso"], "a tela: ConnectionError")

    def test_the_second_stage_does_not_run_when_the_probe_came_back(self):
        import threading
        released, steps = threading.Event(), []

        def blocked():
            released.wait(5)
            raise ConnectionError("fechou")

        reuniao_fumaca.bounded(0.1, lambda: (steps.append("primeiro"), released.set()), blocked, "a tela",
                               then=(0.5, lambda: steps.append("segundo")))
        import time
        time.sleep(0.8)
        self.assertEqual(steps, ["primeiro"])

    def test_the_stop_ends_the_browser_of_the_webview_before_the_app_and_all_that_is_left(self):
        calls = []
        rows = [(30, 20, "msedgewebview2.exe --x"), (31, 30, "msedgewebview2.exe --type=gpu")]
        stop = reuniao_fumaca.make_hang_stop(
            app_pid=20, capture=lambda: calls.append("captura"), rows=lambda: rows,
            browser_of=lambda r, pid: 30 if pid == 20 else None,
            taskkill=lambda pid: calls.append("taskkill %d" % pid), kill_app=lambda: calls.append("app"))
        stop.first()
        self.assertEqual(calls, ["captura", "taskkill 30", "app"])
        calls.clear()
        stop.second()
        self.assertEqual(calls, ["taskkill 30", "taskkill 31", "app"])

    def test_a_stop_that_fails_in_one_step_still_does_the_others(self):
        calls = []

        def broken():
            raise OSError("sem o powershell")

        stop = reuniao_fumaca.make_hang_stop(
            app_pid=20, capture=broken, rows=broken, browser_of=lambda r, pid: None,
            taskkill=lambda pid: calls.append(pid), kill_app=lambda: calls.append("app"))
        stop.first()
        self.assertEqual(calls, ["app"])

    def test_a_probe_that_answers_in_time_is_not_touched(self):
        killed = []
        self.assertEqual(reuniao_fumaca.bounded(5, lambda: killed.append(1), lambda: {"faixa": "live"}),
                         {"faixa": "live"})
        with self.assertRaises(ValueError):
            reuniao_fumaca.bounded(5, lambda: killed.append(1), lambda: (_ for _ in ()).throw(ValueError("x")))
        self.assertEqual(killed, [])

    def test_a_hung_screen_probe_counts_as_no_screen_capture(self):
        record = complete()
        record["tela"] = {"tentativas": [{"captura": "pedaco", "resultado": {"erro": "sem resposta em 45 s",
                                                                              "preso": "a tela: Error"},
                                          "diagnostico": []}], "ok": None}
        problems = reuniao_fumaca.problems_of(record)
        self.assertEqual(problems, ["nenhuma tentativa capturou a tela"])


HUNG = {"erro": "sem resposta em 45 s", "preso": "a tela: TimeoutError"}
CAPTURED = {"faixa": "live", "superficie": "monitor"}


def with_attempts(attempts):
    record = complete()
    record["tela"] = {"tentativas": attempts, "ok": "pedaco" if any(
        reuniao_fumaca._captured(a.get("resultado")) for a in attempts) else None}
    return record


class ScreenRetryTest(unittest.TestCase):
    def test_the_screen_probe_is_the_last_step_of_the_main_launch(self):
        item = reuniao_fumaca._Item(None, None, None, None, None, {}, [], {})
        order = list(item.main_steps(None, None, None, None, {}, {}))
        self.assertEqual(order[-1], "tela")
        self.assertEqual(order.count("tela"), 1)
        for name in ("janela_do_quadro", "depois_do_entrar", "alto_falante", "midia", "mensagem_do_quadro"):
            self.assertLess(order.index(name), order.index("tela"), name)

    def run_round(self, first, second=None):
        attempts = [{"captura": "pedaco", "resultado": first}]
        calls = []

        def retry(attempt):
            calls.append(attempt)
            return second

        return reuniao_fumaca.repeat_screen_once(attempts, retry), calls

    def test_a_first_hang_with_a_retry_that_captures_passes(self):
        attempts, calls = self.run_round(HUNG, CAPTURED)
        self.assertEqual(len(calls), 1)
        self.assertEqual([a["resultado"] for a in attempts], [HUNG, CAPTURED])
        self.assertIs(attempts[1]["repeticao"], True)
        self.assertEqual(reuniao_fumaca.problems_of(with_attempts(attempts)), [])

    def test_two_hangs_fail_the_gate_with_a_single_retry(self):
        attempts, calls = self.run_round(HUNG, HUNG)
        self.assertEqual(len(calls), 1)
        self.assertEqual(len(attempts), 2)
        self.assertEqual(reuniao_fumaca.problems_of(with_attempts(attempts)), ["nenhuma tentativa capturou a tela"])
        # Chamada de novo com as duas tentativas, a rodada nao repete mais.
        reuniao_fumaca.repeat_screen_once(attempts, lambda attempt: calls.append(attempt) or HUNG)
        self.assertEqual(len(calls), 1)

    def test_a_first_attempt_that_captures_needs_no_retry(self):
        attempts, calls = self.run_round(CAPTURED)
        self.assertEqual(calls, [])
        self.assertEqual(len(attempts), 1)
        self.assertEqual(reuniao_fumaca.problems_of(with_attempts(attempts)), [])

    def closed_false(self, attempts):
        record = with_attempts(attempts)
        record["principal"]["fechou"] = False
        return reuniao_fumaca.problems_of(record)

    def test_the_main_launch_killed_by_the_watchdog_may_not_close_when_the_retry_captured(self):
        attempts = [{"captura": "pedaco", "resultado": HUNG},
                    {"captura": "pedaco", "repeticao": True, "resultado": CAPTURED}]
        self.assertEqual(self.closed_false(attempts), [])

    def test_a_main_launch_that_did_not_close_without_a_watchdog_still_fails(self):
        attempts = [{"captura": "pedaco", "resultado": CAPTURED}]
        self.assertEqual(self.closed_false(attempts), ["a abertura principal nao fechou com o --sair (False)"])
        # Uma tela que nao prendeu e foi repetida por engano tambem nao desculpa o fechou False.
        attempts = [{"captura": "pedaco", "resultado": {"erro": "sem resposta"}},
                    {"captura": "pedaco", "repeticao": True, "resultado": CAPTURED}]
        self.assertIn("a abertura principal nao fechou com o --sair (False)", self.closed_false(attempts))

    def test_two_hangs_with_the_main_launch_not_closed_fail_with_both_problems(self):
        attempts = [{"captura": "pedaco", "resultado": HUNG},
                    {"captura": "pedaco", "repeticao": True, "resultado": HUNG}]
        self.assertEqual(self.closed_false(attempts), ["nenhuma tentativa capturou a tela",
                                                       "a abertura principal nao fechou com o --sair (False)"])

    def test_the_retry_launch_must_close_when_it_is_in_the_record(self):
        attempts = [{"captura": "pedaco", "resultado": HUNG},
                    {"captura": "pedaco", "repeticao": True, "resultado": CAPTURED}]
        record = with_attempts(attempts)
        record["principal"]["fechou"] = False
        record["tela"]["repeticao"] = {"fechou": False}
        self.assertEqual(reuniao_fumaca.problems_of(record),
                         ["a abertura da repeticao da tela nao fechou com o --sair (False)"])

    def test_an_answer_that_is_not_a_hang_is_not_retried(self):
        attempts, calls = self.run_round({"erro": "sem resposta"})
        self.assertEqual(calls, [])
        self.assertEqual(reuniao_fumaca.problems_of(with_attempts(attempts)), ["nenhuma tentativa capturou a tela"])


class _Handle:
    def content_frame(self):
        return None


class _Locator:
    def element_handle(self):
        return _Handle()


class _FrameOfTheRefusals:
    """Um documento de quadro que recusa tudo e diz outro endereço (o do quadro que saiu da reunião)."""

    def __init__(self):
        self.media_args = []

    def evaluate(self, script, arg=None):
        if script == reuniao_fumaca.HREF_SCRIPT:
            return "https://outro.exemplo/"
        if script == reuniao_fumaca.MEDIA_SCRIPT:
            self.media_args.append(arg)
        return {"erro": "NotAllowedError: Permission denied"}


class _HandleOf:
    def __init__(self, frame):
        self.frame = frame

    def content_frame(self):
        return self.frame


class _LocatorOf:
    def __init__(self, frame):
        self.frame = frame

    def element_handle(self):
        return _HandleOf(self.frame)


class _PageWithFrame:
    def __init__(self, frame):
        self.frame = frame

    def evaluate(self, *_):
        return None

    def locator(self, _):
        return _LocatorOf(self.frame)


class EveryCallIsBoundedTest(unittest.TestCase):
    def test_the_screen_probe_of_the_blank_frame_is_the_one_given(self):
        frame, seen = _FrameOfTheRefusals(), []
        answer = reuniao_fumaca.probe_blank_frame(_PageWithFrame(frame), lambda ms: None,
                                                  lambda target, pump: seen.append(target) or {"erro": "dada"})
        self.assertEqual(seen, [frame])
        self.assertEqual(answer["tela"], {"erro": "dada"})

    def test_the_screen_probe_of_the_frame_that_left_is_the_one_given(self):
        frame, seen = _FrameOfTheRefusals(), []
        answer = reuniao_fumaca.probe_left_meeting(_PageWithFrame(frame), reuniao_local.CHAT_ORIGIN, "k7q49xwpht",
                                                   lambda ms: None,
                                                   lambda target, pump: seen.append(target) or {"erro": "dada"})
        self.assertEqual(seen, [frame])
        self.assertEqual(answer["tela"], {"erro": "dada"})

    def test_the_media_request_carries_its_own_time_limit(self):
        frame = _FrameOfTheRefusals()
        reuniao_fumaca.probe_media(frame, audio=True, video=False)
        self.assertEqual(frame.media_args, [[True, False, reuniao_fumaca.MEDIA_SECONDS * 1000]])
        self.assertLess(reuniao_fumaca.MEDIA_SECONDS, reuniao_fumaca.HANG_SECONDS)
        self.assertIn("Promise.race", reuniao_fumaca.MEDIA_SCRIPT)


class _PageWithoutFrame:
    """Uma página sem o documento do quadro da reunião (content_frame() dá None)."""

    def evaluate(self, *_):
        return None

    def locator(self, _):
        return _Locator()


class LeftMeetingProbeTest(unittest.TestCase):
    def test_a_frame_that_cannot_be_reached_is_reported_as_not_seen(self):
        answer = reuniao_fumaca.probe_left_meeting(_PageWithoutFrame(), reuniao_local.CHAT_ORIGIN, "k7q49xwpht",
                                                   lambda ms: None)
        self.assertEqual(answer, {"erro": "sem o quadro"})

    def test_a_blank_frame_that_cannot_be_reached_is_reported_as_not_seen(self):
        self.assertEqual(reuniao_fumaca.probe_blank_frame(_PageWithoutFrame(), lambda ms: None),
                         {"erro": "sem o quadro"})


def _csp_meta():
    """A meta da regra de segurança da página do app, lida do windows/ui/index.html (não uma cópia)."""
    html = (ROOT / "windows" / "ui" / "index.html").read_text(encoding="utf-8")
    found = re.search(r'<meta http-equiv="Content-Security-Policy"[^>]*>', html)
    if not found:
        raise AssertionError("o windows/ui/index.html nao tem a meta da regra de seguranca")
    return found.group(0)


@unittest.skipUnless(os.environ.get("STARSONIC_CHAT_BIN"), "falta o STARSONIC_CHAT_BIN")
class RehearsalTest(unittest.TestCase):
    """O item 13 sem o app: o chat de teste atrás da frente TLS, e a janela de cima, na origem do app, servida pela
    rota do teste, com a regra de segurança do windows/ui/index.html."""

    def setUp(self):
        from playwright.sync_api import sync_playwright

        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.chat = reuniao_local.LocalChat(os.environ["STARSONIC_CHAT_BIN"], tmp.name,
                                            [reuniao_local.APP_ORIGIN, reuniao_local.CHAT_ORIGIN])
        self.chat.start()
        self.addCleanup(self.chat.stop)
        _, cert_pem, key_pem = reuniao_local.make_certificates(reuniao_local.CHAT_NAME)
        self.front = reuniao_local.TlsFront("127.0.0.1", 0, self.chat.port, cert_pem, key_pem)
        self.front.start()
        self.addCleanup(self.front.stop)

        link = self.chat.company_with_meetings(reuniao_fumaca.COMPANY)
        self.key = self.chat.link_computer(link, reuniao_fumaca.COMPUTER)
        self.chat.enter_person(self.key, reuniao_fumaca.RAMAL, reuniao_fumaca.PERSON)
        self.code = self.chat.schedule_meeting(self.key, reuniao_fumaca.SUBJECT)
        self.meeting_pass = self.chat.meeting_pass(self.key, self.code)
        self.meeting_passes = [self.meeting_pass]

        pw = sync_playwright().start()
        self.addCleanup(pw.stop)
        # Sem as variáveis de proxy (elas sequestram o https por nome), e só o nome do chat existe: ele vai à frente.
        clean = {k: v for k, v in os.environ.items() if "proxy" not in k.lower()}
        browser = pw.chromium.launch(env=clean, args=[
            "--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream",
            "--disable-features=LocalNetworkAccessChecks",
            "--host-resolver-rules=MAP %s 127.0.0.1:%d, MAP * ~NOTFOUND" % (reuniao_local.CHAT_NAME, self.front.port)])
        self.addCleanup(browser.close)
        context = browser.new_context(ignore_https_errors=True)
        self.page = context.new_page()
        self.console = []
        self.page.on("console", lambda message: self.console.append((message.type, message.text)))
        self.page.on("pageerror", lambda error: self.console.append(("error", str(error))))
        top = ('<!doctype html><html lang="pt-BR"><head><meta charset="utf-8">%s<title>Starsonic Phone</title></head>'
               '<body></body></html>' % _csp_meta())
        self.page.route(reuniao_local.APP_ORIGIN + "/**",
                        lambda route: route.fulfill(content_type="text/html; charset=utf-8", body=top))
        self.page.goto(reuniao_local.APP_ORIGIN + "/index.html")
        self.pump = self.page.wait_for_timeout

    def test_the_page_opens_in_a_frame_of_a_window_with_the_origin_of_the_app(self):
        opened = open_meeting(self.page, reuniao_local.CHAT_ORIGIN, self.code, self.meeting_pass, self.pump)
        self.assertGreater(self.front.connections, 0)
        frame = opened["quadro"]
        self.assertIsNotNone(frame)
        entry = reuniao_fumaca.probe_entry(frame, self.pump)
        self.assertEqual((entry["nome"], entry["imagem"], entry["semAcesso"], entry["entrar"]),
                         ("Ana Souza", "ligada", False, True))
        self.assertGreater(entry["largura"], 0)
        said = reuniao_fumaca.read_messages(self.page)
        self.assertEqual(said["mensagens"], ["pronta", "estado:entrada"])
        self.assertIs(said["microfone"], True)
        self.assertEqual(said["csp"], [])
        self.assertEqual(reuniao_fumaca.probe_media(frame), {"faixas": ["audio:live", "video:live"]})
        self.assertIs(reuniao_fumaca.probe_speaker(frame).get("ok"), True)
        self.assertEqual(reuniao_fumaca.probe_screen(frame, self.pump).get("faixa"), "live")
        close_meeting(self.page)
        self.assertEqual([f.url for f in self.page.frames if f.url.startswith(reuniao_local.CHAT_ORIGIN)], [])
        # A reunião no quadro não deixa erro no console (lido antes dos quadros recusados: cada recusa deixa o dela).
        errors = [text for kind, text in self.console if kind == "error" and "speaker-selection" not in text]
        self.assertEqual(errors, [])
        # O quadro de fora, quem recusa aqui é a regra de segurança da página do app (os dois do chat são do Windows).
        refused = reuniao_fumaca.probe_refused_frames(self.page, reuniao_local.CHAT_ORIGIN, self.code, self.pump)
        self.assertIs(refused["de_fora"], False)
        # Aqui nenhum executável recusa: o quadro do chat com mais coisa no endereço carrega, e a sonda o vê.
        self.assertIs(refused["consulta"], True)
        # O quadro do app sem endereço: aqui o Chromium dá tudo, e a sonda vê a câmera dada.
        blank = reuniao_fumaca.probe_blank_frame(self.page, self.pump)
        self.assertEqual(blank["camera"], {"faixas": ["video:live"]})
        self.assertEqual(blank["microfone"], {"faixas": ["audio:live"]})
        # O quadro que deixa a reunião: aqui ele navega, e a câmera dada a ele aparece na sonda.
        second_pass = self.chat.meeting_pass(self.key, self.code)
        self.meeting_passes.append(second_pass)
        open_meeting(self.page, reuniao_local.CHAT_ORIGIN, self.code, second_pass, self.pump)
        left = reuniao_fumaca.probe_left_meeting(self.page, reuniao_local.CHAT_ORIGIN, self.code, self.pump)
        self.assertIs(left["navegou"], True)
        self.assertEqual(left["camera"], {"faixas": ["video:live"]})
        log = pathlib.Path(self.chat.log_file).read_text(encoding="utf-8", errors="replace")
        self.assertEqual(reuniao_fumaca.leaks(log, [self.code, "Ana Souza"] + self.meeting_passes), [])


if __name__ == "__main__":
    unittest.main()
