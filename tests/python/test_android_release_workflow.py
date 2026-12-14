"""O .github/workflows/android-release.yml só roda na publicação de verdade, e nenhum build o exercita: este teste
confere sem rede o que ele lê do repositório e como liga a versão aos canais. Os blocos run: dos passos rodam aqui
como no GitHub (bash -e), com o publicar-canal.sh trocado por um que só anota os argumentos."""
import json
import os
import pathlib
import re
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github" / "workflows" / "android-release.yml"
UPDATE_DECIDER = ROOT / "android/app/src/link/java/br/com/starsonic/phone/update/UpdateDecider.kt"
RELEASE_URL = "https://github.com/exemplo/app/releases/tag/android-v%s"

# Um gh falso para os passos que publicam: anota cada chamada (uma lista JSON por linha, em FAKE_GH_LOG) e diz que o
# release ainda não existe (o release view falha); o resto dá certo, e o api imprime o FAKE_GH_LATEST.
FAKE_GH = r'''#!/usr/bin/env python3
import json, os, sys
with open(os.environ["FAKE_GH_LOG"], "a", encoding="utf-8") as log:
    log.write(json.dumps(sys.argv[1:]) + "\n")
if sys.argv[1:2] == ["api"]:
    print(os.environ.get("FAKE_GH_LATEST", ""))
sys.exit(1 if sys.argv[1:3] == ["release", "view"] else 0)
'''

# Um caminho do repositório citado no workflow: começa numa pasta da raiz. O dist/ é a pasta dos artefatos do job, e
# o que tem uma variável ($VERSION, ${{ ... }}) depende da versão.
PATH_TOKEN = re.compile(r"(?<![\w./$-])(?:\./)?[\w.-]+(?:/[\w.-]+)+")


def workflow_text():
    return WORKFLOW.read_text(encoding="utf-8")


def repository_paths(text):
    paths = set()
    for match in PATH_TOKEN.finditer(text):
        token = match.group(0)
        end = match.end()
        if end < len(text) and text[end] in "$@{":
            continue   # o caminho continua numa variável ou é uma action (actions/checkout@v4)
        token = token[2:] if token.startswith("./") else token
        first = token.split("/", 1)[0]
        if first == "dist" or not (ROOT / first).exists():
            continue
        paths.add(token.rstrip("./"))   # o ponto final da frase de um comentário não é do caminho
    return paths


def run_block(text, step):
    """O bloco run: | do passo [step], sem a indentação."""
    lines = text.splitlines()
    starts = [i for i, line in enumerate(lines) if line.strip() == "- name: " + step]
    if len(starts) != 1:
        raise AssertionError("o passo %r aparece %d vezes no workflow" % (step, len(starts)))
    i = starts[0] + 1
    while lines[i].strip() != "run: |":
        if lines[i].lstrip().startswith("- "):
            raise AssertionError("o passo %r não tem um run: |" % step)
        i += 1
    key_indent = len(lines[i]) - len(lines[i].lstrip())
    block = []
    for line in lines[i + 1:]:
        if line.strip() and len(line) - len(line.lstrip()) <= key_indent:
            break
        block.append(line)
    while block and not block[-1].strip():
        block.pop()
    indent = min(len(line) - len(line.lstrip()) for line in block if line.strip())
    script = "\n".join(line[indent:] for line in block) + "\n"
    if "${{" in script:
        raise AssertionError("o passo %r usa ${{ }} dentro do run:, e o teste não o roda como o GitHub" % step)
    return script


def run_step(text, step, cwd, **environment):
    """Roda o passo como o GitHub (bash -e), com o GITHUB_OUTPUT num arquivo; devolve o resultado e as saídas."""
    with tempfile.TemporaryDirectory() as tmp:
        output = pathlib.Path(tmp) / "github_output"
        output.touch()
        script = pathlib.Path(tmp) / "passo.sh"
        script.write_text(run_block(text, step), encoding="utf-8")
        env = {key: value for key, value in os.environ.items() if key != "GITHUB_ACTIONS"}
        env.update(environment, GITHUB_OUTPUT=str(output), RUNNER_TEMP=tmp)
        result = subprocess.run(["bash", "-e", str(script)], cwd=str(cwd), env=env, capture_output=True, text=True)
        outputs = dict(line.split("=", 1) for line in output.read_text(encoding="utf-8").splitlines() if "=" in line)
    return result, outputs


