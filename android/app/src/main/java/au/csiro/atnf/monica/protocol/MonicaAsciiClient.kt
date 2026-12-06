package au.csiro.atnf.monica.protocol

import au.csiro.atnf.monica.model.AlarmEntry
import au.csiro.atnf.monica.model.PointMetadata
import au.csiro.atnf.monica.model.PointSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Direct TCP client for MoniCA's built-in ASCII socket interface (`MoniCAServerASCII`, default port 8051).
 *
 * Protocol summary (verified against `src/atnf/atoms/mon/comms/MoniCAServerASCII.java`):
 * - `names` -> N, then N point names
 * - `details` -> send N + N names -> N lines of `name\tperiodSec\t"units"\t"desc"` (or `?`)
 * - `poll2` -> send N + N names -> N lines of `name\tHEX_BAT\tvalue\tunits\tokBool` (where `okBool = !alarm`)
 * - `between` -> send `<startHexBat> <endHexBat> <name> alarms` -> N, then N lines of `HEX_BAT\tvalue\talarmBool`
 * - `since` -> send `<sinceHexBat> <name> alarms` -> N, then N lines of `HEX_BAT\tvalue\talarmBool`
 * - `leapseconds` -> N, then N lines of `epochMs\tdUTC`
 * - `alarms` -> N, then N lines of Alarm.toString()
 * - `exit` -> closes server session cleanly
 */
