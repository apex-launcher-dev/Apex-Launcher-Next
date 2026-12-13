package com.russoviller.cryogenic.game.plugin.driver

import com.russoviller.cryogenic.utils.device.parseGpuInfo
import com.russoviller.cryogenic.viewmodel.shouldUseCustomVulkanDriver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

class DriverMetaTest {
    @Test
    fun parsesJimVulkanMaliPanvkMetaJson() {
        val sampleJson = """
            {
              "schemaVersion": 1,
              "name": "PanVK Mali Bifrost and Valhall (kbase) (Mesa 27.0.0-devel-abc123)",
              "description": "PanVK for Mali Bifrost and Valhall GPUs on the stock Arm kbase kernel driver.",
              "author": "JimVulkan",
              "packageVersion": "10",
              "vendor": "Mesa",
              "driverVersion": "Vulkan 1.3.310",
              "minApi": 31,
              "libraryName": "libvulkan_panfrost.so"
            }
        """.trimIndent()

        val meta = parseImportedDriverMeta(sampleJson)
        assertEquals("JimVulkan", meta.author)
        assertEquals(31, meta.minApi)
        assertEquals("libvulkan_panfrost.so", meta.libraryName)
        assertEquals("Vulkan 1.3.310", meta.driverVersion)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTraversalLibraryName() {
        val badJson = """
            {
              "name": "Bad Driver",
              "libraryName": "../libvulkan_panfrost.so"
            }
        """.trimIndent()

        parseImportedDriverMeta(badJson)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZipSlipArchiveEntry() {
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("../../libvulkan_panfrost.so"))
                zip.write("evil".toByteArray())
                zip.closeEntry()
            }
            baos.toByteArray()
        }
        val dir = createTempDirectory("zip_slip_test").toFile()
        try {
            extractSafeDriverEntries(ByteArrayInputStream(zipBytes), dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedSoArchiveEntry() {
        val payload = ByteArray(2048) { 0x42 }
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("libvulkan_panfrost.so"))
                zip.write(payload)
                zip.closeEntry()
            }
            baos.toByteArray()
        }
        val dir = createTempDirectory("zip_bomb_test").toFile()
        try {
            extractSafeDriverEntries(ByteArrayInputStream(zipBytes), dir, maxSoBytes = 1024L)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun extractsSafeZipAndComputesSha256Digest() {
        val soPayload = "ELF_PANVK_MOCK_BINARY".toByteArray()
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(soPayload)
            .joinToString("") { "%02x".format(it) }

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("meta.json"))
                zip.write("""{"name":"PanVK Test","libraryName":"libvulkan_panfrost.so","minApi":31}""".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("arm64-v8a/libvulkan_panfrost.so"))
                zip.write(soPayload)
                zip.closeEntry()
            }
            baos.toByteArray()
        }

        val dir = createTempDirectory("zip_ok_test").toFile()
        try {
            val extracted = extractSafeDriverEntries(ByteArrayInputStream(zipBytes), dir)
            assertEquals(2, extracted.size)
            val soFile = File(dir, "libvulkan_panfrost.so")
            assertTrue(soFile.isFile)
            assertEquals(expectedSha, computeFileSha256Hex(soFile))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun panvkDriverBlockedOnMidgardAndPreApi31() {
        val panvkDriver = Driver(
            id = "zip_panvk",
            appName = "JimVulkan",
            appVersion = "1.4",
            name = "PanVK Mali",
            path = "/tmp/panvk",
            isLauncher = false,
            libraryName = "libvulkan_panfrost.so",
            isImportedZip = true,
        )
        val midgard = parseGpuInfo("ARM", "Mali-T880", hasMaliDeviceNode = true)
        val valhall = parseGpuInfo("ARM", "Mali-G78", hasMaliDeviceNode = true)

        assertFalse(DriverPluginManager.isCompatibleWithDevice(panvkDriver, gpuInfo = midgard, sdkInt = 34))
        assertFalse(DriverPluginManager.isCompatibleWithDevice(panvkDriver, gpuInfo = valhall, sdkInt = 30))
        assertTrue(DriverPluginManager.isCompatibleWithDevice(panvkDriver, gpuInfo = valhall, sdkInt = 34))
    }

    @Test
    fun builtInPanvkEnabledInVulkanCheckerWhenCustomDriverAllowed() {
        val builtInPanvk = Driver(
            id = DEFAULT_PANVK_DRIVER_ID,
            appName = "JimVulkan",
            appVersion = "Mesa 27.0.0-devel-r10",
            name = "PanVK Mali (Mesa 27.0.0)",
            path = "/data/app/lib/arm64",
            isLauncher = true,
            libraryName = DEFAULT_PANVK_DRIVER_LIB,
            gpu = DriverGpu.MALI,
        )
        val builtInTurnip = Driver(
            id = "default turnip",
            appName = "",
            appVersion = "",
            name = "Turnip",
            path = "/data/app/lib/arm64",
            isLauncher = true,
            libraryName = DEFAULT_DRIVER_LIB,
            gpu = DriverGpu.ADRENO,
        )

        assertTrue(shouldUseCustomVulkanDriver(requestUseCustomDriver = true, driver = builtInPanvk))
        assertFalse(shouldUseCustomVulkanDriver(requestUseCustomDriver = false, driver = builtInPanvk))
        assertFalse(shouldUseCustomVulkanDriver(requestUseCustomDriver = true, driver = builtInTurnip))
    }
}
