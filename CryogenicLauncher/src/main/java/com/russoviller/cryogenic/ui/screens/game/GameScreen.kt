/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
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

package com.russoviller.cryogenic.ui.screens.game

import com.russoviller.cryogenic.ui.theme.cryoBorder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russoviller.inputmap.keycodes.ControlEventKeycode
import com.russoviller.inputmap.keycodes.LwjglGlfwKeycode
import com.russoviller.inputmap.keycodes.OPEN_CHAT
import com.russoviller.inputmap.keycodes.OPEN_CHAT_VALUE
import com.russoviller.layer_controller.ControlBoxLayout
import com.russoviller.layer_controller.data.HideLayerWhen
import com.russoviller.layer_controller.event.ClickEvent
import com.russoviller.layer_controller.event.EventHandler
import com.russoviller.layer_controller.layout.ControlLayout
import com.russoviller.layer_controller.layout.EmptyControlLayout
import com.russoviller.layer_controller.layout.loadLayoutFromFile
import com.russoviller.layer_controller.observable.ObservableControlLayout
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.bridge.CURSOR_DISABLED
import com.russoviller.cryogenic.bridge.ZLBridgeStates
import com.russoviller.cryogenic.bridge.ZLNativeInvoker
import com.russoviller.cryogenic.game.input.LWJGLCharSender
import com.russoviller.cryogenic.game.keycodes.mapToKeycode
import com.russoviller.cryogenic.game.launch.handler.GameHandler
import com.russoviller.cryogenic.game.sdl.SdlBridge
import com.russoviller.cryogenic.game.sdl.SdlTextSender
import com.russoviller.cryogenic.game.support.touch_controller.touchControllerInputModifier
import com.russoviller.cryogenic.game.support.touch_controller.touchControllerTouchModifier
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.setting.enums.isLauncherInDarkTheme
import com.russoviller.cryogenic.setting.enums.toAction
import com.russoviller.cryogenic.ui.components.BackgroundCard
import com.russoviller.cryogenic.ui.components.MenuState
import com.russoviller.cryogenic.ui.components.rememberBoxSize
import com.russoviller.cryogenic.ui.control.MinecraftHotbar
import com.russoviller.cryogenic.ui.control.event.launcherEvent
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SCROLL_DOWN
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SCROLL_DOWN_SINGLE
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SCROLL_UP
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SCROLL_UP_SINGLE
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SWITCH_IME
import com.russoviller.cryogenic.ui.control.event.LAUNCHER_EVENT_SWITCH_MENU
import com.russoviller.cryogenic.ui.control.event.lwjglEvent
import com.russoviller.cryogenic.ui.control.gamepad.GamepadKeyListener
import com.russoviller.cryogenic.ui.control.gamepad.GamepadOnActionListener
import com.russoviller.cryogenic.ui.control.gamepad.GamepadStickMovementListener
import com.russoviller.cryogenic.ui.control.gamepad.SimpleGamepadCapture
import com.russoviller.cryogenic.ui.control.gyroscope.GyroscopeReader
import com.russoviller.cryogenic.ui.control.gyroscope.isGyroscopeAvailable
import com.russoviller.cryogenic.ui.control.hotbarPercentage
import com.russoviller.cryogenic.ui.control.input.TextInputMode
import com.russoviller.cryogenic.ui.control.mouse.SwitchableMouseLayout
import com.russoviller.cryogenic.ui.screens.game.elements.DraggableGameBall
import com.russoviller.cryogenic.ui.screens.game.elements.ForceCloseOperation
import com.russoviller.cryogenic.ui.screens.game.elements.GameMenuSubscreen
import com.russoviller.cryogenic.ui.screens.game.elements.GamepadModePromptDialog
import com.russoviller.cryogenic.ui.screens.game.elements.LogBox
import com.russoviller.cryogenic.ui.screens.game.elements.LogState
import com.russoviller.cryogenic.ui.screens.game.elements.ReplacementControlOperation
import com.russoviller.cryogenic.ui.screens.game.elements.ReplacementControlState
import com.russoviller.cryogenic.ui.screens.game.elements.SendKeycodeOperation
import com.russoviller.cryogenic.ui.screens.game.elements.SendKeycodeState
import com.russoviller.cryogenic.ui.screens.main.control_editor.ControlEditor
import com.russoviller.cryogenic.utils.currentGameDisplayLayout
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.viewmodel.EditorViewModel
import com.russoviller.cryogenic.viewmodel.EventViewModel
import com.russoviller.cryogenic.viewmodel.GamepadViewModel
import com.russoviller.cryogenic.viewmodel.sendToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.lwjgl.glfw.CallbackBridge
import com.russoviller.cryogenic.hud.HudAction
import com.russoviller.cryogenic.hud.HudEditor
import com.russoviller.cryogenic.hud.HudKeys
import com.russoviller.cryogenic.hud.HudLayout
import com.russoviller.cryogenic.hud.HudPickerDialog
import com.russoviller.cryogenic.hud.HudRuntimeLayout
import com.russoviller.cryogenic.hud.HudScheme
import com.russoviller.cryogenic.hud.HudStore
import com.russoviller.cryogenic.hud.rememberHudRuntime
import com.russoviller.cryogenic.setting.enums.MouseControlMode
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "GameScreen"

/** 帧率历史记录的最大时间节点数 */
private const val FPS_HISTORY_SIZE = 15
/** 最高/最低帧所在节点被清理后，重算前等待的时间节点数 */
private const val FPS_RESYNC_NODES = 10

