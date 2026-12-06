package au.csiro.atnf.monica.protocol

import au.csiro.atnf.monica.model.AlarmEntry
import au.csiro.atnf.monica.model.PointMetadata
import au.csiro.atnf.monica.model.PointSample
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Built-in simulated MoniCA observatory server (modeled after ATCA: antennas ca01..ca06 + site weather)
 * so the user can explore Point Tables and Time Series Graphs immediately without a live server.
 */
class DemoMonicaDataSource : MonicaDataSource {

    private data class SimPointDef(
        val fullName: String,
        val units: String,
        val description: String,
        val periodSeconds: Double,
        val baseValue: Double,
        val amplitude: Double,
        val freqRadPerSec: Double,
        val phase: Double,
        val alarmHigh: Double? = null,
        val alarmLow: Double? = null,
        val decimals: Int = 2,
        val stringProvider: ((Long) -> Pair<String, Boolean>)? = null
    )

    private var connected = false
    private val pointDefs: Map<String, SimPointDef> = buildCatalog()

    private fun buildCatalog(): Map<String, SimPointDef> {
        val list = mutableListOf<SimPointDef>()
        val antennas = listOf("ca01", "ca02", "ca03", "ca04", "ca05", "ca06")
        antennas.forEachIndexed { idx, ant ->
            val phase = idx * 0.65
            list += SimPointDef(
                fullName = "$ant.ant.az",
                units = "deg",
                description = "Antenna Azimuth",
                periodSeconds = 2.0,
                baseValue = 142.5 + idx * 0.02,
                amplitude = 35.0,
                freqRadPerSec = 0.0018,
                phase = 0.0,
                decimals = 3
            )
            list += SimPointDef(
                fullName = "$ant.ant.el",
                units = "deg",
                description = "Antenna Elevation",
                periodSeconds = 2.0,
                baseValue = 54.0 + idx * 0.01,
                amplitude = 18.0,
                freqRadPerSec = 0.0012,
                phase = 0.4,
                alarmLow = 15.0,
                decimals = 3
            )
            list += SimPointDef(
                fullName = "$ant.ant.driveState",
                units = "",
                description = "Antenna Drive State",
                periodSeconds = 2.0,
                baseValue = 1.0,
                amplitude = 0.0,
                freqRadPerSec = 0.0,
                phase = phase,
                stringProvider = { epochMs ->
                    if (ant == "ca06" && ((epochMs / 15_000L) % 4L == 0L)) {
                        "STOW" to true
                    } else {
                        "TRACK" to false
                    }
                }
            )
            list += SimPointDef(
                fullName = "$ant.cryo.stage1Temp",
                units = "K",
                description = "Cryo Stage 1 Temperature",
                periodSeconds = 5.0,
                baseValue = 68.0 + idx * 1.4,
                amplitude = 2.6,
                freqRadPerSec = 0.0045,
                phase = phase,
                alarmHigh = 76.5,
                decimals = 2
            )
            list += SimPointDef(
                fullName = "$ant.cryo.stage2Temp",
                units = "K",
                description = "Cryo Stage 2 Temperature",
                periodSeconds = 5.0,
                baseValue = 14.8 + idx * 0.35,
                amplitude = 0.9,
                freqRadPerSec = 0.0032,
                phase = phase + 1.1,
                alarmHigh = 17.0,
                decimals = 2
            )
            list += SimPointDef(
                fullName = "$ant.rx.tsys",
                units = "K",
                description = "System Temperature (Tsys)",
                periodSeconds = 2.0,
                baseValue = 28.5 + idx * 1.1,
                amplitude = 4.2,
                freqRadPerSec = 0.0065,
                phase = phase + 0.3,
                alarmHigh = 37.0,
                decimals = 1
            )
            list += SimPointDef(
                fullName = "$ant.rx.loLock",
                units = "",
                description = "Local Oscillator Lock",
                periodSeconds = 2.0,
                baseValue = 1.0,
                amplitude = 0.0,
                freqRadPerSec = 0.0,
                phase = phase,
                stringProvider = { _ -> "LOCKED" to false }
            )
        }

        // Site weather & infrastructure points
        list += SimPointDef(
            fullName = "site.weather.temp",
            units = "C",
            description = "Ambient Air Temperature",
            periodSeconds = 5.0,
            baseValue = 24.5,
            amplitude = 6.5,
            freqRadPerSec = 0.0006,
            phase = 0.2,
            alarmHigh = 38.0,
            decimals = 1
        )
        list += SimPointDef(
            fullName = "site.weather.humidity",
            units = "%",
            description = "Relative Humidity",
            periodSeconds = 5.0,
            baseValue = 48.0,
            amplitude = 14.0,
            freqRadPerSec = 0.0005,
            phase = 1.7,
            alarmHigh = 85.0,
            decimals = 1
        )
        list += SimPointDef(
            fullName = "site.weather.windSpeed",
            units = "km/h",
            description = "Wind Speed (10m Mast)",
            periodSeconds = 2.0,
            baseValue = 19.0,
            amplitude = 12.5,
            freqRadPerSec = 0.009,
            phase = 0.8,
            alarmHigh = 30.0,
            decimals = 1
        )
        list += SimPointDef(
            fullName = "site.weather.pressure",
            units = "hPa",
            description = "Barometric Pressure",
            periodSeconds = 10.0,
            baseValue = 1013.2,
            amplitude = 2.1,
            freqRadPerSec = 0.0003,
            phase = 0.0,
            decimals = 1
        )
        list += SimPointDef(
            fullName = "site.power.load",
            units = "kW",
            description = "Site Power Load",
            periodSeconds = 5.0,
            baseValue = 118.0,
            amplitude = 9.5,
            freqRadPerSec = 0.0025,
            phase = 2.1,
            alarmHigh = 145.0,
            decimals = 1
        )

        return list.associateBy { it.fullName }
    }