class AndroidReleaseWorkflowTest(unittest.TestCase):
    def setUp(self):
        self.text = workflow_text()

    def test_every_repository_path_the_workflow_reads_exists(self):
        paths = repository_paths(self.text)
        # A leitura acha os caminhos de que o workflow depende (senão, este teste não conferiria nada).
        for expected in ("build/android/version_code.py", "build/android/publicar-canal.sh",
                         "build/android/check_aab.py", "build/android/baixar-bundletool.sh",
                         ".github/workflows/android.yml"):
            self.assertIn(expected, paths)
        self.assertTrue(any(path.endswith("/UpdateDecider.kt") for path in paths), sorted(paths))
        missing = sorted(path for path in paths if not (ROOT / path).exists())
        self.assertEqual(missing, [], "o android-release.yml lê caminhos que não existem")

    def test_the_repository_step_reads_the_releases_address_of_the_app(self):
        # O endereço fixo do app (UpdateDecider.kt da versão do link), lido aqui de outro jeito.
        found = re.search(r'private const val RELEASES = "(https://github\.com/([^/"]+/[^/"]+)/releases/download/)"',
                          UPDATE_DECIDER.read_text(encoding="utf-8"))
        self.assertIsNotNone(found, "o RELEASES do UpdateDecider.kt")
        releases, repository = found.groups()
        result, outputs = run_step(self.text, "Repositório do app", ROOT, GITHUB_REPOSITORY=repository)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(outputs.get("releases"), releases)

    def test_an_rc_goes_to_the_test_channel(self):
        result, outputs = run_step(self.text, "Versão e canal", ROOT, INPUT_VERSION="",
                                   GITHUB_REF_NAME="android-v0.3.0-rc.1")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(outputs, {"version": "0.3.0-rc.1", "channel": "teste"})
        self.assertEqual(self.channels("0.3.0-rc.1", outputs["channel"]), [["canal-teste-android"]])

    def test_a_stable_goes_to_the_stable_channel_and_then_to_the_test_channel(self):
        result, outputs = run_step(self.text, "Versão e canal", ROOT, INPUT_VERSION="0.3.0")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(outputs, {"version": "0.3.0", "channel": "estavel"})
        self.assertEqual(self.channels("0.3.0", outputs["channel"]), [["canal-android"], ["canal-teste-android"]])

    def test_the_channel_of_the_preparation_reaches_the_publication(self):
        self.assertRegex(self.text, r"\n      channel: \$\{\{ steps\.versao\.outputs\.channel \}\}\n")
        self.assertRegex(self.text, r"\n      CHANNEL: \$\{\{ needs\.preparar\.outputs\.channel \}\}\n")
        self.assertRegex(self.text, r"\n      VERSION: \$\{\{ needs\.preparar\.outputs\.version \}\}\n")

    def test_every_version_release_is_a_prerelease_and_never_the_latest(self):
        # Sem um release marcado como latest, o GitHub põe o latest no release normal mais novo, e o latest é do Windows
        # (o versao.json dele): a estável também sai pre-release. O android-v0.3.0 nasceu release normal (14/12/2026).
        for version, channel in (("0.3.0", "estavel"), ("0.3.0-rc.1", "teste")):
            calls = self.publish_step("Release android-v${{ needs.preparar.outputs.version }}", VERSION=version,
                                      CHANNEL=channel, GITHUB_SHA="abc123")
            creates = [call for call in calls if call[:2] == ["release", "create"]]
            self.assertEqual(len(creates), 1, calls)
            self.assertEqual(creates[0][2], "android-v" + version)
            self.assertIn("--prerelease", creates[0], version)
            self.assertIn("--latest=false", creates[0], version)

    def test_an_android_latest_fails_and_says_to_make_it_a_prerelease(self):
        # O que o passo manda fazer tem de funcionar também sem uma versão estável do Windows: em 14/12/2026 o latest
        # virou o canal-android, e não havia release do Windows para marcar como latest.
        result, _ = run_step(self.text, "O latest continua sendo do Windows", ROOT, GITHUB_REPOSITORY="exemplo/app",
                             **self.fake_gh(FAKE_GH_LATEST="canal-android"))
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("canal-android", result.stdout)
        self.assertIn("Set as a pre-release", result.stdout)

    # O ambiente com o gh falso no PATH (FAKE_GH), numa pasta que dura até o fim do teste.
    def fake_gh(self, **environment):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        fake = pathlib.Path(tmp.name) / "gh"
        fake.write_text(FAKE_GH, encoding="utf-8")
        fake.chmod(0o755)
        log = pathlib.Path(tmp.name) / "chamadas.jsonl"
        log.touch()
        self.gh_log = log
        return dict(environment, FAKE_GH_LOG=str(log), PATH=tmp.name + os.pathsep + os.environ["PATH"])

    # O passo [step] com o gh falso, rodado da raiz do repositório (as notas da versão são as de verdade): as chamadas
    # ao gh, na ordem.
    def publish_step(self, step, **environment):
        result, _ = run_step(self.text, step, ROOT, GITHUB_REPOSITORY="exemplo/app", **self.fake_gh(**environment))
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        return [json.loads(line) for line in self.gh_log.read_text(encoding="utf-8").splitlines()]

    # O passo Canal com a [version] no [channel] (o que o job preparar deu), com um publicar-canal.sh que só anota os
    # argumentos: os canais, na ordem. Cada chamada leva a versão, a pasta dist e o endereço do release da versão.
    def channels(self, version, channel):
        with tempfile.TemporaryDirectory() as tmp:
            fake = pathlib.Path(tmp) / "build" / "android" / "publicar-canal.sh"
            fake.parent.mkdir(parents=True)
            log = pathlib.Path(tmp) / "chamadas.txt"
            fake.write_text('printf "%%s\\n" "$*" >> "%s"\n' % log, encoding="utf-8")
            result, _ = run_step(self.text, "Canal", tmp, VERSION=version, CHANNEL=channel,
                                 GITHUB_REPOSITORY="exemplo/app")
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            calls = [line.split(" ") for line in log.read_text(encoding="utf-8").splitlines()] if log.exists() else []
        for call in calls:
            self.assertEqual(call[1:], [version, "dist", RELEASE_URL % version])
        return [call[:1] for call in calls]


if __name__ == "__main__":
    unittest.main()
