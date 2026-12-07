import Foundation

/// Binary Atomic Time (BAT) conversion utilities matching `atnf.atoms.time.AbsTime`
/// and `atnf.atoms.time.DUTC` from the MoniCA server.
///
/// BAT is microseconds since MJD 0 (1858-11-17T00:00:00 TAI):
///   BAT_1970 = 40587 * 86400 * 1_000_000 = 3_506_716_800_000_000
///   bat = epochMillis * 1000 + dUTC(epochMillis) * 1_000_000 + BAT_1970
enum BatTime {
    static let bat1970: Int64 = 3_506_716_800_000_000
    private static let mjd1970: Int64 = 40587
    private static let millisPerDay: Int64 = 86_400_000
    private static let microsPerSecond: Int64 = 1_000_000

    private static let lock = NSLock()

    /// Leap-second table: list of (epochMillis, dUtcSeconds) sorted descending by epochMillis.
    private static var leapSecondsDesc: [(Int64, Int)] = [
        (57754, 37), // 2017-01-01
        (57204, 36), // 2015-07-01
        (56109, 35), // 2012-07-01
        (54832, 34), // 2009-01-01
        (53736, 33), // 2006-01-01
        (51179, 32), // 1999-01-01
        (50630, 31), // 1997-07-01
        (50083, 30), // 1996-01-01
        (49534, 29), // 1994-07-01
        (49169, 28), // 1993-07-01
        (48804, 27), // 1992-07-01
        (48257, 26), // 1991-01-01
        (47892, 25), // 1990-01-01
        (47161, 24), // 1988-01-01
        (46247, 23), // 1985-07-01
        (45516, 22), // 1983-07-01
        (45151, 21), // 1982-07-01
        (44786, 20), // 1981-07-01
        (44239, 19), // 1980-01-01
        (43874, 18), // 1979-01-01
        (43509, 17), // 1978-01-01
        (43144, 16), // 1977-01-01
        (42778, 15), // 1976-01-01
        (42413, 14), // 1975-01-01
        (42048, 13), // 1974-01-01
        (41683, 12), // 1973-01-01
        (41499, 11), // 1972-07-01
        (41317, 10)  // 1972-01-01
    ].map { (mjd, dutc) in ((Int64(mjd) - mjd1970) * millisPerDay, dutc) }

    private static let utcFullFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "yyyy-MM-dd HH:mm:ss"
        df.timeZone = TimeZone(secondsFromGMT: 0)
        df.locale = Locale(identifier: "en_US_POSIX")
        return df
    }()

    private static let utcShortTimeFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "HH:mm:ss"
        df.timeZone = TimeZone(secondsFromGMT: 0)
        df.locale = Locale(identifier: "en_US_POSIX")
        return df
    }()

    private static let utcDayTimeFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "MM-dd HH:mm"
        df.timeZone = TimeZone(secondsFromGMT: 0)
        df.locale = Locale(identifier: "en_US_POSIX")
        return df
    }()

    static func updateLeapSeconds(_ entries: [Int64: Int]) {
        guard !entries.isEmpty else { return }
        lock.lock()
        defer { lock.unlock() }
        leapSecondsDesc = entries.sorted { $0.key > $1.key }.map { ($0.key, $0.value) }
    }

    static func dUtcForEpochMillis(_ epochMillis: Int64) -> Int {
        lock.lock()
        let table = leapSecondsDesc
        lock.unlock()
        for (thresholdMillis, dutc) in table {
            if epochMillis >= thresholdMillis {
                return dutc
            }
        }
        return 0
    }

    static func dUtcForBat(_ bat: Int64) -> Int {
        lock.lock()
        let table = leapSecondsDesc
        lock.unlock()
        for (thresholdMillis, dutc) in table {
            let thresholdBat = thresholdMillis * 1000 + Int64(dutc) * microsPerSecond + bat1970
            if bat >= thresholdBat {
                return dutc
            }
        }
        return 0
    }

    static func epochMillisToBat(_ epochMillis: Int64) -> Int64 {
        let dutc = Int64(dUtcForEpochMillis(epochMillis))
        return (epochMillis * 1000) + (dutc * microsPerSecond) + bat1970
    }

    static func batToEpochMillis(_ bat: Int64) -> Int64 {
        guard bat > 0 else { return 0 }
        let dutc = Int64(dUtcForBat(bat))
        return (bat - (dutc * microsPerSecond) - bat1970) / 1000
    }

    static func toHexBat(_ bat: Int64) -> String {
        "0x" + String(UInt64(bitPattern: bat), radix: 16)
    }

    static func parseBat(_ raw: String) -> Int64? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed != "?" else { return nil }
        if trimmed.lowercased().hasPrefix("0x") {
            let hexPart = String(trimmed.dropFirst(2))
            guard let u = UInt64(hexPart, radix: 16) else { return nil }
            return Int64(bitPattern: u)
        } else {
            guard let u = UInt64(trimmed, radix: 10) else { return nil }
            return Int64(bitPattern: u)
        }
    }

    static func nowMillis() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000.0)
    }

    static func formatUtcFull(_ epochMillis: Int64) -> String {
        guard epochMillis > 0 else { return "--" }
        let date = Date(timeIntervalSince1970: Double(epochMillis) / 1000.0)
        return utcFullFormatter.string(from: date) + " UTC"
    }

    static func formatUtcAxis(_ epochMillis: Int64, spanMillis: Int64) -> String {
        guard epochMillis > 0 else { return "" }
        let date = Date(timeIntervalSince1970: Double(epochMillis) / 1000.0)
        if spanMillis >= 24 * 60 * 60 * 1000 {
            return utcDayTimeFormatter.string(from: date)
        } else {
            return utcShortTimeFormatter.string(from: date)
        }
    }
}
