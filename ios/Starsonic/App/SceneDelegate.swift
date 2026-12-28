import UIKit

/// A cena (a janela) do app: a página (WebViewController), ligada ao núcleo do app, e a frente. Cada cena que conecta
/// ganha uma página nova, que pede o estado com o `ready`; o iOS pode desconectar a cena em segundo plano, e ela volta
/// sem derrubar o registro (o núcleo é do app). Com o XCTest, uma tela em branco: os testes montam as telas deles.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    private var coreHost: CoreHost? {
        (UIApplication.shared.delegate as? AppDelegate)?.coreHost
    }

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession,
               options connectionOptions: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        if AppEnvironment.isRunningUnitTests {
            window.rootViewController = UIViewController()
        } else {
            let host = coreHost
            let page = WebViewController(link: host)
            host?.page = page
            window.rootViewController = page
        }
        window.makeKeyAndVisible()
        self.window = window
    }

    /// A cena foi para o segundo plano (o iOS pode suspender o app): a volta pede ao núcleo um registro novo.
    private var wasInBackground = false

    func sceneDidEnterBackground(_ scene: UIScene) {
        wasInBackground = true
    }

    func sceneWillEnterForeground(_ scene: UIScene) {
        guard wasInBackground else { return }
        wasInBackground = false
        coreHost?.returnToForeground()
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        coreHost?.setInFront(true)
    }

    func sceneWillResignActive(_ scene: UIScene) {
        coreHost?.setInFront(false)
    }
}