private class GameViewModel(
    private val version: Version,
    private val onChangeTextInputMode: (TextInputMode?) -> Unit
) : ViewModel() {
    /** 游戏菜单操作状态 */
    var gameMenuState by mutableStateOf(MenuState.NONE)
    /** 游戏菜单-控制设置区域Tab选择的索引 */
    var controlMenuTabIndex by mutableIntStateOf(0)
    /** 强制关闭弹窗操作状态 */
    var forceCloseState by mutableStateOf<ForceCloseOperation>(ForceCloseOperation.None)
    /** 发送键值操作状态 */
    var sendKeycodeState by mutableStateOf<SendKeycodeState>(SendKeycodeState.None)
    /** 更换控制布局操作状态 */
    var replacementControlState by mutableStateOf<ReplacementControlState>(ReplacementControlState.None)
    /** 被控制布局层标记为仅滑动的指针列表 */
    var moveOnlyPointers = mutableSetOf<PointerId>()
    /** 鼠标触摸指针处理层占用指针列表 */
    var occupiedPointers = mutableSetOf<PointerId>()

    /** 游戏内帧率状态 */
    var gameFps by mutableIntStateOf(0)
        private set
    /** 帧率历史记录（最多保留最近15个时间节点） */
    var fpsHistory by mutableStateOf<List<Int>>(emptyList())
        private set
    /** 记录范围内的历史最高帧 */
    var fpsMax by mutableIntStateOf(0)
        private set
    /** 记录范围内的历史最低帧 */
    var fpsMin by mutableIntStateOf(0)
        private set
    /** 最高帧重算倒计时（时间节点数），-1 表示无需重算 */
    private var fpsMaxResyncCountdown = -1
    /** 最低帧重算倒计时（时间节点数），-1 表示无需重算 */
    private var fpsMinResyncCountdown = -1
    private var fpsJob: Job? = null
    /** 开始帧率捕获 */
    fun startFpsCapture(fpsProvider: () -> Int = { CallbackBridge.getCurrentFps() }) {
        if (fpsJob?.isActive == true) return
        //新一轮捕获，重置历史记录
        fpsHistory = emptyList()
        fpsMax = 0
        fpsMin = 0
        fpsMaxResyncCountdown = -1
        fpsMinResyncCountdown = -1
        //开启一个新的协程，每秒更新一次帧率数据
        fpsJob = viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                runCatching {
                    ensureActive()
                }.onFailure {
                    break
                }
                recordFps(runCatching { fpsProvider() }.getOrDefault(0))
                delay(1000L.milliseconds)
            }
        }
    }
    /** 停止帧率捕获 */
    fun stopFpsCapture() {
        fpsJob?.cancel()
        fpsJob = null
    }

    /**
     * 记录一次帧率采样，并维护记录范围内的最高/最低帧。
     * 被清理的最老节点若恰好是最高/最低帧，不立即重算：
     * 若之后10个时间节点内没有出现更高/更低的帧，才用当前记录的所有节点重算一次
     */
    private fun recordFps(fps: Int) {
        gameFps = fps
        //衰减重算倒计时，归零说明等待期内没有出现更高/更低的帧
        if (fpsMaxResyncCountdown > 0) fpsMaxResyncCountdown--
        if (fpsMinResyncCountdown > 0) fpsMinResyncCountdown--
        if (fpsMaxResyncCountdown == 0) {
            fpsMax = fpsHistory.max()
            fpsMaxResyncCountdown = -1
        }
        if (fpsMinResyncCountdown == 0) {
            fpsMin = fpsHistory.min()
            fpsMinResyncCountdown = -1
        }

        if (fpsHistory.isEmpty()) {
            fpsMax = fps
            fpsMin = fps
        } else {
            if (fps > fpsMax) {
                fpsMax = fps
                fpsMaxResyncCountdown = -1
            }
            if (fps < fpsMin) {
                fpsMin = fps
                fpsMinResyncCountdown = -1
            }
        }
        fpsHistory = fpsHistory + fps

        //超出最大节点数时清理最老的节点
        if (fpsHistory.size > FPS_HISTORY_SIZE) {
            val removed = fpsHistory.first()
            fpsHistory = fpsHistory.drop(1)
            if (removed == fpsMax && fpsHistory.none { it == fpsMax }) {
                fpsMaxResyncCountdown = FPS_RESYNC_NODES
            }
            if (removed == fpsMin && fpsHistory.none { it == fpsMin }) {
                fpsMinResyncCountdown = FPS_RESYNC_NODES
            }
        }
    }

    var editorRefresh by mutableIntStateOf(0)
        private set
    /** 可观察的控制布局 */
    var observableLayout by mutableStateOf<ObservableControlLayout?>(null)
        private set
    /** 当前控制布局文件 */
    var currentControlFile by mutableStateOf<File?>(null)
        private set
    /** 控制布局：控件层隐藏状态 */
    var controlLayerHideState by mutableStateOf(HideLayerWhen.None)
        private set

    /** 是否正在编辑布局 */
    var isEditingLayout by mutableStateOf(false)
        private set

    fun switchControlLayer(hideWhen: HideLayerWhen) {
        if (controlLayerHideState != hideWhen) controlLayerHideState = hideWhen
    }

    /** 虚拟鼠标滚动事件处理 */
    val mouseScrollUpEvent = MouseScrollEvent(viewModelScope, 1.0)
    val mouseScrollDownEvent = MouseScrollEvent(viewModelScope, -1.0)

    /** 游戏内消息发送器 */
    val gameTextSender = GameTextSender(viewModelScope)

    /** 控制布局控件点击事件处理器 */
    val eventHandler = EventHandler { event, pressed ->
        onKeyEvent(event, pressed)
    }

    /** 处理控制布局类点击事件 */
    fun onKeyEvent(event: ClickEvent, pressed: Boolean) {
        val key = event.key
        when (event.type) {
            ClickEvent.Type.Key -> {
                lwjglEvent(
                    eventKey = key,
                    isMouse = key.startsWith("GLFW_MOUSE_", false),
                    isPressed = pressed
                )
            }
            ClickEvent.Type.LauncherEvent -> {
                launcherEvent(
                    eventKey = key,
                    isPressed = pressed,
                    onSwitchIME = { onChangeTextInputMode(null) },
                    onSwitchMenu = { switchMenu() },
                    onSingleScrollUp = { mouseScrollUpEvent.scrollSingle() },
                    onSingleScrollDown = { mouseScrollDownEvent.scrollSingle() },
                    onLongScrollUp = { mouseScrollUpEvent.scrollLongPress() },
                    onLongScrollUpCancel = { mouseScrollUpEvent.cancel() },
                    onLongScrollDown = { mouseScrollDownEvent.scrollLongPress() },
                    onLongScrollDownCancel = { mouseScrollDownEvent.cancel() }
                )
            }
            ClickEvent.Type.SendText -> {
                //游戏内文本发送事件
                if (pressed) {
                    val text = event.key
                    val inGame = ZLBridgeStates.cursorMode.value == CURSOR_DISABLED
                    gameTextSender.send(GameTextSender.Data(text, inGame))
                }
                return
            }
            else -> return
        }
    }

    // ------------------------------------------------------------------ HUD FCL / PojaRush

    /** Esquema de HUD desta partida (lido ao abrir o jogo; dá para trocar dentro do jogo). */
    var hudScheme by mutableStateOf(HudScheme.of(AllSettings.hudScheme.getValue()))
        private set
    var hudLayout by mutableStateOf<HudLayout?>(null)
        private set
    var hudFile by mutableStateOf<File?>(null)
        private set
    var isEditingHud by mutableStateOf(false)
        private set
    var hudBackSignal by mutableIntStateOf(0)
    var hudPickerVisible by mutableStateOf(false)

    val isEditingAny: Boolean get() = isEditingLayout || isEditingHud

    fun loadHud(file: File? = null) {
        val scheme = hudScheme
        if (scheme == HudScheme.CRYOGENIC) return
        viewModelScope.launch(Dispatchers.IO) {
            val target = file ?: HudStore.selectedFile(scheme) ?: run {
                HudStore.refreshNow(scheme)
                HudStore.selectedFile(scheme)
            }
            val layout = target?.let {
                runCatching { HudStore.load(scheme, it) }
                    .onFailure { e -> Logger.warning(TAG, "Failed to load HUD: $target", e) }
                    .getOrNull()
            }
            withContext(Dispatchers.Main) {
                //trocou de esquema enquanto carregava: ignora
                if (hudScheme != scheme) return@withContext
                hudFile = target
                hudLayout = layout
            }
        }
    }

    fun replaceHud(file: File) {
        HudStore.select(hudScheme, file)
        loadHud(file)
    }

    /**
     * Troca o sistema de HUD (Cryogenic / FCL / PojaRush) com o jogo aberto e usa o HUD escolhido
     * dele (ou [file], quando escolhido na lista). Vale também para as próximas partidas.
     */
    fun switchHud(scheme: HudScheme, file: File? = null) {
        if (isEditingAny) return
        if (scheme != hudScheme) {
            clearState()
            AllSettings.hudScheme.save(scheme.id)
            hudLayout = null
            hudFile = null
            hudScheme = scheme
        }
        if (scheme == HudScheme.CRYOGENIC) {
            viewModelScope.launch(Dispatchers.Main) {
                loadControlLayout(file ?: currentControlFile ?: version.getControlPath())
            }
        } else {
            file?.let { HudStore.select(scheme, it) }
            loadHud(file)
        }
    }

    /** HUD aberto no editor novo (vale para os três esquemas). */
    var hudEditLayout by mutableStateOf<HudLayout?>(null)
        private set
    private var hudEditFile: File? = null

    fun startHudEditor(onFail: () -> Unit = {}) {
        if (isEditingAny) return
        clearState()
        if (hudScheme == HudScheme.CRYOGENIC) {
            val file = currentControlFile ?: return onFail()
            viewModelScope.launch(Dispatchers.IO) {
                val layout = runCatching { HudStore.load(HudScheme.CRYOGENIC, file) }
                    .onFailure { Logger.warning(TAG, "Failed to open HUD in the editor: $file", it) }
                    .getOrNull()
                withContext(Dispatchers.Main) {
                    if (layout == null) onFail()
                    else {
                        hudEditFile = file
                        hudEditLayout = layout
                        isEditingHud = true
                    }
                }
            }
            return
        }
        hudEditFile = hudFile
        hudEditLayout = hudLayout ?: HudStore.codec(hudScheme).empty("HUD", "")
        isEditingHud = true
    }

    fun exitHudEditor() {
        isEditingHud = false
        hudEditLayout = null
        if (hudScheme == HudScheme.CRYOGENIC) {
            viewModelScope.launch(Dispatchers.Main) {
                loadControlLayout(currentControlFile)
                editorRefresh++
            }
        } else loadHud(hudFile)
    }

    /** Sai do editor novo e abre o editor clássico do HUD Cryogenic. */
    fun openClassicEditor(editorVM: EditorViewModel) {
        isEditingHud = false
        hudEditLayout = null
        viewModelScope.launch(Dispatchers.Main) {
            loadControlLayout(currentControlFile)
            startControlEditor(editorVM)
        }
    }

    fun saveHud(layout: HudLayout): Boolean {
        val file = hudEditFile ?: hudFile ?: File(HudStore.dir(hudScheme), "${java.util.UUID.randomUUID().toString().take(8)}.json").also {
            hudFile = it
            HudStore.select(hudScheme, it)
        }
        hudEditFile = file
        return runCatching { HudStore.save(file, layout) }
            .onFailure { Logger.warning(TAG, "Failed to save HUD: $file", it) }
            .isSuccess
    }

    /** Envia uma ação do HUD FCL / PojaRush para o jogo. */
    fun onHudAction(action: HudAction, pressed: Boolean) {
        when (action) {
            is HudAction.Key -> HudKeys.byGlfw(action.glfw)?.let {
                onKeyEvent(ClickEvent(ClickEvent.Type.Key, it.name), pressed)
            }
            is HudAction.Mouse -> onKeyEvent(ClickEvent(ClickEvent.Type.Key, HudKeys.mouseName(action.button)), pressed)
            is HudAction.Scroll -> onKeyEvent(
                ClickEvent(
                    ClickEvent.Type.LauncherEvent,
                    when {
                        action.repeat && action.up -> LAUNCHER_EVENT_SCROLL_UP
                        action.repeat -> LAUNCHER_EVENT_SCROLL_DOWN
                        action.up -> LAUNCHER_EVENT_SCROLL_UP_SINGLE
                        else -> LAUNCHER_EVENT_SCROLL_DOWN_SINGLE
                    }
                ), pressed
            )
            HudAction.Keyboard -> if (pressed) onKeyEvent(ClickEvent(ClickEvent.Type.LauncherEvent, LAUNCHER_EVENT_SWITCH_IME), true)
            HudAction.Menu -> if (pressed) onKeyEvent(ClickEvent(ClickEvent.Type.LauncherEvent, LAUNCHER_EVENT_SWITCH_MENU), true)
            HudAction.MouseMode -> if (pressed) com.russoviller.cryogenic.ui.control.mouse.SpecialMouse.toggle()
            is HudAction.Text -> if (pressed) onKeyEvent(ClickEvent(ClickEvent.Type.SendText, action.text), true)
            is HudAction.Layer, HudAction.HideHud -> {}
        }
    }

    fun replaceControlLayout(layoutFile: File) {
        viewModelScope.launch(Dispatchers.Main) {
            loadControlLayout(layoutFile)
        }
    }

    private val layoutMutex = Mutex()
    suspend fun loadControlLayout(layoutFile: File? = version.getControlPath()) {
        layoutMutex.withLock {
            withContext(Dispatchers.Main) {
                observableLayout = null
                val layout = withContext(Dispatchers.IO) {
                    delay(10L.milliseconds) //刻意等待一会再加载
                    currentControlFile = layoutFile
                    getLayout(layoutFile)
                }
                //将控制布局加载为可供Compose加载的形式
                observableLayout = ObservableControlLayout(layout)
            }
        }
    }

    private fun getLayout(layoutFile: File? = currentControlFile): ControlLayout {
        return layoutFile?.let {
            try {
                loadLayoutFromFile(it)
            } catch (e: Exception) {
                Logger.warning(TAG, "Failed to load control layout: $it", e)
                null
            }
        } ?: EmptyControlLayout
    }

    /**
     * 开始编辑控制布局模式
     */
    fun startControlEditor(editorVM: EditorViewModel) {
        if (!isEditingLayout) {
            clearState()
            editorVM.initLayout(getLayout())
            isEditingLayout = true
        }
    }

    /**
     * 退出编辑控制布局模式（如果当前确实正在编辑控制布局）
     */
    fun exitControlEditor() {
        viewModelScope.launch(Dispatchers.Main) {
            if (isEditingLayout) {
                isEditingLayout = false
                loadControlLayout(currentControlFile)
                editorRefresh++
            }
        }
    }

    /**
     * 切换游戏菜单
     */
    fun switchMenu() {
        this.gameMenuState = this.gameMenuState.next()
    }

    /**
     * 清除所有游戏状态
     */
    fun clearState() {
        mouseScrollUpEvent.cancel()
        mouseScrollDownEvent.cancel()
        gameTextSender.cancel()
        onChangeTextInputMode(TextInputMode.DISABLE)
        moveOnlyPointers.clear()
        occupiedPointers.clear()
    }

    init {
        viewModelScope.launch(Dispatchers.Main) {
            loadControlLayout()
        }
        loadHud()
        HudStore.installLayerImages()
    }

    override fun onCleared() {
        clearState()
    }
}

