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

package com.russoviller.cryogenic.ui.screens.content.versions

import com.russoviller.cryogenic.ui.components.CryoOutlinedButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.widthIn
import com.russoviller.cryogenic.ui.screens.content.elements.isVersionNameInvalid
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.UltraActionCard
import com.russoviller.cryogenic.ui.components.UltraChip
import com.russoviller.cryogenic.ui.components.UltraHeader
import com.russoviller.cryogenic.ui.components.UltraIconButton
import com.russoviller.cryogenic.ui.components.UltraIconTile
import com.russoviller.cryogenic.ui.components.UltraStat
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.components.rememberUltraPress
import com.russoviller.cryogenic.ui.components.ultraInset
import com.russoviller.cryogenic.ui.components.ultraPanel
import com.russoviller.cryogenic.ui.components.ultraShape
import com.russoviller.cryogenic.ui.screens.content.elements.VersionIconImage
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.context.copyLocalFile
import com.russoviller.cryogenic.contract.MediaPickerContract
import com.russoviller.cryogenic.coroutine.Task
import com.russoviller.cryogenic.coroutine.TaskSystem
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.game.version.installed.VersionFolders
import com.russoviller.cryogenic.game.version.installed.VersionsManager
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.base.BaseScreen
import com.russoviller.cryogenic.ui.components.AnimatedColumn
import com.russoviller.cryogenic.ui.components.IconTextButton
import com.russoviller.cryogenic.ui.components.SimpleAlertDialog
import com.russoviller.cryogenic.ui.components.SimpleEditDialog
import com.russoviller.cryogenic.ui.components.SimpleTaskDialog
import com.russoviller.cryogenic.ui.components.animated
import com.russoviller.cryogenic.ui.components.verticalScrollWithBar
import com.russoviller.cryogenic.ui.screens.NestedNavKey
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.ui.screens.TitledNavKey
import com.russoviller.cryogenic.ui.screens.content.elements.DeleteVersionDialog
import com.russoviller.cryogenic.ui.screens.content.elements.ImportFileButton
import com.russoviller.cryogenic.ui.screens.content.elements.RenameVersionDialog
import com.russoviller.cryogenic.ui.screens.content.home.version.VersionCardDir
import com.russoviller.cryogenic.ui.screens.content.home.version.VersionCardManager
import com.russoviller.cryogenic.ui.screens.content.versions.layouts.VersionChunkBackground
import com.russoviller.cryogenic.ui.screens.content.versions.layouts.VersionOverviewItem
import com.russoviller.cryogenic.utils.file.ensureDirectory
import com.russoviller.cryogenic.utils.image.isImageFile
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.utils.string.getMessageOrToString
import com.russoviller.cryogenic.viewmodel.ErrorViewModel
import com.russoviller.cryogenic.viewmodel.EventViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import org.apache.commons.io.FileUtils
import java.io.File

private const val TAG = "VersionOverView"

