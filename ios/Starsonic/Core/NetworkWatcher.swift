import Foundation
import Network

/// O mínimo para compilar (vermelho): nenhum caminho serve.
final class NetworkWatcher {
    init(onChange: @escaping (Bool) -> Void) {}
    func start() {}
    func stop() {}
    static func isUsable(_ status: NWPath.Status) -> Bool { false }
}
