package com.anantenergies.bms.factory.dev

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.anantenergies.bms.ble.GattLinkFactory
import com.anantenergies.bms.factory.flow.Board
import com.anantenergies.bms.factory.sim.SettingsFault
import com.anantenergies.bms.factory.sim.SimulatedSettingsBoard
import com.anantenergies.bms.factory.sim.SimulatedSettingsLink
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.CardTitle
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.theme.AeTheme
import kotlinx.coroutines.CoroutineScope

/** Debug builds only: simulated SP17S005 and DB20SA02 boards, so the whole apply flow runs without hardware. */
object FactoryDev {
    private val boards: Map<Board, SimulatedSettingsBoard> = mapOf(
        Board(name = "Simulated SP17S005", address = "SI:MU:LA:TE:D0:02") to SimulatedSettingsBoard(),
        Board(name = "Simulated DB20SA02", address = "SI:MU:LA:TE:D0:03") to SimulatedSettingsBoard.db20sa02(),
    )

    val simulatedBoards: List<Board> = boards.keys.toList()

    /** Debug builds may write to BMS models not yet confirmed on hardware (the first real-pack trial). */
    val allowUnconfirmedBoards = true

    fun linkFactory(real: GattLinkFactory, scope: CoroutineScope) = GattLinkFactory { address, profile ->
        val board = boards.entries.firstOrNull { it.key.address == address }?.value
        if (board != null) {
            // After a "link drops" fault the screen asks for a power-cycle; reconnecting stands in for it.
            if (board.dropLink) board.powerCycle()
            SimulatedSettingsLink(board, scope)
        } else {
            real.create(address, profile)
        }
    }

    /** A QR code holding a simulated board's address connects to it, so the QR flow runs without hardware. */
    fun simulatedBoardIn(qrText: String): Board? = simulatedBoards.firstOrNull { qrText.contains(it.address, ignoreCase = true) }

    /** Fault picker for the simulated boards (both get the same fault), shown under the board list. */
    @Composable
    fun Panel() {
        var fault by remember { mutableStateOf(boards.values.first().fault) }
        AeCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardTitle("Simulated boards (debug build)")
            Text("Fault: ${fault.label}", style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsFault.entries.forEach { option ->
                    OutlineButton(
                        text = option.label,
                        onClick = {
                            boards.values.forEach { it.fault = option }
                            fault = option
                        },
                        borderColor = if (option == fault) AeTheme.colors.brand else AeTheme.colors.borderStrong,
                        height = 36.dp,
                    )
                }
            }
        }
    }
}
