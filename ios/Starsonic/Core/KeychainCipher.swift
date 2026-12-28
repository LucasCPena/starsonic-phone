import Foundation
import Security

/// A leitura de um item do Keychain.
enum KeychainRead {
    case found(Data)
    case notFound
    case failed(OSStatus)
}

/// O pedaço do Keychain que o cifrador usa (os testes trocam por um falso).
protocol KeychainStore {
    func read(service: String, account: String) -> KeychainRead
    func add(service: String, account: String, data: Data) -> OSStatus
}

/// O mínimo para compilar (vermelho).
struct SystemKeychain: KeychainStore {
    func read(service: String, account: String) -> KeychainRead { .notFound }
    func add(service: String, account: String, data: Data) -> OSStatus { errSecUnimplemented }
}

/// O mínimo para compilar (vermelho): nada cifra.
final class KeychainCipher: NSObject, SSCipher {
    static let defaultService = "br.com.starsonic.phone.cifrador"

    init(service: String = KeychainCipher.defaultService, account: String = "chave",
         store: KeychainStore = SystemKeychain()) {
        super.init()
    }

    func protect(_ text: String) -> String? { nil }
    func unprotect(_ sealed: String) -> String? { nil }
}
