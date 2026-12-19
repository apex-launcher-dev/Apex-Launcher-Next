package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.CmodGameAssets
import com.russoviller.cryogenic.cmod.CmodHudOverlay
import com.russoviller.cryogenic.cmod.CmodSkins
import com.russoviller.cryogenic.ui.components.XModeButton
import com.russoviller.cryogenic.ui.components.XModeSkinLayout
import com.russoviller.cryogenic.ui.components.SkinSettings
import com.russoviller.cryogenic.ui.components.rememberSkinTiles
import com.russoviller.cryogenic.ui.components.xmodeItems
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prévias das skins do menu (menu.json) e dos widgets de HUD. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w860dp-h400dp-land-xxhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class R195SkinPreview {
    @get:Rule
    val rule = createComposeRule()

    private val bg = Brush.linearGradient(listOf(Color(0xFF3A5A2A), Color(0xFF6E8F4E), Color(0xFF7FA6D6)))

    private fun outDir(): File {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null)
        return File(dir!!).apply { mkdirs() }
    }

    private fun save(name: String) {
        val dir = outDir()
        rule.mainClock.advanceTimeBy(800L)
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val modules = """
      "categories": [
        {"id": "hud", "name": "HUD", "icon": "grid"},
        {"id": "pvp", "name": "PvP", "icon": "sword"},
        {"id": "render", "name": "Render", "icon": "eye"},
        {"id": "player", "name": "Player", "icon": "user"}
      ],
      "modules": [
        {"id": "keystrokes", "name": "Keystrokes", "description": "Displays pressed keys", "icon": "keyboard", "category": "hud", "enabled": true,
         "widget": {"type": "keystrokes", "x": 0.02, "y": 0.25, "space": true},
         "settings": [{"id": "color", "type": "color", "name": "Key color", "value": "#FFFFFF"}, {"id": "cps", "type": "toggle", "name": "Show CPS", "value": true}]},
        {"id": "cps", "name": "CPS", "description": "Clicks per second", "icon": "mouse", "category": "pvp"},
        {"id": "armor", "name": "Armor Status", "description": "Armor durability", "icon": "shield", "category": "hud", "enabled": true,
         "widget": {"type": "armor", "x": 0.86, "y": 0.3, "mode": "value"},
         "settings": [{"id": "mode", "type": "choice", "name": "Mode", "options": ["Value", "Percent", "Bar"], "value": "Value"}]},
        {"id": "coords", "name": "Coordinates", "description": "Shows XYZ and facing", "icon": "map", "category": "hud", "enabled": true,
         "widget": {"type": "text", "x": 0.02, "y": 0.03, "text": "XYZ: {bx} {by} {bz}\nFacing: {facing} ({axis})\nBiome: {biome}", "accent": "#FF8A3D"}},
        {"id": "fps", "name": "FPS", "description": "Frames per second", "icon": "fps", "category": "hud", "enabled": true, "widget": {"type": "fps", "x": 0.45, "y": 0.02}},
        {"id": "direction", "name": "Direction", "description": "Compass bar", "icon": "compass", "category": "hud", "enabled": true, "widget": {"type": "compass", "x": 0.36, "y": 0.12}},
        {"id": "effects", "name": "Potion Effects", "icon": "potion", "category": "hud", "enabled": true, "widget": {"type": "effects", "x": 0.86, "y": 0.72}},
        {"id": "fullbright", "name": "Fullbright", "description": "See in the dark", "icon": "light", "category": "render",
         "settings": [{"id": "level", "type": "slider", "name": "Brightness", "min": 1, "max": 15, "step": 1, "value": 15}]},
        {"id": "night", "name": "Always Night", "icon": "moon", "category": "render"},
        {"id": "hitbox", "name": "Hitbox Color", "description": "Colored hit boxes", "icon": "target", "category": "pvp", "enabled": true},
        {"id": "physics", "name": "Item Physics", "description": "Items fall flat", "icon": "cube", "category": "render"},
        {"id": "trail", "name": "Running Trail", "description": "Trail behind you", "icon": "run", "category": "player", "enabled": true},
        {"id": "speed", "name": "Speed Meter", "icon": "speed", "category": "player"}
      ],
      "buttons": [
        {"id": "spawn", "name": "Spawn", "icon": "home", "category": "player", "action": {"type": "command", "value": "spawn"}}
      ]
    """

    private fun skinJson(layout: String, theme: String, brand: String) = "{\"layout\": \"$layout\", \"brand\": $brand, \"theme\": $theme, \"builtin\": {\"hide\": [\"cryo.log\"], \"category\": \"launcher\"}, $modules}"

    private fun setup(json: String) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        CmodSkins.testPrefsDir = File(ctx.cacheDir, "skinprefs-" + System.nanoTime()).apply { mkdirs() }
        val parsed = CmodSkins.parse("demo.client", JSONObject(json), null, ctx)
        CmodSkins.previewSet(parsed)
    }

    private fun buttons(): List<XModeButton> = listOf(
        XModeButton(R.drawable.ic_dashboard_filled, "Controles", id = "cryo.controls", panel = {}),
        XModeButton(R.drawable.ic_keyboard_filled, "Teclado", id = "cryo.keyboard", onClick = {}),
        XModeButton(R.drawable.ic_video_settings, "Resolução", id = "cryo.resolution", panel = {}),
        XModeButton(R.drawable.ic_rocket_launch_filled, "Desempenho", id = "cryo.performance", panel = {}),
        XModeButton(R.drawable.ic_terminal_outlined, "Log", id = "cryo.log", onClick = {}),
        XModeButton(R.drawable.ic_public, "ChunkBase", id = "cryo.chunkbase", panel = {})
    )

    private fun render(name: String) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(bg)) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
                    val items = xmodeItems(buttons(), emptyList(), emptyList(), null)
                    val skin = CmodSkins.skin!!
                    val tiles = rememberSkinTiles(items, skin, {}, {}, {})
                    XModeSkinLayout(skin, tiles, "CRYO-MODE", "Fechar à força", {}, {})
                }
            }
        }
        save(name)
    }

    @Test
    fun cards() {
        setup(skinJson("cards", """{"accent": "#FF7A1A", "accent2": "#FFB36B", "background": "#F0121418", "surface": "#FF1C1F25", "surfaceActive": "#FF23272E", "on": "#FF4E7A23", "off": "#FF2C3037", "radius": 14, "cardRadius": 10}""", """{"name": "MOD MENU"}"""))
        render("skin_cards.png")
    }

    @Test
    fun sidebar() {
        setup(skinJson("sidebar", """{"accent": "#FFFFFFFF", "background": "#F2161719", "background2": "#F20F1012", "surface": "#FF202226", "surfaceActive": "#FF2B2E33", "on": "#FF5AC8FA", "radius": 22, "cardRadius": 12}""", """{"name": "Hiro Client", "subtitle": "Configure built-in client mods"}"""))
        render("skin_sidebar.png")
    }

    @Test
    fun columns() {
        setup(skinJson("columns", """{"accent": "#FFD36BFF", "background": "#F0161020", "background2": "#F0120C1A", "surface": "#FF201830", "surfaceActive": "#33D36BFF", "radius": 10, "cardRadius": 8, "font": "condensed"}""", """{"name": "Cryo X"}"""))
        render("skin_columns.png")
    }

    @Test
    fun settings() {
        setup(skinJson("cards", """{"accent": "#FF2D8CFF", "background": "#F0101722"}""", """{"name": "CMod"}"""))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(bg)) {
                    val items = xmodeItems(buttons(), emptyList(), emptyList(), null)
                    val skin = CmodSkins.skin!!
                    XModeSkinLayout(skin, rememberSkinTiles(items, skin, {}, {}, {}), "CRYO-MODE", "Fechar", {}, {})
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                    SkinSettings(CmodSkins.find("demo.client", "keystrokes")!!, {}, Modifier.fillMaxSize())
                }
            }
        }
        save("skin_settings.png")
    }

    @Test
    fun hud() {
        val dir = outDir()
        val jar = File("/home/claude/mc/client-1.21.1.jar")
        assumeTrue(jar.isFile)
        CmodGameAssets.testJars(listOf(jar))
        setup(skinJson("cards", "{}", "{}"))
        CmodSkins.onStats(listOf("S", "w=1", "x=120.4", "y=64", "z=-33.7", "yaw=-91", "pitch=4", "fps=144", "k=" + (1 or 8 or 128), "cps=11", "rcps=3",
            "a0=minecraft:diamond_helmet|1|60|363", "a1=minecraft:diamond_chestplate|1|200|528", "a2=minecraft:diamond_leggings|1|400|495", "a3=minecraft:diamond_boots|1|20|429",
            "mh=minecraft:diamond_sword|1|0|1561", "oh=minecraft:golden_apple|1|0|0", "fx=minecraft:speed:1:1700,minecraft:strength:0:640", "bio=minecraft:plains", "dim=minecraft:overworld"))
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val w = 2580
        val h = 1200
        val view = CmodHudOverlay(ctx)
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF5E7F49.toInt())
        view.draw(c)
        File(dir, "skin_hud.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
