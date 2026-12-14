package com.russoviller.cryogenic.game.launch

import com.russoviller.cryogenic.game.addons.modloader.ModLoader
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_DRIVER_LIB
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_LIB
import com.russoviller.cryogenic.utils.device.parseGpuInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualRuntimePolicyTest {

    @Test
    fun horizonVersionSupportMatchesModernAndDropReleases() {
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("1.21.4"))
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("1.21.11"))
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("26.1"))
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("26.3-pre1"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion("1.20.4"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion("1.12.2"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion(""))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion(null))
    }

    @Test
    fun maliValhallUsesPanvkWhenHorizonBinaryAndAssetsReady() {
        val gpu = parseGpuInfo("ARM", "Mali-G57 MC2")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.1",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            selectedDriverId = DEFAULT_PANVK_DRIVER_ID,
            androidApiLevel = 33,
            panvkBuiltInAvailable = true,
        )

        assertEquals(RuntimeMode.HORIZON_RUST, resolution.effectiveMode)
        assertEquals(RuntimeFallbackReason.NONE, resolution.fallbackReason)
        assertEquals(DEFAULT_PANVK_DRIVER_LIB, resolution.recommendedVulkanLib)
        assertTrue(resolution.usePanvk)
        assertFalse(resolution.useOpenGlFallback)
    }

    @Test
    fun adrenoRecommendsTurnipInAutoHorizonMode() {
        val gpu = parseGpuInfo("Qualcomm", "Adreno (TM) 740")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.AUTO,
            mcVersion = "1.21.5",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
        )

        assertEquals(RuntimeMode.HORIZON_RUST, resolution.effectiveMode)
        assertEquals(DEFAULT_DRIVER_LIB, resolution.recommendedVulkanLib)
        assertFalse(resolution.usePanvk)
    }

    @Test
    fun javaModLoaderFallsBackToJavaJvm() {
        val gpu = parseGpuInfo("ARM", "Mali-G78")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.AUTO,
            mcVersion = "1.21.4",
            modLoaders = listOf(ModLoader.FABRIC),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
        )

        assertEquals(RuntimeMode.JAVA_JVM, resolution.effectiveMode)
        assertEquals(RuntimeFallbackReason.JAVA_MODLOADER_PRESENT, resolution.fallbackReason)
    }

    @Test
    fun missingNativeLibraryFallsBackSafelyEvenIfHorizonForced() {
        val gpu = parseGpuInfo("Qualcomm", "Adreno (TM) 730")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.1",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = false,
            horizonAssetsPresent = true,
        )

        assertEquals(RuntimeMode.JAVA_JVM, resolution.effectiveMode)
        assertEquals(RuntimeFallbackReason.HORIZON_NATIVE_MISSING, resolution.fallbackReason)
    }

    @Test
    fun nonArm64OrLegacyVersionFallsBackToJvm() {
        val gpu = parseGpuInfo("PowerVR", "PowerVR Rogue GE8320")
        val archFallback = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.1",
            modLoaders = emptyList(),
            isArm64 = false,
            gpuInfo = gpu,
            vulkanSupported = false,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
        )
        assertEquals(RuntimeMode.JAVA_JVM, archFallback.effectiveMode)
        assertEquals(RuntimeFallbackReason.NON_ARM64_DEVICE, archFallback.fallbackReason)

        val versionFallback = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "1.20.1",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
        )
        assertEquals(RuntimeMode.JAVA_JVM, versionFallback.effectiveMode)
        assertEquals(RuntimeFallbackReason.VERSION_UNSUPPORTED_BY_HORIZON, versionFallback.fallbackReason)
    }
}
