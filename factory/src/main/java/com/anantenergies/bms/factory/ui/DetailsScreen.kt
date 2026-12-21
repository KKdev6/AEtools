package com.anantenergies.bms.factory.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.factory.model.PackModel
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.CardTitle
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.theme.AeShapes
import com.anantenergies.bms.ui.theme.AeTheme
import java.util.Locale

/** The pack model: it picks the settings and the capacity written. Nothing is typed. */
@Composable
fun DetailsScreen(step: Step.EnterDetails, onReview: (PackModel) -> Unit, onCancel: () -> Unit) {
    var pack by rememberSaveable { mutableStateOf(step.previous) }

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
        PackModel.entries.filter { it.preset.model == step.profile }.forEach { option ->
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
                    "${option.preset.name} · ${option.preset.cardRevision} · capacity %.1f Ah".format(Locale.ROOT, option.capacityAh),
                    style = AeTheme.type.small,
                    color = AeTheme.colors.textSecondary,
                )
            }
        }

        PrimaryButton(
            text = "Read BMS and review",
            onClick = { pack?.let(onReview) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (pack == null) {
            Text("Choose the pack model.", style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
        }
        OutlineButton("Choose another BMS", onCancel, Modifier.fillMaxWidth())
    }
}
