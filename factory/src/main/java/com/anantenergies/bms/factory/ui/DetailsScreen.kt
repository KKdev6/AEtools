package com.anantenergies.bms.factory.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anantenergies.bms.factory.flow.PackDetails
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.factory.model.PackModel
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.CardTitle
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.theme.AeShapes
import com.anantenergies.bms.ui.theme.AeTheme
import java.util.Locale

/** Pack model, pack number and tested capacity. */
@Composable
fun DetailsScreen(step: Step.EnterDetails, onReview: (PackDetails) -> Unit, onCancel: () -> Unit) {
    var pack by rememberSaveable { mutableStateOf(step.previous?.pack) }
    var packNumber by rememberSaveable { mutableStateOf(step.previous?.packNumber.orEmpty()) }
    var testedText by rememberSaveable { mutableStateOf(step.previous?.testedAh?.toString().orEmpty()) }
    val tested = testedText.replace(',', '.').toDoubleOrNull()
    val accepted = pack?.acceptedAh
    val inRange = tested != null && accepted != null && tested in accepted
    val outOfRange = testedText.isNotBlank() && accepted != null && !inRange
    val ready = packNumber.isNotBlank() && inRange
    val missing = pack == null || packNumber.isBlank() || testedText.isBlank()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AeCard(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardTitle("BMS")
            Text("${step.profile.id} · ${step.profile.cellCount}S ${step.profile.chemistry}", style = AeTheme.type.bodyLarge, color = AeTheme.colors.textPrimary)
            Text("${step.boardName} · ${step.board.address}", style = AeTheme.type.number, color = AeTheme.colors.textSecondary)
        }
        if (!step.profile.confirmedOnHardware) {
            MessageCard(
                "Trial: not confirmed on a real pack",
                listOf(
                    "This build writes to the ${step.profile.id} before it has been checked on hardware.",
                    "After the apply, power-cycle the BMS and compare every value in the JBD app with the settings card.",
                ),
                Tone.WARNING,
            )
        }

        CardTitle("Pack model")
        step.profile.let { profile ->
            PackModel.entries.filter { it.preset.model == profile }.forEach { option ->
                val selected = option == pack
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (selected) AeTheme.colors.brand else AeTheme.colors.border, AeShapes.small)
                        .clickable { pack = option }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(option.label, style = AeTheme.type.bodyLarge, color = if (selected) AeTheme.colors.brand else AeTheme.colors.textPrimary)
                    Text(
                        "${option.preset.name} · ${option.preset.cardRevision}",
                        style = AeTheme.type.small,
                        color = AeTheme.colors.textSecondary,
                    )
                }
            }
        }

        OutlinedTextField(
            value = packNumber,
            onValueChange = { packNumber = it.trim() },
            label = { Text("Pack number") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = testedText,
            onValueChange = { testedText = it },
            label = { Text("Tested capacity (Ah, DSF40 discharge)") },
            singleLine = true,
            isError = outOfRange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        if (outOfRange) {
            Text(
                "%s packs must be %.1f–%.1f Ah.".format(Locale.ROOT, pack!!.size, accepted!!.start, accepted.endInclusive),
                style = AeTheme.type.small,
                color = AeTheme.colors.error,
            )
        }

        PrimaryButton(
            text = "Read BMS and review",
            onClick = { if (ready) onReview(PackDetails(pack!!, packNumber, tested!!)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (missing) {
            Text("Choose the pack model and enter the pack number and tested capacity.", style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
        }
        OutlineButton("Choose another BMS", onCancel, Modifier.fillMaxWidth())
    }
}