@Composable
fun VersionOverViewScreen(
    mainScreenKey: TitledNavKey?,
    versionsScreenKey: TitledNavKey?,
    backToMainScreen: () -> Unit,
    onExport: () -> Unit,
    eventViewModel: EventViewModel,
    version: Version,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    if (!version.isValid()) {
        backToMainScreen()
        return
    }

    BaseScreen(
        levels1 = listOf(
            Pair(NestedNavKey.VersionSettings::class.java, mainScreenKey)
        ),
        Triple(NormalNavKey.Versions.OverView, versionsScreenKey, false)
    ) { isVisible ->
        var versionSummary by remember { mutableStateOf(version.getVersionSummary()) }
        var refreshVersionIcon by remember { mutableIntStateOf(0) }

        var iconFileExists by remember { mutableStateOf(version.getVersionIconFile().exists()) }

        var versionsOperation by remember { mutableStateOf<VersionsOperation>(VersionsOperation.None) }
        VersionsOperation(
            versionsOperation = versionsOperation,
            updateOperation = { versionsOperation = it },
            submitError = submitError,
            resetIcon = {
                val iconFile = version.getVersionIconFile()
                FileUtils.deleteQuietly(iconFile)
                refreshVersionIcon++
                iconFileExists = iconFile.exists()
            },
            setVersionSummary = { value ->
                version.getVersionConfig().apply {
                    this.versionSummary = value
                    save()
                }
                versionSummary = version.getVersionSummary()
            }
        )

        androidx.compose.runtime.CompositionLocalProvider(com.russoviller.cryogenic.ui.components.LocalCryoUltra provides true) {
        AnimatedColumn(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScrollWithBar(state = rememberScrollState())
                .padding(all = 12.dp),
            isVisible = isVisible
        ) {
            AnimatedItem { ctx ->
                VersionInfoLayout(
                    modifier = Modifier.animated(ctx),
                    version = version,
                    versionSummary = versionSummary,
                    iconFileExists = iconFileExists,
                    submitError = submitError,
                    refreshKey = refreshVersionIcon,
                    onIconPicked = {
                        iconFileExists = version.getVersionIconFile().exists()
                        versionsOperation = VersionsOperation.None
                        refreshVersionIcon++
                    },
                    resetIcon = { versionsOperation = VersionsOperation.ResetIconAlert },
                    onRename = { newName ->
                        versionsOperation = VersionsOperation.RunTask(
                            title = R.string.versions_manage_rename_version,
                            task = {
                                val oldName = version.getVersionName()
                                VersionsManager.renameVersion(version, newName)
                                VersionCardManager.onVersionRenamed(
                                    gameHome = version.getGameHome(),
                                    oldName = oldName,
                                    newName = newName
                                )
                            }
                        )
                    }
                )
            }

            AnimatedItem { ctx ->
                VersionManagementLayout(
                    modifier = Modifier.animated(ctx),
                    version = version,
                    onShareLog = { logFile ->
                        eventViewModel.sendEvent(
                            EventViewModel.Event.LogShare.ShareGameLog(logFile)
                        )
                    },
                    onEditSummary = { versionsOperation = VersionsOperation.EditSummary(version) },
                    onRename = { versionsOperation = VersionsOperation.Rename(version) },
                    onExport = onExport,
                    onDelete = { versionsOperation = VersionsOperation.Delete(version) }
                )
            }

            AnimatedItem { ctx ->
                VersionQuickActions(
                    modifier = Modifier.animated(ctx),
                    accessFolder = { path ->
                        val folder = if (path.isEmpty()) {
                            version.getGameDir()
                        } else {
                            File(version.getGameDir(), path)
                        }
                        runCatching {
                            folder.ensureDirectory()
                        }.onFailure { e ->
                            submitError(
                                ErrorViewModel.ThrowableMessage(
                                    title = androidText(R.string.error_create_dir, folder.absolutePath),
                                    message = androidText(e.getMessageOrToString())
                                )
                            )
                            return@VersionQuickActions
                        }
                        eventViewModel.sendEvent(
                            EventViewModel.Event.OpenFileManager(
                                rootPath = version.getGameHome(),
                                currentPath = folder.absolutePath,
                            )
                        )
                    }
                )
            }
        }
        }
    }
}

/** Quantidade de itens em cada pasta de conteúdo (para o painel de resumo). */
private class VersionContentCounts(val mods: Int, val saves: Int, val packs: Int, val shaders: Int)

private fun countVersionContent(version: Version): VersionContentCounts {
    val game = version.getGameDir()
    fun count(folder: VersionFolders, filter: (File) -> Boolean = { true }): Int =
        runCatching { File(game, folder.folderName).listFiles()?.count { !it.name.startsWith(".") && filter(it) } ?: 0 }.getOrDefault(0)
    return VersionContentCounts(
        mods = count(VersionFolders.MOD) { it.isFile && (it.name.endsWith(".jar") || it.name.endsWith(".disabled")) },
        saves = count(VersionFolders.SAVES) { it.isDirectory },
        packs = count(VersionFolders.RESOURCE_PACK),
        shaders = count(VersionFolders.SHADERS) { it.isDirectory || it.name.endsWith(".zip") }
    )
}

/**
 * Painel principal: ícone grande (trocar/redefinir direto nele), nome, descrição,
 * etiquetas da versão e o resumo do conteúdo instalado.
 */
