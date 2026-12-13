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

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.plugin.ApkPlugin
import com.russoviller.cryogenic.game.plugin.ApkPluginManager
import com.russoviller.cryogenic.game.plugin.cacheAppIcon
import com.russoviller.cryogenic.path.GLOBAL_JSON
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.serialization.Serializable
import org.apache.commons.io.FileUtils
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

private const val TAG = "DriverPluginManager"
private const val IMPORTED_DRIVER_PREFIX = "zip_"
private const val DEFAULT_MIN_DRIVER_API = 28
private const val PANVK_MIN_API = 31
private const val BYTES_PER_MIB = 1024L * 1024L
private const val MAX_DRIVER_META_BYTES = BYTES_PER_MIB
private const val MAX_DRIVER_SO_BYTES = 64L * BYTES_PER_MIB
private const val COPY_BUFFER_BYTES = 8192

@Serializable
data class ImportedDriverMeta(
    val schemaVersion: Int = 1,
    val name: String,
    val description: String = "",
    val author: String = "",
    val packageVersion: String = "",
    val vendor: String = "",
    val driverVersion: String = "",
    val minApi: Int = DEFAULT_MIN_DRIVER_API,
    val libraryName: String,
)

/**
 * Parses AdrenoTools-compatible `meta.json` descriptors used by drivers such as `JimVulkan/mali-panvk`.
 */
fun parseImportedDriverMeta(jsonText: String): ImportedDriverMeta {
    val meta = GLOBAL_JSON.decodeFromString(ImportedDriverMeta.serializer(), jsonText)
    require(meta.name.isNotBlank()) { "Driver meta.json is missing a driver name." }
    require(meta.libraryName.isNotBlank() && meta.libraryName.endsWith(".so")) {
        "Driver meta.json must specify a valid .so libraryName."
    }
    require(!meta.libraryName.contains('/') && !meta.libraryName.contains('\\')) {
        "Driver libraryName must be a filename, not a path."
    }
    return meta
}

/**
 * Safely extracts `meta.json` and `.so` libraries from a driver ZIP while blocking zip-slip paths and oversized payloads.
 */
fun extractSafeDriverEntries(
    zipStream: InputStream,
    stagingDir: File,
    maxMetaBytes: Long = MAX_DRIVER_META_BYTES,
    maxSoBytes: Long = MAX_DRIVER_SO_BYTES,
): List<File> {
    val stagingCanonical = stagingDir.canonicalFile
    val extracted = mutableListOf<File>()
    ZipInputStream(zipStream.buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val rawName = entry.name
            require(
                !rawName.contains("..") &&
                    !rawName.startsWith("/") &&
                    !rawName.contains("\\")
            ) {
                "Unsafe path in driver archive: $rawName"
            }
            if (!entry.isDirectory) {
                val fileName = File(rawName).name
                if (fileName.isNotBlank() && (fileName == "meta.json" || fileName.endsWith(".so"))) {
                    val outFile = File(stagingDir, fileName)
                    val outCanonical = outFile.canonicalFile
                    require(outCanonical.parentFile == stagingCanonical) {
                        "Resolved driver entry escapes staging directory: $rawName"
                    }
                    val limit = if (fileName == "meta.json") maxMetaBytes else maxSoBytes
                    FileOutputStream(outFile).use { out ->
                        copyBounded(zip, out, limit, fileName)
                    }
                    extracted += outFile
                }
            }
            zip.closeEntry()
        }
    }
    return extracted
}

private fun copyBounded(
    input: InputStream,
    output: FileOutputStream,
    maxBytes: Long,
    entryLabel: String,
) {
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        require(total <= maxBytes) {
            "Driver archive entry '$entryLabel' exceeds ${maxBytes / BYTES_PER_MIB} MB safety limit."
        }
        output.write(buffer, 0, read)
    }
}

/**
 * Computes lowercase SHA-256 hex digest of a binary file for display and verification.
 */
fun computeFileSha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    file.inputStream().buffered().use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * FCL & custom AdrenoTools/PanVK Vulkan driver manager.
 */
object DriverPluginManager: ApkPluginManager() {
    private val driverList: MutableList<Driver> = mutableListOf()

    fun getDriverList(): List<Driver> = driverList.toList()

    /**
     * Returns drivers compatible with the detected GPU generation and Android API level.
     */
    fun getCompatibleDriverList(
        gpuInfo: GpuInfo = GpuDetector.detectGpu(),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): List<Driver> = driverList.filter { isCompatibleWithDevice(it, gpuInfo, sdkInt) }

    fun isCompatibleWithDevice(
        driver: Driver,
        gpuInfo: GpuInfo = GpuDetector.detectGpu(),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        if (!driver.isPanvk) return true
        if (sdkInt < PANVK_MIN_API) return false
        if (gpuInfo.isMali && !gpuInfo.supportsPanvk) return false
        return true
    }

