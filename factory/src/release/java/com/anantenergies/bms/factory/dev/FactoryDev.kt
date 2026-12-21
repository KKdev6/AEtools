@file:Suppress("UNUSED_PARAMETER")

package com.anantenergies.bms.factory.dev

import androidx.compose.runtime.Composable
import com.anantenergies.bms.ble.GattLinkFactory
import com.anantenergies.bms.factory.flow.Board
import kotlinx.coroutines.CoroutineScope

/** Release builds have no simulated boards. Keep the signatures in step with the debug source set. */
object FactoryDev {
    val simulatedBoards: List<Board> = emptyList()

    /** Staff builds never write to a BMS model that isn't confirmed on hardware. */
    val allowUnconfirmedBoards = false

    fun linkFactory(real: GattLinkFactory, scope: CoroutineScope): GattLinkFactory = real

    fun simulatedBoardIn(qrText: String): Board? = null

    @Composable
    fun Panel() = Unit
}