@Composable
private fun VersionInfoLayout(
    modifier: Modifier = Modifier,
    version: Version,
    versionSummary: String,
    iconFileExists: Boolean,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit,
    refreshKey: Any? = null,
    onIconPicked: () -> Unit = {},
    resetIcon: () -> Unit = {},
    onRename: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val errorImportImageText = stringResource(R.string.error_import_image)
    val iconFile = remember {
        version.getVersionIconFile()
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = MediaPickerContract(allowImages = true, allowVideos = false, allowMultiple = false)
    ) { uri ->
        uri?.getOrNull(0)?.let { result ->
            TaskSystem.submitTask(
                Task.runTask(
                    dispatcher = Dispatchers.IO,
                    task = {
                        context.copyLocalFile(result, iconFile)
                        if (!iconFile.isImageFile()) error("The selected file is not an image!")
                    },
                    onError = { e ->
                        Logger.error(TAG, "Failed to import icon!", e)
                        FileUtils.deleteQuietly(iconFile)
                        submitError(
                            ErrorViewModel.ThrowableMessage(
                                title = androidText(errorImportImageText),
                                message = androidText(e.getMessageOrToString())
                            )
                        )
                    },
                    onFinally = onIconPicked
                )
            )
        }
    }
    val info = remember(version) { version.getVersionInfo() }
    val currentVersion by VersionsManager.currentVersion.collectAsStateWithLifecycle()
    val counts by androidx.compose.runtime.produceState<VersionContentCounts?>(null, version) {
        value = kotlinx.coroutines.withContext(Dispatchers.IO) { countVersionContent(version) }
    }

    //tela estreita: o resumo vai para baixo (do lado ele espremia o nome)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val wide = maxWidth >= 760.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ultraPanel(shape = ultraShape(26.dp, 8.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        //ícone com anel em degradê e botões de trocar/redefinir
        Box(modifier = Modifier.size(128.dp)) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(30.dp))
                    .cryoBackground(cryoGradient())
                    .padding(3.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(CryoGlassColors.Deep)
                    .clickable { picker.launch(Unit) },
                contentAlignment = Alignment.Center
            ) {
                VersionIconImage(
                    modifier = Modifier.fillMaxSize(),
                    version = version,
                    refreshKey = refreshKey,
                    fill = true
                )
            }
            UltraIconButton(
                modifier = Modifier.align(Alignment.BottomEnd),
                icon = R.drawable.ic_image_outlined,
                onClick = { picker.launch(Unit) },
                filled = true,
                size = 36.dp,
                contentDescription = stringResource(R.string.versions_overview_custom_version_icon)
            )
            if (iconFileExists) {
                UltraIconButton(
                    modifier = Modifier.align(Alignment.TopEnd),
                    icon = R.drawable.ic_restart_alt,
                    onClick = resetIcon,
                    size = 32.dp,
                    contentDescription = stringResource(R.string.versions_overview_reset_version_icon)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            InlineVersionName(version = version, onRename = onRename)
            if (versionSummary.isNotBlank()) {
                Text(
                    text = versionSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = CryoGlassColors.Frost.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (currentVersion == version) UltraChip(stringResource(R.string.cryo_versions_in_use), solid = true)
                info?.let { i ->
                    UltraChip("MC " + i.minecraftVersion)
                    i.loaderInfos.forEach { loader ->
                        UltraChip(loader.loader.displayName + " " + loader.version, accent = CryoGlassColors.Aurora)
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconTextButton(
                    onClick = { picker.launch(Unit) },
                    painter = painterResource(R.drawable.ic_image_outlined),
                    text = stringResource(R.string.versions_overview_custom_version_icon)
                )
                if (iconFileExists) {
                    IconTextButton(
                        onClick = resetIcon,
                        painter = painterResource(R.drawable.ic_restart_alt),
                        text = stringResource(R.string.versions_overview_reset_version_icon)
                    )
                }
            }
        }

        //resumo do conteúdo (ao lado, em tela larga)
        if (wide) {
            Column(
                modifier = Modifier.width(250.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UltraStat(counts?.mods?.toString() ?: "—", stringResource(R.string.download_category_mod), R.drawable.ic_extension_outlined, Modifier.weight(1f))
                    UltraStat(counts?.saves?.toString() ?: "—", stringResource(R.string.download_category_saves), R.drawable.ic_public, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UltraStat(counts?.packs?.toString() ?: "—", stringResource(R.string.download_category_resource_pack), R.drawable.ic_format_paint_outlined, Modifier.weight(1f))
                    UltraStat(counts?.shaders?.toString() ?: "—", stringResource(R.string.download_category_shaders), R.drawable.ic_lightbulb, Modifier.weight(1f))
                }
            }
        }
    }
    //resumo embaixo, numa linha só, em tela estreita
    if (!wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UltraStat(counts?.mods?.toString() ?: "—", stringResource(R.string.download_category_mod), R.drawable.ic_extension_outlined, Modifier.weight(1f))
            UltraStat(counts?.saves?.toString() ?: "—", stringResource(R.string.download_category_saves), R.drawable.ic_public, Modifier.weight(1f))
            UltraStat(counts?.packs?.toString() ?: "—", stringResource(R.string.download_category_resource_pack), R.drawable.ic_format_paint_outlined, Modifier.weight(1f))
            UltraStat(counts?.shaders?.toString() ?: "—", stringResource(R.string.download_category_shaders), R.drawable.ic_lightbulb, Modifier.weight(1f))
        }
    }
    }
    }
}

