package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.assistant.AiMessage
import com.russoviller.cryogenic.assistant.AssistantBrain
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.screens.content.companion.ChatPanel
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
class R200CompanionPreview {
    @get:Rule val rule = createComposeRule()

    @Test fun chat() {
        val dir = System.getProperty("cryo.previewDir"); assumeTrue(dir != null)
        AllSettings.launcherColorTheme.save(ColorThemeType.CRYOGENIC)
        AssistantBrain.messages.clear()
        AssistantBrain.messages += AiMessage(AiMessage.Role.ASSISTANT, "Oi, meu nome é Hyoka, como posso te ajudar?")
        AssistantBrain.messages += AiMessage(AiMessage.Role.USER, "Qual shader roda bem no meu celular?")
        AssistantBrain.messages += AiMessage(AiMessage.Role.ASSISTANT, "No seu aparelho a Complementary no perfil baixo roda bem. Se quiser mais FPS, tente a VanillaEX!")
        rule.setContent {
            CryogenicLauncherTheme {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF101A38), Color(0xFF3A4F8E))))) {
                    Row(Modifier.fillMaxSize().padding(12.dp)) {
                        Box(Modifier.weight(1f))
                        ChatPanel(modifier = Modifier.width(380.dp).fillMaxHeight(), onSettings = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        File(dir!!).mkdirs()
        File(dir, "r200_chat.png").outputStream().use { rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
