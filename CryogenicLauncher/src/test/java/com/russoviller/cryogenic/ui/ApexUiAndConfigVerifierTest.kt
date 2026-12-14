package com.russoviller.cryogenic.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.russoviller.cryogenic.BuildConfig
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.legal.CryoLicenseCard
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.setting.findBestRAMAllocation
import com.russoviller.cryogenic.ui.components.CryoAnimatedLogo
import com.russoviller.cryogenic.ui.components.CryoAnimatedTitle
import com.russoviller.cryogenic.ui.components.CryoLogo
import com.russoviller.cryogenic.ui.components.CryoTheme
import com.russoviller.cryogenic.ui.preview.ShadowMMKV
import com.russoviller.cryogenic.ui.screens.content.settings.CryoUpdateCard
import com.russoviller.cryogenic.ui.screens.content.settings.GpuDiagnosticsCard
import com.russoviller.cryogenic.ui.theme.ColorThemeType
import com.russoviller.cryogenic.ui.theme.launcherColorScheme
import com.russoviller.cryogenic.utils.device.GpuVendor
import com.russoviller.cryogenic.utils.device.MaliArchitecture
import com.russoviller.cryogenic.utils.device.parseGpuInfo
import com.russoviller.cryogenic.viewmodel.cryoVersionCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated UI + GPU Logic Verifier: renders key Apex branding & GPU diagnostic composables
 * across compact/phone/tablet widths and verifies GPU parsing, RAM advisor, and update versioning.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w800dp-h450dp-land-xhdpi",
    shadows = [ShadowMMKV::class],
    instrumentedPackages = ["com.tencent.mmkv"]
)
class ApexUiAndConfigVerifierTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersApexBrandingAndDiagnosticsAcrossScreenWidthsWithoutCrash() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.applicationInfo.nativeLibraryDir = ctx.filesDir.absolutePath
        PathManager.refreshPaths(ctx)
        DriverPluginManager.initDriver(ctx)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    listOf(320.dp, 640.dp, 1024.dp).forEach { targetWidth ->
                        Box(modifier = Modifier.width(targetWidth)) {
                            Column {
                                CryoLogo(floating = true)
                                CryoAnimatedLogo()
                                CryoAnimatedTitle(text = "APEX")
                                CryoUpdateCard(checkUpdate = {}, openLink = {})
                                CryoLicenseCard(openLink = {})
                                GpuDiagnosticsCard()
                            }
                        }
                    }
                }
            }
        }
        repeat(3) {
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun gpuParserIdentifiesMaliAdrenoPowerVrAndXclipseAccurately() {
        val g57 = parseGpuInfo("ARM", "Mali-G57 MC2", hasMaliDeviceNode = true)
        assertEquals(GpuVendor.MALI, g57.vendor)
        assertEquals(MaliArchitecture.VALHALL, g57.maliArchitecture)
        assertTrue(g57.supportsPanvk)

        val t880 = parseGpuInfo("ARM", "Mali-T880", hasMaliDeviceNode = true)
        assertEquals(GpuVendor.MALI, t880.vendor)
        assertEquals(MaliArchitecture.MIDGARD, t880.maliArchitecture)
        assertTrue(!t880.supportsPanvk)

        val adreno = parseGpuInfo("Qualcomm", "Adreno (TM) 740")
        assertEquals(GpuVendor.ADRENO, adreno.vendor)

        val powerVr = parseGpuInfo("Imagination Technologies", "PowerVR Rogue GE8320")
        assertEquals(GpuVendor.POWERVR, powerVr.vendor)

        val xclipse = parseGpuInfo("Samsung Electronics", "Samsung Xclipse 940")
        assertEquals(GpuVendor.XCLIPSE, xclipse.vendor)
    }

    @Test
    fun ramAllocationAndVersionUpgradeMathAreConsistent() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bestRam = findBestRAMAllocation(ctx, parseGpuInfo("ARM", "Mali-G57 MC2"))
        assertTrue(bestRam > 0)

        DriverPluginManager.initDriver(ctx)
        assertTrue(DriverPluginManager.getDriverList().isNotEmpty())
        assertEquals(AllSettings.vulkanDriver.defaultValue, AllSettings.vulkanDriver.getValue())

        val v300 = cryoVersionCode("3.0.0")
        val v301 = cryoVersionCode("3.0.1")
        assertNotNull(v300)
        assertNotNull(v301)
        assertTrue(v300!! < v301!!)
        assertNotNull(cryoVersionCode(BuildConfig.VERSION_NAME))
        assertEquals(DEFAULT_PANVK_DRIVER_ID, "default panvk")
    }

    @Test
    fun localizedStringsFormatSafelyInEnglishAndIndonesian() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val idConfig = Configuration(base.resources.configuration).apply { setLocale(java.util.Locale("in")) }
        val idCtx = base.createConfigurationContext(idConfig)

        listOf(base, idCtx).forEach { ctx ->
            assertTrue(ctx.getString(R.string.apex_gpu_note_panvk_supported).isNotBlank())
            assertTrue(ctx.getString(R.string.apex_about_based_on).contains("RussoViller"))
            assertTrue(ctx.getString(R.string.game_vulkan_check_turnip, "true (PanVK)").contains("PanVK"))
            assertTrue(ctx.getString(R.string.apex_gpu_note_low_ram_heap, 768).contains("768"))
            assertTrue(ctx.getString(R.string.cryo_theme_apex_crimson).contains("Charcoal Red"))
        }
    }

    @Test
    fun defaultThemeIsCharcoalRed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(ColorThemeType.APEX_CRIMSON, AllSettings.launcherColorTheme.defaultValue)

        val defaultSpec = CryoTheme.spec
        assertTrue("Expected crimson accent red > blue", defaultSpec.ice.red > defaultSpec.ice.blue)
        assertTrue("Expected neutral dark charcoal base", defaultSpec.deep.red < 0.15f && defaultSpec.deep.blue < 0.15f)

        val scheme = launcherColorScheme(
            context = ctx,
            colorTheme = ColorThemeType.APEX_CRIMSON,
            darkTheme = true,
            customColor = androidx.compose.ui.graphics.Color(0xFFDB324B),
            customPaletteStyle = com.materialkolor.PaletteStyle.Fidelity,
            dynamicColor = false
        )
        assertTrue("Expected crimson primary in dark scheme", scheme.primary.red > scheme.primary.blue)
        assertTrue("Expected dark charcoal background", scheme.background.red < 0.15f && scheme.background.blue < 0.15f)
    }
}
