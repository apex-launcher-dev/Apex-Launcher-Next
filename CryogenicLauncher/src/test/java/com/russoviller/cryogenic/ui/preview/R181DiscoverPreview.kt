package com.russoviller.cryogenic.ui.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.download.assets.platform.Platform
import com.russoviller.cryogenic.game.download.assets.platform.PlatformSortField
import com.russoviller.cryogenic.ui.components.CryoTab
import com.russoviller.cryogenic.ui.components.CryoTabStrip
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.DiscoverRowCard
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.DiscoverPlatformSwitch
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.DiscoverSectionTitle
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.DiscoverSortSelector
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.SearchFilter
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.PageController
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.AssetsPage
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.discoverGlass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.Alignment
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.DiscoverCommandBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w900dp-h520dp-land-xhdpi", shadows = [ShadowMMKV::class], instrumentedPackages = ["com.tencent.mmkv"])
class R181DiscoverPreview {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun discover() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        app.applicationInfo.nativeLibraryDir = app.filesDir.absolutePath
        com.russoviller.cryogenic.path.PathManager.refreshPaths(app)
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1B2B44), Color(0xFF0A1220), Color(0xFF3A4B66))))) {
                    val names = listOf("Minecraft", "Otimização", "Mods", "Shaders", "ModPack", "Texturas", "Mundos")
                    val icons = listOf(R.drawable.ic_sports_esports_outlined, R.drawable.ic_bolt, R.drawable.ic_extension_outlined, R.drawable.ic_lightbulb, R.drawable.ic_package_2_outlined, R.drawable.ic_format_paint_outlined, R.drawable.ic_public)
                    CryoTabStrip(tabs = names.mapIndexed { i, n -> CryoTab({ Icon(painterResource(icons[i]), null) }, n, i == 2, {}) })
                    Row(Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, end = 12.dp)) {
                        Column(Modifier.weight(1f)) {
                            DiscoverCommandBar(
                                modifier = Modifier.fillMaxWidth(),
                                searchName = "", onSearchNameChange = {}, onSearch = {},
                                activeFilters = 2, filtersOpen = true, onToggleFilters = {}
                            )
                            Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                DiscoverRowCard(Modifier, Platform.MODRINTH, "Fabric API", "Lightweight and modular API providing common hooks and intercompatibility measures utilized by mods using the Fabric toolchain.", null, "modmuss50", 295_000_000, null, null, false, true, {}, {}, bannerUrl = null)
                                DiscoverRowCard(Modifier, Platform.CURSEFORGE, "Sodium", "A high-performance rendering engine replacement for Minecraft, which greatly improves frame rates.", null, "jellysquid3", 259_000_000, null, null, true, false, {}, {})
                            }
                            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                                PageController(
                                    page = AssetsPage(pageNumber = 4, pageIndex = 60, totalPage = 37, isLastPage = false, data = emptyList()),
                                    onPreviousPage = {}, onNextPage = {}, onNavigatePage = {}
                                )
                            }
                        }
                        Column(Modifier.padding(start = 12.dp).width(290.dp).fillMaxHeight().discoverGlass(26.dp, strong = true)) {
                            SearchFilter(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                                enablePlatform = false,
                                searchPlatform = Platform.MODRINTH,
                                searchName = "", onSearch = {},
                                searchedMcMods = emptyList(), searchedVersions = emptyList(),
                                gameVersion = "",
                                sortField = PlatformSortField.entries.first(),
                                allCategories = emptyList(), categories = emptyList(),
                                enableModLoader = false,
                                showName = false, showSort = false,
                                header = {
                                    item {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            DiscoverSectionTitle(text = "Platform")
                                            DiscoverPlatformSwitch(modifier = Modifier.fillMaxWidth(), platform = Platform.MODRINTH, onPlatformChange = {})
                                        }
                                    }
                                    item {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            DiscoverSectionTitle(text = "Sort by")
                                            DiscoverSortSelector(modifier = Modifier.fillMaxWidth(), sortField = PlatformSortField.entries.first(), onSortFieldChange = {})
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        System.getProperty("cryo.previewDir")?.let { File(it).apply { mkdirs() } }?.let { d ->
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(d, "discover.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
