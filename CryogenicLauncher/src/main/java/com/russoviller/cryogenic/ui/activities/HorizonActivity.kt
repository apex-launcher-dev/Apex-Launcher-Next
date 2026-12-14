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

package com.russoviller.cryogenic.ui.activities

import android.app.NativeActivity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.system.Os
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.russoviller.cryogenic.bridge.CURSOR_DISABLED
import com.russoviller.cryogenic.bridge.ZLBridgeStates
import com.russoviller.cryogenic.game.horizon.HorizonBridge
import com.russoviller.cryogenic.game.input.LWJGLCharSender
import com.russoviller.cryogenic.game.launch.LaunchConfig
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.renderer.mali.MaliRendererAdvisor
import com.russoviller.cryogenic.game.version.installed.GraphicsApi
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.control.input.HidableInputLayout
import com.russoviller.cryogenic.ui.control.input.TextInputMode
import com.russoviller.cryogenic.ui.screens.game.GameScreen
import com.russoviller.cryogenic.ui.screens.game.elements.LogState
import com.russoviller.cryogenic.ui.theme.CryogenicLauncherTheme
import com.russoviller.cryogenic.ui.toAndroidString
import com.russoviller.cryogenic.utils.CryoToast
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.getParcelableSafely
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.viewmodel.EventViewModel
import com.russoviller.cryogenic.viewmodel.GamepadViewModel
import kotlinx.coroutines.launch
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import kotlin.system.exitProcess

private const val TAG = "HorizonActivity"
private const val HORIZON_RUST_MIN_STACK_BYTES = "16777216"

/**
 * Hosts Horizon's Rust Vulkan/GLES engine inside an Android [NativeActivity] (`libhorizon_android.so`)
 * while mounting Apex Launcher's complete Control Map (`LayerController`), HUDs (`Cryogenic`/`FCL`/`PojaRush`),
 * virtual mouse/camera drag, hotbar, gyroscope, gamepad, and soft keyboard overlay on top.
 */
