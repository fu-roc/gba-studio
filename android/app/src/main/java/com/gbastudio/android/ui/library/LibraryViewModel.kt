package com.gbastudio.android.ui.library

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gbastudio.android.AppContainer
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.GameSaveSummary
import com.gbastudio.android.data.ImportFailure
import com.gbastudio.android.data.ImportResult
import com.gbastudio.android.data.SaveStore
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SyncPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryFilter { ALL, RECENT, FAVORITES, GBA, GB, GBC }

enum class LibrarySort { RECENT, FAVORITE, NAME }

enum class LibraryViewMode { GRID, LIST }

fun cleanGameTitle(displayName: String): String {
    val ext = displayName.substringAfterLast('.', "").lowercase()
    return if (ext in setOf("gba", "gb", "gbc")) {
        displayName.substringBeforeLast('.').ifBlank { displayName }
    } else {
        displayName
    }
}

fun filterAndSortGames(
    games: List<Game>,
    query: String,
    filter: LibraryFilter,
    sort: LibrarySort,
): List<Game> {
    val q = query.trim().lowercase()
    val filtered = games.filter { game ->
        val matchesFilter = when (filter) {
            LibraryFilter.ALL -> true
            LibraryFilter.RECENT -> game.lastPlayedAt != null
            LibraryFilter.FAVORITES -> game.isFavorite
            LibraryFilter.GBA -> game.platform.equals("GBA", ignoreCase = true)
            LibraryFilter.GB -> game.platform.equals("GB", ignoreCase = true)
            LibraryFilter.GBC -> game.platform.equals("GBC", ignoreCase = true)
        }
        val matchesSearch = q.isEmpty() ||
            cleanGameTitle(game.displayName).lowercase().contains(q) ||
            game.displayName.lowercase().contains(q) ||
            game.platform.lowercase().contains(q)
        matchesFilter && matchesSearch
    }

    val titleComparator = compareBy<Game>(
        { cleanGameTitle(it.displayName).lowercase() },
        { it.sha256 },
    )

    return when (sort) {
        LibrarySort.RECENT -> filtered.sortedWith(
            compareByDescending<Game> { it.lastPlayedAt != null }
                .thenByDescending { it.lastPlayedAt ?: Long.MIN_VALUE }
                .thenByDescending { it.isFavorite }
                .then(titleComparator),
        )

        LibrarySort.FAVORITE -> filtered.sortedWith(
            compareByDescending<Game> { it.isFavorite }
                .thenByDescending { it.lastPlayedAt != null }
                .thenByDescending { it.lastPlayedAt ?: Long.MIN_VALUE }
                .then(titleComparator),
        )

        LibrarySort.NAME -> filtered.sortedWith(titleComparator)
    }
}

fun selectHeroGame(games: List<Game>, mostRecent: Game?): Game? {
    if (games.isEmpty()) return null
    if (mostRecent != null && games.any { it.sha256 == mostRecent.sha256 }) {
        return games.first { it.sha256 == mostRecent.sha256 }
    }
    val latestPlayed = games
        .filter { it.lastPlayedAt != null }
        .maxByOrNull { it.lastPlayedAt ?: Long.MIN_VALUE }
    if (latestPlayed != null) return latestPlayed
    return games.firstOrNull { it.isFavorite } ?: games.firstOrNull()
}

data class BatchImportEntry(
    val name: String,
    val failure: ImportFailure? = null,
    val alreadyPresent: Boolean = false,
    val errorMessage: String? = null,
)

data class BatchImportSummary(
    val imported: Int,
    val skipped: Int,
    val failed: Int,
    val details: List<BatchImportEntry>,
)

