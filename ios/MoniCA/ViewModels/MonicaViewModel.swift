import Foundation
import SwiftUI

@MainActor
final class MonicaViewModel: ObservableObject {

    private let prefs = MonicaPreferences()

    // Connection state
    @Published var servers: [ServerProfile] = []
    @Published var activeServerId: String = MonicaPreferences.defaultDemoId
    @Published var connectionStatus: ConnectionStatus = .disconnected
    @Published var connectionError: String? = nil

    // Point catalog & metadata
    @Published var allPointNames: [String] = []
    @Published var metadataCache: [String: PointMetadata] = [:]

    // Point Tables
    @Published var pointTables: [PointTableConfig] = []
    @Published var activeTableId: String = ""
    @Published var tableSamples: [String: PointSample] = [:]
    @Published var tableLastUpdatedMs: Int64 = 0
    @Published var tablePollIntervalMs: Int64 = 2_000

    // Time Series
    @Published var timeSeriesList: [TimeSeriesConfig] = []
    @Published var activeTimeSeriesId: String = ""
    @Published var seriesData: [String: [PointSample]] = [:]
    @Published var seriesLoading: Bool = false
    @Published var seriesError: String? = nil
    @Published var seriesLastUpdatedMs: Int64 = 0

    // Active Alarms
    @Published var activeAlarms: [AlarmEntry] = []

    // Navigation tab
    @Published var selectedTab: MonicaTab = .tables

    private var dataSource: MonicaDataSource?
    private var tablePollTask: Task<Void, Never>?
    private var seriesPollTask: Task<Void, Never>?
    private var alarmPollTask: Task<Void, Never>?

    var activeServer: ServerProfile? {
        servers.first { $0.id == activeServerId } ?? servers.first
    }

    var activeTable: PointTableConfig? {
        pointTables.first { $0.id == activeTableId } ?? pointTables.first
    }

    var activeTimeSeries: TimeSeriesConfig? {
        timeSeriesList.first { $0.id == activeTimeSeriesId } ?? timeSeriesList.first
    }

    init() {
        servers = prefs.loadServers()
        activeServerId = prefs.loadActiveServerId()
        pointTables = prefs.loadPointTables()
        activeTableId = pointTables.first?.id ?? ""
        timeSeriesList = prefs.loadTimeSeries()
        activeTimeSeriesId = timeSeriesList.first?.id ?? ""
        connectToActiveServer()
    }

    deinit {
        tablePollTask?.cancel()
        seriesPollTask?.cancel()
        alarmPollTask?.cancel()
    }

    // MARK: - Server Management

    func selectServer(_ serverId: String) {
        if activeServerId == serverId && connectionStatus == .connected { return }
        activeServerId = serverId
        prefs.saveActiveServerId(serverId)
        tableSamples = [:]
        seriesData = [:]
        allPointNames = []
        metadataCache = [:]
        activeAlarms = []
        connectionError = nil
        connectToActiveServer()
    }

    func addServer(name: String, host: String, port: Int) {
        let trimmedHost = host.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let profile = ServerProfile(
            id: "srv-\(UUID().uuidString.prefix(8))",
            name: trimmedName.isEmpty ? trimmedHost : trimmedName,
            host: trimmedHost,
            port: port,
            isDemo: false
        )
        servers.append(profile)
        prefs.saveServers(servers)
        selectServer(profile.id)
    }

    func updateServer(_ server: ServerProfile) {
        let trimmedHost = server.host.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedName = server.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleaned = ServerProfile(
            id: server.id,
            name: trimmedName.isEmpty ? trimmedHost : trimmedName,
            host: trimmedHost,
            port: server.port,
            isDemo: server.isDemo
        )
        servers = servers.map { $0.id == cleaned.id ? cleaned : $0 }
        prefs.saveServers(servers)
        if activeServerId == cleaned.id {
            connectToActiveServer()
        }
    }

