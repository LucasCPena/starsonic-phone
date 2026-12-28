"""A escolha do simulador dos testes do iPhone (build/ios/escolher_simulador.py), pelo texto do
xcodebuild -showdestinations do Xcode da vez.
"""
import pathlib
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "build" / "ios"))

import escolher_simulador  # noqa: E402

DESTINOS = """Command line invocation:
    /Applications/Xcode_26.3.app/Contents/Developer/usr/bin/xcodebuild -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -showdestinations

	Available destinations for the "StarsonicPhone" scheme:
		{ platform:iOS, id:dvtdevice-DVTiPhonePlaceholder-iphoneos:placeholder, name:Any iOS Device }
		{ platform:iOS Simulator, id:dvtdevice-DVTiOSDeviceSimulatorPlaceholder-iphonesimulator:placeholder, name:Any iOS Simulator Device }
		{ platform:iOS Simulator, arch:arm64, id:6F1B-AAAA, OS:26.2, name:iPhone 17 }
		{ platform:iOS Simulator, arch:x86_64, id:6F1B-BBBB, OS:26.2, name:iPhone 17 }
		{ platform:iOS Simulator, arch:arm64, id:7C2D-CCCC, OS:26.3, name:iPad Pro 13-inch (M5) }
		{ platform:iOS Simulator, arch:arm64, id:8E3F-DDDD, OS:26.0, name:iPhone 16 }

	Ineligible destinations for the "StarsonicPhone" scheme:
		{ platform:iOS Simulator, arch:arm64, id:9A4B-EEEE, OS:26.5, name:iPhone 18, error:iOS 26.5 is not supported by this Xcode }
"""

SO_IPAD = """	Available destinations for the "StarsonicPhone" scheme:
		{ platform:iOS Simulator, id:dvtdevice-DVTiOSDeviceSimulatorPlaceholder-iphonesimulator:placeholder, name:Any iOS Simulator Device }
		{ platform:iOS Simulator, arch:arm64, id:7C2D-CCCC, OS:26.3, name:iPad Pro 13-inch (M5) }
"""


class EscolherSimuladorTest(unittest.TestCase):
    def test_picks_the_newest_iphone(self):
        self.assertEqual(escolher_simulador.escolher(DESTINOS, "arm64"), "platform=iOS Simulator,id=6F1B-AAAA")

    def test_skips_placeholders_and_ipads(self):
        # O iPad tem o iOS mais novo, e os "Any..." não têm o OS: nenhum deles vale.
        escolhido = escolher_simulador.escolher(DESTINOS, "arm64")
        self.assertNotIn("7C2D-CCCC", escolhido)
        self.assertNotIn("placeholder", escolhido)

    def test_prefers_the_host_architecture_on_a_tie(self):
        self.assertEqual(escolher_simulador.escolher(DESTINOS, "x86_64"), "platform=iOS Simulator,id=6F1B-BBBB")

    def test_ignores_the_ineligible_destinations(self):
        # O iPhone 18 tem o iOS mais novo, mas este Xcode não o aceita.
        self.assertNotIn("9A4B-EEEE", escolher_simulador.escolher(DESTINOS, "arm64"))

    def test_fails_without_an_iphone_simulator(self):
        self.assertIsNone(escolher_simulador.escolher(SO_IPAD, "arm64"))
        self.assertIsNone(escolher_simulador.escolher("", "arm64"))


if __name__ == "__main__":
    unittest.main()
