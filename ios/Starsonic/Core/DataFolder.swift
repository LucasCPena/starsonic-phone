import Foundation

/// O mínimo para compilar (vermelho): a pasta não abre.
enum DataFolder {
    static let name = "Starsonic"
    static let protection = FileProtectionType.completeUntilFirstUserAuthentication

    static func prepare(fileManager: FileManager = .default, base: URL? = nil) throws -> URL {
        throw CocoaError(.featureUnsupported)
    }
}
