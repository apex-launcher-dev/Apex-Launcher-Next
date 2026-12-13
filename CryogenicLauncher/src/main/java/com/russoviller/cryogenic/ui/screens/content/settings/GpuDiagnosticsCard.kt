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

package com.russoviller.cryogenic.ui.screens.content.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.renderer.Renderers
import com.russoviller.cryogenic.game.renderer.mali.MaliAdvisoryKey
import com.russoviller.cryogenic.game.renderer.mali.MaliRendererAdvisor
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.screens.content.settings.layouts.CardPosition
import com.russoviller.cryogenic.ui.screens.content.settings.layouts.SettingsCard
import com.russoviller.cryogenic.ui.screens.content.settings.layouts.SettingsCardColumn
import com.russoviller.cryogenic.ui.screens.content.settings.layouts.SwitchSettingsCard
import com.russoviller.cryogenic.utils.device.GpuDetector
import com.russoviller.cryogenic.utils.device.GpuInfo
import com.russoviller.cryogenic.utils.device.MaliArchitecture
import com.russoviller.cryogenic.utils.device.VulkanCapabilities
import com.russoviller.cryogenic.utils.device.VulkanChecker
import com.russoviller.cryogenic.utils.platform.bytesToMB
import com.russoviller.cryogenic.utils.platform.getTotalMemory
import com.russoviller.cryogenic.viewmodel.shouldUseCustomVulkanDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class GpuDiagnosticSnapshot(
    val gpuInfo: GpuInfo,
    val vulkanCaps: VulkanCapabilities?,
    val totalMemoryMb: Int,
    val panvkActive: Boolean,
)

/**
 * Displays live GPU vendor, ARM Mali sub-architecture, Vulkan capabilities, PanVK status,
 * and Mali auto-tuning controls styled natively with Cryogenic's SettingsCardColumn.
 */
