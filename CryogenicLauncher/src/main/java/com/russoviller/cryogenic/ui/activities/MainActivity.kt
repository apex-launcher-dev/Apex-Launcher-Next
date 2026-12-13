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

package com.russoviller.cryogenic.ui.activities

import com.russoviller.cryogenic.hud.title
import com.russoviller.cryogenic.utils.file.readString
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.russoviller.guide.GuideHost
import com.russoviller.petlib.PetGazeRouter
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.context.COPY_LABEL_LINK
import com.russoviller.cryogenic.coroutine.Task
import com.russoviller.cryogenic.coroutine.TaskSystem
import com.russoviller.cryogenic.filemanager.FileManagerLauncher
import com.russoviller.cryogenic.filemanager.events.FileManagerEvent
import com.russoviller.cryogenic.filemanager.events.FileManagerEventRegistrar
import com.russoviller.cryogenic.game.control.ControlManager
import com.russoviller.cryogenic.game.path.getVersionsHome
import com.russoviller.cryogenic.game.plugin.PluginLoader
import com.russoviller.cryogenic.game.renderer.Renderers
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.game.version.installed.VersionsManager
import com.russoviller.cryogenic.notification.NotificationManager
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.AndroidStringText
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.base.BaseAppCompatActivity
import com.russoviller.cryogenic.ui.base.ObserveFullScreenSetting
import com.russoviller.cryogenic.ui.buildAppendedText
import com.russoviller.cryogenic.ui.components.SimpleAlertDialog
import com.russoviller.cryogenic.ui.guide.GuideKeys
import com.russoviller.cryogenic.ui.guide.GuideProgress
import com.russoviller.cryogenic.ui.guide.NextTipLabel
import com.russoviller.cryogenic.ui.guide.rememberAppGuides
import com.russoviller.cryogenic.ui.screens.NestedNavKey
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.ui.screens.content.elements.Background
import com.russoviller.cryogenic.ui.screens.content.elements.LaunchGameOperation
import com.russoviller.cryogenic.ui.screens.content.elements.TitleTaskFlowDialog
import com.russoviller.cryogenic.ui.screens.content.navigateToLogView
import com.russoviller.cryogenic.ui.screens.content.navigateToWeb
import com.russoviller.cryogenic.ui.screens.main.MainScreen
import com.russoviller.cryogenic.ui.screens.main.crashlogs.LogShareMenu
import com.russoviller.cryogenic.ui.screens.main.crashlogs.LogShareMenuOperation
import com.russoviller.cryogenic.ui.screens.main.crashlogs.ShareLinkOperation
import com.russoviller.cryogenic.ui.theme.CryogenicLauncherTheme
import com.russoviller.cryogenic.ui.theme.showThemed
import com.russoviller.cryogenic.ui.toAndroidString
import com.russoviller.cryogenic.ui.vulkan_checker.VCOperation
import com.russoviller.cryogenic.ui.vulkan_checker.VulkanChecker
import com.russoviller.cryogenic.upgrade.TooFrequentOperationException
import com.russoviller.cryogenic.utils.compareLangTag
import com.russoviller.cryogenic.utils.copyText
import com.russoviller.cryogenic.utils.file.shareFile
import com.russoviller.cryogenic.utils.isChinese
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.utils.network.openLink
import com.russoviller.cryogenic.utils.network.openLinkInternal
import com.russoviller.cryogenic.utils.string.getMessageOrToString
import com.russoviller.cryogenic.viewmodel.BackgroundViewModel
import com.russoviller.cryogenic.viewmodel.ErrorViewModel
import com.russoviller.cryogenic.viewmodel.EventViewModel
import com.russoviller.cryogenic.viewmodel.LaunchGameViewModel
import com.russoviller.cryogenic.viewmodel.LauncherUpgradeOperation
import com.russoviller.cryogenic.viewmodel.LauncherUpgradeViewModel
import com.russoviller.cryogenic.viewmodel.LogShareViewModel
import com.russoviller.cryogenic.viewmodel.LogsUploadViewModel
import com.russoviller.cryogenic.viewmodel.ModifyVersionOperation
import com.russoviller.cryogenic.viewmodel.ModifyVersionViewModel
import com.russoviller.cryogenic.viewmodel.ModpackConfirmUseMobileDataOperation
import com.russoviller.cryogenic.viewmodel.ModpackImportOperation
import com.russoviller.cryogenic.viewmodel.ModpackImportViewModel
import com.russoviller.cryogenic.viewmodel.ModpackVersionNameOperation
import com.russoviller.cryogenic.viewmodel.ScreenBackStackViewModel
import com.russoviller.cryogenic.viewmodel.VulkanCheckerViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val TAG = "MainActivity"

