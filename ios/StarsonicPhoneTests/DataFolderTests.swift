import Foundation
import XCTest
@testable import StarsonicPhone

/// A pasta de dados do núcleo: o nome e a proteção "até o primeiro desbloqueio".
final class DataFolderTests: XCTestCase {
    func testTheFolderIsStarsonicInsideApplicationSupport() throws {
        let base = try TempFolder()
        let folder = try DataFolder.prepare(base: base.url)
        XCTAssertEqual(folder.lastPathComponent, "Starsonic")
        XCTAssertEqual(folder.deletingLastPathComponent().standardizedFileURL.path, base.url.standardizedFileURL.path)
        var isDirectory: ObjCBool = false
        XCTAssertTrue(FileManager.default.fileExists(atPath: folder.path, isDirectory: &isDirectory))
        XCTAssertTrue(isDirectory.boolValue)
    }

    func testTheFolderAsksForProtectionUntilTheFirstUnlock() throws {
        let base = try TempFolder()
        let spy = SpyFileManager()
        _ = try DataFolder.prepare(fileManager: spy, base: base.url)
        XCTAssertEqual(spy.createdAttributes?[.protectionKey] as? FileProtectionType,
                       .completeUntilFirstUserAuthentication)
    }
}

/// Um FileManager que guarda os atributos do createDirectory.
final class SpyFileManager: FileManager {
    private(set) var createdAttributes: [FileAttributeKey: Any]?

    override func createDirectory(at url: URL, withIntermediateDirectories createIntermediates: Bool,
                                  attributes: [FileAttributeKey: Any]?) throws {
        createdAttributes = attributes
        try super.createDirectory(at: url, withIntermediateDirectories: createIntermediates, attributes: attributes)
    }
}
