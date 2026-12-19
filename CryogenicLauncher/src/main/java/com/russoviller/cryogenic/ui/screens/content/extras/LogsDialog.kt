package com.russoviller.cryogenic.ui.screens.content.extras

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.extras.CryoLauncherLogs
import com.russoviller.cryogenic.extras.CryoLauncherLogs.Kind
import com.russoviller.cryogenic.extras.CryoLauncherLogs.LogFile
import com.russoviller.cryogenic.ui.components.CryoButton
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.CryoOutlinedButton
import com.russoviller.cryogenic.ui.components.CryoTonalButton
import com.russoviller.cryogenic.ui.components.MarqueeText
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGlass
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.utils.file.shareFile
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Vermelho dos crashes (fica legível em qualquer tema). */
private val CrashRed = Color(0xFFFF6B7A)
private val WarnAmber = Color(0xFFFFC857)

/**
 * Janela "Logs do Launcher" (Funções Extras): duas abas, logs do Launcher e logs de crash do
 * Launcher (nada do Minecraft). Escolhe o arquivo na lista e usa Visualizar, Compartilhar ou Baixar.
 */
@Composable
fun LogsDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LogsDialogContent(
            modifier = Modifier
                .padding(all = 12.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(),
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun LogsDialogContent(
    modifier: Modifier,
    onDismiss: () -> Unit,
    preview: Map<Kind, List<LogFile>>? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(Kind.LAUNCHER) }
    var launcherLogs by remember { mutableStateOf(preview?.get(Kind.LAUNCHER) ?: emptyList()) }
    var crashLogs by remember { mutableStateOf(preview?.get(Kind.CRASH) ?: emptyList()) }
    var loaded by remember { mutableStateOf(preview != null) }
    var selected by remember { mutableStateOf<LogFile?>(null) }
    var viewing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh) {
        if (preview != null) return@LaunchedEffect
        launcherLogs = CryoLauncherLogs.list(Kind.LAUNCHER)
        crashLogs = CryoLauncherLogs.list(Kind.CRASH)
        loaded = true
    }
    val files = if (kind == Kind.LAUNCHER) launcherLogs else crashLogs
    //trocou de aba: seleciona o mais recente
    LaunchedEffect(kind, loaded) {
        if (selected?.kind != kind) {
            selected = files.firstOrNull()
            viewing = false
            message = null
        }
    }

    val savedText = stringResource(R.string.cryo_logs_saved)
    val errorText = stringResource(R.string.cryo_logs_error)
    var exportTarget by remember { mutableStateOf<LogFile?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val target = exportTarget
        exportTarget = null
        if (uri != null && target != null) {
            scope.launch {
                message = if (runCatching { CryoLauncherLogs.export(context, target.file, uri) }.isSuccess) savedText else errorText
            }
        }
    }

    Row(
        modifier = modifier
            .cryoGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, opaque = true)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---------------- abas e lista ----------------
        Column(
            modifier = Modifier
                .width(256.dp)
                .fillMaxHeight()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .cryoBackground(cryoGradient()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        modifier = Modifier.size(20.dp),
                        painter = painterResource(R.drawable.ic_terminal_outlined),
                        contentDescription = null,
                        tint = CryoGlassColors.Deep
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.cryo_logs_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            brush = Brush.horizontalGradient(listOf(Color.White, CryoGlassColors.Ice))
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "CRYO // LOGS",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontSize = 9.sp),
                        color = lerp(CryoGlassColors.Ice, Color.White, 0.5f).copy(alpha = 0.75f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            //as duas abas
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KindTab(
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_article_outlined,
                    label = stringResource(R.string.cryo_logs_tab_launcher),
                    count = launcherLogs.size,
                    accent = CryoGlassColors.Ice,
                    selected = kind == Kind.LAUNCHER,
                    onClick = { kind = Kind.LAUNCHER }
                )
                KindTab(
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_warning_outlined,
                    label = stringResource(R.string.cryo_logs_tab_crash),
                    count = crashLogs.size,
                    accent = CrashRed,
                    selected = kind == Kind.CRASH,
                    onClick = { kind = Kind.CRASH }
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (loaded && files.isEmpty()) {
                    Text(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                        text = stringResource(if (kind == Kind.LAUNCHER) R.string.cryo_logs_empty_launcher else R.string.cryo_logs_empty_crash),
                        style = MaterialTheme.typography.labelMedium,
                        color = CryoGlassColors.Frost.copy(alpha = 0.7f)
                    )
                }
                files.forEach { log ->
                    LogTile(
                        log = log,
                        selected = selected?.file == log.file,
                        onClick = {
                            selected = log
                            viewing = false
                            message = null
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            CryoTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = onDismiss
            ) {
                Text(text = stringResource(R.string.generic_close))
            }
        }

        // ---------------- arquivo escolhido ----------------
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val log = selected
            if (log == null) {
                Placeholder(
                    icon = R.drawable.ic_description_outlined,
                    text = stringResource(if (loaded && files.isEmpty()) {
                        if (kind == Kind.LAUNCHER) R.string.cryo_logs_empty_launcher else R.string.cryo_logs_empty_crash
                    } else R.string.cryo_logs_pick)
                )
                return@Column
            }
            val accent = if (log.kind == Kind.CRASH) CrashRed else CryoGlassColors.Ice
            //cabeçalho do arquivo
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), CryoGlassColors.Aurora.copy(alpha = 0.06f))))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.file.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatDate(log.modified) + "  ·  " + formatSize(context, log.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = lerp(accent, Color.White, 0.55f)
                        )
                    }
                    if (log.active) Badge(stringResource(R.string.cryo_logs_current), accent)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CryoButton(
                        modifier = Modifier.weight(1f),
                        onClick = { viewing = true; message = null; refresh++ },
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(modifier = Modifier.size(18.dp), painter = painterResource(R.drawable.ic_visibility_outlined), contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        MarqueeText(text = stringResource(R.string.cryo_logs_view))
                    }
                    CryoTonalButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            message = null
                            runCatching { shareFile(context, log.file) { message = errorText } }.onFailure { message = errorText }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(modifier = Modifier.size(18.dp), painter = painterResource(R.drawable.ic_share_filled), contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        MarqueeText(text = stringResource(R.string.cryo_logs_share))
                    }
                    CryoOutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            message = null
                            exportTarget = log
                            runCatching { exportLauncher.launch(log.file.name) }.onFailure { exportTarget = null; message = errorText }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(modifier = Modifier.size(18.dp), painter = painterResource(R.drawable.ic_download_2_filled), contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        MarqueeText(text = stringResource(R.string.cryo_logs_download))
                    }
                }
            }

            message?.let { status ->
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CryoGlassColors.Ice.copy(alpha = 0.12f))
                        .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            AnimatedContent(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                targetState = if (viewing) log else null,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "logViewer"
            ) { target ->
                if (target == null) {
                    Placeholder(icon = R.drawable.ic_visibility_outlined, text = stringResource(R.string.cryo_logs_view_hint))
                } else {
                    LogViewer(target, refresh)
                }
            }
        }
    }
}

