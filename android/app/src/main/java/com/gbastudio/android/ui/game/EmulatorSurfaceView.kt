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

    /** Buttons currently held on the pad, merged across sticks and keys. */
    private var padMask = 0

    private val stickX = Axis()
    private val stickY = Axis()
    private val triggerL = Axis()
    private val triggerR = Axis()

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
        keepScreenOn = true
    }

    /**
     * The Surface the native side currently owns, or null when nothing is
     * handed off. Comparing the instance (rather than a boolean) keeps the
     * handoff exactly once per Surface even though [surfaceCreated] can fire
     * before Compose calls [bind] with the callbacks.
     */
    private var handedSurface: Surface? = null

    fun bind(
        onReady: (Surface) -> Unit,
        onLost: (Surface) -> Unit,
        onMaskChanged: (Int) -> Unit,
    ) {
        onSurfaceReady = onReady
        onSurfaceLost = onLost
        onMask = onMaskChanged
        // Compose re-runs this on every recomposition; the handoff itself must
        // happen once per Surface, not once per frame of the caller's state.
        // surfaceCreated may already have run while these callbacks were still
        // null, so a pending Surface is attached here rather than dropped.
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
        // surfaceCreated can run before Compose binds its callbacks. Leaving
        // handedSurface untouched lets bind()/surfaceChanged() retry later
        // instead of silently dropping the only handoff this Surface gets.
        val ready = onSurfaceReady
        if (ready == null) {
            return
        }
        if (handedSurface === surface) return
        handedSurface = surface
        ready(surface)
    }

    override fun surfaceCreated(h: SurfaceHolder) {
        handOff(h.surface)
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
        // Covers the case where surfaceCreated ran while unbound.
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
            // A pad disconnected while we were unfocused would otherwise stay
            // stuck down forever.
            resetPad()
        }
    }

    private fun resetPad() {
        padMask = 0
        stickX.reset()
        stickY.reset()
        triggerL.reset()
        triggerR.reset()
        onMask?.invoke(0)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val bit = keyBit(keyCode)
        if (bit == 0) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) updateMask(padMask or bit)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val bit = keyBit(keyCode)
        if (bit == 0) return super.onKeyUp(keyCode, event)
        updateMask(padMask and bit.inv())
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
        // L2/R2 are analog on most pads and report through BRAKE/GAS; the
        // digital L1/R1 path arrives as key events instead.
        changed = triggerL.update(event.getAxisValue(MotionEvent.AXIS_BRAKE)) or changed
        changed = triggerR.update(event.getAxisValue(MotionEvent.AXIS_GAS)) or changed
        if (!changed) return super.onGenericMotionEvent(event)

        var mask = padMask
        mask = applyAxis(mask, InputMask.LEFT, InputMask.RIGHT, stickX)
        mask = applyAxis(mask, InputMask.UP, InputMask.DOWN, stickY)
        mask = applyAxis(mask, 0, InputMask.L, triggerL)
        mask = applyAxis(mask, 0, InputMask.R, triggerR)
        updateMask(mask)
        return true
    }

    private fun applyAxis(mask: Int, negative: Int, positive: Int, axis: Axis): Int {
        var result = mask
        if (negative != 0) result = if (axis.negative) result or negative else result and negative.inv()
        if (positive != 0) result = if (axis.positive) result or positive else result and positive.inv()
        return result
    }

    private fun updateMask(next: Int) {
        val normalized = InputMask.normalize(next)
        padMask = normalized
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
        KeyEvent.KEYCODE_BACK -> InputMask.SELECT
        KeyEvent.KEYCODE_DPAD_LEFT -> InputMask.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> InputMask.RIGHT
        KeyEvent.KEYCODE_DPAD_UP -> InputMask.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> InputMask.DOWN
        else -> 0
    }

    /**
     * One analog axis with the hysteresis the design asks for: it engages past
     * 0.60 and only releases below 0.40, so a stick resting near the edge cannot
     * chatter.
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
