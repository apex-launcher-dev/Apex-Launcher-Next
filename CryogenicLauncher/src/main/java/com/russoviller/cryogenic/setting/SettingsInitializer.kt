/*
 * Zalith Launcher 2 / Apex Launcher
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

package com.russoviller.cryogenic.setting

import android.content.Context
import android.os.Build
import com.russoviller.cryogenic.game.plugin.driver.DEFAULT_PANVK_DRIVER_ID
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.renderer.config.GlobalRendererConfigStore
import com.russoviller.cryogenic.game.renderer.mali.MaliRendererAdvisor
import com.russoviller.cryogenic.game.renderer.renderers.MobileGluesRenderer
import com.russoviller.cryogenic.utils.device.Architecture
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.platform.bytesToMB
import com.russoviller.cryogenic.utils.platform.getTotalMemory
import com.russoviller.cryogenic.utils.string.splitPreservingQuotes

private const val LWJGL_LIB_NAME_ARG = "-Dorg.lwjgl.opengl.libname="

/**
 * 初始化处理所有设置项
 * @param reloadAll 是否重新加载全部设置项
 */
fun loadAllSettings(context: Context, reloadAll: Boolean = false) {
    if (reloadAll) {
        AllSettings.reloadAll()
        return
    }

    val gpuInfo = runCatching { GpuDetector.detectGpu() }.getOrNull()
    if (AllSettings.ramAllocation.getValue() == null) {
        val ram = findBestRAMAllocation(context, gpuInfo)
        AllSettings.ramAllocation.save(ram)
    }
    val jvmArgs = AllSettings.jvmArgs.getValue()
    jvmArgs.splitPreservingQuotes().find { it.startsWith(LWJGL_LIB_NAME_ARG) }?.let { arg ->
        AllSettings.jvmArgs.save(jvmArgs.replace(arg, ""))
    }

    if (AllSettings.renderer.getValue().isEmpty() && gpuInfo != null) {
        runCatching {
            when {
                gpuInfo.isMali -> {
                    AllSettings.renderer.save(MobileGluesRenderer.getUniqueIdentifier())
                    val canUseBuiltInPanvk = !Architecture.is32BitsDevice &&
                        gpuInfo.supportsPanvk &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        DriverPluginManager.hasBuiltInPanvk(context)
                    if (canUseBuiltInPanvk) {
                        AllSettings.vulkanDriver.save(DEFAULT_PANVK_DRIVER_ID)
                        AllSettings.zinkPreferSystemDriver.save(false)
                    } else {
                        AllSettings.zinkPreferSystemDriver.save(true)
                    }
                    MaliRendererAdvisor.applyMobileGluesPreset(
                        gpuInfo = gpuInfo,
                        vulkanCaps = null,
                        store = GlobalRendererConfigStore
                    )
                }
                gpuInfo.isAdreno -> {
                    AllSettings.vulkanDriver.save(AllSettings.vulkanDriver.defaultValue)
                    AllSettings.zinkPreferSystemDriver.save(false)
                }
                else -> {
                    // PowerVR, Xclipse, or other GPUs: MobileGlues + prefer system Vulkan/GLES driver
                    AllSettings.renderer.save(MobileGluesRenderer.getUniqueIdentifier())
                    AllSettings.zinkPreferSystemDriver.save(true)
                }
            }
        }
    }
}

/**
 * This functions aims at finding the best default RAM amount,
 * according to the RAM amount of the physical device.
 * Put not enough RAM ? Minecraft will lag and crash.
 * Put too much RAM ?
 * The GC will lag, android won't be able to breathe properly.
 * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/5de6822/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/prefs/LauncherPreferences.java#L142-L154)
 * @param context Context needed to get the total memory of the device.
 * @return The best default value found.
 */
fun findBestRAMAllocation(context: Context, gpuInfo: GpuInfo? = null): Int {
    if (Architecture.is32BitsDevice) return 696

    val deviceRam = getTotalMemory(context).bytesToMB().toInt()
    val defaultRam = when {
        deviceRam < 1024 -> 296
        deviceRam < 1536 -> 448
        deviceRam < 2048 -> 656
        deviceRam < 3064 -> 936
        deviceRam < 4096 -> 1144
        deviceRam < 6144 -> 1536
        else -> 2048 //Default RAM allocation for 64 bits
    }
    val maliCap = gpuInfo?.let {
        MaliRendererAdvisor.recommendedHeapCapMb(it, deviceRam)
    }
    return if (maliCap != null) minOf(defaultRam, maliCap) else defaultRam
}
