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

package com.russoviller.cryogenic.viewmodel

import android.os.Build
import androidx.annotation.Keep
import androidx.lifecycle.ViewModel
import com.russoviller.cryogenic.game.plugin.driver.Driver
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.game.version.installed.utils.isLowerVer
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.setting.launcherMMKV
import com.russoviller.cryogenic.ui.vulkan_checker.VCOperation
import com.russoviller.cryogenic.utils.GSON
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.device.VulkanCapabilities
import com.russoviller.cryogenic.utils.device.VulkanChecker
import com.russoviller.cryogenic.utils.device.VulkanRequirements
import com.russoviller.cryogenic.utils.device.normalizeMcVersion
import com.russoviller.cryogenic.utils.device.profileSupport
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume

private const val TAG = "VulkanCheckerViewModel"
private const val KEY_VULKAN_CHECK_RECORD = "vulkanCheckRecord"
private const val PANVK_MIN_API = 31

/** Último resultado do verificador de Vulkan (MMKV multiprocesso: também funciona no processo do jogo). */
fun loadVulkanCheckRecord(): VulkanCheckRecord? = runCatching {
    launcherMMKV().getString(KEY_VULKAN_CHECK_RECORD, null)?.let { GSON.fromJson(it, VulkanCheckRecord::class.java) }
}.getOrNull()

@Keep
data class VulkanCheckRecord(
    val useTurnip: Boolean,
    val driverPath: String,
    /** 设备可支持的 Minecraft 版本范围，[Range.until] 为排他上界，null 表示无上界 */
    val supportedRanges: List<Range> = emptyList(),
    val version: Int = 0,
    /** Versão exata da API Vulkan informada pelo driver (ex.: 1.4.363) */
    val apiVersion: String? = null,
    /** Nome do driver usado (sistema, Turnip ou PanVK) */
    val driverName: String? = null,
) {
    @Keep
    data class Range(
        val since: String,
        val until: String?
    )

    /** 判断指定 Minecraft 版本是否落在已支持的版本范围内 */
    fun isSupported(mcVersion: String): Boolean {
        return supportedRanges.any { range ->
            !mcVersion.isLowerVer(range.since) &&
                    (range.until == null || mcVersion.isLowerVer(range.until))
        }
    }
}

class VulkanCheckerViewModel: ViewModel() {
    private val _vcOperation = MutableStateFlow<VCOperation>(VCOperation.None)
    val vcOperation = _vcOperation.asStateFlow()

    private val mutex = Mutex()

    var vulkanCheckerCont: (Continuation<Unit>)? = null
        private set

    fun changeOperation(operation: VCOperation) {
        _vcOperation.update { operation }
    }

    suspend fun waitForVulkanChecker(version: Version) {
        suspendCancellableCoroutine { cont ->
            vulkanCheckerCont = cont
            changeOperation(VCOperation.Tip(version))

            cont.invokeOnCancellation {
                vulkanCheckerCont = null
            }
        }
    }

    fun resumeCont() {
        vulkanCheckerCont?.resume(Unit)
        vulkanCheckerCont = null
    }

    suspend fun check(version: Version): Pair<VulkanCapabilities?, Boolean> {
        return mutex.withLock {
            val driver = DriverPluginManager.getDriver(version.getDriver())
            val useCustomDriver = shouldUseCustomVulkanDriver(
                requestUseCustomDriver = !AllSettings.zinkPreferSystemDriver.getValue(),
                driver = driver
            )
            val gpu = runCatching { GpuDetector.detectGpu() }.getOrNull()
            val canLoadPanvk = !driver.isPanvk || (
                Build.VERSION.SDK_INT >= PANVK_MIN_API &&
                    (gpu == null || !gpu.isMali || gpu.supportsPanvk)
            )
            val capabilities = if (!useCustomDriver || canLoadPanvk) {
                doCheck(useCustomDriver, driver)
            } else {
                null
            }
            saveRecord(
                VulkanCheckRecord(
                    useTurnip = useCustomDriver,
                    driverPath = driverPath(useCustomDriver, driver),
                    supportedRanges = capabilities?.profileSupport()
                        ?.filter { it.supported }
                        ?.map { VulkanCheckRecord.Range(since = it.since, until = it.until) }
                        ?: emptyList(),
                    version = VulkanRequirements.VULKAN_REQUIREMENTS_VERSION,
                    apiVersion = capabilities?.versionString,
                    driverName = if (capabilities?.isCustomDriver == true) driver.name else "System"
                )
            )
            capabilities to (capabilities?.isCustomDriver ?: false)
        }
    }

    suspend fun ensureSupported(version: Version): Boolean {
        val driver = DriverPluginManager.getDriver(version.getDriver())
        val useCustomDriver = shouldUseCustomVulkanDriver(
            requestUseCustomDriver = !AllSettings.zinkPreferSystemDriver.getValue(),
            driver = driver
        )
        val mcVersion = version.getVersionInfo()?.minecraftVersion?.let(::normalizeMcVersion)
        val path = driverPath(useCustomDriver, driver)

        loadRecord()?.takeIf { last ->
            last.version == VulkanRequirements.VULKAN_REQUIREMENTS_VERSION &&
            last.useTurnip == useCustomDriver && last.driverPath == path
        }?.let {
            if (it.apiVersion == null) runCatching { check(version) }
            return mcVersion != null && it.isSupported(mcVersion)
        }

        waitForVulkanChecker(version)
        val record = loadRecord() ?: return false
        return mcVersion != null && record.isSupported(mcVersion)
    }

    private fun driverPath(useCustomDriver: Boolean, driver: Driver): String {
        return if (useCustomDriver) "${driver.path}|${driver.libraryName}|${driver.gpu.id}" else ""
    }

    private suspend fun doCheck(useCustomDriver: Boolean, driver: Driver): VulkanCapabilities? {
        return withContext(Dispatchers.IO) {
            if (useCustomDriver) {
                val tempDir = File(PathManager.DIR_CACHE, "vulkan_temp").apply { mkdirs() }
                val searchPath = driver.effectiveSearchPath(PathManager.DIR_NATIVE_LIB)
                val libName = driver.libraryName.takeIf { it.isNotBlank() }
                VulkanChecker.checkCapabilities(
                    useCustomDriver = true,
                    nativeDir = searchPath,
                    driverLib = libName,
                    driverGpu = driver.gpu.id,
                    cacheDir = tempDir.absolutePath
                )
            } else {
                VulkanChecker.checkCapabilities(
                    useCustomDriver = false,
                    nativeDir = null,
                    driverLib = null,
                    driverGpu = null,
                    cacheDir = null
                )
            }
        }
    }

    private fun loadRecord(): VulkanCheckRecord? {
        val json = launcherMMKV().getString(KEY_VULKAN_CHECK_RECORD, null) ?: return null
        return runCatching {
            GSON.fromJson(json, VulkanCheckRecord::class.java)
        }.onFailure { e ->
            Logger.warning(TAG, "Failed to read vulkan check record", e)
        }.getOrNull()
    }

    private fun saveRecord(record: VulkanCheckRecord) {
        runCatching {
            launcherMMKV()
                .putString(KEY_VULKAN_CHECK_RECORD, GSON.toJson(record))
                .apply()
        }.onFailure { e ->
            Logger.warning(TAG, "Failed to save vulkan check record", e)
        }
    }
}

internal fun shouldUseCustomVulkanDriver(
    requestUseCustomDriver: Boolean,
    driver: Driver,
): Boolean = requestUseCustomDriver && (!driver.isLauncher || driver.isPanvk)
