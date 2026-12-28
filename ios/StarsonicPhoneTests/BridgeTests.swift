import UIKit
import WebKit
import XCTest
@testable import StarsonicPhone

/// A ponte com a página de teste (Fixtures/ponte-teste) e um núcleo falso: o objeto com a forma do
/// window.chrome.webview antes dos scripts da página, os comandos como texto, as mensagens como texto, a abertura, o
/// processo da página que morre (Review Focus 3), o contexto seguro e a navegação para fora. Os prazos são largos: no
/// Mac Intel do GitHub, a página às vezes leva mais de 10 s para abrir.
final class BridgeTests: XCTestCase {
    private let link = FakeLink()
    private var controller: WebViewController?
    private var window: UIWindow?

    private static let ready = #"{"v":1,"cmd":"ready"}"#
    private static let state = #"{"v":1,"type":"state","state":{}}"#

    override func setUpWithError() throws {
        try super.setUpWithError()
        let root = try XCTUnwrap(Bundle(for: BridgeTests.self).url(forResource: "ponte-teste", withExtension: nil),
                                 "falta a Fixtures/ponte-teste no pacote dos testes")
        let controller = WebViewController(link: link, uiRoot: root)
        self.controller = controller
        window = TestWindow.show(controller)
    }

    override func tearDown() {
        window?.isHidden = true
        window?.rootViewController = nil
        window = nil
        controller = nil
        super.tearDown()
    }

    /// A tela, depois de a página de teste mandar o `ready`.
    private func loadedPage() throws -> WebViewController {
        let controller = try XCTUnwrap(self.controller)
        XCTAssertTrue(waitUntil(timeout: 30) { self.link.sent.contains(Self.ready) }, "a página não mandou o ready")
        return controller
    }

    private func echoes() -> [String] {
        link.sent.compactMap { text in
            guard let data = text.data(using: .utf8),
                  let command = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
                  command["cmd"] as? String == "eco" else { return nil }
            return command["recebido"] as? String
        }
    }

    func testTheShimExistsBeforeThePageScripts() throws {
        let controller = try loadedPage()
        XCTAssertEqual(evaluate(controller.webView, "window.__tipoDoShim") as? String, "function")
    }

    func testThePageSendsCommandsAsJsonText() throws {
        _ = try loadedPage()
        XCTAssertEqual(link.sent.first, Self.ready)
    }

    func testTheHostDeliversMessagesAsText() throws {
        let controller = try loadedPage()
        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { self.echoes().contains(Self.state) })
        XCTAssertEqual(evaluate(controller.webView, "window.__recebidas[0].tipo") as? String, "string")
    }

    func testOnlyMessageListenersAreCalled() throws {
        let controller = try loadedPage()
        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { self.echoes().contains(Self.state) })
        XCTAssertEqual((evaluate(controller.webView, "window.__chamadasDoBuffer") as? NSNumber)?.intValue, 0)
    }

    func testTheLogoStaysUntilThePageIsReady() throws {
        let controller = try loadedPage()
        var readyCalls = 0
        controller.onReady = { readyCalls += 1 }
        XCTAssertFalse(controller.splash.isHidden)
        XCTAssertEqual(controller.webView.alpha, 0)
        XCTAssertFalse(controller.isReady)

        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { controller.isReady })
        XCTAssertTrue(controller.splash.isHidden)
        XCTAssertEqual(controller.webView.alpha, 1)
        XCTAssertEqual(readyCalls, 1)
    }

    func testWebContentCrashReloadsBehindTheLogo() throws {
        let controller = try loadedPage()
        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { controller.isReady })

        controller.webViewWebContentProcessDidTerminate(controller.webView)
        XCTAssertFalse(controller.splash.isHidden)
        XCTAssertFalse(controller.isReady)
        XCTAssertTrue(waitUntil(timeout: 30) { self.link.sent.filter { $0 == Self.ready }.count == 2 },
                      "a página não carregou de novo")

        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { controller.isReady })
        XCTAssertTrue(controller.splash.isHidden)
    }

    /// A área segura do UIKit nas variáveis --safe-* do :root, antes de o logo sair (o env do WebKit do iOS 26 fica em 0).
    func testTheSafeAreaReachesThePage() throws {
        let controller = try loadedPage()
        controller.deliver(Self.state)
        XCTAssertTrue(waitUntil(timeout: 15) { controller.isReady })
        let insets = controller.view.safeAreaInsets
        XCTAssertGreaterThan(insets.top, 0, "o simulador sem a barra de status")
        let script = "['top', 'right', 'bottom', 'left'].map((lado) => "
            + "document.documentElement.style.getPropertyValue('--safe-' + lado)).join(' ')"
        XCTAssertEqual(evaluate(controller.webView, script) as? String,
                       "\(insets.top)px \(insets.right)px \(insets.bottom)px \(insets.left)px")
    }

    /// O chat (plano 3) usa o crypto.subtle, que só existe num contexto seguro.
    func testThePageIsASecureContextWithWebCrypto() throws {
        let controller = try loadedPage()
        let secure = evaluate(controller.webView, "window.isSecureContext && typeof crypto.subtle === 'object'")
        XCTAssertEqual(secure as? Bool, true)
    }

    func testNavigationOutsideTheAppIsBlocked() throws {
        let controller = try loadedPage()
        _ = evaluate(controller.webView, "location.href = 'https://example.com/'; true")
        RunLoop.main.run(until: Date().addingTimeInterval(1))
        XCTAssertEqual(controller.webView.url?.scheme, AppSchemeHandler.scheme)
    }
}
