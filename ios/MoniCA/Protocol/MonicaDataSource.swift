import Foundation

/// Abstraction over a MoniCA data backend — implemented by both `MonicaAsciiClient`
/// (direct TCP connection to `MoniCAServerASCII`) and `DemoMonicaDataSource` (built-in simulator).
protocol MonicaDataSource: AnyObject {
    func connect() async throws
    func disconnect() async
    func fetchLeapSeconds() async throws -> [Int64: Int]
    func fetchAllPointNames() async throws -> [String]
    func fetchDetails(pointNames: [String]) async throws -> [String: PointMetadata]
    func poll2(pointNames: [String]) async throws -> [String: PointSample]
    func fetchBetween(
        pointName: String,
        startBat: Int64,
        endBat: Int64,
        withAlarms: Bool
    ) async throws -> [PointSample]
    func fetchSince(
        pointName: String,
        sinceBat: Int64,
        withAlarms: Bool
    ) async throws -> [PointSample]
    func fetchAlarms() async throws -> [AlarmEntry]
}
