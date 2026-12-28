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
        let controller = WebViewController(link: host)
        host.page = controller
        window = TestWindow.show(controller)

        XCTAssertTrue(waitUntil(timeout: 30) { controller.isReady }, "a página não ficou pronta")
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
}
