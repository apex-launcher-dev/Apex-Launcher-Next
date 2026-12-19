package com.russoviller.cryogenic.cmod

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle
import com.russoviller.cryogenic.cmod.api.CryoModApi
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.utils.logging.Logger
import org.json.JSONObject
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.floor

/**
 * API 4: skins do menu Cryo-Mode feitas por CryoMods.
 *
 * Um mod com "menu/menu.json" muda o menu sozinho quando é ativado na lista de mods do Launcher:
 * layout (Dock, Lista, Grade, Barra, Cards, Barra lateral, Colunas), marca, logo, cores, fonte,
 * cantos, categorias, botões do Launcher (esconder, renomear, ordem), botões novos com ações
 * (abrir painel, comando, chat, tecla, link, mensagem para o código do mod) e MÓDULOS (liga/desliga
 * com configurações). Um módulo pode ter um widget de HUD desenhado pelo Launcher por cima do jogo
 * (texto com {placeholders}, keystrokes, armadura com durabilidade, efeitos, imagem), com os dados
 * que o CryoBridge lê do jogo — sem mod nenhum no Minecraft.
 *
 * O estado dos módulos fica nas configurações do mod ("module.<id>" e "module.<id>.<chave>"):
 * o lado do Launcher, o do jogo e o cliente (dentro do Minecraft) leem o mesmo arquivo, e as
 * mudanças vão na hora pelo link do CryoBridge.
 */
object CmodSkins {
    private const val TAG = "CryoMods/Skins"
    const val MAX_ITEMS = 96

    // ------------------------------------------------------------------ modelo

    class Theme(
        val accent: Int,
        val accent2: Int,
        val background: Int,
        val background2: Int,
        val surface: Int,
        val surfaceActive: Int,
        val text: Int,
        val textDim: Int,
        val on: Int,
        val off: Int,
        val border: Int,
        val radius: Float,
        val cardRadius: Float,
        val scrim: Float,
        val font: Typeface?,
        val fontName: String
    )

    class Category(val id: String, val name: String, val icon: Icon)

    /** Ícone: drawable do Launcher (nome da lista) ou PNG do mod. */
    class Icon(val res: Int, val bitmap: Bitmap?)

    class Setting(
        val id: String,
        val type: String,
        val name: String,
        val def: String,
        val min: Float,
        val max: Float,
        val step: Float,
        val options: List<String>,
        val description: String
    )

    class Widget(
        val type: String,
        val x: Float,
        val y: Float,
        val scale: Float,
        val json: JSONObject
    )

    class Action(val type: String, val value: String)

    class Item(
        val modId: String,
        val id: String,
        val name: String,
        val description: String,
        val icon: Icon,
        val category: String,
        val isModule: Boolean,
        val defaultEnabled: Boolean,
        val settings: List<Setting>,
        val widget: Widget?,
        val action: Action?
    ) {
        val key: String get() = "$modId/$id"
    }

    class Skin(
        val modId: String,
        val layout: Int,
        val name: String,
        val subtitle: String,
        val logo: Bitmap?,
        val label: String?,
        val theme: Theme,
        val width: Float,
        val height: Float,
        val background: Bitmap?,
        val categories: List<Category>,
        val builtinShow: Boolean,
        val builtinCategory: String,
        val builtinName: String,
        val hide: Set<String>,
        val order: List<String>,
        val rename: Map<String, String>,
        val search: Boolean,
        val columns: Int,
        val modulesName: String
    ) {
        /** Estilo equivalente (layouts antigos, tema da tela do jogo). */
        fun toStyle(): CryoMenuStyle = CryoMenuStyle().apply {
            layout = this@Skin.layout
            accent = theme.accent
            accent2 = theme.accent2
            backgroundTop = theme.background
            backgroundBottom = theme.background2
            text = theme.text
            cornerRadiusDp = theme.radius
            label = this@Skin.label
            scrim = theme.scrim
        }
    }

    /** Skin mínima para um estilo de código (setMenuStyle) com layout Cards/Barra lateral/Colunas. */
    fun fromStyle(st: CryoMenuStyle): Skin {
        val accent = if (st.accent != 0) st.accent else 0xFF4FC3FF.toInt()
        val bg = if (st.backgroundTop != 0) st.backgroundTop else 0xEB0E131B.toInt()
        val text = if (st.text != 0) st.text else 0xFFFFFFFF.toInt()
        val theme = Theme(
            accent, if (st.accent2 != 0) st.accent2 else accent, bg, if (st.backgroundBottom != 0) st.backgroundBottom else bg,
            0x1AFFFFFF, (accent and 0x00FFFFFF) or 0x40000000, text, (text and 0x00FFFFFF) or 0x99000000.toInt(), accent, 0x33FFFFFF, 0x1FFFFFFF,
            if (st.cornerRadiusDp >= 0f) st.cornerRadiusDp.coerceIn(4f, 40f) else 18f, 12f, if (st.scrim >= 0f) st.scrim else 0.45f, null, ""
        )
        return Skin("", st.layout, st.label.orEmpty(), "", null, st.label, theme, 0.86f, 0.86f, null, emptyList(), true, "launcher", "",
            emptySet(), emptyList(), emptyMap(), true, 0, "")
    }