class MonicaAsciiClient(
    private val host: String,
    private val port: Int = 8051,
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 15_000
) : MonicaDataSource {

    private val ioMutex = Mutex()
    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    override fun isConnected(): Boolean {
        val s = socket
        return s != null && s.isConnected && !s.isClosed
    }

    override suspend fun connect() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            openSocketLocked()
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                writer?.let {
                    it.write("exit\n")
                    it.flush()
                }
            } catch (_: Exception) {
                // Best effort graceful exit
            }
            closeSocketLocked()
        }
    }

    private fun openSocketLocked() {
        closeSocketLocked()
        val s = Socket()
        s.connect(InetSocketAddress(host, port), connectTimeoutMs)
        s.soTimeout = readTimeoutMs
        s.tcpNoDelay = true
        socket = s
        reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
    }

    private fun closeSocketLocked() {
        try {
            reader?.close()
        } catch (_: Exception) {
        }
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        reader = null
        writer = null
        socket = null
    }

    private suspend fun <T> withConnection(block: (BufferedReader, BufferedWriter) -> T): T =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                if (!isConnected()) {
                    openSocketLocked()
                }
                try {
                    block(reader!!, writer!!)
                } catch (e: IOException) {
                    // Retry once after reconnect in case the server closed an idle socket
                    openSocketLocked()
                    try {
                        block(reader!!, writer!!)
                    } catch (retryEx: IOException) {
                        closeSocketLocked()
                        throw retryEx
                    }
                }
            }
        }

    private fun readLineOrThrow(r: BufferedReader): String =
        r.readLine() ?: throw IOException("MoniCA server closed the connection unexpectedly")

    override suspend fun fetchLeapSeconds(): Map<Long, Int> = withConnection { r, w ->
        w.write("leapseconds\n")
        w.flush()
        val count = readLineOrThrow(r).trim().toIntOrNull() ?: 0
        val result = LinkedHashMap<Long, Int>(count)
        repeat(count) {
            val parts = readLineOrThrow(r).split('\t')
            if (parts.size >= 2) {
                val epoch = parts[0].trim().toLongOrNull()
                val dutc = parts[1].trim().toIntOrNull()
                if (epoch != null && dutc != null) {
                    result[epoch] = dutc
                }
            }
        }
        BatTime.updateLeapSeconds(result)
        result
    }

    override suspend fun fetchAllPointNames(): List<String> = withConnection { r, w ->
        w.write("names\n")
        w.flush()
        val count = readLineOrThrow(r).trim().toIntOrNull() ?: 0
        val names = ArrayList<String>(count)
        repeat(count) {
            names.add(readLineOrThrow(r).trim())
        }
        names
    }

    override suspend fun fetchDetails(pointNames: List<String>): Map<String, PointMetadata> {
        if (pointNames.isEmpty()) return emptyMap()
        return withConnection { r, w ->
            w.write("details\n")
            w.write("${pointNames.size}\n")
            for (name in pointNames) {
                w.write("$name\n")
            }
            w.flush()

            val result = LinkedHashMap<String, PointMetadata>(pointNames.size)
            for (requested in pointNames) {
                val line = readLineOrThrow(r)
                val parsed = parseDetailsLine(line)
                if (parsed != null) {
                    result[parsed.fullName] = parsed
                } else {
                    result[requested] = PointMetadata(fullName = requested)
                }
            }
            result
        }
    }

    override suspend fun poll2(pointNames: List<String>): Map<String, PointSample> {
        if (pointNames.isEmpty()) return emptyMap()
        return withConnection { r, w ->
            w.write("poll2\n")
            w.write("${pointNames.size}\n")
            for (name in pointNames) {
                w.write("$name\n")
            }
            w.flush()

            val result = LinkedHashMap<String, PointSample>(pointNames.size)
            for (requested in pointNames) {
                val line = readLineOrThrow(r)
                val sample = parsePoll2Line(requested, line)
                result[requested] = sample
            }
            result
        }
    }

    override suspend fun fetchBetween(
        pointName: String,
        startBat: Long,
        endBat: Long,
        withAlarms: Boolean
    ): List<PointSample> = withConnection { r, w ->
        val startHex = BatTime.toHexBat(startBat)
        val endHex = BatTime.toHexBat(endBat)
        val suffix = if (withAlarms) " alarms" else ""
        w.write("between\n")
        w.write("$startHex $endHex $pointName$suffix\n")
        w.flush()

        readArchiveResponse(r, pointName, withAlarms)
    }

    override suspend fun fetchSince(
        pointName: String,
        sinceBat: Long,
        withAlarms: Boolean
    ): List<PointSample> = withConnection { r, w ->
        val sinceHex = BatTime.toHexBat(sinceBat)
        val suffix = if (withAlarms) " alarms" else ""
        w.write("since\n")
        w.write("$sinceHex $pointName$suffix\n")
        w.flush()

        readArchiveResponse(r, pointName, withAlarms)
    }

    override suspend fun fetchAlarms(): List<AlarmEntry> = withConnection { r, w ->
        w.write("alarms\n")
        w.flush()
        val count = readLineOrThrow(r).trim().toIntOrNull() ?: 0
        val list = ArrayList<AlarmEntry>(count)
        repeat(count) {
            val line = readLineOrThrow(r)
            val firstToken = line.substringBefore('\t').substringBefore(' ').trim()
            list.add(AlarmEntry(rawText = line, pointName = firstToken, summary = line))
        }
        list
    }

    private fun readArchiveResponse(
        r: BufferedReader,
        pointName: String,
        withAlarms: Boolean
    ): List<PointSample> {
        val header = readLineOrThrow(r).trim()
        if (header.startsWith("?")) {
            return emptyList()
        }
        val count = header.toIntOrNull() ?: return emptyList()
        val samples = ArrayList<PointSample>(count)
        repeat(count) {
            val line = readLineOrThrow(r)
            parseArchiveLine(pointName, line, withAlarms)?.let { samples.add(it) }
        }
        return samples
    }

    companion object {
        /**
         * Parse a `details` response line: `pointname\tperiodSec\t"units"\t"longDesc"`
         */
        internal fun parseDetailsLine(line: String): PointMetadata? {
            if (line.trim() == "?" || line.startsWith("?")) return null
            val parts = line.split('\t')
            if (parts.size < 4) return null
            val name = parts[0].trim()
            val period = parts[1].trim().toDoubleOrNull() ?: 0.0
            val units = parts[2].trim().removeSurrounding("\"")
            val desc = parts[3].trim().removeSurrounding("\"")
            return PointMetadata(
                fullName = name,
                periodSeconds = period,
                units = if (units == "null") "" else units,
                description = if (desc == "null") "" else desc
            )
        }

        /**
         * Parse a `poll2` response line: `pointname\tHEX_BAT\tvalue\tunits\tokBool`
         * Note: in `MoniCAServerASCII.poll2()`, the 5th column is `!pd.getAlarm()`, so `false` means alarming.
         */
        internal fun parsePoll2Line(requestedName: String, line: String): PointSample {
            if (line.startsWith("?")) {
                return PointSample.missing(requestedName)
            }
            val parts = line.split('\t')
            if (parts.size < 5) {
                return PointSample.missing(requestedName)
            }
            val pointName = parts[0].trim().ifEmpty { requestedName }
            val bat = BatTime.parseBat(parts[1]) ?: return PointSample.missing(pointName)
            val rawValue = parts[2].trim()
            val unitsRaw = parts[3].trim()
            val units = if (unitsRaw == "?" || unitsRaw == "null") "" else unitsRaw
            val ok = parts[4].trim().equals("true", ignoreCase = true)
            return PointSample(
                pointName = pointName,
                timestampBat = bat,
                timestampMillis = BatTime.batToEpochMillis(bat),
                rawValue = rawValue,
                numericValue = PointSample.parseNumericValue(rawValue),
                units = units,
                isAlarm = !ok,
                isMissing = rawValue == "?"
            )
        }

        /**
         * Parse a `between` or `since` response line: `HEX_BAT\tvalue[\talarmBool]`
         * Note: in `MoniCAServerASCII.between()/since()`, the optional 3rd column is `pd.getAlarm()`.
         */
        internal fun parseArchiveLine(
            pointName: String,
            line: String,
            withAlarms: Boolean
        ): PointSample? {
            val parts = line.split('\t')
            if (parts.size < 2) return null
            val bat = BatTime.parseBat(parts[0]) ?: return null
            val rawValue = parts[1].trim()
            val isAlarm = if (withAlarms && parts.size >= 3) {
                parts[2].trim().equals("true", ignoreCase = true)
            } else {
                false
            }
            return PointSample(
                pointName = pointName,
                timestampBat = bat,
                timestampMillis = BatTime.batToEpochMillis(bat),
                rawValue = rawValue,
                numericValue = PointSample.parseNumericValue(rawValue),
                isAlarm = isAlarm,
                isMissing = rawValue == "?"
            )
        }
    }
}
