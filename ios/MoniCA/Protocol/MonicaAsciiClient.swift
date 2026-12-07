import Foundation
import Network

enum MonicaClientError: LocalizedError {
    case invalidPort(Int)
    case connectionFailed(String)
    case connectionClosed
    case timeout

    var errorDescription: String? {
        switch self {
        case .invalidPort(let p): return "Invalid port number: \(p)"
        case .connectionFailed(let msg): return msg
        case .connectionClosed: return "MoniCA server closed the connection unexpectedly."
        case .timeout: return "Timed out communicating with MoniCA server."
        }
    }
}

/// Direct TCP client for MoniCA's built-in ASCII socket interface (`MoniCAServerASCII`, default port 8051)
/// implemented using Apple's `Network.framework` (`NWConnection`) inside a Swift `actor` for safe serialization.
actor MonicaAsciiClient: MonicaDataSource {
    private let host: String
    private let port: Int
    private let queue = DispatchQueue(label: "au.csiro.atnf.monica.tcp")

    private var connection: NWConnection?
    private var readBuffer = Data()

    init(host: String, port: Int = 8051) {
        self.host = host
        self.port = port
    }

    func connect() async throws {
        try await openConnection()
    }

    func disconnect() async {
        if connection != nil {
            try? await sendText("exit\n")
        }
        closeConnection()
    }

    private func openConnection() async throws {
        closeConnection()
        guard let nwPort = NWEndpoint.Port(rawValue: UInt16(port)) else {
            throw MonicaClientError.invalidPort(port)
        }
        let nwHost = NWEndpoint.Host(host)
        let params = NWParameters.tcp
        if let tcp = params.defaultProtocolStack.transportProtocol as? NWProtocolTCP.Options {
            tcp.noDelay = true
            tcp.connectionTimeout = 5
        }

        let conn = NWConnection(host: nwHost, port: nwPort, using: params)
        connection = conn
        readBuffer.removeAll(keepingCapacity: true)

        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            var resumed = false
            conn.stateUpdateHandler = { state in
                guard !resumed else { return }
                switch state {
                case .ready:
                    resumed = true
                    conn.stateUpdateHandler = nil
                    continuation.resume()
                case .failed(let err):
                    resumed = true
                    conn.stateUpdateHandler = nil
                    continuation.resume(throwing: MonicaClientError.connectionFailed(err.localizedDescription))
                case .waiting(let err):
                    resumed = true
                    conn.stateUpdateHandler = nil
                    conn.cancel()
                    continuation.resume(throwing: MonicaClientError.connectionFailed(err.localizedDescription))
                case .cancelled:
                    resumed = true
                    conn.stateUpdateHandler = nil
                    continuation.resume(throwing: MonicaClientError.connectionClosed)
                default:
                    break
                }
            }
            conn.start(queue: queue)
        }
    }

    private func closeConnection() {
        connection?.stateUpdateHandler = nil
        connection?.cancel()
        connection = nil
        readBuffer.removeAll(keepingCapacity: false)
    }

    private func ensureConnected() async throws {
        if connection == nil {
            try await openConnection()
        }
    }

    private func sendText(_ text: String) async throws {
        guard let conn = connection else { throw MonicaClientError.connectionClosed }
        let payload = Data(text.utf8)
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            conn.send(content: payload, completion: .contentProcessed { error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            })
        }
    }

    private func readLine() async throws -> String {
        while true {
            if let newlineRange = readBuffer.firstRange(of: Data([0x0A])) {
                var lineData = readBuffer.subdata(in: readBuffer.startIndex..<newlineRange.lowerBound)
                readBuffer.removeSubrange(readBuffer.startIndex..<newlineRange.upperBound)
                if lineData.last == 0x0D {
                    lineData.removeLast()
                }
                return String(data: lineData, encoding: .utf8) ?? ""
            }

            guard let conn = connection else { throw MonicaClientError.connectionClosed }
            let chunk: Data = try await withCheckedThrowingContinuation { continuation in
                conn.receive(minimumIncompleteLength: 1, maximumLength: 65536) { data, _, isComplete, error in
                    if let error {
                        continuation.resume(throwing: error)
                    } else if let data, !data.isEmpty {
                        continuation.resume(returning: data)
                    } else if isComplete {
                        continuation.resume(throwing: MonicaClientError.connectionClosed)
                    } else {
                        continuation.resume(returning: Data())
                    }
                }
            }
            if chunk.isEmpty {
                throw MonicaClientError.connectionClosed
            }
            readBuffer.append(chunk)
        }
    }

    private func withReconnect<T>(_ operation: () async throws -> T) async throws -> T {
        try await ensureConnected()
        do {
            return try await operation()
        } catch {
            try await openConnection()
            do {
                return try await operation()
            } catch {
                closeConnection()
                throw error
            }
        }
    }

    // MARK: - MonicaDataSource

    func fetchLeapSeconds() async throws -> [Int64: Int] {
        try await withReconnect {
            try await sendText("leapseconds\n")
            let count = Int((try await readLine()).trimmingCharacters(in: .whitespaces)) ?? 0
            var result: [Int64: Int] = [:]
            for _ in 0..<count {
                let parts = (try await readLine()).split(separator: "\t")
                if parts.count >= 2,
                   let epoch = Int64(parts[0].trimmingCharacters(in: .whitespaces)),
                   let dutc = Int(parts[1].trimmingCharacters(in: .whitespaces)) {
                    result[epoch] = dutc
                }
            }
            BatTime.updateLeapSeconds(result)
            return result
        }
    }

    func fetchAllPointNames() async throws -> [String] {
        try await withReconnect {
            try await sendText("names\n")
            let count = Int((try await readLine()).trimmingCharacters(in: .whitespaces)) ?? 0
            var names: [String] = []
            names.reserveCapacity(count)
            for _ in 0..<count {
                names.append((try await readLine()).trimmingCharacters(in: .whitespacesAndNewlines))
            }
            return names
        }
    }

    func fetchDetails(pointNames: [String]) async throws -> [String: PointMetadata] {
        guard !pointNames.isEmpty else { return [:] }
        return try await withReconnect {
            var req = "details\n\(pointNames.count)\n"
            for name in pointNames {
                req += "\(name)\n"
            }
            try await sendText(req)

            var result: [String: PointMetadata] = [:]
            for requested in pointNames {
                let line = try await readLine()
                if let parsed = MonicaAsciiClient.parseDetailsLine(line) {
                    result[parsed.fullName] = parsed
                } else {
                    result[requested] = PointMetadata(fullName: requested)
                }
            }
            return result
        }
    }

    func poll2(pointNames: [String]) async throws -> [String: PointSample] {
        guard !pointNames.isEmpty else { return [:] }
        return try await withReconnect {
            var req = "poll2\n\(pointNames.count)\n"
            for name in pointNames {
                req += "\(name)\n"
            }
            try await sendText(req)

            var result: [String: PointSample] = [:]
            for requested in pointNames {
                let line = try await readLine()
                result[requested] = MonicaAsciiClient.parsePoll2Line(requestedName: requested, line: line)
            }
            return result
        }
    }

    func fetchBetween(
        pointName: String,
        startBat: Int64,
        endBat: Int64,
        withAlarms: Bool = true
    ) async throws -> [PointSample] {
        try await withReconnect {
            let startHex = BatTime.toHexBat(startBat)
            let endHex = BatTime.toHexBat(endBat)
            let suffix = withAlarms ? " alarms" : ""
            try await sendText("between\n\(startHex) \(endHex) \(pointName)\(suffix)\n")
            return try await readArchiveResponse(pointName: pointName, withAlarms: withAlarms)
        }
    }

    func fetchSince(
        pointName: String,
        sinceBat: Int64,
        withAlarms: Bool = true
    ) async throws -> [PointSample] {
        try await withReconnect {
            let sinceHex = BatTime.toHexBat(sinceBat)
            let suffix = withAlarms ? " alarms" : ""
            try await sendText("since\n\(sinceHex) \(pointName)\(suffix)\n")
            return try await readArchiveResponse(pointName: pointName, withAlarms: withAlarms)
        }
    }

    func fetchAlarms() async throws -> [AlarmEntry] {
        try await withReconnect {
            try await sendText("alarms\n")
            let count = Int((try await readLine()).trimmingCharacters(in: .whitespaces)) ?? 0
            var list: [AlarmEntry] = []
            list.reserveCapacity(count)
            for _ in 0..<count {
                let line = try await readLine()
                let firstToken = line
                    .split(separator: "\t").first
                    .flatMap { $0.split(separator: " ").first }
                    .map(String.init) ?? ""
                list.append(AlarmEntry(rawText: line, pointName: firstToken, summary: line))
            }
            return list
        }
    }

    private func readArchiveResponse(pointName: String, withAlarms: Bool) async throws -> [PointSample] {
        let header = (try await readLine()).trimmingCharacters(in: .whitespaces)
        if header.hasPrefix("?") { return [] }
        guard let count = Int(header) else { return [] }
        var samples: [PointSample] = []
        samples.reserveCapacity(count)
        for _ in 0..<count {
            let line = try await readLine()
            if let sample = MonicaAsciiClient.parseArchiveLine(
                pointName: pointName,
                line: line,
                withAlarms: withAlarms
            ) {
                samples.append(sample)
            }
        }
        return samples
    }

    // MARK: - Line Parsers (tested directly in XCTest)

    static func parseDetailsLine(_ line: String) -> PointMetadata? {
        let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed == "?" || trimmed.hasPrefix("?") { return nil }
        let parts = line.components(separatedBy: "\t")
        guard parts.count >= 4 else { return nil }
        let name = parts[0].trimmingCharacters(in: .whitespaces)
        let period = Double(parts[1].trimmingCharacters(in: .whitespaces)) ?? 0.0
        let units = stripQuotes(parts[2].trimmingCharacters(in: .whitespaces))
        let desc = stripQuotes(parts[3].trimmingCharacters(in: .whitespaces))
        return PointMetadata(
            fullName: name,
            periodSeconds: period,
            units: units == "null" ? "" : units,
            description: desc == "null" ? "" : desc
        )
    }

    /// Parse `poll2` line: `pointname\tHEX_BAT\tvalue\tunits\tokBool` (`okBool = !alarm`).
    static func parsePoll2Line(requestedName: String, line: String) -> PointSample {
        if line.hasPrefix("?") { return .missing(requestedName) }
        let parts = line.components(separatedBy: "\t")
        guard parts.count >= 5 else { return .missing(requestedName) }
        let pName = parts[0].trimmingCharacters(in: .whitespaces)
        let resolvedName = pName.isEmpty ? requestedName : pName
        guard let bat = BatTime.parseBat(parts[1]) else { return .missing(resolvedName) }
        let rawVal = parts[2].trimmingCharacters(in: .whitespaces)
        let unitsRaw = parts[3].trimmingCharacters(in: .whitespaces)
        let units = (unitsRaw == "?" || unitsRaw == "null") ? "" : unitsRaw
        let ok = parts[4].trimmingCharacters(in: .whitespaces).caseInsensitiveCompare("true") == .orderedSame
        return PointSample(
            pointName: resolvedName,
            timestampBat: bat,
            timestampMillis: BatTime.batToEpochMillis(bat),
            rawValue: rawVal,
            numericValue: PointSample.parseNumericValue(rawVal),
            units: units,
            isAlarm: !ok,
            isMissing: rawVal == "?"
        )
    }

    /// Parse `between`/`since` line: `HEX_BAT\tvalue[\talarmBool]`.
    static func parseArchiveLine(pointName: String, line: String, withAlarms: Bool) -> PointSample? {
        let parts = line.components(separatedBy: "\t")
        guard parts.count >= 2, let bat = BatTime.parseBat(parts[0]) else { return nil }
        let rawVal = parts[1].trimmingCharacters(in: .whitespaces)
        let isAlarm: Bool
        if withAlarms && parts.count >= 3 {
            isAlarm = parts[2].trimmingCharacters(in: .whitespaces).caseInsensitiveCompare("true") == .orderedSame
        } else {
            isAlarm = false
        }
        return PointSample(
            pointName: pointName,
            timestampBat: bat,
            timestampMillis: BatTime.batToEpochMillis(bat),
            rawValue: rawVal,
            numericValue: PointSample.parseNumericValue(rawVal),
            isAlarm: isAlarm,
            isMissing: rawVal == "?"
        )
    }

    private static func stripQuotes(_ s: String) -> String {
        if s.count >= 2 && s.hasPrefix("\"") && s.hasSuffix("\"") {
            return String(s.dropFirst().dropLast())
        }
        return s
    }
}