    class Parsed(val skin: Skin?, val items: List<Item>, val needsStats: Boolean)

    // ------------------------------------------------------------------ estado (processo do jogo)

    /** Skin do menu (layout e tema). */
    var skin by mutableStateOf<Skin?>(null)
        private set

    /** Módulos e botões de todos os mods com skin. */
    var items by mutableStateOf<List<Item>>(emptyList())
        private set

    /** Muda quando um módulo/configuração muda (recomposição). */
    var stamp by mutableIntStateOf(0)
        private set

    /** Editando as posições dos widgets do HUD. */
    var editingHud by mutableStateOf(false)

    /** O menu Cryo-Mode está na tela (os widgets do HUD somem atrás dele). */
    @Volatile var menuVisible = false
        set(value) {
            if (field != value) {
                field = value
                hudChanged()
                CmodClientBridge.onFrame?.invoke()
            }
        }

    /** Skins postas por código (setMenuSkin) por cima da do menu.json. */
    private val codeSkins = LinkedHashMap<String, Parsed>()
    private val fileSkins = LinkedHashMap<String, Parsed>()
    private val codeItems = LinkedHashMap<String, Item>()
    private val prefs = ConcurrentHashMap<String, CmodPrefs>()

    /** Ouvintes do código dos mods (lado do jogo): modId -> callback. */
    internal val listeners = ConcurrentHashMap<String, CopyOnWriteArrayList<(Item, String?, String) -> Unit>>()

    /** Informações do jogo vindas do CryoBridge (linhas "S"). */
    val stats = ConcurrentHashMap<String, String>()

    /** O HUD precisa redesenhar (dados novos, módulo mudou, menu abriu). */
    @Volatile var onHudChanged: (() -> Unit)? = null

    internal fun hudChanged() {
        onHudChanged?.invoke()
    }

    private var appContext: Context? = null

    /** Testes/prévias: pasta das configurações (sem as pastas do Launcher). */
    internal var testPrefsDir: File? = null

    internal fun prefsOf(modId: String): CmodPrefs = prefs.getOrPut(modId) {
        CmodPrefs(testPrefsDir?.let { File(it, "$modId.properties") } ?: CmodPaths.prefsFile(modId))
    }

    /** Testes/prévias: põe uma skin já lida. */
    internal fun previewSet(parsed: Parsed) {
        writeDefaults(parsed.items)
        skin = parsed.skin
        items = parsed.items
        stamp++
    }

    // ------------------------------------------------------------------ início/fim da partida

    /** Mods ativos com skin (na ordem de dependências). */
    private fun enabledWithMenu(): List<CmodInfo> = runCatching {
        val wanted = AllSettings.cryoEnabledMods.getValue().toSet()
        CmodPaths.order(CmodPaths.readInstalled().map { it.first }, wanted).first
            .filter { it.hasMenu && it.apiVersion <= CryoModApi.API_VERSION }
    }.getOrDefault(emptyList())

    /**
     * Antes do jogo abrir (thread de fundo): grava os valores padrão dos módulos (o lado cliente lê
     * do arquivo) e diz se algum widget precisa das informações do jogo.
     */
    fun prepare(): Boolean {
        var stats = false
        for (info in enabledWithMenu()) {
            val parsed = runCatching { parseFile(info, null) }.getOrNull() ?: continue
            writeDefaults(parsed.items)
            if (parsed.needsStats) stats = true
        }
        return stats
    }

    /** Começo da partida (thread principal): carrega as skins dos mods ativos. */
    fun start(context: Context) {
        appContext = context.applicationContext
        fileSkins.clear()
        for (info in enabledWithMenu()) {
            runCatching { parseFile(info, context) }
                .onSuccess { fileSkins[info.id] = it; writeDefaults(it.items) }
                .onFailure {
                    Logger.warning(TAG, "Menu skin of ${info.id} not loaded", it)
                    runCatching { CmodPaths.gameLogFile(info.id).appendText(CmodLogs.line('E', "menu/menu.json: ${it.message}") + "\n") }
                }
        }
        rebuild()
    }

