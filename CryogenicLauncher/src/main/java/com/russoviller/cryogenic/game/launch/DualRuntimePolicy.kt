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
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_DRIVER_LIB
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_LIB
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.device.GpuVendor

/**
 * Execution engine for launching Minecraft in Apex Launcher Next.
 *
 * - [JAVA_JVM]: Classic JVM + LWJGL/Pojav/Zalith runtime supporting all Minecraft versions and Java mods.
 * - [HORIZON_RUST]: Native Rust Horizon engine (LGPL-3.0 / MIT Android port) with Apex Control Map + PanVK/Turnip hooks.
 * - [AUTO]: Selects Horizon Rust automatically for supported vanilla/Horizon versions on ARM64 when native binaries & assets exist.
 */
enum class RuntimeMode(
    @param:StringRes val labelRes: Int
) {
    @SerializedName("JAVA_JVM")
    JAVA_JVM(R.string.runtime_mode_java),

    @SerializedName("HORIZON_RUST")
    HORIZON_RUST(R.string.runtime_mode_horizon),

    @SerializedName("AUTO")
    AUTO(R.string.runtime_mode_auto);

    companion object {
        fun fromName(value: String?): RuntimeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: JAVA_JVM
    }
}

/**
 * Reason why Horizon Rust was bypassed or fell back to Java JVM (or why OpenGL fallback was chosen).
 */
enum class RuntimeFallbackReason {
    NONE,
    USER_FORCED_JAVA,
    NON_ARM64_DEVICE,
    NO_VULKAN,
    MALI_MIDGARD_UNSUPPORTED,
    VERSION_UNSUPPORTED_BY_HORIZON,
    JAVA_MODLOADER_PRESENT,
    HORIZON_NATIVE_MISSING,
    HORIZON_ASSETS_MISSING,
}

data class RuntimeResolution(
    val requestedMode: RuntimeMode,
    val effectiveMode: RuntimeMode,
    val fallbackReason: RuntimeFallbackReason,
    val recommendedVulkanLib: String,
    val usePanvk: Boolean,
    val useOpenGlFallback: Boolean,
) {
    val isHorizon: Boolean get() = effectiveMode == RuntimeMode.HORIZON_RUST
}

/**
 * Dual-runtime decision policy unifying Java JVM and Horizon Rust (filtered LGPL-3.0/MIT core + Android optimizations).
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
     * Horizon's Rust protocol/assets target modern releases (1.21.x and 26.x+ drop numbering).
     */
    fun supportsHorizonVersion(mcVersion: String?): Boolean {
        val raw = mcVersion?.trim()?.lowercase().orEmpty()
        if (raw.isEmpty()) return false
        val core = raw.substringBefore('-').substringBefore('+').substringBefore(' ')
        val parts = core.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return false
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return when {
            major >= 26 -> true
            major == 1 && minor >= 21 -> true
            else -> false
        }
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
                effectiveMode = RuntimeMode.JAVA_JVM,
                fallbackReason = RuntimeFallbackReason.USER_FORCED_JAVA,
                recommendedVulkanLib = vulkanLib,
                usePanvk = usePanvk,
                useOpenGlFallback = false,
            )
        }

        val blocker: RuntimeFallbackReason? = when {
            !isArm64 -> RuntimeFallbackReason.NON_ARM64_DEVICE
            !horizonNativeLibPresent -> RuntimeFallbackReason.HORIZON_NATIVE_MISSING
            !horizonAssetsPresent -> RuntimeFallbackReason.HORIZON_ASSETS_MISSING
            hasJavaModLoader(modLoaders) -> RuntimeFallbackReason.JAVA_MODLOADER_PRESENT
            !supportsHorizonVersion(mcVersion) -> RuntimeFallbackReason.VERSION_UNSUPPORTED_BY_HORIZON
            gpuInfo.isMali && !gpuInfo.supportsPanvk && !vulkanSupported -> RuntimeFallbackReason.MALI_MIDGARD_UNSUPPORTED
            !vulkanSupported && vulkanLib.isEmpty() -> RuntimeFallbackReason.NO_VULKAN
            else -> null
        }

        if (blocker != null) {
            // Even when Horizon native mode was selected explicitly, fallback safely to JVM rather than crashing
            // if the ARM64 binary/assets are missing or a Java modloader is loaded.
            return RuntimeResolution(
                requestedMode = requestedMode,
                effectiveMode = RuntimeMode.JAVA_JVM,
                fallbackReason = blocker,
                recommendedVulkanLib = vulkanLib,
                usePanvk = usePanvk,
                useOpenGlFallback = false,
            )
        }

        val needsGl = !vulkanSupported && !usePanvk && vulkanLib.isEmpty()
        return RuntimeResolution(
            requestedMode = requestedMode,
            effectiveMode = RuntimeMode.HORIZON_RUST,
            fallbackReason = RuntimeFallbackReason.NONE,
            recommendedVulkanLib = vulkanLib,
            usePanvk = usePanvk,
            useOpenGlFallback = needsGl,
        )
    }
}