    func deleteServer(_ serverId: String) {
        guard servers.count > 1 else { return }
        let wasActive = activeServerId == serverId
        servers.removeAll { $0.id == serverId }
        prefs.saveServers(servers)
        if wasActive {
            activeServerId = servers.first?.id ?? MonicaPreferences.defaultDemoId
            prefs.saveActiveServerId(activeServerId)
            connectToActiveServer()
        }
    }

    func connectToActiveServer() {
        stopBackgroundPolling()
        Task {
            let previous = dataSource
            dataSource = nil
            await previous?.disconnect()

            guard let profile = activeServer else { return }
            connectionStatus = .connecting
            connectionError = nil

            let source: MonicaDataSource = profile.isDemo
                ? DemoMonicaDataSource()
                : MonicaAsciiClient(host: profile.host, port: profile.port)

            do {
                try await source.connect()
                dataSource = source
                _ = try? await source.fetchLeapSeconds()
                let names = (try? await source.fetchAllPointNames()) ?? []
                allPointNames = names
                connectionStatus = .connected
                connectionError = nil

                startTablePolling()
                startTimeSeriesLoop()
                startAlarmPolling()
            } catch {
                connectionStatus = .error
                connectionError = error.localizedDescription
            }
        }
    }

    private func stopBackgroundPolling() {
        tablePollTask?.cancel()
        seriesPollTask?.cancel()
        alarmPollTask?.cancel()
    }

    // MARK: - Point Tables

    func selectPointTable(_ tableId: String) {
        activeTableId = tableId
        startTablePolling()
    }

    func savePointTable(_ config: PointTableConfig) {
        if let idx = pointTables.firstIndex(where: { $0.id == config.id }) {
            pointTables[idx] = config
        } else {
            pointTables.append(config)
        }
        activeTableId = config.id
        prefs.savePointTables(pointTables)
        startTablePolling()
    }

    func deletePointTable(_ tableId: String) {
        guard pointTables.count > 1 else { return }
        pointTables.removeAll { $0.id == tableId }
        if activeTableId == tableId {
            activeTableId = pointTables.first?.id ?? ""
        }
        prefs.savePointTables(pointTables)
        startTablePolling()
    }

    func cycleTablePollInterval() {
        switch tablePollIntervalMs {
        case 1_000: tablePollIntervalMs = 2_000
        case 2_000: tablePollIntervalMs = 5_000
        case 5_000: tablePollIntervalMs = 10_000
        default: tablePollIntervalMs = 1_000
        }
        startTablePolling()
    }

    func addPointToExistingTable(tableId: String, pointName: String, sources: [String]) {
        guard var existing = pointTables.first(where: { $0.id == tableId }) else { return }
        for src in sources where !src.trimmingCharacters(in: .whitespaces).isEmpty {
            if !existing.sources.contains(src) {
                existing.sources.append(src)
            }
        }
        if !existing.points.contains(where: { $0.trimmingCharacters(in: .whitespaces) == pointName }) {
            existing.points.append(pointName)
        }
        savePointTable(existing)
        selectedTab = .tables
    }

