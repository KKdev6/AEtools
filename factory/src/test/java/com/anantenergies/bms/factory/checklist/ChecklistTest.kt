package com.anantenergies.bms.factory.checklist

import com.anantenergies.bms.factory.model.BmsModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistTest {
    private val profile = BmsModels.SP17S005
    private val live = LiveReading(16, List(15) { 4.130 } + 4.138, listOf(26.1, 25.4, 27.0))

    @Test
    fun `a good pack passes both checks`() {
        val checks = Checklist.automatic(profile, live)
        assertEquals(listOf("16 cells", "Temperature sensors at room temperature (±3 °C)"), checks.map { it.label })
        assertTrue(checks.toString(), checks.all { it.passed })
        assertEquals(8, live.deltaMillivolts)
    }

    @Test
    fun `wrong cell count and a warm sensor are caught`() {
        val checks = Checklist.automatic(profile, LiveReading(15, List(15) { 4.13 }, listOf(26.0, 26.0, 34.0)))
        assertEquals(listOf(false, false), checks.map { it.passed })
        assertEquals("15 cells reported, 15 read", checks[0].detail)
        assertEquals("26.0 / 26.0 / 34.0 °C", checks[1].detail)
    }

    @Test
    fun `no live reading fails both checks`() {
        val checks = Checklist.automatic(profile, null)
        assertFalse(checks[0].passed)
        assertFalse(checks[1].passed)
        assertEquals("No live reading", checks[0].detail)
    }
}
