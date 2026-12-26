package com.gbastudio.android.ui.game

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Detects connected Bluetooth/USB physical game controllers, ignoring virtual devices
 * and built-in accelerometers/sensors that occasionally report [InputDevice.SOURCE_JOYSTICK].
 */
fun findConnectedGamepadName(context: Context): String? {
    val manager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager ?: return null
    for (id in manager.inputDeviceIds) {
        val device = manager.getInputDevice(id) ?: continue
        if (isPhysicalGamepad(device)) {
            return device.name?.takeIf { it.isNotBlank() } ?: "Controller"
        }
    }
    return null
}

private fun isPhysicalGamepad(device: InputDevice): Boolean {
    if (device.isVirtual) return false
    val sources = device.sources
    val hasGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
    val hasJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    if (!hasGamepad && !hasJoystick) return false
    if (hasGamepad) return true
    // Require at least one physical controller button so raw motion sensors don't false-positive.
    val probeKeys = intArrayOf(
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
    )
    return device.hasKeys(*probeKeys).any { it }
}

/**
 * Observes live physical gamepad connect/disconnect events via [InputManager.InputDeviceListener]
 * and returns the active controller name, or `null` when no physical controller is connected.
 */
@Composable
fun rememberConnectedGamepadName(): String? {
    val context = LocalContext.current
    var connectedName by remember(context) { mutableStateOf(findConnectedGamepadName(context)) }

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        if (manager == null) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            val listener = object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    connectedName = findConnectedGamepadName(context)
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    connectedName = findConnectedGamepadName(context)
                }

                override fun onInputDeviceChanged(deviceId: Int) {
                    connectedName = findConnectedGamepadName(context)
                }
            }
            connectedName = findConnectedGamepadName(context)
            manager.registerInputDeviceListener(listener, handler)
            onDispose {
                manager.unregisterInputDeviceListener(listener)
            }
        }
    }

    return connectedName
}
