package com.gbastudio.android.session

import android.view.Surface

/**
 * Direct JNI surface. Every call takes the session handle; handles are never
 * reused, so a stale session can never reach a newer core.
 */
internal object NativeBridge {
    init {
        System.loadLibrary("gbastudio")
    }

    external fun nativeBuildId(): String

    /** Returns 0 for unrecognized contents, 1 for GBA, 2 for GB and 3 for GBC. */
    external fun nativeProbeRom(path: String): Int

    external fun nativeCreate(): Long

    external fun nativeDestroy(handle: Long)

    /** Returns [ok, platform, width, height]. */
    external fun nativeOpen(handle: Long, romPath: String, battery: ByteArray?): IntArray

    external fun nativeAttachSurface(handle: Long, surface: Surface, generation: Int): Boolean

    external fun nativeDetachSurface(handle: Long, generation: Int)

    external fun nativeStartAudio(handle: Long): Boolean

    external fun nativeStopAudio(handle: Long)

    external fun nativePauseAudio(handle: Long)

    external fun nativeResumeAudio(handle: Long)

    external fun nativeStart(handle: Long)

    external fun nativeStop(handle: Long)

    external fun nativeClose(handle: Long)

    external fun nativeSetSpeed(handle: Long, speed: Int)

    external fun nativeSetMuted(handle: Long, muted: Boolean)
    external fun nativeSetFastForwardAudio(handle: Long, volume: Float, muteHighSpeed: Boolean)

    external fun nativeSetVideoFilter(handle: Long, mode: Int)

    external fun nativeReset(handle: Long): Boolean

    external fun nativeSetInput(handle: Long, mask: Int)

    external fun nativePlatform(handle: Long): Int

    external fun nativeSnapshotBattery(handle: Long): ByteArray?

    external fun nativeLoadBattery(handle: Long, bytes: ByteArray): Boolean

    external fun nativeBatteryDirty(handle: Long): Boolean

    external fun nativeCaptureState(handle: Long): ByteArray?

    external fun nativeRestoreState(handle: Long, payload: ByteArray): Boolean

    fun setVideoFilter(handle: Long, mode: Int) = nativeSetVideoFilter(handle, mode)

    fun reset(handle: Long): Boolean = nativeReset(handle)
}
