import UIKit
import WebKit
import XCTest
@testable import StarsonicPhone

/// O app como as cenas o montam: a página de verdade (a ui/ do pacote) com o núcleo de verdade (o perfil embutido, sem
/// som, numa pasta temporária e com o Keychain de teste). A captura da tela Entrar vai para os artefatos do run.
final class AppFlowTests: XCTestCase {
    private var folder: TempFolder?
    private var service = ""
    private var host: CoreHost?
    private var window: UIWindow?

    override func setUpWithError() throws {
        try super.setUpWithError()
        folder = try TempFolder()
        service = testKeychainService()
    }

    override func tearDown() {
        window?.isHidden = true
        window?.rootViewController = nil
        window = nil
        host?.shutdown()
        host = nil
        deleteKeychainService(service)
        folder = nil
        super.tearDown()
    }

    func testTheRealPageGetsReadyOnTheEntrarScreen() throws {
        let folder = try XCTUnwrap(self.folder)
        let host = try CoreHost(dataFolder: folder.url, profile: CoreHost.builtInProfile(), version: "1.0.0",
                                deviceName: "iPhone", nullAudio: true, cipher: KeychainCipher(service: service),
                                opener: RecordingOpener())
        self.host = host
        host.start()
        // Como as cenas montam, com dois repasses que só anotam: os comandos da página e as mensagens do núcleo.
        let link = ForwardingLink(host: host)
        let controller = WebViewController(link: link)
        let page = ForwardingPage(target: controller)
        host.page = page
        window = TestWindow.show(controller)

        if !waitUntil(timeout: 30, { controller.isReady }) {
            let comandos = link.sent.prefix(3).joined(separator: " ")
            let mensagens = "\(page.delivered.count), a primeira: \(page.delivered.first?.prefix(160) ?? "nenhuma")"
            XCTFail("a página não ficou pronta. Comandos da página: \(comandos.isEmpty ? "nenhum" : comandos) | "
                    + "mensagens do núcleo: \(mensagens) | \(diagnostics(of: controller.webView))")
            return
        }
        XCTAssertEqual(evaluate(controller.webView, "document.querySelector('.win')?.dataset.plataforma ?? null") as? String,
                       "ios")
        let text = evaluate(controller.webView, "document.body.innerText") as? String ?? ""
        XCTAssertTrue(text.contains("Ramal no iPhone"), "a tela Entrar do iPhone não apareceu: \(text.prefix(300))")

        // Um instante para o desenho assentar antes da captura.
        RunLoop.main.run(until: Date().addingTimeInterval(1))
        let image = try XCTUnwrap(snapshot(controller.webView), "a captura da tela não veio")
        let attachment = XCTAttachment(image: image)
        attachment.name = "tela-entrar-iphone"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// Leva os comandos da página ao núcleo, anotando cada um.
    private final class ForwardingLink: CoreLink {
        private(set) var sent: [String] = []
        private let host: CoreHost

        init(host: CoreHost) {
            self.host = host
        }

        func send(_ json: String) {
            sent.append(json)
            host.send(json)
        }
    }

    /// Leva as mensagens do núcleo à página, anotando cada uma.
    private final class ForwardingPage: PageSink {
        private(set) var delivered: [String] = []
        private weak var target: PageSink?

        init(target: PageSink) {
            self.target = target
        }

        func deliver(_ json: String) {
            delivered.append(json)
            target?.deliver(json)
        }
    }

    /// O que a página tem quando ela não fica pronta: o estado do documento, a origem, a ponte, os scripts e os recursos
    /// que ela pediu; depois, de novo com a página recarregada sob um script que anota as recusas do CSP e os erros.
    private func diagnostics(of webView: WKWebView) -> String {
        let probe = """
        JSON.stringify({estado: document.readyState, endereco: location.href, origem: location.origin,
          seguro: window.isSecureContext, ponte: typeof window.chrome?.webview?.postMessage,
          scripts: [...document.scripts].map((s) => s.src), app: document.getElementById('app')?.innerHTML.length ?? -1,
          recursos: performance.getEntriesByType('resource').map((r) => r.name), anotado: window.__diagnostico ?? null})
        """
        let first = evaluate(webView, probe) as? String ?? "nada"
        let recorder = """
        window.__diagnostico = [];
        document.addEventListener('securitypolicyviolation', (e) =>
          window.__diagnostico.push('csp ' + e.violatedDirective + ' ' + e.blockedURI));
        window.addEventListener('error', (e) =>
          window.__diagnostico.push('erro ' + e.message + ' ' + (e.filename || '') + ':' + (e.lineno || '')), true);
        window.addEventListener('unhandledrejection', (e) => window.__diagnostico.push('promessa ' + String(e.reason)));
        """
        webView.configuration.userContentController.addUserScript(
            WKUserScript(source: recorder, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        webView.reload()
        RunLoop.main.run(until: Date().addingTimeInterval(10))
        let second = evaluate(webView, probe) as? String ?? "nada"
        return "antes: \(first) | depois de recarregar: \(second)"
    }
}
