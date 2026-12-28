import Foundation
import Security
import UIKit
import WebKit
import XCTest
@testable import StarsonicPhone

/// A página dos testes: guarda o que o núcleo manda (na fila principal, como o CoreHost entrega).
final class RecordingPage: PageSink {
    private(set) var messages: [String] = []

    func deliver(_ json: String) {
        messages.append(json)
    }

    /// Os `state` recebidos, na ordem.
    func states() -> [[String: Any]] {
        messages.compactMap { text in
            guard let data = text.data(using: .utf8),
                  let message = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
                  message["type"] as? String == "state" else { return nil }
            return message["state"] as? [String: Any]
        }
    }
}

/// Quem abre os links, nos testes: só guarda.
final class RecordingOpener: URLOpening {
    private(set) var urls: [URL] = []

    func open(_ url: URL) {
        urls.append(url)
    }
}

/// Roda a fila principal até a condição valer, ou o prazo acabar.
func waitUntil(timeout: TimeInterval, _ condition: () -> Bool) -> Bool {
    let limit = Date().addingTimeInterval(timeout)
    while Date() < limit {
        if condition() { return true }
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))
    }
    return condition()
}

/// Uma pasta temporária, apagada no fim.
final class TempFolder {
    let url: URL

    init() throws {
        url = FileManager.default.temporaryDirectory
            .appendingPathComponent("starsonic-teste-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
    }

    deinit {
        try? FileManager.default.removeItem(at: url)
    }
}

/// Um serviço do Keychain só deste teste (o tearDown o apaga com o `deleteKeychainService`).
func testKeychainService() -> String {
    "br.com.starsonic.phone.teste.\(UUID().uuidString)"
}

func deleteKeychainService(_ service: String) {
    let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service]
    SecItemDelete(query as CFDictionary)
}

/// O perfil embutido com a porta do registrador falso no lugar da 5060, como nos testes do Linux.
func testProfile(port: Int) -> String {
    CoreHost.builtInProfile().replacingOccurrences(of: "porta=5060", with: "porta=\(port)")
}

private struct NoFakeRegistrar: Error, CustomStringConvertible {
    var description: String { "sem o registrador falso" }
}

/// A porta e a senha do registrador falso que o build/ios/testar.sh sobe (o xcodebuild passa as variáveis
/// TEST_RUNNER_* ao app dos testes, sem o prefixo). Sem elas, o teste pula; com o STARSONIC_EXIGIR_REGISTRADOR=1 (o
/// GitHub), falha.
func registrarEnvironment() throws -> (port: Int, password: String) {
    let environment = ProcessInfo.processInfo.environment
    if let portText = environment["STARSONIC_REGISTRADOR_PORTA"], let port = Int(portText),
       let password = environment["STARSONIC_REGISTRADOR_SENHA"], !password.isEmpty {
        return (port, password)
    }
    if environment["STARSONIC_EXIGIR_REGISTRADOR"] == "1" {
        XCTFail("o STARSONIC_EXIGIR_REGISTRADOR=1 pede o registrador falso, e a porta e a senha não vieram")
        throw NoFakeRegistrar()
    }
    throw XCTSkip("sem o registrador falso: rode build/ios/testar.sh")
}

// MARK: - A tela (Task 7)

/// Uma janela de verdade com a tela (o WKWebView só desenha e roda direito numa janela), na cena do app dos testes.
enum TestWindow {
    @discardableResult
    static func show(_ controller: UIViewController) -> UIWindow {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        let window: UIWindow
        if let scene = scene {
            window = UIWindow(windowScene: scene)
            window.frame = scene.coordinateSpace.bounds
        } else {
            window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        }
        window.rootViewController = controller
        window.makeKeyAndVisible()
        return window
    }
}

/// Uma caixa para o que um callback do WebKit devolve.
final class Box<Value> {
    var value: Value

    init(_ value: Value) {
        self.value = value
    }
}

/// O resultado de um JavaScript na página (nil: erro, `undefined` ou o prazo). O prazo é largo: no Mac Intel do GitHub, o
/// processo da página às vezes demora a responder.
func evaluate(_ webView: WKWebView, _ script: String, timeout: TimeInterval = 15) -> Any? {
    let result = Box<Any?>(nil)
    let done = Box(false)
    webView.evaluateJavaScript(script) { value, _ in
        result.value = value
        done.value = true
    }
    _ = waitUntil(timeout: timeout) { done.value }
    return result.value
}

/// A imagem da página como ela está.
func snapshot(_ webView: WKWebView, timeout: TimeInterval = 10) -> UIImage? {
    let image = Box<UIImage?>(nil)
    let done = Box(false)
    webView.takeSnapshot(with: nil) { taken, _ in
        image.value = taken
        done.value = true
    }
    _ = waitUntil(timeout: timeout) { done.value }
    return image.value
}

/// O núcleo falso dos testes da ponte: guarda os comandos da página.
final class FakeLink: CoreLink {
    private(set) var sent: [String] = []

    func send(_ json: String) {
        sent.append(json)
    }
}