    fun stop() {
        fileSkins.clear()
        codeSkins.clear()
        codeItems.clear()
        listeners.clear()
        stats.clear()
        editingHud = false
        menuVisible = false
        skin = null
        items = emptyList()
        CmodMenuOverride.clearOwner(SKIN_OWNER)
    }

    private const val SKIN_OWNER = "\u0000skin"

    private fun rebuild() {
        val all = LinkedHashMap<String, Parsed>()
        all.putAll(fileSkins)
        all.putAll(codeSkins)
        //a skin do último mod (na ordem) com layout ganha; módulos de todos juntos
        val active = all.values.lastOrNull { it.skin != null }?.skin
        val list = ArrayList<Item>()
        for (p in all.values) list += p.items
        for (i in codeItems.values) {
            list.removeAll { it.key == i.key }
            list += i
        }
        skin = active
        items = list.take(MAX_ITEMS)
        if (active != null) CmodMenuOverride.setStyle(SKIN_OWNER, active.toStyle())
        else CmodMenuOverride.clearOwner(SKIN_OWNER)
        stamp++
        hudChanged()
    }

    private fun writeDefaults(list: List<Item>) {
        for (item in list) {
            if (!item.isModule) continue
            val p = prefsOf(item.modId)
            if (!p.contains("module.${item.id}")) p.putString("module.${item.id}", item.defaultEnabled.toString())
            for (s in item.settings) {
                val k = "module.${item.id}.${s.id}"
                if (!p.contains(k) && s.def.isNotEmpty()) p.putString(k, s.def)
            }
        }
    }

    // ------------------------------------------------------------------ código dos mods

    internal fun setCodeSkin(modId: String, json: String?, context: Context) {
        if (json == null) codeSkins.remove(modId)
        else {
            val dir = CmodPaths.modDir(modId)
            val parsed = parse(modId, JSONObject(json), dir, context)
            writeDefaults(parsed.items)
            codeSkins[modId] = parsed
        }
        rebuild()
    }

    internal fun addCodeItem(modId: String, json: String, context: Context): Item {
        val dir = CmodPaths.modDir(modId)
        val item = parseItem(modId, JSONObject(json), dir, context, module = true)
            ?: throw IllegalArgumentException("invalid module")
        writeDefaults(listOf(item))
        codeItems[item.key] = item
        rebuild()
        return item
    }

    internal fun removeCodeItem(modId: String, id: String) {
        if (codeItems.remove("$modId/$id") != null) rebuild()
    }

    internal fun clearMod(modId: String) {
        val a = codeSkins.remove(modId) != null
        val b = codeItems.keys.removeAll { it.startsWith("$modId/") }
        val changed = a || b
        listeners.remove(modId)
        if (changed) rebuild()
    }

    fun find(modId: String, id: String): Item? = items.firstOrNull { it.modId == modId && it.id == id }

    // ------------------------------------------------------------------ estado dos módulos

    fun isEnabled(item: Item): Boolean = prefsOf(item.modId).getString("module.${item.id}", item.defaultEnabled.toString()) == "true"

    fun setting(item: Item, key: String): String {
        val def = item.settings.firstOrNull { it.id == key }?.def.orEmpty()
        return prefsOf(item.modId).getString("module.${item.id}.$key", def) ?: def
    }

    fun settingFloat(item: Item, key: String, def: Float): Float = setting(item, key).toFloatOrNull() ?: def
    fun settingBool(item: Item, key: String, def: Boolean): Boolean = setting(item, key).let { if (it.isEmpty()) def else it == "true" }

    fun setEnabled(item: Item, value: Boolean) {
        if (!item.isModule) return
        prefsOf(item.modId).putString("module.${item.id}", value.toString())
        CmodClientBridge.sendRaw("MOD", item.modId, item.id, if (value) "1" else "0")
        stamp++
        hudChanged()
        notify(item, null, value.toString())
    }

    fun toggle(item: Item) = setEnabled(item, !isEnabled(item))

    fun setSetting(item: Item, key: String, value: String) {
        prefsOf(item.modId).putString("module.${item.id}.$key", value.take(2000))
        CmodClientBridge.sendRaw("SET", item.modId, item.id, key, value.take(2000))
        stamp++
        hudChanged()
        notify(item, key, value)
    }

    private fun notify(item: Item, key: String?, value: String) {
        val list = listeners[item.modId] ?: return
        for (l in list) runCatching { l(item, key, value) }
    }

    // ------------------------------------------------------------------ ações dos botões

