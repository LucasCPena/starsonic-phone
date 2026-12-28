import Foundation

/// Quem mostra o que o núcleo manda à interface (o WebViewController da cena). Sempre na fila principal.
protocol PageSink: AnyObject {
    func deliver(_ json: String)
}

/// O núcleo do app (um por processo, criado pelo AppDelegate): o SSCore, com o que ele manda passado para a fila
/// principal, para a página da cena (`page`) e para quem abre os links (`opener`).
final class CoreHost: NSObject, SSCoreDelegate {
    weak var page: PageSink?
    let core: SSCore
    private let opener: URLOpening
    /// O delegado que o SSCore guarda (fraco): ele existe antes do CoreHost, que só fica pronto depois do SSCore.
    private let relay: Relay

    init(dataFolder: URL, profile: String, version: String, deviceName: String, nullAudio: Bool,
         cipher: SSCipher, opener: URLOpening) throws {
        let relay = Relay()
        self.relay = relay
        self.opener = opener
        core = try SSCore(dataFolder: dataFolder.path, profile: profile, version: version, deviceName: deviceName,
                          nullAudio: nullAudio, cipher: cipher, delegate: relay)
        super.init()
        relay.host = self
    }

    /// O perfil embutido (o branding/perfil.ini no pacote do app). Sem ele, o build está quebrado.
    static func builtInProfile() -> String {
        guard let url = Bundle.main.url(forResource: "perfil", withExtension: "ini"),
              let text = try? String(contentsOf: url, encoding: .utf8) else {
            fatalError("o perfil.ini nao esta no pacote do app")
        }
        return text
    }

    /// Um comando da interface (o JSON do protocolo).
    func send(_ json: String) {
        core.handleCommand(json)
    }

    func start() {
        core.start()
    }

    func shutdown() {
        core.shutdown()
    }

    func setInFront(_ inFront: Bool) {
        core.setInFront(inFront)
    }

    func setNetworkPathUsable(_ usable: Bool) {
        core.setNetworkPathUsable(usable)
    }

    /// O app que volta do segundo plano: sem ligação, o núcleo refaz os transportes e registra de novo (o iOS pode ter
    /// deixado o socket do motor sem uso enquanto o app dormia).
    func returnToForeground() {
        core.returnToForeground()
    }

    func coreDidPost(_ json: String) {
        DispatchQueue.main.async { [weak self] in
            self?.page?.deliver(json)
        }
    }

    func coreOpenURL(_ url: String) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            guard let link = URL(string: url) else {
                self.core.log("openUrl: endereco que nao le, fora")
                return
            }
            self.opener.open(link)
        }
    }

    /// Repassa ao CoreHost (fraco) o que o SSCore manda.
    private final class Relay: NSObject, SSCoreDelegate {
        weak var host: CoreHost?

        func coreDidPost(_ json: String) {
            host?.coreDidPost(json)
        }

        func coreOpenURL(_ url: String) {
            host?.coreOpenURL(url)
        }
    }
}
