package com.gbastudio.android.ui.game

import android.annotation.SuppressLint
import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.gbastudio.android.session.InputMask

/**
 * Hosts the EGL surface and turns physical gamepad input into the same button
 * bitmap the touch controls produce.
 *
 * The SurfaceHolder callbacks are the only place a [Surface] is valid, so the
 * controller is told to attach and detach from here and nowhere else.
 */
class EmulatorSurfaceView(context: Context) : SurfaceView(context), SurfaceHolder.Callback {

    private var onSurfaceReady: ((Surface) -> Unit)? = null
    private var onSurfaceLost: ((Surface) -> Unit)? = null
    private var onMask: ((Int) -> Unit)? = null

    /** Buttons currently held on the pad, merged across keys, sticks, and hat D-pad. */
    private var keyMask = 0
    private var axisMask = 0

    private val stickX = Axis()
    private val stickY = Axis()
    private val hatX = Axis()
    private val hatY = Axis()
    private val triggerL = Axis()
    private val triggerR = Axis()

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = true
    }

    private var handedSurface: Surface? = null

    fun bind(
        onReady: (Surface) -> Unit,
        onLost: (Surface) -> Unit,
        onMaskChanged: (Int) -> Unit,
    ) {
        onSurfaceReady = onReady
        onSurfaceLost = onLost
        onMask = onMaskChanged
        val surface = holder.surface
        if (surface.isValid && surface !== handedSurface) handOff(surface)
    }

    fun unbind() {
        val surface = handedSurface
        if (surface != null) {
            handedSurface = null
            onSurfaceLost?.invoke(surface)
        }
        onSurfaceReady = null
        onSurfaceLost = null
        onMask = null
    }

    private fun handOff(surface: Surface) {
        val ready = onSurfaceReady ?: return
        if (handedSurface === surface) return
        handedSurface = surface
        ready(surface)
    }

    override fun surfaceCreated(h: SurfaceHolder) {
        handOff(h.surface)
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (h.surface.isValid) handOff(h.surface)
    }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        if (handedSurface === h.surface) handedSurface = null
        onSurfaceLost?.invoke(h.surface)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            requestFocus()
        } else {
            resetPad()
        }
    }

    private fun resetPad() {
        keyMask = 0
        axisMask = 0
        stickX.reset()
        stickY.reset()
        hatX.reset()
        hatY.reset()
        triggerL.reset()
        triggerR.reset()
        onMask?.invoke(0)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val bit = keyBit(keyCode)
        if (bit == 0) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) {
            keyMask = keyMask or bit
            emitMask()
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val bit = keyBit(keyCode)
        if (bit == 0) return super.onKeyUp(keyCode, event)
        keyMask = keyMask and bit.inv()
        emitMask()
        return true
    }

    @SuppressLint("InlinedApi")
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK &&
            event.source and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD
        ) {
            return super.onGenericMotionEvent(event)
        }
        var changed = false
        changed = stickX.update(event.getAxisValue(MotionEvent.AXIS_X)) or changed
        changed = stickY.update(event.getAxisValue(MotionEvent.AXIS_Y)) or changed
        // Most Bluetooth/USB controllers report the D-pad via HAT_X / HAT_Y.
        changed = hatX.update(event.getAxisValue(MotionEvent.AXIS_HAT_X)) or changed
        changed = hatY.update(event.getAxisValue(MotionEvent.AXIS_HAT_Y)) or changed
        // L2/R2 analog triggers report through BRAKE/GAS or LTRIGGER/RTRIGGER.
        val leftTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_BRAKE),
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
        )
        val rightTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_GAS),
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
        )
        changed = triggerL.update(leftTrig) or changed
        changed = triggerR.update(rightTrig) or changed
        if (!changed) return super.onGenericMotionEvent(event)

        var nextAxis = 0
        if (stickX.negative || hatX.negative) nextAxis = nextAxis or InputMask.LEFT
        if (stickX.positive || hatX.positive) nextAxis = nextAxis or InputMask.RIGHT
        if (stickY.negative || hatY.negative) nextAxis = nextAxis or InputMask.UP
        if (stickY.positive || hatY.positive) nextAxis = nextAxis or InputMask.DOWN
        if (triggerL.positive) nextAxis = nextAxis or InputMask.L
        if (triggerR.positive) nextAxis = nextAxis or InputMask.R
        axisMask = nextAxis
        emitMask()
        return true
    }

    private fun emitMask() {
        val normalized = InputMask.normalize(keyMask or axisMask)
        onMask?.invoke(normalized)
    }

    private fun keyBit(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> InputMask.A
        KeyEvent.KEYCODE_BUTTON_B -> InputMask.B
        KeyEvent.KEYCODE_BUTTON_X -> InputMask.B
        KeyEvent.KEYCODE_BUTTON_Y -> InputMask.A
        KeyEvent.KEYCODE_BUTTON_L1 -> InputMask.L
        KeyEvent.KEYCODE_BUTTON_R1 -> InputMask.R
        KeyEvent.KEYCODE_BUTTON_L2 -> InputMask.L
        KeyEvent.KEYCODE_BUTTON_R2 -> InputMask.R
        KeyEvent.KEYCODE_BUTTON_SELECT -> InputMask.SELECT
        KeyEvent.KEYCODE_BUTTON_START -> InputMask.START
        KeyEvent.KEYCODE_DPAD_LEFT -> InputMask.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> InputMask.RIGHT
        KeyEvent.KEYCODE_DPAD_UP -> InputMask.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> InputMask.DOWN
        else -> 0
    }

    /**
     * One analog axis with hysteresis: engages past 0.60 and only releases
     * below 0.40, so a stick resting near the edge cannot chatter.
     */
    private class Axis {
        var positive = false
            private set
        var negative = false
            private set

        fun update(value: Float): Boolean {
            val before = positive to negative
            positive = hysteresis(value, positive)
            negative = hysteresis(-value, negative)
            return before != (positive to negative)
        }

        fun reset() {
            positive = false
            negative = false
        }

        private fun hysteresis(value: Float, held: Boolean): Boolean = when {
            value >= ENGAGE -> true
            value <= RELEASE -> false
            else -> held
        }

        companion object {
            private const val ENGAGE = 0.60f
            private const val RELEASE = 0.40f
        }
    }
}
