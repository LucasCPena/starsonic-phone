import UIKit

/// Quem abre os links que o núcleo deixa sair do app (o discador, o WhatsApp e o site do Sobre).
protocol URLOpening {
    func open(_ url: URL)
}

/// O do sistema (o UIApplication, na fila principal).
struct SystemURLOpener: URLOpening {
    func open(_ url: URL) {
        UIApplication.shared.open(url, options: [:], completionHandler: nil)
    }
}
