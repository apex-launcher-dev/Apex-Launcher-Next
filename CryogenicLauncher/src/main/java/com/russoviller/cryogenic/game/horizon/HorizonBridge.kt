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

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.Keep
import com.russoviller.cryogenic.bridge.CURSOR_DISABLED
import com.russoviller.cryogenic.bridge.CURSOR_ENABLED
import com.russoviller.cryogenic.bridge.ZLBridgeStates
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lwjgl.glfw.CallbackBridge
import java.io.File

private const val TAG = "HorizonBridge"
const val HORIZON_LIB_NAME = "horizon_android"
const val HORIZON_LIB_FILE = "libhorizon_android.so"

/**
 * JNI bridge + [CallbackBridge.InputRedirect] connecting Apex Launcher Control Map (`LayerController`),
 * virtual mouse, hotbar, gyroscope, gamepad, and soft keyboard directly to Horizon Rust's game loop.
 */
@Keep
object HorizonBridge {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    private val _runtimeError = MutableStateFlow<String?>(null)
    val runtimeError = _runtimeError.asStateFlow()

    private val _runtimeReady = MutableStateFlow(false)
    val runtimeReady = _runtimeReady.asStateFlow()

    fun findNativeLibrary(context: Context): File? {
        val bundled = context.applicationInfo.nativeLibraryDir
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it, HORIZON_LIB_FILE) }
            ?.takeIf { it.isFile && it.length() > 0L }
        if (bundled != null) return bundled

        val external = runCatching {
            File(PathManager.DIR_COMPONENTS, "horizon/$HORIZON_LIB_FILE")
        }.getOrNull()?.takeIf { it.isFile && it.length() > 0L }
        return external
    }

    fun findResourcesRoot(context: Context, fallbackGameHome: File): File? {
        val candidates = listOfNotNull(
            runCatching { File(PathManager.DIR_COMPONENTS, "horizon/engine-data.zip") }.getOrNull(),
            runCatching { File(PathManager.DIR_COMPONENTS, "horizon/resources") }.getOrNull(),
            File(fallbackGameHome, "horizon-resources"),
        )
        return candidates.firstOrNull { it.exists() }
    }

    fun hasBundledEngineData(context: Context): Boolean = runCatching {
        context.assets.open("components/horizon/engine-data.zip").close()
        true
    }.getOrDefault(false)

    fun ensureResourcesPrepared(context: Context, fallbackGameHome: File): File? {
        val targetZip = runCatching {
            File(PathManager.DIR_COMPONENTS, "horizon/engine-data.zip")
        }.getOrNull()
        val filesEngineZip = File(context.filesDir, "engine-data.zip")

        if ((!filesEngineZip.isFile || filesEngineZip.length() == 0L) && hasBundledEngineData(context)) {
            runCatching {
                context.assets.open("components/horizon/engine-data.zip").use { input ->
                    filesEngineZip.parentFile?.mkdirs()
                    val tmp = File(context.filesDir, "engine-data.zip.tmp")
                    tmp.outputStream().use { out -> input.copyTo(out) }
                    tmp.renameTo(filesEngineZip)
                }
            }.onFailure {
                Logger.warning(TAG, "Failed extracting bundled engine-data.zip", it)
            }
        }
        if (filesEngineZip.isFile && filesEngineZip.length() > 0L) {
            return filesEngineZip
        }
        return findResourcesRoot(context, fallbackGameHome) ?: targetZip?.takeIf { it.isFile }
    }

    fun isNativeRuntimeAvailable(context: Context): Boolean = findNativeLibrary(context) != null

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    @Synchronized
    fun ensureNativeLoaded(context: Context): Boolean {
        if (isNativeLoaded) return true
        val libFile = findNativeLibrary(context) ?: run {
            Logger.warning(TAG, "libhorizon_android.so not found in nativeLibraryDir or components/horizon")
            return false
        }
        return runCatching {
            val bundledPath = context.applicationInfo.nativeLibraryDir
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it, HORIZON_LIB_FILE) }
            if (bundledPath != null && libFile.absolutePath == bundledPath.absolutePath) {
                System.loadLibrary(HORIZON_LIB_NAME)
            } else {
                System.load(libFile.absolutePath)
            }
            isNativeLoaded = true
            Logger.info(TAG, "Loaded Horizon Rust native library: ${libFile.absolutePath}")
            true
        }.onFailure { e ->
            Logger.error(TAG, "Failed to load $HORIZON_LIB_FILE", e)
            _runtimeError.value = e.message ?: "Failed to load $HORIZON_LIB_FILE"
        }.getOrDefault(false)
    }

    fun installInputRedirect() {
        _runtimeError.value = null
        _runtimeReady.value = false
        ZLBridgeStates.changeCursorMode(CURSOR_ENABLED)
        CallbackBridge.setInputRedirect(HorizonInputRedirect)
    }

    fun uninstallInputRedirect() {
        CallbackBridge.setInputRedirect(null)
        CallbackBridge.resetInputState()
        ZLBridgeStates.changeCursorMode(CURSOR_ENABLED)
    }

    @Keep
    @JvmStatic
    fun onGrabStateChanged(grabbed: Boolean) {
        val mode = if (grabbed) CURSOR_DISABLED else CURSOR_ENABLED
        if (ZLBridgeStates.cursorMode.value != mode) {
            ZLBridgeStates.changeCursorMode(mode)
            CallbackBridge.resetInputState()
        }
    }

    @Keep
    @JvmStatic
    fun onRuntimeReady() {
        _runtimeReady.value = true
    }

    @Keep
    @JvmStatic
    fun onRuntimeError(message: String) {
        Logger.error(TAG, "Horizon runtime error: $message")
        _runtimeError.value = message
    }

    @JvmStatic
    external fun nativePrepareLaunch(
        resourcesDir: String,
        gameHomeDir: String,
        playerName: String,
        serverIp: String,
        vulkanDriverPath: String,
        openGl: Boolean,
        gpuBatching: Boolean,
    )

    @JvmStatic
    external fun nativeSendKey(wireKeyId: Int, codepoint: Int, modifiers: Int, isDown: Boolean)

    @JvmStatic
    external fun nativeSendChar(codepoint: Int, modifiers: Int)

    @JvmStatic
    external fun nativeSendCursorPos(x: Float, y: Float)

    @JvmStatic
    external fun nativeSendCursorDelta(dx: Float, dy: Float)

    @JvmStatic
    external fun nativeSendMouseButton(button: Int, modifiers: Int, isDown: Boolean)

    @JvmStatic
    external fun nativeSendScroll(xOffset: Double, yOffset: Double)

    @JvmStatic
    external fun nativeResetInput()

    @JvmStatic
    external fun nativeShutdownRequested()

    @JvmStatic
    external fun nativeGetFps(): Int
}

