package com.anantenergies.bms.factory.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.anantenergies.bms.factory.apply.WritePlan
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

/**
 * Every setting written and read back. A solid green PASS banner when both checks pass; the same
 * banner in orange, "CHECK BEFORE SEALING", when one doesn't (owner's choice, 2026-12-21), so a
 * pack that needs a look never reads as a pass at a glance. Then the checks, the JBD app reminder
 * and the next pack.
 */
@Composable
fun DoneScreen(step: Step.Done, onRefresh: () -> Unit, onScanNext: () -> Unit) {
    val failed = step.checks.count { !it.passed }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ResultBanner(step.plan, failed)

        AeCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardTitle("Checked by the app")
            step.checks.forEach { CheckRow(it) }
            Text(
                "Live cell delta: " + (step.live?.deltaMillivolts?.let { "$it mV" } ?: "not read"),
                style = AeTheme.type.number,
                color = AeTheme.colors.textSecondary,
            )
        }
        if (failed > 0) OutlineButton("Check again", onRefresh, Modifier.fillMaxWidth())

        MessageCard("Next step", listOf(step.plan.profile.afterPass), Tone.NEUTRAL)
        PrimaryButton("Scan next pack", onScanNext, Modifier.fillMaxWidth())
    }
}

/** The filled block at the top: PASS in green, or CHECK BEFORE SEALING in orange when [failed] checks need a look. */
@Composable
private fun ResultBanner(plan: WritePlan, failed: Int) {
    val colors = AeTheme.colors
    val passed = failed == 0
    val fill = if (passed) colors.ok else colors.discharge
    // Dark text on the bright dark-theme colours, white on the deeper light-theme ones: both pass 4.5:1.
    val onFill = if (colors.isDark) colors.background else colors.surface
    val settings = plan.writes.size
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(fill).padding(16.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(onFill),
                contentAlignment = Alignment.Center,
            ) { BannerMark(passed, fill) }
            Text(
                if (passed) "PASS" else "CHECK BEFORE SEALING",
                style = AeTheme.type.screenTitle.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = if (passed) 34.sp else 22.sp,
                    lineHeight = if (passed) 36.sp else 26.sp,
                    letterSpacing = 0.05.em,
                ),
                color = onFill,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Text(
            if (passed) {
                "All $settings settings written and checked"
            } else {
                "All $settings settings written. " + if (failed == 1) "One check needs a look." else "$failed checks need a look."
            },
            style = AeTheme.type.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = onFill,
        )
        Text(
            "${plan.pack.label} · ${plan.profile.id}\n" +
                "${plan.pack.preset.cardRevision} · capacity %.1f Ah".format(Locale.ROOT, plan.pack.capacityAh),
            style = AeTheme.type.small,
            color = onFill.copy(alpha = 0.9f),
        )
    }
}

/** A tick for a pass, "!" otherwise, drawn in [color] (no icon library in the project). */
@Composable
private fun BannerMark(passed: Boolean, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.width / 24f
        val stroke = Stroke(width = 3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (passed) {
            val tick = Path().apply {
                moveTo(5f * unit, 12.5f * unit)
                lineTo(9.5f * unit, 17f * unit)
                lineTo(19f * unit, 7.5f * unit)
            }
            drawPath(tick, color, style = stroke)
        } else {
            drawLine(color, Offset(12f * unit, 5f * unit), Offset(12f * unit, 13.5f * unit), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = 1.8f * unit, center = Offset(12f * unit, 19f * unit))
        }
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
