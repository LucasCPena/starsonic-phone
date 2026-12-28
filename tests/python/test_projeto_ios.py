"""O projeto do app do iPhone (ios/): os valores da spec no Info.plist e no Base.xcconfig, o que fica fora do Git e a
marca. Roda no Linux, sem o Mac: o plistlib lê o Info.plist, e o xcconfig é uma linha CHAVE = valor por ajuste.
"""
import json
import pathlib
import plistlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
IOS = ROOT / "ios"
INFO = IOS / "Starsonic" / "Info.plist"
XCCONFIG = IOS / "Config" / "Base.xcconfig"
LOCK = ROOT / "build" / "deps.lock"
TEXT_SUFFIXES = {".swift", ".h", ".m", ".mm", ".yml", ".yaml", ".xcconfig", ".plist", ".json", ".md", ".html",
                 ".js", ".css", ".txt", ".sh", ".py", ".strings"}


def read_xcconfig(path):
    """{CHAVE: valor} das linhas "CHAVE = valor" (sem os comentários // e sem os #include)."""
    values = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.split("//", 1)[0].strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    return values


class IosProjectTest(unittest.TestCase):
    def setUp(self):
        with INFO.open("rb") as stream:
            self.info = plistlib.load(stream)
        self.config = read_xcconfig(XCCONFIG)
        self.lock = json.loads(LOCK.read_text(encoding="utf-8"))

    def test_info_plist_names_and_orientation(self):
        info = self.info
        self.assertEqual(info["CFBundleDisplayName"], "Starsonic")   # embaixo do ícone, como o do Android
        self.assertEqual(info["CFBundleName"], "Starsonic Phone")
        self.assertEqual(info["CFBundleIdentifier"], "$(PRODUCT_BUNDLE_IDENTIFIER)")
        self.assertEqual(info["CFBundleShortVersionString"], "$(MARKETING_VERSION)")
        self.assertEqual(info["CFBundleVersion"], "$(CURRENT_PROJECT_VERSION)")
        self.assertEqual(info["CFBundleDevelopmentRegion"], "pt-BR")
        self.assertEqual(info["CFBundleExecutable"], "$(EXECUTABLE_NAME)")
        self.assertEqual(info["CFBundlePackageType"], "APPL")
        self.assertIs(info["LSRequiresIPhoneOS"], True)
        self.assertEqual(info["UISupportedInterfaceOrientations"], ["UIInterfaceOrientationPortrait"])

    def test_info_plist_launch_screen_and_scenes(self):
        self.assertEqual(self.info["UILaunchScreen"], {"UIImageName": "LogoAbertura", "UIColorName": "FundoAbertura"})
        manifest = self.info["UIApplicationSceneManifest"]
        self.assertIs(manifest["UIApplicationSupportsMultipleScenes"], False)
        configurations = manifest["UISceneConfigurations"]["UIWindowSceneSessionRoleApplication"]
        self.assertEqual(len(configurations), 1)
        self.assertEqual(configurations[0]["UISceneDelegateClassName"], "$(PRODUCT_MODULE_NAME).SceneDelegate")

    def test_info_plist_has_no_background_mode_yet(self):
        # Os modos de segundo plano entram com as ligações e a localização; a resposta sobre a criptografia, com a
        # Starsonic (spec 12).
        self.assertNotIn("UIBackgroundModes", self.info)
        self.assertNotIn("ITSAppUsesNonExemptEncryption", self.info)

    def test_xcconfig_identity_and_targets(self):
        config = self.config
        self.assertEqual(config["PRODUCT_BUNDLE_IDENTIFIER"], "br.com.starsonic.phone")
        self.assertEqual(config["IPHONEOS_DEPLOYMENT_TARGET"], self.lock["ios"]["deploymentTarget"])
        self.assertEqual(config["IPHONEOS_DEPLOYMENT_TARGET"], "16.0")
        self.assertEqual(config["TARGETED_DEVICE_FAMILY"], "1")   # só o iPhone
        self.assertEqual(config["MARKETING_VERSION"], "1.0.0")
        self.assertEqual(config["CURRENT_PROJECT_VERSION"], "1")
        self.assertEqual(config["DEVELOPMENT_TEAM"], "")
        # O Local.xcconfig (fora do Git) vem por último: o que ele diz vale sobre o resto.
        lines = [line.strip() for line in XCCONFIG.read_text(encoding="utf-8").splitlines()
                 if line.strip() and not line.strip().startswith("//")]
        self.assertEqual(lines[-1], '#include? "Local.xcconfig"')

    def test_project_generated_files_are_ignored(self):
        ignored = (ROOT / ".gitignore").read_text(encoding="utf-8").splitlines()
        for line in ("/ios/Dependencias/", "/ios/StarsonicPhone.xcodeproj/", "/ios/Config/Local.xcconfig", "/build-ios/"):
            self.assertIn(line, ignored)

    def test_nothing_in_ios_says_microsip(self):
        found = []
        for path in sorted(IOS.rglob("*")):
            if path.is_file() and path.suffix in TEXT_SUFFIXES:
                if "microsip" in path.read_text(encoding="utf-8", errors="replace").lower():
                    found.append(str(path.relative_to(ROOT)))
        self.assertEqual(found, [])


if __name__ == "__main__":
    unittest.main()
