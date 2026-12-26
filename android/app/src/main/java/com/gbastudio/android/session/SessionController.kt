package com.gbastudio.android.session

import android.view.Surface
import com.gbastudio.android.data.SaveStore
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SavestateContainer
import com.gbastudio.android.data.SavestateInfo
import com.gbastudio.android.data.StoragePaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class SessionState { IDLE, OPENING, RUNNING, PAUSED, CLOSING, FAILED }

/** Low-frequency state the UI observes; frames never travel through here. */
data class SessionUiState(
    val state: SessionState = SessionState.IDLE,
    val romSha256: String? = null,
    val displayName: String = "",
    val platform: String = "GBA",
    val width: Int = 240,
    val height: Int = 160,
    val speed: Int = 1,
    val muted: Boolean = false,
    val error: String? = null,
    val batterySavedAt: Long? = null,
    val videoFilter: Int = 0,
    val quickSlotSavedAt: Long? = null,
)

sealed interface SessionEvent {
    data class BatteryWritten(val sha: String, val at: Long) : SessionEvent
    data class BatteryFailed(val sha: String, val message: String) : SessionEvent
    data class StateSaved(val sha: String, val slot: Int) : SessionEvent
    data class StateLoaded(val sha: String, val slot: Int) : SessionEvent
    data class Failure(val message: String) : SessionEvent
}

/**
 * The single owner of the native session.
 *
 * All native calls are serialised through [commandMutex] on the session scope's
 * IO dispatcher, so a rotate, a background transition and a user tap can never
 * interleave inside the core. Commands carry the session id they were issued
 * for; results arriving for a replaced session are dropped.
 */
