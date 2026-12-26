package com.gbastudio.android.ui.game

import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gbastudio.android.AppContainer
import com.gbastudio.android.data.DeckFinish
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.SavestateInfo
import com.gbastudio.android.data.SyncPhase
import com.gbastudio.android.data.VideoFilter
import com.gbastudio.android.session.SessionController
import com.gbastudio.android.session.SessionEvent
import com.gbastudio.android.session.SessionState
import com.gbastudio.android.session.SessionUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Snapshot of one savestate slot as the pause dashboard shows it. */
data class SlotInfo(val savedAt: Long, val platform: String)

enum class NoticeKind { INFO, SUCCESS, ERROR }

/** Structured transient status banner with explicit severity so errors never render green. */
data class GameNotice(
    val key: String,
    val kind: NoticeKind,
)

/** Live state for the guided Wi-Fi instant-save slot sync sheet. */
data class SlotSyncUiState(
    val slot: Int,
    val busy: Boolean = false,
    val phase: SyncPhase? = null,
    val confirmReplace: Boolean = false,
    val errorKey: String? = null,
    val successKey: String? = null,
)

class GameViewModel(
    private val container: AppContainer,
    val sha256: String,
) : ViewModel() {

    private val controller: SessionController = container.session

    val session: StateFlow<SessionUiState> = controller.uiState

    private val _game = MutableStateFlow<Game?>(null)
    val game: StateFlow<Game?> = _game.asStateFlow()

    private val _slots = MutableStateFlow<Map<Int, SlotInfo>>(emptyMap())
    val slots: StateFlow<Map<Int, SlotInfo>> = _slots.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _menuOpen = MutableStateFlow(false)
    val menuOpen: StateFlow<Boolean> = _menuOpen.asStateFlow()

    private val _notice = MutableStateFlow<GameNotice?>(null)
    val notice: StateFlow<GameNotice?> = _notice.asStateFlow()

    private val _exitBlocked = MutableStateFlow(false)
    val exitBlocked: StateFlow<Boolean> = _exitBlocked.asStateFlow()

    private val _slotSync = MutableStateFlow<SlotSyncUiState?>(null)
    val slotSync: StateFlow<SlotSyncUiState?> = _slotSync.asStateFlow()

    private data class ReceivedState(
        val code: String,
        val slot: Int,
        val bytes: ByteArray,
        val expected: ByteArray?,
    )

    private var receivedState: ReceivedState? = null
    private var syncJob: Job? = null
    private var preTurboSpeed: Int? = null

    init {
        viewModelScope.launch {
            val record = container.gameRepository.find(sha256)
            if (record == null) {
                _notice.value = GameNotice("rom_missing", NoticeKind.ERROR)
                return@launch
            }
            _game.value = record
            val rom = container.storage.romFile(sha256)
            if (!rom.isFile) {
                _notice.value = GameNotice("rom_missing", NoticeKind.ERROR)
                return@launch
            }
            // Ensure current persisted video filter & fast-forward audio are applied before open.
            val currentSettings = container.settingsRepository.settings.value
            controller.setVideoFilter(currentSettings.videoFilter.nativeId)
            controller.setFastForwardAudio(
                currentSettings.fastForwardVolume,
                currentSettings.muteAtHighSpeed,
            )
            controller.open(rom.absolutePath, record.displayName, sha256, record.platform)
            if (controller.uiState.value.state == SessionState.FAILED) {
                return@launch
            }
            refreshSlots()
            // The player pressed play by opening the game; the controller still
            // waits for a surface before the core actually ticks.
            controller.setRunEnabled(true)
            container.gameRepository.markPlayed(sha256)
        }
        viewModelScope.launch {
            controller.events.collect { event ->
                when (event) {
                    is SessionEvent.Failure ->
                        _notice.value = GameNotice("open_failed", NoticeKind.ERROR)
                    is SessionEvent.BatteryFailed ->
                        _notice.value = GameNotice("battery_write_failed", NoticeKind.ERROR)
                    is SessionEvent.StateSaved -> {
                        refreshSlots()
                        _notice.value = GameNotice("state_saved", NoticeKind.SUCCESS)
                    }
                    is SessionEvent.StateLoaded ->
                        _notice.value = GameNotice("state_loaded", NoticeKind.SUCCESS)
                    is SessionEvent.BatteryWritten -> Unit
                }
            }
        }
    }

    suspend fun refreshSlots() {
        val map = withContext(Dispatchers.IO) {
            buildMap {
                for (slot in 1..8) {
                    val info: SavestateInfo = controller.stateInfo(slot) ?: continue
                    put(slot, SlotInfo(info.savedAtEpochMs, info.platform))
                }
            }
        }
        _slots.value = map
    }

    fun attachSurface(surface: Surface) {
        viewModelScope.launch { controller.attachSurface(surface) }
    }

    fun detachSurface(surface: Surface) {
        viewModelScope.launch { controller.detachSurface(surface) }
    }

    fun openMenu() {
        if (_menuOpen.value) return
        releaseTemporaryTurbo()
        _menuOpen.value = true
        viewModelScope.launch {
            controller.setRunEnabled(false)
            controller.clearInput()
            refreshSlots()
        }
    }

    fun closeMenu(resume: Boolean) {
        if (!_menuOpen.value) return
        closeSlotSync()
        _menuOpen.value = false
        if (resume) viewModelScope.launch { controller.setRunEnabled(true) }
    }

    fun setSpeed(speed: Int) {
        preTurboSpeed = null
        viewModelScope.launch { controller.setSpeed(speed) }
    }

    fun cycleSpeed() {
        val next = when (session.value.speed) {
            1 -> 2
            2 -> 4
            else -> 1
        }
        setSpeed(next)
    }

    /** Momentary turbo boost while holding the HUD speed control; restores prior speed on release. */
    fun setTemporaryTurbo(active: Boolean) {
        if (active) {
            if (preTurboSpeed != null) return
            val current = session.value.speed
            preTurboSpeed = current
            val boost = if (current < 2) 2 else 4
            if (boost != current) {
                viewModelScope.launch { controller.setSpeed(boost) }
            }
        } else {
            releaseTemporaryTurbo()
        }
    }

    private fun releaseTemporaryTurbo() {
        val restore = preTurboSpeed ?: return
        preTurboSpeed = null
        viewModelScope.launch { controller.setSpeed(restore) }
    }

    fun setMuted(muted: Boolean) {
        viewModelScope.launch { controller.setMuted(muted) }
    }

    fun setVideoFilter(filter: VideoFilter) {
        container.settingsRepository.setVideoFilter(filter)
        viewModelScope.launch { controller.setVideoFilter(filter.nativeId) }
    }

    fun setDeckFinish(finish: DeckFinish) {
        container.settingsRepository.setDeckFinish(finish)
    }

    fun setVibrationEnabled(enabled: Boolean) {
        container.settingsRepository.setVibrationEnabled(enabled)
    }

    fun setTouchMask(mask: Int) {
        controller.setTouchMask(mask)
    }

    fun setGamepadMask(mask: Int) {
        controller.setGamepadMask(mask)
    }

    // ------------------------------------------------------------------ quick save / load / reset

    fun quickSave() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.quickSave()
            _busy.value = false
            _notice.value = if (ok) {
                GameNotice("quick_saved", NoticeKind.SUCCESS)
            } else {
                GameNotice("quick_failed", NoticeKind.ERROR)
            }
        }
    }

    fun quickLoad() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.quickLoad()
            _busy.value = false
            _notice.value = if (ok) {
                GameNotice("quick_loaded", NoticeKind.SUCCESS)
            } else {
                GameNotice("quick_failed", NoticeKind.ERROR)
            }
        }
    }

    fun resetGame() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.resetGame()
            _busy.value = false
            _notice.value = if (ok) {
                GameNotice("restarted", NoticeKind.SUCCESS)
            } else {
                GameNotice("open_failed", NoticeKind.ERROR)
            }
            if (ok && _menuOpen.value) {
                closeMenu(resume = true)
            }
        }
    }

    // ------------------------------------------------------------------ manual save slots

    fun saveState(slot: Int) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.saveState(slot)
            _busy.value = false
            if (!ok) _notice.value = GameNotice("state_save_failed", NoticeKind.ERROR)
        }
    }

    fun loadState(slot: Int) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.loadState(slot)
            _busy.value = false
            if (!ok) _notice.value = GameNotice("state_load_failed", NoticeKind.ERROR)
        }
    }

    // ------------------------------------------------------------------ guided slot Wi-Fi sync

    fun savedSyncCode(): String = container.saveSync.savedCode()

    fun selectSlotSync(slot: Int) {
        if (!_busy.value && slot in 1..8 && session.value.platform == "GBA") {
            receivedState = null
            _slotSync.value = SlotSyncUiState(slot = slot)
        }
    }

    fun closeSlotSync() {
        syncJob?.cancel()
        syncJob = null
        receivedState = null
        _slotSync.value = null
    }

    fun cancelSlotTransfer() {
        val current = _slotSync.value ?: return
        if (!current.busy) return
        syncJob?.cancel()
        syncJob = null
        receivedState = null
        _slotSync.value = current.copy(
            busy = false,
            phase = null,
            confirmReplace = false,
            errorKey = "sync_cancelled",
            successKey = null,
        )
    }

    fun syncSlotFromQr(payload: String) {
        val current = _slotSync.value ?: return
        if (current.busy) return
        val transfer = container.saveSync.readQr(payload)?.takeIf { it.state }
        if (transfer == null) {
            _slotSync.value = current.copy(
                errorKey = "state_sync_bad_qr",
                successKey = null,
            )
            return
        }
        launchSlotSync(
            slot = current.slot,
            code = transfer.code,
            toComputer = transfer.toComputer,
        )
    }

    fun syncSlotManual(codeInput: String, toComputer: Boolean) {
        val current = _slotSync.value ?: return
        if (current.busy) return
        val pairing = container.saveSync.parseManualPairing(codeInput)
        if (pairing == null) {
            _slotSync.value = current.copy(
                errorKey = "sync_invalid_pairing",
                successKey = null,
            )
            return
        }
        launchSlotSync(
            slot = current.slot,
            code = pairing.code,
            toComputer = toComputer,
        )
    }

    private fun launchSlotSync(slot: Int, code: String, toComputer: Boolean) {
        val client = container.saveSync
        syncJob?.cancel()
        receivedState = null
        _slotSync.value = SlotSyncUiState(
            slot = slot,
            busy = true,
            phase = SyncPhase.CONNECTING,
        )
        syncJob = viewModelScope.launch {
            try {
                val onPhase: (SyncPhase) -> Unit = { phase ->
                    _slotSync.update { current ->
                        if (current != null && current.busy && current.slot == slot) {
                            current.copy(phase = phase)
                        } else {
                            current
                        }
                    }
                }
                if (toComputer) {
                    val bytes = controller.stateForSync(sha256, slot)
                    if (bytes == null) {
                        finishSlotSyncError(slot, "state_sync_empty")
                        return@launch
                    }
                    val response = withContext(Dispatchers.IO) {
                        client.upload(code, sha256, bytes, state = true, onPhase = onPhase)
                    }
                    if (response.status == "ok") {
                        finishSlotSyncSuccess(slot, "state_sync_complete")
                    } else {
                        finishSlotSyncError(slot, syncErrorKey(response.status))
                    }
                    return@launch
                }

                val response = withContext(Dispatchers.IO) {
                    client.download(code, sha256, state = true, onPhase = onPhase)
                }
                if (response.status != "ok") {
                    finishSlotSyncError(slot, syncErrorKey(response.status))
                    return@launch
                }
                val bytes = response.data
                if (bytes == null) {
                    finishSlotSyncError(slot, "state_sync_failed")
                    return@launch
                }
                val expected = controller.stateForSync(sha256, slot)
                val incoming = ReceivedState(code, slot, bytes, expected)
                val hasExisting = withContext(Dispatchers.IO) { controller.stateInfo(slot) != null }
                if (hasExisting && expected?.contentEquals(bytes) != true) {
                    var transitioned = false
                    _slotSync.update { current ->
                        if (current != null && current.busy && current.slot == slot) {
                            transitioned = true
                            SlotSyncUiState(
                                slot = slot,
                                busy = false,
                                phase = null,
                                confirmReplace = true,
                            )
                        } else {
                            transitioned = false
                            current
                        }
                    }
                    if (transitioned) {
                        receivedState = incoming
                    }
                } else {
                    applyReceivedState(incoming)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finishSlotSyncError(slot, "state_sync_failed")
            } finally {
                if (syncJob === coroutineContext[Job]) {
                    syncJob = null
                }
            }
        }
    }

    fun confirmSlotSync() {
        val incoming = receivedState ?: return
        val current = _slotSync.value ?: return
        if (current.busy) return
        syncJob?.cancel()
        _slotSync.value = current.copy(
            busy = true,
            phase = SyncPhase.TRANSFERRING,
            confirmReplace = false,
            errorKey = null,
            successKey = null,
        )
        syncJob = viewModelScope.launch {
            try {
                applyReceivedState(incoming)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finishSlotSyncError(incoming.slot, "state_sync_failed")
            } finally {
                if (syncJob === coroutineContext[Job]) {
                    syncJob = null
                }
            }
        }
    }

    fun declineSlotSyncConflict() {
        val current = _slotSync.value ?: return
        receivedState = null
        _slotSync.value = current.copy(
            confirmReplace = false,
            errorKey = null,
            successKey = null,
        )
    }

    private suspend fun applyReceivedState(incoming: ReceivedState) {
        val (code, slot, bytes, expected) = incoming
        val installed = controller.installSyncedState(sha256, slot, bytes, expected)
        if (!installed) {
            finishSlotSyncError(slot, "state_sync_failed")
            return
        }
        receivedState = null
        refreshSlots()
        val acknowledged = try {
            withContext(Dispatchers.IO) {
                container.saveSync.acknowledge(code, sha256, bytes, state = true)
            }.status == "ok"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        finishSlotSyncSuccess(
            slot = slot,
            key = if (acknowledged) "state_sync_complete" else "state_sync_local",
        )
    }

    private fun finishSlotSyncSuccess(slot: Int, key: String) {
        var updated = false
        _slotSync.update { current ->
            if (current != null && current.busy && current.slot == slot) {
                updated = true
                SlotSyncUiState(
                    slot = slot,
                    busy = false,
                    phase = null,
                    successKey = key,
                )
            } else {
                updated = false
                current
            }
        }
        if (updated) {
            _notice.value = GameNotice(key, NoticeKind.SUCCESS)
        }
    }

    private fun finishSlotSyncError(slot: Int, key: String) {
        _slotSync.update { current ->
            if (current != null && current.busy && current.slot == slot) {
                SlotSyncUiState(
                    slot = slot,
                    busy = false,
                    phase = null,
                    errorKey = key,
                )
            } else {
                current
            }
        }
    }

    private fun syncErrorKey(status: String): String = when (status) {
        "different-rom" -> "state_sync_wrong_rom"
        "wrong-direction" -> "state_sync_wrong_direction"
        "cancelled" -> "state_sync_cancelled"
        else -> "state_sync_failed"
    }

    // ------------------------------------------------------------------ audio & lifecycle

    fun setAudioFocus(value: Boolean) {
        viewModelScope.launch { controller.setAudioFocus(value) }
    }

    fun consumeNotice() {
        _notice.value = null
    }

    fun dismissExitBlocked() {
        _exitBlocked.value = false
    }

    fun exit(discardUnsaved: Boolean = false, onExited: () -> Unit) {
        if (_busy.value) return
        releaseTemporaryTurbo()
        closeSlotSync()
        _exitBlocked.value = false
        _busy.value = true
        viewModelScope.launch {
            val closed = if (discardUnsaved) {
                controller.close()
                true
            } else {
                controller.closeForPlayer()
            }
            if (closed) {
                onExited()
            } else {
                _busy.value = false
                _exitBlocked.value = true
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        syncJob?.cancel()
        controller.closeIfCurrent(sha256)
    }

    class Factory(
        private val container: AppContainer,
        private val sha256: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            GameViewModel(container, sha256) as T
    }
}
