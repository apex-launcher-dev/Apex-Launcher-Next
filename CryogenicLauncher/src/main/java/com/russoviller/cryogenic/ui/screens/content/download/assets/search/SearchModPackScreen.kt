/*
 * Zalith Launcher 2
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

package com.russoviller.cryogenic.ui.screens.content.download.assets.search

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.download.assets.platform.Platform
import com.russoviller.cryogenic.game.download.assets.platform.PlatformClasses
import com.russoviller.cryogenic.game.download.assets.platform.curseforge.models.CurseForgeModpackCategory
import com.russoviller.cryogenic.game.download.assets.platform.curseforge.models.curseForgeModLoaderFilters
import com.russoviller.cryogenic.game.download.assets.platform.modrinth.models.ModrinthFeatures
import com.russoviller.cryogenic.game.download.assets.platform.modrinth.models.ModrinthModpackCategory
import com.russoviller.cryogenic.game.download.assets.platform.modrinth.models.modrinthModLoaderFilters
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.components.MarqueeText
import com.russoviller.cryogenic.ui.components.SimpleAlertDialog
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.ui.screens.TitledNavKey
import com.russoviller.cryogenic.ui.screens.content.download.assets.elements.BaseFilterLayout
import com.russoviller.cryogenic.viewmodel.AllSupportPackDisplay
import com.russoviller.cryogenic.viewmodel.EventViewModel
import com.russoviller.cryogenic.viewmodel.ModpackImportOperation
import com.russoviller.cryogenic.viewmodel.ModpackImportViewModel
import com.russoviller.cryogenic.viewmodel.sendKeepScreen

private sealed interface SelectUriOperation {
    data object None : SelectUriOperation
    /** 警告用户整合包兼容性问题 */
    data object Warning : SelectUriOperation
}

private class ModpackViewModel: ViewModel() {
    var selectOperation by mutableStateOf<SelectUriOperation>(SelectUriOperation.None)
}

@Composable
private fun rememberModpackViewModel(): ModpackViewModel {
    return viewModel(
        key = NormalNavKey.SearchModPack.toString() + "_importer"
    ) {
        ModpackViewModel()
    }
}

@Composable
fun SearchModPackScreen(
    mainScreenKey: TitledNavKey?,
    downloadScreenKey: TitledNavKey?,
    downloadModPackScreenKey: TitledNavKey,
    downloadModPackScreenCurrentKey: TitledNavKey?,
    viewModel: ModpackImportViewModel,
    eventViewModel: EventViewModel,
    swapToDownload: (Platform, projectId: String, iconUrl: String?) -> Unit = { _, _, _ -> }
) {
    val initialPlatform = remember {
        AllSettings.searchModpackPlatform.getValue()
    }

    val context = LocalContext.current
    val modpackViewModel = rememberModpackViewModel()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { uri ->
            viewModel.import(
                context = context,
                uri = uri,
                onStart = {
                    eventViewModel.sendKeepScreen(true)
                },
                onStop = {
                    eventViewModel.sendKeepScreen(false)
                }
            )
        }
    }

    SelectUriOperation(
        operation = modpackViewModel.selectOperation,
        onChanged = { modpackViewModel.selectOperation = it },
        selectedUri = {
            //允许导入任意文件，在导入整合包的流程中会对文件进行判断
            filePicker.launch("*/*")
        }
    )

    SearchAssetsScreen(
        mainScreenKey = mainScreenKey,
        parentScreenKey = downloadModPackScreenKey,
        parentCurrentKey = downloadScreenKey,
        screenKey = NormalNavKey.SearchModPack,
        currentKey = downloadModPackScreenCurrentKey,
        platformClasses = PlatformClasses.MOD_PACK,
        initialPlatform = initialPlatform,
        onPlatformChange = {
            AllSettings.searchModpackPlatform.save(it)
        },
        getCategories = { platform ->
            when (platform) {
                Platform.CURSEFORGE -> CurseForgeModpackCategory.entries
                Platform.MODRINTH -> ModrinthModpackCategory.entries
            }
        },
        enableModLoader = true,
        getModloaders = { platform ->
            when (platform) {
                Platform.CURSEFORGE -> curseForgeModLoaderFilters
                Platform.MODRINTH -> modrinthModLoaderFilters
            }
        },
        mapCategories = { platform, string ->
            when (platform) {
                Platform.MODRINTH -> {
                    ModrinthModpackCategory.entries.find { it.facetValue() == string }
                        ?: ModrinthFeatures.entries.find { it.facetValue() == string }
                }
                Platform.CURSEFORGE -> {
                    CurseForgeModpackCategory.entries.find { it.describe() == string }
                }
            }
        },
        swapToDownload = swapToDownload,
        sideActions = {
            //Importar modpack: botão grande em destaque no topo do painel
            val importing = viewModel.importOperation != ModpackImportOperation.None
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .cryoBackground(cryoGradient())
                    .border(1.5.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f), androidx.compose.foundation.shape.CircleShape)
                    .semantics { role = Role.Button }
                    .clickable(enabled = !importing) {
                        //先警告用户关于整合包的兼容性问题
                        modpackViewModel.selectOperation = SelectUriOperation.Warning
                    }
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (importing) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = CryoGlassColors.Deep
                    )
                } else {
                    androidx.compose.material3.Icon(
                        modifier = Modifier.size(22.dp),
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_unarchive_filled),
                        contentDescription = null,
                        tint = CryoGlassColors.Deep
                    )
                }
                Text(
                    text = stringResource(R.string.import_modpack),
                    style = MaterialTheme.typography.titleSmall.copy(shadow = null),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                    color = CryoGlassColors.Deep,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
fun ModpackImportWarningDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    SelectUriOperation(
        operation = SelectUriOperation.Warning,
        onChanged = { onDismiss() },
        selectedUri = onConfirm
    )
}

@Composable
private fun SelectUriOperation(
    operation: SelectUriOperation,
    onChanged: (SelectUriOperation) -> Unit,
    selectedUri: () -> Unit
) {
    when (operation) {
        is SelectUriOperation.None -> {}
        is SelectUriOperation.Warning -> {
            //警告整合包的兼容性（免责声明）
            SimpleAlertDialog(
                title = stringResource(R.string.generic_tip),
                text = {
                    Text(text = stringResource(R.string.import_modpack_tip))

                    Spacer(Modifier.height(8.dp))
                    AllSupportPackDisplay(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))

                    Text(text = stringResource(R.string.download_modpack_warning1))
                    Text(text = stringResource(R.string.download_modpack_warning2))

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.download_modpack_warning3),
                        fontWeight = FontWeight.Bold
                    )
                },
                confirmText = stringResource(R.string.generic_import),
                onCancel = {
                    onChanged(SelectUriOperation.None)
                },
                onConfirm = {
                    onChanged(SelectUriOperation.None)
                    selectedUri()
                }
            )
        }
    }
}