    override suspend fun connect() {
        delay(120)
        connected = true
    }

    override suspend fun disconnect() {
        connected = false
    }

    override fun isConnected(): Boolean = connected

    override suspend fun fetchLeapSeconds(): Map<Long, Int> = emptyMap()

    override suspend fun fetchAllPointNames(): List<String> = pointDefs.keys.sorted()

    override suspend fun fetchDetails(pointNames: List<String>): Map<String, PointMetadata> {
        return pointNames.associateWith { name ->
            val def = pointDefs[name]
            if (def != null) {
                PointMetadata(
                    fullName = def.fullName,
                    periodSeconds = def.periodSeconds,
                    units = def.units,
                    description = def.description
                )
            } else {
                PointMetadata(fullName = name)
            }
        }
    }

    override suspend fun poll2(pointNames: List<String>): Map<String, PointSample> {
        val nowMs = System.currentTimeMillis()
        return pointNames.associateWith { name ->
            val def = pointDefs[name]
            if (def == null) {
                PointSample.missing(name)
            } else {
                evaluateSample(def, nowMs)
            }
        }
    }

    override suspend fun fetchBetween(
        pointName: String,
        startBat: Long,
        endBat: Long,
        withAlarms: Boolean
    ): List<PointSample> {
        val def = pointDefs[pointName] ?: return emptyList()
        val startMs = BatTime.batToEpochMillis(startBat)
        val endMs = BatTime.batToEpochMillis(endBat)
        if (endMs <= startMs) return emptyList()

        val spanMs = endMs - startMs
        val targetSamples = 160
        val stepMs = maxOf((def.periodSeconds * 1000.0).toLong().coerceAtLeast(1000L), spanMs / targetSamples)

        val result = ArrayList<PointSample>()
        var t = startMs
        while (t <= endMs) {
            result.add(evaluateSample(def, t))
            t += stepMs
        }
        return result
    }

    override suspend fun fetchSince(
        pointName: String,
        sinceBat: Long,
        withAlarms: Boolean
    ): List<PointSample> {
        val nowBat = BatTime.epochMillisToBat(System.currentTimeMillis())
        return fetchBetween(pointName, sinceBat, nowBat, withAlarms)
    }

    override suspend fun fetchAlarms(): List<AlarmEntry> {
        val nowMs = System.currentTimeMillis()
        return pointDefs.values.mapNotNull { def ->
            val sample = evaluateSample(def, nowMs)
            if (sample.isAlarm) {
                AlarmEntry(
                    rawText = "${def.fullName}\t${sample.rawValue} ${def.units}",
                    pointName = def.fullName,
                    summary = "${def.description}: ${sample.rawValue} ${def.units}".trim()
                )
            } else {
                null
            }
        }
    }

    private fun evaluateSample(def: SimPointDef, epochMs: Long): PointSample {
        val bat = BatTime.epochMillisToBat(epochMs)
        val stringFn = def.stringProvider
        if (stringFn != null) {
            val (strVal, alarm) = stringFn(epochMs)
            return PointSample(
                pointName = def.fullName,
                timestampBat = bat,
                timestampMillis = epochMs,
                rawValue = strVal,
                numericValue = null,
                units = def.units,
                isAlarm = alarm,
                isMissing = false
            )
        }

        val tSec = epochMs / 1000.0
        val primary = sin(tSec * def.freqRadPerSec + def.phase) * def.amplitude
        val harmonic = cos(tSec * def.freqRadPerSec * 3.1 + def.phase * 1.7) * (def.amplitude * 0.18)
        val value = def.baseValue + primary + harmonic

        val alarm = (def.alarmHigh != null && value > def.alarmHigh) ||
            (def.alarmLow != null && value < def.alarmLow)

        val formatted = String.format(Locale.US, "%.${def.decimals}f", value)
        return PointSample(
            pointName = def.fullName,
            timestampBat = bat,
            timestampMillis = epochMs,
            rawValue = formatted,
            numericValue = value,
            units = def.units,
            isAlarm = alarm,
            isMissing = false
        )
    }
}