@Composable
private fun VersionManagementLayout(
    modifier: Modifier = Modifier,
    version: Version,
    onShareLog: (File) -> Unit,
    onEditSummary: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val logFile = remember(version) {
        version.getLatestLog()
    }
    val logExists = remember(logFile) {
        logFile.exists()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .ultraPanel()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        UltraHeader(
            icon = R.drawable.ic_settings_filled,
            kicker = "VERSION // MANAGE",
            title = stringResource(R.string.versions_settings_overview_management)
        )
        UltraGrid(
            minWidth = 240.dp,
            items = listOf<@Composable (Modifier) -> Unit>(
                { m -> UltraActionCard(R.drawable.ic_description_outlined, stringResource(R.string.versions_overview_edit_version_summary), m, subtitle = stringResource(R.string.cryo_ov_summary_desc), onClick = onEditSummary) },
                { m -> UltraActionCard(R.drawable.ic_edit_outlined, stringResource(R.string.versions_manage_rename_version), m, subtitle = stringResource(R.string.cryo_version_action_rename_desc), onClick = onRename) },
                { m -> UltraActionCard(R.drawable.ic_file_export_outlined, stringResource(R.string.versions_export), m, subtitle = stringResource(R.string.cryo_version_action_export_desc), onClick = onExport) },
                { m -> UltraActionCard(R.drawable.ic_terminal_outlined, stringResource(R.string.versions_overview_log), m, subtitle = stringResource(R.string.cryo_ov_log_desc), enabled = logExists, onClick = { onShareLog(logFile) }) },
                { m -> UltraActionCard(R.drawable.ic_delete_outlined, stringResource(R.string.versions_manage_delete_version), m, subtitle = stringResource(R.string.cryo_version_action_delete_desc), danger = true, onClick = onDelete) }
            )
        )
    }
}

@Composable
private fun VersionQuickActions(
    modifier: Modifier = Modifier,
    accessFolder: (folderName: String) -> Unit = {}
) {
    val folders = listOf(
        Triple(R.drawable.ic_folder_outlined, R.string.versions_overview_version_folder, ""),
        Triple(R.drawable.ic_save_filled, R.string.versions_overview_saves_folder, VersionFolders.SAVES.folderName),
        Triple(R.drawable.ic_format_paint_outlined, R.string.versions_overview_resource_pack_folder, VersionFolders.RESOURCE_PACK.folderName),
        Triple(R.drawable.ic_lightbulb, R.string.versions_overview_shaders_pack_folder, VersionFolders.SHADERS.folderName),
        Triple(R.drawable.ic_extension_outlined, R.string.versions_overview_mod_folder, VersionFolders.MOD.folderName),
        Triple(R.drawable.ic_photo_library_outlined, R.string.versions_overview_screenshot_folder, "screenshots"),
        Triple(R.drawable.ic_article_outlined, R.string.versions_overview_logs_folder, "logs"),
        Triple(R.drawable.ic_warning_outlined, R.string.versions_overview_crash_report_folder, "crash-reports")
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .ultraPanel()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        UltraHeader(
            icon = R.drawable.ic_folder_outlined,
            kicker = "VERSION // FOLDERS",
            title = stringResource(R.string.versions_settings_overview_quick_actions)
        )
        UltraGrid(
            minWidth = 150.dp,
            items = folders.map { (icon, label, path) ->
                @Composable { m: Modifier -> FolderTile(icon, stringResource(label), path, m) { accessFolder(path) } }
            }
        )
    }
}