    fun getDriver(driverId: String): Driver =
        driverList.find { it.id == driverId }
            ?: driverList.firstOrNull()
            ?: Driver(
                id = AllSettings.vulkanDriver.defaultValue,
                appName = "",
                appVersion = "",
                name = "Turnip",
                path = "",
                isLauncher = true,
                libraryName = DEFAULT_DRIVER_LIB,
                gpu = DriverGpu.ADRENO
            )

    fun hasPanvkDriver(): Boolean = driverList.any { it.isPanvk }

    fun hasBuiltInPanvk(context: Context): Boolean =
        context.applicationInfo.nativeLibraryDir
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it, DEFAULT_PANVK_DRIVER_LIB).isFile }
            ?: false

    fun defaultDriverIdForGpu(
        gpuInfo: GpuInfo = GpuDetector.detectGpu(),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String {
        if (gpuInfo.isMali && gpuInfo.supportsPanvk && sdkInt >= PANVK_MIN_API && driverList.any { it.id == DEFAULT_PANVK_DRIVER_ID }) {
            return DEFAULT_PANVK_DRIVER_ID
        }
        return AllSettings.vulkanDriver.defaultValue
    }

    /**
     * Initializes built-in Turnip and PanVK, and reloads any imported ZIP Vulkan drivers.
     */
    fun initDriver(context: Context) {
        driverList.clear()
        val nativeLibDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        driverList.add(
            Driver(
                id = AllSettings.vulkanDriver.defaultValue,
                appName = "",
                appVersion = "",
                name = "Turnip",
                path = nativeLibDir,
                isLauncher = true,
                libraryName = DEFAULT_DRIVER_LIB,
                gpu = DriverGpu.ADRENO
            )
        )
        if (nativeLibDir.isNotBlank() && File(nativeLibDir, DEFAULT_PANVK_DRIVER_LIB).isFile) {
            driverList.add(
                Driver(
                    id = DEFAULT_PANVK_DRIVER_ID,
                    appName = "JimVulkan",
                    appVersion = "Mesa 27.0.0-devel-r10",
                    name = "PanVK Mali (Mesa 27.0.0)",
                    summary = "Built-in • Mali Bifrost/Valhall/5th-Gen (API 31+) • Vulkan 1.4",
                    path = nativeLibDir,
                    isLauncher = true,
                    libraryName = DEFAULT_PANVK_DRIVER_LIB,
                    gpu = DriverGpu.MALI
                )
            )
        }
        loadImportedDrivers(context)
    }

    private fun loadImportedDrivers(context: Context) {
        val driversRoot = runCatching { PathManager.DIR_VULKAN_DRIVERS }.getOrNull() ?: return
        if (!driversRoot.isDirectory) return
        val dirs = driversRoot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: return
        for (dir in dirs) {
            val metaFile = File(dir, "meta.json")
            if (!metaFile.isFile) continue
            val meta = runCatching { parseImportedDriverMeta(metaFile.readText()) }.getOrNull() ?: continue
            val libFile = File(dir, meta.libraryName)
            if (!libFile.isFile) continue
            val id = "$IMPORTED_DRIVER_PREFIX${dir.name}"
            if (driverList.any { it.id == id }) continue

            val sha256 = runCatching { computeFileSha256Hex(libFile) }.getOrDefault("")
            val versionText = meta.driverVersion.ifBlank { meta.packageVersion }
            val summaryText = listOfNotNull(
                meta.vendor.takeIf { it.isNotBlank() },
                versionText.takeIf { it.isNotBlank() },
                meta.author.takeIf { it.isNotBlank() }?.let { "by $it" },
                if (Build.VERSION.SDK_INT < meta.minApi) {
                    context.getString(R.string.apex_driver_min_api_warning, meta.minApi)
                } else null
            ).joinToString(" • ").ifBlank { meta.description.takeIf { it.isNotBlank() } }

            val isPanvk = isPanvkDriverDescriptor(meta.libraryName, meta.name)
            driverList.add(
                Driver(
                    id = id,
                    appName = meta.author,
                    appVersion = versionText,
                    name = meta.name,
                    summary = summaryText,
                    path = dir.absolutePath,
                    isLauncher = false,
                    libraryName = meta.libraryName,
                    gpu = if (isPanvk) DriverGpu.MALI else DriverGpu.ADRENO,
                    isImportedZip = true,
                    sha256 = sha256,
                )
            )
        }
    }

    /**
     * Imports an AdrenoTools / `JimVulkan/mali-panvk` ZIP driver (`meta.json` + `.so`) into private storage.
     */
    fun importDriverZip(context: Context, uri: Uri): Driver {
        val driversRoot = PathManager.DIR_VULKAN_DRIVERS.apply { mkdirs() }
        val stagingDir = File(PathManager.DIR_CACHE, "driver_import_${System.currentTimeMillis()}")
        stagingDir.mkdirs()

        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected driver archive.")
            stream.use { input ->
                extractSafeDriverEntries(input, stagingDir)
            }

            val metaFile = File(stagingDir, "meta.json")
            require(metaFile.isFile) { "Missing meta.json inside driver archive." }
            val meta = parseImportedDriverMeta(metaFile.readText())
            require(Build.VERSION.SDK_INT >= meta.minApi) {
                "Driver requires Android API ${meta.minApi}+ (device is API ${Build.VERSION.SDK_INT})."
            }
            val gpuInfo = GpuDetector.detectGpu()
            if (isPanvkDriverDescriptor(meta.libraryName, meta.name) && gpuInfo.isMali && !gpuInfo.supportsPanvk) {
                throw IllegalArgumentException(
                    "PanVK is not supported on ${gpuInfo.maliGeneration.displayName}; Bifrost/Valhall/5th-Gen Mali is required."
                )
            }
            val libFile = File(stagingDir, meta.libraryName)
            require(libFile.isFile && libFile.length() > 0L) {
                "Missing ${meta.libraryName} inside driver archive."
            }
            val sha256 = computeFileSha256Hex(libFile)

            val safeSlug = meta.name
                .replace(Regex("""[^A-Za-z0-9._-]+"""), "_")
                .trim('_')
                .ifBlank { "custom_driver" }
            val targetDir = File(driversRoot, safeSlug)
            if (targetDir.exists()) {
                FileUtils.deleteQuietly(targetDir)
            }
            targetDir.mkdirs()
            stagingDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    file.copyTo(File(targetDir, file.name), overwrite = true)
                }
            }

            initDriver(context)
            return getDriver("$IMPORTED_DRIVER_PREFIX$safeSlug").also {
                Logger.info(TAG, "Imported custom Vulkan driver: ${it.name} (${it.libraryName}, sha256=$sha256)")
            }
        } finally {
            FileUtils.deleteQuietly(stagingDir)
        }
    }

    fun deleteImportedDriver(context: Context, driverId: String): Boolean {
        if (!driverId.startsWith(IMPORTED_DRIVER_PREFIX)) return false
        val slug = driverId.removePrefix(IMPORTED_DRIVER_PREFIX)
        val targetDir = File(PathManager.DIR_VULKAN_DRIVERS, slug)
        val deleted = FileUtils.deleteQuietly(targetDir)
        initDriver(context)
        return deleted
    }

    /**
     * 通用 FCL 插件
     */
    override fun parseApkPlugin(
        context: Context,
        info: ApplicationInfo,
        loaded: (ApkPlugin) -> Unit
    ) {
        if (info.flags and ApplicationInfo.FLAG_SYSTEM == 0) {
            val metaData = info.metaData ?: return
            if (metaData.getBoolean("fclPlugin", false)) {
                val driver = metaData.getString("driver") ?: return
                val nativeLibraryDir = info.nativeLibraryDir
                val metaLib = metaData.getString("driver_lib")?.trim()?.takeIf { it.isNotEmpty() }
                val customLib = metaLib
                    ?: File(nativeLibraryDir, DEFAULT_PANVK_DRIVER_LIB)
                        .takeIf { it.isFile }?.name
                    ?: File(nativeLibraryDir).listFiles()
                        ?.firstOrNull { it.isFile && it.name.startsWith("libvulkan_") && it.name.endsWith(".so") }
                        ?.name
                    ?: DEFAULT_DRIVER_LIB
                val metaGpu = metaData.getString("driver_gpu")
                val gpu = if (!metaGpu.isNullOrBlank()) {
                    DriverGpu.fromMeta(metaGpu)
                } else if (isPanvkDriverDescriptor(customLib, driver)) {
                    DriverGpu.MALI
                } else {
                    DriverGpu.ADRENO
                }

                val packageManager = context.packageManager
                val packageName = info.packageName
                val appName = info.loadLabel(packageManager).toString()
                val appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

                val plugin = Driver(
                    id = packageName,
                    appName = appName,
                    appVersion = appVersion,
                    name = driver,
                    summary = context.getString(R.string.settings_renderer_from_plugins, appName),
                    path = nativeLibraryDir,
                    isLauncher = false,
                    libraryName = customLib,
                    gpu = gpu
                )

                driverList.add(plugin)

                runCatching {
                    cacheAppIcon(context, info)
                    loaded(plugin)
                }
            }
        }
    }
}
