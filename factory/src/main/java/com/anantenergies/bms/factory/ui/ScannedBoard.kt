package com.anantenergies.bms.factory.ui

import com.anantenergies.bms.factory.flow.Board

/** A board heard while scanning. */
data class ScannedBoard(val board: Board, val rssi: Int, val recognised: Boolean) {
    companion object {
        const val NO_NAME = "No name"
    }
}

/**
 * The list after hearing [heard]. A board keeps the place where it was first heard, so the cards
 * stay still; only its signal strength updates. Once known, its name and "recognised" also stay,
 * because not every advertisement a board sends carries them.
 */
fun List<ScannedBoard>.withHeard(heard: ScannedBoard): List<ScannedBoard> {
    val index = indexOfFirst { it.board.address == heard.board.address }
    if (index < 0) return this + heard
    val known = this[index]
    val merged = heard.copy(
        board = if (known.board.name == ScannedBoard.NO_NAME) heard.board else known.board,
        recognised = known.recognised || heard.recognised,
    )
    return toMutableList().also { it[index] = merged }
}
