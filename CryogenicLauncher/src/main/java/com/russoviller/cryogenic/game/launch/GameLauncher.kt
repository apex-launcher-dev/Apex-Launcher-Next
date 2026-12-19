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

package com.russoviller.cryogenic.game.launch

import com.russoviller.cryogenic.game.media.MprisBridge
import com.russoviller.cryogenic.game.media.PhoneMedia
import android.content.Context
import android.os.Build
import android.os.Parcelable
import android.widget.Toast
import androidx.annotation.Keep
import androidx.compose.ui.unit.IntSize
import com.russoviller.cryogenic.BuildConfig
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.ZLApplication
import com.russoviller.cryogenic.bridge.LoggerBridge.appendInfo
import com.russoviller.cryogenic.bridge.LoggerBridge.appendTitle
import com.russoviller.cryogenic.bridge.ZLBridge
import com.russoviller.cryogenic.context.readAssetFile
import com.russoviller.cryogenic.game.account.Account
import com.russoviller.cryogenic.game.account.AccountType
import com.russoviller.cryogenic.game.account.offline.OfflineYggdrasilServer
import com.russoviller.cryogenic.game.addons.modloader.ModLoader
import com.russoviller.cryogenic.game.download.game.parseLibraryComponents
import com.russoviller.cryogenic.game.multirt.Runtime
import com.russoviller.cryogenic.game.multirt.RuntimesManager
import com.russoviller.cryogenic.game.plugin.Plugin
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_DRIVER_LIB
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.plugin.renderer.RendererPluginManager
import com.russoviller.cryogenic.game.renderer.ConfigurableRenderer
import com.russoviller.cryogenic.game.renderer.Renderers
import com.russoviller.cryogenic.game.renderer.mali.MaliRendererAdvisor
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.game.renderer.config.GlobalRendererConfigStore
import com.russoviller.cryogenic.game.renderer.config.VersionRendererConfigStore
import com.russoviller.cryogenic.game.renderer.config.removeStaleEntries
import com.russoviller.cryogenic.game.renderer.config.resolveRendererConfig
import com.russoviller.cryogenic.game.support.touch_controller.ControllerProxy
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.game.version.installed.VersionInfoParser
import com.russoviller.cryogenic.game.versioninfo.models.GameManifest
import com.russoviller.cryogenic.path.LibPath
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.utils.GSON
import com.russoviller.cryogenic.utils.device.Architecture
import com.russoviller.cryogenic.utils.file.child
import com.russoviller.cryogenic.utils.file.ensureDirectorySilently
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.utils.string.isEqualTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext

private const val TAG = "GameLauncher"

@Keep
@Parcelize
class LaunchConfig(
    val version: Version,
    val account: Account,
): Parcelable

