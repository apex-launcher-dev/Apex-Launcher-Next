package com.russoviller.cryogenic.ui.screens.content.versions

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.context.getFileName
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.base.BaseScreen
import com.russoviller.cryogenic.ui.components.CryoButton
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.CryoItemSurface
import com.russoviller.cryogenic.ui.components.CryoTonalButton
import com.russoviller.cryogenic.ui.components.LocalCryoUltra
import com.russoviller.cryogenic.ui.components.SimpleAlertDialog
import com.russoviller.cryogenic.ui.components.SimpleEditDialog
import com.russoviller.cryogenic.ui.components.UltraIconButton
import com.russoviller.cryogenic.ui.components.animated
import com.russoviller.cryogenic.ui.components.rememberAnimatedContext
import com.russoviller.cryogenic.ui.components.ultraInset
import com.russoviller.cryogenic.ui.components.ultraPanel
import com.russoviller.cryogenic.ui.screens.NestedNavKey
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.ui.screens.TitledNavKey
import com.russoviller.cryogenic.ui.screens.content.versions.layouts.CryoTacticalInfoPanel
import com.russoviller.cryogenic.utils.file.formatFileSize
import com.russoviller.cryogenic.utils.string.getMessageOrToString
import com.russoviller.cryogenic.viewmodel.ErrorViewModel
import com.russoviller.cryogenic.viewmodel.EventViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Pasta que o Yes Steve Model lê para modelos personalizados, relativa à pasta do jogo. */
const val YSM_CUSTOM_DIR = "config/yes_steve_model/custom"

private val YsmExtensions = setOf("zip", "ysm")

/** Caracteres que não podem ir no nome de uma pasta (Android/FAT e separadores). */
private val InvalidFolderChars = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

private fun listYsmEntries(dir: File): List<File> =
    dir.listFiles { f ->
        !f.name.startsWith(".") && (f.isDirectory || (f.isFile && f.extension.lowercase() in YsmExtensions))
    }
        ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        .orEmpty()

/** Conta os modelos (.zip/.ysm) dentro da pasta custom, incluindo subpastas. */
fun countYsmModels(gameDir: File): Int =
    File(gameDir, YSM_CUSTOM_DIR).walkTopDown()
        .maxDepth(8)
        .count { it.isFile && it.extension.lowercase() in YsmExtensions }

/** Valida o nome de uma pasta nova; null = nome inválido. */
private fun cleanFolderName(raw: String): String? {
    val name = raw.trim()
    if (name.isEmpty() || name == "." || name == ".." || name.startsWith(".")) return null
    if (InvalidFolderChars.containsMatchIn(name) || name.length > 64) return null
    return name
}

