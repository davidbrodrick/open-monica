package au.csiro.atnf.monica.model

import kotlinx.serialization.Serializable

/**
 * Saved connection profile for a MoniCA server (ASCII TCP interface, default port 8051)
 * or the built-in simulated observatory demo server.
 */
@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8051,
    val isDemo: Boolean = false
)

/**
 * Metadata for a single monitor point, as returned by the MoniCA `details` command.
 * MoniCA full point names follow the `<source>.<pointName>` convention (e.g. `ca01.ant.az`).
 */
data class PointMetadata(
    val fullName: String,
    val periodSeconds: Double = 0.0,
    val units: String = "",
    val description: String = ""
) {
    val source: String
        get() = fullName.substringBefore('.', "")

    val pointName: String
        get() = fullName.substringAfter('.', fullName)
}

/**
 * A single monitor point reading, either from `poll2` (latest) or `between`/`since` (archive).
 */
data class PointSample(
    val pointName: String,
    val timestampBat: Long,
    val timestampMillis: Long,
    val rawValue: String,
    val numericValue: Double? = parseNumericValue(rawValue),
    val units: String = "",
    val isAlarm: Boolean = false,
    val isMissing: Boolean = false
) {
    companion object {
        fun missing(pointName: String): PointSample = PointSample(
            pointName = pointName,
            timestampBat = 0L,
            timestampMillis = 0L,
            rawValue = "?",
            numericValue = null,
            units = "",
            isAlarm = false,
            isMissing = true
        )

        fun parseNumericValue(raw: String): Double? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed == "?" || trimmed.equals("null", ignoreCase = true)) {
                return null
            }
            trimmed.toDoubleOrNull()?.let { return it }
            if (trimmed.equals("true", ignoreCase = true)) return 1.0
            if (trimmed.equals("false", ignoreCase = true)) return 0.0
            return null
        }
    }
}

/**
 * Configuration for a Point Table panel, mirroring MoniCA Java GUI's `ATPointTable`.
 * - `sources` define the columns (e.g. `ca01`, `ca02`, `ca03`, `site`).
 * - `points` define the rows (relative to source, e.g. `ant.az`, `ant.el`, or `"-"` for a spacer row).
 */
@Serializable
data class PointTableConfig(
    val id: String,
    val title: String,
    val sources: List<String>,
    val points: List<String>,
    val hiddenSources: Set<String> = emptySet()
) {
    val visibleSources: List<String>
        get() = sources.filter { it !in hiddenSources }
}

@Serializable
enum class PlotStyle(val label: String) {
    LINES("Lines"),
    DOTS("Dots"),
    LINES_AND_DOTS("Lines & Dots")
}

@Serializable
data class ValueMarker(
    val label: String,
    val value: Double,
    val colorArgb: Long = 0xFFE53935L
)

/**
 * Configuration for a Time Series panel, mirroring MoniCA Java GUI's `ATTimeSeries`.
 */
@Serializable
data class TimeSeriesConfig(
    val id: String,
    val title: String,
    val pointNames: List<String>,
    val spanMillis: Long = 15 * 60 * 1000L, // Default: 15 minutes
    val isLive: Boolean = true,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val autoScale: Boolean = true,
    val includeZero: Boolean = false,
    val manualMinY: Double? = null,
    val manualMaxY: Double? = null,
    val plotStyle: PlotStyle = PlotStyle.LINES,
    val allowLineBreaks: Boolean = true,
    val yAxisLabel: String = "",
    val markers: List<ValueMarker> = emptyList()
)

data class AlarmEntry(
    val rawText: String,
    val pointName: String,
    val summary: String
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}
