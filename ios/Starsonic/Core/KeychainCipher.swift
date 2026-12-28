import CryptoKit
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

/// O Keychain do sistema: uma senha genérica (kSecClassGenericPassword), que abre depois do primeiro desbloqueio, só
/// neste aparelho, e não vai para outro iPhone por backup nem pelo iCloud (sem o kSecAttrSynchronizable).
struct SystemKeychain: KeychainStore {
    func read(service: String, account: String) -> KeychainRead {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        switch status {
        case errSecSuccess:
            guard let data = item as? Data else { return .failed(errSecDecode) }
            return .found(data)
        case errSecItemNotFound:
            return .notFound
        default:
            return .failed(status)
        }
    }

    func add(service: String, account: String, data: Data) -> OSStatus {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]
        return SecItemAdd(query as CFDictionary, nil)
    }
}

/// O cifrador das senhas do núcleo (spec do iPhone, 6.4): AES-GCM de 256 bits (o CryptoKit), com a chave no Keychain.
/// O texto cifrado é o base64 do `combined` (o nonce de 12 bytes, o texto e a marca de 16 bytes).
///
/// A chave só nasce quando o Keychain diz que não há chave (`errSecItemNotFound`). Qualquer outro erro (o iPhone ainda
/// trancado depois de ligar, por exemplo) devolve nil, sem criar outra: uma chave nova deixaria as senhas guardadas
/// ilegíveis para sempre. Com o Keychain trancado, o app pede a senha de novo; depois do desbloqueio, a guardada volta
/// a abrir.
final class KeychainCipher: NSObject, SSCipher {
    static let defaultService = "br.com.starsonic.phone.cifrador"

    private let service: String
    private let account: String
    private let store: KeychainStore
    /// O núcleo chama o cifrador de mais de uma thread.
    private let lock = NSLock()
    private var key: SymmetricKey?

    init(service: String = KeychainCipher.defaultService, account: String = "chave",
         store: KeychainStore = SystemKeychain()) {
        self.service = service
        self.account = account
        self.store = store
        super.init()
    }

    func protect(_ text: String) -> String? {
        guard let key = currentKey(),
              let box = try? AES.GCM.seal(Data(text.utf8), using: key),
              let combined = box.combined else { return nil }
        return combined.base64EncodedString()
    }

    func unprotect(_ sealed: String) -> String? {
        guard let data = Data(base64Encoded: sealed),
              let key = currentKey(),
              let box = try? AES.GCM.SealedBox(combined: data),
              let plain = try? AES.GCM.open(box, using: key) else { return nil }
        return String(data: plain, encoding: .utf8)
    }

    /// A chave do Keychain, lida uma vez (ou criada, só quando não existe).
    private func currentKey() -> SymmetricKey? {
        lock.lock()
        defer { lock.unlock() }
        if let key = key { return key }
        switch store.read(service: service, account: account) {
        case .found(let data):
            key = Self.usable(data)
        case .failed:
            return nil
        case .notFound:
            let created = SymmetricKey(size: .bits256)
            let data = created.withUnsafeBytes { Data($0) }
            let status = store.add(service: service, account: account, data: data)
            if status == errSecSuccess {
                key = created
            } else if status == errSecDuplicateItem, case .found(let existing) = store.read(service: service, account: account) {
                // Outra instância criou a chave no meio: vale a dela.
                key = Self.usable(existing)
            }
        }
        return key
    }

    private static func usable(_ data: Data) -> SymmetricKey? {
        data.count == 32 ? SymmetricKey(data: data) : nil
    }
}