@Composable
fun YsmModelsManagerScreen(
    mainScreenKey: TitledNavKey?,
    versionsScreenKey: TitledNavKey?,
    version: Version,
    backToMainScreen: () -> Unit,
    eventViewModel: EventViewModel,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    if (!version.isValid()) {
        backToMainScreen()
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootDir = remember(version) { File(version.getGameDir(), YSM_CUSTOM_DIR) }
    //Caminho relativo à pasta custom ("" = a própria custom)
    var relativePath by remember(version) { mutableStateOf("") }
    val currentDir = remember(rootDir, relativePath) {
        if (relativePath.isEmpty()) rootDir else File(rootDir, relativePath)
    }
    var refreshKey by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<File?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }

    val entries by produceState(emptyList<File>(), currentDir, refreshKey) {
        value = withContext(Dispatchers.IO) { listYsmEntries(currentDir) }
    }
    val totalModels by produceState(0, rootDir, refreshKey) {
        value = withContext(Dispatchers.IO) { runCatching { countYsmModels(version.getGameDir()) }.getOrDefault(0) }
    }

    fun goUp() {
        relativePath = relativePath.substringBeforeLast('/', "")
    }

    val importedText = stringResource(R.string.cryo_ysm_imported)
    val skippedText = stringResource(R.string.cryo_ysm_skipped)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val target = currentDir
        scope.launch {
            importing = true
            var imported = 0
            var skipped = 0
            try {
                withContext(Dispatchers.IO) {
                    target.mkdirs()
                    uris.forEach { uri ->
                        val name = context.getFileName(uri)?.substringAfterLast('/')
                        if (name == null || name.startsWith(".") ||
                            name.substringAfterLast('.', "").lowercase() !in YsmExtensions
                        ) {
                            skipped++
                            return@forEach
                        }
                        val out = File(target, name)
                        val tmp = File(target, ".$name.part")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { output -> input.copyTo(output) }
                        } ?: run {
                            skipped++
                            return@forEach
                        }
                        if (out.exists()) out.delete()
                        if (!tmp.renameTo(out)) {
                            tmp.copyTo(out, overwrite = true)
                            tmp.delete()
                        }
                        imported++
                    }
                }
                lastResult = buildList {
                    if (imported > 0) add(importedText.format(imported))
                    if (skipped > 0) add(skippedText.format(skipped))
                }.joinToString(" · ").ifEmpty { null }
            } catch (e: Exception) {
                submitError(
                    ErrorViewModel.ThrowableMessage(
                        title = androidText(R.string.cryo_ysm_failed),
                        message = androidText(e.getMessageOrToString())
                    )
                )
            } finally {
                importing = false
                refreshKey++
            }
        }
    }

    if (creatingFolder) {
        val clean = cleanFolderName(folderName)
        val exists = clean != null && File(currentDir, clean).exists()
        SimpleEditDialog(
            title = stringResource(R.string.cryo_ysm_new_folder),
            value = folderName,
            onValueChange = { folderName = it.take(64) },
            label = { Text(text = stringResource(R.string.cryo_ysm_folder_name)) },
            isError = folderName.isNotBlank() && (clean == null || exists),
            supportingText = when {
                folderName.isNotBlank() && clean == null -> {
                    { Text(text = stringResource(R.string.cryo_ysm_folder_invalid)) }
                }
                exists -> {
                    { Text(text = stringResource(R.string.cryo_ysm_folder_exists)) }
                }
                else -> null
            },
            singleLine = true,
            onDismissRequest = {
                creatingFolder = false
                folderName = ""
            },
            onConfirm = {
                val name = cleanFolderName(folderName)
                if (name != null && !File(currentDir, name).exists()) {
                    val dir = currentDir
                    creatingFolder = false
                    folderName = ""
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { File(dir, name).mkdirs() }
                        if (ok) {
                            //entra na pasta criada para já importar os modelos nela
                            relativePath = if (relativePath.isEmpty()) name else "$relativePath/$name"
                        } else {
                            submitError(
                                ErrorViewModel.ThrowableMessage(
                                    title = androidText(R.string.cryo_ysm_failed),
                                    message = androidText(R.string.cryo_ysm_folder_failed)
                                )
                            )
                        }
                        refreshKey++
                    }
                }
            }
        )
    }

    pendingDelete?.let { file ->
        SimpleAlertDialog(
            title = stringResource(R.string.generic_warning),
            text = stringResource(
                if (file.isDirectory) R.string.cryo_ysm_delete_folder else R.string.cryo_ysm_delete,
                file.name
            ),
            onConfirm = {
                pendingDelete = null
                scope.launch {
                    withContext(Dispatchers.IO) { file.deleteRecursively() }
                    refreshKey++
                }
            },
            onDismiss = { pendingDelete = null }
        )
    }

    BaseScreen(
        levels1 = listOf(
            Pair(NestedNavKey.VersionSettings::class.java, mainScreenKey)
        ),
        Triple(NormalNavKey.Versions.YsmModelsManager, versionsScreenKey, false)
    ) { isVisible ->
        val ctx = rememberAnimatedContext(isVisible = isVisible)
        LaunchedEffect(isVisible) {
            if (isVisible) {
                //se a pasta atual sumiu (apagada pelo gerenciador de arquivos), volta para a custom
                if (relativePath.isNotEmpty() && !currentDir.isDirectory) relativePath = ""
                refreshKey++
            }
        }

        CompositionLocalProvider(LocalCryoUltra provides true) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 12.dp)
                    .animated(ctx),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CryoTacticalInfoPanel(
                    iconRes = R.drawable.ic_person_outlined,
                    title = stringResource(R.string.cryo_ysm_models),
                    description = stringResource(R.string.cryo_ysm_summary),
                    folder = YSM_CUSTOM_DIR,
                    tips = emptyList(),
                    extra = stringResource(R.string.cryo_ysm_count, totalModels),
                    modifier = Modifier
                        .width(220.dp)
                        .fillMaxHeight()
                ) {
                    CryoButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !importing,
                        onClick = { picker.launch(arrayOf("*/*")) }
                    ) {
                        if (importing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CryoGlassColors.Deep)
                        } else {
                            Icon(
                                modifier = Modifier.size(18.dp),
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = null
                            )
                        }
                        Text(text = stringResource(R.string.cryo_ysm_import), maxLines = 1)
                    }
                    CryoTonalButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            folderName = ""
                            creatingFolder = true
                        }
                    ) {
                        Icon(
                            modifier = Modifier.size(18.dp),
                            painter = painterResource(R.drawable.ic_create_new_folder_filled),
                            contentDescription = null
                        )
                        Text(text = stringResource(R.string.cryo_ysm_new_folder), maxLines = 1)
                    }
                    CryoTonalButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            currentDir.mkdirs()
                            eventViewModel.sendEvent(
                                EventViewModel.Event.OpenFileManager(
                                    rootPath = version.getGameDir().absolutePath,
                                    currentPath = currentDir.absolutePath
                                )
                            )
                        }
                    ) {
                        Icon(
                            modifier = Modifier.size(18.dp),
                            painter = painterResource(R.drawable.ic_folder_filled),
                            contentDescription = null
                        )
                        Text(text = stringResource(R.string.cryo_ysm_open_folder), maxLines = 1)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .ultraPanel()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    YsmPathBar(
                        path = relativePath,
                        canGoBack = relativePath.isNotEmpty(),
                        onBack = { goUp() },
                        result = lastResult
                    )
                    if (entries.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .ultraInset(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.cryo_ysm_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = CryoGlassColors.Frost.copy(alpha = 0.8f)
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            modifier = Modifier.fillMaxSize(),
                            columns = GridCells.Adaptive(minSize = 220.dp),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(entries, key = { (if (it.isDirectory) "d:" else "f:") + it.name }) { file ->
                                YsmEntryItem(
                                    file = file,
                                    onOpen = {
                                        if (file.isDirectory) {
                                            lastResult = null
                                            relativePath = if (relativePath.isEmpty()) file.name else "$relativePath/${file.name}"
                                        }
                                    },
                                    onDelete = { pendingDelete = file }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Barra do topo: seta para voltar à pasta anterior e o caminho atual dentro da custom. */
@Composable
private fun YsmPathBar(path: String, canGoBack: Boolean, onBack: () -> Unit, result: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(CryoGlassColors.Deep.copy(alpha = 0.55f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (canGoBack) CryoGlassColors.Ice.copy(alpha = 0.22f)
                    else Color.White.copy(alpha = 0.06f)
                )
                .clickable(enabled = canGoBack, onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(18.dp),
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.cryo_ysm_back),
                tint = if (canGoBack) CryoGlassColors.Ice else CryoGlassColors.Frost.copy(alpha = 0.35f)
            )
        }
        Text(
            modifier = Modifier.weight(1f),
            text = if (path.isEmpty()) "custom" else "custom / " + path.replace("/", " / "),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis
        )
        if (result != null) {
            Text(
                modifier = Modifier.padding(end = 8.dp),
                text = result,
                style = MaterialTheme.typography.labelSmall,
                color = CryoGlassColors.Ice,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun YsmEntryItem(file: File, onOpen: () -> Unit, onDelete: () -> Unit) {
    val isDir = file.isDirectory
    val subtitle by produceState("", file) {
        value = withContext(Dispatchers.IO) {
            if (isDir) {
                val count = file.listFiles()?.count { !it.name.startsWith(".") } ?: 0
                count.toString()
            } else {
                formatFileSize(file.length())
            }
        }
    }
    CryoItemSurface(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = isDir, onClick = onOpen)
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(CryoGlassColors.Navy, CryoGlassColors.Deep)))
                    .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isDir) {
                    Icon(
                        modifier = Modifier.size(22.dp),
                        painter = painterResource(R.drawable.ic_folder_filled),
                        contentDescription = null,
                        tint = CryoGlassColors.Ice
                    )
                } else {
                    Text(
                        text = file.extension.uppercase().take(4),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = CryoGlassColors.Ice,
                        maxLines = 1
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isDir) file.name else file.nameWithoutExtension,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isDir) stringResource(R.string.cryo_ysm_folder_items, subtitle) else subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = CryoGlassColors.Frost.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
            UltraIconButton(
                icon = R.drawable.ic_delete_filled,
                onClick = onDelete,
                danger = true,
                size = 34.dp,
                contentDescription = stringResource(R.string.generic_delete)
            )
        }
    }
}
