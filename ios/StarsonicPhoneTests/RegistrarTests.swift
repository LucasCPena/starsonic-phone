import Foundation
import XCTest
@testable import StarsonicPhone

/// O Entrar de verdade, contra o registrador falso do build/ios/testar.sh (o ramal 2001, com a senha sorteada a cada
/// execução): o registro, a conta gravada que registra de novo sem a senha (Review Focus 5) e o Sair.
final class RegistrarTests: XCTestCase {
    private var folder: TempFolder?
    private var service = ""
    private var hosts: [CoreHost] = []

    override func setUpWithError() throws {
        try super.setUpWithError()
        folder = try TempFolder()
        service = testKeychainService()
    }

    override func tearDown() {
        for host in hosts { host.shutdown() }
        hosts = []
        deleteKeychainService(service)
        folder = nil
        super.tearDown()
    }

    private func makeHost(port: Int, page: RecordingPage) throws -> CoreHost {
        let folder = try XCTUnwrap(self.folder)
        let host = try CoreHost(dataFolder: folder.url, profile: testProfile(port: port), version: "1.0.0",
                                deviceName: "iPhone", nullAudio: true, cipher: KeychainCipher(service: service),
                                opener: RecordingOpener())
        host.page = page
        hosts.append(host)
        return host
    }

    private func send(_ host: CoreHost, _ command: [String: Any]) throws {
        let data = try JSONSerialization.data(withJSONObject: command)
        host.send(try XCTUnwrap(String(data: data, encoding: .utf8)))
    }

    /// O start, o ready e o Entrar com o ramal 2001.
    private func logIn(_ host: CoreHost, password: String) throws {
        host.start()
        host.send(#"{"v":1,"cmd":"ready"}"#)
        try send(host, ["v": 1, "cmd": "login", "servidor": "127.0.0.1", "protocolo": "udp", "ramal": "2001",
                        "senha": password, "nome": ""])
    }

    private static func account(_ state: [String: Any]) -> [String: Any]? {
        state["conta"] as? [String: Any]
    }

    private static func connected(_ state: [String: Any]) -> Bool {
        account(state)?["status"] as? String == "conectado"
    }

    func testEntrarRegistersOnTheFakeRegistrar() throws {
        let registrar = try registrarEnvironment()
        let page = RecordingPage()
        try logIn(try makeHost(port: registrar.port, page: page), password: registrar.password)
        XCTAssertTrue(waitUntil(timeout: 15) { page.states().contains(where: Self.connected) })
    }

    func testTheSavedAccountRegistersAgainWithoutThePassword() throws {
        let registrar = try registrarEnvironment()
        let firstPage = RecordingPage()
        let first = try makeHost(port: registrar.port, page: firstPage)
        try logIn(first, password: registrar.password)
        XCTAssertTrue(waitUntil(timeout: 15) { firstPage.states().contains(where: Self.connected) })
        first.shutdown()

        let secondPage = RecordingPage()
        let second = try makeHost(port: registrar.port, page: secondPage)
        second.start()
        second.send(#"{"v":1,"cmd":"ready"}"#)
        XCTAssertTrue(waitUntil(timeout: 15) {
            secondPage.states().contains { state in
                Self.connected(state) && (state["entrar"] as? [String: Any])?["pedeSenha"] as? Bool == false
            }
        })
        let folder = try XCTUnwrap(self.folder)
        let accounts = try String(contentsOf: folder.url.appendingPathComponent("contas.json"), encoding: .utf8)
        XCTAssertFalse(accounts.contains(registrar.password), "a senha legível no contas.json")
    }

    func testReturningToTheForegroundRegistersAgain() throws {
        let registrar = try registrarEnvironment()
        let page = RecordingPage()
        let host = try makeHost(port: registrar.port, page: page)
        try logIn(host, password: registrar.password)
        XCTAssertTrue(waitUntil(timeout: 15) { page.states().contains(where: Self.connected) })
        host.returnToForeground()
        let diagnostics = URL(fileURLWithPath: host.core.diagnosticsPath)
        XCTAssertTrue(waitUntil(timeout: 10) {
            let text = (try? String(contentsOf: diagnostics, encoding: .utf8)) ?? ""
            return text.contains("rede: o app voltou para a frente; os transportes do motor sao refeitos")
        }, "a volta do segundo plano não chegou ao núcleo")
        XCTAssertTrue(waitUntil(timeout: 15) { page.states().last.map(Self.connected) ?? false })
    }

    func testSairGoesBackToEntrar() throws {
        let registrar = try registrarEnvironment()
        let page = RecordingPage()
        let host = try makeHost(port: registrar.port, page: page)
        try logIn(host, password: registrar.password)
        XCTAssertTrue(waitUntil(timeout: 15) { page.states().contains(where: Self.connected) })
        let id = try XCTUnwrap(page.states().compactMap { Self.account($0)?["id"] as? String }.last)
        try send(host, ["v": 1, "cmd": "removeAccount", "contaId": id])
        XCTAssertTrue(waitUntil(timeout: 10) {
            guard let last = page.states().last else { return false }
            return last["tela"] as? String == "entrar" && last["conta"] is NSNull
        })
    }
}