/**
 * 鼠标滚轮事件管理
 * @param offset 滚轮滚动距离
 */
private class MouseScrollEvent(
    private val scope: CoroutineScope,
    private val offset: Double
) {
    private var mouseScrollJob: Job? = null

    /**
     * 取消滚动事件，并重置状态
     */
    fun cancel() {
        mouseScrollJob?.cancel()
        mouseScrollJob = null
    }

    /**
     * 单击响应一次滚轮滚动事件
     */
    fun scrollSingle() {
        CallbackBridge.sendScroll(0.0, offset)
    }

    /**
     * 长按不间断触发滚轮滚动事件
     */
    fun scrollLongPress() {
        mouseScrollJob?.cancel()
        mouseScrollJob = scope.launch {
            while (true) {
                try {
                    ensureActive()
                    CallbackBridge.sendScroll(0.0, offset)
                    delay(50L.milliseconds)
                } catch (_: Exception) {
                    break
                }
            }
            mouseScrollJob = null
        }
    }
}

/**
 * 游戏内消息发送器
 */
private class GameTextSender(private val scope: CoroutineScope) {
    /**
     * @param text 要发送的文本
     * @param inGame 当前是否处于游戏内，如果在游戏中，则会尝试打开聊天栏
     */
    data class Data(
        val text: String,
        val inGame: Boolean
    )

