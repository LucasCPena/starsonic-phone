import UIKit
import XCTest
@testable import StarsonicPhone

/// O pacote do app: a interface montada (windows/ui), o perfil embutido, a abertura e o nome.
final class BundleTests: XCTestCase {
    func testTheAppCarriesTheBuiltInterface() {
        for path in ["ui/index.html", "ui/app.js", "ui/assets/licencas-ios.txt"] {
            let url = Bundle.main.bundleURL.appendingPathComponent(path)
            XCTAssertTrue(FileManager.default.fileExists(atPath: url.path), "falta \(path) no pacote do app")
        }
    }

    func testTheAppCarriesTheProfile() throws {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "perfil", withExtension: "ini"),
                                "falta o perfil.ini no pacote do app")
        let text = try String(contentsOf: url, encoding: .utf8)
        XCTAssertTrue(text.contains("[conta]"))
    }

    func testTheSplashHasTheLogoOnTheNavyBackground() throws {
        let splash = SplashView(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        let logo = try XCTUnwrap(splash.logo.image, "a abertura sem o LogoAbertura")
        XCTAssertEqual(logo.size, CGSize(width: 120, height: 120))
        XCTAssertTrue(splash.subviews.contains(splash.logo))
        let color = try XCTUnwrap(splash.backgroundColor)
        XCTAssertEqual(color, UIColor(named: "FundoAbertura"))
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        XCTAssertTrue(color.getRed(&red, green: &green, blue: &blue, alpha: &alpha))
        XCTAssertEqual(Int((red * 255).rounded()), 0x07)
        XCTAssertEqual(Int((green * 255).rounded()), 0x0B)
        XCTAssertEqual(Int((blue * 255).rounded()), 0x18)
    }

    func testTheAppIsStarsonicOnTheHomeScreen() {
        XCTAssertEqual(Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String, "Starsonic")
        // O Local.xcconfig de um Mac com o Apple ID grátis põe o .teste no fim.
        XCTAssertTrue(Bundle.main.bundleIdentifier?.hasPrefix("br.com.starsonic.phone") ?? false)
    }

    func testUnitTestsDoNotStartTheCore() {
        XCTAssertTrue(AppEnvironment.isRunningUnitTests)
        let delegate = UIApplication.shared.delegate as? AppDelegate
        XCTAssertNotNil(delegate)
        XCTAssertEqual(delegate?.didStartTheApp, false)
    }
}
