package com.anantenergies.bms.factory.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.anantenergies.bms.factory.checklist.LogFile
import com.anantenergies.bms.factory.checklist.LoggedPack
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.CardTitle
import com.anantenergies.bms.ui.components.ChipTone
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.components.StatusChip
import com.anantenergies.bms.ui.theme.AeShapes
import com.anantenergies.bms.ui.theme.AeTheme
import java.io.File

/** After saving: the pack's result and what to do next. */
@Composable
fun LoggedScreen(step: Step.Logged, onNext: () -> Unit, onShare: () -> Unit) {
    val entry = step.entry
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (entry.passed) {
            MessageCard("Pack ${entry.packNumber}: PASS", listOf("Saved to the log sheet.", step.details.pack.preset.model.afterPass), Tone.OK)
        } else {
            MessageCard("Pack ${entry.packNumber}: FAIL. Do not ship.", listOf("Saved to the log sheet with these problems:") + entry.problems, Tone.ERROR)
        }
        PrimaryButton("Next pack", onNext, Modifier.fillMaxWidth())
        OutlineButton("Share the log sheet (CSV)", onShare, Modifier.fillMaxWidth())
    }
}

/** The CSV files on this phone, each with Share and Delete, then every pack in the current one, newest first. */
@Composable
fun LogSheetScreen(packs: List<LoggedPack>, files: List<LogFile>, onShare: (File) -> Unit, onDelete: (LogFile) -> Boolean) {
    val context = LocalContext.current
    // By name, so the question survives a rotation and goes away if the file does.
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (files.isNotEmpty()) {
            item { CardTitle("CSV files") }
            items(files, key = { it.file.name }) { file ->
                LogFileCard(file, onShare = { onShare(file.file) }, onDelete = { deleting = file.file.name })
            }
            item { CardTitle("Packs in the current log sheet", Modifier.padding(top = 8.dp)) }
        }
        if (packs.isEmpty()) {
            item { Text("No packs logged yet.", style = AeTheme.type.body, color = AeTheme.colors.textSecondary) }
        }
        items(packs) { pack ->
            AeCard(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(pack.packNumber, style = AeTheme.type.bodyLarge, color = AeTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                    StatusChip(pack.result, if (pack.result == "PASS") ChipTone.OK else ChipTone.ERROR)
                }
                Text("${pack.packModel} · ${pack.date} · ${pack.operator}", style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
            }
        }
    }

    files.firstOrNull { it.file.name == deleting }?.let { file ->
        DeleteLogFileDialog(
            file = file,
            onKeep = { deleting = null },
            onDelete = {
                deleting = null
                if (!onDelete(file)) Toast.makeText(context, "Couldn't delete the file", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun LogFileCard(file: LogFile, onShare: () -> Unit, onDelete: () -> Unit) {
    val colors = AeTheme.colors
    AeCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(file.title(), style = AeTheme.type.bodyLarge, color = colors.textPrimary, modifier = Modifier.weight(1f))
            if (file.current) StatusChip("In use", ChipTone.NEUTRAL)
        }
        Text(
            "${file.packs} pack(s) · ${file.passed} passed" + if (file.current) "" else " · from before version 0.4",
            style = AeTheme.type.small,
            color = colors.textSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton("Share", onShare, Modifier.weight(1f))
            OutlineButton("Delete", onDelete, Modifier.weight(1f), contentColor = colors.error, borderColor = colors.errorBorder)
        }
    }
}

/** Deleting can't be undone, so it always asks first. Tapping outside or Back keeps the file. */
@Composable
private fun DeleteLogFileDialog(file: LogFile, onKeep: () -> Unit, onDelete: () -> Unit) {
    val colors = AeTheme.colors
    Dialog(onDismissRequest = onKeep) {
        AeCard(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Delete the ${file.title().replaceFirstChar { it.lowercase() }}?", style = AeTheme.type.headerTitle, color = colors.error)
            Text("This permanently deletes ${file.packs} pack(s) from this phone. It can't be undone.", style = AeTheme.type.body, color = colors.textPrimary)
            Text("Share the file first if you need a copy.", style = AeTheme.type.body, color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton("Keep it", onKeep, Modifier.weight(1f))
                OutlineButton(
                    "Delete",
                    onDelete,
                    Modifier.weight(1f).background(colors.errorBg, AeShapes.small),
                    contentColor = colors.error,
                    borderColor = colors.errorBorder,
                )
            }
        }
    }
}

private fun LogFile.title() = if (current) "Current log sheet" else "Older log sheet"