    /** Roda a ação de um botão. Devolve o id de um painel do menu para abrir (ou null). */
    fun run(item: Item, context: Context): String? {
        if (item.isModule && item.action == null) {
            toggle(item)
            return null
        }
        val a = item.action ?: return null
        when (a.type) {
            "open" -> return a.value
            "toggle" -> find(item.modId, a.value)?.let { toggle(it) }
            "command" -> CmodClientBridge.sendRaw("CMD", item.modId, a.value)
            "chat" -> CmodClientBridge.sendRaw("CHAT", item.modId, a.value)
            "key" -> keyCode(a.value)?.let { code ->
                CallbackBridge.sendKeyPress(code, CallbackBridge.getCurrentMods(), true)
                CallbackBridge.sendKeyPress(code, CallbackBridge.getCurrentMods(), false)
            }
            "url" -> if (a.value.startsWith("https://") || a.value.startsWith("http://")) runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.value)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            "message" -> {
                //para o código do mod: lado do jogo (ouvintes de módulo) e lado cliente (canal "menu")
                notify(item, "action", a.value)
                CmodClientBridge.send(item.modId, "menu", a.value.ifEmpty { item.id })
            }
            "hud" -> editingHud = true
        }
        if (item.isModule) toggle(item)
        return null
    }

    private val KEY_NAMES: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        for (c in 'A'..'Z') m[c.toString()] = c.code
        for (d in '0'..'9') m[d.toString()] = d.code
        for (i in 1..12) m["F$i"] = 289 + i
        m["SPACE"] = 32; m["ESCAPE"] = 256; m["ESC"] = 256; m["ENTER"] = 257; m["TAB"] = 258
        m["BACKSPACE"] = 259; m["SHIFT"] = 340; m["CTRL"] = 341; m["ALT"] = 342
        m["UP"] = 265; m["DOWN"] = 264; m["LEFT"] = 263; m["RIGHT"] = 262; m["SLASH"] = 47
        m
    }

    internal fun keyCode(name: String): Int? = name.trim().uppercase(Locale.ROOT).let { KEY_NAMES[it] ?: it.toIntOrNull()?.takeIf { c -> c in 32..348 } }

    // ------------------------------------------------------------------ leitura do menu.json

    private fun parseFile(info: CmodInfo, context: Context?): Parsed {
        val dir = CmodPaths.modDir(info.id)
        val f = File(dir, info.menu)
        require(f.isFile) { "missing ${info.menu}" }
        require(f.length() < 512 * 1024) { "menu.json too big" }
        return parse(info.id, JSONObject(f.readText()), dir, context)
    }

    /** context null = sem imagens/fontes (só para saber módulos e padrões). */
    internal fun parse(modId: String, o: JSONObject, dir: File?, context: Context?): Parsed {
        val layoutName = o.optString("layout").trim().lowercase(Locale.ROOT)
        val hasLayout = layoutName.isNotEmpty() || o.has("theme") || o.has("brand")
        val brand = o.optJSONObject("brand") ?: JSONObject()
        val t = o.optJSONObject("theme") ?: JSONObject()
        val accent = color(t, "accent", 0xFF4FC3FF.toInt())
        val accent2 = color(t, "accent2", accent)
        val background = color(t, "background", 0xEB0E131B.toInt())
        val text = color(t, "text", 0xFFFFFFFF.toInt())
        val fontName = t.optString("font").trim()
        val theme = Theme(
            accent = accent,
            accent2 = accent2,
            background = background,
            background2 = color(t, "background2", background),
            surface = color(t, "surface", 0x1AFFFFFF),
            surfaceActive = color(t, "surfaceActive", (accent and 0x00FFFFFF) or 0x40000000),
            text = text,
            textDim = color(t, "textDim", (text and 0x00FFFFFF) or 0x99000000.toInt()),
            on = color(t, "on", accent),
            off = color(t, "off", 0x33FFFFFF),
            border = color(t, "border", 0x1FFFFFFF),
            radius = t.optDouble("radius", 18.0).toFloat().coerceIn(4f, 40f),
            cardRadius = t.optDouble("cardRadius", 12.0).toFloat().coerceIn(4f, 32f),
            scrim = t.optDouble("scrim", 0.45).toFloat().coerceIn(0f, 0.95f),
            font = if (context != null) font(fontName, dir) else null,
            fontName = fontName
        )
        val categories = ArrayList<Category>()
        o.optJSONArray("categories")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 16)) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optString("id").trim().take(32)
                if (id.isEmpty()) continue
                categories += Category(id, c.optString("name", id).take(32), icon(c.optString("icon"), dir, context))
            }
        }
        val builtin = o.optJSONObject("builtin") ?: JSONObject()
        val hide = HashSet<String>()
        builtin.optJSONArray("hide")?.let { for (i in 0 until it.length()) hide += it.optString(i) }
        val order = ArrayList<String>()
        builtin.optJSONArray("order")?.let { for (i in 0 until it.length()) order += it.optString(i) }
        val rename = HashMap<String, String>()
        builtin.optJSONObject("rename")?.let { r -> r.keys().forEach { k -> rename[k] = r.optString(k).take(32) } }
        val size = o.optJSONObject("size") ?: JSONObject()
        val skin = if (!hasLayout) null else Skin(
            modId = modId,
            layout = layoutOf(layoutName),
            name = brand.optString("name").take(32),
            subtitle = brand.optString("subtitle").take(64),
            logo = if (context != null) image(brand.optString("logo"), dir, 256) else null,
            label = o.optString("label").takeIf { it.isNotEmpty() }?.take(24),
            theme = theme,
            width = size.optDouble("width", 0.86).toFloat().coerceIn(0.4f, 1f),
            height = size.optDouble("height", 0.86).toFloat().coerceIn(0.4f, 1f),
            background = if (context != null) image(t.optString("backgroundImage"), dir, 1280) else null,
            categories = categories,
            builtinShow = builtin.optBoolean("show", true),
            builtinCategory = builtin.optString("category", "launcher").take(32),
            builtinName = builtin.optString("name").take(32),
            hide = hide,
            order = order,
            rename = rename,
            search = o.optBoolean("search", true),
            columns = o.optInt("columns", 0).coerceIn(0, 8),
            modulesName = o.optString("modulesName").take(32)
        )
        val list = ArrayList<Item>()
        var needsStats = false
        o.optJSONArray("modules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val item = parseItem(modId, arr.optJSONObject(i) ?: continue, dir, context, module = true) ?: continue
                if (item.widget != null) needsStats = true
                list += item
            }
        }
        o.optJSONArray("buttons")?.let { arr ->
            for (i in 0 until arr.length()) list += parseItem(modId, arr.optJSONObject(i) ?: continue, dir, context, module = false) ?: continue
        }
        val ids = HashSet<String>()
        return Parsed(skin, list.filter { ids.add(it.id) }.take(MAX_ITEMS), needsStats)
    }

    private val ID_RE = Regex("[A-Za-z0-9_.-]{1,48}")

    internal fun parseItem(modId: String, m: JSONObject, dir: File?, context: Context?, module: Boolean): Item? {
        val id = m.optString("id").trim()
        if (!ID_RE.matches(id)) return null
        val settings = ArrayList<Setting>()
        m.optJSONArray("settings")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 24)) {
                val s = arr.optJSONObject(i) ?: continue
                val sid = s.optString("id").trim()
                if (!ID_RE.matches(sid)) continue
                val type = s.optString("type", "toggle").lowercase(Locale.ROOT)
                val options = ArrayList<String>()
                s.optJSONArray("options")?.let { for (k in 0 until minOf(it.length(), 32)) options += it.optString(k).take(32) }
                val def = when {
                    s.has("value") -> s.opt("value").toString()
                    type == "toggle" -> "false"
                    type == "choice" -> options.firstOrNull().orEmpty()
                    type == "slider" -> s.optDouble("min", 0.0).toString()
                    else -> ""
                }
                settings += Setting(
                    sid, type, s.optString("name", sid).take(40), def.take(200),
                    s.optDouble("min", 0.0).toFloat(), s.optDouble("max", 1.0).toFloat(), s.optDouble("step", 0.0).toFloat(),
                    options, s.optString("description").take(120)
                )
            }
        }
        val w = m.optJSONObject("widget")
        val widget = if (w == null) null else Widget(
            type = w.optString("type", "text").lowercase(Locale.ROOT),
            x = w.optDouble("x", 0.02).toFloat().coerceIn(0f, 1f),
            y = w.optDouble("y", 0.2).toFloat().coerceIn(0f, 1f),
            scale = w.optDouble("scale", 1.0).toFloat().coerceIn(0.4f, 3f),
            json = w
        )
        val action = m.optJSONObject("action")?.let { a ->
            Action(a.optString("type").lowercase(Locale.ROOT), a.optString("value").take(500))
        } ?: m.optString("open").takeIf { it.isNotEmpty() }?.let { Action("open", it) }
        val isModule = module && (m.optBoolean("toggle", true))
        return Item(
            modId = modId,
            id = id,
            name = m.optString("name", id).take(40),
            description = m.optString("description").take(140),
            icon = icon(m.optString("icon"), dir, context),
            category = m.optString("category").take(32),
            isModule = isModule,
            defaultEnabled = m.optBoolean("enabled", false),
            settings = settings,
            widget = widget,
            action = action
        )
    }

    internal fun layoutOf(name: String): Int = when (name) {
        "list" -> CryoMenuStyle.LAYOUT_LIST
        "grid" -> CryoMenuStyle.LAYOUT_GRID
        "bar" -> CryoMenuStyle.LAYOUT_BAR
        "cards", "modmenu" -> CryoMenuStyle.LAYOUT_CARDS
        "sidebar", "panel" -> CryoMenuStyle.LAYOUT_SIDEBAR
        "columns", "clickgui" -> CryoMenuStyle.LAYOUT_COLUMNS
        else -> CryoMenuStyle.LAYOUT_DOCK
    }

    /** "#RRGGBB", "#AARRGGBB", "0x..." ou número. */
    internal fun parseColor(v: Any?, def: Int): Int {
        return when (v) {
            is Number -> v.toLong().toInt()
            is String -> {
                val s = v.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
                val n = s.toLongOrNull(16) ?: return def
                when (s.length) {
                    6 -> (0xFF000000 or n).toInt()
                    8 -> n.toInt()
                    3 -> {
                        val r = (n shr 8) and 0xF; val g = (n shr 4) and 0xF; val b = n and 0xF
                        (0xFF000000 or (r * 17 shl 16) or (g * 17 shl 8) or (b * 17)).toInt()
                    }
                    else -> def
                }
            }
            else -> def
        }
    }

    private fun color(o: JSONObject, key: String, def: Int): Int = if (o.has(key)) parseColor(o.opt(key), def) else def

    /** Nomes de ícones do Launcher (mesmos do CryoClientMenu e alguns a mais). */
    internal fun iconRes(name: String): Int = when (name.lowercase(Locale.ROOT)) {
        "bolt" -> R.drawable.ic_bolt
        "shield", "armor" -> R.drawable.ic_cmenu_shield
        "music" -> R.drawable.ic_music_note
        "paw" -> R.drawable.ic_cmenu_paw
        "eye", "visibility" -> R.drawable.ic_visibility_outlined
        "gear", "settings" -> R.drawable.ic_settings_filled
        "info" -> R.drawable.ic_info_outlined
        "star" -> R.drawable.ic_star_filled
        "sword", "combat" -> R.drawable.ic_cmenu_sword
        "user", "player" -> R.drawable.ic_person_outlined
        "world", "globe" -> R.drawable.ic_public
        "palette", "theme" -> R.drawable.ic_cmenu_palette
        "keyboard", "keys", "keystrokes" -> R.drawable.ic_keyboard_filled
        "chart", "fps", "stats" -> R.drawable.ic_cmenu_chart
        "map" -> R.drawable.ic_cmenu_map
        "cube", "block", "item" -> R.drawable.ic_cmenu_cube
        "heart", "health" -> R.drawable.ic_favorite_filled
        "clock", "time" -> R.drawable.ic_schedule_outlined
        "bell" -> R.drawable.ic_cmenu_bell
        "target", "crosshair", "hitbox" -> R.drawable.ic_cmenu_target
        "compass", "direction", "facing" -> R.drawable.ic_cmenu_compass
        "sun", "day" -> R.drawable.ic_cmenu_sun
        "moon", "night" -> R.drawable.ic_cmenu_moon
        "run", "movement", "sprint" -> R.drawable.ic_cmenu_run
        "potion", "effects" -> R.drawable.ic_cmenu_potion
        "speed", "gauge" -> R.drawable.ic_cmenu_speed
        "mouse", "cps", "click" -> R.drawable.ic_mouse_filled
        "grid", "hud" -> R.drawable.ic_cryo_view_grid
        "light", "fullbright", "bulb" -> R.drawable.ic_lightbulb
        "layers" -> R.drawable.ic_cryo_layers
        "search" -> R.drawable.ic_search
        "rocket", "performance" -> R.drawable.ic_rocket_launch_filled
        "gamepad", "controls" -> R.drawable.ic_sports_esports_filled
        "chat" -> R.drawable.ic_chat_info
        "home" -> R.drawable.ic_home_filled
        "image" -> R.drawable.ic_image_filled
        "code", "command" -> R.drawable.ic_code
        "snowflake", "cryo" -> R.drawable.ic_cryo_snowflake
        "brush" -> R.drawable.ic_cryo_brush
        "terminal" -> R.drawable.ic_terminal_outlined
        "link" -> R.drawable.ic_link
        "group", "friends" -> R.drawable.ic_group_filled
        "discord" -> R.drawable.ic_cryo_discord
        "touch" -> R.drawable.ic_touch_app_filled
        "move", "edit" -> R.drawable.ic_edit_filled
        else -> R.drawable.ic_extension_outlined
    }

    private fun icon(name: String, dir: File?, context: Context?): Icon {
        val n = name.trim()
        if (n.endsWith(".png", true) || n.endsWith(".webp", true)) {
            val bmp = if (context != null) image(n, dir, 128) else null
            if (bmp != null) return Icon(0, bmp)
        }
        return Icon(iconRes(n), null)
    }

    /** Imagem do mod: "menu/<nome>" ou "assets/<nome>" (sem sair da pasta do mod). */
    internal fun modFile(dir: File?, name: String): File? {
        if (dir == null || name.isBlank() || name.contains("..")) return null
        for (base in listOf("menu", "assets", "")) {
            val f = File(if (base.isEmpty()) dir else File(dir, base), name.trimStart('/'))
            if (f.isFile && f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) return f
        }
        return null
    }

    private fun image(name: String, dir: File?, maxSize: Int): Bitmap? {
        val f = modFile(dir, name) ?: return null
        if (f.length() > 8L * 1024 * 1024) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize || bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    private fun font(name: String, dir: File?): Typeface? = when (name.lowercase(Locale.ROOT)) {
        "", "default" -> null
        "mono", "monospace" -> Typeface.MONOSPACE
        "serif" -> Typeface.SERIF
        "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        "light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        "medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
        else -> modFile(dir, name)?.takeIf { it.length() < 4L * 1024 * 1024 }?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }
    }

    // ------------------------------------------------------------------ informações do jogo

    /** Linha "S" do CryoBridge: só o que mudou. */
    internal fun onStats(fields: List<String>) {
        for (i in 1 until fields.size) {
            val f = fields[i]
            val eq = f.indexOf('=')
            if (eq > 0) stats[f.substring(0, eq)] = f.substring(eq + 1)
        }
        hudChanged()
    }

    fun inWorld(): Boolean = stats["w"] == "1"

    fun keyDown(bit: Int): Boolean = ((stats["k"]?.toIntOrNull() ?: 0) shr bit) and 1 == 1

    class StackInfo(val id: String, val count: Int, val damage: Int, val max: Int) {
        val durability: Int get() = (max - damage).coerceAtLeast(0)
        val fraction: Float get() = if (max > 0) durability / max.toFloat() else 1f
        val path: String get() = id.substringAfter(':')
    }

    fun stack(key: String): StackInfo? {
        val v = stats[key] ?: return null
        if (v.isEmpty()) return null
        val p = v.split('|')
        return StackInfo(p[0], p.getOrNull(1)?.toIntOrNull() ?: 1, p.getOrNull(2)?.toIntOrNull() ?: 0, p.getOrNull(3)?.toIntOrNull() ?: 0)
    }

    class EffectInfo(val id: String, val amplifier: Int, val duration: Int) {
        val path: String get() = id.substringAfter(':')
        val time: String get() = if (duration < 0) "**:**" else (duration / 20).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
    }

    fun effects(): List<EffectInfo> = stats["fx"].orEmpty().split(',').filter { it.isNotEmpty() }.mapNotNull {
        //"minecraft:speed:1:600" (id:amplificador:duração)
        val p = it.split(':')
        if (p.size < 3) return@mapNotNull null
        EffectInfo(p.dropLast(2).joinToString(":"), p[p.size - 2].toIntOrNull() ?: 0, p.last().toIntOrNull() ?: 0)
    }

    /** "diamond_sword" -> "Diamond Sword". */
    fun pretty(id: String): String = id.substringAfter(':').split('_').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ROOT) } }

    private fun d(key: String): Double? = stats[key]?.toDoubleOrNull()

    private fun facingIndex(): Int {
        val yaw = d("yaw") ?: 0.0
        return Math.floorMod(Math.round(yaw / 90.0).toInt(), 4)
    }

    private val clockFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.ROOT) }

    /** Valor de um placeholder do widget de texto (e de CryoGameApi#getGameInfo). "" = desconhecido. */
    fun value(name: String): String {
        val n = name.trim().lowercase(Locale.ROOT)
        fun one(v: Double?) = if (v == null) "" else String.format(Locale.ROOT, "%.1f", v)
        return when (n) {
            "x", "y", "z" -> one(d(n))
            "bx", "by", "bz" -> d(n.substring(1))?.let { floor(it).toInt().toString() }.orEmpty()
            "xyz" -> listOf("x", "y", "z").joinToString(" ") { k -> d(k)?.let { floor(it).toInt().toString() } ?: "?" }
            "yaw", "pitch" -> one(d(n))
            "facing" -> if (stats["yaw"] == null) "" else arrayOf("South", "West", "North", "East")[facingIndex()]
            "facing_short" -> if (stats["yaw"] == null) "" else arrayOf("S", "W", "N", "E")[facingIndex()]
            "axis" -> if (stats["yaw"] == null) "" else arrayOf("+Z", "-X", "-Z", "+X")[facingIndex()]
            "fps" -> stats["fps"].orEmpty()
            "cps" -> stats["cps"].orEmpty()
            "rcps" -> stats["rcps"].orEmpty()
            "speed" -> d("spd")?.let { String.format(Locale.ROOT, "%.2f", it) }.orEmpty()
            "biome" -> stats["bio"]?.takeIf { it.isNotEmpty() }?.let { pretty(it) }.orEmpty()
            "dimension" -> stats["dim"]?.takeIf { it.isNotEmpty() }?.let { pretty(it) }.orEmpty()
            "day" -> stats["dt"]?.toLongOrNull()?.let { (it / 24000L).toString() }.orEmpty()
            "time" -> stats["dt"]?.toLongOrNull()?.let {
                val t = (it + 6000L) % 24000L
                "%02d:%02d".format(Locale.ROOT, t / 1000L, (t % 1000L) * 60L / 1000L)
            }.orEmpty()
            "health" -> d("hp")?.let { Math.round(it).toString() }.orEmpty()
            "max_health" -> d("mhp")?.let { Math.round(it).toString() }.orEmpty()
            "food" -> stats["food"].orEmpty()
            "armor" -> stats["arm"].orEmpty()
            "level" -> stats["lvl"].orEmpty()
            "ping" -> stats["ping"].orEmpty()
            "server" -> stats["srv"].orEmpty()
            "held" -> stack("mh")?.let { pretty(it.id) }.orEmpty()
            "held_count" -> stack("mh")?.count?.toString().orEmpty()
            "held_durability" -> stack("mh")?.takeIf { it.max > 0 }?.durability?.toString().orEmpty()
            "held_max" -> stack("mh")?.takeIf { it.max > 0 }?.max?.toString().orEmpty()
            "offhand" -> stack("oh")?.let { pretty(it.id) }.orEmpty()
            "offhand_count" -> stack("oh")?.count?.toString().orEmpty()
            "clock" -> clockFormat.get()!!.format(Date())
            "battery" -> battery()
            else -> ""
        }
    }

    private var batteryCache = ""
    private var batteryTime = 0L

    private fun battery(): String {
        val now = System.currentTimeMillis()
        if (now - batteryTime > 30000L) {
            batteryTime = now
            batteryCache = runCatching {
                val bm = appContext?.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }?.toString()
            }.getOrNull().orEmpty()
        }
        return batteryCache
    }

    private val PLACEHOLDER = Regex("\\{([a-zA-Z_]+)\\}")

    /** "XYZ: {bx} {by} {bz}" -> "XYZ: 12 64 -3" ("?" para o que não chegou ainda). */
    fun format(template: String): String = PLACEHOLDER.replace(template) { m -> value(m.groupValues[1]).ifEmpty { "?" } }

    // ------------------------------------------------------------------ posições do HUD

    /** Posições enquanto arrasta (gravadas ao soltar). */
    private val dragPos = ConcurrentHashMap<String, FloatArray>()

    fun hudX(item: Item): Float = dragPos[item.key]?.get(0) ?: prefsOf(item.modId).getFloat("hud.${item.id}.x", item.widget?.x ?: 0f)
    fun hudY(item: Item): Float = dragPos[item.key]?.get(1) ?: prefsOf(item.modId).getFloat("hud.${item.id}.y", item.widget?.y ?: 0f)
    fun hudScale(item: Item): Float = prefsOf(item.modId).getFloat("hud.${item.id}.scale", item.widget?.scale ?: 1f)

    fun setHudPosition(item: Item, x: Float, y: Float) {
        dragPos[item.key] = floatArrayOf(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        hudChanged()
    }

    /** Fim do arraste: grava as posições. */
    fun commitHud() {
        for ((key, pos) in dragPos) {
            val item = items.firstOrNull { it.key == key } ?: continue
            val p = prefsOf(item.modId)
            p.putFloat("hud.${item.id}.x", pos[0])
            p.putFloat("hud.${item.id}.y", pos[1])
        }
        dragPos.clear()
    }

    fun setHudScale(item: Item, scale: Float) {
        prefsOf(item.modId).putFloat("hud.${item.id}.scale", scale.coerceIn(0.4f, 3f))
        hudChanged()
    }

    fun resetHud() {
        dragPos.clear()
        for (item in items) {
            if (item.widget == null) continue
            val p = prefsOf(item.modId)
            p.remove("hud.${item.id}.x")
            p.remove("hud.${item.id}.y")
            p.remove("hud.${item.id}.scale")
        }
        hudChanged()
    }

    /** Módulos ligados com widget (ordem do menu). */
    fun hudItems(): List<Item> = items.filter { it.widget != null && it.isModule && isEnabled(it) }

    fun hasWidgets(): Boolean = items.any { it.widget != null }
}
