import Foundation

/// Onde o app roda. Com o XCTest, os testes rodam dentro do app e cada um sobe e desce o núcleo dele (o laço da libre
/// é um por processo): o app não sobe o seu.
enum AppEnvironment {
    static var isRunningUnitTests: Bool {
        ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
    }
}