/** Pasta como bloco: ícone, nome e caminho. */
@Composable
private fun FolderTile(icon: Int, label: String, path: String, modifier: Modifier, onClick: () -> Unit) {
    val (source, scale) = rememberUltraPress()
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .ultraInset()
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UltraIconTile(icon = icon, size = 34.dp, muted = true)
            Spacer(Modifier.weight(1f))
            Icon(
                modifier = Modifier.size(16.dp),
                painter = painterResource(R.drawable.ic_arrow_right_rounded),
                contentDescription = null,
                tint = CryoGlassColors.Ice.copy(alpha = 0.7f)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "/" + path,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
            color = CryoGlassColors.Ice.copy(alpha = 0.8f),
            maxLines = 1
        )
    }
}

/** Grade responsiva: colunas pela largura, itens do mesmo tamanho em cada linha. */
@Composable
private fun UltraGrid(
    minWidth: androidx.compose.ui.unit.Dp,
    items: List<@Composable (Modifier) -> Unit>,
    modifier: Modifier = Modifier,
    gap: androidx.compose.ui.unit.Dp = 10.dp
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, 6)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    row.forEach { item ->
                        item(Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(columns - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * 版本概览操作
 */
sealed interface VersionsOperation {
    data object None: VersionsOperation
    data object ResetIconAlert: VersionsOperation
    data class EditSummary(val version: Version): VersionsOperation
    data class Rename(val version: Version): VersionsOperation
    data class Delete(val version: Version): VersionsOperation
    data class RunTask(val title: Int, val task: suspend () -> Unit): VersionsOperation
}

@Composable
private fun VersionsOperation(
    versionsOperation: VersionsOperation,
    updateOperation: (VersionsOperation) -> Unit,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit,
    resetIcon: () -> Unit = {},
    setVersionSummary: (String) -> Unit = {}
) {
    when(versionsOperation) {
        is VersionsOperation.None -> {}
        is VersionsOperation.ResetIconAlert -> {
            SimpleAlertDialog(
                title = stringResource(R.string.generic_reset),
                text = stringResource(R.string.versions_overview_reset_version_icon_message),
                onDismiss = { updateOperation(VersionsOperation.None) },
                onConfirm = {
                    resetIcon()
                    updateOperation(VersionsOperation.None)
                }
            )
        }
        is VersionsOperation.Rename -> {
            RenameVersionDialog(
                version = versionsOperation.version,
                onDismissRequest = { updateOperation(VersionsOperation.None) },
                onConfirm = {
                    updateOperation(
                        VersionsOperation.RunTask(
                            title = R.string.versions_manage_rename_version,
                            task = {
                                VersionsManager.renameVersion(versionsOperation.version, it)
                                VersionCardManager.onVersionRenamed(
                                    gameHome = versionsOperation.version.getGameHome(),
                                    oldName = versionsOperation.version.getVersionName(),
                                    newName = it
                                )
                            }
                        )
                    )
                }
            )
        }
        is VersionsOperation.Delete -> {
            val version = versionsOperation.version

            DeleteVersionDialog(
                version = version,
                onDismissRequest = { updateOperation(VersionsOperation.None) },
                onConfirm = { title, task ->
                    updateOperation(
                        VersionsOperation.RunTask(
                            title = title,
                            task = task
                        )
                    )
                }
            )
        }
        is VersionsOperation.EditSummary -> {
            val version = versionsOperation.version
            var value by remember { mutableStateOf(version.getVersionConfig().versionSummary) }

            SimpleEditDialog(
                title = stringResource(R.string.versions_overview_edit_version_summary),
                value = value,
                onValueChange = { value = it },
                label = {
                    Text(text = stringResource(R.string.versions_overview_edit_version_summary_label))
                },
                singleLine = true,
                onDismissRequest = { updateOperation(VersionsOperation.None) },
                onConfirm = {
                    setVersionSummary(value)
                    updateOperation(VersionsOperation.None)
                }
            )
        }
        is VersionsOperation.RunTask -> {
            val errorMessage = stringResource(R.string.versions_manage_task_error)
            SimpleTaskDialog(
                title = stringResource(versionsOperation.title),
                task = versionsOperation.task,
                context = Dispatchers.IO,
                onDismiss = { updateOperation(VersionsOperation.None) },
                onError = { e ->
                    Logger.error(TAG, "Failed to run task.", e)
                    submitError(
                        ErrorViewModel.ThrowableMessage(
                            title = androidText(errorMessage),
                            message = androidText(e.getMessageOrToString())
                        )
                    )
                }
            )
        }
    }
}

/**
 * Nome da versão que vira um campo de edição ao tocar: uma cápsula de vidro com borda em degradê
 * (não um campo comum). Com o teclado aberto, "Concluir" ou tocar fora fecha o teclado; aí aparece
 * o botão de confirmar (e o de cancelar) ao lado do nome.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InlineVersionName(version: Version, onRename: (String) -> Unit) {
    val current = version.getVersionName()
    var editing by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current)) }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val imeVisible = androidx.compose.foundation.layout.WindowInsets.isImeVisible

    val name = value.text.trim()
    val invalid = if (editing) isVersionNameInvalid(name) else null
    val exists = remember(name, current) { editing && name != current && VersionsManager.isVersionExists(name, true) }
    val error = when {
        !editing -> null
        name.isEmpty() -> stringResource(R.string.generic_cannot_empty)
        invalid != null -> invalid
        exists -> stringResource(R.string.versions_manage_install_exists)
        else -> null
    }

    fun close() {
        focusManager.clearFocus()
        keyboard?.hide()
        editing = false
    }

    fun confirm() {
        if (error != null) return
        close()
        if (name != current) onRename(name)
    }

    androidx.activity.compose.BackHandler(enabled = editing) { close() }

    LaunchedEffect(editing) {
        if (editing) {
            value = androidx.compose.ui.text.input.TextFieldValue(current, androidx.compose.ui.text.TextRange(current.length))
            kotlinx.coroutines.delay(60)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    Text(
        text = if (editing) "VERSION // RENAME" else "VERSION // OVERVIEW",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontSize = 10.sp),
        color = if (editing) CryoGlassColors.Aurora else CryoGlassColors.Ice
    )
    androidx.compose.animation.AnimatedContent(
        targetState = editing,
        transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(220), initialScale = 0.96f))
                .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)))
        },
        label = "versionName"
    ) { isEditing ->
        if (!isEditing) {
            Text(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { editing = true }
                    .basicMarquee(iterations = Int.MAX_VALUE),
                text = current,
                style = MaterialTheme.typography.headlineSmall.copy(
                    brush = Brush.horizontalGradient(listOf(Color.White, CryoGlassColors.Ice))
                ),
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val shape = RoundedCornerShape(16.dp)
                    val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "renameGlow").animateFloat(
                        initialValue = 0.45f,
                        targetValue = 0.95f,
                        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                            androidx.compose.animation.core.tween(1400),
                            androidx.compose.animation.core.RepeatMode.Reverse
                        ),
                        label = "renameGlowAlpha"
                    )
                    val borderColors = if (error != null) listOf(Color(0xFFFF6B81), Color(0xFFFF9AA9))
                    else listOf(CryoGlassColors.Ice.copy(alpha = glow), CryoGlassColors.Aurora.copy(alpha = glow))
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(min = 160.dp)
                            .clip(shape)
                            .background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f), CryoGlassColors.Ice.copy(alpha = 0.06f))))
                            .border(1.5.dp, Brush.horizontalGradient(borderColors), shape)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            modifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { focused = it.isFocused },
                            value = value,
                            onValueChange = { value = it.copy(text = it.text.replace("\n", "").take(120)) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineSmall.copy(color = Color.White, fontWeight = FontWeight.Black),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(CryoGlassColors.Ice),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            })
                        )
                    }
                    //o botão de confirmar aparece quando o teclado sai da tela
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !focused || !imeVisible,
                        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.6f),
                        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.6f)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(
                                        if (error == null) Brush.linearGradient(listOf(CryoGlassColors.Ice, CryoGlassColors.Aurora))
                                        else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.12f)))
                                    )
                                    .clickable(enabled = error == null) { confirm() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    modifier = Modifier.size(22.dp),
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = stringResource(R.string.generic_confirm),
                                    tint = if (error == null) Color(0xFF0B1220) else Color.White.copy(alpha = 0.4f)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), androidx.compose.foundation.shape.CircleShape)
                                    .clickable { close() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    modifier = Modifier.size(18.dp),
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.generic_cancel),
                                    tint = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF8E9E),
                        maxLines = 2
                    )
                }
            }
        }
    }
}
