import Foundation
import Network

/// O caminho de rede do sistema (o NWPathMonitor), numa fila própria. O hospedeiro só diz ao núcleo se o caminho serve,
/// a cada troca; o IPhoneApp decide o resto (os endereços locais e o HandleIpChange).
///
/// Só o `.unsatisfied` é "sem rede". O `.requiresConnection` (uma VPN sob demanda) conta como rede, e o NoDns nunca vem
/// daqui: o app não pode ficar "sem internet" só porque o sistema acha que não há rede (as regras do projeto).
final class NetworkWatcher {
    private let monitor = NWPathMonitor()
    private let queue = DispatchQueue(label: "br.com.starsonic.phone.rede")
    private let onChange: (Bool) -> Void

    init(onChange: @escaping (Bool) -> Void) {
        self.onChange = onChange
    }

    func start() {
        let onChange = self.onChange
        monitor.pathUpdateHandler = { path in
            onChange(NetworkWatcher.isUsable(path.status))
        }
        monitor.start(queue: queue)
    }

    func stop() {
        monitor.cancel()
    }

    static func isUsable(_ status: NWPath.Status) -> Bool {
        status != .unsatisfied
    }
}
