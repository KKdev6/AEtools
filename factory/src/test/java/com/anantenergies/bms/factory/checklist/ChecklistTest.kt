package com.anantenergies.bms.factory.checklist

import com.anantenergies.bms.factory.apply.ApplyResult
import com.anantenergies.bms.factory.apply.Mismatch
import com.anantenergies.bms.factory.model.BmsModelProfile
import com.anantenergies.bms.factory.model.BmsModels
import com.anantenergies.bms.factory.model.JbdSetting
import com.anantenergies.bms.factory.model.PackModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChecklistTest {
    @get:Rule val folder = TemporaryFolder()

    private val profile = BmsModels.SP17S005
    private val verified = ApplyResult.Applied(mapOf(JbdSetting.FUNCTIONS to 0x000E), emptyList(), null)
    private val live = LiveReading(16, List(15) { 4.130 } + 4.138, listOf(26.1, 25.4, 27.0))
    private val setByHand = PackModel.V60_32AH.preset.setByHand
    private val allDone = ChecklistInput(
        operator = "Ravi",
        resistanceMilliohm = 62.0,
        endOfChargeDeltaMv = 12,
        setByHandDone = setByHand.toSet(),
    )

    @Test
    fun `a good pack passes every automatic check`() {
        val auto = Checklist.automatic(profile, verified, live)
        assertTrue(auto.toString(), auto.all { it.passed })
        assertEquals(8, live.deltaMillivolts)
        assertEquals(emptyList<String>(), Checklist.problems(auto, allDone, setByHand))
    }

    @Test
    fun `wrong cell count, warm sensor, static balance and failed read-back are caught`() {
        val bad = ApplyResult.Applied(mapOf(JbdSetting.FUNCTIONS to 0x0006), listOf(Mismatch(JbdSetting.CELL_HIGH, 4200, 4250)), null)
        val auto = Checklist.automatic(profile, bad, LiveReading(15, List(15) { 4.13 }, listOf(26.0, 26.0, 34.0)))
        assertEquals(listOf(false, false, false, false), auto.map { it.passed })
    }

    @Test
    fun `no live reading fails the cell and temperature checks`() {
        val auto = Checklist.automatic(profile, verified, null)
        assertFalse(auto[0].passed)
        assertFalse(auto[1].passed)
    }

    @Test
    fun `missing inputs, an unconfirmed set-by-hand item and a high delta are listed`() {
        val auto = Checklist.automatic(profile, verified, live)
        val problems = Checklist.problems(
            auto,
            ChecklistInput("", null, 34),
            listOf("Example item set in the JBD app"),
        )
        assertEquals(
            listOf(
                "Not confirmed: Example item set in the JBD app",
                "Operator name missing",
                "Pack resistance missing",
                "End-of-charge delta 34 mV is over 15 mV: top-balance with the NEEY",
            ),
            problems,
        )
        assertEquals(listOf("End-of-charge delta 20 mV is over 15 mV"), Checklist.problems(auto, allDone.copy(endOfChargeDeltaMv = 20), setByHand))
    }

    @Test
    fun `a delta of 15 mV passes and 16 mV fails, with the NEEY advice only over 30 mV`() {
        val auto = Checklist.automatic(profile, verified, live)
        fun problems(delta: Int) = Checklist.problems(auto, allDone.copy(endOfChargeDeltaMv = delta), setByHand)
        assertEquals(emptyList<String>(), problems(15))
        assertEquals(listOf("End-of-charge delta 16 mV is over 15 mV"), problems(16))
        assertEquals(listOf("End-of-charge delta 30 mV is over 15 mV"), problems(30))
        assertEquals(listOf("End-of-charge delta 31 mV is over 15 mV: top-balance with the NEEY"), problems(31))
    }

    @Test
    fun `the function check covers Switch off and RTC on only on the DB20SA02`() {
        fun functionsCheck(board: BmsModelProfile, functions: Int) =
            Checklist.automatic(board, ApplyResult.Applied(mapOf(JbdSetting.FUNCTIONS to functions), emptyList(), null), live)[3]
        assertEquals("Charge balance on", functionsCheck(profile, 0x000E).label)
        assertTrue(functionsCheck(profile, 0x000F).passed) // the SP17S005 doesn't care about Switch

        val db20 = BmsModels.DB20SA02
        assertEquals("Charge balance on, Switch off, RTC on", functionsCheck(db20, 0x004E).label)
        assertTrue(functionsCheck(db20, 0x004E).passed)
        assertFalse(functionsCheck(db20, 0x004F).passed) // Switch on
        assertFalse(functionsCheck(db20, 0x000E).passed) // RTC off
        assertFalse(functionsCheck(db20, 0x0046).passed) // static balance
    }

    @Test
    fun `the read-back check no longer mentions a power-cycle`() {
        assertEquals("All settings read back after writing", Checklist.automatic(profile, verified, live)[2].label)
    }

    @Test
    fun `log sheet rows line up with the header and read back`() {
        val store = PackLogStore(folder.root.resolve("pack-log.csv"))
        val entry = entry(packNumber = "P-0042, \"A\"", passed = true)
        store.append(entry)
        store.append(entry(packNumber = "P-0043", passed = false))

        val lines = store.file.readLines()
        assertEquals("\uFEFF" + PackLogCsv.line(PackLogCsv.header), lines[0])
        lines.forEach { assertEquals(PackLogCsv.header.size, PackLogCsv.parse(it).size) }
        val row = PackLogCsv.parse(lines[1])
        assertEquals("P-0042, \"A\"", row[2])
        assertEquals("4.140 V", row[PackLogCsv.header.indexOf("Balance voltage")])
        assertEquals("15 mV", row[PackLogCsv.header.indexOf("Balance accuracy")])
        assertEquals("16", row[PackLogCsv.header.indexOf("Cell count")])

        val packs = store.packs()
        assertEquals(listOf("P-0043", "P-0042, \"A\""), packs.map { it.packNumber })
        assertEquals(listOf("FAIL", "PASS"), packs.map { it.result })
    }

    @Test
    fun `new packs go to a new file, and the file from before 0_4 is listed but left alone`() {
        val old = folder.root.resolve("pack-log.csv")
        old.writeText(
            "﻿Date,Operator,Pack number,Pack model,BMS model,BMS MAC,Preset,Card revision,Tested Ah,R,D,L,Result,Problems,J2\n" +
                "2026-10-28 14:00,Ravi,P-0001,60V 32Ah (16S7P),S,A,P,C,28.6,62,12,8,PASS,,yes\n" +
                "2026-10-28 14:30,Ravi,P-0002,60V 32Ah (16S7P),S,A,P,C,28.6,62,12,8,FAIL,x,no\n",
        )
        val before = old.readText()
        val files = PackLogFiles(folder.root)
        assertEquals(listOf(LogFile(old, current = false, packs = 2, passed = 1)), files.list())

        files.current.append(entry(packNumber = "P-0003", passed = true))
        assertEquals(before, old.readText())
        assertEquals(
            listOf(
                LogFile(files.current.file, current = true, packs = 1, passed = 1),
                LogFile(old, current = false, packs = 2, passed = 1),
            ),
            files.list(),
        )
        assertEquals(listOf("P-0003"), files.current.packs().map { it.packNumber })
    }

    @Test
    fun `deleting removes only that file, and logging afterwards starts it again`() {
        val old = folder.root.resolve("pack-log.csv").apply { writeText("Date\n") }
        val other = folder.root.resolve("something-else.csv").apply { writeText("keep") }
        val files = PackLogFiles(folder.root)
        files.current.append(entry(packNumber = "P-0003", passed = true))

        assertTrue(files.delete(files.current.file))
        assertTrue(old.exists())
        assertEquals(emptyList<LoggedPack>(), files.current.packs())
        assertEquals(listOf(old), files.list().map { it.file })

        assertFalse("not a log file", files.delete(other))
        assertTrue(other.exists())
        assertFalse("already gone", files.delete(files.current.file))

        files.current.append(entry(packNumber = "P-0004", passed = true))
        assertEquals(PackLogCsv.line(PackLogCsv.header), files.current.file.readLines().first().removePrefix("﻿"))
        assertEquals(listOf("P-0004"), files.current.packs().map { it.packNumber })
    }

    @Test
    fun `a damaged row doesn't stop the log sheet from opening`() {
        val store = PackLogStore(folder.root.resolve("pack-log.csv"))
        store.file.writeText("header\nonly,three,cells\n")
        assertEquals(emptyList<LoggedPack>(), store.packs())
    }

    @Test
    fun `the log sheet has no columns for the operator's old ticks`() {
        assertFalse(PackLogCsv.header.any { it.startsWith("J2 plugged") || it.startsWith("Charger output") })
        assertEquals(PackLogCsv.header.size, PackLogCsv.row(entry(packNumber = "P", passed = true)).size)
    }

    private fun entry(packNumber: String, passed: Boolean) = PackLogEntry(
        time = 1_793_000_000_000, operator = "Ravi", packNumber = packNumber, packModel = "60V 32Ah (16S7P)",
        bmsModel = "SP17S005", bmsAddress = "A4:C1:38:12:34:56", preset = "60V 27–41Ah", cardRevision = "60V NMC card Rev 4.0",
        testedAh = 28.6, resistanceMilliohm = 62.0, endOfChargeDeltaMv = 12, liveDeltaMv = 8,
        auto = Checklist.automatic(profile, verified, live),
        setByHand = setByHand, setByHandDone = setByHand.toSet(), passed = passed, problems = emptyList(),
        readBack = mapOf(
            JbdSetting.BALANCE_VOLTAGE to 4140, JbdSetting.BALANCE_ACCURACY to 15, JbdSetting.CELL_COUNT to 16, JbdSetting.FUNCTIONS to 0x000E,
        ),
    )
}
