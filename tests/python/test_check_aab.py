"""build/android/check_aab.py: a conferência do AAB da loja antes de publicar, com AAB sintético (zip) e saídas de
exemplo do `bundletool dump manifest`, do keytool, do jarsigner, do nm e do dexdump (texto), certas e erradas. As
saídas de exemplo seguem as de verdade (confirmadas com o bundletool 1.18.3 e o JDK 17).
"""
import contextlib
import io
import os
import pathlib
import sys
import tempfile
import textwrap
import unittest
import zipfile
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "build" / "android"))
sys.path.insert(0, str(ROOT / "tests" / "python"))

import check_aab  # noqa: E402
import check_apk  # noqa: E402
import test_check_apk as apkt  # noqa: E402

VERSION = "0.3.0-rc.1"
VERSION_CODE = "30001"
CERT = "7b" * 32
OTHER_CERT = "c4" * 32
ABIS = apkt.ABIS
KB4, KB16 = apkt.KB4, apkt.KB16
SYMBOLS = "BUNDLE-METADATA/com.android.tools.build.debugsymbols/%s/libstarsonic.so.sym"
MAP = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"


def aab_files(abis=ABIS):
    """O conteúdo de um AAB que passa: o do APK, no módulo base/, mais o mapa do R8 e os símbolos de cada ABI."""
    files = {}
    for name, data in apkt.apk_files(abis).items():
        if name.startswith("lib/"):
            files["base/" + name] = data
        elif name == "AndroidManifest.xml":
            files["base/manifest/AndroidManifest.xml"] = data
        elif name == "classes.dex":
            files["base/dex/classes.dex"] = data
        elif name == "resources.arsc":
            files["base/resources.pb"] = data
        else:
            files["base/" + name] = data
    files["BundleConfig.pb"] = b"\x0a\x00"
    files[MAP] = b"br.com.starsonic.phone.App -> a.a:\n"
    for abi in abis:
        files[SYMBOLS % abi] = b"tabela de simbolos"
    files["META-INF/MANIFEST.MF"] = b"Manifest-Version: 1.0\n"
    return files


MANIFEST_TEMPLATE = """\
<manifest xmlns:android="http://schemas.android.com/apk/res/android" android:compileSdkVersion="37"
 android:compileSdkVersionCodename="17" android:versionCode="{code}" android:versionName="{name}"
 package="br.com.starsonic.phone" platformBuildVersionCode="37" platformBuildVersionName="17">
  
  <uses-sdk android:minSdkVersion="28" android:targetSdkVersion="36"/>
  
{permissions}
  <application{app_attributes} android:label="@string/app_name">
    
    <activity android:exported="true" android:name=".main.MainActivity"/>
    
    <service android:exported="false" android:foregroundServiceType="phoneCall|microphone"
     android:name="br.com.starsonic.phone.calls.CallService"/>
    
    <receiver android:exported="false" android:name="br.com.starsonic.phone.boot.BootReceiver"/>
    
    <provider android:authorities="br.com.starsonic.phone.androidx-startup" android:exported="false"
     android:name="androidx.startup.InitializationProvider"/>
{components}
  </application>
</manifest>
"""


def manifest(permissions=None, code=VERSION_CODE, name=VERSION, app_attributes="", components="", package=None):
    """A saída do `bundletool dump manifest` de um AAB que passa (a lista de permissões pode ser trocada)."""
    names = sorted(check_apk.PERMISSIONS_LOJA if permissions is None else permissions)
    lines = "\n".join('  \n  <uses-permission android:name="%s"/>' % item for item in names)
    text = MANIFEST_TEMPLATE.format(code=code, name=name, permissions=lines, app_attributes=app_attributes,
                                    components=components)
    return text if package is None else text.replace('package="br.com.starsonic.phone"', 'package="%s"' % package)


