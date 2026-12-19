package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.CmodClientMenu
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle
import com.russoviller.cryogenic.cmod.api.CryoModPrefs
import com.russoviller.cryogenic.ui.components.XModeBarLayout
import com.russoviller.cryogenic.ui.components.XModeButton
import com.russoviller.cryogenic.ui.components.XModeGridLayout
import com.russoviller.cryogenic.ui.components.XModeListLayout
import com.russoviller.cryogenic.ui.components.xmodeItems
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prévias da API 4: menu de client (Views) e os layouts do Cryo-Mode para CryoMods. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w860dp-h400dp-land-xxhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class R195ClientMenuPreview {
    @get:Rule
    val rule = createComposeRule()

    private class MemPrefs : CryoModPrefs {
        val m = HashMap<String, String>()
        override fun getString(key: String, def: String?) = m[key] ?: def
        override fun getInt(key: String, def: Int) = m[key]?.toIntOrNull() ?: def
        override fun getLong(key: String, def: Long) = m[key]?.toLongOrNull() ?: def
        override fun getFloat(key: String, def: Float) = m[key]?.toFloatOrNull() ?: def
        override fun getBoolean(key: String, def: Boolean) = m[key]?.toBooleanStrictOrNull() ?: def
        override fun putString(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun putInt(key: String, value: Int) { m[key] = value.toString() }
        override fun putLong(key: String, value: Long) { m[key] = value.toString() }
        override fun putFloat(key: String, value: Float) { m[key] = value.toString() }
        override fun putBoolean(key: String, value: Boolean) { m[key] = value.toString() }
        override fun contains(key: String) = key in m
        override fun remove(key: String) { m.remove(key) }
        override fun keys(): MutableSet<String> = m.keys
        override fun clear() = m.clear()
    }

    private fun save(name: String) {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null)
        rule.mainClock.advanceTimeBy(800L)
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir!!).mkdirs()
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val bg = Brush.linearGradient(listOf(Color(0xFF3A5A2A), Color(0xFF6E8F4E), Color(0xFF7FA6D6)))

    @Test
    fun clientMenu() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
                    val ctx = LocalContext.current
                    AndroidView(modifier = Modifier.size(560.dp, 300.dp), factory = {
                        val menu = CmodClientMenu(ctx, MemPrefs(), { it() }, "CMod", "Cryogenic X")
                        menu.page("perf", "Performance", "Otimize seu jogo para mais FPS!", "bolt")
                            .toggle("ultra", "Modo Ultra FPS", true)
                            .toggle("low", "Modo Low Graphics", false)
                            .toggle("tex", "Texturas Simplificadas", true)
                            .slider("rd", "Distância de Renderização", 2f, 32f, 8f, " chunks")
                            .info("Melhore seu desempenho no jogo!")
                        menu.page("stab", "Estabilidade", "Deixe seu jogo mais estável!", "shield")
                        menu.page("music", "Música", null, "music")
                        menu.page("mobs", "Mobs", null, "paw")
                        menu.page("visual", "Visual", null, "eye")
                            .choice("theme", "Cor do Tema", arrayOf("Azul", "Roxo", "Verde"), 0)
                        menu.page("cfg", "Configurações", null, "gear")
                        menu.page("about", "Sobre", null, "info")
                        menu.getView()
                    })
                }
            }
        }
        save("cmenu_perf.png")
    }

    private fun buttons(): List<XModeButton> = listOf(
        XModeButton(R.drawable.ic_settings_filled, "Controles", panel = {}),
        XModeButton(R.drawable.ic_keyboard_filled, "Teclado", onClick = {}),
        XModeButton(R.drawable.ic_video_settings, "Resolução", panel = {}),
        XModeButton(R.drawable.ic_bolt, "Desempenho", panel = {}),
        XModeButton(R.drawable.ic_music_note, "Música", active = true, panel = {}),
        XModeButton(R.drawable.ic_public, "ChunkBase", panel = {}),
        XModeButton(R.drawable.ic_cmenu_palette, "Texturas", panel = {}),
        XModeButton(R.drawable.ic_cmenu_cube, "Shaders", panel = {})
    )

    private fun layout(name: String, kind: Int) {
        val style = CryoMenuStyle().layout(kind).colors(0xFF2F8CFF.toInt(), 0xFF8A5CFF.toInt()).label("CMOD").cornerRadius(18f)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(bg).background(Color.Black.copy(alpha = 0.4f))) {
                    val b = buttons()
                    val items = xmodeItems(b.take(2), b.drop(2).take(4), b.drop(6), null)
                    when (kind) {
                        CryoMenuStyle.LAYOUT_LIST -> XModeListLayout(items, style, "CMOD", "Forçar fechamento", {}, {}, Modifier.align(Alignment.CenterStart))
                        CryoMenuStyle.LAYOUT_GRID -> XModeGridLayout(items, style, "CMOD", "Forçar fechamento", {}, {}, Modifier.align(Alignment.Center))
                        else -> XModeBarLayout(items, style, "CMOD", {}, {}, Modifier.align(Alignment.BottomCenter).padding(8.dp))
                    }
                }
            }
        }
        save(name)
    }

    @Test fun layoutList() = layout("xmode_list.png", CryoMenuStyle.LAYOUT_LIST)
    @Test fun layoutGrid() = layout("xmode_grid.png", CryoMenuStyle.LAYOUT_GRID)
    @Test fun layoutBar() = layout("xmode_bar.png", CryoMenuStyle.LAYOUT_BAR)
}
