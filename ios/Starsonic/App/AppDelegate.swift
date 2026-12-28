import UIKit

/// O app do iPhone (spec do iPhone, 6.1): o ciclo de vida por cenas (o UIScene, que o SDK do iOS 27 exige). O núcleo é
/// do app (uma vez por processo, aqui); a página é da cena (SceneDelegate).
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    /// true só quando o caminho do app de verdade rodou; com o XCTest, false.
    private(set) var didStartTheApp = false
    /// O núcleo do app (nil com o XCTest: cada teste sobe e desce o dele).
    private(set) var coreHost: CoreHost?
    /// O caminho de rede do sistema, para o núcleo.
    private var networkWatcher: NetworkWatcher?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        if !AppEnvironment.isRunningUnitTests {
            startTheCore()
            didStartTheApp = true
        }
        return true
    }

    func application(_ application: UIApplication, configurationForConnecting connectingSceneSession: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        UISceneConfiguration(name: "Default Configuration", sessionRole: connectingSceneSession.role)
    }

    func applicationWillTerminate(_ application: UIApplication) {
        coreHost?.shutdown()
    }

    /// A pasta de dados, o cifrador, o núcleo, o start e o monitor de rede. Uma falha da pasta ou do perfil embutido só acontece num build
    /// quebrado (o teste do perfil a pega antes): o app para com o motivo.
    private func startTheCore() {
        let folder: URL
        do {
            folder = try DataFolder.prepare()
        } catch {
            fatalError("a pasta de dados nao abriu: \(error)")
        }
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"
        let host: CoreHost
        do {
            host = try CoreHost(dataFolder: folder, profile: CoreHost.builtInProfile(), version: version,
                                deviceName: UIDevice.current.name, nullAudio: false, cipher: KeychainCipher(),
                                opener: SystemURLOpener())
        } catch {
            fatalError("o nucleo nao abriu: \(error.localizedDescription)")
        }
        host.start()
        let watcher = NetworkWatcher { usable in
            host.setNetworkPathUsable(usable)
        }
        watcher.start()
        networkWatcher = watcher
        // A proteção que a pasta tem de verdade, para o teste no aparelho (docs/teste-manual-ios.md).
        let attributes = try? FileManager.default.attributesOfItem(atPath: folder.path)
        let protection = (attributes?[.protectionKey] as? FileProtectionType)?.rawValue ?? "nenhuma"
        host.core.log("dados: protecao \(protection)")
        coreHost = host
    }
}
