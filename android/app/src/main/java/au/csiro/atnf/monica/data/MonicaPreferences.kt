package au.csiro.atnf.monica.data

import android.content.Context
import au.csiro.atnf.monica.model.PlotStyle
import au.csiro.atnf.monica.model.PointTableConfig
import au.csiro.atnf.monica.model.ServerProfile
import au.csiro.atnf.monica.model.TimeSeriesConfig
import au.csiro.atnf.monica.model.ValueMarker
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists server profiles, saved Point Tables, and saved Time Series views in SharedPreferences.
 */
class MonicaPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("monica_android_prefs", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadServers(): List<ServerProfile> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return defaultServers()
        return runCatching { json.decodeFromString<List<ServerProfile>>(raw) }
            .getOrElse { defaultServers() }
            .ifEmpty { defaultServers() }
    }

    fun saveServers(servers: List<ServerProfile>) {
        prefs.edit().putString(KEY_SERVERS, json.encodeToString(servers)).apply()
    }

    fun loadActiveServerId(): String =
        prefs.getString(KEY_ACTIVE_SERVER, DEFAULT_DEMO_ID) ?: DEFAULT_DEMO_ID

    fun saveActiveServerId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_SERVER, id).apply()
    }

    fun loadPointTables(): List<PointTableConfig> {
        val raw = prefs.getString(KEY_TABLES, null) ?: return defaultPointTables()
        return runCatching { json.decodeFromString<List<PointTableConfig>>(raw) }
            .getOrElse { defaultPointTables() }
            .ifEmpty { defaultPointTables() }
    }

    fun savePointTables(tables: List<PointTableConfig>) {
        prefs.edit().putString(KEY_TABLES, json.encodeToString(tables)).apply()
    }

    fun loadTimeSeries(): List<TimeSeriesConfig> {
        val raw = prefs.getString(KEY_TIMESERIES, null) ?: return defaultTimeSeries()
        return runCatching { json.decodeFromString<List<TimeSeriesConfig>>(raw) }
            .getOrElse { defaultTimeSeries() }
            .ifEmpty { defaultTimeSeries() }
    }

    fun saveTimeSeries(configs: List<TimeSeriesConfig>) {
        prefs.edit().putString(KEY_TIMESERIES, json.encodeToString(configs)).apply()
    }

    companion object {
        private const val KEY_SERVERS = "servers_v1"
        private const val KEY_ACTIVE_SERVER = "active_server_v1"
        private const val KEY_TABLES = "point_tables_v1"
        private const val KEY_TIMESERIES = "time_series_v1"

        const val DEFAULT_DEMO_ID = "demo-atca"

        fun defaultServers(): List<ServerProfile> = listOf(
            ServerProfile(
                id = DEFAULT_DEMO_ID,
                name = "Simulated ATCA Observatory (Demo)",
                host = "demo.local",
                port = 8051,
                isDemo = true
            ),
            ServerProfile(
                id = "localhost-monica",
                name = "Localhost MoniCA (Emulator)",
                host = "10.0.2.2",
                port = 8051,
                isDemo = false
            )
        )

        fun defaultPointTables(): List<PointTableConfig> = listOf(
            PointTableConfig(
                id = "table-antennas",
                title = "Antenna Summary",
                sources = listOf("ca01", "ca02", "ca03", "ca04", "ca05", "ca06"),
                points = listOf(
                    "ant.driveState",
                    "ant.az",
                    "ant.el",
                    "-",
                    "cryo.stage1Temp",
                    "cryo.stage2Temp",
                    "-",
                    "rx.tsys",
                    "rx.loLock"
                )
            ),
            PointTableConfig(
                id = "table-weather",
                title = "Site Weather & Power",
                sources = listOf("site"),
                points = listOf(
                    "weather.temp",
                    "weather.humidity",
                    "weather.windSpeed",
                    "weather.pressure",
                    "-",
                    "power.load"
                )
            )
        )

        fun defaultTimeSeries(): List<TimeSeriesConfig> = listOf(
            TimeSeriesConfig(
                id = "ts-cryo",
                title = "Cryo Stage 1 Temps",
                pointNames = listOf(
                    "ca01.cryo.stage1Temp",
                    "ca02.cryo.stage1Temp",
                    "ca03.cryo.stage1Temp"
                ),
                spanMillis = 15 * 60 * 1000L,
                isLive = true,
                autoScale = true,
                includeZero = false,
                plotStyle = PlotStyle.LINES,
                yAxisLabel = "K",
                markers = listOf(
                    ValueMarker(label = "Alarm High", value = 76.5, colorArgb = 0xFFE53935L)
                )
            ),
            TimeSeriesConfig(
                id = "ts-weather",
                title = "Site Wind & Temp",
                pointNames = listOf(
                    "site.weather.windSpeed",
                    "site.weather.temp"
                ),
                spanMillis = 30 * 60 * 1000L,
                isLive = true,
                autoScale = true,
                includeZero = true,
                plotStyle = PlotStyle.LINES_AND_DOTS,
                yAxisLabel = "km/h / C",
                markers = listOf(
                    ValueMarker(label = "Wind Limit", value = 30.0, colorArgb = 0xFFFF9800L)
                )
            )
        )
    }
}
