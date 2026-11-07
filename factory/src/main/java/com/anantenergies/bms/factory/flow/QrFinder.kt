package com.anantenergies.bms.factory.flow

import com.anantenergies.bms.ble.ScanFailedException
import com.anantenergies.bms.qr.MacAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Progress of connecting from the QR label on a battery pack. */
sealed interface QrStatus {
    /** Google Play services is downloading its QR scanner, once per phone. */
    data object PreparingScanner : QrStatus

    /** The code named this BMS; scanning to see that it is awake and in range. */
    data class Finding(val address: String) : QrStatus

    data class NotFound(val address: String) : QrStatus

    data class Failed(val message: String) : QrStatus
}

/**
 * Text read from a QR label → the BMS it names → found nearby → [onFound]. The same steps and
 * messages as the customer app's QR connect.
 */
class QrFinder(
    private val scope: CoroutineScope,
    /** Scans for this address; null if it wasn't heard in time. */
    private val find: suspend (String) -> Board?,
    /** Runs before each search: the board list's scan stops, so only one scan runs. */
    private val beforeSearch: () -> Unit,
    private val onFound: (Board) -> Unit,
    /** Debug builds: a code naming the simulated board needs no search. */
    private val simulatedBoardIn: (String) -> Board? = { null },
) {
    private val _status = MutableStateFlow<QrStatus?>(null)
    val status: StateFlow<QrStatus?> = _status.asStateFlow()

    private var job: Job? = null

    /** True while looking for a BMS: nothing else should start a scan then. */
    val searching: Boolean get() = job?.isActive == true

    fun scannerDownloading() {
        _status.value = QrStatus.PreparingScanner
    }

    fun failed(message: String) {
        _status.value = QrStatus.Failed(message)
    }

    fun onRead(text: String) {
        val simulated = simulatedBoardIn(text)
        if (simulated != null) {
            dismiss()
            onFound(simulated)
            return
        }
        val address = MacAddress.findIn(text)
        if (address == null) {
            _status.value = QrStatus.Failed("This QR code doesn't contain a BMS address")
        } else {
            search(address)
        }
    }

    fun retry() {
        (_status.value as? QrStatus.NotFound)?.let { search(it.address) }
    }

    /** Drops a search and clears the message. */
    fun dismiss() {
        job?.cancel()
        job = null
        _status.value = null
    }

    /**
     * The screen went away. A rotation keeps a search going; leaving the screen drops it. A rotation
     * also ends the wait for the scanner's download, so that message goes too.
     */
    fun left(rotating: Boolean) {
        if (!rotating || _status.value == QrStatus.PreparingScanner) dismiss()
    }

    private fun search(address: String) {
        job?.cancel()
        beforeSearch()
        _status.value = QrStatus.Finding(address)
        job = scope.launch {
            val board = try {
                find(address)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _status.value = QrStatus.Failed(
                    if (e is ScanFailedException) {
                        "Scanning failed (code ${e.errorCode}). Wait a moment and scan again."
                    } else {
                        "Scanning failed: ${e.message}"
                    },
                )
                return@launch
            }
            if (board == null) {
                _status.value = QrStatus.NotFound(address)
                return@launch
            }
            _status.value = null
            onFound(board)
        }
    }
}
