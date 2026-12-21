package com.anantenergies.bms.factory.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anantenergies.bms.ble.AndroidGattLinkFactory
import com.anantenergies.bms.ble.BleScanner
import com.anantenergies.bms.ble.BluetoothAvailability
import com.anantenergies.bms.ble.BluetoothStatus
import com.anantenergies.bms.dev.TrafficLog
import com.anantenergies.bms.domain.Advertisement
import com.anantenergies.bms.drivers.jbd.JbdBrand
import com.anantenergies.bms.factory.dev.FactoryDev
import com.anantenergies.bms.factory.flow.Board
import com.anantenergies.bms.factory.flow.FactorySession
import com.anantenergies.bms.factory.flow.QrFinder
import com.anantenergies.bms.factory.flow.QrStatus
import com.anantenergies.bms.factory.flow.Step
import com.anantenergies.bms.factory.model.PackModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class FactoryViewModel(application: Application) : AndroidViewModel(application) {
    private val availability = BluetoothAvailability(application)
    private val scanner = BleScanner(application)

    /** Raw Bluetooth traffic, so a first real apply can be checked. Internal app: kept in all builds. */
    val log = TrafficLog()

    // Nothing about the packs is stored (owner decision, 2026-12-21). Log sheet files from before
    // version 0.6 stay in app storage, unused, until the app is uninstalled.
    private val session = FactorySession(
        scope = viewModelScope,
        links = FactoryDev.linkFactory(AndroidGattLinkFactory(application), viewModelScope),
        log = log,
        allowUnconfirmedBoards = FactoryDev.allowUnconfirmedBoards,
    )
    val step: StateFlow<Step> = session.step

    private val qrFinder: QrFinder = QrFinder(
        scope = viewModelScope,
        find = { address ->
            scanner.find(address, QR_FIND_TIMEOUT)?.let { ad ->
                Board(name = ad.name?.takeIf { it.isNotBlank() } ?: "BMS", address = ad.address)
            }
        },
        beforeSearch = ::stopScan,
        onFound = ::connect,
        simulatedBoardIn = FactoryDev::simulatedBoardIn,
    )
    val qr: StateFlow<QrStatus?> = qrFinder.status

    private val _status = MutableStateFlow(availability.status())
    val status: StateFlow<BluetoothStatus> = _status.asStateFlow()

    private val _boards = MutableStateFlow<List<ScannedBoard>>(emptyList())
    val boards: StateFlow<List<ScannedBoard>> = _boards.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** Set by "Scan next pack": the board list opens the QR scanner as soon as it shows. */
    private val _openQrScanner = MutableStateFlow(false)
    val openQrScanner: StateFlow<Boolean> = _openQrScanner.asStateFlow()

    private val _busy = MutableStateFlow(false)

    val requiredPermissions: Array<String> get() = availability.requiredPermissions

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            availability.changes().collect { refreshStatus() }
        }
    }

    fun refreshStatus() {
        _status.value = availability.status()
        // Coming back from the QR scanner must not start the list's scan over a QR search.
        if (_status.value == BluetoothStatus.READY && step.value == Step.ChooseBoard && scanJob == null && !qrFinder.searching) startScan()
        if (_status.value != BluetoothStatus.READY) stopScan()
    }

    fun startScan() {
        if (_status.value != BluetoothStatus.READY) return
        stopScan()
        _boards.value = emptyList()
        _scanning.value = true
        scanJob = viewModelScope.launch {
            scanner.scan()
                .catch { log.error("Scan failed: ${it.message}") }
                .collect(::heard)
            _scanning.value = false
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanning.value = false
    }

    private fun heard(advertisement: Advertisement) {
        val board = ScannedBoard(
            board = Board(name = advertisement.name ?: ScannedBoard.NO_NAME, address = advertisement.address),
            rssi = advertisement.rssi,
            recognised = JbdBrand.matches(advertisement),
        )
        _boards.update { it.withHeard(board) }
    }

    fun connect(board: Board) = launchOne {
        qrFinder.dismiss()
        stopScan()
        session.connect(board)
    }

    fun qrScannerDownloading() = qrFinder.scannerDownloading()

    fun qrFailed(message: String) = qrFinder.failed(message)

    fun onQrRead(text: String) {
        log.info("QR code: $text")
        qrFinder.onRead(text)
    }

    fun retryQr() = qrFinder.retry()

    fun dismissQr() = qrFinder.dismiss()

    fun qrScreenLeft(rotating: Boolean) = qrFinder.left(rotating)

    fun review(pack: PackModel) = launchOne { session.review(pack) }

    fun editDetails() = session.editDetails()

    fun apply() = launchOne { session.apply() }

    fun readBack() = launchOne { session.readBack() }

    fun retry() = launchOne { session.retry() }

    fun refreshChecks() = launchOne { session.refreshChecks() }

    fun reset() {
        session.reset()
        startScan()
    }

    /** Back to the board list with the QR scanner opening straight away. */
    fun scanNextPack() {
        reset()
        _openQrScanner.value = true
    }

    /** The board list has opened the scanner (or can't), so it doesn't open again. */
    fun qrScannerOpened() {
        _openQrScanner.value = false
    }

    /** One action at a time: taps while one is running are ignored. */
    private fun launchOne(action: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                action()
            } finally {
                _busy.value = false
            }
        }
    }

    override fun onCleared() {
        session.reset()
    }

    private companion object {
        val QR_FIND_TIMEOUT = 10.seconds
    }
}