    private var messageChannel: Channel<Data>? = null
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
        messageChannel?.close()
        messageChannel = null
        job = null
    }

    /**
     * 尝试向游戏发送文本（排队发送）
     */
    fun send(data: Data) {
        if (job?.isActive != true || messageChannel == null) {
            job?.cancel()
            messageChannel?.close()

            messageChannel = Channel(Channel.UNLIMITED)
            job = scope.launch {
                messageChannel?.let { channel ->
                    for ((text, inGame) in channel) {
                        sendMessage(text, inGame)
                    }
                }
            }
        }

        messageChannel?.trySend(data)
    }

    private suspend fun sendMessage(text: String, inGame: Boolean) {
        withContext(Dispatchers.Main) {
            // 仅 SDL 渲染路径（MC 26.3+）经 SDL 通道提交；仅手柄子系统初始化 SDL 时游戏输入仍走 GLFW 桥
            val useSdl = SdlBridge.sdlEnabled && SdlBridge.isSdlRenderActive()

            fun sendText() {
                for (ch in text) {
                    if (useSdl) {
                        SdlTextSender.sendChar(ch)
                    } else {
                        LWJGLCharSender.sendChar(ch)
                    }
                }
            }

            if (inGame) {
                //根据options.txt中的配置，找到打开聊天栏的键
                //如果找不到，则忽略这次事件
                mapToKeycode(OPEN_CHAT, OPEN_CHAT_VALUE)?.let { openChat ->
                    if (useSdl) {
                        SdlTextSender.sendKey(openChat)
                        // 等待游戏侧激活文本输入通道，未激活就提交的文本会被 SDL 丢弃
                        if (SdlTextSender.awaitTextInputActive()) {
                            sendText()
                            delay(50L.milliseconds)
                            SdlTextSender.sendEnter()
                        }
                    } else {
                        CallbackBridge.sendKeyPress(openChat)
                        delay(50L.milliseconds)
                        sendText()
                        delay(50L.milliseconds)
                        LWJGLCharSender.sendEnter()
                    }
                }
            } else {
                //如果当前不在游戏内，则直接发送文本
                sendText()
            }
        }
    }
}

