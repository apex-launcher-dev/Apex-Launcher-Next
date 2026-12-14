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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.lwjgl.glfw.CallbackBridge
import java.io.File

private const val TAG = "HorizonBridge"
const val HORIZON_LIB_NAME = "horizon_android"
const val HORIZON_LIB_FILE = "libhorizon_android.so"
const val HORIZON_VANILLA_VERSION = "26.3"

data class HorizonPrepareProgress(
    val stageIndex: Int = 0,
    val stageLabel: String = "",
    val doneBytes: Long = 0L,
    val totalBytes: Long = 0L,
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (doneBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            stageIndex >= 5 -> 1f
            else -> -1f
        }
}

/**
 * JNI bridge + [CallbackBridge.InputRedirect] connecting Apex Launcher Control Map (`LayerController`),
 * Horizon 26.3 native preparation (`official_install`), virtual mouse, hotbar, gyroscope, gamepad,
 * and soft keyboard directly to Horizon Rust's engine.
 */
@Keep
object HorizonBridge {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    private var activePrepareListener: ((HorizonPrepareProgress) -> Unit)? = null

    private val _runtimeError = MutableStateFlow<String?>(null)
    val runtimeError = _runtimeError.asStateFlow()

    private val _runtimeReady = MutableStateFlow(false)
    val runtimeReady = _runtimeReady.asStateFlow()

    private val _prepareProgress = MutableStateFlow<HorizonPrepareProgress?>(null)
    val prepareProgress = _prepareProgress.asStateFlow()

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

    fun hasBundledEngineData(context: Context): Boolean = runCatching {
        context.assets.open("components/horizon/engine-data.zip").close()
        true
    }.getOrDefault(false)

    fun findEngineDataZip(context: Context): File? {
        val internal = File(context.filesDir, "engine-data.zip")
        if (internal.isFile && internal.length() > 0L) return internal
        val external = runCatching { File(PathManager.DIR_COMPONENTS, "horizon/engine-data.zip") }.getOrNull()
        if (external != null && external.isFile && external.length() > 0L) return external
        return null
    }

    fun hasEngineDataAvailable(context: Context): Boolean =
        findEngineDataZip(context) != null || hasBundledEngineData(context)

    fun extractEngineDataZip(context: Context): File? {
        val filesEngineZip = File(context.filesDir, "engine-data.zip")
        if (hasBundledEngineData(context)) {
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
        return findEngineDataZip(context)
    }

    fun getPreparedResourcesDir(context: Context): File =
        File(context.filesDir, ".local/horizon-client/$HORIZON_VANILLA_VERSION")

    fun getHorizonLogFile(context: Context): File = runCatching {
        File(PathManager.DIR_FILES_EXTERNAL, "logs/latest_horizon.log").apply {
            parentFile?.mkdirs()
        }
    }.getOrElse {
        File(context.filesDir, "latest_horizon.log")
    }

    /**
     * Checks whether Horizon's complete 26.3 resource directory (`horizon-resources.json`,
     * `android-downloads-v2.json`, `audio-complete.json`) has been downloaded and verified.
     */
    fun isResourcesPrepared(context: Context): Boolean {
        val appHome = context.filesDir
        if (ensureNativeLoaded(context)) {
            return runCatching {
                nativeIsResourcesReady(appHome.absolutePath)
            }.getOrDefault(false)
        }
        val prepared = getPreparedResourcesDir(context)
        return File(prepared, "horizon-resources.json").isFile &&
            File(prepared, "android-downloads-v2.json").isFile &&
            File(prepared, "audio-complete.json").isFile
    }

    fun findResourcesRoot(context: Context, fallbackGameHome: File): File? {
        val prepared = getPreparedResourcesDir(context)
        if (File(prepared, "horizon-resources.json").isFile &&
            File(prepared, "android-downloads-v2.json").isFile &&
            File(prepared, "assets").isDirectory
        ) {
            return prepared
        }
        val manual = File(fallbackGameHome, "horizon-resources")
        if (File(manual, "horizon-resources.json").isFile && File(manual, "assets").isDirectory) {
            return manual
        }
        return null
    }

    /**
     * Downloads Mojang 26.3 assets + sounds (~500 MiB) and rebuilds worldgen + touch control
     * tables directly into `<filesDir>/.local/horizon-client/26.3` via Horizon's Rust installer.
     */
    suspend fun prepareHorizonData(
        context: Context,
        onProgress: (HorizonPrepareProgress) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!ensureNativeLoaded(context)) {
            return@withContext Result.failure(
                IllegalStateException(_runtimeError.value ?: "Native library $HORIZON_LIB_FILE is unavailable on this device.")
            )
        }
        val engineZip = extractEngineDataZip(context)
            ?: return@withContext Result.failure(
                IllegalStateException("engine-data.zip not found in bundled APK assets or components/horizon/")
            )

        val logFile = getHorizonLogFile(context)
        val startProgress = HorizonPrepareProgress(0, "Checking Minecraft 26.3 metadata", 0L, 0L)
        _prepareProgress.value = startProgress
        activePrepareListener = onProgress
        onProgress(startProgress)

        try {
            val err = nativePrepareResources(
                appHomeDir = context.filesDir.absolutePath,
                cacheDir = context.cacheDir.absolutePath,
                engineDataZip = engineZip.absolutePath,
                logFile = logFile.absolutePath,
            )
            if (err.isNotBlank()) {
                Result.failure(IllegalStateException(err))
            } else {
                Result.success(getPreparedResourcesDir(context))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            activePrepareListener = null
            _prepareProgress.value = null
        }
    }

    fun clearPreparedData(context: Context): Boolean {
        val appHome = context.filesDir
        if (isNativeLoaded) {
            return runCatching { nativeClearResources(appHome.absolutePath) }.getOrDefault(false)
        }
        val dir = getPreparedResourcesDir(context)
        return !dir.exists() || dir.deleteRecursively()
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

    @Keep
    @JvmStatic
    fun onPrepareProgress(stageIdx: Int, stageLabel: String, done: Long, total: Long) {
        val update = HorizonPrepareProgress(
            stageIndex = stageIdx,
            stageLabel = stageLabel,
            doneBytes = done,
            totalBytes = total,
        )
        _prepareProgress.value = update
        activePrepareListener?.invoke(update)
    }

    @JvmStatic
    external fun nativeGetVanillaVersion(): String

    @JvmStatic
    external fun nativeIsResourcesReady(appHomeDir: String): Boolean

    @JvmStatic
    external fun nativePrepareResources(
        appHomeDir: String,
        cacheDir: String,
        engineDataZip: String,
        logFile: String,
    ): String

    @JvmStatic
    external fun nativeClearResources(appHomeDir: String): Boolean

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
