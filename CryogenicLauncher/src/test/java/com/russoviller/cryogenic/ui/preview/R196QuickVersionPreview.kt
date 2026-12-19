package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.screens.content.home.QuickRow
import com.russoviller.cryogenic.ui.screens.content.home.QuickVersionPanelContent
import com.russoviller.cryogenic.ui.theme.ColorThemeType
import com.russoviller.cryogenic.ui.theme.CryogenicLauncherTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w880dp-h420dp-land-xxhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class R196QuickVersionPreview {
    @get:Rule
    val rule = createComposeRule()

    private fun rows(): List<QuickRow> {
        val colors = listOf(Color(0xFFF4B6D2), Color(0xFFE8A0C8), Color(0xFFDDE6F5), Color(0xFFF0C0D8), Color(0xFF3A2A20))
        val data = listOf(
            Triple("26.3 RUSSO SURVIVAL TÉCNICO", "26.3", "Fabric"),
            Triple("26.1.2 VANILLA+", "26.1.2", "Fabric"),
            Triple("1.21.11 PVP", "1.21.11", "Fabric"),
            Triple("1.21.1 YSM", "1.21.1", "Fabric"),
            Triple("ZALITH OPTIMIZED - 26.4 v1.0", "26.4", "Fabric")
        )
        return data.mapIndexed { i, d ->
            QuickRow(d.first, d.second, d.third, i == 4, { m -> Box(m.background(Brush.linearGradient(listOf(colors[i], colors[(i + 1) % 5])))) }, {})
        }
    }

    private fun render(name: String, theme: ColorThemeType, liquid: Boolean) {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null)
        AllSettings.launcherColorTheme.save(theme)
        AllSettings.cryoInterface2.save(liquid)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CryogenicLauncherTheme {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFF7D3E6), Color(0xFFB98BC9), Color(0xFF6E86C8)))).padding(16.dp)) {
                    QuickVersionPanelContent(380.dp, rows())
                }
            }
        }
        rule.mainClock.advanceTimeBy(1200)
        File(dir!!).mkdirs()
        File(dir, name).outputStream().use {
            rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun cryogenic() = render("r196_quick_cryo.png", ColorThemeType.CRYOGENIC, false)
    @Test fun loveLiquid() = render("r196_quick_love_liquid.png", ColorThemeType.SAKURA, true)
    @Test fun iceCream() = render("r196_quick_icecream.png", ColorThemeType.GALAXY, false)
    @Test fun bloodMoon() = render("r196_quick_bloodmoon.png", ColorThemeType.BLOOD_MOON, false)
}
