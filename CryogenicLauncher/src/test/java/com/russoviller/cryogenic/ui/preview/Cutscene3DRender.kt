package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.russoviller.cryogenic.ui.components.CutsceneScene
import com.russoviller.cryogenic.ui.components.PlayerModel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Cutscene3DRender {
    @Test
    fun frames() {
        val skin = File("src/main/assets/skin/steve.png").readBytes()
        val scene = CutsceneScene(PlayerModel.from(skin, skin, null))
        val dir = File(System.getProperty("cryo.previewDir") ?: "/tmp").apply { mkdirs() }
        val w = 1600; val h = 720
        val frames = 336 //60 fps
        for (f in 0..frames) {
            val t = 1.8f + f * (5.6f / frames)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            c.drawColor(0xFF02040A.toInt())
            CanvasDrawScope().draw(Density(2.6f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(w.toFloat(), h.toFloat())) {
                scene.draw(this, t, 7.4f, 1f, Color(0xFF9FD8FF), Color(0xFFC9A6FF))
            }
            File(dir, "cut_%03d.png".format(f)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
