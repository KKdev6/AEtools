package com.anantenergies.bms.factory.flow

import com.anantenergies.bms.ble.GattLinkFactory
import com.anantenergies.bms.factory.apply.ApplyResult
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

/** The whole apply flow the screens drive, against the simulated boards. */
class FactorySessionTest {
    private val board = SimulatedSettingsBoard()
    private val device = Board("Simulated SP17S005", "SI:MU:LA:TE:D0:02")
    private val pack = PackModel.V60_32AH

    @Test
    fun `one pack from connect to Done, with settings saved and the checks run`() = runTest {
        val session = session()
        session.connect(device)
        val entered = session.step.value as Step.EnterDetails
        assertEquals(BmsModels.SP17S005, entered.profile)
        assertEquals("SP17S005P17S50A", entered.boardName)

        session.review(pack)
        val review = session.step.value as Step.Review
        assertEquals(3900, review.plan.backup[JbdSetting.BALANCE_VOLTAGE])
        assertEquals(2850, review.plan.writes.single { it.setting == JbdSetting.DESIGN_CAPACITY }.raw)

        session.apply()
        val done = session.step.value as Step.Done
        assertTrue(done.verified.passed)
        assertFalse(board.settingsMode)
        assertEquals(4140, board.stored(JbdSetting.BALANCE_VOLTAGE.address))
        assertTrue(done.checks.toString(), done.checks.all { it.passed })
        assertEquals(8, done.live!!.deltaMillivolts)
    }

    @Test
    fun `unknown board goes nowhere near writing`() = runTest {
        board.boardName = "DB24SA08"
        val session = session()
        session.connect(device)
        assertTrue(session.step.value is Step.UnknownBoard)
        session.review(pack)
        session.apply()
        assertTrue(session.step.value is Step.UnknownBoard)
        assertEquals(3900, board.stored(JbdSetting.BALANCE_VOLTAGE.address))
    }

    @Test
    fun `a board set to 11 cells is stopped before the review and nothing is written`() = runTest {
        board.setCellCount(11)
        val session = session()
        session.connect(device)
        session.review(pack)
        val stopped = session.step.value as Step.WrongCellCount
        assertEquals(11, stopped.cells)
        assertEquals(16, stopped.profile.cellCount)

        session.apply()
        assertTrue(session.step.value is Step.WrongCellCount)
        assertFalse(board.settingsMode)
        assertEquals(3900, board.stored(JbdSetting.BALANCE_VOLTAGE.address))
        assertEquals(4250, board.stored(JbdSetting.CELL_HIGH.address))

        // Fixed in the JBD app: trying again reads the board afresh and goes on.
        board.setCellCount(16)
        session.retry()
        session.review(pack)
        assertTrue(session.step.value is Step.Review)
    }

    @Test
    fun `refused write shows the failure and retry starts from a fresh read`() = runTest {
        board.fault = SettingsFault.REFUSE_WRITE
        val session = session()
        session.connect(device)
        session.review(pack)
        session.apply()
        val failed = (session.step.value as Step.Applied).result as ApplyResult.Failed
        assertEquals(JbdSetting.BALANCE_VOLTAGE, failed.setting)
        assertFalse(failed.saved)

        board.fault = SettingsFault.NONE
        session.retry()
        assertTrue(session.step.value is Step.EnterDetails)
    }

    @Test
    fun `40 A board stops before Done`() = runTest {
        board.fault = SettingsFault.LOW_RATED_BOARD
        val session = session()
        session.throughApply()
        val result = (session.step.value as Step.Applied).result as ApplyResult.Applied
        assertEquals(40.0, result.wrongBoardRating!!, 0.001)
        assertFalse(result.passed)
    }

    @Test
    fun `a value that doesn't stick is caught by the read-back and stops before Done`() = runTest {
        board.fault = SettingsFault.VALUE_DOES_NOT_STICK
        val session = session()
        session.throughApply()
        val result = (session.step.value as Step.Applied).result as ApplyResult.Applied
        assertEquals(listOf(JbdSetting.BALANCE_VOLTAGE), result.mismatches.map { it.setting })
    }

    @Test
    fun `changing the pack model from the review keeps the one chosen`() = runTest {
        val session = session()
        session.connect(device)
        session.review(pack)
        session.editDetails()
        assertEquals(pack, (session.step.value as Step.EnterDetails).previous)
    }

    @Test
    fun `reset goes back to the board list`() = runTest {
        val session = session()
        session.connect(device)
        session.reset()
        assertEquals(Step.ChooseBoard, session.step.value)
    }

    @Test
    fun `a warm sensor shows on Done, and checking again after it cools passes`() = runTest {
        board.temperatures = listOf(26.0, 26.0, 35.0)
        val session = session()
        session.throughApply()
        val done = session.step.value as Step.Done
        assertEquals(listOf(true, false), done.checks.map { it.passed })

        board.temperatures = listOf(26.0, 26.0, 26.5)
        session.refreshChecks()
        assertTrue((session.step.value as Step.Done).checks.all { it.passed })
    }

    @Test
    fun `DB20SA02 pack from connect to Done in a staff build`() = runTest {
        val db20 = SimulatedSettingsBoard.db20sa02()
        val session = session(on = db20)
        session.connect(device)
        val entered = session.step.value as Step.EnterDetails
        assertEquals(BmsModels.DB20SA02, entered.profile)
        assertEquals("DB20SA02L2050A", entered.boardName)

        session.review(PackModel.DB20SA02_60V_32AH)
        session.apply()
        val done = session.step.value as Step.Done
        assertTrue(done.checks.toString(), done.checks.all { it.passed })
        assertEquals(0x004E, done.verified.readBack[JbdSetting.FUNCTIONS])
        assertEquals(2850, db20.stored(JbdSetting.DESIGN_CAPACITY.address))
    }

    private fun TestScope.session(on: SimulatedSettingsBoard = board) = FactorySession(
        scope = backgroundScope,
        links = GattLinkFactory { _, _ -> SimulatedSettingsLink(on, backgroundScope) },
        log = null,
    )

    private suspend fun FactorySession.throughApply() {
        connect(device)
        review(pack)
        apply()
    }
}
