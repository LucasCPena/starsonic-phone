import Foundation
import Security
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
