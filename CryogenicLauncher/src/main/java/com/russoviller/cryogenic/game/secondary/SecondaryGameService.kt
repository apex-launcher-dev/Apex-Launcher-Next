/*
 * Cryogenic Launcher (unofficial modified version of Zalith Launcher 2)
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 * Copyright (C) 2026 RussoViller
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

package com.russoviller.cryogenic.game.secondary

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import com.russoviller.inputmap.keycodes.LwjglGlfwKeycode
import com.russoviller.cryogenic.bridge.CURSOR_DISABLED
import com.russoviller.cryogenic.bridge.LoggerBridge
import com.russoviller.cryogenic.bridge.ZLBridge
import com.russoviller.cryogenic.bridge.ZLBridgeStates
import com.russoviller.cryogenic.game.launch.GameLauncher
import com.russoviller.cryogenic.game.launch.LaunchConfig
import com.russoviller.cryogenic.game.launch.MCOptions
import com.russoviller.cryogenic.game.launch.loadLanguage
import com.russoviller.cryogenic.game.plugin.PluginLoader
import com.russoviller.cryogenic.game.renderer.Renderers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.lwjgl.glfw.CallbackBridge

/**
 * Processo `:game2`: roda a JVM da Versão Secundária. Desenha na superfície recebida do jogo principal
 * e recebe a entrada pelo binder (ver [SecondaryGame]).
 */
class SecondaryGameService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var callback: IBinder? = null
    @Volatile private var started = false
    @Volatile private var rendering = false

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                SecondaryGame.TX_START -> {
                    val surface = readSurface(data) ?: return true
                    @Suppress("DEPRECATION")
                    val config = data.readParcelable<LaunchConfig>(LaunchConfig::class.java.classLoader) ?: return true
                    val ram = data.readInt()
                    val rendererId = data.readString().orEmpty()
                    val width = data.readInt()
                    val height = data.readInt()
                    callback = data.readStrongBinder()
                    startGame(surface, config, ram, rendererId, IntSize(width, height))
                }
                SecondaryGame.TX_SURFACE -> {
                    val surface = readSurface(data) ?: return true
                    val width = data.readInt()
                    val height = data.readInt()
                    if (started) {
                        ZLBridge.setupBridgeWindow(surface)
                        CallbackBridge.sendUpdateWindowSize(width, height)
                    }
                }
                SecondaryGame.TX_RESIZE -> {
                    val width = data.readInt()
                    val height = data.readInt()
                    if (started && width > 0 && height > 0) CallbackBridge.sendUpdateWindowSize(width, height)
                }
                SecondaryGame.TX_FOCUS -> {
                    val focused = data.readInt()
                    CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, focused)
                    CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_HOVERED, focused)
                }
                SecondaryGame.TX_STOP -> {
                    LoggerBridge.append("ApexLauncher: secondary game closed by the launcher")
                    Process.killProcess(Process.myPid())
                }
                SecondaryGame.TX_CURSOR -> CallbackBridge.sendCursorPos(data.readFloat(), data.readFloat())
                SecondaryGame.TX_KEY -> {
                    val keycode = data.readInt()
                    val keychar = data.readInt().toChar()
                    val scancode = data.readInt()
                    val mods = data.readInt()
                    val down = data.readInt() != 0
                    CallbackBridge.setModifiers(keycode, down)
                    CallbackBridge.sendKeycode(keycode, keychar, scancode, mods, down)
                }
                SecondaryGame.TX_CHAR -> {
                    val keychar = data.readInt().toChar()
                    CallbackBridge.sendChar(keychar, data.readInt())
                }
                SecondaryGame.TX_MOUSE -> {
                    val button = data.readInt()
                    val mods = data.readInt()
                    CallbackBridge.sendMouseKeycode(button, mods, data.readInt() != 0)
                }
                SecondaryGame.TX_SCROLL -> CallbackBridge.sendScroll(data.readDouble(), data.readDouble())
                SecondaryGame.TX_RESET -> CallbackBridge.resetInputState()
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    private fun readSurface(data: Parcel): Surface? {
        if (data.readInt() == 0) return null
        return Surface.CREATOR.createFromParcel(data)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        //o jogo principal soltou o serviço (fechou ou caiu): não há mais onde desenhar
        Process.killProcess(Process.myPid())
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notify(code: Int, value: Int) {
        val target = callback ?: return
        val data = Parcel.obtain()
        try {
            data.writeInt(value)
            target.transact(code, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: Exception) {
        } finally {
            data.recycle()
        }
    }

    private fun startGame(surface: Surface, config: LaunchConfig, ramMb: Int, rendererId: String, size: IntSize) {
        if (started) return
        started = true
        val version = config.version
        scope.launch {
            val code = runCatching {
                Renderers.init()
                PluginLoader.loadAllPlugins(this@SecondaryGameService, false)
                //o renderizador é sempre o mesmo do jogo principal
                if (rendererId.isNotEmpty()) Renderers.setCurrentRenderer(rendererId)

                val logFile = version.getLatestLog()
                logFile.parentFile?.mkdirs()
                if (!logFile.exists()) logFile.createNewFile()
                com.russoviller.cryogenic.game.launch.MioPatcherGuard.inspectPreviousLog(logFile)
                LoggerBridge.start(logFile.absolutePath)
                LoggerBridge.append("ApexLauncher: Secondary Version (floating window), RAM ${ramMb}MB, ${size.width}x${size.height}")

                //modo do cursor (captura) e primeiro quadro: o jogo principal precisa saber para o HUD
                scope.launch {
                    ZLBridgeStates.cursorMode.drop(1).collect { mode -> notify(SecondaryGame.CB_GRAB, if (mode == CURSOR_DISABLED) 1 else 0) }
                }
                CallbackBridge.setGraphicOutputListener {
                    if (!rendering) {
                        rendering = true
                        notify(SecondaryGame.CB_RENDERING, 1)
                    }
                }

                ZLBridge.setupBridgeWindow(surface)
                CallbackBridge.sendUpdateWindowSize(size.width, size.height)
                CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, 1)
                CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_HOVERED, 1)

                MCOptions.setup(this@SecondaryGameService, version)
                MCOptions.apply {
                    set("fullscreen", "false")
                    set("touchscreen", "false")
                    set("overrideWidth", size.width.toString())
                    set("overrideHeight", size.height.toString())
                    val graphicsOption = com.russoviller.cryogenic.game.launch.GraphicsBackendRule.OPTION
                    com.russoviller.cryogenic.game.launch.GraphicsBackendRule.optionValue(
                        version.getGraphicsApi(), version.getVersionInfo()?.minecraftVersion, get(graphicsOption)
                    )?.let { set(graphicsOption, it) }
                    version.getVersionInfo()?.minecraftVersion?.let { loadLanguage(it) }
                    save()
                }

                val launcher = GameLauncher(
                    activity = this@SecondaryGameService,
                    config = config,
                    onExit = { exitCode, _ ->
                        LoggerBridge.append("ApexLauncher: secondary game exited with code $exitCode")
                        notify(SecondaryGame.CB_EXIT, exitCode)
                        //o processo é encerrado logo depois: dá tempo de o log (relatório de erro) chegar ao arquivo
                        runCatching { Thread.sleep(700) }
                    },
                    openPath = { },
                    secondaryRamMb = ramMb
                )
                launcher.launch(size)
            }.getOrElse { e ->
                LoggerBridge.append("ApexLauncher: secondary game failed to start: ${e.stackTraceToString()}")
                -1
            }
            notify(SecondaryGame.CB_EXIT, code)
            Process.killProcess(Process.myPid())
        }
    }
}