class GameLauncher(
    private val activity: Context,
    config: LaunchConfig,
    onExit: (code: Int, isSignal: Boolean) -> Unit,
    openPath: (folder: File) -> Unit,
    /** Versão Secundária (janela flutuante): RAM fixa e sem serviços que só podem existir uma vez no aparelho */
    private val secondaryRamMb: Int? = null
) : Launcher(onExit, openPath) {
    private val isSecondary get() = secondaryRamMb != null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var gameManifest: GameManifest
    private var jnaDir: File? = null
    private var configuredRendererEnv: Map<String, String>? = null
    /** 本次启动是否经由 SimpleFPEWrapper 兼容层加载渲染器 */
    private var sfpewEnabled = false
    private val offlineServer = OfflineYggdrasilServer(0)
    private var capeProxy: com.russoviller.cryogenic.game.account.cape.CapeYggdrasilProxy? = null

    private val version = config.version
    private val usingAccount = if (version.offlineAccountLogin) {
        //使用临时离线账号启动游戏
        config.account.copy(
            accountType = AccountType.LOCAL.tag
        )
    } else {
        config.account
    }

    override fun exit() {
        offlineServer.stop()
        capeProxy?.stop()
        capeProxy = null
    }

    override suspend fun launch(screenSize: IntSize): Int {
        if (!Renderers.isCurrentRendererValid()) {
            Renderers.setCurrentRenderer(version.getRenderer())
        }
        configuredRendererEnv = withContext(Dispatchers.IO) {
            val renderer = Renderers.getCurrentRenderer()
            if (renderer is ConfigurableRenderer) {
                val rendererId = renderer.getUniqueIdentifier()
                GlobalRendererConfigStore.migrateLegacy(rendererId, renderer.legacyConfigKeys)
                GlobalRendererConfigStore.removeStaleEntries(rendererId, renderer.configSpec)
                val versionStore = if (version.getVersionConfig().renderer == rendererId) {
                    VersionRendererConfigStore(version.getVersionPath(), Renderers.getLegacyRendererIds())
                        .apply { removeStaleEntries(rendererId, renderer.configSpec) }
                } else null
                val config = resolveRendererConfig(rendererId, renderer.configSpec, versionStore)
                sfpewEnabled = config.sfpewLayerEnabled == true && !version.fpeEmulatorModDetected &&
                        File(getSfpewLibraryPath()).isFile
                renderer.getConfiguredEnv(config)
            } else {
                sfpewEnabled = false
                null
            }
        }

        val manifest = GSON.fromJson(File(version.getVersionPath(), "${version.getVersionName()}.json").readText(), GameManifest::class.java)
        val clientJar = manifest.inheritsFrom?.let { inheritsFrom ->
            //FIXME: 依赖的是一个原版ID的版本，但这个版本可能是用户自行安装的，只是版本名称与ID一致，不保证客户端真的是对应版本
            version.getInheritedClientJar(inheritsFrom)
        } ?: version.getClientJar()

        gameManifest = version.launchManifest?.let { json ->
            runCatching {
                GSON.fromJson(json, GameManifest::class.java)
            }.onFailure {
                Logger.warning(TAG, "Failed to parse the carried launch manifest", it)
            }.getOrNull()
        } ?: VersionInfoParser(version)
            .setManifest(manifest)
            .setInheriting()
            .build()

        //jna
        jnaDir = gameManifest.libraries?.find { library ->
            library.name.startsWith("net.java.dev.jna:jna:")
        }?.let { library ->
            parseLibraryComponents(library.name).version
        }?.let { jnaVersion ->
            //26.4+: a Mojang publica a própria build ("5.19.1-mojang"); os nativos do Android são os da versão base
            File(LibPath.JNA, jnaVersion).takeIf { it.exists() }
                ?: File(LibPath.JNA, jnaVersion.substringBefore('-'))
        }?.takeIf { it.exists() }

        CallbackBridge.nativeSetUseInputStackQueue(gameManifest.arguments != null)

        val customArgs = version.getJvmArgs().takeIf { it.isNotBlank() } ?: AllSettings.jvmArgs.getValue()
        val javaRuntime = getRuntime()

        printLauncherInfo(
            javaArguments = customArgs.takeIf { it.isNotEmpty() } ?: "NONE",
            javaRuntime = javaRuntime,
        )

        initLwjglComponent(activity, detectLwjglVersion(gameManifest))

        return launchGame(
            screenSize = screenSize,
            clientJar = clientJar,
            javaRuntime = javaRuntime,
            customArgs = customArgs,
        )
    }

    override fun MutableMap<String, String>.putJavaArgs() {
        val versionInfo = version.getVersionInfo()
        //Fix Forge 1.7.2
        val is172 = (versionInfo?.minecraftVersion ?: "0.0").isEqualTo("1.7.2")
        if (is172 && versionInfo?.hasLoader(ModLoader.FORGE) == true) {
            Logger.debug(TAG, "Is Forge 1.7.2, use the patched sorting method.")
            put("sort.patch", "true")
        }

        //Jna
        jnaDir?.let { dir ->
            val dirPath = dir.absolutePath
            put("jna.boot.library.path", dirPath) //覆盖父类添加的jna路径
        }
    }

    override fun chdir(): String {
        return version.getGameDir().absolutePath
    }

    override fun getMinecraftPath(): String = version.getGameHome()

    override fun getLogFile(): File = version.getLatestLog()

    private val cpuAffinityPlan by lazy {
        //Versão Secundária: sem fixar núcleos (os dois jogos disputariam o mesmo núcleo forte)
        if (isSecondary) return@lazy com.russoviller.cryogenic.game.cpu.CpuAffinityPlan(
            com.russoviller.cryogenic.game.cpu.CpuAffinityMode.OFF, emptyList(), emptyList(), "secondary version"
        )
        runCatching {
            com.russoviller.cryogenic.game.cpu.CpuAffinity.plan(
                AllSettings.cpuAffinityMode.getValue(),
                com.russoviller.cryogenic.game.cpu.CpuAffinity.readCoreScores()
            )
        }.getOrElse {
            com.russoviller.cryogenic.game.cpu.CpuAffinityPlan(
                com.russoviller.cryogenic.game.cpu.CpuAffinityMode.OFF, emptyList(), emptyList(), "error: ${it.message}"
            )
        }
    }

    override fun activeProcessorCount(): Int {
        val plan = cpuAffinityPlan
        return if (plan.active) plan.gameCores.size else super.activeProcessorCount()
    }

    override fun initEnv(screenSize: IntSize): MutableMap<String, String> {
        val envMap = super.initEnv(screenSize)

        val selectedDriver = DriverPluginManager.getDriver(version.getDriver())
        envMap["DRIVER_PATH"] = selectedDriver.effectiveSearchPath(PathManager.DIR_NATIVE_LIB)
        envMap["DRIVER_LIB"] = selectedDriver.libraryName.ifBlank { DEFAULT_DRIVER_LIB }
        envMap["DRIVER_GPU"] = selectedDriver.gpu.id
        val preferSystemDriver = AllSettings.zinkPreferSystemDriver.getValue()
        if (selectedDriver.libraryName.isNotBlank() && (!selectedDriver.isLauncher || selectedDriver.isPanvk)) {
            envMap["CUSTOM_VULKAN_DRIVER_LIB"] = selectedDriver.libraryName
        }
        if (selectedDriver.isPanvk && !preferSystemDriver) {
            envMap["PAN_I_WANT_A_BROKEN_VULKAN_DRIVER"] = "1"
        }
        envMap["POJAV_ZINK_PREFER_SYSTEM_DRIVER"] = if (preferSystemDriver) "1" else "0"

        checkAndUsedJSPH(envMap, runtime)
        version.getVersionInfo()?.loaderInfos?.forEach { info ->
            info.getLoaderEnvKey()?.let { loaderKey ->
                envMap[loaderKey] = "1"
            }
        }
        if (Renderers.isCurrentRendererValid()) {
            setRendererEnv(envMap, configuredRendererEnv, sfpewEnabled, version)
        }
        envMap["CRYOGENIC_VERSION_CODE"] = BuildConfig.VERSION_CODE.toString()

        //Núcleos de alto desempenho: libpojavexec aplica a afinidade antes de criar a JVM
        val plan = cpuAffinityPlan
        if (AllSettings.cpuAffinityMode.getValue() != com.russoviller.cryogenic.game.cpu.CpuAffinityMode.OFF) {
            appendInfo("CPU affinity: ${AllSettings.cpuAffinityMode.getValue().name} -> ${plan.description}")
        }
        envMap.putAll(plan.env())

        //barramento de mídia: mods que leem a música atual (MPRIS) passam a ver o Spotify/YouTube do celular
        if (!isSecondary && !envMap.containsKey("DBUS_SESSION_BUS_ADDRESS")) {
            MprisBridge.start(activity)?.let { envMap["DBUS_SESSION_BUS_ADDRESS"] = it }
        }
        if (!isSecondary && version.mediaModDetected && !PhoneMedia.hasAccess(activity)) {
            mainHandler.post {
                com.russoviller.cryogenic.utils.CryoToast.makeText(activity, R.string.cryo_phone_media_toast, Toast.LENGTH_LONG).show()
            }
        }

        //lwjgl3ify 实例：注入 XDG 数据目录兜底，避免其向不存在的 ~/.local/share
        //写桌面快捷方式时抛出异常杀死 RFB 主线程，导致游戏静默退出
        if (File(version.getGameDir(), "config/lwjgl3ify.cfg").isFile()) {
            val xdgDataHome = File(version.getGameDir(), ".local/share")
            if (!xdgDataHome.isDirectory) xdgDataHome.mkdirs()
            envMap["XDG_DATA_HOME"] = xdgDataHome.absolutePath
        }
        return envMap
    }

    override fun dlopenEngine() {
        super.dlopenEngine()
        appendTitle("DLOPEN Renderer")

        //声音引擎加载后，dlopen渲染器的库
        RendererPluginManager.selectedRendererPlugin?.let { renderer ->
            val libs by renderer.getDlopenLibrary()
            libs.forEach { libPath ->
                ZLBridge.dlopen(libPath)
            }
        }

        val rendererLib = getRendererLibrary() ?: return
        if (!ZLBridge.dlopen(rendererLib) && !ZLBridge.dlopen(findInLdLibPath(rendererLib))) {
            Logger.error(TAG, "Failed to load renderer $rendererLib")
        }
    }

    override fun progressFinalUserArgs(args: MutableList<String>, ramAllocation: Int) {
        super.progressFinalUserArgs(args, secondaryRamMb ?: version.getRamAllocation(activity))
        if (Renderers.isCurrentRendererValid()) {
            val glLibrary = if (sfpewEnabled) getSfpewLibraryPath() else getRendererLibrary()
            args.add("-Dorg.lwjgl.opengl.libname=$glLibrary")
        }
        //Mods do Launcher: argumentos extras da JVM (cmod.json "jvmArgs")
        runCatching { args.addAll(com.russoviller.cryogenic.cmod.CmodGameHost.extraJvmArgs(version.getGameDir())) }
        //API 4: ponte do lado cliente dos CryoMods (CryoBridge dentro do Minecraft)
        if (!isSecondary) runCatching { args.addAll(com.russoviller.cryogenic.cmod.CmodClientBridge.jvmArgs()) }
    }

    private suspend fun launchGame(
        screenSize: IntSize,
        clientJar: File,
        javaRuntime: String,
        customArgs: String
    ): Int {
        val runtime = RuntimesManager.forceReload(javaRuntime)

        val gameDirPath = version.getGameDir()

        //API 4: prepara a ponte dos CryoMods com lado cliente (config, mapeamentos, socket local)
        if (!isSecondary) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.russoviller.cryogenic.cmod.CmodClientBridge.prepare(version, com.russoviller.cryogenic.game.path.getGameHome())
        }

        disableSplash(gameDirPath)

        //26.3+: shader OIT que GPUs Mali recusam (S0015) -> pacote local com índices constantes
        //nunca pode impedir o jogo de abrir
        if (runCatching { ShaderCompatFix.apply(gameDirPath, clientJar) }.getOrDefault(false)) {
            appendInfo("Shader fix: resource pack ${ShaderCompatFix.PACK_NAME} enabled (OIT shader with constant output indices)")
        }

        if (version.getVersionInfo()?.hasLoader(ModLoader.NEOFORGE) == true) {
            // 关闭NeoForge 12早期加载屏动画
            disableFmlEarlyWindow(gameDirPath)
        }

        //初始化运行环境
        this.runtime = runtime
        //java.security: o Java 24+ (Internal-25) não inicia sem ele ("Error loading java.security file").
        //Runtime interno sem o arquivo: restaura as configurações do APK antes de abrir o jogo
        if (!RuntimesManager.hasSecurityConfig(runtime.name)) {
            val restored = runCatching { RuntimesManager.repairRuntimeConfig(activity, runtime.name) }
                .onFailure { appendInfo("Java security config: repair failed (${it.message})") }
                .getOrDefault(0)
            appendInfo(
                if (RuntimesManager.hasSecurityConfig(runtime.name)) "Java security config: restored $restored file(s) into ${runtime.name}"
                else "Java security config: MISSING in ${runtime.name} (reinstall this Java runtime)"
            )
        }
        //javax.sound (mods que tocam áudio por Clip/SourceDataLine) depende do libjsound no runtime
        runCatching { RuntimesManager.ensureJsound(runtime) }
            .onSuccess { if (it) appendInfo("Java Sound: libjsound.so installed into runtime ${runtime.name}") }
            .onFailure { appendInfo("Java Sound: failed to install libjsound.so (${it.message})") }
        val lwjglMinJava = lwjglMinimumJava(lwjglVersion)
        if (runtime.javaVersion in 1 until lwjglMinJava) {
            appendInfo("LWJGL: LWJGL ${lwjglVersionDir(lwjglVersion)} requires Java $lwjglMinJava or newer, but the selected runtime is Java ${runtime.javaVersion}")
        }
        val launchArgs = LaunchArgs(
            runtimeLibraryPath = getRuntimeLibraryPath(),
            account = usingAccount,
            offlineServer = offlineServer,
            gameDirPath = gameDirPath,
            version = version,
            clientJar = clientJar,
            gameManifest = gameManifest,
            lwjglVersion = lwjglVersion,
            runtime = runtime,
            readAssetsFile = { path -> activity.readAssetFile(path) },
            getCacioJavaArgs = { isJava8 ->
                getCacioJavaArgs(screenSize, isJava8)
            },
            onCapeProxyStarted = { proxy -> capeProxy = proxy }
        ).getAllArgs().let { args ->
            //Mods do Launcher: argumentos extras do Minecraft (cmod.json "gameArgs")
            args + runCatching { com.russoviller.cryogenic.cmod.CmodGameHost.extraGameArgs(gameDirPath) }.getOrDefault(emptyList())
        }

        tryStartTouchProxy()

        return launchJvm(
            context = activity,
            jvmArgs = launchArgs,
            userHome = version.getGameHome(),
            userArgs = customArgs,
            screenSize = screenSize
        )
    }

    override fun getRuntimeLibraryPath(): String {
        val parent = super.getRuntimeLibraryPath()
        return jnaDir?.absolutePath?.let { dirPath ->
            "$parent:$dirPath"
        } ?: parent
    }

    private fun tryStartTouchProxy() {
        //o soquete do TouchController tem nome fixo: só o jogo principal pode abrir
        if (version.enableTouchProxy && !isSecondary) {
            ControllerProxy.startProxy(
                context = activity,
                vibrateDuration = version.getTouchVibrateDuration(),
                vibrateKind = version.getTouchVibrateKind(),
            )
        }
    }

    private fun printLauncherInfo(
        javaArguments: String,
        javaRuntime: String,
    ) {
        var mcInfo = version.getVersionName()
        version.getVersionInfo()?.let { info -> mcInfo = info.getInfoString() }
        val renderer = Renderers.getCurrentRenderer()

        appendTitle("Launch Minecraft")
        appendInfo("Launcher version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendInfo("Architecture: ${Architecture.archAsString(ZLApplication.DEVICE_ARCHITECTURE)}")
        appendInfo("Device model: ${Build.MANUFACTURER}, ${Build.MODEL}")
        appendInfo("API version: ${Build.VERSION.SDK_INT}")
        appendInfo("Renderer: ${renderer.getRendererName()}")
        renderer.getRendererSummary()?.let { summary ->
            appendInfo("Renderer Summary: $summary")
        }
        appendInfo("Selected Minecraft version: ${version.getVersionName()}")
        appendInfo("Minecraft Info: $mcInfo")
        appendInfo("Game Path: ${version.getGameDir().absolutePath} (Isolation: ${version.isIsolation()})")
        appendInfo("Custom Java arguments: $javaArguments")
        appendInfo("Java Runtime: $javaRuntime")
        appendInfo("Account: ${usingAccount.username} (${usingAccount.accountType})")
    }

    /**
     * 获取Java运行环境名称，
     * 如果版本独立设置了运行环境，则直接选定它；
     * 如果版本未设置，则根据全局设置或自动选择
     */
    private fun getRuntime(): String = ensureCompatibleRuntime(pickRuntime())

    /**
     * Java que nunca abre esta versão vira um compatível (se estiver instalado):
     * - Java abaixo do que a versão pede (ex.: Java 8 na 1.21.11) não carrega as classes do jogo;
     * - LaunchWrapper (Forge/OptiFine/LiteLoader até a 1.12.2) só roda no Java 8
     *   (no 9+ fecha com "AppClassLoader cannot be cast to URLClassLoader").
     */
    private fun ensureCompatibleRuntime(name: String): String {
        val current = runCatching { RuntimesManager.loadRuntime(name).javaVersion }.getOrDefault(0)
        if (current <= 0) return name
        val required = gameManifest.javaVersion?.majorVersion ?: 0
        if (gameManifest.mainClass == "net.minecraft.launchwrapper.Launch" && current > 8) {
            val java8 = RuntimesManager.getRuntimes().firstOrNull { it.javaVersion == 8 }?.name
            if (java8 != null) {
                appendInfo("Java: LaunchWrapper only runs on Java 8, using $java8 instead of $name")
                return java8
            }
            appendInfo("Java: LaunchWrapper only runs on Java 8, but no Java 8 runtime is installed")
            return name
        }
        if (required > 0 && current < required) {
            val fixed = RuntimesManager.getNearestJreName(required)
            if (fixed != null) {
                appendInfo("Java: this version needs Java $required or newer, using $fixed instead of $name (Java $current)")
                return fixed
            }
            appendInfo("Java: this version needs Java $required or newer, but the newest installed runtime is older")
        }
        return name
    }

    private fun pickRuntime(): String {
        val versionRuntime = version.getJavaRuntime().takeIf { it.isNotEmpty() } ?: ""
        if (versionRuntime.isNotEmpty()) return versionRuntime

        val runtime = AllSettings.javaRuntime.getValue()
        val pickedRuntime = RuntimesManager.loadRuntime(runtime)

        if (AllSettings.autoPickJavaRuntime.getValue()) {
            val loaderInfo = version.getVersionInfo()?.primaryLoader
            //开启了自动选择，根据游戏需求的版本做选择
            val targetJavaVersion = when (loaderInfo?.loader) {
                ModLoader.BABRIC -> 17 //Babric 推荐使用 17
                else -> gameManifest.javaVersion?.majorVersion ?: 8
            }
            if (pickedRuntime.javaVersion == 0 || pickedRuntime.javaVersion < targetJavaVersion) {
                val runtime0 = RuntimesManager.getNearestJreName(targetJavaVersion)
                if (runtime0 != null) {
                    return runtime0
                } else {
                    mainHandler.post {
                        com.russoviller.cryogenic.utils.CryoToast.makeText(activity, activity.getString(R.string.game_auto_pick_runtime_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        return runtime
    }

    /**
     * 禁用Forge的启动屏幕
     * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/a6f3fc0/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/Tools.java#L372-L391)
     */
    private fun disableSplash(dir: File) {
        File(dir, "config").let { configDir ->
            if (configDir.ensureDirectorySilently()) {
                val forgeSplashFile = configDir.child("splash.properties")
                runCatching {
                    var forgeSplashContent = "enabled=true"
                    if (forgeSplashFile.exists()) {
                        forgeSplashContent = forgeSplashFile.readText()
                    }
                    if (forgeSplashContent.contains("enabled=true")) {
                        forgeSplashFile.writeText(
                            forgeSplashContent.replace("enabled=true", "enabled=false")
                        )
                    }
                }.onFailure {
                    Logger.warning(TAG, "Could not disable Forge 1.12.2 and below splash screen!", it)
                }
            } else {
                Logger.warning(TAG, "Failed to create the configuration directory")
            }
        }
    }

    /**
     * 关闭 FML 的早期加载屏
     *
     * NeoForge 12（MC 26.3+）移除了 -Dfml.earlyprogresswindow 属性通道，仅读取 config/fml.toml
     * 早期加载屏的渲染会在启动扫描期反复分配 gralloc 缓冲，与启动器 UI 互相阻塞导致界面冻结直至无响应，
     * 写入 earlyWindowControl = false 关闭
     */
    private fun disableFmlEarlyWindow(dir: File) {
        File(dir, "config").let { configDir ->
            if (configDir.ensureDirectorySilently()) {
                val fmlToml = configDir.child("fml.toml")
                val disabledLine = "earlyWindowControl = false"
                runCatching {
                    if (!fmlToml.isFile) {
                        fmlToml.writeText("$disabledLine\n")
                        return@runCatching
                    }

                    val lines = fmlToml.readLines()
                    val keyLine = lines.find { it.trim().startsWith("earlyWindowControl") }
                    if (keyLine == null) {
                        fmlToml.writeText(
                            lines.joinToString(separator = "\n", prefix = "$disabledLine\n", postfix = "\n")
                        )
                    } else {
                        // 值可能带引号或行尾注释，取值前先截断
                        val value = keyLine.substringAfter('=').substringBefore('#').trim().trim('"', '\'')
                        if (value.equals("true", ignoreCase = true)) {
                            // 仅改写该行的值，行内其余内容保留
                            val fixedLine = keyLine.replaceFirst(Regex("true", RegexOption.IGNORE_CASE), "false")
                            fmlToml.writeText(
                                lines.joinToString(separator = "\n", postfix = "\n") { line ->
                                    if (line == keyLine) fixedLine else line
                                }
                            )
                        }
                    }
                }.onFailure {
                    Logger.warning(TAG, "Could not disable FML early loading screen!", it)
                }
            } else {
                Logger.warning(TAG, "Failed to create the configuration directory")
            }
        }
    }
}

private fun checkAndUsedJSPH(envMap: MutableMap<String, String>, runtime: Runtime) {
    if (runtime.javaVersion < 11) return //onUseJSPH
    val dir = File(PathManager.DIR_NATIVE_LIB).takeIf { it.isDirectory } ?: return
    val jsphHome = if (runtime.javaVersion == 17) "libjsph17" else "libjsph21"
    dir.listFiles { _, name -> name.startsWith(jsphHome) }?.takeIf { it.isNotEmpty() }?.let {
        val libName = "${PathManager.DIR_NATIVE_LIB}/$jsphHome.so"
        envMap["JSP"] = libName
    }
}

private fun setRendererEnv(
    envMap: MutableMap<String, String>,
    configuredRendererEnv: Map<String, String>?,
    sfpewEnabled: Boolean,
    version: Version
) {
    val renderer = Renderers.getCurrentRenderer()
    val rendererId = renderer.getRendererId()

    // SDL 环境变量
    envMap["SDL_OPENGL_LIBRARY"] = rendererId

    if (rendererId.startsWith("opengles2")) {
        envMap["LIBGL_ES"] = "2"
        envMap["LIBGL_MIPMAP"] = "3"
        envMap["LIBGL_NOERROR"] = "1"
        envMap["LIBGL_NOINTOVLHACK"] = "1"
        envMap["LIBGL_NORMALIZE"] = "1"
    }

    if (renderer is ConfigurableRenderer) {
        envMap += checkNotNull(configuredRendererEnv) { "Renderer configuration has not been prepared" }
    } else {
        envMap += renderer.getRendererEnv().value
    }

    renderer.getRendererEGL()?.let { eglName ->
        envMap["POJAVEXEC_EGL"] = eglName

        val eglPath = if (eglName.startsWith("/")) {
            // 路径不存在时不设置，交给 SDL 按自身默认解析
            eglName
        } else {
            // eglName 已是绝对路径时直接使用，仅裸名拼接库目录
            val nativeLibPath = if (renderer is Plugin) {
                renderer.getNativeLibPath()
            } else {
                PathManager.DIR_NATIVE_LIB
            }
            "$nativeLibPath/$eglName"
        }
        if (eglPath.isNotEmpty() && File(eglPath).isFile()) {
            envMap["SDL_EGL_LIBRARY"] = eglPath
        }
    }

    envMap["POJAV_RENDERER"] = rendererId

    if (sfpewEnabled) {
        //SimpleFPEWrapper 包装渲染器的 EGL / OpenGL，补上固定管线
        envMap["SFPEW_LAYER"] = "1"
        envMap["SFPEW_EGL"] = envMap["SDL_EGL_LIBRARY"]
            ?: envMap["POJAVEXEC_EGL"]
            ?: "libEGL.so"
        val sfpewLibraryPath = getSfpewLibraryPath()
        envMap["SDL_OPENGL_LIBRARY"] = sfpewLibraryPath
        envMap["SDL_EGL_LIBRARY"] = sfpewLibraryPath
    }

    if (RendererPluginManager.selectedRendererPlugin != null) return

    if (!renderer.mesaBased) {
        envMap["MESA_LOADER_DRIVER_OVERRIDE"] = "zink"
        envMap["MESA_GLSL_CACHE_DIR"] = PathManager.DIR_CACHE.absolutePath
        envMap["MESA_GL_VERSION_OVERRIDE"] = "4.6"
        envMap["MESA_GLSL_VERSION_OVERRIDE"] = "460"
        envMap["force_glsl_extensions_warn"] = "true"
        envMap["allow_higher_compat_version"] = "true"
        envMap["allow_glsl_extension_directive_midshader"] = "true"
        envMap["LIB_MESA_NAME"] = getRendererLibrary() ?: "null"
    }

    runCatching {
        val gpuInfo = GpuDetector.detectGpu()
        val selectedDriver = DriverPluginManager.getDriver(version.getDriver())
        Logger.info(
            TAG,
            "Launch GPU profile: ${gpuInfo.vendor.displayName} (${gpuInfo.rendererRaw}, Mali=${gpuInfo.maliGeneration}, PanVK=${selectedDriver.isPanvk})"
        )
        applyMaliLaunchEnv(
            envMap = envMap,
            needsZinkOverride = !renderer.mesaBased,
            gpuInfo = gpuInfo,
            cacheDirPath = PathManager.DIR_CACHE.absolutePath,
            autoOptimize = AllSettings.maliAutoOptimize.getValue(),
            preferSystemDriver = AllSettings.zinkPreferSystemDriver.getValue(),
            hasCustomPanvkDriver = selectedDriver.isPanvk,
            panvkNoMediump = AllSettings.panvkDisableMediump.getValue(),
            panvkForceIdvs = AllSettings.panvkForceIdvs.getValue(),
            panvkDisableWsiAfbc = AllSettings.panvkDisableWsiAfbc.getValue(),
            zinkLazyDescriptors = AllSettings.zinkLazyDescriptors.getValue(),
        )
    }

    if (!envMap.containsKey("LIBGL_ES")) {
        val glesMajor = getDetectedVersion()
        Logger.info(TAG, "GLES version detected: $glesMajor")

        envMap["LIBGL_ES"] = if (glesMajor < 3) {
            //fallback to 2 since it's the minimum for the entire app
            "2"
        } else if (rendererId.startsWith("opengles")) {
            rendererId.replace("opengles", "").replace("_5", "")
        } else {
            // TODO if can: other backends such as Vulkan.
            // Sure, they should provide GLES 3 support.
            "3"
        }
    }
}

/** SimpleFPEWrapper 原生库的绝对路径 */
private fun getSfpewLibraryPath(): String = "${PathManager.DIR_NATIVE_LIB}/libSimpleFPEWrapper.so"

internal fun applyMaliLaunchEnv(
    envMap: MutableMap<String, String>,
    needsZinkOverride: Boolean,
    gpuInfo: GpuInfo,
    cacheDirPath: String,
    autoOptimize: Boolean,
    preferSystemDriver: Boolean = true,
    hasCustomPanvkDriver: Boolean = false,
    panvkNoMediump: Boolean = false,
    panvkForceIdvs: Boolean = false,
    panvkDisableWsiAfbc: Boolean = false,
    zinkLazyDescriptors: Boolean = false,
) {
    if (!gpuInfo.isMali || !autoOptimize) return
    val useCustomPanvk = hasCustomPanvkDriver && !preferSystemDriver
    if (needsZinkOverride) {
        envMap.putAll(
            MaliRendererAdvisor.zinkEnvForMali(
                gpuInfo = gpuInfo,
                cacheDirPath = cacheDirPath,
                useCustomPanvkDriver = useCustomPanvk,
                panvkNoMediump = panvkNoMediump,
                panvkForceIdvs = panvkForceIdvs,
                panvkDisableWsiAfbc = panvkDisableWsiAfbc,
                zinkLazyDescriptors = zinkLazyDescriptors,
            )
        )
    } else if (useCustomPanvk) {
        envMap.putAll(
            MaliRendererAdvisor.panvkEnvForMali(
                gpuInfo = gpuInfo,
                cacheDirPath = cacheDirPath,
                panvkNoMediump = panvkNoMediump,
                panvkForceIdvs = panvkForceIdvs,
                panvkDisableWsiAfbc = panvkDisableWsiAfbc,
            )
        )
    }
}

private fun getRendererLibrary(): String? {
    return if (!Renderers.isCurrentRendererValid()) null
    else Renderers.getCurrentRenderer().getRendererLibrary()
}

/**
 * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/98947f2/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/JREUtils.java#L505-L516)
 */
private fun hasExtension(extensions: String, name: String): Boolean {
    var start = extensions.indexOf(name)
    while (start >= 0) {
        // check that we didn't find a prefix of a longer extension name
        val end = start + name.length
        if (end == extensions.length || extensions[end] == ' ') {
            return true
        }
        start = extensions.indexOf(name, end)
    }
    return false
}

private const val EGL_OPENGL_ES_BIT: Int = 0x0001
private const val EGL_OPENGL_ES2_BIT: Int = 0x0004
private const val EGL_OPENGL_ES3_BIT_KHR: Int = 0x0040

private fun getDetectedVersion(): Int {
    val egl = EGLContext.getEGL() as EGL10
    val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
    val numConfigs = IntArray(1)
    if (egl.eglInitialize(display, null)) {
        try {
            val checkES3: Boolean = hasExtension(egl.eglQueryString(display, EGL10.EGL_EXTENSIONS), "EGL_KHR_create_context")
            if (egl.eglGetConfigs(display, null, 0, numConfigs)) {
                val configs = arrayOfNulls<EGLConfig>(
                    numConfigs[0]
                )
                if (egl.eglGetConfigs(display, configs, numConfigs[0], numConfigs)) {
                    var highestEsVersion = 0
                    val value = IntArray(1)
                    for (i in 0..<numConfigs[0]) {
                        if (egl.eglGetConfigAttrib(
                                display, configs[i],
                                EGL10.EGL_RENDERABLE_TYPE, value
                            )
                        ) {
                            if (checkES3 && ((value[0] and EGL_OPENGL_ES3_BIT_KHR) == EGL_OPENGL_ES3_BIT_KHR)) {
                                if (highestEsVersion < 3) highestEsVersion = 3
                            } else if ((value[0] and EGL_OPENGL_ES2_BIT) == EGL_OPENGL_ES2_BIT) {
                                if (highestEsVersion < 2) highestEsVersion = 2
                            } else if ((value[0] and EGL_OPENGL_ES_BIT) == EGL_OPENGL_ES_BIT) {
                                if (highestEsVersion < 1) highestEsVersion = 1
                            }
                        } else {
                            Logger.warning(TAG,
                                ("Getting config attribute with "
                                        + "EGL10#eglGetConfigAttrib failed "
                                        + "(" + i + "/" + numConfigs[0] + "): "
                                        + egl.eglGetError())
                            )
                        }
                    }
                    return highestEsVersion
                } else {
                    Logger.error(TAG,
                        "Getting configs with EGL10#eglGetConfigs failed: "
                                + egl.eglGetError()
                    )
                    return -1
                }
            } else {
                Logger.error(TAG,
                    "Getting number of configs with EGL10#eglGetConfigs failed: "
                            + egl.eglGetError()
                )
                return -2
            }
        } finally {
            egl.eglTerminate(display)
        }
    } else {
        Logger.error(TAG, "Couldn't initialize EGL.")
        return -3
    }
}
