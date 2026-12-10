"""build/android/baixar-bundletool.sh e bundletool.json: o jar do bundletool só fica no destino se o SHA-256 confere."""
import hashlib
import json
import os
import pathlib
import re
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "build" / "android" / "baixar-bundletool.sh"
PIN = ROOT / "build" / "android" / "bundletool.json"
JAR = b"PK\x03\x04um jar falso\n"


class DownloadTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = pathlib.Path(self.tmp.name)
        self.source = self.dir / "origem.jar"
        self.source.write_bytes(JAR)
        self.destination = self.dir / "saida" / "bundletool.jar"

    def tearDown(self):
        self.tmp.cleanup()

    def run_script(self, sha256, url=None, destination=None):
        pin = self.dir / "pin.json"
        pin.write_text(json.dumps({"version": "9.9.9", "jar": url or self.source.as_uri(), "sha256": sha256}),
                       encoding="utf-8")
        environment = dict(os.environ, BUNDLETOOL_JSON=str(pin))
        return subprocess.run(["bash", str(SCRIPT), str(destination or self.destination)], env=environment,
                              capture_output=True, text=True)

    def test_the_right_sha256_leaves_the_jar_at_the_destination(self):
        result = self.run_script(hashlib.sha256(JAR).hexdigest())
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.destination.read_bytes(), JAR)
        self.assertEqual(sorted(path.name for path in self.destination.parent.iterdir()), ["bundletool.jar"])

    def test_the_wrong_sha256_exits_with_1_and_leaves_nothing(self):
        result = self.run_script("0" * 64)
        self.assertEqual(result.returncode, 1)
        self.assertIn("SHA-256", result.stderr)
        self.assertFalse(self.destination.exists())
        parent = self.destination.parent
        self.assertEqual(list(parent.iterdir()) if parent.exists() else [], [])

    def test_a_wrong_sha256_does_not_replace_a_jar_already_there(self):
        self.destination.parent.mkdir()
        self.destination.write_bytes(b"antigo")
        self.assertEqual(self.run_script("0" * 64).returncode, 1)
        self.assertEqual(self.destination.read_bytes(), b"antigo")

    def test_a_download_that_fails_exits_with_1_and_leaves_nothing(self):
        result = self.run_script(hashlib.sha256(JAR).hexdigest(), url=(self.dir / "nao-existe.jar").as_uri())
        self.assertEqual(result.returncode, 1)
        self.assertFalse(self.destination.exists())

    def test_without_the_destination_it_is_a_usage_error(self):
        result = subprocess.run(["bash", str(SCRIPT)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)


class PinTest(unittest.TestCase):
    def test_the_repository_pin(self):
        pin = json.loads(PIN.read_text(encoding="utf-8"))
        self.assertEqual(sorted(pin), ["jar", "sha256", "version"])
        self.assertEqual(pin["version"], "1.18.3")
        self.assertEqual(pin["jar"], "https://github.com/google/bundletool/releases/download/1.18.3/"
                                     "bundletool-all-1.18.3.jar")
        self.assertRegex(pin["sha256"], r"^[0-9a-f]{64}$")


if __name__ == "__main__":
    unittest.main()
