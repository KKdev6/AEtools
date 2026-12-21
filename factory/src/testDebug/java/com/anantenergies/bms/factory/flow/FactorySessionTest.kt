package com.anantenergies.bms.factory.flow

import com.anantenergies.bms.ble.GattLinkFactory
import com.anantenergies.bms.factory.apply.ApplyResult
import com.anantenergies.bms.factory.checklist.ChecklistInput
import com.anantenergies.bms.factory.checklist.PackLogEntry
import com.anantenergies.bms.factory.model.BmsModels
import com.anantenergies.bms.factory.model.JbdSetting
import com.anantenergies.bms.factory.model.PackModel
import com.anantenergies.bms.factory.sim.SettingsFault
import com.anantenergies.bms.factory.sim.SimulatedSettingsBoard
import com.anantenergies.bms.factory.sim.SimulatedSettingsLink
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole apply flow the screens drive, against the simulated SP17S005. */
class FactorySessionTest {
    private val board = SimulatedSettingsBoard()
    private val device = Board("Simulated SP17S005", "SI:MU:LA:TE:D0:02")
    private val details = PackDetails(PackModel.V60_32AH, packNumber = "P-0042", testedAh = 28.6)

    @Test
    fun `one pack from connect to read back after writing, with settings saved and the link kept`() = runTest {
        val session = session()
        session.connect(device)
        val entered = session.step.value as Step.EnterDetails
        assertEquals(BmsModels.SP17S005, entered.profile)
        assertEquals("SP17S005P17S50A", entered.boardName)

        session.review(details)
        val review = session.step.value as Step.Review
        assertEquals(3900, review.plan.backup[JbdSetting.BALANCE_VOLTAGE])
        assertEquals(2860, review.plan.writes.single { it.setting == JbdSetting.DESIGN_CAPACITY }.raw)

        session.apply()
        val applied = session.step.value as Step.Applied
        assertTrue((applied.result as ApplyResult.Applied).passed)
        assertFalse(board.settingsMode)
        assertEquals(4140, board.stored(JbdSetting.BALANCE_VOLTAGE.address))

        session.startChecklist()
        assertTrue(session.step.value is Step.Checklist)
    }

    @Test
    fun `unknown board goes nowhere near writing`() = runTest {
        board.boardName = "DB24SA08"
        val session = session()
        session.connect(device)
        assertTrue(session.step.value is Step.UnknownBoard)
        session.review(details)
        session.apply()
        assertTrue(session.step.value is Step.UnknownBoard)
        assertEquals(3900, board.stored(JbdSetting.BALANCE_VOLTAGE.address))
    }

    @Test
    fun `refused write shows the failure and retry starts from a fresh read`() = runTest {
        board.fault = SettingsFault.REFUSE_WRITE
        val session = session()
        session.connect(device)
        session.review(details)
        session.apply()
        val failed = (session.step.value as Step.Applied).result as ApplyResult.Failed
        assertEquals(JbdSetting.BALANCE_VOLTAGE, failed.setting)
        assertFalse(failed.saved)

        board.fault = SettingsFault.NONE
        session.retry()
        assertTrue(session.step.value is Step.EnterDetails)
    }

    @Test
    fun `40 A board can't reach the checklist or the log sheet`() = runTest {
        board.fault = SettingsFault.LOW_RATED_BOARD
        val session = session()
        session.connect(device)
        session.review(details)
        session.apply()
        val result = (session.step.value as Step.Applied).result as ApplyResult.Applied
        assertEquals(40.0, result.wrongBoardRating!!, 0.001)
        assertFalse(result.passed)

        session.startChecklist()
        assertTrue(session.step.value is Step.Applied)
        assertEquals(emptyList<PackLogEntry>(), logged)
    }

    @Test
    fun `a value that doesn't stick is caught by the re-read and can't reach the checklist`() = runTest {
        board.fault = SettingsFault.VALUE_DOES_NOT_STICK
        val session = session()
        session.connect(device)
        session.review(details)
        session.apply()
        val result = (session.step.value as Step.Applied).result as ApplyResult.Applied
        assertEquals(listOf(JbdSetting.BALANCE_VOLTAGE), result.mismatches.map { it.setting })

        session.startChecklist()
        assertTrue(session.step.value is Step.Applied)
        assertEquals(emptyList<PackLogEntry>(), logged)
    }

