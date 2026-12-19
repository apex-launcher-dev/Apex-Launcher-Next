package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.russoviller.cryogenic.extras.CryoLauncherLogs
import com.russoviller.cryogenic.extras.CryoLauncherLogs.Kind
import com.russoviller.cryogenic.extras.CryoLauncherLogs.LogFile
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.screens.content.extras.LogsDialogContent
import com.russoviller.cryogenic.ui.theme.ColorThemeType
import com.russoviller.cryogenic.ui.theme.CryogenicLauncherTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class R197LogsPreview {
    @get:Rule
    val rule = createComposeRule()

    private fun files(): Map<Kind, List<LogFile>> {
        val dir = File(System.getProperty("java.io.tmpdir"), "cryo_logs_preview").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val logs = (0 until 4).map { i ->
            File(dir, "log_2026-12-1${6 - i}T14-0$i-00_main.log").apply {
                writeText(buildString {
                    appendLine("================ CryogenicLauncher Log ================")
                    appendLine("▷ Version: r1.9.7")
                    repeat(30) { n -> appendLine("[2026-12-16 14:0$i:${10 + n}] [Launcher] [INFO] Loaded item $n") }
                    appendLine("[2026-12-16 14:05:00] [Schematics] [WARNING] Source schematicindex failed")
                    appendLine("[2026-12-16 14:05:01] [Startup] [ERROR] An exception occurred")
                    appendLine("java.lang.IllegalStateException: test")
                    appendLine("\tat com.russoviller.cryogenic.Foo.bar(Foo.kt:12)")
                })
                setLastModified(now - i * 3_600_000L)
            }
        }
        val crash = File(dir, "launcher_crash_2026-12-16T13-00-00.log").apply {
            writeText("================ CryogenicLauncher Crash Report ================\n▷ Time: 16/12/2026\njava.lang.NullPointerException: boom\n\tat a.b.C.d(C.kt:1)\nCaused by: java.io.IOException: x\n")
        }
        return mapOf(
            Kind.LAUNCHER to logs.mapIndexed { i, f -> LogFile(f, Kind.LAUNCHER, f.lastModified(), f.length(), i == 0) },
            Kind.CRASH to listOf(LogFile(crash, Kind.CRASH, crash.lastModified(), crash.length(), false))
        )
    }

    @Test
    fun reader() {
        val f = files()[Kind.LAUNCHER]!!.first().file
        val c = runBlocking { CryoLauncherLogs.read(f) }
        assertTrue(!c.truncated)
        assertEquals("================ CryogenicLauncher Log ================", c.lines.first())
    }

    private fun render(name: String, theme: ColorThemeType, liquid: Boolean, view: Boolean) {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null)
        AllSettings.launcherColorTheme.save(theme)
        AllSettings.cryoInterface2.save(liquid)
        val data = files()
        rule.setContent {
            CryogenicLauncherTheme {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF203050), Color(0xFF6E86C8))))) {
                    LogsDialogContent(Modifier.fillMaxSize().padding(12.dp), onDismiss = {}, preview = data)
                }
            }
        }
        rule.waitForIdle()
        if (view) {
            rule.onNodeWithText("View").performClick()
            rule.waitForIdle()
            Thread.sleep(300)
            rule.waitForIdle()
        }
        File(dir!!).mkdirs()
        File(dir, name).outputStream().use {
            rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun list() = render("r197_logs_list.png", ColorThemeType.CRYOGENIC, false, false)
    @Test fun viewer() = render("r197_logs_view.png", ColorThemeType.GALAXY, true, true)
}