@AndroidEntryPoint
class MainActivity : BaseAppCompatActivity() {
    override fun isIgnoreNotch(): Boolean = AllSettings.launcherFullScreen.getValue()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        PetGazeRouter.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        //tela Gamepad aberta: analógicos e gatilhos vão para o teste/captura
        if (com.russoviller.cryogenic.ui.control.gamepad.GamepadInputTap.dispatchMotion(event)) return true
        PetGazeRouter.onGenericMotionEvent(event)
        return super.dispatchGenericMotionEvent(event)
    }

    /**
     * 屏幕堆栈管理ViewModel
     */
    private val screenBackStackModel: ScreenBackStackViewModel by viewModels()

    /**
     * 启动游戏ViewModel
     */
    private val launchGameViewModel: LaunchGameViewModel by viewModels()

    /**
     * 错误信息ViewModel
     */
    private val errorViewModel: ErrorViewModel by viewModels()

    /**
     * 与Compose交互的事件ViewModel
     */
    val eventViewModel: EventViewModel by viewModels()

    /**
     * 启动器背景内容管理 ViewModel
     */
    val backgroundViewModel: BackgroundViewModel by viewModels()

    /**
     * 整合包导入 ViewModel
     */
    val modpackImportViewModel: ModpackImportViewModel by viewModels()

    /**
     * 版本修改 ViewModel
     */
    private val modifyVersionViewModel: ModifyVersionViewModel by viewModels()

    /**
     * 启动器更新状态 ViewModel
     */
    val launcherUpgradeViewModel: LauncherUpgradeViewModel by viewModels()

    /**
     * 当月赞助者 ViewModel
     */

    /**
     * 游戏日志分享菜单 ViewModel
     */
    private val logShareViewModel: LogShareViewModel by viewModels()

    /**
     * 游戏日志上传 ViewModel
     */
    private val logsUploadViewModel: LogsUploadViewModel by viewModels()

    /**
     * Vulkan检测状态 ViewModel
     */
    private val vulkanCheckerViewModel: VulkanCheckerViewModel by viewModels()

    /**
     * 是否开启捕获按键模式
     */
    private var isCaptureKey = false

    /**
     * 文件管理器事件监听
     */
    private var fmEventRegistrar: FileManagerEventRegistrar? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AllSettings.cryoAutoCheckUpdate.getValue()) {
            launcherUpgradeViewModel.checkOnAppStart()
        }
        //处理外部导入
        val isImporting = handleImportIfNeeded(intent)

        //加载渲染器
        Renderers.init()
        //加载插件
        PluginLoader.loadAllPlugins(this, false)
        //Mods do Launcher (.cmod): carrega os instalados e liga os ativos
        runCatching { com.russoviller.cryogenic.cmod.CmodManager.init(this) }
            .onFailure { android.util.Log.e("CryoMods", "init failed", it) }
        refreshData()
        //Carrega o motor do WebView quando a tela estiver parada: abrir WebPage e Doação pela
        //primeira vez não trava mais a troca de página com essa inicialização
        android.os.Handler(mainLooper).postDelayed({
            android.os.Looper.myQueue().addIdleHandler {
                runCatching { android.webkit.WebSettings.getDefaultUserAgent(applicationContext) }
                false
            }
        }, 2500L)

        //注册文件管理器事件监听
        fmEventRegistrar = FileManagerEventRegistrar(this, ::onFileManagerEvent).also { it.start() }

        //初始化通知管理（创建渠道）
        NotificationManager.initManager(this)

        //错误信息展示
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                errorViewModel.errorEvents.collect { tm ->
                    errorViewModel.showErrorDialog(
                        context = this@MainActivity,
                        tm = tm
                    )
                }
            }
        }

        //事件处理
        lifecycleScope.launch {
            eventViewModel.events.collect { event ->
                when (event) {
                    is EventViewModel.Event.Key.StartKeyCapture -> {
                        Logger.info("CollectEvent", "Start key capture!")
                        isCaptureKey = true
                    }
                    is EventViewModel.Event.Key.StopKeyCapture -> {
                        Logger.info("CollectEvent", "Stop key capture!")
                        isCaptureKey = false
                    }
                    is EventViewModel.Event.OpenLink -> {
                        val url = event.url
                        withContext(Dispatchers.Main) {
                            this@MainActivity.openLink(url)
                        }
                    }
                    is EventViewModel.Event.CheckUpdate -> {
                        checkUpdate()
                    }
                    is EventViewModel.Event.KeepScreen -> {
                        keepScreen(event.on)
                    }
                    is EventViewModel.Event.ImportControls -> {
                        importControlFiles(event.uris, event.scheme, event.pojavOnly, event.bedrock)
                    }
                    is EventViewModel.Event.DownloadPlugins -> {
                        showDownloadPlugins(event.link)
                    }
                    is EventViewModel.Event.Launch.Game -> {
                        launchGameViewModel.tryLaunch(event.version)
                    }
                    is EventViewModel.Event.Launch.PlayServer -> {
                        launchGameViewModel.quickPlayServer(event.version, event.address)
                    }
                    is EventViewModel.Event.Launch.PlaySave -> {
                        launchGameViewModel.quickPlaySave(event.version, event.saveName)
                    }
                    is EventViewModel.Event.LogShare.ShareGameLog -> {
                        val file = event.logFile
                        if (file.exists()) {
                            logsUploadViewModel.check(file)
                            logShareViewModel.openMenu(file)
                        }
                    }
                    is EventViewModel.Event.VulkanCheck -> {
                        checkVulkan(event.version)
                    }
                    is EventViewModel.Event.ShowToast -> {
                        com.russoviller.cryogenic.utils.CryoToast.makeText(
                            this@MainActivity,
                            event.text.toAndroidString(this@MainActivity),
                            event.duration
                        ).show()
                    }
                    is EventViewModel.Event.OpenFileManager -> {
                        //O gerenciador roda em outro processo e assume a atividade do Discord
                        //("mexendo no gerenciador de arquivos"); aqui só soltamos a conexão sem limpar.
                        com.russoviller.cryogenic.discord.CryoDiscordPresence.handoffToGame()
                        FileManagerLauncher.launch(
                            context = this@MainActivity,
                            rootPath = event.rootPath,
                            currentPath = event.currentPath,
                            logsDir = PathManager.DIR_LAUNCHER_LOGS.absolutePath
                        )
                    }
                    else -> {
                        //忽略
                    }
                }
            }
        }

        val finishedGame = AllSettings.finishedGame

        setContent {
            CryogenicLauncherTheme(
                backgroundViewModel = backgroundViewModel
            ) {
                ObserveFullScreenSetting(AllSettings.launcherFullScreen.state)

                val guides = rememberAppGuides(eventViewModel)
                GuideHost(
                    guides.mainScreen,
                    nextTip = { NextTipLabel(it) }
                ) {
                    Background(
                        modifier = Modifier.fillMaxSize(),
                        viewModel = backgroundViewModel
                    )

                    MainScreen(
                        screenBackStackModel = screenBackStackModel,
                        eventViewModel = eventViewModel,
                        modpackImportViewModel = modpackImportViewModel,
                        modifyVersionViewModel = modifyVersionViewModel,
                        submitError = {
                            errorViewModel.showError(it)
                        }
                    )

                    //启动游戏操作流程
                    LaunchGameOperation(
                        activity = this@MainActivity,
                        eventViewModel = eventViewModel,
                        launchGameViewModel = launchGameViewModel,
                        exitActivity = {
                            this@MainActivity.finish()
                        },
                        ensureVulkanSupported = vulkanCheckerViewModel::ensureSupported,
                        submitError = {
                            errorViewModel.showError(it)
                        },
                        toAccountManageScreen = { menu ->
                            screenBackStackModel.mainScreen.navigateTo(
                                screenKey = NormalNavKey.AccountManager(menu)
                            )
                        },
                        toVersionManageScreen = {
                            screenBackStackModel.mainScreen.removeAndNavigateTo(
                                remove = NestedNavKey.VersionSettings::class,
                                screenKey = NormalNavKey.VersionsManager
                            )
                        },
                        navigateToWeb = { url ->
                            screenBackStackModel.mainScreen.backStack.navigateToWeb(url)
                        },
                        backToMain = {
                            screenBackStackModel.mainScreen.clearWith(NormalNavKey.LauncherMain)
                        },
                        checkIfInWebScreen = {
                            screenBackStackModel.mainScreen.currentKey is NormalNavKey.WebScreen
                        }
                    )

                    //启动游戏流程展示
                    val launchFlow by launchGameViewModel.launchFlow.collectAsStateWithLifecycle()
                    val flow = launchFlow
                    if (flow != null) {
                        val launchTasks by flow.tasksFlow.collectAsStateWithLifecycle()
                        TitleTaskFlowDialog(
                            title = stringResource(R.string.main_launch_game),
                            tasks = launchTasks,
                            onCancel = {
                                launchGameViewModel.cancel()
                            }
                        )
                    }
                }

                ModpackImportOperation(
                    operation = modpackImportViewModel.importOperation,
                    changeOperation = { modpackImportViewModel.importOperation = it },
                    importer = modpackImportViewModel.importer,
                    onCancel = {
                        modpackImportViewModel.cancel()
                        lifecycleScope.launch {
                            keepScreen(false)
                        }
                    }
                )

                //用户确认版本名称 操作流程
                ModpackVersionNameOperation(
                    operation = modpackImportViewModel.versionNameOperation,
                    onConfirmVersionName = { name ->
                        modpackImportViewModel.confirmVersionName(name)
                    },
                    onCancel = {
                        modpackImportViewModel.cancel()
                    }
                )

                //用户确认使用移动网络 操作流程
                ModpackConfirmUseMobileDataOperation(
                    operation = modpackImportViewModel.confirmMobileDataOperation,
                    onConfirmUse = { use ->
                        modpackImportViewModel.confirmUseMobileData(use)
                    }
                )

                //游戏日志分享菜单
                val logFile = logShareViewModel.currentLogFile
                if (logShareViewModel.showMenu && logFile != null) {
                    LogShareMenu(
                        operation = LogShareMenuOperation.ShowMenu,
                        onChange = { operation ->
                            if (operation == LogShareMenuOperation.None) {
                                logShareViewModel.closeMenu()
                            }
                        },
                        onView = {
                            screenBackStackModel.mainScreen.backStack.navigateToLogView(
                                logPath = logFile.absolutePath
                            )
                            logShareViewModel.closeMenu()
                        },
                        onShare = {
                            shareFile(this@MainActivity, logFile)
                            logShareViewModel.closeMenu()
                        },
                        canUpload = logsUploadViewModel.canUpload,
                        onUpload = {
                            logsUploadViewModel.operation = ShareLinkOperation.Tip
                            logShareViewModel.closeMenu()
                        }
                    )
                }

                ShareLinkOperation(
                    operation = logsUploadViewModel.operation,
                    onChange = { logsUploadViewModel.operation = it },
                    onUploadChancel = { logsUploadViewModel.cancel() },
                    onUpload = {
                        logFile?.let { file ->
                            logsUploadViewModel.upload(file) { link ->
                                openLink(link)
                                copyText(COPY_LABEL_LINK, link, this@MainActivity)
                            }
                        }
                    }
                )

                //检查更新操作流程
                LauncherUpgradeOperation(
                    operation = launcherUpgradeViewModel.operation,
                    onChanged = { launcherUpgradeViewModel.operation = it },
                    onIgnoredClick = { ver ->
                        AllSettings.lastIgnoredVersion.save(ver)
                    },
                    onLinkClick = { eventViewModel.sendEvent(EventViewModel.Event.OpenLink(it)) }
                )

                //版本修改操作流程
                ModifyVersionOperation(
                    operation = modifyVersionViewModel.installOperation,
                    changeOperation = { modifyVersionViewModel.installOperation = it },
                    installer = modifyVersionViewModel.installer,
                    onModify = { payload ->
                        modifyVersionViewModel.modify(this@MainActivity, payload)
                        //任务开始执行，立刻返回主界面，不停留在可能失效的版本设置屏幕
                        screenBackStackModel.mainScreen.clearWith(NormalNavKey.LauncherMain)
                    },
                    onCancel = {
                        modifyVersionViewModel.cancel()
                    }
                )

                val vcOperation by vulkanCheckerViewModel.vcOperation.collectAsStateWithLifecycle()
                VulkanChecker(
                    operation = vcOperation,
                    onChange = {
                        vulkanCheckerViewModel.changeOperation(it)
                    },
                    startCheck = { version ->
                        eventViewModel.sendEvent(
                            EventViewModel.Event.VulkanCheck(version)
                        )
                    },
                    confirmResult = {
                        vulkanCheckerViewModel.resumeCont()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleImportIfNeeded(intent)
        // 重载渲染器
        Renderers.init(true)
        // 重载插件
        PluginLoader.loadAllPlugins(this, true)
    }

    override fun onDestroy() {
        fmEventRegistrar?.stop()
        fmEventRegistrar = null
        super.onDestroy()
    }

    /**
     * 文件管理器文件变更事件处理
     */
    private fun onFileManagerEvent(event: FileManagerEvent) {
        val versionsHome = File(getVersionsHome()).absolutePath
        val touchesVersions = event.changedDirs.any { dir ->
            val normalized = File(dir).absolutePath
            normalized == versionsHome || normalized.startsWith("$versionsHome${File.separator}")
        }
        if (touchesVersions) {
            VersionsManager.refresh("[FileManager] ${event.type.name}")
        }
    }

    /**
     * 检查设备 Vulkan 支持情况
     */
    private suspend fun checkVulkan(version: Version) {
        withContext(Dispatchers.Main) {
            val (result, useTurnip) = vulkanCheckerViewModel.check(version)
            val driverName = runCatching {
                com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager.getDriver(version.getDriver()).name
            }.getOrNull()
            vulkanCheckerViewModel.changeOperation(VCOperation.Result(result, useTurnip, driverName))
        }
    }

    /**
     * 检查启动器更新
     */
    private fun checkUpdate() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val success = launcherUpgradeViewModel.checkManually(
                    onInProgress = {
                        withContext(Dispatchers.Main) {
                            com.russoviller.cryogenic.utils.CryoToast.makeText(this@MainActivity, getString(R.string.generic_in_progress), Toast.LENGTH_SHORT).show()
                        }
                    },
                    onIsLatest = {
                        withContext(Dispatchers.Main) {
                            com.russoviller.cryogenic.utils.CryoToast.makeText(this@MainActivity, getString(R.string.upgrade_is_latest), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                if (!success) throw RuntimeException()
            } catch (_: TooFrequentOperationException) {
                //太频繁了
                return@launch
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    com.russoviller.cryogenic.utils.CryoToast.makeText(this@MainActivity, getString(R.string.upgrade_get_remote_failed), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
        }
    }

    /**
     * 是否保持屏幕不熄屏
     */
    private suspend fun keepScreen(on: Boolean) {
        withContext(Dispatchers.Main) {
            window?.apply {
                if (on) {
                    addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

    /**
     * 弹出下载插件的链接提示对话框
     */
    private suspend fun showDownloadPlugins(link: EventViewModel.Event.DownloadPlugins.Links) {
        //匹配当前系统语言可见的网盘链接
        val locale = Locale.getDefault()
        val cloudDrive = link.cloudDrives.sortedByDescending {
            it.language.contains("_")
        }.find { drive ->
            locale.compareLangTag(drive.language)
        }

        withContext(Dispatchers.Main) {
            val builder = MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.plugin_download_title)
                .setMessage(R.string.plugin_download_summary)
                .setPositiveButton("Github") { dialog, _ ->
                    openLinkInternal(link.github)
                    dialog.dismiss()
                }

            cloudDrive?.link?.let { link ->
                builder.setNegativeButton(R.string.upgrade_cloud_drive) { dialog, _ ->
                    openLinkInternal(link)
                    dialog.dismiss()
                }
            }

            builder.showThemed()
        }
    }

    /**
     * 导入控制布局
     */
    private fun importControlFiles(
        uris: List<Uri>,
        scheme: com.russoviller.cryogenic.hud.HudScheme = com.russoviller.cryogenic.hud.HudScheme.CRYOGENIC,
        pojavOnly: Boolean = false,
        bedrock: Boolean = false
    ) {
        fun showError(
            title: AndroidStringText = androidText(R.string.control_manage_import_failed),
            message: AndroidStringText
        ) {
            errorViewModel.showError(
                ErrorViewModel.ThrowableMessage(
                    title = title,
                    message = message
                )
            )
        }
        fun mismatch(found: com.russoviller.cryogenic.hud.HudFormat, target: com.russoviller.cryogenic.hud.HudScheme) = showError(
            title = androidText(R.string.cryo_hud_import_denied),
            message = androidText(R.string.cryo_hud_import_mismatch, found.label, target.title)
        )
        val metrics = resources.displayMetrics
        val screen = com.russoviller.cryogenic.hud.PojavConverter.Screen(
            width = maxOf(metrics.widthPixels, metrics.heightPixels),
            height = minOf(metrics.widthPixels, metrics.heightPixels),
            density = metrics.density
        )
        TaskSystem.submitTask(
            Task.runTask(
                dispatcher = Dispatchers.IO,
                task = {
                    var done = 0
                    var converted: com.russoviller.cryogenic.hud.PojavConverter.Result? = null
                    uris.forEach { uri ->
                        val bytes = try {
                            contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        } catch (e: Exception) {
                            showError(message = androidText(e.getMessageOrToString()))
                            return@forEach
                        } ?: run {
                            showError(message = androidText(R.string.multirt_runtime_import_failed_input_stream))
                            return@forEach
                        }
                        val fileName = com.russoviller.cryogenic.hud.hudUriName(this@MainActivity, uri) ?: "HUD"
                        //HUD em .zip: o .json + as imagens PNG dos botões
                        val text = if (com.russoviller.cryogenic.hud.HudImages.isZip(bytes)) {
                            val unpacked = runCatching { com.russoviller.cryogenic.hud.HudImages.unpack(scheme, bytes) }.getOrNull()
                            unpacked?.json ?: run {
                                showError(message = androidText(R.string.control_manage_import_failed_to_parse))
                                return@forEach
                            }
                        } else bytes.decodeToString()
                        val format = com.russoviller.cryogenic.hud.HudDetector.detect(text)
                        if (scheme == com.russoviller.cryogenic.hud.HudScheme.CRYOGENIC) {
                            when (format) {
                                com.russoviller.cryogenic.hud.HudFormat.FCL,
                                com.russoviller.cryogenic.hud.HudFormat.POJARUSH -> {
                                    mismatch(format, scheme)
                                    return@forEach
                                }
                                com.russoviller.cryogenic.hud.HudFormat.CRYOGENIC -> if (pojavOnly) {
                                    showError(
                                        title = androidText(R.string.cryo_hud_import_denied),
                                        message = androidText(R.string.cryo_hud_import_not_pojav)
                                    )
                                    return@forEach
                                }
                                else -> {}
                            }
                            val json = if (format == com.russoviller.cryogenic.hud.HudFormat.POJAV) {
                                try {
                                    com.russoviller.cryogenic.hud.PojavConverter.convert(text, fileName.substringBeforeLast('.'), screen)
                                        .also { converted = it }.json
                                } catch (e: Exception) {
                                    showError(message = buildAppendedText {
                                        append(R.string.cryo_hud_convert_failed)
                                        append("\n")
                                        append(e.getMessageOrToString())
                                    })
                                    return@forEach
                                }
                            } else text
                            ControlManager.importControl(
                                inputStream = json.byteInputStream(),
                                onSerializationError = {
                                    showError(
                                        message = buildAppendedText {
                                            append(R.string.control_manage_import_failed_to_parse)
                                            append("\n")
                                            append(it.getMessageOrToString())
                                        }
                                    )
                                },
                                catchedError = {
                                    showError(message = androidText(it.getMessageOrToString()))
                                },
                                onFinished = {
                                    done++
                                }
                            )
                        } else {
                            when (val r = com.russoviller.cryogenic.hud.HudStore.import(scheme, text, fileName, bedrock)) {
                                is com.russoviller.cryogenic.hud.HudStore.ImportResult.Ok -> done++
                                is com.russoviller.cryogenic.hud.HudStore.ImportResult.Mismatch -> mismatch(r.found, r.target)
                                is com.russoviller.cryogenic.hud.HudStore.ImportResult.Invalid -> showError(
                                    message = buildAppendedText {
                                        append(R.string.control_manage_import_failed_to_parse)
                                        append("\n")
                                        append(r.message)
                                    }
                                )
                            }
                        }
                    }
                    if (scheme == com.russoviller.cryogenic.hud.HudScheme.CRYOGENIC) ControlManager.refresh()
                    com.russoviller.cryogenic.hud.HudStore.refresh(scheme)
                    if (done > 0) {
                        val conv = converted
                        withContext(Dispatchers.Main) {
                            com.russoviller.cryogenic.utils.CryoToast.makeText(
                                this@MainActivity,
                                if (conv != null) getString(R.string.cryo_hud_converted, conv.buttons, conv.joysticks)
                                else getString(R.string.generic_done),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            )
        )
    }

    /**
     * 处理外部导入
     * @return 是否有导入任务正在进行中
     */
    private fun handleImportIfNeeded(intent: Intent?): Boolean {
        if (intent == null) return false

        val type = intent.getStringExtra(EXTRA_IMPORT_TYPE) ?: return false

        val importing = when (type) {
            IMPORT_TYPE_MODPACK -> handleModpackImport(intent)
            IMPORT_TYPE_CONTROLS -> handleControlsImport(intent)
            else -> false
        }

        intent.removeExtra(EXTRA_IMPORT_TYPE)
        return importing
    }

    /**
     * @return 是否已经触发了整合包导入程序
     */
    private fun handleModpackImport(intent: Intent): Boolean {
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_IMPORT_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_IMPORT_URI)
        }
        if (uri != null) {
            modpackImportViewModel.import(
                context = this@MainActivity,
                uri = uri,
                onStart = {
                    lifecycleScope.launch {
                        keepScreen(true)
                    }
                },
                onStop = {
                    lifecycleScope.launch {
                        keepScreen(false)
                    }
                }
            )
        }
        return uri != null
    }

    /**
     * @return 是否已经触发了控制布局导入程序
     */
    private fun handleControlsImport(intent: Intent): Boolean {
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_IMPORT_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_IMPORT_URI)
        }
        if (uri != null) {
            importControlFiles(listOf(uri))
        }
        return uri != null
    }

    override fun onPause() {
        super.onPause()
        com.russoviller.cryogenic.utils.logging.CryoJankMonitor.stop()
    }

    override fun onStart() {
        super.onStart()
        com.russoviller.cryogenic.ui.components.CryoTheme.inGame = false
        com.russoviller.cryogenic.live.LiveClient.connect(this)
        com.russoviller.cryogenic.live.LiveClient.setForeground(true)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        //Janela do Launcher em foco (inclusive com o jogo em janela flutuante/tela dividida):
        //as animações e o wallpaper animado voltam
        if (hasFocus) com.russoviller.cryogenic.ui.components.CryoTheme.inGame = false
    }

    override fun onResume() {
        super.onResume()
        //o jogo fechou sozinho (o Android encerrou o processo)? mostra o motivo e grava no latest_game.log
        com.russoviller.cryogenic.game.launch.GameExitReport.check(this)?.let { showGameKilledMessage(this, it) }
        //Registro de travadas da interface (launcher_jank.log, na pasta de logs)
        com.russoviller.cryogenic.utils.logging.CryoJankMonitor.start(
            PathManager.DIR_LAUNCHER_LOGS,
            com.russoviller.cryogenic.BuildConfig.VERSION_NAME
        )
        //De volta ao Launcher: as animações voltam
        com.russoviller.cryogenic.ui.components.CryoTheme.inGame = false
        ControlManager.checkDefaultAndRefresh(this@MainActivity)
        com.russoviller.cryogenic.hud.HudStore.init(this@MainActivity)
        com.russoviller.cryogenic.discord.CryoDiscordPresence.inLauncher(
            this,
            getString(R.string.cryo_discord_in_launcher),
            if (com.russoviller.cryogenic.ui.components.CryoIdleMode.active) getString(R.string.cryo_discord_state_idle)
            else com.russoviller.cryogenic.discord.CryoDiscordPresence.lastLauncherSection
                ?: getString(R.string.cryo_discord_state_home)
        )
    }

    override fun onStop() {
        super.onStop()
        com.russoviller.cryogenic.live.LiveClient.setForeground(false)
        com.russoviller.cryogenic.discord.CryoDiscordPresence.launcherStopped(isFinishing)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        //tela Gamepad aberta: botões do controle vão para o teste/captura
        if (com.russoviller.cryogenic.ui.control.gamepad.GamepadInputTap.dispatchKey(event)) return true
        if (isCaptureKey) {
            Logger.info(TAG, "Capture key event: $event")
            eventViewModel.sendEvent(EventViewModel.Event.Key.OnKeyDown(event))
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
