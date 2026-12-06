package au.csiro.atnf.monica.protocol

import au.csiro.atnf.monica.model.AlarmEntry
import au.csiro.atnf.monica.model.PointMetadata
import au.csiro.atnf.monica.model.PointSample

/**
 * Abstraction over a MoniCA data backend — implemented by both [MonicaAsciiClient]
 * (real TCP connection to `MoniCAServerASCII`) and [DemoMonicaDataSource] (built-in simulator).
 */
interface MonicaDataSource {
    suspend fun connect()
    suspend fun disconnect()
    fun isConnected(): Boolean

    suspend fun fetchLeapSeconds(): Map<Long, Int>
    suspend fun fetchAllPointNames(): List<String>
    suspend fun fetchDetails(pointNames: List<String>): Map<String, PointMetadata>
    suspend fun poll2(pointNames: List<String>): Map<String, PointSample>
    suspend fun fetchBetween(
        pointName: String,
        startBat: Long,
        endBat: Long,
        withAlarms: Boolean = true
    ): List<PointSample>

    suspend fun fetchSince(
        pointName: String,
        sinceBat: Long,
        withAlarms: Boolean = true
    ): List<PointSample>

    suspend fun fetchAlarms(): List<AlarmEntry>
}