    @Test
    fun `a failed write isn't logged`() = runTest {
        board.fault = SettingsFault.REFUSE_WRITE
        val session = session()
        session.connect(device)
        session.review(details)
        session.apply()
        session.startChecklist()
        assertTrue(session.step.value is Step.Applied)
        assertEquals(emptyList<PackLogEntry>(), logged)
    }

    @Test
    fun `changing details from the review keeps what was typed`() = runTest {
        val session = session()
        session.connect(device)
        session.review(details)
        session.editDetails()
        assertEquals(details, (session.step.value as Step.EnterDetails).previous)
    }

    @Test
    fun `reset goes back to the board list`() = runTest {
        val session = session()
        session.connect(device)
        session.reset()
        assertEquals(Step.ChooseBoard, session.step.value)
    }

    private val logged = mutableListOf<PackLogEntry>()

    private fun TestScope.session(on: SimulatedSettingsBoard = board) = FactorySession(
        scope = backgroundScope,
        links = GattLinkFactory { _, _ -> SimulatedSettingsLink(on, backgroundScope) },
        log = null,
        logSheet = { logged += it },
        clock = { 1_793_000_000_000 },
    )

    private suspend fun FactorySession.throughApply() {
        connect(device)
        review(details)
        apply()
    }

    @Test
    fun `checklist reads live values and the three fields are all a pass needs`() = runTest {
        val session = session()
        session.throughApply()
        session.startChecklist()
        val checklist = session.step.value as Step.Checklist
        assertTrue(checklist.auto.toString(), checklist.auto.all { it.passed })
        assertEquals(8, checklist.live!!.deltaMillivolts)

        session.saveChecklist(ChecklistInput("Ravi", 62.0, 12))
        val entry = (session.step.value as Step.Logged).entry
        assertTrue(entry.problems.toString(), entry.passed)
        assertEquals(listOf(entry), logged)
        assertEquals("P-0042", entry.packNumber)
        assertEquals("SP17S005P17S50A", entry.bmsModel)
        assertEquals(4140, entry.readBack[JbdSetting.BALANCE_VOLTAGE])
    }

    @Test
    fun `a warm sensor is logged as a fail`() = runTest {
        board.temperatures = listOf(26.0, 26.0, 35.0)
        val session = session()
        session.throughApply()
        session.startChecklist()
        session.saveChecklist(ChecklistInput("Ravi", 62.0, 12))
        val entry = logged.single()
        assertFalse(entry.passed)
        assertEquals(1, entry.problems.size)
        assertTrue(entry.problems.single().startsWith("Temperature sensors"))
    }

    @Test
    fun `DB20SA02 pack from connect to the log sheet in a staff build`() = runTest {
        val db20 = SimulatedSettingsBoard.db20sa02()
        val session = session(on = db20)
        session.connect(device)
        val entered = session.step.value as Step.EnterDetails
        assertEquals(BmsModels.DB20SA02, entered.profile)

        session.review(PackDetails(PackModel.DB20SA02_60V_32AH, packNumber = "P-0100", testedAh = 28.4))
        session.apply()
        assertTrue(((session.step.value as Step.Applied).result as ApplyResult.Applied).passed)

        session.startChecklist()
        val checklist = session.step.value as Step.Checklist
        assertEquals("Charge balance on, Switch off, RTC on", checklist.auto[3].label)
        assertTrue(checklist.auto.toString(), checklist.auto.all { it.passed })

        session.saveChecklist(ChecklistInput("Ravi", 62.0, 12))
        val entry = logged.single()
        assertTrue(entry.problems.toString(), entry.passed)
        assertEquals("DB20SA02L2050A", entry.bmsModel)
        assertEquals("60V NMC DB20SA02 card Rev 4.0", entry.cardRevision)
        assertEquals(0x004E, entry.readBack[JbdSetting.FUNCTIONS])
    }

    @Test
    fun `a delta over 15 mV is logged as a fail`() = runTest {
        val session = session()
        session.throughApply()
        session.startChecklist()
        session.saveChecklist(ChecklistInput("Ravi", 62.0, 16))
        val entry = logged.single()
        assertFalse(entry.passed)
        assertEquals(listOf("End-of-charge delta 16 mV is over 15 mV"), entry.problems)
    }
}
