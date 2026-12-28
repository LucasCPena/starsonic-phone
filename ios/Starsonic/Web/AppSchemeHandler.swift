import Foundation
import WebKit

/// A interface (a windows/ui montada na pasta ui/ do pacote) pelo endereço `starsonic-app://app` (spec do iPhone, 6.1),
/// a origem que o servidor do chat 0.6.0 já aceita. Só os arquivos da pasta da interface: um caminho que sai dela
/// (`..`, também como `%2e%2e`), outro host ou um arquivo que não existe dá 404. O app nunca serve o Info.plist, o
/// perfil.ini ou outro arquivo do pacote. A resposta vem inteira, dentro do `start`.
final class AppSchemeHandler: NSObject, WKURLSchemeHandler {
    static let scheme = "starsonic-app"
    static let host = "app"

    private let root: URL

    init(root: URL) {
        self.root = root.standardizedFileURL
        super.init()
    }

    /// O arquivo da interface para o endereço, ou nil (outro esquema, outro host, ou um caminho que, decodificado e
    /// padronizado, sai da pasta). O `/` vale o `/index.html`.
    func fileURL(for url: URL) -> URL? {
        guard url.scheme?.lowercased() == Self.scheme, url.host?.lowercased() == Self.host else { return nil }
        // O `path` do URL já vem decodificado: o `%2e%2e` chega aqui como `..`.
        var path = url.path
        if path.isEmpty || path == "/" { path = "/index.html" }
        let relative = String(path.drop(while: { $0 == "/" }))
        let candidate = root.appendingPathComponent(relative).standardizedFileURL
        let rootPath = root.path.hasSuffix("/") ? root.path : root.path + "/"
        guard candidate.path.hasPrefix(rootPath) else { return nil }
        return candidate
    }

    static func mimeType(forExtension pathExtension: String) -> String {
        switch pathExtension.lowercased() {
        case "html": return "text/html; charset=utf-8"
        case "js": return "text/javascript; charset=utf-8"
        case "css": return "text/css; charset=utf-8"
        case "json": return "application/json"
        case "txt": return "text/plain; charset=utf-8"
        case "svg": return "image/svg+xml"
        case "png": return "image/png"
        case "woff2": return "font/woff2"
        case "wav": return "audio/wav"
        case "ico": return "image/x-icon"
        default: return "application/octet-stream"
        }
    }

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let url = urlSchemeTask.request.url else {
            urlSchemeTask.didFailWithError(URLError(.badURL))
            return
        }
        // Uma pasta (ou o que não abre) também é 404.
        guard let file = fileURL(for: url), let data = try? Data(contentsOf: file) else {
            let notFound = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1",
                                           headerFields: ["Content-Length": "0", "Cache-Control": "no-store"])
            if let notFound = notFound { urlSchemeTask.didReceive(notFound) }
            urlSchemeTask.didFinish()
            return
        }
        let headers = [
            "Content-Type": Self.mimeType(forExtension: file.pathExtension),
            "Content-Length": String(data.count),
            "Cache-Control": "no-store",
        ]
        guard let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers) else {
            urlSchemeTask.didFailWithError(URLError(.cannotParseResponse))
            return
        }
        urlSchemeTask.didReceive(response)
        urlSchemeTask.didReceive(data)
        urlSchemeTask.didFinish()
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {
        // A resposta vem inteira dentro do start: não há nada em andamento para parar.
    }
}