@Composable
private fun rememberGameViewModel(
    version: Version,
    onChangeTextInputMode: (TextInputMode?) -> Unit
) = viewModel(
    key = version.toString()
) {
    GameViewModel(version, onChangeTextInputMode)
}

@Composable
private fun rememberEditorViewModel(
    key: String
)= viewModel(
    key = key
) {
    EditorViewModel()
}

@Composable
fun GameScreen(
    version: Version,
    gameHandler: GameHandler? = null,
    showGameInfo: Boolean,
    gameRendering: Boolean = false,
    onInfoBoxClose: () -> Unit,
    logState: LogState,
    onLogStateChange: (LogState) -> Unit,
    textInputMode: TextInputMode,
    isTouchProxyEnabled: Boolean,
    onInputAreaRectUpdated: (IntRect?) -> Unit,
    getAccountName: () -> String?,
    eventViewModel: EventViewModel,
    gamepadViewModel: GamepadViewModel,
    onForceCloseGame: () -> Unit = { ZLNativeInvoker.jvmExit(0, false) },
    fpsProvider: () -> Int = { CallbackBridge.getCurrentFps() },
) {
    val context = LocalContext.current
    val viewModel = rememberGameViewModel(version) { mode ->
        eventViewModel.sendEvent(EventViewModel.Event.Game.SwitchIme(mode))
    }
    val editorViewModel = rememberEditorViewModel("ControlEditor_Times=${viewModel.editorRefresh}")
    val cursorMode by ZLBridgeStates.cursorMode.collectAsStateWithLifecycle()
    val isGrabbing = remember(cursorMode) {
        cursorMode == CURSOR_DISABLED
    }

    //CryoMod pediu para abrir o menu Cryo-Mode (API 4: openMenu)
    LaunchedEffect(com.russoviller.cryogenic.cmod.CmodMenuOverride.openRequest) {
        if (com.russoviller.cryogenic.cmod.CmodMenuOverride.openRequest != null && !viewModel.isEditingAny) {
            viewModel.gameMenuState = MenuState.SHOW
        }
    }

    //player de música flutuante pediu para abrir o painel "Música"
    LaunchedEffect(CryoMusicUi.openMenuPending) {
        if (CryoMusicUi.openMenuPending) {
            CryoMusicUi.openMenuPending = false
            if (!viewModel.isEditingAny) viewModel.gameMenuState = MenuState.SHOW
            else com.russoviller.cryogenic.ui.components.XModePanelRequest.id = null
        }
    }

    LaunchedEffect(viewModel.isEditingLayout, viewModel.isEditingHud, viewModel.gameMenuState) {
        //向VMActivity同步状态，编辑控制布局或打开游戏菜单时，不会继续处理按键事件
        val allowKeyHandle = !viewModel.isEditingAny && viewModel.gameMenuState != MenuState.SHOW
        //o player de música flutuante some enquanto o menu ou o editor estão abertos
        CryoMusicUi.suppressed = !allowKeyHandle
        eventViewModel.sendEvent(EventViewModel.Event.Game.KeyHandle(allowKeyHandle))
    }

    //Multiplayer Terracotta: menu da sala (criar/entrar) dentro do jogo
    val terracottaViewModel = com.russoviller.cryogenic.ui.screens.game.multiplayer.rememberTerracottaViewModel(
        keyTag = gameHandler.toString() + "_Terracotta",
        gameHandler = gameHandler,
        eventViewModel = eventViewModel,
        getUserName = getAccountName
    )
    com.russoviller.cryogenic.ui.screens.game.multiplayer.TerracottaOperation(
        viewModel = terracottaViewModel,
        onShowToast = { text, duration ->
            eventViewModel.sendToast(text, duration)
        }
    )

    SendKeycodeOperation(
        operation = viewModel.sendKeycodeState,
        onChange = { viewModel.sendKeycodeState = it },
        lifecycleScope = viewModel.viewModelScope
    )

    ForceCloseOperation(
        operation = viewModel.forceCloseState,
        onChange = { viewModel.forceCloseState = it },
        onForceClose = {
            com.russoviller.cryogenic.terracotta.Terracotta.setWaiting(false)
            onForceCloseGame()
        },
        text = stringResource(R.string.game_menu_option_force_close_text)
    )

    ReplacementControlOperation(
        operation = viewModel.replacementControlState,
        onChange = { viewModel.replacementControlState = it },
        currentLayout = viewModel.currentControlFile,
        replacementControl = { viewModel.replaceControlLayout(it) }
    )

    if (viewModel.hudPickerVisible) {
        HudPickerDialog(
            scheme = viewModel.hudScheme,
            current = { s ->
                when {
                    s == viewModel.hudScheme && s == HudScheme.CRYOGENIC -> viewModel.currentControlFile
                    s == viewModel.hudScheme -> viewModel.hudFile
                    else -> HudStore.selectedName(s).takeIf { it.isNotBlank() }?.let { File(HudStore.dir(s), it) }
                }
            },
            onPick = { s, file -> viewModel.switchHud(s, file) },
            onDismiss = { viewModel.hudPickerVisible = false }
        )
    }

    //HUD dos esquemas FCL / PojaRush
    val hudRuntime = rememberHudRuntime(
        viewModel.hudLayout.takeIf { viewModel.hudScheme != HudScheme.CRYOGENIC && !viewModel.isEditingHud }
    ) { action, pressed -> viewModel.onHudAction(action, pressed) }


    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val screenSize = rememberBoxSize()

        //wallpaper da tela inicial enquanto o jogo ainda não desenhou nada (por baixo dos controles)
        GameLoadingWallpaper(gameRendering = gameRendering, modifier = Modifier.fillMaxSize())

        if (!viewModel.isEditingAny) {
            if (AllSettings.gamepadControl.state) {
                GamepadOnActionListener(
                    gamepadViewModel = gamepadViewModel,
                    onAction = {
                        viewModel.switchControlLayer(HideLayerWhen.WhenGamepad)
                    }
                )
            }

            //sempre ouvindo com o controle ligado: o primeiro toque não se perde e botões
            //segurados não são soltos quando os analógicos ficam parados
            if (AllSettings.gamepadControl.state) {
                //手柄事件监听
                GamepadKeyListener(
                    gamepadViewModel = gamepadViewModel,
                    isGrabbing = isGrabbing,
                    onKeyEvent = { events, pressed ->
                        events.forEach { event ->
                            viewModel.onKeyEvent(event, pressed)
                        }
                    }
                )

                //手柄摇杆控制移动事件监听
                GamepadStickMovementListener(
                    gamepadViewModel = gamepadViewModel,
                    isGrabbing = isGrabbing,
                    onKeyEvent = { event, pressed ->
                        viewModel.onKeyEvent(event, pressed)
                    }
                )
            }

            //虚拟鼠标控制层
            val mouseLayer: @Composable () -> Unit = {
                //虚拟鼠标控制层
                MouseControlLayout(
                    isTouchProxyEnabled = isTouchProxyEnabled,
                    modifier = Modifier.fillMaxSize(),
                    cursorMode = cursorMode,
                    screenSize = screenSize,
                    onInputAreaRectUpdated = onInputAreaRectUpdated,
                    textInputMode = textInputMode,
                    isMoveOnlyPointer = { viewModel.moveOnlyPointers.contains(it) },
                    onOccupiedPointer = { viewModel.occupiedPointers.add(it) },
                    onReleasePointer = {
                        viewModel.occupiedPointers.remove(it)
                        viewModel.moveOnlyPointers.remove(it)
                    },
                    onMouseMoved = { viewModel.switchControlLayer(HideLayerWhen.WhenMouse) },
                    onTouch = { viewModel.switchControlLayer(HideLayerWhen.None) },
                    gamepadViewModel = gamepadViewModel.takeIf { AllSettings.gamepadControl.state }
                )
            }

            if (viewModel.hudScheme == HudScheme.CRYOGENIC) {
                //控制布局层
                ControlBoxLayout(
                    modifier = Modifier.fillMaxSize(),
                    observedLayout = viewModel.observableLayout,
                    eventHandler = viewModel.eventHandler,
                    checkOccupiedPointers = { viewModel.occupiedPointers.contains(it) },
                    opacity = { (AllSettings.controlsOpacity.state.toFloat() / 100f).coerceIn(0f, 1f) },
                    markPointerAsMoveOnly = { viewModel.moveOnlyPointers.add(it) },
                    onOccupiedPointer = { viewModel.occupiedPointers.add(it) },
                    onReleasePointer = { viewModel.occupiedPointers.remove(it) },
                    isCursorGrabbing = isGrabbing,
                    hideLayerWhen = viewModel.controlLayerHideState,
                    isDark = isLauncherInDarkTheme()
                ) {
                    mouseLayer()
                }
            } else {
                //HUD FCL / PojaRush
                val hudHidden = viewModel.controlLayerHideState != HideLayerWhen.None
                HudRuntimeLayout(
                    modifier = Modifier.fillMaxSize(),
                    runtime = hudRuntime,
                    opacity = { if (hudHidden) 0f else (AllSettings.controlsOpacity.state.toFloat() / 100f).coerceIn(0f, 1f) },
                    isCursorGrabbing = isGrabbing,
                    enabled = !hudHidden && viewModel.gameMenuState != MenuState.SHOW,
                    checkOccupiedPointers = { viewModel.occupiedPointers.contains(it) },
                    markPointerAsMoveOnly = { viewModel.moveOnlyPointers.add(it) }
                ) {
                    mouseLayer()
                }
            }

            //物品栏触发层
            val gameDisplayLayout = currentGameDisplayLayout(screenSize)
            MinecraftHotbar(
                screenSize = screenSize,
                rule = AllSettings.hotbarRule.state,
                widthPercentage = AllSettings.hotbarWidth.state.hotbarPercentage(),
                heightPercentage = AllSettings.hotbarHeight.state.hotbarPercentage(),
                sendKeycode = { keycode ->
                    CallbackBridge.sendKeyPress(keycode)
                },
                isGrabbing = isGrabbing,
                displayOffset = gameDisplayLayout.offset,
                onOccupiedPointer = { viewModel.occupiedPointers.add(it) },
                onReleasePointer = { viewModel.occupiedPointers.remove(it) },
                //HUD Bedrock do PojaRush: segurar o espaço continua soltando itens
                repeatDropMs = AllSettings.pojarushBedrockDropMs.state.toLong().takeIf {
                    viewModel.hudScheme == HudScheme.POJARUSH && AllSettings.pojarushBedrockDrop.state &&
                        com.russoviller.cryogenic.hud.PojarushCodec.isBedrock(viewModel.hudLayout)
                }
            )
        }

        //陀螺仪控制
        val isGyroscopeAvailable = remember(context) {
            isGyroscopeAvailable(context = context)
        }
        if (isGrabbing && isGyroscopeAvailable && AllSettings.gyroscopeControl.state) {
            GyroscopeReader(
                xEvent = { delta ->
                    CallbackBridge.sendCursorDelta(if (AllSettings.gyroscopeInvertX.state) -delta else delta, 0f)
                },
                yEvent = { delta ->
                    CallbackBridge.sendCursorDelta(0f, if (AllSettings.gyroscopeInvertY.state) delta else -delta)
                },
                sampleRate = AllSettings.gyroscopeSampleRate.state,
                smoothing = AllSettings.gyroscopeSmoothing.state,
                smoothingWindow = AllSettings.gyroscopeSmoothingWindow.state,
                sensitivity = AllSettings.gyroscopeSensitivity.state / 100f
            )
        }

        CryoLaunchCutscene(
            modifier = Modifier.fillMaxSize(),
            version = version,
            gameRendering = gameRendering,
            visible = showGameInfo,
            onClose = onInfoBoxClose
        )

        LogBox(
            enableLog = !viewModel.isEditingAny && logState.value && !(logState == LogState.SHOW_BEFORE_LOADING && showGameInfo),
            onClose = {
                onLogStateChange(LogState.CLOSE)
            },
            modifier = Modifier.fillMaxSize()
        )

        GameMenuSubscreen(
            state = viewModel.gameMenuState,
            controlMenuTabIndex = viewModel.controlMenuTabIndex,
            onControlMenuTabChange = { viewModel.controlMenuTabIndex = it },
            gamepadViewModel = gamepadViewModel,
            closeScreen = { viewModel.gameMenuState = MenuState.HIDE },
            onForceClose = { viewModel.forceCloseState = ForceCloseOperation.Show },
            onSwitchLog = { onLogStateChange(logState.next()) },
            onRefreshWindowSize = { eventViewModel.sendEvent(EventViewModel.Event.Game.RefreshSize) },
            onInputMethod = {
                eventViewModel.sendEvent(EventViewModel.Event.Game.SwitchIme(null))
            },
            onSendKeycode = { viewModel.sendKeycodeState = SendKeycodeState.ShowDialog },
            onReplacementControl = {
                //lista de HUDs dos três sistemas (troca de sistema dentro do jogo)
                viewModel.hudPickerVisible = true
            },
            onEditLayout = {
                viewModel.gameMenuState = MenuState.HIDE
                viewModel.startHudEditor(
                    //se o HUD não abrir no editor novo, usa o clássico
                    onFail = { viewModel.startControlEditor(editorVM = editorViewModel) }
                )
            },
            onShowToast = { text, duration ->
                eventViewModel.sendToast(text, duration)
            },
            controlLayout = viewModel.observableLayout.takeIf { viewModel.hudScheme == HudScheme.CRYOGENIC },
            version = version,
            enableTerracotta = AllSettings.enableTerracotta.state,
            onOpenTerracottaMenu = {
                viewModel.gameMenuState = MenuState.HIDE
                terracottaViewModel.openMenu()
            }
        )

        if (AllSettings.gamepadControl.state) {
            //手柄事件捕获层
            SimpleGamepadCapture(
                gamepadViewModel = gamepadViewModel
            )
        }

        //手柄输入模式选择询问
        GamepadModePromptDialog(
            visible = gamepadViewModel.modePromptVisible,
            onConfirm = { mode ->
                gamepadViewModel.confirmModePrompt(mode)
            }
        )

        if (viewModel.isEditingHud) {
            viewModel.hudEditLayout?.let { layout ->
                HudEditor(
                    initial = layout,
                    inGame = true,
                    onSave = { viewModel.saveHud(it) },
                    onExit = { viewModel.exitHudEditor() },
                    backSignal = viewModel.hudBackSignal,
                    onClassicEditor = if (viewModel.hudScheme == HudScheme.CRYOGENIC) {
                        { viewModel.openClassicEditor(editorViewModel) }
                    } else null
                )
            }
        } else if (viewModel.isEditingLayout) {
            viewModel.currentControlFile?.let {
                ControlEditor(
                    viewModel = editorViewModel,
                    targetFile = it,
                    exit = {
                        viewModel.exitControlEditor()
                    },
                    menuExit = {
                        editorViewModel.showExitEditorDialog(
                            context = context,
                            onExit = {
                                viewModel.exitControlEditor()
                            }
                        )
                    }
                )
            }
        } else {
            if (AllSettings.showMenuBall.state) {
                //在这里根据设置决定是否启用帧率捕获协程
                val showFps = AllSettings.showFPS.state
                DisposableEffect(showFps) {
                    if (showFps) viewModel.startFpsCapture(fpsProvider)
                    onDispose {
                        viewModel.stopFpsCapture()
                    }
                }

                DraggableGameBall(
                    position = AllSettings.menuBallPos.state,
                    onPositionChanged = {
                        AllSettings.menuBallPos.updateState(it)
                    },
                    onSavePos = {
                        AllSettings.menuBallPos.save()
                    },
                    gameFps = { if (showFps) viewModel.gameFps else null },
                    fpsDisplayMode = AllSettings.fpsDisplayMode.state,
                    fpsHistory = { viewModel.fpsHistory },
                    fpsMax = { viewModel.fpsMax },
                    fpsMin = { viewModel.fpsMin },
                    showMemory = AllSettings.showMemory.state,
                    opened = viewModel.gameMenuState == MenuState.SHOW,
                    showCpu = AllSettings.showCpuUsage.state,
                    showGpu = AllSettings.showGpuUsage.state,
                    alpha = AllSettings.menuBallOpacity.state / 100f,
                    onClick = {
                        viewModel.switchMenu()
                    }
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        eventViewModel.events
            .filterIsInstance<EventViewModel.Event.Game>()
            .collect { event ->
                when (event) {
                    is EventViewModel.Event.Game.OnBack -> {
                        if (viewModel.isEditingHud) {
                            viewModel.hudBackSignal++
                        } else if (viewModel.isEditingLayout) {
                            //处于控制布局编辑模式
                            editorViewModel.onBackPressed(
                                context = context,
                                onExit = {
                                    viewModel.exitControlEditor()
                                }
                            )
                        } else if (!AllSettings.showMenuBall.getValue()) {
                            viewModel.switchMenu()
                        } else {
                            //按下返回键
                            val event = ClickEvent(
                                type = ClickEvent.Type.Key,
                                key = ControlEventKeycode.GLFW_KEY_ESCAPE
                            )
                            viewModel.onKeyEvent(event, true)
                            delay(10L.milliseconds)
                            viewModel.onKeyEvent(event, false)
                        }
                    }
                    is EventViewModel.Event.Game.OnResume -> {
                        viewModel.clearState()
                    }
                    else -> { /*忽略*/ }
                }
            }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GameInfoBox(
    versionName: String,
    versionInfo: String?,
    visible: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        BackgroundCard(
            modifier = modifier,
            influencedByBackground = false,
            shape = MaterialTheme.shapes.extraLarge,
            border = cryoBorder(1.5.dp)
        ) {
            Row {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(vertical = 16.dp)
                        .padding(start = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LoadingIndicator(
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )

                    //提示信息
                    Column(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.game_loading),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.game_loading_version_name, versionName),
                            style = MaterialTheme.typography.labelLarge
                        )
                        versionInfo?.let { info ->
                            Text(
                                text = stringResource(R.string.game_loading_version_info, info),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                IconButton(
                    modifier = Modifier.padding(top = 4.dp, end = 4.dp),
                    onClick = onClose
                ) {
                    Icon(
                        modifier = Modifier.size(18.dp),
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.generic_close)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = false)
@Composable
private fun PreviewGameInfoBox() {
    MaterialExpressiveTheme {
        GameInfoBox(
            versionName = "1.21.11",
            versionInfo = "1.21.11",
            visible = true,
            onClose = {}
        )
    }
}

/**
 * 鼠标控制层
 * @param isTouchProxyEnabled 是否启用控制代理（TouchController模组支持）
 * @param cursorMode 当前鼠标模式
 * @param textInputMode 输入法状态
 * @param isMoveOnlyPointer 检查指针是否被标记为仅处理滑动事件
 * @param onOccupiedPointer 标记指针已被占用
 * @param onReleasePointer 标记指针已被释放
 * @param onMouseMoved 实体鼠标操作时回调
 * @param onTouch 手指触摸操作鼠标层时回调
 */
@Composable
private fun MouseControlLayout(
    isTouchProxyEnabled: Boolean,
    modifier: Modifier = Modifier,
    cursorMode: Int,
    screenSize: IntSize,
    onInputAreaRectUpdated: (IntRect?) -> Unit,
    textInputMode: TextInputMode,
    isMoveOnlyPointer: (PointerId) -> Boolean,
    onOccupiedPointer: (PointerId) -> Unit,
    onReleasePointer: (PointerId) -> Unit,
    onMouseMoved: () -> Unit,
    onTouch: () -> Unit,
    gamepadViewModel: GamepadViewModel?
) {
    Box(
        modifier = modifier
            .then(
                if (isTouchProxyEnabled) {
                    Modifier
                        .touchControllerTouchModifier(
                            screenSize = screenSize
                        )
                        .touchControllerInputModifier(
                            screenSize = screenSize,
                            onInputAreaRectUpdated = onInputAreaRectUpdated,
                        )
                } else Modifier
            )
    ) {

        val capturedSpeedFactor = AllSettings.mouseCaptureSensitivity.state / 100f
        val capturedTapMouseAction = AllSettings.gestureTapMouseAction.state.toAction()
        val capturedLongPressMouseAction = AllSettings.gestureLongPressMouseAction.state.toAction()

        SwitchableMouseLayout(
            modifier = Modifier.fillMaxSize(),
            screenSize = screenSize,
            cursorMode = cursorMode,
            onTouch = onTouch,
            onMouse = onMouseMoved,
            gamepadViewModel = gamepadViewModel,
            onTap = { position ->
                val gamePosition = currentGameDisplayLayout(screenSize).mapToGame(position)
                CallbackBridge.putMouseEventWithCoords(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt(), gamePosition.x, gamePosition.y)
            },
            onCapturedTap = {
                if (AllSettings.gestureControl.state) {
                    CallbackBridge.putMouseEvent(capturedTapMouseAction)
                }
            },
            onLongPress = {
                CallbackBridge.putMouseEvent(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt(), true)
            },
            onLongPressEnd = {
                CallbackBridge.putMouseEvent(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt(), false)
            },
            onCapturedLongPress = {
                if (AllSettings.gestureControl.state) {
                    CallbackBridge.putMouseEvent(capturedLongPressMouseAction, true)
                }
            },
            onCapturedLongPressEnd = {
                if (AllSettings.gestureControl.state) {
                    CallbackBridge.putMouseEvent(capturedLongPressMouseAction, false)
                }
            },
            onPointerMove = { pos ->
                pos.sendPosition(screenSize)
            },
            onCapturedMove = { delta ->
                CallbackBridge.sendCursorDelta(
                    delta.x * capturedSpeedFactor,
                    delta.y * capturedSpeedFactor
                )
            },
            onMouseScroll = { scroll ->
                CallbackBridge.sendScroll(scroll.x.toDouble(), scroll.y.toDouble())
            },
            onMouseButton = { button, pressed ->
                val code = LWJGLCharSender.getMouseButton(button) ?: return@SwitchableMouseLayout
                CallbackBridge.sendMouseButton(code.toInt(), pressed)
            },
            isMoveOnlyPointer = isMoveOnlyPointer,
            onOccupiedPointer = onOccupiedPointer,
            onReleasePointer = onReleasePointer,
            enableScrollGesture = AllSettings.gestureControl.state,
            onScrollGesture = { scroll ->
                CallbackBridge.sendScroll(scroll.x.toDouble(), scroll.y.toDouble())
            }
        )
    }
}

private fun Offset.sendPosition(screenSize: IntSize) {
    val gamePosition = currentGameDisplayLayout(screenSize).mapToGame(this)
    CallbackBridge.sendCursorPos(gamePosition.x, gamePosition.y)
}
