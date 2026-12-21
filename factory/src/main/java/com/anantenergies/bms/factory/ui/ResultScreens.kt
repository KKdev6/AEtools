package com.anantenergies.bms.factory.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anantenergies.bms.factory.apply.ApplyResult
import com.anantenergies.bms.factory.apply.Mismatch
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.factory.model.BmsModelProfile
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.theme.AeTheme
import java.util.Locale

@Composable
fun ApplyingScreen(step: Step.Applying) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        Text("Writing ${step.done + 1} of ${step.total}", style = AeTheme.type.headerTitle, color = AeTheme.colors.textPrimary)
        LinearProgressIndicator(
            progress = { (step.done + 1).toFloat() / step.total },
            color = AeTheme.colors.brand,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Keep the phone close and don't switch off the BMS. Nothing is saved until every setting is written.",
            style = AeTheme.type.body,
            color = AeTheme.colors.textSecondary,
        )
    }
}

/** Straight after writing: the first read-back, or why it stopped. */
@Composable
fun AppliedScreen(step: Step.Applied, onChecklist: () -> Unit, onReadBack: () -> Unit, onRetry: () -> Unit, onDone: () -> Unit) {
    ResultColumn {
        when (val result = step.result) {
            is ApplyResult.Applied -> {
                ReadBackSummary(result, total = step.plan.writes.size, profile = step.plan.profile)
                if (result.passed) {
                    MessageCard(
                        "Pack ${step.details.packNumber}: settings verified",
                        listOf("Next: the checks before sealing the pack."),
                        Tone.OK,
                    )
                    PrimaryButton("Next: checklist", onChecklist, Modifier.fillMaxWidth())
                } else {
                    OutlineButton("Read the BMS again and retry", onRetry, Modifier.fillMaxWidth())
                }
            }
            is ApplyResult.Failed -> {
                FailureCard(result)
                if (result.stage == ApplyResult.Stage.SAVE) {
                    PrimaryButton("Read the settings back", onReadBack, Modifier.fillMaxWidth())
                } else {
                    PrimaryButton("Try again", onRetry, Modifier.fillMaxWidth())
                }
            }
        }
        OutlineButton("Start over with another BMS", onDone, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ReadBackSummary(result: ApplyResult.Applied, total: Int, profile: BmsModelProfile) {
    val rating = result.wrongBoardRating
    if (rating != null) {
        MessageCard(
            "This is a %.0f A board. Do not ship.".format(Locale.ROOT, rating),
            listOf("Discharge over current reads back as %.0f A instead of 60 A.".format(Locale.ROOT, rating)),
            Tone.ERROR,
        )
    }
    if (result.mismatches.isEmpty()) {
        MessageCard("All $total settings written and read back", emptyList(), Tone.OK)
    } else {
        MessageCard(
            "${result.mismatches.size} setting(s) didn't stick. Do not ship.",
            result.mismatches.map { it.line(profile) },
            Tone.ERROR,
        )
    }
}

@Composable
private fun FailureCard(result: ApplyResult.Failed) {
    val lines = buildList {
        add(result.reason + ".")
        if (!result.saved) {
            add("Nothing was saved: the BMS kept its old settings.")
            add("If the link dropped, power-cycle the BMS before trying again.")
        }
    }
    MessageCard("Stopped", lines, Tone.ERROR)
}

private fun Mismatch.line(profile: BmsModelProfile) =
    "${setting.label}: should be ${setting.describe(expected, profile)}, reads ${setting.describe(actual, profile)}"

@Composable
private fun ResultColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