def keytool(*sha256s, chain=0):
    """A saída do `keytool -printcert -jarfile`, com um assinante por SHA-256 (e, com chain, certificados de cadeia)."""
    lines = []
    for number, sha in enumerate(sha256s, 1):
        formatted = ":".join(sha[i:i + 2] for i in range(0, len(sha), 2)).upper()
        lines += ["Signer #%d:" % number, ""]
        for position in range(1 + chain):
            digest = formatted if position == 0 else ":".join(["AB"] * 32)
            lines += ["Certificate #%d:" % (position + 1), "Owner: CN=Starsonic Phone, O=Starsonic, C=BR",
                      "Issuer: CN=Starsonic Phone, O=Starsonic, C=BR", "Serial number: e84556a3ac249923",
                      "Valid from: Thu Dec 10 14:10:05 UTC 2026 until: Sat Jan 09 14:10:05 UTC 2056",
                      "Certificate fingerprints:",
                      "\t SHA1: 06:39:F7:2C:D0:87:FC:74:EE:92:6F:AD:D0:31:24:D4:CE:11:C7:5D",
                      "\t SHA256: %s" % digest, "Signature algorithm name: SHA384withRSA", "Version: 3", ""]
    return "\n".join(lines) + "\n"


UNSIGNED_KEYTOOL = "Not a signed jar file\n"
VERIFIED = textwrap.dedent("""\

    jar verified.

    Warning:
    This jar contains entries whose signer certificate is self-signed.
    This jar contains signatures that do not include a timestamp. Without a timestamp, users may not be able to
    validate this jar after any of the signer certificates expire (as early as 2056-01-09).

    Re-run with the -verbose and -certs options for more details.
    """)
UNSIGNED_JARSIGNER = "\nno manifest.\n\njar is unsigned.\n"

# Ferramentas falsas: cada chamada vai para calls.txt; a saída vem dos arquivos de FAKE_DIR.
FAKE_TOOLS = {
    "java": """\
        #!/usr/bin/env bash
        printf 'java %s\\n' "$*" >> "$FAKE_DIR/calls.txt"
        echo "Picked up JAVA_TOOL_OPTIONS: -Dx=y" >&2
        cat "$FAKE_DIR/manifest.xml"
        """,
    "keytool": """\
        #!/usr/bin/env bash
        printf 'keytool %s\\n' "$*" >> "$FAKE_DIR/calls.txt"
        cat "$FAKE_DIR/keytool.txt"
        """,
    "jarsigner": """\
        #!/usr/bin/env bash
        printf 'jarsigner %s\\n' "$*" >> "$FAKE_DIR/calls.txt"
        cat "$FAKE_DIR/jarsigner.txt"
        exit "${FAKE_JARSIGNER_STATUS:-0}"
        """,
    "nm": apkt.FAKE_TOOLS["nm"],
    "dexdump": apkt.FAKE_TOOLS["dexdump"],
}


def loja_dex_classes():
    """As classes de um dex da loja: sem o pacote do atualizador, e sem o Native do atualizador (o R8 o tira)."""
    classes = apkt.dex_classes()
    for name in (apkt.WORKER, "Lbr/com/starsonic/phone/update/UpdateStatusReceiver;"):
        del classes[name]
    return classes


class MainTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = pathlib.Path(self.tmp.name)
        self.tools = {}
        for name, script in FAKE_TOOLS.items():
            path = self.dir / name
            path.write_text(textwrap.dedent(script), encoding="utf-8")
            path.chmod(0o755)
            self.tools[name] = str(path)
        self.write("manifest.xml", manifest())
        self.write("keytool.txt", keytool(CERT))
        self.write("jarsigner.txt", VERIFIED)
        self.write("nm.txt", apkt.nm_output())
        self.write("dexdump.txt", apkt.dexdump(loja_dex_classes()))
        self.cert = self.write("cert.sha256", CERT + "\n")
        self.jar = self.dir / "bundletool.jar"
        self.aab = self.make_aab()
        patcher = mock.patch.dict(os.environ, {"FAKE_DIR": str(self.dir)})
        patcher.start()
        self.addCleanup(patcher.stop)
        for name in ("GITHUB_ACTIONS", "FAKE_JARSIGNER_STATUS"):
            os.environ.pop(name, None)

    def tearDown(self):
        self.tmp.cleanup()

    def write(self, name, text):
        path = self.dir / name
        path.write_text(text, encoding="utf-8")
        return path

    def make_aab(self, files=None, name="StarsonicPhone-android-0.3.0-rc.1.aab", **options):
        options.setdefault("zip_align", 0)
        files = aab_files() if files is None else files
        files.setdefault("base/dex/classes2.dex", b"dex\n039\x00segundo")
        return apkt.write_apk(self.dir / name, files, **options)

    def run_main(self, *extra, aab=None, all_tools=True):
        args = [str(aab or self.aab), "--version", VERSION, "--cert-sha256", str(self.cert),
                "--bundletool", str(self.jar), "--java", self.tools["java"], "--keytool", self.tools["keytool"],
                "--jarsigner", self.tools["jarsigner"]]
        if all_tools:
            args += ["--nm", self.tools["nm"], "--dexdump", self.tools["dexdump"]]
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = check_aab.main(args + list(extra))
        return code, out.getvalue(), err.getvalue()

    def calls(self):
        return (self.dir / "calls.txt").read_text(encoding="utf-8").splitlines()

    def assertProblem(self, *expected, **options):
        code, _, err = self.run_main(**options)
        self.assertEqual(code, 1, err)
        for item in expected:
            self.assertIn(item, err)
        return err

    # --- o que passa

    def test_a_good_aab_passes(self):
        code, out, err = self.run_main()
        self.assertEqual(code, 0, err)
        self.assertIn("ok:", out)
        self.assertIn(CERT, out)
        calls = self.calls()
        self.assertIn("java -jar %s dump manifest --bundle=%s" % (self.jar, self.aab), calls)
        self.assertIn("keytool -J-Duser.language=en -J-Duser.country=US -printcert -jarfile %s" % self.aab, calls)
        self.assertIn("jarsigner -J-Duser.language=en -J-Duser.country=US -verify %s" % self.aab, calls)
        nm_calls = [call for call in calls if call.startswith("nm ")]
        self.assertEqual(len(nm_calls), 3, calls)
        for abi in ABIS:
            self.assertTrue(any(call.endswith("lib/%s/libstarsonic.so" % abi) for call in nm_calls), nm_calls)
        dex_calls = [call for call in calls if call.startswith("dexdump ")]
        self.assertEqual(len(dex_calls), 1, calls)
        self.assertIn("classes.dex", dex_calls[0])
        self.assertIn("classes2.dex", dex_calls[0])

    def test_without_nm_and_dexdump_those_checks_are_left_out(self):
        code, _, err = self.run_main(all_tools=False)
        self.assertEqual(code, 0, err)
        self.assertFalse(any(call.startswith(("nm ", "dexdump ")) for call in self.calls()))

    def test_the_zip_offsets_are_not_checked_because_google_play_aligns_them(self):
        # As .so de um AAB vão sem alinhamento no zip (o apksigner da Play alinha na hora de gerar o APK).
        code, _, err = self.run_main()
        self.assertEqual(code, 0, err)

    def test_relative_component_names_are_resolved_against_the_package(self):
        text = manifest(components='    <service android:name=".calls.Other"/>\n'
                                   '    <receiver android:name="Fine"/>')
        self.write("manifest.xml", text)
        self.assertEqual(self.run_main()[0], 0)

    def test_the_dex_of_the_aab_is_read_without_the_updater_entries(self):
        # O dex da loja não tem o UpdateWorker nem o UpdateStatusReceiver: só o KEPT_COMUM vale.
        code, _, err = self.run_main()
        self.assertEqual(code, 0, err)

    # --- o manifesto

    def test_request_install_packages_in_the_manifest_fails(self):
        permissions = set(check_apk.PERMISSIONS_LOJA) | {"android.permission.REQUEST_INSTALL_PACKAGES"}
        self.write("manifest.xml", manifest(permissions))
        self.assertProblem("REQUEST_INSTALL_PACKAGES", "sobra")

    def test_a_missing_permission_fails(self):
        self.write("manifest.xml", manifest(set(check_apk.PERMISSIONS_LOJA) - {"android.permission.READ_CONTACTS"}))
        self.assertProblem("READ_CONTACTS", "falta")

    def test_a_component_of_the_update_package_fails(self):
        receiver = '    <receiver android:name="br.com.starsonic.phone.update.UpdateStatusReceiver"/>'
        self.write("manifest.xml", manifest(components=receiver))
        self.assertProblem("br.com.starsonic.phone.update.UpdateStatusReceiver", "atualizador")

    def test_a_relative_component_of_the_update_package_fails(self):
        # Só o nome que começa por ponto (ou sem nenhum ponto) é do pacote; "update.X" já seria o pacote "update".
        self.write("manifest.xml", manifest(components='    <service android:name=".update.UpdateStatusReceiver"/>'))
        self.assertProblem("br.com.starsonic.phone.update.UpdateStatusReceiver")
        self.write("manifest.xml", manifest(components='    <service android:name="update.UpdateStatusReceiver"/>'))
        self.assertEqual(self.run_main()[0], 0)

    def test_each_kind_of_component_of_the_update_package_fails(self):
        for kind in ("activity", "activity-alias", "service", "receiver", "provider"):
            with self.subTest(kind=kind):
                self.write("manifest.xml", manifest(
                    components='    <%s android:name="br.com.starsonic.phone.update.Algo"/>' % kind))
                self.assertProblem("br.com.starsonic.phone.update.Algo")

    def test_another_version_code_fails(self):
        self.write("manifest.xml", manifest(code="30099"))
        self.assertProblem("versionCode", "30099", VERSION_CODE)

    def test_another_version_name_fails(self):
        self.write("manifest.xml", manifest(name="0.3.0"))
        self.assertProblem("versionName", "0.3.0")

    def test_another_package_fails(self):
        self.write("manifest.xml", manifest(package="com.exemplo.app"))
        self.assertProblem("com.exemplo.app", "br.com.starsonic.phone")

    def test_a_debuggable_application_fails(self):
        self.write("manifest.xml", manifest(app_attributes=' android:debuggable="true"'))
        self.assertProblem("debuggable")

    def test_debuggable_false_is_fine(self):
        self.write("manifest.xml", manifest(app_attributes=' android:debuggable="false"'))
        self.assertEqual(self.run_main()[0], 0)

    def test_cleartext_settings_fail(self):
        for attributes, name in ((' android:networkSecurityConfig="@xml/network_security_config"',
                                  "networkSecurityConfig"),
                                 (' android:usesCleartextTraffic="true"', "usesCleartextTraffic")):
            with self.subTest(name=name):
                self.write("manifest.xml", manifest(app_attributes=attributes))
                self.assertProblem(name)

    def test_the_sdk_levels_are_checked(self):
        for old, new, expected in (('android:minSdkVersion="28"', 'android:minSdkVersion="26"', "minSdkVersion"),
                                   ('android:targetSdkVersion="36"', 'android:targetSdkVersion="35"',
                                    "targetSdkVersion")):
            with self.subTest(expected=expected):
                self.write("manifest.xml", manifest().replace(old, new))
                self.assertProblem(expected)

    def test_a_manifest_that_is_not_xml_fails(self):
        self.write("manifest.xml", "[BT:1.18.3] Error: algo\n")
        self.assertProblem("manifesto")

    def test_the_tool_failing_is_a_problem(self):
        code, _, err = self.run_main("--java", "/nao/existe/java")
        self.assertEqual(code, 1)
        self.assertIn("não rodou", err)

    # --- a assinatura

    def test_two_signers_fail(self):
        self.write("keytool.txt", keytool(CERT, OTHER_CERT))
        self.assertProblem("2 assinantes")

    def test_another_certificate_fails(self):
        self.write("keytool.txt", keytool(OTHER_CERT))
        self.assertProblem(OTHER_CERT, CERT)

    def test_the_signer_certificate_is_the_first_of_its_chain(self):
        self.write("keytool.txt", keytool(CERT, chain=2))
        self.assertEqual(self.run_main()[0], 0)
        self.write("keytool.txt", keytool(OTHER_CERT, chain=1))
        self.assertProblem(OTHER_CERT)

    def test_an_unsigned_aab_fails(self):
        self.write("keytool.txt", UNSIGNED_KEYTOOL)
        self.write("jarsigner.txt", UNSIGNED_JARSIGNER)
        self.assertProblem("keytool", "jar verified.")

    def test_jarsigner_without_jar_verified_fails(self):
        self.write("jarsigner.txt", "\njar is unsigned.\n")
        self.assertProblem("jar verified.")
        self.write("jarsigner.txt", "\njar verified, with signer errors.\n")
        self.assertProblem("jar verified.")

    def test_jarsigner_warnings_are_fine(self):
        self.write("jarsigner.txt", VERIFIED + "This jar contains entries whose signer certificate has expired.\n")
        self.assertEqual(self.run_main()[0], 0)

    def test_the_certificate_file_must_be_a_sha256(self):
        self.write("cert.sha256", "nao e um sha-256\n")
        self.assertEqual(self.run_main()[0], 2)

    # --- os símbolos

    def test_without_the_r8_map_fails(self):
        files = aab_files()
        del files[MAP]
        self.assertProblem("proguard.map", aab=self.make_aab(files, name="sem-mapa.aab"))

    def test_without_the_native_symbols_of_one_abi_fails(self):
        files = aab_files()
        del files[SYMBOLS % "armeabi-v7a"]
        err = self.assertProblem("armeabi-v7a", "libstarsonic.so", aab=self.make_aab(files, name="sem-sim.aab"))
        self.assertNotIn("arm64-v8a/libstarsonic.so.sym", err)

    def test_a_dbg_symbol_file_is_accepted_too(self):
        files = aab_files()
        files["BUNDLE-METADATA/com.android.tools.build.debugsymbols/x86_64/libstarsonic.so.dbg"] = files.pop(
            SYMBOLS % "x86_64")
        code, _, err = self.run_main(aab=self.make_aab(files, name="dbg.aab"))
        self.assertEqual(code, 0, err)

    def test_the_symbols_of_another_library_do_not_count(self):
        files = aab_files()
        files["BUNDLE-METADATA/com.android.tools.build.debugsymbols/x86_64/liboboe.so.sym"] = files.pop(
            SYMBOLS % "x86_64")
        self.assertProblem("x86_64", aab=self.make_aab(files, name="outra.aab"))

    # --- as bibliotecas e o resto do zip

    def test_a_64_bit_library_with_4k_segments_fails(self):
        files = aab_files()
        files["base/lib/arm64-v8a/liboboe.so"] = apkt.elf(KB4)
        self.assertProblem("base/lib/arm64-v8a/liboboe.so", "16384", aab=self.make_aab(files, name="4k.aab"))

    def test_4k_on_the_32_bit_abi_is_accepted(self):
        # O aab_files já traz a libc++_shared.so de armeabi-v7a com 4 KB, como o NDK entrega.
        self.assertEqual(self.run_main()[0], 0)

    def test_microsip_in_any_file_fails(self):
        files = aab_files()
        files["base/assets/sobre.txt"] = b"MicroSIP"
        self.assertProblem("MicroSIP", "base/assets/sobre.txt", aab=self.make_aab(files, name="marca.aab"))

    def test_one_abi_less_fails(self):
        files = aab_files(("arm64-v8a", "x86_64"))
        err = self.assertProblem("base/lib/armeabi-v7a/libstarsonic.so",
                                 aab=self.make_aab(files, name="menos.aab"))
        self.assertIn("AAB", err)

    def test_one_abi_more_fails(self):
        files = aab_files(ABIS + ("x86",))
        self.assertProblem("base/lib/x86/", aab=self.make_aab(files, name="mais.aab"))

    def test_the_abis_asked_for_are_the_ones_checked(self):
        files = aab_files(("arm64-v8a",))
        code, _, err = self.run_main("--abis", "arm64-v8a", aab=self.make_aab(files, name="uma.aab"))
        self.assertEqual(code, 0, err)

    def test_without_the_profile_fails(self):
        files = aab_files()
        del files["base/assets/perfil.ini"]
        self.assertProblem("base/assets/perfil.ini", aab=self.make_aab(files, name="sem-perfil.aab"))

    def test_a_profile_with_comments_fails(self):
        files = aab_files()
        files["base/assets/perfil.ini"] = b"[conta]\n; comentario\n"
        self.assertProblem("comentários", aab=self.make_aab(files, name="comentario.aab"))

    # --- o dex

    def test_a_class_of_the_update_package_in_the_dex_fails(self):
        classes = loja_dex_classes()
        classes["Lbr/com/starsonic/phone/update/Updater;"] = [("Direct methods", "<init>", "()V", apkt.PUBLIC)]
        self.write("dexdump.txt", apkt.dexdump(classes))
        self.assertProblem("Lbr/com/starsonic/phone/update/Updater;")

    def test_what_r8_must_keep_is_checked_in_the_dex(self):
        classes = loja_dex_classes()
        del classes[apkt.SINK]
        self.write("dexdump.txt", apkt.dexdump(classes))
        self.assertProblem("EngineSink")

    def test_a_native_without_its_bridge_function_fails(self):
        self.write("nm.txt", apkt.nm_output(("JNI_OnLoad",)))
        self.assertProblem("nativeStart")

    def test_the_library_exporting_more_than_jni_fails(self):
        self.write("nm.txt", apkt.nm_output(apkt.EXPORTS + ("pj_init",)))
        self.assertProblem("pj_init")

    # --- tudo junto

    def test_every_problem_is_listed(self):
        files = aab_files()
        del files[MAP]
        files["base/assets/sobre.txt"] = b"MicroSIP"
        self.write("manifest.xml", manifest(code="30099"))
        self.write("keytool.txt", keytool(OTHER_CERT))
        self.write("jarsigner.txt", UNSIGNED_JARSIGNER)
        code, _, err = self.run_main(aab=self.make_aab(files, name="ruim.aab"))
        self.assertEqual(code, 1)
        for expected in ("proguard.map", "base/assets/sobre.txt", "30099", OTHER_CERT, "jar verified."):
            self.assertIn(expected, err)
        self.assertIn("check_aab: ", err)

    def test_problems_become_annotations_in_github_actions(self):
        self.write("keytool.txt", keytool(OTHER_CERT))
        with mock.patch.dict(os.environ, {"GITHUB_ACTIONS": "true"}):
            code, out, _ = self.run_main()
        self.assertEqual(code, 1)
        self.assertIn("::error title=check_aab::", out)
        self.write("keytool.txt", keytool(CERT))
        with mock.patch.dict(os.environ, {"GITHUB_ACTIONS": "true"}):
            code, out, _ = self.run_main()
        self.assertEqual(code, 0)
        self.assertIn("::notice title=check_aab::", out)

    def test_usage_errors(self):
        self.assertEqual(self.run_main(aab=self.dir / "nao-existe.aab")[0], 2)
        self.write("nao-e-zip.aab", "texto")
        self.assertEqual(self.run_main(aab=self.dir / "nao-e-zip.aab")[0], 2)
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = check_aab.main([str(self.aab), "--version", "0.3", "--cert-sha256", str(self.cert),
                                   "--bundletool", str(self.jar)])
        self.assertEqual(code, 2)
        self.assertIn("0.3", err.getvalue())


if __name__ == "__main__":
    unittest.main()
