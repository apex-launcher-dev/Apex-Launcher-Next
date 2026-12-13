package com.russoviller.cryogenic.game.renderer.mali

import com.russoviller.cryogenic.game.renderer.config.ConfigScalar
import com.russoviller.cryogenic.game.renderer.config.RendererConfigStore
import com.russoviller.cryogenic.game.renderer.renderers.MobileGluesRenderer
import com.russoviller.cryogenic.utils.device.VulkanCapabilities
import com.russoviller.cryogenic.utils.device.parseGpuInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaliGpuTuningTest {
    @Test
    fun midgardPresetDisablesAngleAndCompute() {
        val gpu = parseGpuInfo("ARM", "Mali-T880")
        val preset = MaliRendererAdvisor.buildPreset(gpu)

        assertEquals(MobileGluesRenderer.getUniqueIdentifier(), preset.recommendedRendererId)
        assertEquals(ConfigScalar.IntValue(2), preset.mobileGluesOverrides["enableANGLE"])
        assertEquals(ConfigScalar.BooleanValue(false), preset.mobileGluesOverrides["enableExtComputeShader"])
        assertEquals(ConfigScalar.BooleanValue(true), preset.mobileGluesOverrides["angleDepthClearFixMode"])
        assertTrue(MaliAdvisoryKey.PANVK_UNSUPPORTED_MIDGARD in preset.advisoryKeys)
    }

    @Test
    fun bifrostPresetEnablesAngleWhenPossibleAndConservativeMultidraw() {
        val gpu = parseGpuInfo("ARM", "Mali-G76")
        val preset = MaliRendererAdvisor.buildPreset(gpu)

        assertEquals(ConfigScalar.IntValue(1), preset.mobileGluesOverrides["enableANGLE"])
        assertEquals(ConfigScalar.IntValue(64), preset.mobileGluesOverrides["maxGlslCacheSize"])
    }

    @Test
    fun fifthGenWithFullVulkanMarksZinkCapableAndUnlocksCompute() {
        val gpu = parseGpuInfo("ARM", "Immortalis-G720")
        val caps = VulkanCapabilities(
            apiVersionMajor = 1,
            apiVersionMinor = 3,
            apiVersionPatch = 260,
            extensions = emptyList(),
            features = mapOf(
                "multiDrawIndirect" to true,
                "fillModeNonSolid" to true,
            ),
            deviceName = "Immortalis-G720",
            vendorId = 0x13B5,
        )
        val preset = MaliRendererAdvisor.buildPreset(gpu, caps)

        assertTrue(preset.zinkCapable)
        assertEquals(MobileGluesRenderer.getUniqueIdentifier(), preset.recommendedRendererId)
        assertEquals(ConfigScalar.BooleanValue(true), preset.mobileGluesOverrides["enableExtComputeShader"])
        assertEquals(ConfigScalar.IntValue(128), preset.mobileGluesOverrides["maxGlslCacheSize"])
    }

    @Test
    fun nonMaliDoesNotInjectOverrides() {
        val gpu = parseGpuInfo("Qualcomm", "Adreno (TM) 740")
        val preset = MaliRendererAdvisor.buildPreset(gpu)

        assertTrue(preset.mobileGluesOverrides.isEmpty())
        assertTrue(preset.zinkEnv.isEmpty())
    }

    @Test
    fun applyMobileGluesPresetPersistsToConfigStore() {
        val gpu = parseGpuInfo("ARM", "Mali-G78")
        val store = InMemoryConfigStore()
        MaliRendererAdvisor.applyMobileGluesPreset(gpu, null, store)

        val mgId = MobileGluesRenderer.getUniqueIdentifier()
        assertEquals(ConfigScalar.IntValue(96), store.getValue(mgId, "maxGlslCacheSize"))
        assertFalse((store.getValue(mgId, "enableExtComputeShader") as ConfigScalar.BooleanValue).value)
    }

    @Test
    fun lowRamUnifiedMaliCapsHeapAndFlagsPanvkSupport() {
        val gpu = parseGpuInfo("ARM", "Mali-G57 MC2", hasMaliDeviceNode = true)
        val preset = MaliRendererAdvisor.buildPreset(
            gpuInfo = gpu,
            totalMemoryMb = 3850,
            androidApiLevel = 34,
            panvkActive = false,
        )

        assertEquals(768, preset.recommendedMaxHeapMb)
        assertTrue(MaliAdvisoryKey.LOW_RAM_MALI_HEAP_CAP in preset.advisoryKeys)
        assertTrue(MaliAdvisoryKey.PANVK_SUPPORTED in preset.advisoryKeys)
        assertEquals(640, MaliRendererAdvisor.recommendedHeapCapMb(gpu, 2900))
        assertEquals(null, MaliRendererAdvisor.recommendedHeapCapMb(gpu, 8192))
    }

    @Test
    fun activePanvkSetsCustomDriverAndBrokenFlagEvenOnBifrost() {
        val gpu = parseGpuInfo("ARM", "Mali-G76 MC4", hasMaliDeviceNode = true)
        val caps = VulkanCapabilities(
            apiVersionMajor = 1,
            apiVersionMinor = 4,
            apiVersionPatch = 300,
            extensions = emptyList(),
            features = mapOf(
                "multiDrawIndirect" to true,
                "fillModeNonSolid" to true,
            ),
            deviceName = "PanVK-G76 MC4",
            vendorId = 0x13B5,
        )
        val preset = MaliRendererAdvisor.buildPreset(
            gpuInfo = gpu,
            vulkanCaps = caps,
            panvkActive = true,
        )

        assertTrue(preset.zinkCapable)
        assertEquals("0", preset.zinkEnv["POJAV_ZINK_PREFER_SYSTEM_DRIVER"])
        assertEquals("1", preset.panvkEnv["PAN_I_WANT_A_BROKEN_VULKAN_DRIVER"])
        assertTrue(MaliAdvisoryKey.PANVK_ACTIVE in preset.advisoryKeys)
    }

    @Test
    fun untestedPanvkModelsG610G710G715EmitUntestedAdvisory() {
        val g610 = parseGpuInfo("ARM", "Mali-G610 MC6", hasMaliDeviceNode = true)
        val g715 = parseGpuInfo("ARM", "Immortalis-G715 MC11", hasMaliDeviceNode = true)
        val g720 = parseGpuInfo("ARM", "Immortalis-G720 MC12", hasMaliDeviceNode = true)

        assertTrue(g610.isPanvkUntestedModel)
        assertTrue(g715.isPanvkUntestedModel)
        assertFalse(g720.isPanvkUntestedModel)
        assertTrue(MaliAdvisoryKey.PANVK_UNTESTED_MODEL in MaliRendererAdvisor.buildPreset(g610).advisoryKeys)
        assertFalse(MaliAdvisoryKey.PANVK_UNTESTED_MODEL in MaliRendererAdvisor.buildPreset(g720).advisoryKeys)
    }

    private class InMemoryConfigStore : RendererConfigStore {
        private val map = mutableMapOf<Pair<String, String>, ConfigScalar>()
        private val enabled = mutableMapOf<Pair<String, String>, Boolean>()
        override fun getValue(rendererId: String, entryId: String): ConfigScalar? = map[rendererId to entryId]
        override fun putValue(rendererId: String, entryId: String, value: ConfigScalar) { map[rendererId to entryId] = value }
        override fun getEnabled(rendererId: String, entryId: String): Boolean? = enabled[rendererId to entryId]
        override fun putEnabled(rendererId: String, entryId: String, enabled: Boolean) { this.enabled[rendererId to entryId] = enabled }
        override fun removeEntry(rendererId: String, entryId: String) { map.remove(rendererId to entryId) }
        override fun removeRenderer(rendererId: String) { map.keys.removeAll { it.first == rendererId } }
        override fun keys(rendererId: String): Set<String> = map.keys.filter { it.first == rendererId }.map { it.second }.toSet()
    }
}
