package com.anantenergies.bms.factory.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.theme.AeTheme

/** One screen per step of the apply flow, under a shared top bar. */
@Composable
fun FactoryApp(vm: FactoryViewModel, onRequestPermissions: () -> Unit, onEnableBluetooth: () -> Unit) {
    val step by vm.step.collectAsStateWithLifecycle()
    var showLog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showLog) { showLog = false }
    BackHandler(enabled = !showLog && step.canGoBack()) { vm.reset() }

    Column(Modifier.fillMaxSize().background(AeTheme.colors.background).safeDrawingPadding()) {
        TopBar(subtitle = step.title(), logOpen = showLog, onLog = { showLog = !showLog })
        Box(Modifier.weight(1f)) {
            when {
                showLog -> LogScreen(vm.log)
                step == Step.ChooseBoard -> ChooseBoardScreen(vm, onRequestPermissions, onEnableBluetooth)
                else -> StepScreen(step, vm)
            }
        }
    }
}

@Composable
private fun StepScreen(step: Step, vm: FactoryViewModel) {
    when (step) {
        Step.ChooseBoard -> Unit
        is Step.Connecting -> Busy("Connecting to ${step.board.name}", "Checking which BMS this is. Nothing is written yet.")
        is Step.ConnectFailed -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MessageCard("Couldn't connect", listOf(step.message), Tone.WARNING)
            PrimaryButton("Try again", vm::retry, Modifier.fillMaxWidth())
            OutlineButton("Scan next pack", vm::scanNextPack, Modifier.fillMaxWidth())
        }
        is Step.UnknownBoard -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MessageCard(
                "Not a BMS this app knows",
                listOf(
                    "Board: ${step.identity.boardName ?: "didn't answer"} (chip type ${step.identity.chipType ?: "unknown"}).",
                    "Nothing was written. A new BMS model needs its own profile and settings card first.",
                ),
                Tone.WARNING,
            )
            OutlineButton("Scan next pack", vm::scanNextPack, Modifier.fillMaxWidth())
        }
        is Step.EnterDetails -> DetailsScreen(step, onReview = vm::review, onCancel = vm::reset)
        is Step.Reading -> Busy("Reading the BMS", "Reading every current setting. Nothing is written yet.")
        is Step.WrongCellCount -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val want = step.profile.cellCount
            MessageCard(
                "Wrong cell count: nothing was written",
                listOf(
                    if (step.cells == null) "This BMS didn't say how many cells it is set to; these settings are for $want."
                    else "This BMS is set to ${step.cells} cells; these settings are for $want.",
                    "Set the cell count to $want in the JBD app (and check the balance wires), then tap Try again.",
                ),
                Tone.ERROR,
            )
            PrimaryButton("Try again", vm::retry, Modifier.fillMaxWidth())
            OutlineButton("Scan next pack", vm::scanNextPack, Modifier.fillMaxWidth())
        }
        is Step.Review -> ReviewScreen(step, onApply = vm::apply, onEdit = vm::editDetails)
        is Step.Applying -> ApplyingScreen(step)
        is Step.Applied -> AppliedScreen(step, onReadBack = vm::readBack, onRetry = vm::retry, onScanNext = vm::scanNextPack)
        is Step.Done -> DoneScreen(step, onRefresh = vm::refreshChecks, onScanNext = vm::scanNextPack)
    }
}
