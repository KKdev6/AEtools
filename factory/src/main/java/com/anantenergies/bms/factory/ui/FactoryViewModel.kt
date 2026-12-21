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
import com.anantenergies.bms.factory.checklist.ChecklistInput
import com.anantenergies.bms.factory.checklist.LogFile
import com.anantenergies.bms.factory.checklist.LoggedPack
import com.anantenergies.bms.factory.checklist.PackLogFiles
import com.anantenergies.bms.factory.checklist.PackLogStore
import com.anantenergies.bms.factory.data.OperatorStore
import com.anantenergies.bms.factory.dev.FactoryDev
import com.anantenergies.bms.factory.flow.Board
import com.anantenergies.bms.factory.flow.FactorySession
import com.anantenergies.bms.factory.flow.PackDetails
import com.anantenergies.bms.factory.flow.QrFinder
import com.anantenergies.bms.factory.flow.QrStatus
import com.anantenergies.bms.factory.flow.Step
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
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

    /** The log sheet: one CSV row per pack, in app storage. */
    private val logFilesStore = PackLogFiles(application.filesDir)
    val logSheet: PackLogStore = logFilesStore.current

    private val operators = OperatorStore(application)
    val operator: StateFlow<String> = operators.operator.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private val _loggedPacks = MutableStateFlow(logSheet.packs())
    val loggedPacks: StateFlow<List<LoggedPack>> = _loggedPacks.asStateFlow()

    private val _logFiles = MutableStateFlow(logFilesStore.list())
    val logFiles: StateFlow<List<LogFile>> = _logFiles.asStateFlow()

    private val session = FactorySession(
        scope = viewModelScope,
        links = FactoryDev.linkFactory(AndroidGattLinkFactory(application), viewModelScope),
        log = log,
        logSheet = { entry ->
            logSheet.append(entry)
            refreshLogSheet()
        },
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

    fun review(details: PackDetails) = launchOne { session.review(details) }

    fun editDetails() = session.editDetails()

    fun apply() = launchOne { session.apply() }

    fun readBack() = launchOne { session.readBack() }

    fun retry() = launchOne { session.retry() }

    fun startChecklist() = launchOne { session.startChecklist() }

    fun refreshChecklist() = launchOne { session.refreshChecklist() }

    fun saveChecklist(input: ChecklistInput) = launchOne {
        operators.setOperator(input.operator)
        session.saveChecklist(input)
    }

    fun reset() {
        session.reset()
        startScan()
    }

    /** False if the file couldn't be deleted. */
    fun deleteLogFile(file: LogFile): Boolean {
        val deleted = logFilesStore.delete(file.file)
        refreshLogSheet()
        return deleted
    }

    private fun refreshLogSheet() {
        _loggedPacks.value = logSheet.packs()
        _logFiles.value = logFilesStore.list()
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
