import Foundation

/// Built-in simulated MoniCA observatory server (modeled after ATCA: antennas ca01..ca06 + site weather)
/// so users can explore Point Tables, accordion Points, and live Time Series graphs offline.
final class DemoMonicaDataSource: MonicaDataSource {

    private struct SimPointDef {
        let fullName: String
        let units: String
        let description: String
        let periodSeconds: Double
        let baseValue: Double
        let amplitude: Double
        let freqRadPerSec: Double
        let phase: Double
        let alarmHigh: Double?
        let alarmLow: Double?
        let decimals: Int
        let stringProvider: ((Int64) -> (String, Bool))?
    }

    private let pointDefs: [String: SimPointDef]

    init() {
        var list: [SimPointDef] = []
        let antennas = ["ca01", "ca02", "ca03", "ca04", "ca05", "ca06"]
        for (idx, ant) in antennas.enumerated() {
            let phase = Double(idx) * 0.65
            list.append(SimPointDef(
                fullName: "\(ant).ant.az", units: "deg", description: "Antenna Azimuth",
                periodSeconds: 2.0, baseValue: 142.5 + Double(idx) * 0.02, amplitude: 35.0,
                freqRadPerSec: 0.0018, phase: 0.0, alarmHigh: nil, alarmLow: nil, decimals: 3, stringProvider: nil
            ))
            list.append(SimPointDef(
                fullName: "\(ant).ant.el", units: "deg", description: "Antenna Elevation",
                periodSeconds: 2.0, baseValue: 54.0 + Double(idx) * 0.01, amplitude: 18.0,
                freqRadPerSec: 0.0012, phase: 0.4, alarmHigh: nil, alarmLow: 15.0, decimals: 3, stringProvider: nil
            ))
            list.append(SimPointDef(
                fullName: "\(ant).ant.driveState", units: "", description: "Antenna Drive State",
                periodSeconds: 2.0, baseValue: 1.0, amplitude: 0.0, freqRadPerSec: 0.0, phase: phase,
                alarmHigh: nil, alarmLow: nil, decimals: 0,
                stringProvider: { epochMs in
                    if ant == "ca06" && ((epochMs / 15_000) % 4 == 0) {
                        return ("STOW", true)
                    }
                    return ("TRACK", false)
                }
            ))
            list.append(SimPointDef(
                fullName: "\(ant).cryo.stage1Temp", units: "K", description: "Cryo Stage 1 Temperature",
                periodSeconds: 5.0, baseValue: 68.0 + Double(idx) * 1.4, amplitude: 2.6,
                freqRadPerSec: 0.0045, phase: phase, alarmHigh: 76.5, alarmLow: nil, decimals: 2, stringProvider: nil
            ))
            list.append(SimPointDef(
                fullName: "\(ant).cryo.stage2Temp", units: "K", description: "Cryo Stage 2 Temperature",
                periodSeconds: 5.0, baseValue: 14.8 + Double(idx) * 0.35, amplitude: 0.9,
                freqRadPerSec: 0.0032, phase: phase + 1.1, alarmHigh: 17.0, alarmLow: nil, decimals: 2, stringProvider: nil
            ))
            list.append(SimPointDef(
                fullName: "\(ant).rx.tsys", units: "K", description: "System Temperature (Tsys)",
                periodSeconds: 2.0, baseValue: 28.5 + Double(idx) * 1.1, amplitude: 4.2,
                freqRadPerSec: 0.0065, phase: phase + 0.3, alarmHigh: 37.0, alarmLow: nil, decimals: 1, stringProvider: nil
            ))
            list.append(SimPointDef(
                fullName: "\(ant).rx.loLock", units: "", description: "Local Oscillator Lock",
                periodSeconds: 2.0, baseValue: 1.0, amplitude: 0.0, freqRadPerSec: 0.0, phase: phase,
                alarmHigh: nil, alarmLow: nil, decimals: 0, stringProvider: { _ in ("LOCKED", false) }
            ))
        }

        // Site weather & infrastructure
        list.append(SimPointDef(
            fullName: "site.environment.weather.temp", units: "C", description: "Ambient Air Temperature",
            periodSeconds: 5.0, baseValue: 24.5, amplitude: 6.5, freqRadPerSec: 0.0006, phase: 0.2,
            alarmHigh: 38.0, alarmLow: nil, decimals: 1, stringProvider: nil
        ))
        list.append(SimPointDef(
            fullName: "site.environment.weather.humidity", units: "%", description: "Relative Humidity",
            periodSeconds: 5.0, baseValue: 48.0, amplitude: 14.0, freqRadPerSec: 0.0005, phase: 1.7,
            alarmHigh: 85.0, alarmLow: nil, decimals: 1, stringProvider: nil
        ))
        list.append(SimPointDef(
            fullName: "site.environment.weather.windSpeed", units: "km/h", description: "Wind Speed (10m Mast)",
            periodSeconds: 2.0, baseValue: 19.0, amplitude: 12.5, freqRadPerSec: 0.009, phase: 0.8,
            alarmHigh: 30.0, alarmLow: nil, decimals: 1, stringProvider: nil
        ))
        list.append(SimPointDef(
            fullName: "site.environment.weather.pressure", units: "hPa", description: "Barometric Pressure",
            periodSeconds: 10.0, baseValue: 1013.2, amplitude: 2.1, freqRadPerSec: 0.0003, phase: 0.0,
            alarmHigh: nil, alarmLow: nil, decimals: 1, stringProvider: nil
        ))
        list.append(SimPointDef(
            fullName: "site.power.load", units: "kW", description: "Site Power Load",
            periodSeconds: 5.0, baseValue: 118.0, amplitude: 9.5, freqRadPerSec: 0.0025, phase: 2.1,
            alarmHigh: 145.0, alarmLow: nil, decimals: 1, stringProvider: nil
        ))

        self.pointDefs = Dictionary(uniqueKeysWithValues: list.map { ($0.fullName, $0) })
    }

