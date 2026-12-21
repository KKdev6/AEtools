package com.anantenergies.bms.factory.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anantenergies.bms.ble.BluetoothStatus
import com.anantenergies.bms.core.R
import com.anantenergies.bms.factory.dev.FactoryDev
import com.anantenergies.bms.factory.flow.Board
import com.anantenergies.bms.factory.flow.QrStatus
import com.anantenergies.bms.qr.QrScanResult
import com.anantenergies.bms.qr.QrScanner
import com.anantenergies.bms.ui.components.AeCard
import com.anantenergies.bms.ui.components.ChipTone
import com.anantenergies.bms.ui.components.OutlineButton
import com.anantenergies.bms.ui.components.PrimaryButton
import com.anantenergies.bms.ui.components.StatusChip
import com.anantenergies.bms.ui.theme.AeShapes
import com.anantenergies.bms.ui.theme.AeTheme
import kotlinx.coroutines.launch

/** Bluetooth checks, then the list of boards heard nearby. */
@Composable
fun ChooseBoardScreen(vm: FactoryViewModel, onRequestPermissions: () -> Unit, onEnableBluetooth: () -> Unit) {
    val status by vm.status.collectAsStateWithLifecycle()
    when (status) {
        BluetoothStatus.READY -> BoardList(vm)
        BluetoothStatus.NEEDS_PERMISSION -> Prompt(
            "Bluetooth permission needed",
            "The app needs Bluetooth access to find and set up the pack's BMS.",
            "Allow Bluetooth",
            onRequestPermissions,
        )
        BluetoothStatus.BLUETOOTH_OFF -> Prompt("Bluetooth is off", "Turn on Bluetooth to find the pack's BMS.", "Turn on Bluetooth", onEnableBluetooth)
        BluetoothStatus.LOCATION_OFF -> Prompt(
            "Location is off",
            "On this Android version Bluetooth scanning needs Location switched on. Turn it on in quick settings.",
            "Check again",
            vm::refreshStatus,
        )
        BluetoothStatus.UNSUPPORTED -> Prompt("No Bluetooth LE", "This phone can't talk to the BMS.", null, {})
    }
}

@Composable
private fun Prompt(title: String, message: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MessageCard(title, listOf(message), Tone.WARNING)
        if (action != null) PrimaryButton(action, onAction, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BoardList(vm: FactoryViewModel) {
    val boards by vm.boards.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val qr by vm.qr.collectAsStateWithLifecycle()
    var showOthers by rememberSaveable { mutableStateOf(false) }
    val shown = boards.filter { showOthers || it.recognised }
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { vm.qrScreenLeft(rotating = activity?.isChangingConfigurations == true) }
    }

    fun scanQr() {
        val context = activity ?: return
        vm.dismissQr()
        scope.launch {
            when (val result = QrScanner.scan(context, onDownloading = vm::qrScannerDownloading)) {
                is QrScanResult.Read -> vm.onQrRead(result.text)
                QrScanResult.Cancelled -> vm.dismissQr()
                is QrScanResult.Unavailable -> vm.qrFailed(result.message)
            }
        }
    }

    // "Scan next pack" on the Done screen: open the scanner without another tap.
    val openQrScanner by vm.openQrScanner.collectAsStateWithLifecycle()
    LaunchedEffect(openQrScanner) {
        if (openQrScanner) {
            vm.qrScannerOpened()
            scanQr()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "Wake the BMS (connect a load or charger) and keep the phone close. Scan the pack's QR code or tap its BMS to start.",
                style = AeTheme.type.body,
                color = AeTheme.colors.textSecondary,
            )
        }
        item {
            QrButton(
                enabled = qr !is QrStatus.PreparingScanner && qr !is QrStatus.Finding,
                onClick = { scanQr() },
            )
        }
        qr?.let { status ->
            item {
                when (status) {
                    QrStatus.PreparingScanner -> QrMessage("Getting the QR scanner ready. Google Play services downloads it once.", busy = true)
                    is QrStatus.Finding -> QrMessage("Looking for BMS ${status.address}…", busy = true, actionLabel = "Cancel", onAction = vm::dismissQr)
                    is QrStatus.NotFound -> QrMessage("BMS not found. Make sure it's nearby.", isError = true, actionLabel = "Retry", onAction = vm::retryQr)
                    is QrStatus.Failed -> QrMessage(status.message, isError = true, onAction = vm::dismissQr)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton(if (scanning) "Stop scan" else "Scan again", onClick = { if (scanning) vm.stopScan() else vm.startScan() })
                Text("Show other devices", style = AeTheme.type.small, color = AeTheme.colors.textSecondary, modifier = Modifier.weight(1f))
                Switch(checked = showOthers, onCheckedChange = { showOthers = it })
            }
        }
        items(FactoryDev.simulatedBoards) { simulated ->
            BoardRow(simulated, rssi = null, recognised = true, onClick = { vm.connect(simulated) })
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    if (scanning) "Looking for BMS boards…" else "No BMS found. Tap Scan again.",
                    style = AeTheme.type.body,
                    color = AeTheme.colors.textSecondary,
                )
            }
        }
        items(shown, key = { it.board.address }) { scanned ->
            BoardRow(scanned.board, scanned.rssi, scanned.recognised, onClick = { vm.connect(scanned.board) })
        }
        item { FactoryDev.Panel() }
        item {
            val context = LocalContext.current
            val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            Text("AEtools Factory version $version", style = AeTheme.type.small, color = AeTheme.colors.textSecondary)
        }
    }
}

/** The QR label on the pack holds its BMS's address. Same button as the customer app. */
@Composable
private fun QrButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = AeTheme.colors
    val foreground = if (enabled) colors.onBrand else colors.textSecondary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(AeShapes.card)
            .background(if (enabled) colors.brand else colors.border)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_qr), contentDescription = null, tint = foreground, modifier = Modifier.size(22.dp))
        Text(
            "Scan QR code on the battery pack",
            color = foreground,
            style = AeTheme.type.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
        )
    }
}

/** What the QR search is doing, or why it stopped. Same message as the customer app. */
@Composable
private fun QrMessage(
    text: String,
    isError: Boolean = false,
    busy: Boolean = false,
    actionLabel: String = "OK",
    onAction: (() -> Unit)? = null,
) {
    val colors = AeTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(AeShapes.card)
            .background(if (isError) colors.errorBg else colors.surface)
            .border(1.dp, if (isError) colors.errorBorder else colors.border, AeShapes.card)
            .padding(start = 16.dp, end = if (onAction != null) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = colors.brand, strokeWidth = 2.dp)
        }
        Text(
            text,
            style = AeTheme.type.small,
            color = if (isError) colors.error else colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp),
        )
        if (onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = if (isError) colors.error else colors.brand) }
        }
    }
}

@Composable
private fun BoardRow(board: Board, rssi: Int?, recognised: Boolean, onClick: () -> Unit) {
    AeCard(onClick = onClick, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(board.name, style = AeTheme.type.bodyLarge, color = AeTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            StatusChip(if (recognised) "JBD service found" else "Not recognised", if (recognised) ChipTone.OK else ChipTone.NEUTRAL)
        }
        Text(
            board.address + (rssi?.let { " · $it dBm" } ?: ""),
            style = AeTheme.type.number,
            color = AeTheme.colors.textSecondary,
        )
    }
}
