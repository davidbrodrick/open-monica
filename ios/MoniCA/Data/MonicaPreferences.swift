import Foundation

/// Persists server profiles, Point Tables, and Time Series configs in `UserDefaults`.
final class MonicaPreferences {
    static let defaultDemoId = "demo-atca"

    private let defaults: UserDefaults
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private enum Keys {
        static let servers = "monica_servers_v1"
        static let activeServer = "monica_active_server_v1"
        static let tables = "monica_point_tables_v1"
        static let timeSeries = "monica_time_series_v1"
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func loadServers() -> [ServerProfile] {
        guard let data = defaults.data(forKey: Keys.servers),
              let decoded = try? decoder.decode([ServerProfile].self, from: data),
              !decoded.isEmpty else {
            return Self.defaultServers()
        }
        return decoded
    }

    func saveServers(_ servers: [ServerProfile]) {
        if let data = try? encoder.encode(servers) {
            defaults.set(data, forKey: Keys.servers)
        }
    }

    func loadActiveServerId() -> String {
        defaults.string(forKey: Keys.activeServer) ?? Self.defaultDemoId
    }

    func saveActiveServerId(_ id: String) {
        defaults.set(id, forKey: Keys.activeServer)
    }

    func loadPointTables() -> [PointTableConfig] {
        guard let data = defaults.data(forKey: Keys.tables),
              let decoded = try? decoder.decode([PointTableConfig].self, from: data),
              !decoded.isEmpty else {
            return Self.defaultPointTables()
        }
        return decoded
    }

    func savePointTables(_ tables: [PointTableConfig]) {
        if let data = try? encoder.encode(tables) {
            defaults.set(data, forKey: Keys.tables)
        }
    }

    func loadTimeSeries() -> [TimeSeriesConfig] {
        guard let data = defaults.data(forKey: Keys.timeSeries),
              let decoded = try? decoder.decode([TimeSeriesConfig].self, from: data),
              !decoded.isEmpty else {
            return Self.defaultTimeSeries()
        }
        return decoded
    }

    func saveTimeSeries(_ configs: [TimeSeriesConfig]) {
        if let data = try? encoder.encode(configs) {
            defaults.set(data, forKey: Keys.timeSeries)
        }
    }

    static func defaultServers() -> [ServerProfile] {
        [
            ServerProfile(
                id: defaultDemoId,
                name: "Simulated ATCA Observatory (Demo)",
                host: "demo.local",
                port: 8051,
                isDemo: true
            ),
            ServerProfile(
                id: "localhost-monica",
                name: "Localhost MoniCA (Simulator)",
                host: "127.0.0.1",
                port: 8051,
                isDemo: false
            )
        ]
    }

    static func defaultPointTables() -> [PointTableConfig] {
        [
            PointTableConfig(
                id: "table-antennas",
                title: "Antenna Summary",
                sources: ["ca01", "ca02", "ca03", "ca04", "ca05", "ca06"],
                points: [
                    "ant.driveState",
                    "ant.az",
                    "ant.el",
                    "-",
                    "cryo.stage1Temp",
                    "cryo.stage2Temp",
                    "-",
                    "rx.tsys",
                    "rx.loLock"
                ]
            ),
            PointTableConfig(
                id: "table-weather",
                title: "Site Weather & Power",
                sources: ["site"],
                points: [
                    "environment.weather.temp",
                    "environment.weather.humidity",
                    "environment.weather.windSpeed",
                    "environment.weather.pressure",
                    "-",
                    "power.load"
                ]
            )
        ]
    }

    static func defaultTimeSeries() -> [TimeSeriesConfig] {
        [
            TimeSeriesConfig(
                id: "ts-cryo",
                title: "Cryo Stage 1 Temps",
                pointNames: [
                    "ca01.cryo.stage1Temp",
                    "ca02.cryo.stage1Temp",
                    "ca03.cryo.stage1Temp"
                ],
                spanMillis: 15 * 60 * 1000,
                isLive: true,
                autoScale: true,
                includeZero: false,
                plotStyle: .lines,
                yAxisLabel: "K",
                markers: [
                    ValueMarker(label: "Alarm High", value: 76.5, colorArgb: 0xFFE53935)
                ]
            ),
            TimeSeriesConfig(
                id: "ts-weather",
                title: "Site Wind & Temp",
                pointNames: [
                    "site.environment.weather.windSpeed",
                    "site.environment.weather.temp"
                ],
                spanMillis: 30 * 60 * 1000,
                isLive: true,
                autoScale: true,
                includeZero: true,
                plotStyle: .linesAndDots,
                yAxisLabel: "km/h / C",
                markers: [
                    ValueMarker(label: "Wind Limit", value: 30.0, colorArgb: 0xFFFF9800)
                ]
            )
        ]
    }
}
