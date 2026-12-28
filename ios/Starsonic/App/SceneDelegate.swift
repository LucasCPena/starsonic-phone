import UIKit

/// A cena (a janela) do app. Com o XCTest, uma tela em branco: os testes montam as telas deles.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession,
               options connectionOptions: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        window.rootViewController = AppEnvironment.isRunningUnitTests ? UIViewController() : SplashViewController()
        window.makeKeyAndVisible()
        self.window = window
    }
}

/// A tela da abertura, só em pé.
final class SplashViewController: UIViewController {
    override func loadView() {
        view = SplashView(frame: .zero)
    }

    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .portrait }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
}
