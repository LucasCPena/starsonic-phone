import Foundation
import XCTest
@testable import StarsonicPhone

/// O núcleo dentro do app: o perfil embutido, o estado do iPhone, o link do suporte e a frente. Cada teste sobe o
/// núcleo dele e o desce no tearDown (o laço da libre é um por processo).
final class CoreHostTests: XCTestCase {
    private var folder: TempFolder?
    private var service = ""
    private var host: CoreHost?
    private let page = RecordingPage()
    private let opener = RecordingOpener()

    override func setUpWithError() throws {
        try super.setUpWithError()
        folder = try TempFolder()
        service = testKeychainService()
    }

    override func tearDown() {
        host?.shutdown()
        host = nil
        deleteKeychainService(service)
        folder = nil
        super.tearDown()
    }

    private func makeHost() throws -> CoreHost {
        let folder = try XCTUnwrap(self.folder)
        let host = try CoreHost(dataFolder: folder.url, profile: CoreHost.builtInProfile(), version: "1.0.0",
                                deviceName: "iPhone", nullAudio: true, cipher: KeychainCipher(service: service),
                                opener: opener)
        host.page = page
        self.host = host
        return host
    }

    func testTheBuiltInProfileOpensTheCore() {
        XCTAssertNoThrow(try makeHost())
    }

    func testReadyAnswersWithTheIphoneState() throws {
        let host = try makeHost()
        host.start()
        host.send(#"{"v":1,"cmd":"ready"}"#)
        XCTAssertTrue(waitUntil(timeout: 10) {
            self.page.states().contains { $0["plataforma"] as? String == "ios" && $0["tela"] as? String == "entrar" }
        })
    }

    func testTheSupportLinkGoesToTheDialer() throws {
        let host = try makeHost()
        host.start()
        host.send(#"{"v":1,"cmd":"openExternal","url":"tel:+551150603000"}"#)
        XCTAssertTrue(waitUntil(timeout: 5) { self.opener.urls.map(\.absoluteString).contains("tel:+551150603000") })
    }

    func testBeingInFrontReachesThePage() throws {
        let host = try makeHost()
        host.start()
        host.setInFront(true)
        XCTAssertTrue(waitUntil(timeout: 5) { self.page.messages.contains(#"{"v":1,"type":"janela","frente":true}"#) })
    }
}
