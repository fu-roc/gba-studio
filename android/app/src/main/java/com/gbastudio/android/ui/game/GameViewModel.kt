package com.gbastudio.android.ui.game

import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gbastudio.android.AppContainer
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SavestateInfo
import com.gbastudio.android.session.SessionController
import com.gbastudio.android.session.SessionEvent
import com.gbastudio.android.session.SessionUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Snapshot of one savestate slot as the pause menu shows it. */
data class SlotInfo(val savedAt: Long, val platform: String)
data class SlotSyncSelection(val slot: Int, val confirmReplace: Boolean = false)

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

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()
    private val _exitBlocked = MutableStateFlow(false)
    val exitBlocked: StateFlow<Boolean> = _exitBlocked.asStateFlow()
    private val _slotSync = MutableStateFlow<SlotSyncSelection?>(null)
    val slotSync: StateFlow<SlotSyncSelection?> = _slotSync.asStateFlow()
    private data class ReceivedState(val code: String, val slot: Int, val bytes: ByteArray, val expected: ByteArray?)
    private var receivedState: ReceivedState? = null

    init {
        viewModelScope.launch {
            val record = container.gameRepository.find(sha256)
            if (record == null) {
                _notice.value = "rom_missing"
                return@launch
            }
            _game.value = record
            val rom = container.storage.romFile(sha256)
            if (!rom.isFile) {
                _notice.value = "rom_missing"
                return@launch
            }
            controller.open(rom.absolutePath, record.displayName, sha256, record.platform)
            if (controller.uiState.value.state == com.gbastudio.android.session.SessionState.FAILED) {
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
                    is SessionEvent.Failure -> _notice.value = "open_failed"
                    is SessionEvent.BatteryFailed -> _notice.value = "battery_write_failed"
                    is SessionEvent.StateSaved -> {
                        refreshSlots()
                        _notice.value = "state_saved"
                    }
                    is SessionEvent.StateLoaded -> _notice.value = "state_loaded"
                    is SessionEvent.BatteryWritten -> Unit
                }
            }
        }
    }

    suspend fun refreshSlots() {
        val map = mutableMapOf<Int, SlotInfo>()
        for (slot in 1..8) {
            val info: SavestateInfo = controller.stateInfo(slot) ?: continue
            map[slot] = SlotInfo(info.savedAtEpochMs, info.platform)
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
        _menuOpen.value = true
        viewModelScope.launch {
            controller.setRunEnabled(false)
            controller.clearInput()
            refreshSlots()
        }
    }

    fun closeMenu(resume: Boolean) {
        if (!_menuOpen.value) return
        _menuOpen.value = false
        if (resume) viewModelScope.launch { controller.setRunEnabled(true) }
    }

    fun setSpeed(speed: Int) {
        viewModelScope.launch { controller.setSpeed(speed) }
    }

    fun setMuted(muted: Boolean) {
        viewModelScope.launch { controller.setMuted(muted) }
    }

    fun setTouchMask(mask: Int) {
        controller.setTouchMask(mask)
    }

    fun setGamepadMask(mask: Int) {
        controller.setGamepadMask(mask)
    }

    fun saveState(slot: Int) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.saveState(slot)
            _busy.value = false
            if (!ok) _notice.value = "state_save_failed"
        }
    }

    fun loadState(slot: Int) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = controller.loadState(slot)
            _busy.value = false
            if (!ok) _notice.value = "state_load_failed"
        }
    }

    fun selectSlotSync(slot: Int) {
        if (!_busy.value && slot in 1..8 && session.value.platform == "GBA") {
            _slotSync.value = SlotSyncSelection(slot)
        }
    }

    fun cancelSlotSync() {
        if (_busy.value) return
        _slotSync.value = null
        receivedState = null
    }

    fun syncSlotFromQr(payload: String) {
        val slot = _slotSync.value?.slot ?: return
        val client = container.saveSync
        val transfer = client.readQr(payload)?.takeIf { it.state }
        if (transfer == null) {
            cancelSlotSync()
            _notice.value = "state_sync_bad_qr"
            return
        }
        performSlotSync {
            if (transfer.toComputer) {
                val bytes = controller.stateForSync(sha256, slot) ?: return@performSlotSync "state_sync_empty"
                val response = client.request(transfer.code, sha256, "upload", bytes, state = true)
                return@performSlotSync syncNotice(response.status)
            }
            val response = client.request(transfer.code, sha256, "download", state = true)
            if (response.status != "ok") return@performSlotSync syncNotice(response.status)
            val bytes = response.data ?: return@performSlotSync "state_sync_failed"
            val expected = controller.stateForSync(sha256, slot)
            val incoming = ReceivedState(transfer.code, slot, bytes, expected)
            if (controller.stateInfo(slot) != null && expected?.contentEquals(bytes) != true) {
                withContext(Dispatchers.Main) {
                    receivedState = incoming
                    _slotSync.value = SlotSyncSelection(slot, confirmReplace = true)
                }
                null
            } else applyReceivedState(incoming)
        }
    }

    fun confirmSlotSync() {
        val incoming = receivedState ?: return
        performSlotSync { applyReceivedState(incoming) }
    }

    private suspend fun applyReceivedState(incoming: ReceivedState): String {
        val (code, slot, bytes, expected) = incoming
        if (!controller.installSyncedState(sha256, slot, bytes, expected)) return "state_sync_failed"
        val acknowledged = runCatching { container.saveSync.request(code, sha256, "done", bytes, state = true) }
            .getOrNull()?.status == "ok"
        return if (acknowledged) "state_sync_complete" else "state_sync_local"
    }

    private fun syncNotice(status: String): String = when (status) {
        "ok" -> "state_sync_complete"
        "different-rom" -> "state_sync_wrong_rom"
        "cancelled" -> "state_sync_cancelled"
        else -> "state_sync_failed"
    }

    private fun performSlotSync(action: suspend () -> String?) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                "state_sync_failed"
            } finally {
                _busy.value = false
            }
            if (message != null) {
                cancelSlotSync()
                refreshSlots()
                _notice.value = message
            }
        }
    }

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
        _exitBlocked.value = false
        _busy.value = true
        viewModelScope.launch {
            val closed = if (discardUnsaved) {
                controller.close()
                true
            } else controller.closeForPlayer()
            if (closed) onExited()
            else {
                _busy.value = false
                _exitBlocked.value = true
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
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
