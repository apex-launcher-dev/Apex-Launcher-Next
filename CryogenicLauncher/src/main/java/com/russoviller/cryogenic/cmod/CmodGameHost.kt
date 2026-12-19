package com.russoviller.cryogenic.cmod

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.mutableIntStateOf
import com.russoviller.cryogenic.cmod.api.CryoGameWindow
import com.russoviller.cryogenic.cmod.api.CryoWidget
import com.russoviller.cryogenic.cmod.api.CryoWindowOptions
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import com.russoviller.cryogenic.BuildConfig
import com.russoviller.cryogenic.bridge.GameLogHub
import com.russoviller.cryogenic.bridge.LoggerBridge
import com.russoviller.cryogenic.cmod.api.CryoGameApi
import com.russoviller.cryogenic.cmod.api.CryoGameLogListener
import com.russoviller.cryogenic.cmod.api.CryoGameMod
import com.russoviller.cryogenic.cmod.api.CryoKeys
import com.russoviller.cryogenic.cmod.api.CryoModApi
import com.russoviller.cryogenic.cmod.api.CryoModPrefs
import com.russoviller.cryogenic.cmod.api.CryoModTask
import com.russoviller.cryogenic.cmod.api.CryoModUi
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.utils.logging.Logger
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Lado do jogo dos Mods do Launcher ("gameMain" no cmod.json). Roda no processo do jogo
 * (VMActivity): camada por cima do jogo, teclas/mouse/chat via CallbackBridge e linhas do log.
 * Também junta os "jvmArgs"/"gameArgs" dos mods ativos para o GameLauncher.
 */
object CmodGameHost {
    private const val TAG = "CryoMods/Game"
    private val main = Handler(Looper.getMainLooper())
    private val background = Executors.newCachedThreadPool { r -> Thread(r, "CryoGameMod").apply { isDaemon = true } }
    private val mods = LinkedHashMap<String, GameApi>()
    private var overlay: FrameLayout? = null
    /** Mods com lado do jogo que não conseguiram iniciar (id -> erro), para o painel. */
    private val failed = LinkedHashMap<String, Pair<CmodInfo, String>>()
    private var session: Session? = null

    private class Session(val activity: Activity, val versionName: String, val minecraftVersion: String, val gameDir: File?)

    /** Muda sempre que algo do painel de CryoMods do jogo muda (o Compose relê). */
    val panelVersion = mutableIntStateOf(0)

    internal fun bump() {
        if (Looper.myLooper() == Looper.getMainLooper()) panelVersion.intValue++ else main.post { panelVersion.intValue++ }
    }

    private val ID_RE = Regex("[A-Za-z0-9_.-]{1,64}")

    /** Mods ativos e instalados, na ordem das dependências. */
    private fun enabledInfos(): List<CmodInfo> = runCatching {
        val wanted = AllSettings.cryoEnabledMods.getValue().toSet()
        CmodPaths.order(CmodPaths.readInstalled().map { it.first }, wanted).first
            .filter { it.apiVersion <= CryoModApi.API_VERSION }
    }.getOrElse { emptyList() }

    /** Argumentos extras da JVM pedidos pelos mods ativos. */
    fun extraJvmArgs(gameDir: File?): List<String> = enabledInfos().flatMap { info ->
        info.jvmArgs.map { CmodPaths.expand(it, info.id, gameDir) }
    }.also { if (it.isNotEmpty()) LoggerBridge.appendInfo("CryoMods: JVM args ${it.joinToString(" ")}") }

    /** Argumentos extras do Minecraft pedidos pelos mods ativos. */
    fun extraGameArgs(gameDir: File?): List<String> = enabledInfos().flatMap { info ->
        info.gameArgs.map { CmodPaths.expand(it, info.id, gameDir) }
    }