class HorizonActivity :
    NativeActivity(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private lateinit var launchConfig: LaunchConfig
    private val eventViewModel = EventViewModel()
    private val gamepadViewModel = GamepadViewModel()

    private var textInputMode by mutableStateOf(TextInputMode.DISABLE)
    private var showGameInfo by mutableStateOf(true)
    private var logState by mutableStateOf(LogState.CLOSE)
    private var keyHandleEnabled by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        PathManager.refreshPaths(this)
        DriverPluginManager.initDriver(this)

        val config = intent.extras?.getParcelableSafely(INTENT_GAME_CONFIG, LaunchConfig::class.java)
        if (config == null) {
            Logger.error(TAG, "Missing LaunchConfig extra; finishing HorizonActivity")
            finish()
            return
        }
        launchConfig = config

        // Filtered Android optimization: configure 16 MiB Rust thread stack, big-core scheduling,
        // disk shader cache, and Apex Turnip/PanVK driver override BEFORE NativeActivity enters android_main.
        configureHorizonEnvironment(config)

        if (!HorizonBridge.ensureNativeLoaded(this)) {
            val msg = HorizonBridge.runtimeError.value
                ?: "Failed to load libhorizon_android.so (Horizon Rust native library)."
            Logger.error(TAG, msg)
            showLauncherCrash(context = this, throwable = UnsatisfiedLinkError(msg), canRestart = true)
            finish()
            return
        }

        val resourcesRoot = HorizonBridge.findResourcesRoot(this, config.version.getGameDir())
        if (resourcesRoot == null || !HorizonBridge.isResourcesPrepared(this)) {
            val msg = "Horizon 26.3 resources are not prepared yet at ${HorizonBridge.getPreparedResourcesDir(this).absolutePath}. Please run Download & Prepare Horizon Data first."
            Logger.error(TAG, msg)
            showLauncherCrash(context = this, throwable = IllegalStateException(msg), canRestart = true)
            finish()
            return
        }
        val gameHomeDir = config.version.getGameDir().apply { mkdirs() }
        val resolvedDriver = resolveVulkanDriverPath(config)
        val useOpenGl = config.version.getGraphicsApi() == GraphicsApi.OPENGL ||
            config.version.getGraphicsApi() == GraphicsApi.DEFAULT_OPENGL

        HorizonBridge.nativePrepareLaunch(
            resourcesDir = resourcesRoot.absolutePath,
            gameHomeDir = gameHomeDir.absolutePath,
            playerName = config.account.username,
            serverIp = config.version.getServerIp().orEmpty(),
            vulkanDriverPath = resolvedDriver,
            openGl = useOpenGl,
            gpuBatching = true,
        )
        HorizonBridge.installInputRedirect()

        savedStateController.performRestore(savedInstanceState)
        super.onCreate(savedInstanceState)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (AllSettings.sustainedPerformance.getValue()) {
                setSustainedPerformanceMode(true)
            }
            WindowCompat.setDecorFitsSystemWindows(this, false)
            WindowInsetsControllerCompat(this, decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            decorView.setViewTreeLifecycleOwner(this@HorizonActivity)
            decorView.setViewTreeViewModelStoreOwner(this@HorizonActivity)
            decorView.setViewTreeSavedStateRegistryOwner(this@HorizonActivity)
        }

        lifecycleScope.launch {
            eventViewModel.events.collect { event ->
                when (event) {
                    is EventViewModel.Event.Game.SwitchIme -> {
                        textInputMode = event.mode ?: textInputMode.switch()
                    }
                    is EventViewModel.Event.Game.KeyHandle -> {
                        keyHandleEnabled = event.handle
                    }
                    is EventViewModel.Event.ShowToast -> {
                        CryoToast.makeText(
                            this@HorizonActivity,
                            event.text.toAndroidString(this@HorizonActivity),
                            event.duration,
                        ).show()
                    }
                    else -> Unit
                }
            }
        }

        mountControlMapOverlay()
    }

    private fun configureHorizonEnvironment(config: LaunchConfig) {
        val shaderCacheDir = File(PathManager.DIR_CACHE, "horizon_shader_cache").apply { mkdirs() }
        val driverPath = resolveVulkanDriverPath(config)
        val gpuInfo = GpuDetector.detectGpu()
        val isPanvk = driverPath.contains("panfrost", ignoreCase = true) ||
            config.version.getDriver() == DEFAULT_PANVK_DRIVER_ID

        runCatching {
            Os.setenv("RUST_MIN_STACK", HORIZON_RUST_MIN_STACK_BYTES, true)
            Os.setenv("HORIZON_APEX_DIRECT", "1", true)
            Os.setenv("HORIZON_LOG_FILE", HorizonBridge.getHorizonLogFile(this).absolutePath, true)
            Os.setenv("APEX_BIGCORE_ENABLE", "1", true)
            Os.setenv("MESA_DISK_CACHE_DATABASE", "1", true)
            Os.setenv("MESA_SHADER_CACHE_DIR", shaderCacheDir.absolutePath, true)
            if (driverPath.isNotEmpty()) {
                Os.setenv("HORIZON_VULKAN_DRIVER", driverPath, true)
            }
            if (isPanvk && gpuInfo.isMali) {
                MaliRendererAdvisor.panvkEnvForMali(
                    gpuInfo = gpuInfo,
                    cacheDirPath = shaderCacheDir.absolutePath,
                ).forEach { (key, value) ->
                    Os.setenv(key, value, true)
                }
            }
        }.onFailure {
            Logger.warning(TAG, "Failed setting one or more Horizon env vars", it)
        }
    }

    private fun resolveVulkanDriverPath(config: LaunchConfig): String {
        val requestedId = config.version.getDriver()
        val gpuInfo = GpuDetector.detectGpu()
        val effectiveId = requestedId.ifBlank {
            DriverPluginManager.defaultDriverIdForGpu(gpuInfo, Build.VERSION.SDK_INT)
        }
        val driver = DriverPluginManager.getDriver(effectiveId)
        if (!DriverPluginManager.isCompatibleWithDevice(driver, gpuInfo, Build.VERSION.SDK_INT)) {
            return ""
        }
        val candidate = File(driver.path, driver.libraryName)
        return candidate.takeIf { it.isFile && it.length() > 0L }?.absolutePath.orEmpty()
    }

    private fun mountControlMapOverlay() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@HorizonActivity)
            setViewTreeViewModelStoreOwner(this@HorizonActivity)
            setViewTreeSavedStateRegistryOwner(this@HorizonActivity)
            setContent {
                CryogenicLauncherTheme(textShadow = false) {
                    val cursorMode by ZLBridgeStates.cursorMode.collectAsStateWithLifecycle()
                    val runtimeReady by HorizonBridge.runtimeReady.collectAsStateWithLifecycle()
                    val runtimeError by HorizonBridge.runtimeError.collectAsStateWithLifecycle()

                    LaunchedEffect(cursorMode) {
                        if (cursorMode == CURSOR_DISABLED && textInputMode == TextInputMode.ENABLE) {
                            textInputMode = TextInputMode.DISABLE
                        }
                    }
                    LaunchedEffect(runtimeReady) {
                        if (runtimeReady) showGameInfo = false
                    }
                    LaunchedEffect(runtimeError) {
                        runtimeError?.let { err ->
                            Logger.error(TAG, "Displaying Horizon runtime error in ErrorActivity: $err")
                            showLauncherCrash(
                                context = this@HorizonActivity,
                                throwable = IllegalStateException(err),
                                canRestart = true
                            )
                            finish()
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        GameScreen(
                            version = launchConfig.version,
                            gameHandler = null,
                            showGameInfo = showGameInfo,
                            gameRendering = runtimeReady,
                            onInfoBoxClose = { showGameInfo = false },
                            logState = logState,
                            onLogStateChange = { logState = it },
                            textInputMode = textInputMode,
                            isTouchProxyEnabled = false,
                            onInputAreaRectUpdated = {},
                            getAccountName = { launchConfig.account.username },
                            eventViewModel = eventViewModel,
                            gamepadViewModel = gamepadViewModel,
                            onForceCloseGame = {
                                HorizonBridge.nativeShutdownRequested()
                                finish()
                                exitProcess(0)
                            },
                            fpsProvider = {
                                if (HorizonBridge.isNativeLoaded) HorizonBridge.nativeGetFps() else 0
                            },
                        )

                        if (textInputMode == TextInputMode.ENABLE) {
                            HidableInputLayout(
                                onSend = { text -> text.forEach { LWJGLCharSender.sendChar(it) } },
                                onBackspace = { LWJGLCharSender.sendBackspace() },
                                onEnter = { LWJGLCharSender.sendEnter() },
                                onClose = { textInputMode = TextInputMode.DISABLE },
                            )
                        }
                    }
                }
            }
        }

        addContentView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (textInputMode == TextInputMode.ENABLE) {
            textInputMode = TextInputMode.DISABLE
            return
        }
        if (keyHandleEnabled) {
            eventViewModel.sendEvent(EventViewModel.Event.Game.OnBack)
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    }

    override fun onResume() {
        super.onResume()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onPause() {
        CallbackBridge.resetInputState()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        super.onPause()
    }

    override fun onStop() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        savedStateController.performSave(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        HorizonBridge.uninstallInputRedirect()
        com.russoviller.cryogenic.ui.components.CryoTheme.inGame = false
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    companion object {
        fun launch(
            context: Context,
            version: com.russoviller.cryogenic.game.version.installed.Version,
            account: com.russoviller.cryogenic.game.account.Account,
        ) {
            val intent = Intent(context, HorizonActivity::class.java).apply {
                putExtra(INTENT_RUN_GAME, true)
                putExtra(INTENT_GAME_CONFIG, LaunchConfig(version, account))
            }
            context.startActivity(intent)
        }
    }
}
