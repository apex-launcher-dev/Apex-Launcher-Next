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

package com.russoviller.cryogenic.game.plugin.driver

import com.russoviller.cryogenic.game.plugin.ApkPlugin
import com.russoviller.cryogenic.game.plugin.Plugin

/** Built-in Turnip Vulkan driver library filename */
const val DEFAULT_DRIVER_LIB = "libvulkan_freedreno.so"

/** Built-in PanVK Vulkan driver id and library filename */
const val DEFAULT_PANVK_DRIVER_ID = "default panvk"
const val DEFAULT_PANVK_DRIVER_LIB = "libvulkan_panfrost.so"

/**
 * Target GPU family for a Vulkan driver plugin, used to gate native loading.
 */
enum class DriverGpu(val id: String) {
    ADRENO("adreno"),
    MALI("mali"),
    ANY("any");

    companion object {
        fun fromMeta(value: String?): DriverGpu {
            val id = value?.trim()?.lowercase()
            return entries.find { it.id == id } ?: ADRENO
        }
    }
}

class Driver(
    val id: String,
    appName: String,
    appVersion: String,
    val name: String,
    val summary: String? = null,
    val path: String,
    val isLauncher: Boolean,
    val libraryName: String = DEFAULT_DRIVER_LIB,
    val gpu: DriverGpu = DriverGpu.ADRENO,
    val isImportedZip: Boolean = false,
    val sha256: String = "",
): ApkPlugin(
    packageName = id,
    appName = appName,
    appVersion = appVersion
), Plugin {
    val isPanvk: Boolean
        get() = isPanvkDriverDescriptor(libraryName = libraryName, driverName = name)

    fun effectiveSearchPath(appNativeLibDir: String): String {
        if (path.isBlank() || path == appNativeLibDir || appNativeLibDir.isBlank()) return path
        return "$path:$appNativeLibDir"
    }

    override fun getIdentifier(): String = id
    override fun getNativeLibPath(): String = path
}

/**
 * Identifies whether a Vulkan driver metadata descriptor targets PanVK / Panfrost.
 */
fun isPanvkDriverDescriptor(libraryName: String, driverName: String): Boolean =
    libraryName.contains("panfrost", ignoreCase = true) ||
        driverName.contains("PanVK", ignoreCase = true)