    func connect() async throws {
        try? await Task.sleep(nanoseconds: 100_000_000)
    }

    func disconnect() async {}

    func fetchLeapSeconds() async throws -> [Int64: Int] { [:] }

    func fetchAllPointNames() async throws -> [String] {
        pointDefs.keys.sorted()
    }

    func fetchDetails(pointNames: [String]) async throws -> [String: PointMetadata] {
        var result: [String: PointMetadata] = [:]
        for name in pointNames {
            if let def = pointDefs[name] {
                result[name] = PointMetadata(
                    fullName: def.fullName,
                    periodSeconds: def.periodSeconds,
                    units: def.units,
                    description: def.description
                )
            } else {
                result[name] = PointMetadata(fullName: name)
            }
        }
        return result
    }

    func poll2(pointNames: [String]) async throws -> [String: PointSample] {
        let nowMs = BatTime.nowMillis()
        var result: [String: PointSample] = [:]
        for name in pointNames {
            if let def = pointDefs[name] {
                result[name] = evaluateSample(def, epochMs: nowMs)
            } else {
                result[name] = .missing(name)
            }
        }
        return result
    }

    func fetchBetween(
        pointName: String,
        startBat: Int64,
        endBat: Int64,
        withAlarms: Bool = true
    ) async throws -> [PointSample] {
        guard let def = pointDefs[pointName] else { return [] }
        let startMs = BatTime.batToEpochMillis(startBat)
        let endMs = BatTime.batToEpochMillis(endBat)
        guard endMs > startMs else { return [] }

        let spanMs = endMs - startMs
        let targetSamples: Int64 = 160
        let periodMs = max(Int64(def.periodSeconds * 1000.0), 1000)
        let stepMs = max(periodMs, spanMs / targetSamples)

        var result: [PointSample] = []
        var t = startMs
        while t <= endMs {
            result.append(evaluateSample(def, epochMs: t))
            t += stepMs
        }
        return result
    }

    func fetchSince(
        pointName: String,
        sinceBat: Int64,
        withAlarms: Bool = true
    ) async throws -> [PointSample] {
        let nowBat = BatTime.epochMillisToBat(BatTime.nowMillis())
        return try await fetchBetween(pointName: pointName, startBat: sinceBat, endBat: nowBat, withAlarms: withAlarms)
    }

    func fetchAlarms() async throws -> [AlarmEntry] {
        let nowMs = BatTime.nowMillis()
        return pointDefs.values.compactMap { def in
            let sample = evaluateSample(def, epochMs: nowMs)
            guard sample.isAlarm else { return nil }
            let summary = "\(def.description): \(sample.rawValue) \(def.units)".trimmingCharacters(in: .whitespaces)
            return AlarmEntry(rawText: "\(def.fullName)\t\(sample.rawValue) \(def.units)", pointName: def.fullName, summary: summary)
        }
    }

    private func evaluateSample(_ def: SimPointDef, epochMs: Int64) -> PointSample {
        let bat = BatTime.epochMillisToBat(epochMs)
        if let stringFn = def.stringProvider {
            let (strVal, alarm) = stringFn(epochMs)
            return PointSample(
                pointName: def.fullName, timestampBat: bat, timestampMillis: epochMs,
                rawValue: strVal, numericValue: nil, units: def.units, isAlarm: alarm, isMissing: false
            )
        }

        let tSec = Double(epochMs) / 1000.0
        let primary = sin(tSec * def.freqRadPerSec + def.phase) * def.amplitude
        let harmonic = cos(tSec * def.freqRadPerSec * 3.1 + def.phase * 1.7) * (def.amplitude * 0.18)
        let value = def.baseValue + primary + harmonic

        let alarm = (def.alarmHigh != nil && value > def.alarmHigh!) ||
            (def.alarmLow != nil && value < def.alarmLow!)

        let formatted = String(format: "%.\(def.decimals)f", value)
        return PointSample(
            pointName: def.fullName, timestampBat: bat, timestampMillis: epochMs,
            rawValue: formatted, numericValue: value, units: def.units, isAlarm: alarm, isMissing: false
        )
    }
}
