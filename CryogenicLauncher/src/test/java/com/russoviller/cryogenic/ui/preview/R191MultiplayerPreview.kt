package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.screens.content.ControlDeck
import com.russoviller.cryogenic.ui.screens.content.GuidePanel
import com.russoviller.cryogenic.viewmodel.EventViewModel
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prévia da tela de Multiplayer (Terracotta) redesenhada. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w860dp-h400dp-land-xxhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class R191MultiplayerPreview {
    @get:Rule
    val rule = createComposeRule()

    private fun save(dir: String, name: String) {
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun run(liquid: Boolean) {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null)
        File(dir!!).mkdirs()
        AllSettings.cryoInterface2.save(liquid)
        AllSettings.enableTerracotta.save(true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2A1B4A), Color(0xFF7A5C9E), Color(0xFFE7B9C9))))) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ControlDeck(modifier = Modifier.weight(0.44f).fillMaxHeight(), eventViewModel = EventViewModel(), onShareLogs = {})
                        GuidePanel(modifier = Modifier.weight(0.56f).fillMaxHeight())
                    }
                }
            }
        }
        val tag = if (liquid) "liquid" else "neon"
        save(dir, "mp_${tag}_host.png")
        rule.onNodeWithText("Guest Tutorial", substring = true, ignoreCase = true).performClick()
        save(dir, "mp_${tag}_guest.png")
    }

    @Test fun liquid() = run(true)
    @Test fun neon() = run(false)
}