@Composable
private fun KindTab(modifier: Modifier, icon: Int, label: String, count: Int, accent: Color, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (selected) Brush.verticalGradient(listOf(accent.copy(alpha = 0.40f), accent.copy(alpha = 0.14f)))
                else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.02f)))
            )
            .border(if (selected) 1.5.dp else 1.dp, accent.copy(alpha = if (selected) 0.95f else 0.3f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (selected) accent else accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(17.dp),
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (selected) CryoGlassColors.Deep else accent
            )
        }
        MarqueeText(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = Color.White
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = lerp(accent, Color.White, 0.5f)
        )
    }
}

@Composable
private fun LogTile(log: LogFile, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val accent = if (log.kind == Kind.CRASH) CrashRed else CryoGlassColors.Ice
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) Brush.horizontalGradient(listOf(accent.copy(alpha = 0.32f), CryoGlassColors.Aurora.copy(alpha = 0.10f)))
                else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.02f)))
            )
            .border(1.dp, accent.copy(alpha = if (selected) 0.9f else 0.2f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = if (selected) 0.9f else 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(18.dp),
                painter = painterResource(if (log.kind == Kind.CRASH) R.drawable.ic_warning_outlined else R.drawable.ic_article_outlined),
                contentDescription = null,
                tint = if (selected) CryoGlassColors.Deep else accent
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatDate(log.modified),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatSize(context, log.size),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = CryoGlassColors.Frost.copy(alpha = 0.65f),
                maxLines = 1
            )
        }
        if (log.active) Badge(stringResource(R.string.cryo_logs_current), accent)
    }
}