    func createTableForPoint(title: String, pointName: String, sources: [String]) {
        let cleanSources = Array(NSOrderedSet(array: sources.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty })) as? [String] ?? sources
        guard !cleanSources.isEmpty else { return }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let newTable = PointTableConfig(
            id: "table-\(UUID().uuidString.prefix(8))",
            title: trimmedTitle.isEmpty ? pointName : trimmedTitle,
            sources: cleanSources,
            points: [pointName]
        )
        savePointTable(newTable)
        selectedTab = .tables
    }

    private func startTablePolling() {
        tablePollTask?.cancel()
        guard let source = dataSource else { return }
        tablePollTask = Task {
            var fetchedMetadata = false
            while !Task.isCancelled {
                if let table = activeTable {
                    let fullNames = buildTableFullPointNames(table)
                    if !fullNames.isEmpty {
                        if !fetchedMetadata {
                            let missing = fullNames.filter { metadataCache[$0] == nil }
                            if !missing.isEmpty, let meta = try? await source.fetchDetails(pointNames: missing) {
                                metadataCache.merge(meta) { _, new in new }
                            }
                            fetchedMetadata = true
                        }
                        do {
                            let polled = try await source.poll2(pointNames: fullNames)
                            tableSamples.merge(polled) { _, new in new }
                            tableLastUpdatedMs = BatTime.nowMillis()
                        } catch {
                            connectionStatus = .error
                            connectionError = error.localizedDescription
                        }
                    }
                }
                let sleepNs = UInt64(max(tablePollIntervalMs, 1_000)) * 1_000_000
                try? await Task.sleep(nanoseconds: sleepNs)
            }
        }
    }

    private func buildTableFullPointNames(_ table: PointTableConfig) -> [String] {
        var names: [String] = []
        for pt in table.points {
            let trimmed = pt.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty || trimmed == "-" { continue }
            for src in table.visibleSources {
                let s = src.trimmingCharacters(in: .whitespaces)
                if !s.isEmpty {
                    names.append("\(s).\(trimmed)")
                }
            }
        }
        return names
    }

    // MARK: - Time Series

    func selectTimeSeries(_ seriesId: String) {
        activeTimeSeriesId = seriesId
        seriesData = [:]
        seriesError = nil
        startTimeSeriesLoop()
    }

    func saveTimeSeries(_ config: TimeSeriesConfig) {
        if let idx = timeSeriesList.firstIndex(where: { $0.id == config.id }) {
            timeSeriesList[idx] = config
        } else {
            timeSeriesList.append(config)
        }
        activeTimeSeriesId = config.id
        seriesData = [:]
        seriesError = nil
        prefs.saveTimeSeries(timeSeriesList)
        startTimeSeriesLoop()
    }

    func deleteTimeSeries(_ seriesId: String) {
        guard timeSeriesList.count > 1 else { return }
        timeSeriesList.removeAll { $0.id == seriesId }
        if activeTimeSeriesId == seriesId {
            activeTimeSeriesId = timeSeriesList.first?.id ?? ""
        }
        seriesData = [:]
        prefs.saveTimeSeries(timeSeriesList)
        startTimeSeriesLoop()
    }

    func updateActiveTimeSeriesSpan(_ spanMillis: Int64) {
        guard var active = activeTimeSeries else { return }
        active.spanMillis = spanMillis
        active.isLive = true
        active.customStartMillis = nil
        active.customEndMillis = nil
        saveTimeSeries(active)
    }

    func toggleActiveTimeSeriesLive() {
        guard var active = activeTimeSeries else { return }
        let now = BatTime.nowMillis()
        if active.isLive {
            active.isLive = false
            active.customStartMillis = now - active.spanMillis
            active.customEndMillis = now
        } else {
            active.isLive = true
            active.customStartMillis = nil
            active.customEndMillis = nil
        }
        saveTimeSeries(active)
    }

    func cycleActiveTimeSeriesPlotStyle() {
        guard var active = activeTimeSeries else { return }
        active.plotStyle = active.plotStyle.next
        saveTimeSeries(active)
    }

    func toggleActiveTimeSeriesIncludeZero() {
        guard var active = activeTimeSeries else { return }
        active.includeZero.toggle()
        active.autoScale = true
        saveTimeSeries(active)
    }

    func quickPlotPoint(_ fullPointName: String) {
        if let existing = timeSeriesList.first(where: { $0.pointNames == [fullPointName] }) {
            selectTimeSeries(existing.id)
            selectedTab = .graphs
            return
        }
        let units = metadataCache[fullPointName]?.units ?? ""
        let cfg = TimeSeriesConfig(
            id: "ts-\(UUID().uuidString.prefix(8))",
            title: fullPointName,
            pointNames: [fullPointName],
            spanMillis: 15 * 60 * 1000,
            isLive: true,
            yAxisLabel: units
        )
        saveTimeSeries(cfg)
        selectedTab = .graphs
    }

    func quickPlotPointForSources(pointName: String, sources: [String]) {
        let fullNames = sources.isEmpty ? [pointName] : sources.map { "\($0).\(pointName)" }
        if let existing = timeSeriesList.first(where: { $0.pointNames == fullNames }) {
            selectTimeSeries(existing.id)
            selectedTab = .graphs
            return
        }
        let units = fullNames.compactMap { metadataCache[$0]?.units }.first { !$0.isEmpty } ?? ""
        let cfg = TimeSeriesConfig(
            id: "ts-\(UUID().uuidString.prefix(8))",
            title: pointName,
            pointNames: fullNames,
            spanMillis: 15 * 60 * 1000,
            isLive: true,
            yAxisLabel: units
        )
        saveTimeSeries(cfg)
        selectedTab = .graphs
    }

    func refreshTimeSeriesNow() {
        startTimeSeriesLoop()
    }

    private func startTimeSeriesLoop() {
        seriesPollTask?.cancel()
        guard let source = dataSource else { return }
        seriesPollTask = Task {
            guard let config = activeTimeSeries else { return }
            if config.pointNames.isEmpty {
                seriesData = [:]
                seriesLoading = false
                return
            }

            seriesLoading = true
            seriesError = nil

            let missingMeta = config.pointNames.filter { metadataCache[$0] == nil }
            if !missingMeta.isEmpty, let meta = try? await source.fetchDetails(pointNames: missingMeta) {
                metadataCache.merge(meta) { _, new in new }
            }

            let nowMs = BatTime.nowMillis()
            let endMs = config.isLive ? nowMs : (config.customEndMillis ?? nowMs)
            let startMs = config.isLive ? (nowMs - config.spanMillis) : (config.customStartMillis ?? (endMs - config.spanMillis))
            let startBat = BatTime.epochMillisToBat(startMs)
            let endBat = BatTime.epochMillisToBat(endMs)

            var loaded: [String: [PointSample]] = [:]
            do {
                for pt in config.pointNames {
                    if Task.isCancelled { return }
                    loaded[pt] = try await source.fetchBetween(pointName: pt, startBat: startBat, endBat: endBat, withAlarms: true)
                }
                seriesData = loaded
                seriesLoading = false
                seriesError = nil
                seriesLastUpdatedMs = BatTime.nowMillis()
            } catch {
                seriesLoading = false
                seriesError = error.localizedDescription
                return
            }

            guard config.isLive else { return }

            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if Task.isCancelled { return }
                let liveNowMs = BatTime.nowMillis()
                let cutoffMs = liveNowMs - config.spanMillis
                var updated = seriesData

                for pt in config.pointNames {
                    let existing = updated[pt] ?? []
                    let lastBat = existing.last?.timestampBat ?? BatTime.epochMillisToBat(cutoffMs)
                    if let delta = try? await source.fetchSince(pointName: pt, sinceBat: lastBat + 1, withAlarms: true) {
                        var byBat: [Int64: PointSample] = [:]
                        for s in existing { byBat[s.timestampBat] = s }
                        for s in delta { byBat[s.timestampBat] = s }
                        updated[pt] = byBat.values
                            .filter { $0.timestampMillis >= cutoffMs }
                            .sorted { $0.timestampMillis < $1.timestampMillis }
                    }
                }
                seriesData = updated
                seriesLastUpdatedMs = BatTime.nowMillis()
            }
        }
    }

    // MARK: - Alarms

    private func startAlarmPolling() {
        alarmPollTask?.cancel()
        guard let source = dataSource else { return }
        alarmPollTask = Task {
            while !Task.isCancelled {
                if let alarms = try? await source.fetchAlarms() {
                    activeAlarms = alarms
                }
                try? await Task.sleep(nanoseconds: 10_000_000_000)
            }
        }
    }
}

enum MonicaTab: Hashable {
    case tables
    case graphs
    case points
    case servers
}
