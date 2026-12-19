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
import com.russoviller.cryogenic.schematics.CryoSchematics
import com.russoviller.cryogenic.schematics.SchematicIndexSource
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.screens.content.download.schematics.SchematicsBrowser
import com.russoviller.cryogenic.ui.theme.ColorThemeType
import com.russoviller.cryogenic.ui.theme.CryogenicLauncherTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
class R196SchematicsPreview {
    @get:Rule
    val rule = createComposeRule()

    private val names = listOf(
        "Starry Night Town" to "HANGOUT_BASES", "Starwars Gamble" to "GAMBLING_BASES", "Krusty Gambler" to "GAMBLING_BASES",
        "Sponge Bob Base" to "HANGOUT_BASES", "Donut Regear" to "REGEARS", "Donut SMP AFK Area" to "FARMS", "PokeCenter Base" to "GAMBLING_BASES",
        "Ni3lz Pearl Base" to "STASHES", "Eggchans Study Room" to "HANGOUT_BASES", "Green Pearl Base" to "CONTRAPTIONS", "Japanese Temple" to "MEGA_BUILDS",
        "Mini RuneBank Base" to "GAMBLING_BASES", "Small Cozy Stash" to "STASHES", "The Royal Hall" to "MEGA_BUILDS", "Mini Library Base" to "HANGOUT_BASES"
    )

    /** Mesmo formato que a API (/index) devolve, lido pelo parser de verdade. */
    private fun posts(): List<CryoSchematics.SchematicPost> = names.mapIndexed { i, (t, c) ->
        val o = JSONObject("""{"id":"p$i","title":"$t","poster":"Fudgedy","designer":"${if (i % 3 == 0) "Horace Builder Team" else ""}","category":"${c.lowercase()}",
            "size":{"x":${40 + i * 7},"y":${20 + i},"z":${30 + i * 5}},"blockCount":${12000 + i * 3100},"downloads":${300 - i * 13},"likes":${80 - i * 3},"views":${2000 + i * 77},
            "postedAt":${1_790_000_000_000L - i * 86_400_000L},"thumbnailUrl":"https://schematicindex.com/thumb/$i.webp","imageUrls":["https://schematicindex.com/img/$i-a.webp"],
            "fileUrl":"https://schematicindex.com/files/$i.litematic","fileHash":"sha256:${"a".repeat(64)}","trendScore":${(i * 37) % 11},"starAvg":${3.5 + (i % 4) * 0.4},"starCount":${i * 2},
            "featuredOn":${if (i == 10) "\"2026-10-28\"" else "null"}}""")
        val p = SchematicIndexSource.parse(o, "schematicindex")!!
        //imagem local para a prévia (sem rede)
        CryoSchematics.SchematicPost(p.source, p.id, p.title, p.poster, p.designer, p.category, p.sizeX, p.sizeY, p.sizeZ, p.blockCount, p.downloads, p.likes, p.views,
            p.postedAt, p.description, "/home/claude/preview/schemthumbs/t$i.jpg", listOf("/home/claude/preview/schemthumbs/t$i.jpg"), p.fileUrl, p.fileHash, p.fileSize,
            p.trendScore, p.starAvg, p.starCount, p.featuredOn, p.materials)
    }

    @Test
    fun parser() {
        val p = SchematicIndexSource.parse(JSONObject("""{"id":"x1","title":"End Castle","category":"MEGA_BUILDS","size":{"x":266,"y":239,"z":259},"fileUrl":"https://schematicindex.com/f/x.litematic","imageUrls":["https://cdn.example/a.png","/img/b.png"],"materials":[{"name":"minecraft:quartz_block","count":4096}]}"""), "schematicindex")!!
        assertEquals("266×239×259", p.dimensions)
        assertEquals(2, p.imageUrls.size)
        assertEquals("https://api.schematicindex.com/img/b.png", p.imageUrls[1])
        assertEquals(1, p.materials.size)
        assertEquals(true, SchematicIndexSource.isAllowedFile(p.fileUrl!!))
        assertEquals(false, SchematicIndexSource.isAllowedFile("https://evil.example/x.litematic"))
        assertEquals(false, SchematicIndexSource.isAllowedFile("http://schematicindex.com/x.litematic"))
    }

    private fun render(name: String, compact: Boolean, theme: ColorThemeType) {
        val dir = System.getProperty("cryo.previewDir")
        assumeTrue(dir != null && File("/home/claude/preview/schemthumbs/t0.jpg").isFile)
        AllSettings.launcherColorTheme.save(theme)
        AllSettings.cryoInterface2.save(false)
        CryoSchematics.previewSet(posts())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CryogenicLauncherTheme {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2A1F45), Color(0xFF6A4E8C), Color(0xFF39477A))))) {
                    SchematicsBrowser(version = null, compact = compact)
                }
            }
        }
        repeat(6) { rule.mainClock.advanceTimeBy(500); Thread.sleep(300) }
        File(dir!!).mkdirs()
        File(dir, name).outputStream().use {
            rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun launcher() = render("r196_schem_launcher.png", false, ColorThemeType.CRYOGENIC)
    @Test fun game() = render("r196_schem_game.png", true, ColorThemeType.GALAXY)
}