@Composable
fun GpuDiagnosticsCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedDriverId = AllSettings.vulkanDriver.state
    val preferSystemDriver = AllSettings.zinkPreferSystemDriver.state

    val snapshot by produceState<GpuDiagnosticSnapshot?>(
        initialValue = null,
        context,
        selectedDriverId,
        preferSystemDriver
    ) {
        value = withContext(Dispatchers.IO) {
            val gpu = GpuDetector.detectGpu()
            val driver = DriverPluginManager.getDriver(selectedDriverId)
            val useCustomDriver = shouldUseCustomVulkanDriver(!preferSystemDriver, driver)
            val panvkActive = useCustomDriver && driver.isPanvk && gpu.isMali
            val vulkan = runCatching {
                val probeCacheDir = File(context.cacheDir, "vulkan_probe").apply { mkdirs() }
                if (useCustomDriver) {
                    val nativeDir = runCatching { PathManager.DIR_NATIVE_LIB }
                        .getOrDefault(context.applicationInfo.nativeLibraryDir.orEmpty())
                    val searchPath = driver.effectiveSearchPath(nativeDir)
                    val libName = driver.libraryName.takeIf { it.isNotBlank() }
                    VulkanChecker.checkCapabilities(
                        useCustomDriver = true,
                        nativeDir = searchPath,
                        driverLib = libName,
                        driverGpu = driver.gpu.id,
                        cacheDir = probeCacheDir.absolutePath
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
            }.getOrNull()
            val totalMemMb = runCatching { getTotalMemory(context).bytesToMB().toInt() }.getOrDefault(0)
            GpuDiagnosticSnapshot(
                gpuInfo = gpu,
                vulkanCaps = vulkan,
                totalMemoryMb = totalMemMb,
                panvkActive = panvkActive
            )
        }
    }

    val autoOptimize = AllSettings.maliAutoOptimize.state
    val panvkNoMediump = AllSettings.panvkDisableMediump.state
    val panvkForceIdvs = AllSettings.panvkForceIdvs.state
    val panvkDisableWsiAfbc = AllSettings.panvkDisableWsiAfbc.state
    val zinkLazyDescriptors = AllSettings.zinkLazyDescriptors.state

    val detectedGpu = snapshot?.gpuInfo
    val showMaliToggles = detectedGpu != null && detectedGpu.isMali && autoOptimize
    val showPanvkToggles = showMaliToggles && detectedGpu!!.supportsPanvk
    val showBifrostToggle = showPanvkToggles && detectedGpu!!.maliArchitecture == MaliArchitecture.BIFROST

    SettingsCardColumn(modifier = modifier.fillMaxWidth()) {
        SettingsCard(
            modifier = Modifier.fillMaxWidth(),
            position = CardPosition.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(all = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_video_settings),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.apex_gpu_diagnostics_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.apex_gpu_diagnostics_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val current = snapshot
                if (current == null) {
                    Text(
                        text = stringResource(R.string.apex_gpu_probing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val gpu = current.gpuInfo
                    val preset = MaliRendererAdvisor.buildPreset(
                        gpuInfo = gpu,
                        vulkanCaps = current.vulkanCaps,
                        totalMemoryMb = current.totalMemoryMb,
                        androidApiLevel = Build.VERSION.SDK_INT,
                        panvkActive = current.panvkActive,
                        panvkNoMediump = panvkNoMediump,
                        panvkForceIdvs = panvkForceIdvs,
                        panvkDisableWsiAfbc = panvkDisableWsiAfbc,
                        zinkLazyDescriptors = zinkLazyDescriptors,
                    )
                    val recommendedName = Renderers.getRenderers()
                        .find { it.getUniqueIdentifier() == preset.recommendedRendererId }
                        ?.getRendererName()
                        ?: preset.recommendedRendererId

                    val rowDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    DiagnosticRow(
                        label = stringResource(R.string.apex_gpu_label_renderer),
                        value = gpu.rendererRaw.ifBlank { gpu.vendor.displayName }
                    )
                    HorizontalDivider(color = rowDividerColor)
                    DiagnosticRow(
                        label = stringResource(R.string.apex_gpu_label_vendor),
                        value = if (gpu.isMali) {
                            "${gpu.vendor.displayName} • ${gpu.maliGeneration.displayName}"
                        } else {
                            gpu.vendor.displayName
                        }
                    )
                    if (gpu.isMali) {
                        HorizontalDivider(color = rowDividerColor)
                        val kernelText = when {
                            gpu.hasMaliDeviceNode && gpu.hasDriRenderNode ->
                                "${stringResource(R.string.apex_gpu_kernel_kbase)} + /dev/dri"
                            gpu.hasMaliDeviceNode -> stringResource(R.string.apex_gpu_kernel_kbase)
                            gpu.hasDriRenderNode -> stringResource(R.string.apex_gpu_kernel_dri)
                            else -> stringResource(R.string.apex_gpu_kernel_unknown)
                        }
                        DiagnosticRow(
                            label = stringResource(R.string.apex_gpu_label_kernel),
                            value = kernelText
                        )
                    }
                    HorizontalDivider(color = rowDividerColor)
                    DiagnosticRow(
                        label = stringResource(R.string.apex_gpu_label_vulkan),
                        value = current.vulkanCaps?.let { caps ->
                            val zinkStatus = if (preset.zinkCapable) {
                                stringResource(R.string.apex_gpu_zink_ready)
                            } else {
                                stringResource(R.string.apex_gpu_zink_limited)
                            }
                            val vkDeviceSuffix = if (caps.deviceName.isNotBlank()) " (${caps.deviceName})" else ""
                            "v${caps.versionString}$vkDeviceSuffix • $zinkStatus"
                        } ?: stringResource(R.string.apex_gpu_vulkan_unavailable)
                    )
                    HorizontalDivider(color = rowDividerColor)
                    DiagnosticRow(
                        label = stringResource(R.string.apex_gpu_label_recommended),
                        value = recommendedName
                    )

                    if (preset.advisoryKeys.isNotEmpty() || preset.notes.isNotEmpty()) {
                        val advisoryShape = RoundedCornerShape(14.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(advisoryShape)
                                .background(CryoGlassColors.Deep.copy(alpha = 0.45f))
                                .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.22f), advisoryShape)
                                .padding(all = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (preset.advisoryKeys.isNotEmpty()) {
                                preset.advisoryKeys.forEach { key ->
                                    val localizedNote = resolveAdvisoryText(
                                        key = key,
                                        gpu = gpu,
                                        heapCapMb = preset.recommendedMaxHeapMb
                                    )
                                    Text(
                                        text = "• $localizedNote",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                preset.notes.forEach { note ->
                                    Text(
                                        text = "• $note",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SwitchSettingsCard(
            modifier = Modifier.fillMaxWidth(),
            position = if (showMaliToggles) CardPosition.Middle else CardPosition.Bottom,
            unit = AllSettings.maliAutoOptimize,
            title = stringResource(R.string.apex_gpu_auto_optimize_title),
            summary = stringResource(R.string.apex_gpu_auto_optimize_summary)
        )

        if (showMaliToggles) {
            SwitchSettingsCard(
                modifier = Modifier.fillMaxWidth(),
                position = if (showPanvkToggles) CardPosition.Middle else CardPosition.Bottom,
                unit = AllSettings.zinkLazyDescriptors,
                title = stringResource(R.string.apex_gpu_zink_lazy_descriptors_title),
                summary = stringResource(R.string.apex_gpu_zink_lazy_descriptors_summary)
            )
        }
        if (showPanvkToggles) {
            SwitchSettingsCard(
                modifier = Modifier.fillMaxWidth(),
                position = CardPosition.Middle,
                unit = AllSettings.panvkDisableMediump,
                title = stringResource(R.string.apex_gpu_panvk_no_mediump_title),
                summary = stringResource(R.string.apex_gpu_panvk_no_mediump_summary)
            )
            SwitchSettingsCard(
                modifier = Modifier.fillMaxWidth(),
                position = if (showBifrostToggle) CardPosition.Middle else CardPosition.Bottom,
                unit = AllSettings.panvkDisableWsiAfbc,
                title = stringResource(R.string.apex_gpu_panvk_no_wsi_afbc_title),
                summary = stringResource(R.string.apex_gpu_panvk_no_wsi_afbc_summary)
            )
            if (showBifrostToggle) {
                SwitchSettingsCard(
                    modifier = Modifier.fillMaxWidth(),
                    position = CardPosition.Bottom,
                    unit = AllSettings.panvkForceIdvs,
                    title = stringResource(R.string.apex_gpu_panvk_force_idvs_title),
                    summary = stringResource(R.string.apex_gpu_panvk_force_idvs_summary)
                )
            }
        }
    }
}

@Composable
private fun resolveAdvisoryText(
    key: MaliAdvisoryKey,
    gpu: GpuInfo,
    heapCapMb: Int?
): String = when (key) {
    MaliAdvisoryKey.MIDGARD_PROFILE -> stringResource(R.string.apex_gpu_note_midgard)
    MaliAdvisoryKey.BIFROST_PROFILE -> stringResource(R.string.apex_gpu_note_bifrost)
    MaliAdvisoryKey.VALHALL_PROFILE -> stringResource(R.string.apex_gpu_note_valhall)
    MaliAdvisoryKey.FIFTH_GEN_PROFILE -> stringResource(R.string.apex_gpu_note_fifth_gen)
    MaliAdvisoryKey.UNKNOWN_MALI_PROFILE -> stringResource(R.string.apex_gpu_note_unknown_mali)
    MaliAdvisoryKey.NON_MALI_PROFILE -> stringResource(R.string.apex_gpu_note_non_mali, gpu.vendor.displayName)
    MaliAdvisoryKey.ZINK_CAPABLE -> stringResource(R.string.apex_gpu_note_zink_capable)
    MaliAdvisoryKey.ZINK_LIMITED -> stringResource(R.string.apex_gpu_note_zink_limited)
    MaliAdvisoryKey.DRI_AVAILABLE -> stringResource(R.string.apex_gpu_note_dri_available)
    MaliAdvisoryKey.DRI_MISSING -> stringResource(R.string.apex_gpu_note_dri_missing)
    MaliAdvisoryKey.PANVK_SUPPORTED -> stringResource(R.string.apex_gpu_note_panvk_supported)
    MaliAdvisoryKey.PANVK_ACTIVE -> stringResource(R.string.apex_gpu_note_panvk_active)
    MaliAdvisoryKey.PANVK_UNSUPPORTED_MIDGARD ->
        stringResource(R.string.apex_gpu_note_panvk_unsupported_midgard, gpu.maliGeneration.displayName)
    MaliAdvisoryKey.PANVK_UNTESTED_MODEL -> stringResource(
        R.string.apex_gpu_note_panvk_untested_model,
        gpu.rendererRaw.ifBlank { "Mali-G${gpu.maliModelNumber}" }
    )
    MaliAdvisoryKey.LOW_RAM_MALI_HEAP_CAP ->
        stringResource(R.string.apex_gpu_note_low_ram_heap, heapCapMb ?: DEFAULT_LOW_RAM_HINT_MB)
    MaliAdvisoryKey.PANFROST_MIDGARD_V4_GLES2 -> stringResource(R.string.apex_gpu_note_panfrost_midgard_v4)
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private const val DEFAULT_LOW_RAM_HINT_MB = 768
