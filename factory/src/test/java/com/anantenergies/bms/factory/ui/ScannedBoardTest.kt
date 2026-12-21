package com.anantenergies.bms.factory.ui

import com.anantenergies.bms.factory.flow.Board
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedBoardTest {
    private fun heard(address: String, rssi: Int, name: String = "BMS $address", recognised: Boolean = true) =
        ScannedBoard(Board(name, address), rssi, recognised)

    private val list = listOf(heard("A", -70), heard("B", -60), heard("C", -50))

    @Test
    fun `boards stay in the order they were first heard, whatever their signal does`() {
        val after = list.withHeard(heard("C", -90)).withHeard(heard("A", -40)).withHeard(heard("B", -80))
        assertEquals(listOf("A", "B", "C"), after.map { it.board.address })
        assertEquals(listOf(-40, -80, -90), after.map { it.rssi })
    }

    @Test
    fun `a new board goes to the end`() {
        assertEquals(listOf("A", "B", "C", "D"), list.withHeard(heard("D", -30)).map { it.board.address })
    }

    @Test
    fun `an advertisement without the name or service doesn't change a known board`() {
        val after = list.withHeard(heard("B", -65, name = ScannedBoard.NO_NAME, recognised = false))
        assertEquals("BMS B", after[1].board.name)
        assertTrue(after[1].recognised)
        assertEquals(-65, after[1].rssi)
    }

    @Test
    fun `a board first heard without a name gets it later`() {
        val first = listOf(heard("A", -70, name = ScannedBoard.NO_NAME, recognised = false))
        val after = first.withHeard(heard("A", -71, name = "512-260514-150213", recognised = true))
        assertEquals("512-260514-150213", after.single().board.name)
        assertTrue(after.single().recognised)
    }
}
