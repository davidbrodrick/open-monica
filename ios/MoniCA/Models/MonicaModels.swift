import Foundation
import SwiftUI

/// Saved connection profile for a MoniCA server (ASCII TCP interface, default port 8051)
/// or the built-in simulated observatory demo server.
struct ServerProfile: Identifiable, Codable, Equatable, Hashable {
    let id: String
    var name: String
    var host: String
    var port: Int
    var isDemo: Bool

    init(id: String, name: String, host: String, port: Int = 8051, isDemo: Bool = false) {
        self.id = id
        self.name = name
        self.host = host
        self.port = port
        self.isDemo = isDemo
    }
}

/// Metadata for a single monitor point, as returned by the MoniCA `details` command.
struct PointMetadata: Equatable {
    let fullName: String
    let periodSeconds: Double
    let units: String
    let description: String

    init(fullName: String, periodSeconds: Double = 0.0, units: String = "", description: String = "") {
        self.fullName = fullName
        self.periodSeconds = periodSeconds
        self.units = units
        self.description = description
    }

    var source: String {
        guard let dot = fullName.firstIndex(of: ".") else { return "" }
        return String(fullName[..<dot])
    }

    var pointName: String {
        guard let dot = fullName.firstIndex(of: ".") else { return fullName }
        return String(fullName[fullName.index(after: dot)...])
    }
}

/// A single monitor point reading, either from `poll2` (latest) or `between`/`since` (archive).
struct PointSample: Equatable {
    let pointName: String
    let timestampBat: Int64
    let timestampMillis: Int64
    let rawValue: String
    let numericValue: Double?
    let units: String
    let isAlarm: Bool
    let isMissing: Bool

    init(
        pointName: String,
        timestampBat: Int64,
        timestampMillis: Int64,
        rawValue: String,
        numericValue: Double? = nil,
        units: String = "",
        isAlarm: Bool = false,
        isMissing: Bool = false
    ) {
        self.pointName = pointName
        self.timestampBat = timestampBat
        self.timestampMillis = timestampMillis
        self.rawValue = rawValue
        self.numericValue = numericValue ?? PointSample.parseNumericValue(rawValue)
        self.units = units
        self.isAlarm = isAlarm
        self.isMissing = isMissing
    }

    static func missing(_ pointName: String) -> PointSample {
        PointSample(
            pointName: pointName,
            timestampBat: 0,
            timestampMillis: 0,
            rawValue: "?",
            numericValue: nil,
            units: "",
            isAlarm: false,
            isMissing: true
        )
    }

    static func parseNumericValue(_ raw: String) -> Double? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == "?" || trimmed.caseInsensitiveCompare("null") == .orderedSame {
            return nil
        }
        if let num = Double(trimmed) { return num }
        if trimmed.caseInsensitiveCompare("true") == .orderedSame { return 1.0 }
        if trimmed.caseInsensitiveCompare("false") == .orderedSame { return 0.0 }
        return nil
    }
}

/// Configuration for a Point Table panel, mirroring MoniCA Java GUI's `ATPointTable`.
struct PointTableConfig: Identifiable, Codable, Equatable {
    let id: String
    var title: String
    var sources: [String]
    var points: [String]
    var hiddenSources: Set<String>

    init(
        id: String,
        title: String,
        sources: [String],
        points: [String],
        hiddenSources: Set<String> = []
    ) {
        self.id = id
        self.title = title
        self.sources = sources
        self.points = points
        self.hiddenSources = hiddenSources
    }

    var visibleSources: [String] {
        sources.filter { !hiddenSources.contains($0) }
    }
}

enum PlotStyle: String, Codable, CaseIterable {
    case lines = "LINES"
    case dots = "DOTS"
    case linesAndDots = "LINES_AND_DOTS"

    var label: String {
        switch self {
        case .lines: return "Lines"
        case .dots: return "Dots"
        case .linesAndDots: return "Lines & Dots"
        }
    }

    var next: PlotStyle {
        switch self {
        case .lines: return .linesAndDots
        case .linesAndDots: return .dots
        case .dots: return .lines
        }
    }
}

struct ValueMarker: Identifiable, Codable, Equatable {
    var id: String { "\(label)-\(value)" }
    var label: String
    var value: Double
    var colorArgb: UInt32

    init(label: String, value: Double, colorArgb: UInt32 = 0xFFE53935) {
        self.label = label
        self.value = value
        self.colorArgb = colorArgb
    }

    var swiftUIColor: Color {
        Color(argb: colorArgb)
    }
}

/// Configuration for a Time Series panel, mirroring MoniCA Java GUI's `ATTimeSeries`.
struct TimeSeriesConfig: Identifiable, Codable, Equatable {
    let id: String
    var title: String
    var pointNames: [String]
    var spanMillis: Int64
    var isLive: Bool
    var customStartMillis: Int64?
    var customEndMillis: Int64?
    var autoScale: Bool
    var includeZero: Bool
    var manualMinY: Double?
    var manualMaxY: Double?
    var plotStyle: PlotStyle
    var allowLineBreaks: Bool
    var yAxisLabel: String
    var markers: [ValueMarker]

    init(
        id: String,
        title: String,
        pointNames: [String],
        spanMillis: Int64 = 15 * 60 * 1000,
        isLive: Bool = true,
        customStartMillis: Int64? = nil,
        customEndMillis: Int64? = nil,
        autoScale: Bool = true,
        includeZero: Bool = false,
        manualMinY: Double? = nil,
        manualMaxY: Double? = nil,
        plotStyle: PlotStyle = .lines,
        allowLineBreaks: Bool = true,
        yAxisLabel: String = "",
        markers: [ValueMarker] = []
    ) {
        self.id = id
        self.title = title
        self.pointNames = pointNames
        self.spanMillis = spanMillis
        self.isLive = isLive
        self.customStartMillis = customStartMillis
        self.customEndMillis = customEndMillis
        self.autoScale = autoScale
        self.includeZero = includeZero
        self.manualMinY = manualMinY
        self.manualMaxY = manualMaxY
        self.plotStyle = plotStyle
        self.allowLineBreaks = allowLineBreaks
        self.yAxisLabel = yAxisLabel
        self.markers = markers
    }
}

struct AlarmEntry: Identifiable, Equatable {
    let id: String
    let rawText: String
    let pointName: String
    let summary: String

    init(rawText: String, pointName: String, summary: String) {
        self.id = "\(pointName)-\(rawText.hashValue)"
        self.rawText = rawText
        self.pointName = pointName
        self.summary = summary
    }
}

enum ConnectionStatus: Equatable {
    case disconnected
    case connecting
    case connected
    case error
}

// MARK: - Palette helpers

extension Color {
    init(argb: UInt32) {
        let a = Double((argb >> 24) & 0xFF) / 255.0
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: a)
    }

    static let seriesPalette: [Color] = [
        Color(argb: 0xFF00B4D8), // Cyan
        Color(argb: 0xFFFF6D00), // Orange
        Color(argb: 0xFF00C853), // Green
        Color(argb: 0xFFAB47BC), // Purple
        Color(argb: 0xFFFFD600), // Amber/Gold
        Color(argb: 0xFFEF5350), // Red
        Color(argb: 0xFF26A69A), // Teal
        Color(argb: 0xFFEC407A)  // Pink
    ]
}