    /** Carrega o lado do jogo dos mods ativos. Thread principal, no onCreate da tela do jogo. */
    fun start(activity: Activity, versionName: String, minecraftVersion: String, gameDir: File?) {
        if (mods.isNotEmpty()) return
        val infos = enabledInfos().filter { it.hasGameSide }
        //API 4: mods só com lado cliente também precisam da camada (desenho do CryoCanvas)
        val hasClient = enabledInfos().any { it.hasClientSide }
        //API 4: skins do menu (menu/menu.json) mudam o Cryo-Mode sozinhas, sem código
        val hasMenu = enabledInfos().any { it.hasMenu }
        if (infos.isEmpty() && !hasClient && !hasMenu) return
        session = Session(activity, versionName, minecraftVersion, gameDir)
        if (hasMenu) CmodSkins.start(activity)
        //erros do mod fora da API (listeners, receivers, threads próprias) não fecham o jogo
        CmodCrashShield.install { id, error -> main.post { crashed(id, error) } }
        //WebView no processo do jogo precisa de pasta própria (widgets de YouTube, Spotify...)
        com.russoviller.cryogenic.streamer.prepareWebViewProcess()
        val layer = FrameLayout(activity).apply {
            isClickable = false
            isFocusable = false
        }
        overlay = layer
        if (hasClient) {
            //camadas desenhadas pelo lado cliente (embaixo das janelas dos mods)
            layer.addView(CmodClientOverlay(activity), 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            CmodClientBridge.onMessage = { mod, channel, msg -> mods[mod]?.deliverClient(channel, msg) }
        }
        //widgets de HUD dos módulos (sempre: o código também pode pôr módulos com widget)
        layer.addView(CmodHudOverlay(activity), if (hasClient) 1 else 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.window.decorView.post {
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return@post
            (layer.parent as? ViewGroup)?.removeView(layer)
            content.addView(layer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        for (info in infos) {
            if (info.dependencies.any { it !in mods && infos.any { i -> i.id == it } }) continue
            startOne(info, layer, clearLog = true)
        }
        bump()
    }

    private fun startOne(info: CmodInfo, layer: FrameLayout, clearLog: Boolean) {
        val s = session ?: return
        val dir = CmodPaths.modDir(info.id)
        if (clearLog) runCatching { CmodPaths.gameLogFile(info.id).apply { parentFile?.mkdirs(); writeText("") } }
        val api = GameApi(s.activity, info, dir, layer, s.versionName, s.minecraftVersion, s.gameDir)
        failed.remove(info.id)
        CmodCrashShield.register(info.id, info.gameMain, info.main)
        runCatching {
            val loader = CmodClassLoader.forMod(dir)
            val instance = loader.loadClass(info.gameMain).getDeclaredConstructor().newInstance() as? CryoGameMod
                ?: throw CmodManager.InvalidCmod("${info.gameMain} does not implement CryoGameMod")
            api.instance = instance
            mods[info.id] = api
            instance.onGameStart(api)
            api.log("Game side started (${info.name} ${info.version})")
        }.onFailure { t ->
            mods.remove(info.id)
            api.dispose()
            val msg = (t.cause ?: t).let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }
            failed[info.id] = info to msg
            api.writeLine('E', "Failed to start: $msg")
            Logger.error(TAG, "Failed to start ${info.id}", t)
            LoggerBridge.appendInfo("CryoMods: ${info.id} failed to start: $msg")
        }
    }

    // ------------------------------------------------------------------ painel do jogo (Cryo-Mode)

    class PanelItem(val id: String, val title: String, val icon: Bitmap?)
    class PanelWidget(val id: String, val title: String, val icon: Bitmap?, val visible: Boolean)
    class PanelMod(
        val id: String, val name: String, val version: String, val icon: Bitmap?, val error: String?,
        val hidden: Boolean, val menu: List<PanelItem>, val widgets: List<PanelWidget>, val windows: List<PanelItem>
    )

    /** Mods com lado do jogo nesta partida (rodando ou com erro). Thread principal. */
    fun panelMods(): List<PanelMod> {
        val out = ArrayList<PanelMod>()
        for (api in mods.values) out += api.panel()
        for ((id, p) in failed) if (id !in mods) out += PanelMod(id, p.first.name, p.first.version, iconOf(CmodPaths.modDir(id)), p.second, false, emptyList(), emptyList(), emptyList())
        return out
    }

    fun runMenuItem(modId: String, itemId: String) { mods[modId]?.runMenuItem(itemId) }
    fun setWidgetVisible(modId: String, widgetId: String, visible: Boolean) { mods[modId]?.setWidgetVisible(widgetId, visible) }
    fun focusWindow(modId: String, windowId: String) { mods[modId]?.getWindow(windowId)?.show() }
    fun closeWindow(modId: String, windowId: String) { mods[modId]?.getWindow(windowId)?.close() }
    fun setModHidden(modId: String, hidden: Boolean) { mods[modId]?.setHidden(hidden) }

    /** O mod quebrou fora da API: é desligado nesta partida e o erro aparece no painel e no log. */
    private fun crashed(modId: String, error: Throwable) {
        val api = mods.remove(modId) ?: return
        runCatching { api.dispose() }
        val msg = (error.cause ?: error).let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }
        failed[modId] = api.modInfo to msg
        api.writeLine('E', "Crashed and was stopped: $msg")
        LoggerBridge.appendInfo("CryoMods: $modId crashed and was stopped: $msg")
        bump()
    }

    /** Recarrega o lado do jogo do mod a partir do disco (bom para quem está criando o mod). */
    fun restart(modId: String) {
        val layer = overlay ?: return
        val info = enabledInfos().firstOrNull { it.id == modId && it.hasGameSide } ?: return
        mods.remove(modId)?.let { api ->
            api.guard { api.instance?.onGameExit(0) }
            api.dispose()
        }
        startOne(info, layer, clearLog = false)
        bump()
    }

    private fun iconOf(dir: File): Bitmap? = runCatching {
        File(dir, "icon.png").takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }
    }.getOrNull()

    /** O jogo fechou. */
    fun dispatchExit(exitCode: Int) {
        val run = {
            mods.values.toList().forEach { api -> api.guard { api.instance?.onGameExit(exitCode) } }
            stop()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run() else main.post(run)
    }

    /** A tela do jogo foi destruída. */
    fun stop() {
        mods.values.toList().reversed().forEach { it.dispose() }
        mods.clear()
        failed.clear()
        session = null
        CmodClientBridge.onMessage = null
        CmodClientBridge.stop()
        CmodSkins.stop()
        CmodGameAssets.close()
        CmodMenuOverride.reset()
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
        bump()
    }

    private val inLogDispatch = ThreadLocal<Boolean>()

    private class GameApi(
        private val activity: Activity,
        private val info: CmodInfo,
        private val dir: File,
        private val layer: FrameLayout,
        private val versionName: String,
        private val minecraftVersion: String,
        private val gameDir: File?
    ) : CryoGameApi {
        var instance: CryoGameMod? = null
        @Volatile private var disposed = false
        private val scheduler = CmodScheduler { r -> guard { r.run() } }
        private val prefs by lazy { CmodPrefs(CmodPaths.prefsFile(info.id)) }
        private val ui by lazy { CmodUiKit(activity) { block -> guard(block) } }
        private val logListeners = CopyOnWriteArrayList<CryoGameLogListener>()
        private val views = CopyOnWriteArrayList<View>()
        private val pending = StringBuilder()
        private val icon: Bitmap? by lazy { iconOf(dir) }
        private val windows = LinkedHashMap<String, CmodWindow>()
        private class MenuEntry(val title: String, val icon: Bitmap?, val action: Runnable)
        private val menuItems = LinkedHashMap<String, MenuEntry>()
        private class WidgetEntry(val id: String, var title: String, var icon: Bitmap?, var opts: CryoWindowOptions, var widget: CryoWidget) {
            var window: CmodWindow? = null
        }
        private val widgets = LinkedHashMap<String, WidgetEntry>()
        private var hidden = false
        private val widgetPrefs by lazy { activity.getSharedPreferences("cryo_cmod_widgets", Context.MODE_PRIVATE) }

        private val watcher = LoggerBridge.EventLogListener { chunk ->
            if (disposed || chunk == null) return@EventLogListener
            val lines = synchronized(pending) {
                pending.append(chunk)
                val out = ArrayList<String>()
                while (true) {
                    val nl = pending.indexOf("\n")
                    if (nl < 0) break
                    out.add(pending.substring(0, nl).trimEnd('\r'))
                    pending.delete(0, nl + 1)
                }
                if (pending.length > 16384) pending.setLength(0)
                out
            }
            if (lines.isEmpty()) return@EventLogListener
            inLogDispatch.set(true)
            try {
                for (line in lines) logListeners.forEach { l -> guard { l.onLine(line) } }
            } finally {
                inLogDispatch.set(false)
            }
        }

        val modInfo: CmodInfo get() = info

        fun guard(block: () -> Unit) {
            runCatching(block).onFailure {
                Logger.error("CryoMod/${info.id}", "Game mod task failed", it)
                writeLine('E', "${it.javaClass.simpleName}: ${it.message.orEmpty()}")
            }
        }

        fun writeLine(level: Char, message: String) {
            runCatching {
                val f = CmodPaths.gameLogFile(info.id)
                if (f.length() < 512 * 1024) f.appendText(message.lineSequence().joinToString("\n", postfix = "\n") { CmodLogs.line(level, it) })
            }
        }

        private val clientListeners = java.util.concurrent.ConcurrentHashMap<String, CopyOnWriteArrayList<com.russoviller.cryogenic.cmod.api.CryoClientListener>>()

        /** Mensagem do lado cliente deste mod (thread principal). */
        fun deliverClient(channel: String, message: String) {
            if (disposed) return
            val list = clientListeners[channel] ?: clientListeners["*"] ?: return
            list.forEach { l -> guard { l.onClientMessage(channel, message) } }
        }

        fun dispose() {
            if (disposed) return
            disposed = true
            clientListeners.clear()
            if (Looper.myLooper() == Looper.getMainLooper()) { CmodMenuOverride.clearOwner(info.id); CmodSkins.clearMod(info.id) }
            else main.post { CmodMenuOverride.clearOwner(info.id); CmodSkins.clearMod(info.id) }
            scheduler.close()
            GameLogHub.removeWatcher(watcher)
            logListeners.clear()
            val v = views.toList()
            views.clear()
            val ws = widgets.values.toList()
            val wins = windows.values.toList()
            widgets.clear()
            windows.clear()
            menuItems.clear()
            val cleanup = {
                v.forEach { layer.removeView(it) }
                //widgets: avisa o mod (parar players) sem mudar o "ligado" salvo
                ws.forEach { e -> e.window?.let { w -> guard { e.widget.onHidden(w) }; w.destroy() }; e.window = null }
                wins.forEach { it.destroy() }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) cleanup() else main.post(cleanup)
        }

        // ---------------------------------------------------------------- painel

        fun panel(): PanelMod = PanelMod(
            info.id, info.name, info.version, icon, null, hidden,
            menuItems.map { (id, m) -> PanelItem(id, m.title, m.icon) },
            widgets.values.map { PanelWidget(it.id, it.title, it.icon, it.window?.isClosed == false) },
            windows.values.filter { !it.isClosed }.map { PanelItem(it.getId(), it.titleText(), null) }
        )

        fun runMenuItem(itemId: String) {
            val m = menuItems[itemId] ?: return
            guard { m.action.run() }
        }

        fun setHidden(value: Boolean) {
            hidden = value
            views.forEach { it.visibility = if (value) View.GONE else View.VISIBLE }
            windows.values.forEach { it.setSuppressed(value) }
            widgets.values.forEach { it.window?.setSuppressed(value) }
            bump()
        }

        private fun requireMain() {
            check(Looper.myLooper() == Looper.getMainLooper()) { "Call it on the main thread (api.runOnUiThread)" }
        }

        private fun checkId(id: String) {
            require(ID_RE.matches(id)) { "Invalid id: \"$id\" (letters, numbers, _ . - up to 64)" }
        }

        private fun onUi(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) guard(block) else main.post { guard(block) }
        }

        override fun getApiVersion(): Int = CryoModApi.API_VERSION
        override fun getLauncherVersion(): String = BuildConfig.VERSION_NAME
        override fun getModId(): String = info.id
        override fun getActivity(): Activity = activity
        override fun getModDirectory(): File = dir
        override fun getDataDirectory(): File = CmodPaths.dataDir(info.id)
        override fun getGameDirectory(): File? = gameDir
        override fun getVersionName(): String = versionName
        override fun getMinecraftVersion(): String = minecraftVersion
        override fun getPreferences(): CryoModPrefs = prefs
        override fun getUi(): CryoModUi = ui

        override fun getOverlay(): FrameLayout = layer

        override fun addOverlayView(view: View, gravity: Int, marginXdp: Int, marginYdp: Int) {
            if (disposed) return
            (view.parent as? ViewGroup)?.removeView(view)
            val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity).apply {
                val mx = ui.dp(marginXdp.toFloat())
                val my = ui.dp(marginYdp.toFloat())
                setMargins(mx, my, mx, my)
            }
            layer.addView(view, lp)
            views.add(view)
        }

        override fun removeOverlayView(view: View) {
            views.remove(view)
            layer.removeView(view)
        }

        // ---------------------------------------------------------------- API 4: lado cliente e menus

        override fun isClientLinked(): Boolean = CmodClientBridge.linked && info.id in CmodClientBridge.clientMods

        override fun getClientNamespace(): String? = CmodClientBridge.namespace

        override fun sendToClient(channel: String, message: String) {
            if (disposed) return
            CmodClientBridge.send(info.id, channel, message)
        }

        override fun addClientListener(channel: String, listener: com.russoviller.cryogenic.cmod.api.CryoClientListener) {
            clientListeners.getOrPut(channel) { CopyOnWriteArrayList() }.add(listener)
        }

        override fun removeClientListener(channel: String, listener: com.russoviller.cryogenic.cmod.api.CryoClientListener) {
            clientListeners[channel]?.remove(listener)
        }

        override fun setClientLayerVisible(layer: String, visible: Boolean) {
            CmodClientBridge.setLayerVisible(info.id, layer, visible)
        }

        override fun createClientMenu(brand: String, title: String): com.russoviller.cryogenic.cmod.api.CryoClientMenu {
            requireMain()
            return CmodClientMenu(activity, prefs, { b -> guard(b) }, brand.take(32), title.take(48))
        }

        override fun setMenuStyle(style: com.russoviller.cryogenic.cmod.api.CryoMenuStyle?) = onUi {
            if (!disposed) CmodMenuOverride.setStyle(info.id, style)
        }

        override fun setMenuRenderer(renderer: com.russoviller.cryogenic.cmod.api.CryoMenuRenderer?) = onUi {
            if (!disposed) CmodMenuOverride.setRenderer(info.id, renderer)
        }

        override fun getMenuEntries(): List<com.russoviller.cryogenic.cmod.api.CryoMenuEntry> = CmodMenuOverride.entries

        override fun openMenu(entryId: String?) = onUi {
            CmodMenuOverride.openRequest = entryId ?: ""
        }

        // ---------------------------------------------------------------- API 4: skins e módulos

        private inner class ModuleRef(private val moduleId: String) : com.russoviller.cryogenic.cmod.api.CryoModule {
            private fun item() = CmodSkins.find(info.id, moduleId)
            override fun getId(): String = moduleId
            override fun getModId(): String = info.id
            override fun getName(): String = item()?.name ?: moduleId
            override fun isEnabled(): Boolean = item()?.let { CmodSkins.isEnabled(it) } ?: false
            override fun setEnabled(enabled: Boolean) = onUi { item()?.let { CmodSkins.setEnabled(it, enabled) } }
            override fun getSetting(key: String, def: String?): String? = item()?.let { CmodSkins.setting(it, key).ifEmpty { null } } ?: def
            override fun setSetting(key: String, value: String) = onUi { item()?.let { CmodSkins.setSetting(it, key, value) } }
        }

        private val moduleListeners = CopyOnWriteArrayList<com.russoviller.cryogenic.cmod.api.CryoModuleListener>()

        private fun listenModules() {
            val list = CmodSkins.listeners.getOrPut(info.id) { CopyOnWriteArrayList() }
            if (list.isEmpty()) list += { item, key, value ->
                if (!disposed) {
                    val m = ModuleRef(item.id)
                    for (l in moduleListeners) guard {
                        if (key == null) l.onModuleChanged(m, value == "true") else l.onSettingChanged(m, key, value)
                    }
                }
            }
        }

        override fun setMenuSkin(json: String?) {
            if (json != null) org.json.JSONObject(json)
            onUi { if (!disposed) CmodSkins.setCodeSkin(info.id, json, activity) }
        }

        override fun addModule(json: String): com.russoviller.cryogenic.cmod.api.CryoModule {
            val id = org.json.JSONObject(json).optString("id")
            require(Regex("[A-Za-z0-9_.-]{1,48}").matches(id)) { "invalid module id" }
            onUi { if (!disposed) CmodSkins.addCodeItem(info.id, json, activity) }
            return ModuleRef(id)
        }

        override fun removeModule(moduleId: String) = onUi { CmodSkins.removeCodeItem(info.id, moduleId) }

        override fun getModule(moduleId: String): com.russoviller.cryogenic.cmod.api.CryoModule? =
            CmodSkins.find(info.id, moduleId)?.let { ModuleRef(moduleId) }

        override fun getModules(): List<com.russoviller.cryogenic.cmod.api.CryoModule> =
            CmodSkins.items.filter { it.modId == info.id && it.isModule }.map { ModuleRef(it.id) }

        override fun addModuleListener(listener: com.russoviller.cryogenic.cmod.api.CryoModuleListener) {
            moduleListeners += listener
            listenModules()
        }

        override fun removeModuleListener(listener: com.russoviller.cryogenic.cmod.api.CryoModuleListener) {
            moduleListeners -= listener
        }

        override fun getGameInfo(key: String): String {
            //pede o fluxo de informações ao CryoBridge (se ainda não estava ligado)
            if (!askedStats) {
                askedStats = true
                CmodClientBridge.sendRaw("STATS", "1")
            }
            return CmodSkins.value(key)
        }

        @Volatile private var askedStats = false

        // ---------------------------------------------------------------- API 3: janelas e widgets

        override fun openWindow(options: CryoWindowOptions, content: View): CryoGameWindow {
            requireMain()
            checkId(options.id)
            check(!disposed) { "The mod was stopped" }
            windows[options.id]?.takeIf { !it.isClosed }?.let { w ->
                w.setContent(content)
                w.show()
                return w
            }
            check(windows.size < 16) { "Too many windows (max 16 per mod)" }
            val w = CmodWindow(activity, layer, info.id, options, icon, { b -> guard(b) }) { closed ->
                if (windows[closed.getId()] === closed) windows.remove(closed.getId())
                bump()
            }
            w.setContent(content)
            w.attach()
            if (hidden) w.setSuppressed(true)
            windows[options.id] = w
            bump()
            return w
        }

        override fun getWindow(id: String): CryoGameWindow? = windows[id]?.takeIf { !it.isClosed }

        override fun addMenuItem(id: String, title: String, icon: Bitmap?, onClick: Runnable) {
            checkId(id)
            onUi {
                if (disposed) return@onUi
                check(menuItems.containsKey(id) || menuItems.size < 12) { "Too many menu items (max 12 per mod)" }
                menuItems[id] = MenuEntry(title.take(64), icon, onClick)
                bump()
            }
        }

        override fun removeMenuItem(id: String) = onUi {
            if (menuItems.remove(id) != null) bump()
        }

        private fun widgetKey(id: String) = "${info.id}/$id"

        override fun addWidget(id: String, title: String, icon: Bitmap?, options: CryoWindowOptions?, widget: CryoWidget) {
            checkId(id)
            onUi {
                if (disposed) return@onUi
                val existing = widgets[id]
                val opts = options ?: CryoWindowOptions(id)
                if (existing != null) {
                    existing.title = title.take(64); existing.icon = icon; existing.opts = opts; existing.widget = widget
                    bump()
                    return@onUi
                }
                check(widgets.size < 12) { "Too many widgets (max 12 per mod)" }
                val e = WidgetEntry(id, title.take(64), icon, opts, widget)
                widgets[id] = e
                if (widgetPrefs.getBoolean(widgetKey(id), false)) showWidget(e)
                bump()
            }
        }

        override fun removeWidget(id: String) = onUi {
            val e = widgets.remove(id) ?: return@onUi
            e.window?.let { w -> guard { e.widget.onHidden(w) }; w.destroy() }
            e.window = null
            bump()
        }

        override fun setWidgetVisible(id: String, visible: Boolean) = onUi {
            val e = widgets[id] ?: return@onUi
            runCatching { widgetPrefs.edit().putBoolean(widgetKey(id), visible).apply() }
            if (visible) showWidget(e) else e.window?.close()
            bump()
        }

        override fun isWidgetVisible(id: String): Boolean = widgets[id]?.window?.isClosed == false

        private fun showWidget(e: WidgetEntry) {
            e.window?.takeIf { !it.isClosed }?.let { it.show(); return }
            val src = e.opts
            //janela do widget: id próprio, título do widget se o mod não deu outro
            val opts = CryoWindowOptions("widget.${e.id}").apply {
                title = src.title.takeIf { it.isNotEmpty() } ?: e.title
                icon = src.icon ?: e.icon
                widthDp = src.widthDp; heightDp = src.heightDp; minWidthDp = src.minWidthDp; minHeightDp = src.minHeightDp
                xDp = src.xDp; yDp = src.yDp; resizable = src.resizable; closable = src.closable
                minimizable = src.minimizable; rememberBounds = src.rememberBounds; opacity = src.opacity; frameless = src.frameless
            }
            val w = CmodWindow(activity, layer, info.id, opts, icon, { b -> guard(b) }) { closed ->
                if (e.window === closed) {
                    e.window = null
                    guard { e.widget.onHidden(closed) }
                    //fechou no X: fica desligado nas próximas partidas
                    runCatching { widgetPrefs.edit().putBoolean(widgetKey(e.id), false).apply() }
                    bump()
                }
            }
            val view = runCatching { e.widget.createView(w) }.onFailure {
                Logger.error("CryoMod/${info.id}", "Widget ${e.id} failed", it)
                writeLine('E', "Widget ${e.id}: ${it.javaClass.simpleName}: ${it.message.orEmpty()}")
            }.getOrNull() ?: return
            w.setContent(view)
            w.attach()
            if (hidden) w.setSuppressed(true)
            e.window = w
        }

        @android.annotation.SuppressLint("SetJavaScriptEnabled")
        override fun createWebView(url: String?): WebView {
            requireMain()
            com.russoviller.cryogenic.streamer.prepareWebViewProcess()
            return WebView(activity).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                if (!url.isNullOrBlank()) loadUrl(url)
            }
        }

