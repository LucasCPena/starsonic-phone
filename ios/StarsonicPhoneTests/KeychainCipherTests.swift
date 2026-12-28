import Foundation
import Security
import XCTest
@testable import StarsonicPhone

/// O cifrador das senhas, com o Keychain do simulador (um serviço próprio por teste) e com um Keychain falso.
final class KeychainCipherTests: XCTestCase {
    private var service = ""

    override func setUp() {
        super.setUp()
        service = testKeychainService()
    }

    override func tearDown() {
        deleteKeychainService(service)
        super.tearDown()
    }

    func testATextComesBackAfterSealing() throws {
        let cipher = KeychainCipher(service: service)
        let sealed = try XCTUnwrap(cipher.protect("senha-de-teste"))
        XCTAssertNotEqual(sealed, "senha-de-teste")
        XCTAssertEqual(cipher.unprotect(sealed), "senha-de-teste")
    }

    func testSealingTwiceGivesDifferentTexts() throws {
        let cipher = KeychainCipher(service: service)
        let first = try XCTUnwrap(cipher.protect("senha-de-teste"))
        let second = try XCTUnwrap(cipher.protect("senha-de-teste"))
        XCTAssertNotEqual(first, second)
    }

    func testABrokenTextDoesNotOpen() throws {
        let cipher = KeychainCipher(service: service)
        // A chave existe e sela: o que falha abaixo é o texto, não o cifrador.
        XCTAssertNotNil(cipher.protect("senha-de-teste"))
        XCTAssertNil(cipher.unprotect("xyz"))
        var bytes = [UInt8](repeating: 0, count: 40)
        XCTAssertEqual(SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes), errSecSuccess)
        XCTAssertNil(cipher.unprotect(Data(bytes).base64EncodedString()))
    }

    func testTheKeyStaysInTheKeychainForAnotherInstance() throws {
        let sealed = try XCTUnwrap(KeychainCipher(service: service).protect("senha-de-teste"))
        XCTAssertEqual(KeychainCipher(service: service).unprotect(sealed), "senha-de-teste")
    }

    func testTheKeyIsOnlyForThisDeviceAfterTheFirstUnlock() throws {
        XCTAssertNotNil(KeychainCipher(service: service).protect("senha-de-teste"))
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: "chave",
            kSecReturnAttributes as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        XCTAssertEqual(SecItemCopyMatching(query as CFDictionary, &item), errSecSuccess)
        let attributes = try XCTUnwrap(item as? [String: Any])
        XCTAssertEqual(attributes[kSecAttrAccessible as String] as? String,
                       kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
        XCTAssertNotEqual(attributes[kSecAttrSynchronizable as String] as? Bool, true)
    }

    /// Review Focus 1: o Keychain que não abre (o iPhone ainda trancado depois de ligar) nunca cria outra chave.
    func testALockedKeychainNeverCreatesAnotherKey() {
        let locked = FakeKeychainStore(reading: .failed(errSecInteractionNotAllowed))
        let cipher = KeychainCipher(service: service, store: locked)
        XCTAssertNil(cipher.protect("senha-de-teste"))
        XCTAssertNil(cipher.unprotect("qualquer"))
        XCTAssertEqual(locked.addCount, 0)

        let empty = FakeKeychainStore(reading: .notFound)
        let fresh = KeychainCipher(service: service, store: empty)
        XCTAssertNotNil(fresh.protect("senha-de-teste"))
        XCTAssertNotNil(fresh.protect("outra-senha"))
        XCTAssertEqual(empty.addCount, 1)
    }
}

/// Um Keychain que sempre lê a mesma coisa e conta os `add`.
final class FakeKeychainStore: KeychainStore {
    private let reading: KeychainRead
    private(set) var addCount = 0

    init(reading: KeychainRead) {
        self.reading = reading
    }

    func read(service: String, account: String) -> KeychainRead {
        reading
    }

    func add(service: String, account: String, data: Data) -> OSStatus {
        addCount += 1
        return errSecSuccess
    }
}
