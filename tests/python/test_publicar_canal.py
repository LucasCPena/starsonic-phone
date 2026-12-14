"""build/android/publicar-canal.sh: o canal fixo recebe o APK e o versao-android.json da versão, e só uma versão
igual ou mais nova (pelo versionCode) troca o que já está lá. O gh é um script falso, que guarda os releases numa pasta."""
import json
import os
import pathlib
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "build" / "android" / "publicar-canal.sh"
RELEASE_URL = "https://github.com/exemplo/app/releases/tag/android-v0.3.0"

FAKE_GH = r'''#!/usr/bin/env python3
import json, os, pathlib, shutil, sys

store = pathlib.Path(os.environ["FAKE_GH_DIR"])
args = sys.argv[1:]
with open(store / "chamadas.log", "a", encoding="utf-8") as log:
    log.write(json.dumps(args) + "\n")
if args[:1] != ["release"]:
    sys.exit(3)
action, tag = args[1], args[2]
rest = args[3:]
folder = store / "releases" / tag

# As ações que falham como numa falha da API ou da rede (FAKE_GH_FALHA, separadas por vírgula; "assets" é a lista dos
# arquivos do release, o view com --json).
if ("assets" if action == "view" and "--json" in rest else action) in os.environ.get("FAKE_GH_FALHA", "").split(","):
    sys.stderr.write("HTTP 502: Bad Gateway (falso)\n")
    sys.exit(1)


def option(name):
    return rest[rest.index(name) + 1] if name in rest else None


def positional():
    out, skip = [], False
    for item in rest:
        if skip:
            skip = False
        elif item in ("--target", "--title", "--notes", "--pattern", "--dir", "--json", "--jq"):
            skip = True
        elif not item.startswith("-"):
            out.append(item)
    return out


if action == "view":
    if not folder.is_dir():
        sys.exit(1)
    if "--json" in rest:
        for name in sorted(p.name for p in folder.iterdir() if p.name != "meta.json"):
            print(name)
elif action == "create":
    folder.mkdir(parents=True)
    meta = {"prerelease": "--prerelease" in rest, "latest": "false" if "--latest=false" in rest else "default", "notes": option("--notes")}
    (folder / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
    for path in positional():
        shutil.copy(path, folder / pathlib.Path(path).name)
elif action == "download":
    name = option("--pattern")
    if not (folder / name).is_file():
        sys.exit(1)
    shutil.copy(folder / name, pathlib.Path(option("--dir")) / name)
elif action == "delete-asset":
    (folder / positional()[0]).unlink()
elif action == "upload":
    for path in positional():
        target = folder / pathlib.Path(path).name
        if target.exists() and "--clobber" not in rest:
            sys.exit(1)
        shutil.copy(path, target)
elif action == "edit":
    meta = json.loads((folder / "meta.json").read_text(encoding="utf-8"))
    if option("--notes") is not None:
        meta["notes"] = option("--notes")
    if "--prerelease" in rest:
        meta["prerelease"] = True
    if "--latest=false" in rest:
        meta["latest"] = "false"
    (folder / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
else:
    sys.exit(4)
'''


class PublicarCanalTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = pathlib.Path(self.tmp.name)
        self.fake = self.dir / "gh"
        self.fake.write_text(FAKE_GH, encoding="utf-8")
        self.fake.chmod(0o755)
        self.store = self.dir / "loja"
        (self.store / "releases").mkdir(parents=True)
        self.temp = self.dir / "temp"
        self.temp.mkdir()

    def tearDown(self):
        self.tmp.cleanup()

    def make_dist(self, version):
        dist = self.dir / ("dist-" + version)
        dist.mkdir(exist_ok=True)
        (dist / ("StarsonicPhone-android-%s.apk" % version)).write_bytes(b"apk " + version.encode())
        (dist / ("StarsonicPhone-android-%s.aab" % version)).write_bytes(b"aab " + version.encode())
        (dist / "versao-android.json").write_text(json.dumps({"versao": version}), encoding="utf-8")
        return dist

    def publish(self, channel, version, failing=""):
        environment = dict(os.environ, GH=str(self.fake), FAKE_GH_DIR=str(self.store), RUNNER_TEMP=str(self.temp),
                           GITHUB_SHA="abc123", GITHUB_REPOSITORY="exemplo/app", FAKE_GH_FALHA=failing)
        return subprocess.run(["bash", str(SCRIPT), channel, version, str(self.make_dist(version)), RELEASE_URL],
                              env=environment, capture_output=True, text=True)

    def release(self, channel):
        return self.store / "releases" / channel

    def meta(self, channel):
        return json.loads((self.release(channel) / "meta.json").read_text(encoding="utf-8"))

    def files(self, channel):
        return sorted(p.name for p in self.release(channel).iterdir() if p.name != "meta.json")

    def channel_version(self, channel):
        return json.loads((self.release(channel) / "versao-android.json").read_text(encoding="utf-8"))["versao"]

    def calls(self):
        return [json.loads(line) for line in (self.store / "chamadas.log").read_text(encoding="utf-8").splitlines()]

    def test_a_missing_channel_is_created_with_the_apk_and_the_manifest_only(self):
        result = self.publish("canal-android", "0.3.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.files("canal-android"), ["StarsonicPhone-android-0.3.0.apk", "versao-android.json"])
        self.assertEqual(self.channel_version("canal-android"), "0.3.0")

    def test_both_channels_are_prereleases_and_neither_is_latest(self):
        # Sem um release marcado como latest, o GitHub põe o latest no release normal mais novo, e o latest é do Windows
        # (o versao.json dele): os dois canais são pre-releases, como os releases das versões.
        self.assertEqual(self.publish("canal-android", "0.3.0").returncode, 0)
        self.assertEqual(self.publish("canal-teste-android", "0.3.0").returncode, 0)
        for channel in ("canal-android", "canal-teste-android"):
            self.assertEqual(self.meta(channel)["prerelease"], True, channel)
            self.assertEqual(self.meta(channel)["latest"], "false", channel)

    def test_a_new_version_makes_a_normal_stable_channel_a_prerelease(self):
        # O canal-android da 0.3.0 nasceu release normal e virou o latest do GitHub (14/12/2026). A versão seguinte o
        # deixa pre-release, fora do latest.
        self.assertEqual(self.publish("canal-android", "0.3.0").returncode, 0)
        (self.release("canal-android") / "meta.json").write_text(
            json.dumps({"prerelease": False, "latest": "default", "notes": "antes"}), encoding="utf-8")
        result = self.publish("canal-android", "0.3.1")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.meta("canal-android")["prerelease"], True)
        self.assertEqual(self.meta("canal-android")["latest"], "false")
        self.assertEqual(self.channel_version("canal-android"), "0.3.1")

    def test_the_test_channel_notes_say_it_carries_test_and_stable_versions(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.0-rc.1").returncode, 0)
        notes = self.meta("canal-teste-android")["notes"]
        self.assertIn("estáveis", notes)
        self.assertIn("rc", notes)
        self.assertIn(RELEASE_URL, notes)

    def test_a_newer_version_replaces_the_files_and_removes_an_old_one(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.0-rc.1").returncode, 0)
        (self.release("canal-teste-android") / "sobra.zip").write_bytes(b"velho")
        result = self.publish("canal-teste-android", "0.3.0-rc.2")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.files("canal-teste-android"), ["StarsonicPhone-android-0.3.0-rc.2.apk",
                                                              "versao-android.json"])
        self.assertEqual(self.channel_version("canal-teste-android"), "0.3.0-rc.2")

    def test_the_same_version_again_uploads_again_without_error(self):
        self.assertEqual(self.publish("canal-android", "0.3.0").returncode, 0)
        result = self.publish("canal-android", "0.3.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.files("canal-android"), ["StarsonicPhone-android-0.3.0.apk", "versao-android.json"])
        uploads = [call for call in self.calls() if call[1] == "upload"]
        self.assertEqual(len(uploads), 1)
        self.assertIn("--clobber", uploads[0])

    def test_an_older_version_changes_nothing(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.1-rc.1").returncode, 0)
        before = [(p.name, p.read_bytes()) for p in sorted(self.release("canal-teste-android").iterdir())]
        calls_before = len(self.calls())
        result = self.publish("canal-teste-android", "0.3.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        after = [(p.name, p.read_bytes()) for p in sorted(self.release("canal-teste-android").iterdir())]
        self.assertEqual(before, after)
        self.assertEqual(self.channel_version("canal-teste-android"), "0.3.1-rc.1")
        changing = [call[1] for call in self.calls()[calls_before:] if call[1] in ("upload", "delete-asset", "edit")]
        self.assertEqual(changing, [])

    def test_the_stable_version_replaces_an_older_rc_in_the_test_channel(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.0-rc.2").returncode, 0)
        self.assertEqual(self.publish("canal-teste-android", "0.3.0").returncode, 0)
        self.assertEqual(self.channel_version("canal-teste-android"), "0.3.0")
        self.assertEqual(self.files("canal-teste-android"), ["StarsonicPhone-android-0.3.0.apk", "versao-android.json"])

    def test_a_failed_download_of_the_manifest_fails_and_changes_nothing(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.1-rc.1").returncode, 0)
        before = [(p.name, p.read_bytes()) for p in sorted(self.release("canal-teste-android").iterdir())]
        calls_before = len(self.calls())
        # O canal tem o versao-android.json, e o download dele falha (a API, a rede): o canal não conta como vazio. O
        # script falha (o "Re-run failed jobs" tenta de novo), e a estável atrasada não troca a -rc mais nova.
        result = self.publish("canal-teste-android", "0.3.0", failing="download")
        self.assertNotEqual(result.returncode, 0)
        after = [(p.name, p.read_bytes()) for p in sorted(self.release("canal-teste-android").iterdir())]
        self.assertEqual(before, after)
        changing = [call[1] for call in self.calls()[calls_before:]
                    if call[1] in ("create", "upload", "delete-asset", "edit")]
        self.assertEqual(changing, [])

    def test_a_channel_without_the_manifest_counts_as_empty(self):
        self.assertEqual(self.publish("canal-teste-android", "0.3.1-rc.1").returncode, 0)
        (self.release("canal-teste-android") / "versao-android.json").unlink()
        # A lista dos arquivos do canal não tem o versao-android.json: não há versão a comparar, e a nova entra.
        result = self.publish("canal-teste-android", "0.3.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.channel_version("canal-teste-android"), "0.3.0")
        self.assertEqual(self.files("canal-teste-android"), ["StarsonicPhone-android-0.3.0.apk", "versao-android.json"])

    def test_a_channel_that_is_not_one_of_the_two_exits_with_2(self):
        result = self.publish("canal-qualquer", "0.3.0")
        self.assertEqual(result.returncode, 2)
        self.assertFalse((self.store / "chamadas.log").exists())

    def test_the_wrong_number_of_arguments_exits_with_2(self):
        result = subprocess.run(["bash", str(SCRIPT), "canal-android"], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


if __name__ == "__main__":
    unittest.main()
