import Foundation
import WebKit

/// O mínimo para compilar (vermelho): 404 para tudo.
final class AppSchemeHandler: NSObject, WKURLSchemeHandler {
    static let scheme = "starsonic-app"
    static let host = "app"

    init(root: URL) {
        super.init()
    }

    func fileURL(for url: URL) -> URL? { nil }

    static func mimeType(forExtension pathExtension: String) -> String { "application/octet-stream" }

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        if let url = urlSchemeTask.request.url,
           let notFound = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil) {
            urlSchemeTask.didReceive(notFound)
        }
        urlSchemeTask.didFinish()
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {}
}
