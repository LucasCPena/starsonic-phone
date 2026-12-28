import UIKit

/// O app do iPhone (spec do iPhone, 6.1): o ciclo de vida por cenas (o UIScene, que o SDK do iOS 27 exige). O núcleo é
/// do app (uma vez por processo); a página é da cena (SceneDelegate).
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    /// true só quando o caminho do app de verdade rodou; com o XCTest, false.
    private(set) var didStartTheApp = false

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        if !AppEnvironment.isRunningUnitTests {
            didStartTheApp = true
        }
        return true
    }

    func application(_ application: UIApplication, configurationForConnecting connectingSceneSession: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        UISceneConfiguration(name: "Default Configuration", sessionRole: connectingSceneSession.role)
    }
}
