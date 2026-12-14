/*
 * Apex Launcher Next
 * Copyright (C) 2025-2026 Apex Team Launcher & contributors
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

package com.russoviller.cryogenic.game.launch

import androidx.annotation.StringRes
import com.google.gson.annotations.SerializedName
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.addons.modloader.ModLoader
import com.russoviller.cryogenic.game.horizon.HORIZON_VANILLA_VERSION
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_DRIVER_LIB
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_LIB
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.device.GpuVendor

/**
 * Separated execution engine choices in Apex Launcher Next.
 *
 * Horizon Rust is NOT a fallback engine inside Java JVM — it is a standalone native Rust/wgpu engine
 * for Minecraft 26.3 requiring its own downloaded/prepared resource set (`official_install`).
 *
 * - [JAVA_JVM]: Classic JVM + LWJGL/Pojav/Zalith runtime supporting all Minecraft versions and Java mods.
 * - [HORIZON_RUST]: Standalone native Horizon Rust engine (LGPL-3.0 / MIT Android port) for vanilla 26.3.
 */
enum class RuntimeMode(
    @param:StringRes val labelRes: Int
) {
    @SerializedName("JAVA_JVM")
    JAVA_JVM(R.string.runtime_mode_java),

    @SerializedName("HORIZON_RUST")
    HORIZON_RUST(R.string.runtime_mode_horizon);

    companion object {
        fun fromName(value: String?): RuntimeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: JAVA_JVM
    }
}

/**
 * Explicit reason why launching Horizon Rust is blocked or needs preparation.
 * Apex Launcher never silently falls back to Java JVM when [RuntimeMode.HORIZON_RUST] is chosen.
 */
enum class HorizonBlocker {
    NONE,
    USER_SELECTED_JAVA,
    NON_ARM64_DEVICE,
    VERSION_UNSUPPORTED_BY_HORIZON,
    JAVA_MODLOADER_PRESENT,
    HORIZON_NATIVE_MISSING,
    HORIZON_ENGINE_DATA_MISSING,
    HORIZON_RESOURCES_NOT_PREPARED,
    VULKAN_REQUIRED_UNAVAILABLE,
}

data class RuntimeResolution(
    val requestedMode: RuntimeMode,
    val blocker: HorizonBlocker,
    val canLaunchHorizon: Boolean,
    val needsResourcePrepare: Boolean,
    val recommendedVulkanLib: String,
    val usePanvk: Boolean,
    val useOpenGl: Boolean,
) {
    val isHorizon: Boolean get() = requestedMode == RuntimeMode.HORIZON_RUST && canLaunchHorizon
}

/**
 * Separated dual-runtime evaluator cleanly separating Java JVM and Horizon Rust (Minecraft 26.3).
 */
object DualRuntimePolicy {

    private val JAVA_MOD_LOADERS = setOf(
        ModLoader.FORGE,
        ModLoader.NEOFORGE,
        ModLoader.FABRIC,
        ModLoader.QUILT,
        ModLoader.LEGACY_FABRIC,
        ModLoader.BABRIC,
        ModLoader.OPTIFINE,
        ModLoader.LITE_LOADER,
    )

    /**
     * Horizon's Rust engine (`horizon-core::VANILLA_VERSION` & `research-lock.json`) strictly targets Minecraft 26.3.
     */
    fun supportsHorizonVersion(mcVersion: String?): Boolean {
        val raw = mcVersion?.trim()?.lowercase().orEmpty()
        if (raw.isEmpty()) return false
        val core = raw.substringBefore('-').substringBefore('+').substringBefore(' ')
        return core == HORIZON_VANILLA_VERSION
    }

    fun hasJavaModLoader(loaders: Collection<ModLoader>): Boolean =
        loaders.any { it in JAVA_MOD_LOADERS }

    fun recommendedVulkanDriverLib(
        gpuInfo: GpuInfo,
        selectedDriverId: String = "",
        androidApiLevel: Int = 34,
        panvkBuiltInAvailable: Boolean = true,
    ): Pair<String, Boolean> {
        if (selectedDriverId == DEFAULT_PANVK_DRIVER_ID && panvkBuiltInAvailable && gpuInfo.supportsPanvk && androidApiLevel >= 31) {
            return DEFAULT_PANVK_DRIVER_LIB to true
        }
        return when (gpuInfo.vendor) {
            GpuVendor.MALI -> {
                if (gpuInfo.supportsPanvk && androidApiLevel >= 31 && panvkBuiltInAvailable) {
                    DEFAULT_PANVK_DRIVER_LIB to true
                } else {
                    "" to false
                }
            }
            GpuVendor.ADRENO -> DEFAULT_DRIVER_LIB to false
            else -> "" to false
        }
    }

    fun resolve(
        requestedMode: RuntimeMode,
        mcVersion: String?,
        modLoaders: Collection<ModLoader>,
        isArm64: Boolean,
        gpuInfo: GpuInfo,
        vulkanSupported: Boolean,
        horizonNativeLibPresent: Boolean,
        horizonAssetsPresent: Boolean,
        horizonEngineDataPresent: Boolean = true,
        preferOpenGl: Boolean = false,
        forceVulkan: Boolean = false,
        selectedDriverId: String = "",
        androidApiLevel: Int = 34,
        panvkBuiltInAvailable: Boolean = true,
    ): RuntimeResolution {
        val (vulkanLib, usePanvk) = recommendedVulkanDriverLib(
            gpuInfo = gpuInfo,
            selectedDriverId = selectedDriverId,
            androidApiLevel = androidApiLevel,
            panvkBuiltInAvailable = panvkBuiltInAvailable,
        )

        if (requestedMode == RuntimeMode.JAVA_JVM) {
            return RuntimeResolution(
                requestedMode = requestedMode,
                blocker = HorizonBlocker.USER_SELECTED_JAVA,
                canLaunchHorizon = false,
                needsResourcePrepare = false,
                recommendedVulkanLib = vulkanLib,
                usePanvk = usePanvk,
                useOpenGl = false,
            )
        }

        val effectiveVulkanAvailable = vulkanSupported || usePanvk
        val useOpenGl = preferOpenGl || !effectiveVulkanAvailable

        val blocker: HorizonBlocker? = when {
            !isArm64 -> HorizonBlocker.NON_ARM64_DEVICE
            hasJavaModLoader(modLoaders) -> HorizonBlocker.JAVA_MODLOADER_PRESENT
            !supportsHorizonVersion(mcVersion) -> HorizonBlocker.VERSION_UNSUPPORTED_BY_HORIZON
            !horizonNativeLibPresent -> HorizonBlocker.HORIZON_NATIVE_MISSING
            !horizonEngineDataPresent && !horizonAssetsPresent -> HorizonBlocker.HORIZON_ENGINE_DATA_MISSING
            forceVulkan && !effectiveVulkanAvailable -> HorizonBlocker.VULKAN_REQUIRED_UNAVAILABLE
            !horizonAssetsPresent -> HorizonBlocker.HORIZON_RESOURCES_NOT_PREPARED
            else -> null
        }

        return RuntimeResolution(
            requestedMode = requestedMode,
            blocker = blocker ?: HorizonBlocker.NONE,
            canLaunchHorizon = blocker == null,
            needsResourcePrepare = blocker == HorizonBlocker.HORIZON_RESOURCES_NOT_PREPARED,
            recommendedVulkanLib = if (useOpenGl) "" else vulkanLib,
            usePanvk = if (useOpenGl) false else usePanvk,
            useOpenGl = useOpenGl,
        )
    }
}