        // ---------------------------------------------------------------- entrada

        override fun pressKey(glfwKey: Int, down: Boolean) = onUi {
            CallbackBridge.sendKeyPress(glfwKey, CallbackBridge.getCurrentMods(), down)
            CallbackBridge.setModifiers(glfwKey, down)
        }

        override fun tapKey(glfwKey: Int) {
            pressKey(glfwKey, true)
            pressKey(glfwKey, false)
        }

        override fun holdKey(glfwKey: Int, holdMs: Long) {
            pressKey(glfwKey, true)
            scheduler.schedule(holdMs.coerceAtLeast(1)) { pressKey(glfwKey, false) }
        }

        override fun typeText(text: String) = onUi {
            text.forEach { c ->
                when (c) {
                    '\n' -> CallbackBridge.sendKeyPress(CryoKeys.ENTER)
                    else -> CallbackBridge.sendChar(c, 0)
                }
            }
        }

        override fun mouseButton(button: Int, down: Boolean) = onUi { CallbackBridge.sendMouseButton(button, down) }

        override fun click(button: Int) {
            mouseButton(button, true)
            mouseButton(button, false)
        }

        override fun setCursor(x: Float, y: Float) = onUi { CallbackBridge.sendCursorPos(x, y) }
        override fun moveCursor(dx: Float, dy: Float) = onUi { CallbackBridge.sendCursorDelta(dx, dy) }
        override fun getCursorX(): Float = CallbackBridge.mouseX
        override fun getCursorY(): Float = CallbackBridge.mouseY
        override fun scroll(dx: Double, dy: Double) = onUi { CallbackBridge.sendScroll(dx, dy) }
        override fun isCursorGrabbed(): Boolean = CallbackBridge.isGrabbing()
        override fun getWindowWidth(): Int = CallbackBridge.windowWidth
        override fun getWindowHeight(): Int = CallbackBridge.windowHeight
        override fun getFps(): Int = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)

        override fun sendChatMessage(message: String): Boolean {
            val text = message.replace("\n", " ").take(256)
            if (text.isEmpty() || !CallbackBridge.isGrabbing()) return false
            tapKey(CryoKeys.T)
            //a tela do chat precisa abrir antes de digitar
            scheduler.schedule(180) {
                typeText(text)
                scheduler.schedule(60) { tapKey(CryoKeys.ENTER) }
            }
            return true
        }

        // ---------------------------------------------------------------- eventos

        override fun addLogListener(listener: CryoGameLogListener) {
            if (disposed) return
            logListeners.addIfAbsent(listener)
            GameLogHub.addWatcher(watcher)
        }

        override fun removeLogListener(listener: CryoGameLogListener) {
            logListeners.remove(listener)
            if (logListeners.isEmpty()) GameLogHub.removeWatcher(watcher)
        }

        // ---------------------------------------------------------------- utilidades

        override fun toast(message: String) = onUi { com.russoviller.cryogenic.utils.CryoToast.makeText(activity, message, Toast.LENGTH_SHORT).show() }

        override fun log(message: String) {
            writeLine('I', message)
            Logger.info("CryoMod/${info.id}", message)
            //dentro de um ouvinte do log, escrever no log do jogo voltaria para o próprio ouvinte
            if (inLogDispatch.get() != true) LoggerBridge.appendInfo("[CryoMod/${info.id}] $message")
        }

        override fun runOnUiThread(action: Runnable) = onUi { action.run() }
        override fun runInBackground(action: Runnable) = background.execute { guard { action.run() } }
        override fun schedule(delayMs: Long, action: Runnable): CryoModTask = scheduler.schedule(delayMs, action)
        override fun scheduleRepeating(initialDelayMs: Long, periodMs: Long, action: Runnable): CryoModTask =
            scheduler.repeat(initialDelayMs, periodMs, action)
    }
}
