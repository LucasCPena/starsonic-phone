import UIKit
import WebKit

/// Quem leva os comandos da página ao núcleo: o CoreHost (os testes da ponte passam um falso).
protocol CoreLink: AnyObject {
    func send(_ json: String)
}

extension CoreHost: CoreLink {}

/// A página da cena (spec do iPhone, 6.1 e 16.4): a windows/ui num WKWebView, pelo `starsonic-app://app`, com a ponte
/// do BridgeScript.
/// - A abertura: a SplashView fica por cima, e o WKWebView escondido (`alpha` 0), até a página pôr o `body[data-pronto]`.
/// - O processo da página que o iOS mata em segundo plano: o logo volta por cima, e a página carrega de novo. O `ready`
///   dela recebe o estado inteiro do núcleo.
/// - Só o `starsonic-app://app` no quadro principal: os links de fora vão pelo `openExternal` do núcleo.
/// - A área segura (o relógio e a ilha em cima, a barra de voltar ao início embaixo) vai para a página nas variáveis
///   `--safe-*` do `:root`, que o app.css do modo iPhone usa. Elas valeriam o `env(safe-area-inset-*)` com o
///   `viewport-fit=cover`, mas o WebKit do iOS 26 deixa o env em 0 (o bug 301108 do WebKit); o valor do UIKit vale sempre.
final class WebViewController: UIViewController, PageSink, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
    private(set) var webView: WKWebView!
    private(set) var splash: SplashView!
    private(set) var isReady = false
    var onReady: (() -> Void)?
    /// O pronto chegou, e a área segura está indo para a página antes de o logo sair.
    private var revealing = false

    private let link: CoreLink?
    private let uiRoot: URL

    init(link: CoreLink?, uiRoot: URL = Bundle.main.url(forResource: "ui", withExtension: nil)!) {
        self.link = link
        self.uiRoot = uiRoot
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) não é usado")
    }

    override func loadView() {
        let container = UIView()
        container.backgroundColor = UIColor(named: "FundoAbertura")

        let configuration = WKWebViewConfiguration()
        configuration.setURLSchemeHandler(AppSchemeHandler(root: uiRoot), forURLScheme: AppSchemeHandler.scheme)
        let contentController = configuration.userContentController
        contentController.addUserScript(WKUserScript(source: BridgeScript.source, injectionTime: .atDocumentStart,
                                                     forMainFrameOnly: true))
        // O WKUserContentController segura os tratadores: o intermediário fraco evita o ciclo com esta tela.
        let handler = WeakScriptMessageHandler(self)
        contentController.add(handler, name: BridgeScript.messageHandler)
        contentController.add(handler, name: BridgeScript.readyHandler)

        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = false
        webView.allowsLinkPreview = false
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.alpha = 0
        #if DEBUG
        if #available(iOS 16.4, *) {
            // O Safari do Mac inspeciona a página (só no Debug).
            webView.isInspectable = true
        }
        #endif

        let splash = SplashView(frame: .zero)
        for subview in [webView, splash] as [UIView] {
            subview.translatesAutoresizingMaskIntoConstraints = false
            container.addSubview(subview)
            NSLayoutConstraint.activate([
                subview.leadingAnchor.constraint(equalTo: container.leadingAnchor),
                subview.trailingAnchor.constraint(equalTo: container.trailingAnchor),
                subview.topAnchor.constraint(equalTo: container.topAnchor),
                subview.bottomAnchor.constraint(equalTo: container.bottomAnchor),
            ])
        }
        self.webView = webView
        self.splash = splash
        view = container
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        loadThePage()
    }

    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .portrait }

    override func viewSafeAreaInsetsDidChange() {
        super.viewSafeAreaInsetsDidChange()
        applySafeArea()
    }

    /// A área segura de agora nas variáveis `--safe-*` do `:root` da página (o estilo do elemento, que vale mais que o
    /// `env(...)` do app.css). Depois, o `then`, também quando a página não respondeu.
    private func applySafeArea(then completion: (() -> Void)? = nil) {
        guard isViewLoaded, let webView = webView else {
            completion?()
            return
        }
        let insets = view.safeAreaInsets
        let script = "(() => { const estilo = document.documentElement.style;"
            + " estilo.setProperty('--safe-top', '\(insets.top)px');"
            + " estilo.setProperty('--safe-right', '\(insets.right)px');"
            + " estilo.setProperty('--safe-bottom', '\(insets.bottom)px');"
            + " estilo.setProperty('--safe-left', '\(insets.left)px'); return true; })()"
        webView.evaluateJavaScript(script) { _, _ in
            completion?()
        }
    }

    private func loadThePage() {
        guard let address = URL(string: "\(AppSchemeHandler.scheme)://\(AppSchemeHandler.host)/index.html") else { return }
        webView.load(URLRequest(url: address))
    }

    // MARK: - PageSink

    /// Uma mensagem do núcleo para a página, como texto. A página ainda carregando perde a mensagem: o `ready` dela
    /// traz o estado inteiro.
    func deliver(_ json: String) {
        guard isViewLoaded, let webView = webView else { return }
        webView.callAsyncJavaScript("window.__starsonicRecebe && window.__starsonicRecebe(m)", arguments: ["m": json],
                                    in: nil, in: .page, completionHandler: { _ in })
    }

    // MARK: - WKScriptMessageHandler

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        // Só o quadro principal fala com o núcleo (o script da ponte nem roda nos outros).
        guard message.frameInfo.isMainFrame else { return }
        switch message.name {
        case BridgeScript.messageHandler:
            guard let text = message.body as? String else { return }
            link?.send(text)
        case BridgeScript.readyHandler:
            becomeReady()
        default:
            break
        }
    }

    /// O pronto da página: a área segura vai antes, e só então o logo sai (a página nunca aparece sem ela).
    private func becomeReady() {
        guard !isReady, !revealing else { return }
        revealing = true
        applySafeArea { [weak self] in
            guard let self = self, self.revealing else { return }
            self.revealing = false
            self.isReady = true
            self.splash.isHidden = true
            self.webView.alpha = 1
            self.onReady?()
        }
    }

    // MARK: - WKNavigationDelegate

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        // Os quadros internos seguem o CSP da página. No principal (ou numa janela nova), só o endereço do app.
        if let frame = navigationAction.targetFrame, !frame.isMainFrame {
            decisionHandler(.allow)
            return
        }
        let url = navigationAction.request.url
        let ofTheApp = url?.scheme?.lowercased() == AppSchemeHandler.scheme && url?.host?.lowercased() == AppSchemeHandler.host
        decisionHandler(ofTheApp ? .allow : .cancel)
    }

    /// O processo da página morreu (o iOS o mata em segundo plano): o logo volta por cima, e a página carrega de novo.
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        applySafeArea()
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        isReady = false
        revealing = false
        splash.isHidden = false
        webView.alpha = 0
        loadThePage()
    }

    // MARK: - WKUIDelegate

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        nil
    }
}

/// Repassa as mensagens da página à tela, sem segurá-la.
private final class WeakScriptMessageHandler: NSObject, WKScriptMessageHandler {
    private weak var target: WKScriptMessageHandler?

    init(_ target: WKScriptMessageHandler) {
        self.target = target
        super.init()
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(userContentController, didReceive: message)
    }
}
