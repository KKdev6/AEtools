package com.anantenergies.bms.factory.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anantenergies.bms.factory.checklist.AutoCheck
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.CardTitle
import com.anantenergies.bms.ui.components.ChipTone
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.components.StatusChip
import com.anantenergies.bms.ui.theme.AeTheme
import java.util.Locale

/** Every setting written and read back: the automatic checks, the JBD app reminder, and the next pack. */
@Composable
fun DoneScreen(step: Step.Done, onRefresh: () -> Unit, onScanNext: () -> Unit) {
    val plan = step.plan
    val failed = step.checks.filterNot { it.passed }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MessageCard(
            "All ${plan.writes.size} settings written and checked",
            listOf(
                "${plan.pack.label} · ${plan.profile.id}",
                "${plan.pack.preset.cardRevision} · capacity %.1f Ah".format(Locale.ROOT, plan.pack.capacityAh),
            ),
            Tone.OK,
        )

        AeCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardTitle("Checked by the app")
            step.checks.forEach { CheckRow(it) }
            Text(
                "Live cell delta: " + (step.live?.deltaMillivolts?.let { "$it mV" } ?: "not read"),
                style = AeTheme.type.number,
                color = AeTheme.colors.textSecondary,
            )
        }
        if (failed.isNotEmpty()) {
            MessageCard("Check before sealing the pack", failed.map { "${it.label}: ${it.detail}" }, Tone.WARNING)
            OutlineButton("Check again", onRefresh, Modifier.fillMaxWidth())
        }

        MessageCard("Next step", listOf(plan.profile.afterPass), Tone.NEUTRAL)
        PrimaryButton("Scan next pack", onScanNext, Modifier.fillMaxWidth())
    }
}

@Composable
private fun CheckRow(check: AutoCheck) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(check.label, style = AeTheme.type.body, color = AeTheme.colors.textPrimary)
            Text(check.detail, style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
        }
        StatusChip(if (check.passed) "OK" else "Check", if (check.passed) ChipTone.OK else ChipTone.ERROR)
    }
}
