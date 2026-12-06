package au.csiro.atnf.monica.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatTimeTest {

    @Test
    fun roundTripEpochMillisAndBat() {
        val epochMs = 1_700_000_000_000L // 2023-11-14T22:13:20Z (dUTC = 37)
        val bat = BatTime.epochMillisToBat(epochMs)
        val expectedBat = (epochMs * 1000L) + 37_000_000L + BatTime.BAT_1970
        assertEquals(expectedBat, bat)
        assertEquals(epochMs, BatTime.batToEpochMillis(bat))
    }

    @Test
    fun hexBatFormatAndParse() {
        val bat = 5_206_716_837_000_000L
        val hex = BatTime.toHexBat(bat)
        assertTrue(hex.startsWith("0x"))
        assertEquals(bat, BatTime.parseBat(hex))
    }

    @Test
    fun parsePoll2LineHandlesNormalAndAlarmStates() {
        val okLine = "ca01.cryo.stage1Temp\t0x127f8c9a123456\t68.42\tK\ttrue"
        val okSample = MonicaAsciiClient.parsePoll2Line("ca01.cryo.stage1Temp", okLine)
        assertEquals("ca01.cryo.stage1Temp", okSample.pointName)
        assertEquals("68.42", okSample.rawValue)
        assertEquals(68.42, okSample.numericValue!!, 1e-6)
        assertEquals("K", okSample.units)
        assertFalse(okSample.isAlarm)
        assertFalse(okSample.isMissing)

        // In MoniCAServerASCII.poll2(), column 5 is !pd.getAlarm(), so false => alarming
        val alarmLine = "ca01.cryo.stage1Temp\t0x127f8c9a123456\t78.90\tK\tfalse"
        val alarmSample = MonicaAsciiClient.parsePoll2Line("ca01.cryo.stage1Temp", alarmLine)
        assertTrue(alarmSample.isAlarm)
    }

    @Test
    fun parseArchiveLineHandlesAlarmsFlag() {
        val line = "0x127f8c9a123456\t31.5\ttrue"
        val sample = MonicaAsciiClient.parseArchiveLine("site.weather.windSpeed", line, withAlarms = true)
        assertNotNull(sample)
        assertEquals(31.5, sample!!.numericValue!!, 1e-6)
        assertTrue(sample.isAlarm)
    }

    @Test
    fun parseDetailsLineExtractsUnitsAndDescription() {
        val line = "site.weather.temp\t5.0\t\"C\"\t\"Ambient Air Temperature\""
        val meta = MonicaAsciiClient.parseDetailsLine(line)
        assertNotNull(meta)
        assertEquals("site.weather.temp", meta!!.fullName)
        assertEquals("site", meta.source)
        assertEquals("weather.temp", meta.pointName)
        assertEquals(5.0, meta.periodSeconds, 1e-6)
        assertEquals("C", meta.units)
        assertEquals("Ambient Air Temperature", meta.description)
    }
}
