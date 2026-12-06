package au.csiro.atnf.monica.protocol

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Binary Atomic Time (BAT) conversion utilities matching `atnf.atoms.time.AbsTime`
 * and `atnf.atoms.time.DUTC` from the MoniCA server.
 *
 * BAT is microseconds since MJD 0 (1858-11-17T00:00:00 TAI), so:
 *   BAT_1970 = 40587 * 86400 * 1_000_000 = 3_506_716_800_000_000L
 *   bat = epochMillis * 1000L + dUTC(epochMillis) * 1_000_000L + BAT_1970
 */
object BatTime {
    const val BAT_1970: Long = 3_506_716_800_000_000L
    private const val MJD_1970: Long = 40587L
    private const val MILLIS_PER_DAY: Long = 86_400_000L
    private const val MICROS_PER_SECOND: Long = 1_000_000L

    /**
     * Leap-second table: list of (epochMillis, dUtcSeconds) sorted descending by epochMillis.
     * Seeded with the same table as `atnf.atoms.time.DUTC` and optionally refreshed via `leapseconds`.
     */
    @Volatile
    private var leapSecondsDesc: List<Pair<Long, Int>> = listOf(
        57754L to 37, // 2017-01-01
        57204L to 36, // 2015-07-01
        56109L to 35, // 2012-07-01
        54832L to 34, // 2009-01-01
        53736L to 33, // 2006-01-01
        51179L to 32, // 1999-01-01
        50630L to 31, // 1997-07-01
        50083L to 30, // 1996-01-01
        49534L to 29, // 1994-07-01
        49169L to 28, // 1993-07-01
        48804L to 27, // 1992-07-01
        48257L to 26, // 1991-01-01
        47892L to 25, // 1990-01-01
        47161L to 24, // 1988-01-01
        46247L to 23, // 1985-07-01
        45516L to 22, // 1983-07-01
        45151L to 21, // 1982-07-01
        44786L to 20, // 1981-07-01
        44239L to 19, // 1980-01-01
        43874L to 18, // 1979-01-01
        43509L to 17, // 1978-01-01
        43144L to 16, // 1977-01-01
        42778L to 15, // 1976-01-01
        42413L to 14, // 1975-01-01
        42048L to 13, // 1974-01-01
        41683L to 12, // 1973-01-01
        41499L to 11, // 1972-07-01
        41317L to 10  // 1972-01-01
    ).map { (mjd, dutc) -> ((mjd - MJD_1970) * MILLIS_PER_DAY) to dutc }

    private val utcFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)

    private val utcShortTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC)

    private val utcDayTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneOffset.UTC)

    /** Update the leap-second table from the server's `leapseconds` response. */
    fun updateLeapSeconds(entries: Map<Long, Int>) {
        if (entries.isNotEmpty()) {
            leapSecondsDesc = entries.entries
                .sortedByDescending { it.key }
                .map { it.key to it.value }
        }
    }

    /** Return dUTC (seconds) applicable at the given Unix epoch time in milliseconds. */
    fun dUtcForEpochMillis(epochMillis: Long): Int {
        for ((thresholdMillis, dutc) in leapSecondsDesc) {
            if (epochMillis >= thresholdMillis) {
                return dutc
            }
        }
        return 0
    }

    /** Return dUTC (seconds) applicable at the given BAT timestamp (microseconds). */
    fun dUtcForBat(bat: Long): Int {
        for ((thresholdMillis, dutc) in leapSecondsDesc) {
            val thresholdBat = thresholdMillis * 1000L + dutc * MICROS_PER_SECOND + BAT_1970
            if (bat >= thresholdBat) {
                return dutc
            }
        }
        return 0
    }

    /** Convert Unix epoch milliseconds to BAT microseconds. */
    fun epochMillisToBat(epochMillis: Long): Long {
        val dutc = dUtcForEpochMillis(epochMillis)
        return (epochMillis * 1000L) + (dutc * MICROS_PER_SECOND) + BAT_1970
    }

    /** Convert BAT microseconds to Unix epoch milliseconds. */
    fun batToEpochMillis(bat: Long): Long {
        if (bat <= 0L) return 0L
        val dutc = dUtcForBat(bat)
        return (bat - (dutc * MICROS_PER_SECOND) - BAT_1970) / 1000L
    }

    /** Format BAT as MoniCA HEX_BAT (e.g. `0x123456789abcdef`). */
    fun toHexBat(bat: Long): String = "0x" + bat.toString(16)

    /** Parse a MoniCA HEX_BAT (`0x...`) or decimal BAT string into BAT microseconds. */
    fun parseBat(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "?") return null
        return try {
            if (trimmed.startsWith("0x", ignoreCase = true)) {
                java.lang.Long.parseUnsignedLong(trimmed.substring(2), 16)
            } else {
                java.lang.Long.parseUnsignedLong(trimmed, 10)
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun formatUtcFull(epochMillis: Long): String {
        if (epochMillis <= 0L) return "--"
        return utcFormatter.format(Instant.ofEpochMilli(epochMillis)) + " UTC"
    }

    fun formatUtcAxis(epochMillis: Long, spanMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val instant = Instant.ofEpochMilli(epochMillis)
        return if (spanMillis >= 24 * 60 * 60 * 1000L) {
            utcDayTimeFormatter.format(instant)
        } else {
            utcShortTimeFormatter.format(instant)
        }
    }
}