/**
 * Redirects [CallbackBridge] control-map, mouse, hotbar, gyroscope, gamepad, and IME events
 * straight into Horizon Rust instead of Java LWJGL natives.
 */
object HorizonInputRedirect : CallbackBridge.InputRedirect {

    override fun cursorPos(mainX: Float, mainY: Float) {
        if (!HorizonBridge.isNativeLoaded) return
        HorizonBridge.nativeSendCursorPos(
            HorizonInputMapper.sanitizeAxis(mainX),
            HorizonInputMapper.sanitizeAxis(mainY),
        )
    }

    override fun cursorDelta(dx: Float, dy: Float) {
        if (!HorizonBridge.isNativeLoaded) return
        val sx = HorizonInputMapper.sanitizeAxis(dx)
        val sy = HorizonInputMapper.sanitizeAxis(dy)
        if (sx == 0f && sy == 0f) return
        HorizonBridge.nativeSendCursorDelta(sx, sy)
    }

    override fun key(keycode: Int, keychar: Char, scancode: Int, modifiers: Int, isDown: Boolean) {
        if (!HorizonBridge.isNativeLoaded) return
        val wireKeyId = HorizonInputMapper.glfwKeyToWireId(keycode)
        val codepoint = if (keychar.code >= 32) keychar.code else 0
        if (wireKeyId == 0 && codepoint == 0) return
        HorizonBridge.nativeSendKey(
            wireKeyId = wireKeyId,
            codepoint = codepoint,
            modifiers = HorizonInputMapper.normalizeModifiers(modifiers),
            isDown = isDown,
        )
    }

    override fun character(keychar: Char, modifiers: Int) {
        if (!HorizonBridge.isNativeLoaded) return
        if (keychar.code == 0) return
        HorizonBridge.nativeSendChar(
            codepoint = keychar.code,
            modifiers = HorizonInputMapper.normalizeModifiers(modifiers),
        )
    }

    override fun mouseButton(button: Int, modifiers: Int, isDown: Boolean) {
        if (!HorizonBridge.isNativeLoaded) return
        HorizonBridge.nativeSendMouseButton(
            button = HorizonInputMapper.glfwMouseToWireButton(button),
            modifiers = HorizonInputMapper.normalizeModifiers(modifiers),
            isDown = isDown,
        )
    }

    override fun scroll(xoffset: Double, yoffset: Double) {
        if (!HorizonBridge.isNativeLoaded) return
        val sx = HorizonInputMapper.sanitizeScroll(xoffset)
        val sy = HorizonInputMapper.sanitizeScroll(yoffset)
        if (sx == 0.0 && sy == 0.0) return
        HorizonBridge.nativeSendScroll(sx, sy)
    }

    override fun resetInput() {
        if (!HorizonBridge.isNativeLoaded) return
        HorizonBridge.nativeResetInput()
    }

    override fun isGrabbing(): Boolean =
        ZLBridgeStates.cursorMode.value == CURSOR_DISABLED
}
