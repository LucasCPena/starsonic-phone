import UIKit
import WebKit

/// Quem leva os comandos da página ao núcleo: o CoreHost (os testes da ponte passam um falso).
protocol CoreLink: AnyObject {
    func send(_ json: String)
}

extension CoreHost: CoreLink {}

/// O mínimo para compilar (vermelho): as vistas existem, e nada carrega.
final class WebViewController: UIViewController, PageSink, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
    private(set) var webView: WKWebView!
    private(set) var splash: SplashView!
    private(set) var isReady = false
    var onReady: (() -> Void)?

    init(link: CoreLink?, uiRoot: URL = Bundle.main.url(forResource: "ui", withExtension: nil)!) {
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) não é usado")
    }

    override func loadView() {
        let container = UIView()
        let webView = WKWebView(frame: .zero)
        webView.alpha = 0
        let splash = SplashView(frame: .zero)
        container.addSubview(webView)
        container.addSubview(splash)
        self.webView = webView
        self.splash = splash
        view = container
    }

    func deliver(_ json: String) {}

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {}

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {}
}
