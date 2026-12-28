import Network
import XCTest
@testable import StarsonicPhone

/// Review Focus 2: só o caminho `.unsatisfied` é sem rede; o `.requiresConnection` (uma VPN sob demanda) é rede.
final class NetworkWatcherTests: XCTestCase {
    func testOnlyAnUnsatisfiedPathIsUnusable() {
        XCTAssertFalse(NetworkWatcher.isUsable(.unsatisfied))
        XCTAssertTrue(NetworkWatcher.isUsable(.satisfied))
        XCTAssertTrue(NetworkWatcher.isUsable(.requiresConnection))
    }
}
