/*
 * Apex Launcher Next
 * Copyright (C) 2025-2026 Apex Team Launcher & contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.russoviller.cryogenic.game.horizon

import com.russoviller.inputmap.keycodes.LwjglGlfwKeycode

/**
 * Pure JVM-testable translator between Apex Launcher Control Map (`LwjglGlfwKeycode` / mouse / wheel)
 * and Horizon Rust JNI bridge wire IDs (`horizon-runtime/src/apex_bridge.rs`).
 */
object HorizonInputMapper {

    const val WIRE_MOUSE_LEFT = 0
    const val WIRE_MOUSE_RIGHT = 1
    const val WIRE_MOUSE_MIDDLE = 2
    const val WIRE_MOUSE_BACK = 3
    const val WIRE_MOUSE_FORWARD = 4

    /**
     * Normalizes an LWJGL/GLFW keycode (or lowercase ASCII letter) into the canonical GLFW integer keycode
     * expected by `apex_bridge::glfw_key_to_winit`. Returns `0` (`GLFW_KEY_UNKNOWN`) when unmapped.
     */
    fun glfwKeyToWireId(keycode: Int): Int {
        if (keycode <= 0) return LwjglGlfwKeycode.GLFW_KEY_UNKNOWN.toInt()
        if (keycode in 'a'.code..'z'.code) {
            return keycode - ('a'.code - 'A'.code)
        }
        return when (keycode) {
            LwjglGlfwKeycode.GLFW_KEY_SPACE.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_APOSTROPHE.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_COMMA.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_MINUS.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_PERIOD.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_SLASH.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_0.toInt()..LwjglGlfwKeycode.GLFW_KEY_9.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_SEMICOLON.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_EQUAL.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_A.toInt()..LwjglGlfwKeycode.GLFW_KEY_Z.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_LEFT_BRACKET.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_BACKSLASH.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_RIGHT_BRACKET.toInt(),
            LwjglGlfwKeycode.GLFW_KEY_GRAVE_ACCENT.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_ESCAPE.toInt()..LwjglGlfwKeycode.GLFW_KEY_END.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_CAPS_LOCK.toInt()..LwjglGlfwKeycode.GLFW_KEY_PAUSE.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_F1.toInt()..LwjglGlfwKeycode.GLFW_KEY_F12.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_KP_0.toInt()..LwjglGlfwKeycode.GLFW_KEY_KP_EQUAL.toInt(),
            in LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT.toInt()..LwjglGlfwKeycode.GLFW_KEY_MENU.toInt() -> keycode
            else -> LwjglGlfwKeycode.GLFW_KEY_UNKNOWN.toInt()
        }
    }

    /**
     * Maps LWJGL/GLFW mouse buttons (`0..7`) to Horizon mouse button wire IDs.
     */
    fun glfwMouseToWireButton(button: Int): Int = when (button) {
        LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt() -> WIRE_MOUSE_LEFT
        LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT.toInt() -> WIRE_MOUSE_RIGHT
        LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_MIDDLE.toInt() -> WIRE_MOUSE_MIDDLE
        LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_4.toInt() -> WIRE_MOUSE_BACK
        LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_5.toInt() -> WIRE_MOUSE_FORWARD
        else -> button.coerceIn(0, 7)
    }

    /**
     * Masks GLFW modifier flags (`SHIFT`, `CTRL`, `ALT`, `SUPER`, `CAPS_LOCK`, `NUM_LOCK`).
     */
    fun normalizeModifiers(modifiers: Int): Int = modifiers and 0x3F

    /**
     * Sanitizes non-finite cursor/delta floats before passing them over JNI.
     */
    fun sanitizeAxis(value: Float): Float = if (value.isFinite()) value else 0f

    fun sanitizeScroll(value: Double): Double = if (value.isFinite()) value else 0.0
}
