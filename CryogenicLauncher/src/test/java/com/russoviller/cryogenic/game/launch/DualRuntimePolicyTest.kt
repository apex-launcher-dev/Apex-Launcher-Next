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
    fun horizonVersionSupportIsStrictly26_3() {
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("26.3"))
        assertTrue(DualRuntimePolicy.supportsHorizonVersion("26.3-Horizon"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion("26.1"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion("1.21.11"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion("1.20.4"))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion(""))
        assertFalse(DualRuntimePolicy.supportsHorizonVersion(null))
    }

    @Test
    fun maliValhallUsesPanvkWhenHorizonBinaryAndPreparedDataReady() {
        val gpu = parseGpuInfo("ARM", "Mali-G57 MC2")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.3",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            horizonEngineDataPresent = true,
            selectedDriverId = DEFAULT_PANVK_DRIVER_ID,
            androidApiLevel = 33,
            panvkBuiltInAvailable = true,
        )

        assertTrue(resolution.isHorizon)
        assertTrue(resolution.canLaunchHorizon)
        assertEquals(HorizonBlocker.NONE, resolution.blocker)
        assertEquals(DEFAULT_PANVK_DRIVER_LIB, resolution.recommendedVulkanLib)
        assertTrue(resolution.usePanvk)
        assertFalse(resolution.useOpenGl)
    }

    @Test
    fun adrenoRecommendsTurnipInHorizonMode() {
        val gpu = parseGpuInfo("Qualcomm", "Adreno (TM) 740")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.3",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            horizonEngineDataPresent = true,
        )

        assertTrue(resolution.isHorizon)
        assertEquals(DEFAULT_DRIVER_LIB, resolution.recommendedVulkanLib)
        assertFalse(resolution.usePanvk)
    }

    @Test
    fun missingPreparedDataRequestsHorizonPrepareInsteadOfJavaFallback() {
        val gpu = parseGpuInfo("ARM", "Mali-G57 MC2")
        val resolution = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.3",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = false,
            horizonEngineDataPresent = true,
        )

        assertEquals(RuntimeMode.HORIZON_RUST, resolution.requestedMode)
        assertFalse(resolution.isHorizon)
        assertTrue(resolution.needsResourcePrepare)
        assertEquals(HorizonBlocker.HORIZON_RESOURCES_NOT_PREPARED, resolution.blocker)
    }

    @Test
    fun blockersNeverSilentlySwitchRequestedHorizonModeToJava() {
        val gpu = parseGpuInfo("ARM", "Mali-G78")
        val modBlocked = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.3",
            modLoaders = listOf(ModLoader.FABRIC),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            horizonEngineDataPresent = true,
        )
        assertEquals(RuntimeMode.HORIZON_RUST, modBlocked.requestedMode)
        assertFalse(modBlocked.canLaunchHorizon)
        assertEquals(HorizonBlocker.JAVA_MODLOADER_PRESENT, modBlocked.blocker)

        val archBlocked = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "26.3",
            modLoaders = emptyList(),
            isArm64 = false,
            gpuInfo = gpu,
            vulkanSupported = false,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            horizonEngineDataPresent = true,
        )
        assertEquals(HorizonBlocker.NON_ARM64_DEVICE, archBlocked.blocker)

        val verBlocked = DualRuntimePolicy.resolve(
            requestedMode = RuntimeMode.HORIZON_RUST,
            mcVersion = "1.21.4",
            modLoaders = emptyList(),
            isArm64 = true,
            gpuInfo = gpu,
            vulkanSupported = true,
            horizonNativeLibPresent = true,
            horizonAssetsPresent = true,
            horizonEngineDataPresent = true,
        )
        assertEquals(HorizonBlocker.VERSION_UNSUPPORTED_BY_HORIZON, verBlocked.blocker)
    }
}
