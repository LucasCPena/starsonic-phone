import Foundation

/// Quem mostra o que o núcleo manda à interface (o WebViewController da cena). Sempre na fila principal.
protocol PageSink: AnyObject {
    func deliver(_ json: String)
}

/// O mínimo para compilar (vermelho): repassa o erro do SSCore.
final class CoreHost: NSObject, SSCoreDelegate {
    weak var page: PageSink?
    let core: SSCore
    private let relay: Relay

    init(dataFolder: URL, profile: String, version: String, deviceName: String, nullAudio: Bool,
         cipher: SSCipher, opener: URLOpening) throws {
        let relay = Relay()
        self.relay = relay
        core = try SSCore(dataFolder: dataFolder.path, profile: profile, version: version, deviceName: deviceName,
                          nullAudio: nullAudio, cipher: cipher, delegate: relay)
        super.init()
    }

    static func builtInProfile() -> String { "" }

    func send(_ json: String) {}
    func start() {}
    func shutdown() {}
    func setInFront(_ inFront: Bool) {}
    func setNetworkPathUsable(_ usable: Bool) {}
    func coreDidPost(_ json: String) {}
    func coreOpenURL(_ url: String) {}

    private final class Relay: NSObject, SSCoreDelegate {
        func coreDidPost(_ json: String) {}
        func coreOpenURL(_ url: String) {}
    }
}
