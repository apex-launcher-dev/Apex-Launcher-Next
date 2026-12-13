/*
 * Apex Launcher (based on Cryogenic Launcher by RussoViller & Zalith Launcher 2 by MovTery)
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.russoviller.cryogenic.game.renderer.mali

import com.russoviller.cryogenic.game.renderer.config.ConfigScalar
import com.russoviller.cryogenic.game.renderer.config.RendererConfigStore
import com.russoviller.cryogenic.game.renderer.renderers.MobileGluesRenderer
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.device.MaliArchitecture
import com.russoviller.cryogenic.utils.device.MaliGeneration
import com.russoviller.cryogenic.utils.device.VulkanCapabilities

private const val CACHE_SIZE_MIDGARD_MB = 48
private const val CACHE_SIZE_BIFROST_MB = 64
private const val CACHE_SIZE_VALHALL_MB = 96
private const val CACHE_SIZE_FIFTH_GEN_MB = 128
private const val CACHE_SIZE_DEFAULT_MB = 64
private const val LOW_RAM_3GB_THRESHOLD_MB = 3200
private const val LOW_RAM_4GB_THRESHOLD_MB = 4300
private const val LOW_RAM_3GB_MALI_HEAP_MB = 640
private const val LOW_RAM_4GB_MALI_HEAP_MB = 768
private const val MALI_PANVK_MIN_API = 31

enum class MaliAdvisoryKey {
    MIDGARD_PROFILE,
    BIFROST_PROFILE,
    VALHALL_PROFILE,
    FIFTH_GEN_PROFILE,
    UNKNOWN_MALI_PROFILE,
    NON_MALI_PROFILE,
    ZINK_CAPABLE,
    ZINK_LIMITED,
    DRI_AVAILABLE,
    DRI_MISSING,
    PANVK_SUPPORTED,
    PANVK_ACTIVE,
    PANVK_UNSUPPORTED_MIDGARD,
    PANVK_UNTESTED_MODEL,
    LOW_RAM_MALI_HEAP_CAP,
    PANFROST_MIDGARD_V4_GLES2
}

data class MaliTuningPreset(
    val recommendedRendererId: String,
    val zinkCapable: Boolean,
    val mobileGluesOverrides: Map<String, ConfigScalar>,
    val zinkEnv: Map<String, String>,
    val notes: List<String>,
    val advisoryKeys: List<MaliAdvisoryKey> = emptyList(),
    val panvkEnv: Map<String, String> = emptyMap(),
    val recommendedMaxHeapMb: Int? = null,
)

object MaliRendererAdvisor {
    fun buildPreset(
        gpuInfo: GpuInfo,
        vulkanCaps: VulkanCapabilities? = null,
        cacheDirPath: String = "",
        totalMemoryMb: Int = 0,
        androidApiLevel: Int = MALI_PANVK_MIN_API,
        panvkActive: Boolean = false,
        panvkNoMediump: Boolean = false,
        panvkForceIdvs: Boolean = false,
        panvkDisableWsiAfbc: Boolean = false,
        zinkLazyDescriptors: Boolean = false,
    ): MaliTuningPreset {
        val hasFullZinkVulkan = vulkanCaps != null &&
            vulkanCaps.isVersionSupported &&
            vulkanCaps.features["multiDrawIndirect"] == true &&
            vulkanCaps.features["fillModeNonSolid"] == true

        val zinkEnv = zinkEnvForMali(
            gpuInfo = gpuInfo,
            cacheDirPath = cacheDirPath,
            useCustomPanvkDriver = panvkActive,
            panvkNoMediump = panvkNoMediump,
            panvkForceIdvs = panvkForceIdvs,
            panvkDisableWsiAfbc = panvkDisableWsiAfbc,
            zinkLazyDescriptors = zinkLazyDescriptors,
        )
        val panvkEnv = panvkEnvForMali(
            gpuInfo = gpuInfo,
            cacheDirPath = cacheDirPath,
            panvkNoMediump = panvkNoMediump,
            panvkForceIdvs = panvkForceIdvs,
            panvkDisableWsiAfbc = panvkDisableWsiAfbc,
        )
        val heapCapMb = recommendedHeapCapMb(gpuInfo, totalMemoryMb)

        if (!gpuInfo.isMali) {
            return MaliTuningPreset(
                recommendedRendererId = MobileGluesRenderer.getUniqueIdentifier(),
                zinkCapable = hasFullZinkVulkan,
                mobileGluesOverrides = emptyMap(),
                zinkEnv = emptyMap(),
                notes = listOf("Non-Mali GPU detected (${gpuInfo.vendor.displayName}); using default launcher profile."),
                advisoryKeys = listOf(MaliAdvisoryKey.NON_MALI_PROFILE),
                panvkEnv = emptyMap(),
                recommendedMaxHeapMb = null,
            )
        }

        val notes = mutableListOf<String>()
        val advisoryKeys = mutableListOf<MaliAdvisoryKey>()
        val mgOverrides = linkedMapOf<String, ConfigScalar>()

        when (gpuInfo.maliArchitecture) {
            MaliArchitecture.MIDGARD -> {
                mgOverrides["enableANGLE"] = ConfigScalar.IntValue(2)
                mgOverrides["angleDepthClearFixMode"] = ConfigScalar.BooleanValue(true)
                mgOverrides["enableExtComputeShader"] = ConfigScalar.BooleanValue(false)
                mgOverrides["enableExtTimerQuery"] = ConfigScalar.BooleanValue(false)
                mgOverrides["maxGlslCacheSize"] = ConfigScalar.IntValue(CACHE_SIZE_MIDGARD_MB)
                mgOverrides["multidrawOrder"] = ConfigScalar.StringValue(
                    "multiarrays,unroll,multiindirect,multibasevertex,indirect,basevertex,native,compute"
                )
                notes += "Midgard profile: disabled ANGLE & compute multidraw to prevent legacy Mali-Txxx shader stalls."
                advisoryKeys += MaliAdvisoryKey.MIDGARD_PROFILE
                if (gpuInfo.maliGeneration == MaliGeneration.MIDGARD_V4) {
                    advisoryKeys += MaliAdvisoryKey.PANFROST_MIDGARD_V4_GLES2
                }
            }
            MaliArchitecture.BIFROST -> {
                mgOverrides["enableANGLE"] = ConfigScalar.IntValue(1)
                mgOverrides["angleDepthClearFixMode"] = ConfigScalar.BooleanValue(true)
                mgOverrides["enableExtComputeShader"] = ConfigScalar.BooleanValue(false)
                mgOverrides["enableExtTimerQuery"] = ConfigScalar.BooleanValue(false)
                mgOverrides["maxGlslCacheSize"] = ConfigScalar.IntValue(CACHE_SIZE_BIFROST_MB)
                mgOverrides["multidrawOrder"] = ConfigScalar.StringValue(
                    "multiindirect,multiarrays,unroll,multibasevertex,indirect,basevertex,native,compute"
                )
                notes += "Bifrost profile: enabled ANGLE depth fix and conservative multidraw fallback."
                advisoryKeys += MaliAdvisoryKey.BIFROST_PROFILE
            }
            MaliArchitecture.VALHALL -> {
                mgOverrides["enableANGLE"] = ConfigScalar.IntValue(1)
                mgOverrides["angleDepthClearFixMode"] = ConfigScalar.BooleanValue(true)
                mgOverrides["enableExtComputeShader"] = ConfigScalar.BooleanValue(false)
                mgOverrides["enableExtTimerQuery"] = ConfigScalar.BooleanValue(true)
                mgOverrides["maxGlslCacheSize"] = ConfigScalar.IntValue(CACHE_SIZE_VALHALL_MB)
                mgOverrides["multidrawOrder"] = ConfigScalar.StringValue(
                    "multiindirect,multibasevertex,multiarrays,indirect,basevertex,unroll,native,compute"
                )
                notes += "Valhall profile: balanced GLSL cache (96 MB) with multiindirect/multibasevertex priority."
                advisoryKeys += MaliAdvisoryKey.VALHALL_PROFILE
            }
            MaliArchitecture.FIFTH_GEN -> {
                mgOverrides["enableANGLE"] = ConfigScalar.IntValue(1)
                mgOverrides["angleDepthClearFixMode"] = ConfigScalar.BooleanValue(false)
                mgOverrides["enableExtComputeShader"] = ConfigScalar.BooleanValue(true)
                mgOverrides["enableExtTimerQuery"] = ConfigScalar.BooleanValue(true)
                mgOverrides["maxGlslCacheSize"] = ConfigScalar.IntValue(CACHE_SIZE_FIFTH_GEN_MB)
                mgOverrides["multidrawOrder"] = ConfigScalar.StringValue(
                    "native,multiindirect,multibasevertex,multiarrays,indirect,basevertex,unroll,compute"
                )
                notes += "5th-Gen Immortalis/Mali profile: unlocked compute shaders and 128 MB GLSL cache."
                advisoryKeys += MaliAdvisoryKey.FIFTH_GEN_PROFILE
            }
            MaliArchitecture.UNKNOWN -> {
                mgOverrides["enableANGLE"] = ConfigScalar.IntValue(1)
                mgOverrides["angleDepthClearFixMode"] = ConfigScalar.BooleanValue(true)
                mgOverrides["enableExtComputeShader"] = ConfigScalar.BooleanValue(false)
                mgOverrides["maxGlslCacheSize"] = ConfigScalar.IntValue(CACHE_SIZE_DEFAULT_MB)
                notes += "Safe generic Mali profile applied."
                advisoryKeys += MaliAdvisoryKey.UNKNOWN_MALI_PROFILE
            }
        }

        if (hasFullZinkVulkan) {
            notes += "Vulkan supports Zink / native Vulkan rendering."
            advisoryKeys += MaliAdvisoryKey.ZINK_CAPABLE
        } else if (vulkanCaps != null) {
            notes += "Vulkan lacks full Zink extensions (e.g. multiDrawIndirect/fillModeNonSolid); MobileGlues is recommended."
            advisoryKeys += MaliAdvisoryKey.ZINK_LIMITED
        }
        if (panvkActive) {
            notes += "PanVK (Mesa Vulkan over /dev/mali0 kbase) active."
            advisoryKeys += MaliAdvisoryKey.PANVK_ACTIVE
        } else if (gpuInfo.supportsPanvk && gpuInfo.hasMaliDeviceNode && androidApiLevel >= MALI_PANVK_MIN_API) {
            notes += "Device supports stock-kernel PanVK (/dev/mali0 kbase, Android 12+)."
            advisoryKeys += MaliAdvisoryKey.PANVK_SUPPORTED
        } else if (!gpuInfo.supportsPanvk && gpuInfo.maliArchitecture == MaliArchitecture.MIDGARD) {
            notes += "PanVK is not supported on ${gpuInfo.maliGeneration.displayName}; use MobileGlues or Panfrost DRM."
            advisoryKeys += MaliAdvisoryKey.PANVK_UNSUPPORTED_MIDGARD
        }
        if (gpuInfo.isPanvkUntestedModel && gpuInfo.supportsPanvk) {
            notes += "PanVK support on ${gpuInfo.rendererRaw.ifBlank { "Mali-G${gpuInfo.maliModelNumber}" }} is marked untested upstream (G610/G710/G715); verify behavior on-device."
            advisoryKeys += MaliAdvisoryKey.PANVK_UNTESTED_MODEL
        }
        if (heapCapMb != null) {
            notes += "Unified Mali memory on <=4 GB RAM: starting heap baseline ${heapCapMb} MB (editable in RAM settings)."
            advisoryKeys += MaliAdvisoryKey.LOW_RAM_MALI_HEAP_CAP
        }
        if (gpuInfo.hasDriRenderNode) {
            notes += "Kernel /dev/dri render node detected; Panfrost DRM is available."
            advisoryKeys += MaliAdvisoryKey.DRI_AVAILABLE
        } else {
            notes += "Kernel /dev/dri render node unavailable; Panfrost DRM requires custom kernel/root."
            advisoryKeys += MaliAdvisoryKey.DRI_MISSING
        }

        val recommended = MobileGluesRenderer.getUniqueIdentifier()

        return MaliTuningPreset(
            recommendedRendererId = recommended,
            zinkCapable = hasFullZinkVulkan,
            mobileGluesOverrides = mgOverrides,
            zinkEnv = zinkEnv,
            notes = notes,
            advisoryKeys = advisoryKeys,
            panvkEnv = panvkEnv,
            recommendedMaxHeapMb = heapCapMb,
        )
    }

    /**
     * Unified memory starting baseline on <= 4 GB phones where Mali GPU allocations share system RAM
     * with the JVM heap. Kept editable in game settings so heavy modpacks can raise it if needed.
     */
    fun recommendedHeapCapMb(gpuInfo: GpuInfo, totalMemoryMb: Int): Int? {
        if (!gpuInfo.isMali || totalMemoryMb <= 0) return null
        return when {
            totalMemoryMb <= LOW_RAM_3GB_THRESHOLD_MB -> LOW_RAM_3GB_MALI_HEAP_MB
            totalMemoryMb <= LOW_RAM_4GB_THRESHOLD_MB -> LOW_RAM_4GB_MALI_HEAP_MB
            else -> null
        }
    }

    fun panvkEnvForMali(
        gpuInfo: GpuInfo,
        cacheDirPath: String,
        panvkNoMediump: Boolean = false,
        panvkForceIdvs: Boolean = false,
        panvkDisableWsiAfbc: Boolean = false,
    ): Map<String, String> {
        if (!gpuInfo.supportsPanvk) return emptyMap()
        return buildMap {
            // Upstream Mesa rejects v6/v7/v9/v11/v14 without this flag; set it uniformly for all custom PanVK loads.
            put("PAN_I_WANT_A_BROKEN_VULKAN_DRIVER", "1")
            put("MESA_SHADER_CACHE_DISABLE", "false")
            put("MESA_DISK_CACHE_DATABASE", "1")
            put("MESA_SHADER_CACHE_MAX_SIZE", "256M")
            if (cacheDirPath.isNotBlank()) {
                put("MESA_SHADER_CACHE_DIR", cacheDirPath)
                put("MESA_GLSL_CACHE_DIR", cacheDirPath)
            }
            if (panvkNoMediump) {
                put("PANVK_NO_MEDIUMP", "1")
            }
            if (panvkForceIdvs) {
                put("PANVK_FORCE_IDVS", "1")
            }
            if (panvkDisableWsiAfbc) {
                put("PANVK_DEBUG", "wsi_no_afbc")
            }
        }
    }

    fun zinkEnvForMali(
        gpuInfo: GpuInfo,
        cacheDirPath: String,
        useCustomPanvkDriver: Boolean = false,
        panvkNoMediump: Boolean = false,
        panvkForceIdvs: Boolean = false,
        panvkDisableWsiAfbc: Boolean = false,
        zinkLazyDescriptors: Boolean = false,
    ): Map<String, String> {
        if (!gpuInfo.isMali) return emptyMap()
        return buildMap {
            put(
                "POJAV_ZINK_PREFER_SYSTEM_DRIVER",
                if (useCustomPanvkDriver) "0" else "1"
            )
            if (zinkLazyDescriptors) {
                put("ZINK_DESCRIPTORS", "lazy")
            }
            put("MESA_DISK_CACHE_DATABASE", "1")
            put("MESA_SHADER_CACHE_MAX_SIZE", "256M")
            if (cacheDirPath.isNotBlank()) {
                put("MESA_SHADER_CACHE_DIR", cacheDirPath)
                put("MESA_GLSL_CACHE_DIR", cacheDirPath)
            }
            if (useCustomPanvkDriver) {
                putAll(
                    panvkEnvForMali(
                        gpuInfo = gpuInfo,
                        cacheDirPath = cacheDirPath,
                        panvkNoMediump = panvkNoMediump,
                        panvkForceIdvs = panvkForceIdvs,
                        panvkDisableWsiAfbc = panvkDisableWsiAfbc,
                    )
                )
            }
        }
    }

    fun applyMobileGluesPreset(
        gpuInfo: GpuInfo,
        vulkanCaps: VulkanCapabilities?,
        store: RendererConfigStore,
    ): MaliTuningPreset {
        val preset = buildPreset(gpuInfo, vulkanCaps)
        val mgId = MobileGluesRenderer.getUniqueIdentifier()
        preset.mobileGluesOverrides.forEach { (key, value) ->
            store.putValue(mgId, key, value)
        }
        return preset
    }
}
