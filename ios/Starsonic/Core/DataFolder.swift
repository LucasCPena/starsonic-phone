import Foundation

/// A pasta de dados do núcleo (spec do iPhone, 6.4): as contas, os Recentes, as configurações e o diagnóstico, na
/// Application Support do app, com a proteção "até o primeiro desbloqueio". O núcleo grava com o iPhone trancado
/// (uma ligação, uma renovação do registro) depois que ele foi desbloqueado uma vez desde que ligou.
enum DataFolder {
    static let name = "Starsonic"
    static let protection = FileProtectionType.completeUntilFirstUserAuthentication

    /// A pasta, criada com a proteção; se já existe, a proteção é posta de novo. Sem o `base`, a Application Support
    /// do usuário.
    static func prepare(fileManager: FileManager = .default, base: URL? = nil) throws -> URL {
        let root = try base ?? fileManager.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                               appropriateFor: nil, create: true)
        let folder = root.appendingPathComponent(name, isDirectory: true)
        var isDirectory: ObjCBool = false
        if fileManager.fileExists(atPath: folder.path, isDirectory: &isDirectory) {
            guard isDirectory.boolValue else { throw CocoaError(.fileWriteFileExists, userInfo: [NSFilePathErrorKey: folder.path]) }
            try fileManager.setAttributes([.protectionKey: protection], ofItemAtPath: folder.path)
        } else {
            try fileManager.createDirectory(at: folder, withIntermediateDirectories: true,
                                            attributes: [.protectionKey: protection])
        }
        return folder
    }
}
