package com.gbastudio.android.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gbastudio.android.AppContainer
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.ImportFailure
import com.gbastudio.android.data.ImportResult
import com.gbastudio.android.data.SaveStore
import com.gbastudio.android.data.SaveSyncClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val importing: Boolean = false,
    val importCurrent: Int = 0,
    val importTotal: Int = 0,
    val batchResult: Pair<Int, Int>? = null,
    val message: String? = null,
    val importFailure: ImportFailure? = null,
    val pendingDelete: Game? = null,
    val pendingRename: Game? = null,
    val busy: Boolean = false,
    val pendingBatteryImport: Game? = null,
    val batteryNotice: Int? = null,
    val syncGame: Game? = null,
    val syncConflict: Boolean = false,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private var importTarget: Game? = null
    private var importBytes: ByteArray? = null
    private var exportBytes: ByteArray? = null
    private data class Incoming(val game: Game, val code: String, val bytes: ByteArray, val expected: String?)
    private var incomingSync: Incoming? = null

    val games: StateFlow<List<Game>> = container.gameRepository.observeLibrary()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mostRecent: StateFlow<Game?> = container.gameRepository.observeMostRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.gameRepository.recoverPendingDeletes()
            container.gameRepository.pruneMissingRoms()
        }
    }

    fun importRom(uri: Uri) = importRoms(listOf(uri))

    fun importRoms(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.importing || _uiState.value.busy) return
        if (uris.size == 1) {
            _uiState.value = _uiState.value.copy(
                importing = true,
                importCurrent = 1,
                importTotal = 1,
                batchResult = null,
                message = null,
                importFailure = null,
            )
            viewModelScope.launch {
                when (val result = container.importer.import(uris.first())) {
                    is ImportResult.Imported -> _uiState.value = _uiState.value.copy(
                        importing = false,
                        importCurrent = 0,
                        importTotal = 0,
                        message = if (result.alreadyPresent) "already_present" else "imported",
                    )
                    is ImportResult.Rejected -> _uiState.value = _uiState.value.copy(
                        importing = false,
                        importCurrent = 0,
                        importTotal = 0,
                        importFailure = result.reason,
                    )
                    is ImportResult.Failed -> _uiState.value = _uiState.value.copy(
                        importing = false,
                        importCurrent = 0,
                        importTotal = 0,
                        message = result.message,
                    )
                    ImportResult.Cancelled -> _uiState.value = _uiState.value.copy(
                        importing = false,
                        importCurrent = 0,
                        importTotal = 0,
                    )
                }
            }
            return
        }

        _uiState.value = _uiState.value.copy(
            importing = true,
            importCurrent = 0,
            importTotal = uris.size,
            batchResult = null,
            message = null,
            importFailure = null,
        )
        viewModelScope.launch {
            var importedCount = 0
            var skippedCount = 0
            uris.forEachIndexed { index, uri ->
                _uiState.value = _uiState.value.copy(importCurrent = index + 1)
                when (val result = container.importer.import(uri)) {
                    is ImportResult.Imported -> {
                        if (result.alreadyPresent) skippedCount++ else importedCount++
                    }
                    else -> skippedCount++
                }
            }
            _uiState.value = _uiState.value.copy(
                importing = false,
                importCurrent = 0,
                importTotal = 0,
                batchResult = importedCount to skippedCount,
            )
        }
    }

    fun toggleFavorite(game: Game) {
        viewModelScope.launch {
            container.gameRepository.setFavorite(game.sha256, !game.isFavorite)
        }
    }

    fun requestRename(game: Game) {
        if (!_uiState.value.busy && !_uiState.value.importing) {
            _uiState.value = _uiState.value.copy(pendingRename = game)
        }
    }

    fun cancelRename() {
        _uiState.value = _uiState.value.copy(pendingRename = null)
    }

    fun confirmRename(newName: String) {
        val game = _uiState.value.pendingRename ?: return
        _uiState.value = _uiState.value.copy(pendingRename = null)
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty() && trimmed != game.displayName) {
            viewModelScope.launch {
                container.gameRepository.rename(game.sha256, trimmed)
            }
        }
    }

    fun selectBatteryImport(game: Game): Boolean {
        if (_uiState.value.busy || _uiState.value.importing) return false
        importTarget = game
        return true
    }

    fun cancelBatteryImport() {
        importBytes = null
        _uiState.value = _uiState.value.copy(pendingBatteryImport = null)
    }

    fun importBattery(uri: Uri?) {
        val game = importTarget
        importTarget = null
        if (uri == null || game == null) return
        _uiState.value = _uiState.value.copy(busy = true)
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    container.contentResolver.openInputStream(uri)?.use { SaveStore.readBatteryBytes(it) }
                }
                if (data == null || data.size !in SaveStore.gbaBatterySizes) {
                    _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_invalid)
                } else {
                    importBytes = data
                    _uiState.value = _uiState.value.copy(pendingBatteryImport = game)
                }
            } catch (e: java.io.IOException) {
                _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_failed)
            } catch (e: SecurityException) {
                _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_failed)
            } finally {
                _uiState.value = _uiState.value.copy(busy = false)
            }
        }
    }

    fun confirmBatteryImport() {
        val game = _uiState.value.pendingBatteryImport ?: return
        val data = importBytes ?: return
        cancelBatteryImport()
        batteryOperation {
            if (container.session.importBatteryFor(game.sha256, data)) {
                R.string.battery_imported
            } else {
                R.string.battery_failed
            }
        }
    }

    fun requestBatteryExport(game: Game, launchPicker: (String) -> Unit) {
        if (_uiState.value.busy || _uiState.value.importing) return
        _uiState.value = _uiState.value.copy(busy = true)
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { container.session.readBatteryFor(game.sha256) }
                if (bytes == null) {
                    _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_missing)
                } else {
                    exportBytes = bytes
                    val name = game.displayName.replace('/', '_').replace('\\', '_')
                    val base = if (name.endsWith(".gba", ignoreCase = true)) name.dropLast(4) else name
                    launchPicker("$base.sav")
                }
            } catch (e: java.io.IOException) {
                _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_failed)
            } finally {
                _uiState.value = _uiState.value.copy(busy = false)
            }
        }
    }

    fun exportBattery(uri: Uri?) {
        val bytes = exportBytes
        exportBytes = null
        if (uri == null || bytes == null) return
        batteryOperation {
            val output = container.contentResolver.openOutputStream(uri, "wt")
            if (output == null) R.string.battery_failed
            else {
                output.use { it.write(bytes) }
                R.string.battery_exported
            }
        }
    }

    private fun batteryOperation(action: suspend () -> Int) {
        if (_uiState.value.busy || _uiState.value.importing) return
        _uiState.value = _uiState.value.copy(busy = true)
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: java.io.IOException) {
                R.string.battery_failed
            } catch (e: SecurityException) {
                R.string.battery_failed
            }
            _uiState.value = _uiState.value.copy(busy = false, batteryNotice = message)
        }
    }

    fun dismissBatteryNotice() {
        _uiState.value = _uiState.value.copy(batteryNotice = null)
    }

    fun savedSyncCode(): String = container.saveSync.savedCode()

    fun syncFromQr(payload: String) {
        if (_uiState.value.syncGame == null || _uiState.value.busy) return
        val transfer = container.saveSync.readQr(payload)
        if (transfer == null || transfer.state) {
            closeSync()
            _uiState.value = _uiState.value.copy(batteryNotice = R.string.sync_invalid_qr)
        } else {
            sync(transfer.code, transfer.toComputer)
        }
    }

    fun openSync(game: Game) {
        if (!_uiState.value.busy && !_uiState.value.importing) {
            _uiState.value = _uiState.value.copy(syncGame = game)
        }
    }

    fun closeSync() {
        if (_uiState.value.busy) return
        incomingSync = null
        _uiState.value = _uiState.value.copy(syncGame = null, syncConflict = false)
    }

    fun sync(code: String, toComputer: Boolean) {
        val game = _uiState.value.syncGame ?: return
        runSync {
            val client = container.saveSync
            if (toComputer) {
                val bytes = container.session.readBatteryFor(game.sha256) ?: return@runSync R.string.battery_missing
                val reply = client.request(code, game.sha256, "upload", bytes)
                if (reply.status != "ok") return@runSync syncError(reply.status)
                client.remember(code, game.sha256, bytes)
                return@runSync R.string.sync_complete
            }
            val reply = client.request(code, game.sha256, "download")
            if (reply.status != "ok") return@runSync syncError(reply.status)
            val bytes = reply.data ?: return@runSync R.string.sync_failed
            val expected = container.session.readBatteryFor(game.sha256)?.let(SaveSyncClient::digest)
            val incoming = Incoming(game, code, bytes, expected)
            if (expected != null && expected != SaveSyncClient.digest(bytes) && expected != client.base(code, game.sha256)) {
                withContext(Dispatchers.Main) {
                    incomingSync = incoming
                    _uiState.value = _uiState.value.copy(syncConflict = true)
                }
                null
            } else installSync(incoming)
        }
    }

    fun useComputerSave() {
        val incoming = incomingSync ?: return
        runSync { installSync(incoming) }
    }

    private suspend fun installSync(incoming: Incoming): Int {
        val (game, code, bytes, expected) = incoming
        val applied = container.session.importBatteryFor(game.sha256, bytes) { current ->
            current?.let(SaveSyncClient::digest) == expected || current?.contentEquals(bytes) == true
        }
        if (!applied) return R.string.sync_failed
        container.saveSync.remember(code, game.sha256, bytes)
        // The save has already been committed even if the computer stopped waiting for confirmation.
        val acknowledged = runCatching { container.saveSync.request(code, game.sha256, "done", bytes) }
            .getOrNull()?.status == "ok"
        return if (acknowledged) R.string.sync_complete else R.string.sync_applied_locally
    }

    private fun syncError(status: String): Int = when (status) {
        "different-rom" -> R.string.sync_wrong_game
        "wrong-direction" -> R.string.sync_wrong_direction
        "cancelled" -> R.string.sync_not_applied
        else -> R.string.sync_failed
    }

    private fun runSync(action: suspend () -> Int?) {
        if (_uiState.value.busy) return
        _uiState.value = _uiState.value.copy(busy = true)
        viewModelScope.launch {
            val notice = try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                R.string.sync_failed
            }
            _uiState.value = _uiState.value.copy(busy = false, batteryNotice = notice)
            if (notice != null) closeSync()
        }
    }

    fun requestDelete(game: Game) {
        _uiState.value = _uiState.value.copy(pendingDelete = game)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(pendingDelete = null)
    }

    fun confirmDelete() {
        val game = _uiState.value.pendingDelete ?: return
        _uiState.value = _uiState.value.copy(pendingDelete = null, busy = true)
        viewModelScope.launch {
            container.session.close()
            container.gameRepository.delete(game.sha256)
            _uiState.value = _uiState.value.copy(busy = false)
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null, importFailure = null, batchResult = null)
    }

    fun romPath(sha: String): String = container.storage.romFile(sha).absolutePath

    fun markPlayed(sha: String) {
        viewModelScope.launch { container.gameRepository.markPlayed(sha) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LibraryViewModel(container) as T
    }
}
