package com.anantenergies.bms.factory.flow

import com.anantenergies.bms.ble.ScanFailedException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QrFinderTest {
    private val address = "A4:C1:38:12:34:56"
    private val board = Board("512-260514-150213", address)
    private val connected = mutableListOf<Board>()
    private var scansStopped = 0

    private fun CoroutineScope.finder(
        simulated: (String) -> Board? = { null },
        find: suspend (String) -> Board?,
    ) = QrFinder(this, find, beforeSearch = { scansStopped++ }, onFound = { connected += it }, simulatedBoardIn = simulated)

    @Test
    fun `a label with an address stops the list's scan, finds the BMS and connects`() = runTest {
        val searched = mutableListOf<String>()
        val finder = backgroundScope.finder {
            searched += it
            board
        }
        finder.onRead("a4-c1-38-12-34-56")
        testScheduler.runCurrent()
        assertEquals(listOf(address), searched)
        assertEquals(1, scansStopped)
        assertEquals(listOf(board), connected)
        assertNull(finder.status.value)
    }

    @Test
    fun `a code without an address says so and searches nothing`() = runTest {
        val finder = backgroundScope.finder { error("must not search") }
        finder.onRead("https://example.com/manual")
        assertEquals(QrStatus.Failed("This QR code doesn't contain a BMS address"), finder.status.value)
        assertEquals(0, scansStopped)
    }

    @Test
    fun `not found offers a retry, which searches again`() = runTest {
        var answer: Board? = null
        val finder = backgroundScope.finder { answer }
        finder.onRead(address)
        testScheduler.runCurrent()
        assertEquals(QrStatus.NotFound(address), finder.status.value)
        assertEquals(emptyList<Board>(), connected)

        answer = board
        finder.retry()
        testScheduler.runCurrent()
        assertEquals(listOf(board), connected)
        assertNull(finder.status.value)
    }

    @Test
    fun `a failed scan shows why`() = runTest {
        val finder = backgroundScope.finder { throw ScanFailedException(2) }
        finder.onRead(address)
        testScheduler.runCurrent()
        assertEquals(QrStatus.Failed("Scanning failed (code 2). Wait a moment and scan again."), finder.status.value)
        assertFalse(finder.searching)
    }

    @Test
    fun `cancelling drops the search, and a late answer connects nothing`() = runTest {
        val answer = CompletableDeferred<Board?>()
        val finder = backgroundScope.finder { answer.await() }
        finder.onRead(address)
        testScheduler.runCurrent()
        assertEquals(QrStatus.Finding(address), finder.status.value)
        assertTrue(finder.searching)

        finder.dismiss()
        answer.complete(board)
        testScheduler.runCurrent()
        assertFalse(finder.searching)
        assertNull(finder.status.value)
        assertEquals(emptyList<Board>(), connected)
    }

    @Test
    fun `a rotation keeps the search but clears the wait for the scanner download`() = runTest {
        val answer = CompletableDeferred<Board?>()
        val finder = backgroundScope.finder { answer.await() }
        finder.scannerDownloading()
        finder.left(rotating = true)
        assertNull(finder.status.value)

        finder.onRead(address)
        testScheduler.runCurrent()
        finder.left(rotating = true)
        assertEquals(QrStatus.Finding(address), finder.status.value)
        assertTrue(finder.searching)

        finder.left(rotating = false)
        assertNull(finder.status.value)
        assertFalse(finder.searching)
    }

    @Test
    fun `debug builds connect a code naming the simulated board without a search`() = runTest {
        val simulated = Board("Simulated SP17S005", "SI:MU:LA:TE:D0:02")
        val finder = backgroundScope.finder(simulated = { text -> simulated.takeIf { text.contains(it.address) } }) { error("must not search") }
        finder.onRead("SI:MU:LA:TE:D0:02")
        assertEquals(listOf(simulated), connected)
        assertEquals(0, scansStopped)
    }
}