class SessionController(
    private val storage: StoragePaths,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _uiState = MutableStateFlow(SessionUiState())
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    private val commandMutex = Mutex()

    @Volatile
    private var handle: Long = 0L

    @Volatile
    private var sessionId: Long = 0L

    private var saveStore: SaveStore? = null
    private var romSha: String? = null

    private var surfaceGeneration: Int = 0
    private var attachedSurface: Surface? = null
    private var surfaceReady = false

    /**
     * A Surface handed over before the ROM finished opening. The SurfaceView is
     * created by Compose before [open] returns, so the only correct behaviour is
     * to hold the Surface and attach it once a handle exists.
     */
    private var pendingSurface: Surface? = null

    /** True when the player wants the game running; the UI decides when it may. */
    private var runRequested = false
    private var foreground = true
    private var audioFocused = true
    private var fastForwardVolume = 0.5f
    private var muteHighSpeed = true
    private var videoFilter = 0

    private var inputTouch = 0
    private var inputGamepad = 0
    private var lastSentMask = -1
    private val inputLock = Any()

    private var writebackJob: Job? = null

    init {
        SavestateContainer.setCoreBuildId(runCatching { NativeBridge.nativeBuildId() }.getOrDefault("unknown"))
    }

    val coreBuildId: String get() = SavestateContainer.currentCoreBuildId()

    // ---------------------------------------------------------------- session

    suspend fun open(romPath: String, displayName: String, sha: String, platform: String) {
        commandMutex.withLock {
            if (handle != 0L) closeLocked()
            val id = sessionId + 1
            sessionId = id
            romSha = sha
            _uiState.value = SessionUiState(
                state = SessionState.OPENING,
                romSha256 = sha,
                displayName = displayName,
                platform = platform,
                videoFilter = videoFilter,
            )

            val newHandle = NativeBridge.nativeCreate()
            storage.ensureDirectories()
            val store = SaveStore(storage, sha)
            val battery = store.readBattery()
            val result = NativeBridge.nativeOpen(newHandle, romPath, battery)
            if (sessionId != id) {
                // A newer open superseded this one; release the orphan.
                NativeBridge.nativeDestroy(newHandle)
                return@withLock
            }
            if (result.getOrNull(0) != 1) {
                NativeBridge.nativeDestroy(newHandle)
                _uiState.value = _uiState.value.copy(state = SessionState.FAILED, error = "open_failed")
                _events.tryEmit(SessionEvent.Failure("open_failed"))
                return@withLock
            }

            handle = newHandle
            saveStore = store
            val quickInfo = withContext(Dispatchers.IO) { store.quickStateInfo() }
            val corePlatform = if (result[1] == 1) "GBA" else if (platform == "GBC") "GBC" else "GB"
            _uiState.value = _uiState.value.copy(
                state = SessionState.PAUSED,
                platform = corePlatform,
                width = result[2],
                height = result[3],
                videoFilter = videoFilter,
                quickSlotSavedAt = quickInfo?.savedAtEpochMs,
            )
            runRequested = false
            lastSentMask = -1
            NativeBridge.nativeSetInput(handle, 0)
            NativeBridge.nativeSetSpeed(handle, _uiState.value.speed)
            NativeBridge.nativeSetMuted(handle, _uiState.value.muted)
            NativeBridge.nativeSetFastForwardAudio(handle, fastForwardVolume, muteHighSpeed)
            NativeBridge.nativeSetVideoFilter(handle, videoFilter)
            startWritebackLoop()
            // Compose may have produced the Surface before the ROM finished
            // opening; attach it now that there is a core to render into.
            val pending = pendingSurface
            if (pending != null && pending.isValid) {
                pendingSurface = null
                attachSurfaceLocked(pending)
            }
        }
    }

    suspend fun close() {
        commandMutex.withLock { closeLocked() }
    }

    suspend fun closeForPlayer(): Boolean =
        commandMutex.withLock { closeLocked(requireWriteback = true) }

    fun closeIfCurrent(sha: String) {
        val expected = sessionId
        scope.launch {
            commandMutex.withLock {
                if (sessionId == expected && romSha == sha) closeLocked()
            }
        }
    }

    private suspend fun closeLocked(requireWriteback: Boolean = false): Boolean {
        if (handle != 0L) {
            _uiState.value = _uiState.value.copy(state = SessionState.CLOSING)
            clearInputLocked()
            // Flush before teardown so a crash right after this point still
            // leaves the player's progress on disk.
            NativeBridge.nativePauseAudio(handle)
            NativeBridge.nativeStop(handle)
            if (!persistBatteryLocked() && requireWriteback) {
                runRequested = false
                _uiState.value = _uiState.value.copy(state = SessionState.PAUSED)
                return false
            }
            if (attachedSurface != null) {
                surfaceGeneration++
                NativeBridge.nativeDetachSurface(handle, surfaceGeneration)
                attachedSurface = null
                surfaceReady = false
            }
            NativeBridge.nativeStopAudio(handle)
            NativeBridge.nativeStop(handle)
            NativeBridge.nativeClose(handle)
            NativeBridge.nativeDestroy(handle)
            handle = 0L
        }
        writebackJob?.cancel()
        writebackJob = null
        runRequested = false
        saveStore = null
        romSha = null
        pendingSurface = null
        _uiState.value = SessionUiState(videoFilter = videoFilter)
        return true
    }

    // ---------------------------------------------------------------- surface

    suspend fun attachSurface(surface: Surface) {
        commandMutex.withLock {
            if (handle == 0L) {
                // No core yet: keep the Surface so [open] can attach it.
                pendingSurface = surface
                return@withLock
            }
            pendingSurface = null
            attachSurfaceLocked(surface)
        }
    }

    private fun attachSurfaceLocked(surface: Surface) {
        surfaceGeneration++
        val generation = surfaceGeneration
        if (attachedSurface != null && attachedSurface !== surface) {
            NativeBridge.nativeDetachSurface(handle, generation - 1)
        }
        val attached = NativeBridge.nativeAttachSurface(handle, surface, generation)
        if (generation != surfaceGeneration) {
            // A newer surface arrived while this call was in flight.
            NativeBridge.nativeDetachSurface(handle, generation)
            return
        }
        attachedSurface = if (attached) surface else null
        surfaceReady = attached
        if (attached) NativeBridge.nativeStartAudio(handle)
        applyRunStateLocked()
    }

    suspend fun detachSurface(surface: Surface) {
        commandMutex.withLock {
            if (handle == 0L) {
                if (pendingSurface === surface) pendingSurface = null
                return@withLock
            }
            if (attachedSurface !== surface) return@withLock
            surfaceGeneration++
            NativeBridge.nativeDetachSurface(handle, surfaceGeneration)
            attachedSurface = null
            surfaceReady = false
            NativeBridge.nativeStopAudio(handle)
            applyRunStateLocked()
        }
    }

    // ------------------------------------------------------------- run control

    suspend fun setRunEnabled(enabled: Boolean) {
        commandMutex.withLock {
            runRequested = enabled
            applyRunStateLocked()
            if (!enabled) persistBatteryLocked()
        }
    }

    suspend fun setForeground(value: Boolean) {
        commandMutex.withLock {
            foreground = value
            applyRunStateLocked()
            if (!value) persistBatteryLocked()
        }
    }

    suspend fun setAudioFocus(value: Boolean) {
        commandMutex.withLock {
            audioFocused = value
            applyRunStateLocked()
        }
    }

    /**
     * Runs the core only when the player asked for it, a surface is attached and
     * the app is in the foreground with audio. Every other combination pauses.
     */
    private fun applyRunStateLocked() {
        if (handle == 0L) return
        val shouldRun = runRequested && surfaceReady && foreground && (audioFocused || _uiState.value.muted)
        if (shouldRun) {
            NativeBridge.nativeStart(handle)
            NativeBridge.nativeResumeAudio(handle)
            _uiState.value = _uiState.value.copy(state = SessionState.RUNNING)
        } else {
            NativeBridge.nativePauseAudio(handle)
            NativeBridge.nativeStop(handle)
            if (_uiState.value.state != SessionState.OPENING && _uiState.value.state != SessionState.FAILED) {
                _uiState.value = _uiState.value.copy(state = SessionState.PAUSED)
            }
            clearInputLocked()
        }
    }

    suspend fun setSpeed(speed: Int) {
        commandMutex.withLock {
            if (handle == 0L) return@withLock
            NativeBridge.nativeSetSpeed(handle, speed)
            _uiState.value = _uiState.value.copy(speed = speed)
        }
    }

    suspend fun setMuted(muted: Boolean) {
        commandMutex.withLock {
            if (handle == 0L) return@withLock
            NativeBridge.nativeSetMuted(handle, muted)
            _uiState.value = _uiState.value.copy(muted = muted)
            applyRunStateLocked()
        }
    }

    suspend fun setFastForwardAudio(volume: Float, muteAtHighSpeed: Boolean) {
        commandMutex.withLock {
            fastForwardVolume = volume.coerceIn(0f, 1f)
            muteHighSpeed = muteAtHighSpeed
            if (handle != 0L) NativeBridge.nativeSetFastForwardAudio(handle, fastForwardVolume, muteHighSpeed)
        }
    }

    suspend fun setVideoFilter(mode: Int) {
        commandMutex.withLock {
            val normalized = mode.coerceIn(0, 2)
            videoFilter = normalized
            if (handle != 0L) NativeBridge.nativeSetVideoFilter(handle, normalized)
            _uiState.value = _uiState.value.copy(videoFilter = normalized)
        }
    }

    suspend fun resetGame(): Boolean = commandMutex.withLock {
        val h = handle
        if (h == 0L) return@withLock false
        clearInputLocked()
        // Flush any dirty SRAM before resetting the core.
        persistBatteryLocked()
        NativeBridge.nativeReset(h)
    }

    // ------------------------------------------------------------------ input

    /**
     * Merges one input source by bit. Releasing a button on one source keeps it
     * held while another source still reports it.
     */
    fun setTouchMask(mask: Int) = synchronized(inputLock) {
        inputTouch = mask
        dispatchInput()
    }

    fun setGamepadMask(mask: Int) = synchronized(inputLock) {
        inputGamepad = mask
        dispatchInput()
    }

    private fun dispatchInput() {
        val h = handle
        if (h == 0L || _uiState.value.state != SessionState.RUNNING) {
            inputTouch = 0
            inputGamepad = 0
            return
        }
        val merged = InputMask.normalize(inputTouch or inputGamepad)
        if (merged == lastSentMask) return
        lastSentMask = merged
        NativeBridge.nativeSetInput(h, merged)
    }

    suspend fun clearInput() {
        commandMutex.withLock { clearInputLocked() }
    }

    private fun clearInputLocked() = synchronized(inputLock) {
        inputTouch = 0
        inputGamepad = 0
        lastSentMask = 0
        if (handle != 0L) NativeBridge.nativeSetInput(handle, 0)
    }

    // ------------------------------------------------------------------ saves

    private fun startWritebackLoop() {
        writebackJob?.cancel()
        writebackJob = scope.launch {
            while (isActive) {
                delay(10_000)
                commandMutex.withLock { persistBatteryLocked() }
            }
        }
    }

    private suspend fun persistBatteryLocked(): Boolean {
        val h = handle
        val store = saveStore ?: return true
        val sha = romSha ?: return true
        if (h == 0L) return true
        val bytes = NativeBridge.nativeSnapshotBattery(h) ?: return true
        if (bytes.isEmpty()) return true
        if (withContext(Dispatchers.IO) { store.writeBattery(bytes) }) {
            _events.tryEmit(SessionEvent.BatteryWritten(sha, System.currentTimeMillis()))
            _uiState.value = _uiState.value.copy(batterySavedAt = System.currentTimeMillis())
            return true
        } else {
            _events.tryEmit(SessionEvent.BatteryFailed(sha, "write_failed"))
            return false
        }
    }

    suspend fun saveState(slot: Int): Boolean = commandMutex.withLock {
        val h = handle
        val store = saveStore ?: return@withLock false
        val sha = romSha ?: return@withLock false
        if (h == 0L) return@withLock false
        val payload = NativeBridge.nativeCaptureState(h) ?: return@withLock false
        val platform = _uiState.value.platform
        val ok = store.writeState(slot, platform, payload)
        if (ok) _events.tryEmit(SessionEvent.StateSaved(sha, slot))
        ok
    }

    suspend fun loadState(slot: Int): Boolean = commandMutex.withLock {
        val h = handle
        val store = saveStore ?: return@withLock false
        val sha = romSha ?: return@withLock false
        if (h == 0L) return@withLock false
        val payload = store.readState(slot) ?: return@withLock false
        val ok = NativeBridge.nativeRestoreState(h, payload)
        if (ok) {
            _events.tryEmit(SessionEvent.StateLoaded(sha, slot))
        }
        ok
    }

    suspend fun stateInfo(slot: Int): SavestateInfo? = saveStore?.stateInfo(slot)

    suspend fun quickSave(): Boolean = commandMutex.withLock {
        val h = handle
        val store = saveStore ?: return@withLock false
        if (h == 0L) return@withLock false
        val payload = NativeBridge.nativeCaptureState(h) ?: return@withLock false
        val platform = _uiState.value.platform
        val ok = withContext(Dispatchers.IO) { store.writeQuickState(platform, payload) }
        if (ok) {
            val savedAt = withContext(Dispatchers.IO) { store.quickStateInfo()?.savedAtEpochMs }
                ?: System.currentTimeMillis()
            _uiState.value = _uiState.value.copy(quickSlotSavedAt = savedAt)
        }
        ok
    }

    suspend fun quickLoad(): Boolean = commandMutex.withLock {
        val h = handle
        val store = saveStore ?: return@withLock false
        if (h == 0L) return@withLock false
        val payload = withContext(Dispatchers.IO) { store.readQuickState() } ?: return@withLock false
        NativeBridge.nativeRestoreState(h, payload)
    }

    suspend fun quickStateInfo(): SavestateInfo? = withContext(Dispatchers.IO) {
        saveStore?.quickStateInfo()
    }

    suspend fun stateForSync(sha: String, slot: Int): ByteArray? = commandMutex.withLock {
        if (romSha != sha || _uiState.value.platform != "GBA" || slot !in 1..8) return@withLock null
        withContext(Dispatchers.IO) { saveStore?.readState(slot) }
    }

    suspend fun installSyncedState(sha: String, slot: Int, payload: ByteArray, expected: ByteArray?): Boolean =
        commandMutex.withLock {
            val store = saveStore ?: return@withLock false
            if (romSha != sha || _uiState.value.platform != "GBA" || slot !in 1..8 ||
                !SaveSyncClient.isPortableState(payload)
            ) return@withLock false
            withContext(Dispatchers.IO) {
                val current = store.readState(slot)
                if (current?.contentEquals(payload) == true) return@withContext true
                if (expected == null && current != null || expected != null && current?.contentEquals(expected) != true) {
                    return@withContext false
                }
                val probe = NativeBridge.nativeCreate()
                try {
                    val opened = NativeBridge.nativeOpen(probe, storage.romFile(sha).absolutePath, null)
                    if (opened.getOrNull(0) != 1 || !NativeBridge.nativeRestoreState(probe, payload)) {
                        return@withContext false
                    }
                } finally {
                    NativeBridge.nativeDestroy(probe)
                }
                store.replaceSyncedState(slot, payload)
            }
        }

    suspend fun readBatteryFor(sha: String): ByteArray? = commandMutex.withLock {
        if (handle != 0L || !storage.romFile(sha).isFile) return@withLock null
        SaveStore(storage, sha).readBattery()
    }

    suspend fun importBatteryFor(
        sha: String,
        bytes: ByteArray,
        allowReplace: (ByteArray?) -> Boolean = { true },
    ): Boolean = commandMutex.withLock {
        if (handle != 0L || bytes.size !in SaveStore.gbaBatterySizes) return@withLock false
        val rom = storage.romFile(sha)
        if (!rom.isFile) return@withLock false
        val store = SaveStore(storage, sha)
        val current = store.readBattery()
        if (!allowReplace(current)) return@withLock false
        if (current?.contentEquals(bytes) == true) return@withLock true
        val probe = NativeBridge.nativeCreate()
        try {
            val result = NativeBridge.nativeOpen(probe, rom.absolutePath, bytes)
            if (result.getOrNull(0) != 1 || result.getOrNull(1) != 1) return@withLock false
            val snapshot = NativeBridge.nativeSnapshotBattery(probe)
            if (snapshot != null && !snapshot.contentEquals(bytes)) return@withLock false
        } finally {
            NativeBridge.nativeDestroy(probe)
        }
        store.writeBattery(bytes)
    }

    fun shutdown() {
        writebackJob?.cancel()
        val h = handle
        if (h != 0L) {
            runCatching { NativeBridge.nativeDestroy(h) }
            handle = 0L
        }
    }

}
