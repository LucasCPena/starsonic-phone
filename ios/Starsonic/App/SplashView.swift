import UIKit

/// A abertura do app: o símbolo da marca (LogoAbertura) no meio, sobre o FundoAbertura (o #070B18 da abertura do
/// Android). É o mesmo desenho da tela de abertura do iOS (o UILaunchScreen do Info.plist): o app passa da abertura do
/// sistema para esta sem mudar nada na tela, e ela fica por cima da página até a interface ficar pronta.
final class SplashView: UIView {
    let logo = UIImageView(image: UIImage(named: "LogoAbertura"))

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = UIColor(named: "FundoAbertura")
        logo.translatesAutoresizingMaskIntoConstraints = false
        logo.contentMode = .center
        addSubview(logo)
        NSLayoutConstraint.activate([
            logo.centerXAnchor.constraint(equalTo: centerXAnchor),
            logo.centerYAnchor.constraint(equalTo: centerYAnchor),
        ])
        isAccessibilityElement = true
        accessibilityLabel = "Starsonic Phone"
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) não é usado")
    }
}