data class LibraryUiState(
    val importing: Boolean = false,
    val importCurrent: Int = 0,
    val importTotal: Int = 0,
    val batchSummary: BatchImportSummary? = null,
    val showBatchDetails: Boolean = false,
    val message: String? = null,
    val importFailure: ImportFailure? = null,
    val pendingDelete: Game? = null,
    val pendingRename: Game? = null,
    val busy: Boolean = false,
    val pendingBatteryImport: Game? = null,
    val batteryNotice: Int? = null,
    val syncGame: Game? = null,
    val syncBusy: Boolean = false,
    val syncPhase: SyncPhase? = null,
    val syncConflict: Boolean = false,
    val syncErrorRes: Int? = null,
    val syncSuccessRes: Int? = null,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private var importTarget: Game? = null
    private var importBytes: ByteArray? = null
    private var exportBytes: ByteArray? = null
    private data class Incoming(val game: Game, val code: String, val bytes: ByteArray, val expected: String?)
    private var incomingSync: Incoming? = null
    @Volatile
    private var syncJob: Job? = null

    val games: StateFlow<List<Game>> = container.gameRepository.observeLibrary()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mostRecent: StateFlow<Game?> = container.gameRepository.observeMostRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _saveSummaries = MutableStateFlow<Map<String, GameSaveSummary>>(emptyMap())
    val saveSummaries: StateFlow<Map<String, GameSaveSummary>> = _saveSummaries.asStateFlow()

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.gameRepository.recoverPendingDeletes()
            container.gameRepository.pruneMissingRoms()
        }
        viewModelScope.launch {
            games.collect { list ->
                loadSaveSummaries(list)
            }
        }
    }

    fun refreshSaveSummaries() {
        viewModelScope.launch {
            loadSaveSummaries(games.value)
        }
    }

    private suspend fun loadSaveSummaries(list: List<Game>) {
        val summaries = withContext(Dispatchers.IO) {
            list.associate { game ->
                game.sha256 to SaveStore.gameSaveSummary(container.storage, game.sha256)
            }
        }
        _saveSummaries.value = summaries
    }

    fun importRom(uri: Uri) = importRoms(listOf(uri))

    fun importRoms(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.importing || _uiState.value.busy) return
        if (uris.size == 1) {
            _uiState.value = _uiState.value.copy(
                importing = true,
                importCurrent = 1,
                importTotal = 1,
                batchSummary = null,
                showBatchDetails = false,
                message = null,
                importFailure = null,
            )
            viewModelScope.launch {
                when (val result = container.importer.import(uris.first())) {
                    is ImportResult.Imported -> {
                        _uiState.value = _uiState.value.copy(
                            importing = false,
                            importCurrent = 0,
                            importTotal = 0,
                            message = if (result.alreadyPresent) "already_present" else "imported",
                        )
                        refreshSaveSummaries()
                    }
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
            batchSummary = null,
            showBatchDetails = false,
            message = null,
            importFailure = null,
        )
        viewModelScope.launch {
            var importedCount = 0
            var skippedCount = 0
            var failedCount = 0
            val details = mutableListOf<BatchImportEntry>()
            uris.forEachIndexed { index, uri ->
                _uiState.value = _uiState.value.copy(importCurrent = index + 1)
                val fileLabel = resolveUriName(uri)
                when (val result = container.importer.import(uri)) {
                    is ImportResult.Imported -> {
                        if (result.alreadyPresent) {
                            skippedCount++
                            details += BatchImportEntry(name = result.displayName, alreadyPresent = true)
                        } else {
                            importedCount++
                        }
                    }
                    is ImportResult.Rejected -> {
                        failedCount++
                        details += BatchImportEntry(name = fileLabel, failure = result.reason)
                    }
                    is ImportResult.Failed -> {
                        failedCount++
                        details += BatchImportEntry(name = fileLabel, errorMessage = result.message)
                    }
                    ImportResult.Cancelled -> skippedCount++
                }
            }
            _uiState.value = _uiState.value.copy(
                importing = false,
                importCurrent = 0,
                importTotal = 0,
                batchSummary = BatchImportSummary(
                    imported = importedCount,
                    skipped = skippedCount,
                    failed = failedCount,
                    details = details,
                ),
                showBatchDetails = failedCount > 0,
            )
            refreshSaveSummaries()
        }
    }

    private suspend fun resolveUriName(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            container.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "ROM"
    }

    fun dismissBatchDetails() {
        _uiState.value = _uiState.value.copy(showBatchDetails = false)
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
            } catch (_: java.io.IOException) {
                _uiState.value = _uiState.value.copy(batteryNotice = R.string.battery_failed)
            } catch (_: SecurityException) {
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
                refreshSaveSummaries()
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
            } catch (_: java.io.IOException) {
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
            } catch (_: java.io.IOException) {
                R.string.battery_failed
            } catch (_: SecurityException) {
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
        if (_uiState.value.syncGame == null || _uiState.value.syncBusy) return
        val transfer = container.saveSync.readQr(payload)
        if (transfer == null || transfer.state) {
            _uiState.value = _uiState.value.copy(
                syncErrorRes = R.string.sync_invalid_qr,
                syncSuccessRes = null,
            )
        } else {
            sync(transfer.code, transfer.toComputer)
        }
    }

    fun openSync(game: Game) {
        if (!_uiState.value.busy && !_uiState.value.importing) {
            incomingSync = null
            _uiState.value = _uiState.value.copy(
                syncGame = game,
                syncBusy = false,
                syncPhase = null,
                syncConflict = false,
                syncErrorRes = null,
                syncSuccessRes = null,
            )
        }
    }

    fun cancelSync() {
        val active = syncJob
        if (active != null && active.isActive) {
            syncJob = null
            active.cancel()
            _uiState.update {
                it.copy(
                    syncBusy = false,
                    syncPhase = null,
                    syncErrorRes = R.string.sync_cancelled,
                    syncSuccessRes = null,
                )
            }
        } else {
            closeSync()
        }
    }

    fun closeSync() {
        syncJob?.cancel()
        syncJob = null
        incomingSync = null
        _uiState.update {
            it.copy(
                syncGame = null,
                syncBusy = false,
                syncPhase = null,
                syncConflict = false,
                syncErrorRes = null,
                syncSuccessRes = null,
            )
        }
    }

    fun sync(code: String, toComputer: Boolean) {
        val game = _uiState.value.syncGame ?: return
        val pairing = container.saveSync.parseManualPairing(code)
        if (pairing == null) {
            _uiState.update {
                it.copy(
                    syncErrorRes = R.string.sync_invalid_pairing,
                    syncSuccessRes = null,
                )
            }
            return
        }
        val normalizedCode = pairing.code
        runSync { onPhase ->
            val client = container.saveSync
            if (toComputer) {
                val bytes = container.session.readBatteryFor(game.sha256)
                    ?: return@runSync SyncOutcome.Error(R.string.battery_missing)
                val reply = client.upload(
                    code = normalizedCode,
                    rom = game.sha256,
                    data = bytes,
                    state = false,
                    onPhase = onPhase,
                )
                if (reply.status != "ok") return@runSync SyncOutcome.Error(syncError(reply.status))
                client.remember(normalizedCode, game.sha256, bytes)
                return@runSync SyncOutcome.Success(R.string.sync_complete)
            }
            val reply = client.download(
                code = normalizedCode,
                rom = game.sha256,
                state = false,
                onPhase = onPhase,
            )
            if (reply.status != "ok") return@runSync SyncOutcome.Error(syncError(reply.status))
            val bytes = reply.data ?: return@runSync SyncOutcome.Error(R.string.sync_failed)
            val expected = container.session.readBatteryFor(game.sha256)?.let(SaveSyncClient::digest)
            val incoming = Incoming(game, normalizedCode, bytes, expected)
            if (expected != null && expected != SaveSyncClient.digest(bytes) && expected != client.base(normalizedCode, game.sha256)) {
                incomingSync = incoming
                SyncOutcome.Conflict
            } else {
                installSync(incoming, onPhase)
            }
        }
    }

    fun useComputerSave() {
        val incoming = incomingSync ?: return
        incomingSync = null
        runSync { onPhase -> installSync(incoming, onPhase) }
    }

    fun declineComputerSave() {
        incomingSync = null
        _uiState.update { it.copy(syncConflict = false) }
        closeSync()
    }

    private suspend fun installSync(incoming: Incoming, onPhase: (SyncPhase) -> Unit): SyncOutcome {
        val (game, code, bytes, expected) = incoming
        val applied = container.session.importBatteryFor(game.sha256, bytes) { current ->
            current?.let(SaveSyncClient::digest) == expected || current?.contentEquals(bytes) == true
        }
        if (!applied) return SyncOutcome.Error(R.string.sync_failed)
        container.saveSync.remember(code, game.sha256, bytes)
        refreshSaveSummaries()
        val acknowledged = try {
            container.saveSync.acknowledge(code, game.sha256, bytes, state = false, onPhase = onPhase).status == "ok"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        return SyncOutcome.Success(if (acknowledged) R.string.sync_complete else R.string.sync_applied_locally)
    }

    private fun syncError(status: String): Int = when (status) {
        "different-rom" -> R.string.sync_wrong_game
        "wrong-direction" -> R.string.sync_wrong_direction
        "cancelled" -> R.string.sync_not_applied
        else -> R.string.sync_failed
    }

    private sealed interface SyncOutcome {
        data class Success(val messageRes: Int) : SyncOutcome
        data class Error(val messageRes: Int) : SyncOutcome
        data object Conflict : SyncOutcome
    }

    private fun runSync(action: suspend (onPhase: (SyncPhase) -> Unit) -> SyncOutcome) {
        if (_uiState.value.syncBusy) return
        _uiState.update {
            it.copy(
                syncBusy = true,
                syncPhase = SyncPhase.CONNECTING,
                syncConflict = false,
                syncErrorRes = null,
                syncSuccessRes = null,
            )
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val outcome = try {
                    withContext(Dispatchers.IO) {
                        action { phase ->
                            if (syncJob === currentJob) {
                                _uiState.update { state ->
                                    if (state.syncGame != null && state.syncBusy) state.copy(syncPhase = phase) else state
                                }
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    SyncOutcome.Error(R.string.sync_failed)
                }
                if (syncJob !== currentJob) return@launch
                when (outcome) {
                    is SyncOutcome.Success -> _uiState.update {
                        if (it.syncGame == null) it else it.copy(
                            syncBusy = false,
                            syncPhase = null,
                            syncConflict = false,
                            syncErrorRes = null,
                            syncSuccessRes = outcome.messageRes,
                        )
                    }
                    is SyncOutcome.Error -> _uiState.update {
                        if (it.syncGame == null) it else it.copy(
                            syncBusy = false,
                            syncPhase = null,
                            syncConflict = false,
                            syncErrorRes = outcome.messageRes,
                            syncSuccessRes = null,
                        )
                    }
                    SyncOutcome.Conflict -> _uiState.update {
                        if (it.syncGame == null) it else it.copy(
                            syncBusy = false,
                            syncPhase = null,
                            syncConflict = true,
                            syncErrorRes = null,
                            syncSuccessRes = null,
                        )
                    }
                }
            } finally {
                if (syncJob === currentJob) {
                    syncJob = null
                }
            }
        }
        syncJob = job
        job.start()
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
            refreshSaveSummaries()
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(
            message = null,
            importFailure = null,
            batchSummary = null,
            showBatchDetails = false,
        )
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
