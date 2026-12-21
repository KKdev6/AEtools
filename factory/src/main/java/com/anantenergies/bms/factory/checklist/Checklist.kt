package com.anantenergies.bms.factory.checklist

import com.anantenergies.bms.factory.model.BmsModelProfile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the BMS reports live (registers 0x03 and 0x04). */
data class LiveReading(val cellCount: Int, val cellVoltages: List<Double>, val temperatures: List<Double>) {
    /** Highest minus lowest cell, mV. */
    val deltaMillivolts: Int?
        get() = if (cellVoltages.isEmpty()) null else ((cellVoltages.max() - cellVoltages.min()) * 1000).roundToInt()
}

/** One check the app does by itself on the live reading. */
data class AutoCheck(val label: String, val passed: Boolean, val detail: String)

/**
 * The checks shown on the Done screen after the settings were written and read back (owner decision,
 * 2026-12-21: nothing typed, nothing stored). The read-back itself covers every setting written.
 */
object Checklist {
    /** Room temperature: every enabled sensor within this of the sensors' average. */
    const val TEMPERATURE_SPREAD_C = 3.0

    fun automatic(profile: BmsModelProfile, live: LiveReading?): List<AutoCheck> {
        val cells = live?.let { "${it.cellCount} cells reported, ${it.cellVoltages.size} read" } ?: "No live reading"
        val temps = live?.temperatures.orEmpty()
        val average = temps.average()
        return listOf(
            AutoCheck(
                "${profile.cellCount} cells",
                live != null && live.cellCount == profile.cellCount && live.cellVoltages.size == profile.cellCount,
                cells,
            ),
            AutoCheck(
                "Temperature sensors at room temperature (±${TEMPERATURE_SPREAD_C.toInt()} °C)",
                temps.isNotEmpty() && temps.all { abs(it - average) <= TEMPERATURE_SPREAD_C },
                if (temps.isEmpty()) "No temperatures read" else temps.joinToString(" / ") { "%.1f".format(Locale.ROOT, it) } + " °C",
            ),
        )
    }
}
