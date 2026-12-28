import Foundation
import WebKit
import XCTest
@testable import StarsonicPhone

/// O endereço starsonic-app://app: os arquivos da pasta da interface, com o tipo de cada um, e o 404 para o resto
/// (Review Focus 4). A pasta é temporária, com o segredo.txt um nível acima dela. Cada 404 tem ao lado um controle que
/// dá 200 (um tratador que só responde 404 não passa).
final class AppSchemeHandlerTests: XCTestCase {
    private var folder: TempFolder?
    private var root: URL?

    override func setUpWithError() throws {
        try super.setUpWithError()
        let folder = try TempFolder()
        let root = folder.url.appendingPathComponent("ui", isDirectory: true)
        try FileManager.default.createDirectory(at: root.appendingPathComponent("assets", isDirectory: true),
                                                withIntermediateDirectories: true)
        try Data("<!doctype html><p>a interface</p>".utf8).write(to: root.appendingPathComponent("index.html"))
        try Data("console.log('app');".utf8).write(to: root.appendingPathComponent("app.js"))
        try Data("body { margin: 0; }".utf8).write(to: root.appendingPathComponent("estilo.css"))
        try Data([0x77, 0x4F, 0x46, 0x32, 0x00, 0x01]).write(to: root.appendingPathComponent("fonte.woff2"))
        try Data("RIFF....WAVE".utf8).write(to: root.appendingPathComponent("toque.wav"))
        try Data("as licencas".utf8).write(to: root.appendingPathComponent("assets/licencas-ios.txt"))
        try Data("SEGREDO-DE-TESTE".utf8).write(to: folder.url.appendingPathComponent("segredo.txt"))
        self.folder = folder
        self.root = root
    }

    override func tearDown() {
        folder = nil
        root = nil
        super.tearDown()
    }

    private func request(_ address: String) throws -> FakeSchemeTask {
        let handler = AppSchemeHandler(root: try XCTUnwrap(root))
        let task = FakeSchemeTask(url: try XCTUnwrap(URL(string: address)))
        handler.webView(WKWebView(frame: .zero), start: task)
        XCTAssertTrue(task.finished, "a resposta de \(address) não terminou dentro do start")
        return task
    }

    func testTheRootServesIndexHtml() throws {
        let task = try request("starsonic-app://app/")
        XCTAssertEqual(task.status, 200)
        XCTAssertEqual(task.header("Content-Type"), "text/html; charset=utf-8")
        XCTAssertEqual(task.header("Cache-Control"), "no-store")
        let index = try Data(contentsOf: try XCTUnwrap(root).appendingPathComponent("index.html"))
        XCTAssertEqual(task.body, index)
        XCTAssertEqual(task.header("Content-Length"), String(index.count))
    }

    func testEachFileTypeHasItsMimeType() throws {
        let expected = [
            "app.js": "text/javascript; charset=utf-8",
            "estilo.css": "text/css; charset=utf-8",
            "fonte.woff2": "font/woff2",
            "toque.wav": "audio/wav",
            "assets/licencas-ios.txt": "text/plain; charset=utf-8",
        ]
        for (path, type) in expected {
            let task = try request("starsonic-app://app/\(path)")
            XCTAssertEqual(task.status, 200, path)
            XCTAssertEqual(task.header("Content-Type"), type, path)
        }
        XCTAssertEqual(AppSchemeHandler.mimeType(forExtension: "json"), "application/json")
        XCTAssertEqual(AppSchemeHandler.mimeType(forExtension: "svg"), "image/svg+xml")
        XCTAssertEqual(AppSchemeHandler.mimeType(forExtension: "png"), "image/png")
        XCTAssertEqual(AppSchemeHandler.mimeType(forExtension: "ico"), "image/x-icon")
        XCTAssertEqual(AppSchemeHandler.mimeType(forExtension: "plist"), "application/octet-stream")
    }

    func testAMissingFileIs404() throws {
        XCTAssertEqual(try request("starsonic-app://app/app.js").status, 200)
        let missing = try request("starsonic-app://app/nao-existe.js")
        XCTAssertEqual(missing.status, 404)
        XCTAssertTrue(missing.body.isEmpty)
        XCTAssertEqual(try request("starsonic-app://app/assets/").status, 404)
    }

    func testPathsOutsideTheUIFolderAre404() throws {
        XCTAssertEqual(try request("starsonic-app://app/assets/licencas-ios.txt").status, 200)
        for address in ["starsonic-app://app/../segredo.txt", "starsonic-app://app/%2e%2e/segredo.txt",
                        "starsonic-app://app/assets/../../segredo.txt"] {
            let task = try request(address)
            XCTAssertEqual(task.status, 404, address)
            XCTAssertFalse(String(decoding: task.body, as: UTF8.self).contains("SEGREDO"), address)
            XCTAssertNil(AppSchemeHandler(root: try XCTUnwrap(root)).fileURL(for: try XCTUnwrap(URL(string: address))),
                         address)
        }
    }

    func testAnotherHostIs404() throws {
        XCTAssertEqual(try request("starsonic-app://app/index.html").status, 200)
        XCTAssertEqual(try request("starsonic-app://outro/index.html").status, 404)
    }
}

/// Uma tarefa do esquema que guarda a resposta, os bytes e o fim.
final class FakeSchemeTask: NSObject, WKURLSchemeTask {
    let request: URLRequest
    private(set) var response: URLResponse?
    private(set) var body = Data()
    private(set) var finished = false

    init(url: URL) {
        request = URLRequest(url: url)
        super.init()
    }

    var status: Int? { (response as? HTTPURLResponse)?.statusCode }

    func header(_ name: String) -> String? {
        (response as? HTTPURLResponse)?.value(forHTTPHeaderField: name)
    }

    func didReceive(_ response: URLResponse) {
        self.response = response
    }

    func didReceive(_ data: Data) {
        body.append(data)
    }

    func didFinish() {
        finished = true
    }

    func didFailWithError(_ error: Error) {
        finished = true
    }
}