@Composable
private fun Badge(text: String, accent: Color) {
    Text(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
        fontWeight = FontWeight.Black,
        color = CryoGlassColors.Deep,
        maxLines = 1
    )
}

@Composable
private fun Placeholder(icon: Int, text: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.18f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.15f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            modifier = Modifier.size(40.dp),
            painter = painterResource(icon),
            contentDescription = null,
            tint = CryoGlassColors.Ice.copy(alpha = 0.55f)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = CryoGlassColors.Frost.copy(alpha = 0.75f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

/** Visualizador: fim do arquivo, com erros em vermelho, avisos em âmbar e a pilha de chamadas apagada. */
@Composable
private fun LogViewer(log: LogFile, refresh: Int) {
    var content by remember(log.file) { mutableStateOf<CryoLauncherLogs.Content?>(null) }
    var failed by remember(log.file) { mutableStateOf(false) }
    LaunchedEffect(log.file, refresh) {
        runCatching { CryoLauncherLogs.read(log.file) }
            .onSuccess { content = it; failed = false }
            .onFailure { failed = true }
    }
    val listState = rememberLazyListState()
    //log do Launcher: abre no fim (o mais recente); crash: abre no começo (onde está o erro)
    LaunchedEffect(content) {
        val c = content ?: return@LaunchedEffect
        if (log.kind == Kind.LAUNCHER && c.lines.isNotEmpty()) listState.scrollToItem(c.lines.size - 1)
    }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.25f), shape)
    ) {
        val c = content
        when {
            failed -> Placeholder(icon = R.drawable.ic_warning_outlined, text = stringResource(R.string.cryo_logs_error))
            c == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CryoGlassColors.Ice, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
            }
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CryoGlassColors.Ice.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        modifier = Modifier.weight(1f),
                        text = stringResource(R.string.cryo_logs_lines, c.lines.size) +
                            if (c.truncated) "  ·  " + stringResource(R.string.cryo_logs_truncated) else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = CryoGlassColors.Frost.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    itemsIndexed(c.lines) { _, line ->
                        Text(
                            text = line.ifEmpty { " " },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, lineHeight = 14.sp),
                            color = lineColor(line)
                        )
                    }
                }
            }
        }
    }
}

private val ExceptionLine = Regex("^[\\w.$]+(Exception|Error)\\b")

private fun lineColor(line: String): Color {
    val t = line.trimStart()
    return when {
        t.startsWith("at ") || t.startsWith("... ") -> Color.White.copy(alpha = 0.45f)
        line.contains("[ERROR]") || line.contains("FATAL") || t.startsWith("Caused by") ||
            ExceptionLine.containsMatchIn(t) -> CrashRed
        line.contains("[WARNING]") || line.contains("[WARN]") -> WarnAmber
        t.startsWith("=====") || t.startsWith("▷") -> Color(0xFFB8E1FF)
        else -> Color.White.copy(alpha = 0.86f)
    }
}

private fun formatDate(time: Long): String =
    runCatching { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(time)) }.getOrDefault("")

private fun formatSize(context: android.content.Context, size: Long): String =
    runCatching { android.text.format.Formatter.formatShortFileSize(context, size) }.getOrDefault("$size B")
