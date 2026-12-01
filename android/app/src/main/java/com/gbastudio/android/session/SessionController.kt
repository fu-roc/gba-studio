package com.gbastudio.android.session

import android.view.Surface
import com.gbastudio.android.data.SaveStore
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

    private var inputTouch = 0
    private var inputGamepad = 0
    private var lastSentMask = -1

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
            val corePlatform = if (result[1] == 1) "GBA" else "GB"
            _uiState.value = _uiState.value.copy(
                state = SessionState.PAUSED,
                platform = corePlatform,
                width = result[2],
                height = result[3],
            )
            runRequested = false
            lastSentMask = -1
            NativeBridge.nativeSetInput(handle, 0)
            NativeBridge.nativeSetSpeed(handle, _uiState.value.speed)
            NativeBridge.nativeSetMuted(handle, _uiState.value.muted)
            startWritebackLoop(sha)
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

    private fun closeLocked() {
        writebackJob?.cancel()
        writebackJob = null
        if (handle != 0L) {
            // Flush before teardown so a crash right after this point still
            // leaves the player's progress on disk.
            persistBatteryLocked(force = true)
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
        runRequested = false
        romSha = null
        pendingSurface = null
        _uiState.value = SessionUiState()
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
        }
    }

    suspend fun setForeground(value: Boolean) {
        commandMutex.withLock {
            foreground = value
            applyRunStateLocked()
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
        val shouldRun = runRequested && surfaceReady && foreground && audioFocused
        if (shouldRun) {
            NativeBridge.nativeStart(handle)
            NativeBridge.nativeResumeAudio(handle)
            _uiState.value = _uiState.value.copy(state = SessionState.RUNNING)
        } else {
            NativeBridge.nativePauseAudio(handle)
            NativeBridge.nativeStop(handle)
            clearInputLocked()
            if (_uiState.value.state != SessionState.OPENING && _uiState.value.state != SessionState.FAILED) {
                _uiState.value = _uiState.value.copy(state = SessionState.PAUSED)
            }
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
        }
    }

    // ------------------------------------------------------------------ input

    /**
     * Merges one input source by bit. Releasing a button on one source keeps it
     * held while another source still reports it.
     */
    fun setTouchMask(mask: Int) {
        inputTouch = InputMask.normalize(mask)
        dispatchInput()
    }

    fun setGamepadMask(mask: Int) {
        inputGamepad = InputMask.normalize(mask)
        dispatchInput()
    }

    private fun dispatchInput() {
        val merged = InputMask.normalize(inputTouch or inputGamepad)
        if (merged == lastSentMask) return
        lastSentMask = merged
        val h = handle
        if (h == 0L) return
        scope.launch { NativeBridge.nativeSetInput(h, merged) }
    }

    suspend fun clearInput() {
        commandMutex.withLock { clearInputLocked() }
    }

    private fun clearInputLocked() {
        inputTouch = 0
        inputGamepad = 0
        lastSentMask = 0
        if (handle != 0L) NativeBridge.nativeSetInput(handle, 0)
    }

    // ------------------------------------------------------------------ saves

    private fun startWritebackLoop(sha: String) {
        writebackJob?.cancel()
        writebackJob = scope.launch {
            while (isActive) {
                delay(10_000)
                commandMutex.withLock { persistBatteryLocked(force = false) }
            }
        }
    }

    private fun persistBatteryLocked(force: Boolean) {
        val h = handle
        val store = saveStore ?: return
        val sha = romSha ?: return
        if (h == 0L) return
        if (!force && !NativeBridge.nativeBatteryDirty(h)) return
        val bytes = NativeBridge.nativeSnapshotBattery(h) ?: return
        if (bytes.isEmpty()) return
        if (store.writeBattery(bytes)) {
            _events.tryEmit(SessionEvent.BatteryWritten(sha, System.currentTimeMillis()))
            _uiState.value = _uiState.value.copy(batterySavedAt = System.currentTimeMillis())
        } else {
            _events.tryEmit(SessionEvent.BatteryFailed(sha, "write_failed"))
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
            // The restored frame must not be followed by stale audio.
            NativeBridge.nativeResumeAudio(h)
        }
        ok
    }

    suspend fun stateInfo(slot: Int): SavestateInfo? = saveStore?.stateInfo(slot)

    suspend fun exportBattery(): ByteArray? = commandMutex.withLock {
        val h = handle
        if (h == 0L) return@withLock saveStore?.readBattery()
        NativeBridge.nativeSnapshotBattery(h)?.takeIf { it.isNotEmpty() }
            ?: saveStore?.readBattery()
    }

    /** Imports a battery file for a game that has no running session. */
    suspend fun importBatteryFor(sha: String, bytes: ByteArray): Boolean {
        storage.ensureDirectories()
        return SaveStore(storage, sha).writeBattery(bytes)
    }

    fun shutdown() {
        writebackJob?.cancel()
        val h = handle
        if (h != 0L) {
            runCatching { NativeBridge.nativeDestroy(h) }
            handle = 0L
        }
    }

    companion object {
        /** Removes every file the app owns for one game. */
        fun deleteGameFiles(sha: String, storage: StoragePaths) {
            storage.romFile(sha).delete()
            storage.saveDir(sha).deleteRecursively()
        }

        fun romExists(sha: String, storage: StoragePaths): Boolean =
            storage.romFile(sha).exists()
    }
}
