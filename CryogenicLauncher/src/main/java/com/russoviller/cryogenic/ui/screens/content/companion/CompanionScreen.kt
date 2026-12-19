package com.russoviller.cryogenic.ui.screens.content.companion

import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.assistant.AiMessage
import com.russoviller.cryogenic.assistant.AiMode
import com.russoviller.cryogenic.assistant.AssistantBrain
import com.russoviller.cryogenic.assistant.voice.HyokaVoice
import com.russoviller.cryogenic.assistant.LocalModel
import com.russoviller.cryogenic.ui.components.CryoButton
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.CryoInterface2
import com.russoviller.cryogenic.ui.components.CryoTonalButton
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGlass
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.utils.logging.Logger
import kotlinx.coroutines.launch

/** Quanto o wallpaper escurece e o volume dele dentro da sala da Hyoka. */
private const val ROOM_DIM = 0.55f
private const val ROOM_VOLUME = 0f

/**
 * Sala da Hyoka: a personagem em 3D (à esquerda) e o chat com a IA (à direita).
 */
@Composable
fun CompanionScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AssistantBrain.init(context); AssistantBrain.warmUpVoice(); AssistantBrain.prepareGreeting() }

    //entrar na sala: wallpaper mais escuro e som dele quase mudo (volta ao sair)
    LaunchedEffect(Unit) {
        val dim = Animatable(CryoInterface2.roomDim.floatValue)
        val duck = Animatable(CryoInterface2.roomDuck.floatValue)
        launch { dim.animateTo(ROOM_DIM, tween(900)) { CryoInterface2.roomDim.floatValue = value } }
        launch { duck.animateTo(ROOM_VOLUME, tween(900)) { CryoInterface2.roomDuck.floatValue = value } }
    }
    DisposableEffect(Unit) {
        onDispose {
            AssistantBrain.onScreenClosed()
            //fora da composição não existe relógio de quadros do Compose (Animatable crasha aqui):
            //volta o escurecimento e o som com o ValueAnimator do Android
            val dim0 = CryoInterface2.roomDim.floatValue
            val duck0 = CryoInterface2.roomDuck.floatValue
            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 700
                addUpdateListener { a ->
                    val f = a.animatedFraction
                    CryoInterface2.roomDim.floatValue = dim0 * (1f - (f * 700f / 500f).coerceAtMost(1f))
                    CryoInterface2.roomDuck.floatValue = duck0 + (1f - duck0) * f
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        CryoInterface2.roomDim.floatValue = 0f
                        CryoInterface2.roomDuck.floatValue = 1f
                    }
                    override fun onAnimationCancel(animation: android.animation.Animator) = onAnimationEnd(animation)
                })
                start()
            }
        }
    }

    var showSettings by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Stage(modifier = Modifier.weight(1f).fillMaxHeight())
        ChatPanel(
            modifier = Modifier.width(380.dp).fillMaxHeight(),
            onSettings = { showSettings = true }
        )
    }

    AssistantBrain.downloadOffer?.let { offer -> DownloadDialog(offer) }
    if (AssistantBrain.voiceTip && AssistantBrain.downloadOffer == null) VoiceTipDialog(onOpenSettings = { showSettings = true })
    if (showSettings) AiSettingsDialog(onDismiss = { showSettings = false })
}

/** Palco 3D. Arrastar para os lados gira a Hyoka. */
@Composable
private fun Stage(modifier: Modifier) {
    val context = LocalContext.current
    var renderer by remember { mutableStateOf<CompanionRenderer?>(null) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { renderer?.destroy(); renderer = null }
    }
    LaunchedEffect(renderer, AssistantBrain.speaking) { renderer?.talking = AssistantBrain.speaking }
    //parada esperando: de vez em quando ela olha em volta e solta uma frase (35 a 70 s sem ninguém mexer)
    LaunchedEffect(renderer) {
        var gap = 35_000L + kotlin.random.Random.nextLong(35_000L)
        while (true) {
            kotlinx.coroutines.delay(1000)
            val last = AssistantBrain.lastActivity
            if (last == 0L || AssistantBrain.busy || AssistantBrain.speaking || AssistantBrain.downloadOffer != null || AssistantBrain.voiceTip) continue
            if (System.currentTimeMillis() - last < gap) continue
            renderer?.lookAround()
            kotlinx.coroutines.delay(900)
            AssistantBrain.idleRemark()
            AssistantBrain.lastActivity = System.currentTimeMillis()
            gap = 35_000L + kotlin.random.Random.nextLong(35_000L)
        }
    }
    //app em segundo plano: o 3D para de desenhar
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, renderer) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> renderer?.pause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> renderer?.start()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Box(modifier = modifier) {
        if (!failed) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dx -> renderer?.let { it.dragYaw = (it.dragYaw + dx * 0.35f).coerceIn(-70f, 70f) } }
                    }
                    .pointerInput(Unit) {
                        //tocar nela (meio do palco): pulinhos felizes
                        detectTapGestures { pos ->
                            AssistantBrain.touch()
                            if (pos.x in size.width * 0.28f..size.width * 0.72f && pos.y > size.height * 0.08f) renderer?.poke()
                        }
                    },
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = false
                        try {
                            renderer = CompanionRenderer(ctx).also { r ->
                                r.onGreeting = { AssistantBrain.greet() }
                                r.mouthLevel = { AssistantBrain.voiceLevel() }
                                r.attach(this)
                            }
                        } catch (t: Throwable) {
                            Logger.error("CompanionScreen", "3D failed", t)
                            failed = true
                        }
                    }
                }
            )
        }
        //nome dela embaixo, num vidro
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 4.dp, bottom = 4.dp)
                .cryoGlass(shape = RoundedCornerShape(50), cornerRadius = 16.dp)
                .padding(start = 4.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.size(20.dp).clip(CircleShape).cryoBackground(cryoGradient()),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_cryo_snowflake), null, Modifier.size(12.dp), tint = CryoGlassColors.Deep)
            }
            Text(
                text = "${AssistantBrain.name} - v1.1",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black, letterSpacing = 0.5.sp),
                color = Color.White
            )
            if (AssistantBrain.speaking) SpeakingBars()
        }
        if (failed) {
            Text(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                text = stringResource(R.string.cryo_companion_3d_failed),
                color = CryoGlassColors.Frost,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** Barrinhas que pulam enquanto ela fala. */
@Composable
private fun SpeakingBars() {
    val tr = rememberInfiniteTransition(label = "bars")
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val h by tr.animateFloat(4f, 14f, infiniteRepeatable(tween(320 + i * 90, easing = LinearEasing), RepeatMode.Reverse), label = "b$i")
            Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(50)).background(CryoGlassColors.Ice))
        }
    }
}

@Composable
internal fun ChatPanel(modifier: Modifier, onSettings: () -> Unit) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val msgs = AssistantBrain.messages.filter { it.role != AiMessage.Role.SYSTEM }
    val streaming = AssistantBrain.streaming
    LaunchedEffect(msgs.size, streaming?.length) {
        val count = msgs.size + (if (streaming != null) 1 else 0)
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(
        modifier = modifier
            .cryoGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, opaque = true)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        //cabeçalho
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).cryoBackground(cryoGradient()),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_cryo_snowflake), null, Modifier.size(22.dp), tint = CryoGlassColors.Deep)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AssistantBrain.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Black,
                        brush = Brush.horizontalGradient(listOf(Color.White, CryoGlassColors.Ice))
                    )
                )
                Text(
                    text = AssistantBrain.status,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = lerp(CryoGlassColors.Ice, Color.White, 0.5f).copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            //limpa a conversa inteira
            RoundIcon(R.drawable.ic_delete_outlined) { AssistantBrain.clearChat() }
            RoundIcon(if (AssistantBrain.voiceOn) R.drawable.ic_cryo_volume_on else R.drawable.ic_cryo_volume_off) {
                AssistantBrain.changeVoice(!AssistantBrain.voiceOn)
            }
            RoundIcon(R.drawable.ic_settings_filled, onClick = onSettings)
        }

        ModeSelector()

        AssistantBrain.downloadProgress?.let { p ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.cryo_companion_downloading, (p * 100).toInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = CryoGlassColors.Frost
                )
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = CryoGlassColors.Ice)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(msgs) { m -> Bubble(text = m.text, mine = m.role == AiMessage.Role.USER) }
            if (streaming != null) item { Bubble(text = streaming.ifEmpty { "…" }, mine = false, live = true) }
        }

        AssistantBrain.lastError?.let { err ->
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x33FF6B7A))
                    .border(1.dp, Color(0x99FF6B7A), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                text = err,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
        }

        //digitação
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(Color.Black.copy(alpha = 0.25f))
                    .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.35f), RoundedCornerShape(23.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (input.isEmpty()) {
                    Text(stringResource(R.string.cryo_companion_input_hint, AssistantBrain.name), color = CryoGlassColors.Frost.copy(alpha = 0.5f), style = MaterialTheme.typography.bodyMedium)
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it; AssistantBrain.touch() },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(CryoGlassColors.Ice),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { AssistantBrain.send(input); input = "" })
                )
            }
            val busy = AssistantBrain.busy
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .cryoBackground(cryoGradient())
                    .clickable {
                        if (busy) AssistantBrain.stop() else if (input.isNotBlank()) { AssistantBrain.send(input); input = "" }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(if (busy) R.drawable.ic_cryo_stop else R.drawable.ic_cryo_send), null, Modifier.size(20.dp), tint = CryoGlassColors.Deep)
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = CryoGlassColors.Ice)
    }
}

@Composable
private fun ModeSelector() {
    val modes = listOf(
        AiMode.AUTO to R.string.cryo_companion_mode_auto,
        AiMode.LOCAL to R.string.cryo_companion_mode_local,
        AiMode.CLOUD to R.string.cryo_companion_mode_cloud
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.22f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        modes.forEach { (mode, label) ->
            val sel = AssistantBrain.mode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(50))
                    .then(if (sel) Modifier.cryoBackground(cryoGradient()) else Modifier)
                    .clickable { AssistantBrain.changeMode(mode) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (sel) CryoGlassColors.Deep else CryoGlassColors.Frost
                )
            }
        }
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean, live: Boolean = false) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = RoundedCornerShape(18.dp)
        Text(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(shape)
                .then(
                    if (mine) Modifier.cryoBackground(cryoGradient())
                    else Modifier.background(Color.White.copy(alpha = if (live) 0.12f else 0.08f)).border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.3f), shape)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (mine) CryoGlassColors.Deep else Color.White
        )
    }
}

/** Autorização antes de qualquer download de modelo. */
@Composable
private fun DownloadDialog(offer: AssistantBrain.DownloadOffer) {
    val (title, size) = when (offer) {
        is AssistantBrain.DownloadOffer.OnDevice -> offer.model.label to offer.model.sizeBytes
        is AssistantBrain.DownloadOffer.Ollama -> "Ollama: ${offer.model}" to 0L
        AssistantBrain.DownloadOffer.Voice -> stringResource(R.string.cryo_companion_voice_label) to HyokaVoice.TOTAL_BYTES
    }
    val isVoice = offer == AssistantBrain.DownloadOffer.Voice
    val intro = offer is AssistantBrain.DownloadOffer.OnDevice && offer.intro
    Dialog(onDismissRequest = { AssistantBrain.dismissOffer() }) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .cryoGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, opaque = true)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(when { isVoice -> R.string.cryo_companion_voice_title; intro -> R.string.cryo_companion_ai_tip_title; else -> R.string.cryo_companion_download_title }),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White
            )
            Text(
                text = when {
                    isVoice -> stringResource(R.string.cryo_companion_voice_body, "${size / 1_000_000} MB")
                    intro -> stringResource(R.string.cryo_companion_ai_tip_body, AssistantBrain.name, title, "${size / 1_000_000} MB")
                    else -> stringResource(R.string.cryo_companion_download_body, title, if (size > 0) "${size / 1_000_000} MB" else "?")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = CryoGlassColors.Frost
            )
            if (!isVoice) AssistantBrain.hardware?.let {
                Text(it.summary(), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = CryoGlassColors.Ice)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CryoTonalButton(modifier = Modifier.weight(1f), onClick = { AssistantBrain.dismissOffer() }) { Text(stringResource(R.string.cryo_companion_not_now)) }
                CryoButton(modifier = Modifier.weight(1f), onClick = { AssistantBrain.acceptDownload(offer) }) { Text(stringResource(R.string.cryo_companion_download)) }
            }
        }
    }
}

/** Aviso depois da IA recomendada: como deixar a voz dela realista com uma chave da nuvem. */
@Composable
private fun VoiceTipDialog(onOpenSettings: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Dialog(onDismissRequest = { AssistantBrain.voiceTip = false }) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .cryoGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, opaque = true)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.cryo_companion_voice_tip_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White)
            Text(stringResource(R.string.cryo_companion_voice_tip_body), style = MaterialTheme.typography.bodyMedium, color = CryoGlassColors.Frost)
            CryoTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { runCatching { uri.openUri(com.russoviller.cryogenic.assistant.voice.CloudVoiceProvider.FISH.keyUrl) } }
            ) { Text(stringResource(R.string.cryo_companion_voice_tip_key)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CryoTonalButton(modifier = Modifier.weight(1f), onClick = { AssistantBrain.voiceTip = false }) { Text(stringResource(R.string.cryo_companion_voice_tip_ok)) }
                CryoButton(modifier = Modifier.weight(1f), onClick = { AssistantBrain.voiceTip = false; onOpenSettings() }) { Text(stringResource(R.string.cryo_companion_voice_tip_settings)) }
            }
        }
    }
}

/** Configurações da IA: modelos locais, Ollama e nuvem. */
@Composable
private fun AiSettingsDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var endpoint by remember { mutableStateOf(AssistantBrain.ollamaEndpoint) }
    var base by remember { mutableStateOf(AssistantBrain.cloudBaseUrl) }
    var model by remember { mutableStateOf(AssistantBrain.cloudModel) }
    var key by remember { mutableStateOf(AssistantBrain.cloudKey) }
    var vProvider by remember { mutableStateOf(AssistantBrain.cloudVoiceProvider) }
    var vKey by remember { mutableStateOf(AssistantBrain.cloudVoiceKey) }
    var vId by remember { mutableStateOf(AssistantBrain.cloudVoiceId) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    fun saveVoice() {
        AssistantBrain.cloudVoiceProvider = vProvider
        AssistantBrain.cloudVoiceKey = vKey
        AssistantBrain.cloudVoiceId = vId
    }
    var ollamaModels by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var installed by remember { mutableStateOf(AssistantBrain.installedLocal()) }
    LaunchedEffect(endpoint) { ollamaModels = AssistantBrain.ollamaModels() }
    val recommended = AssistantBrain.recommendedLocal()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .cryoGlass(shape = RoundedCornerShape(26.dp), cornerRadius = 26.dp, opaque = true)
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.cryo_companion_settings), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White)
            AssistantBrain.hardware?.let { hw ->
                Section(stringResource(R.string.cryo_companion_device))
                Text(hw.summary(), style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), color = CryoGlassColors.Ice)
                Text(stringResource(R.string.cryo_companion_tier, hw.tier.name), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost)
            }

            Section(stringResource(R.string.cryo_companion_voice))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cryo_companion_voice_label), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    Text(
                        (if (AssistantBrain.voiceInstalled) stringResource(R.string.cryo_companion_voice_ready) + " · " else "${HyokaVoice.TOTAL_BYTES / 1_000_000} MB · ") +
                            stringResource(R.string.cryo_companion_voice_hint),
                        color = CryoGlassColors.Frost.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall
                    )
                }
                if (AssistantBrain.voiceInstalled) {
                    CryoTonalButton(onClick = { AssistantBrain.deleteVoice() }) { Text(stringResource(R.string.cryo_companion_delete)) }
                } else {
                    CryoButton(
                        enabled = AssistantBrain.downloadProgress == null,
                        onClick = { AssistantBrain.downloadOffer = AssistantBrain.DownloadOffer.Voice; onDismiss() }
                    ) { Text(stringResource(R.string.cryo_companion_download)) }
                }
            }

            //voz realista na nuvem (chave da própria pessoa)
            Section(stringResource(R.string.cryo_companion_cloud_voice))
            Text(stringResource(R.string.cryo_companion_cloud_voice_hint), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.russoviller.cryogenic.assistant.voice.CloudVoiceProvider.entries.forEach { p ->
                    PresetChip(p.label, selected = p == vProvider) {
                        if (p != vProvider) { vProvider = p; vId = "" }
                    }
                }
            }
            Field(vKey, { vKey = it }, stringResource(R.string.cryo_companion_cloud_key), secret = true)
            Field(vId, { vId = it }, stringResource(R.string.cryo_companion_voice_id, vProvider.defaultVoice.ifBlank { "fish.audio/m/…" }))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CryoTonalButton(modifier = Modifier.weight(1f), onClick = { runCatching { uri.openUri(vProvider.keyUrl) } }) { Text(stringResource(R.string.cryo_companion_get_key)) }
                CryoButton(modifier = Modifier.weight(1f), enabled = vKey.isNotBlank(), onClick = { saveVoice(); AssistantBrain.testVoice() }) { Text(stringResource(R.string.cryo_companion_test_voice)) }
            }

            Section(stringResource(R.string.cryo_companion_local_models))
            LocalModel.entries.forEach { m ->
                val isInstalled = m in installed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, CryoGlassColors.Ice.copy(alpha = if (m == recommended) 0.7f else 0.2f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.label, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        Text(
                            "${m.sizeBytes / 1_000_000} MB · ${m.ramLabel}+ GB RAM" + if (m == recommended) " · " + stringResource(R.string.cryo_companion_recommended) else "",
                            color = CryoGlassColors.Frost.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (isInstalled) {
                        CryoTonalButton(onClick = { AssistantBrain.selectLocal(m) }) { Text(stringResource(R.string.cryo_companion_use)) }
                        CryoTonalButton(onClick = { AssistantBrain.deleteLocal(m); installed = installed - m }) { Text(stringResource(R.string.cryo_companion_delete)) }
                    } else {
                        //sem RAM suficiente o modelo nem abre (e pode fechar o app): não deixa baixar
                        val fits = AssistantBrain.hardware?.let { m.minRamGb <= it.totalRamGb } ?: true
                        CryoButton(
                            enabled = AssistantBrain.downloadProgress == null && fits,
                            onClick = { AssistantBrain.downloadOffer = AssistantBrain.DownloadOffer.OnDevice(m); onDismiss() }
                        ) { Text(stringResource(R.string.cryo_companion_download)) }
                    }
                }
            }

            Section("Ollama")
            Text(stringResource(R.string.cryo_companion_ollama_hint), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost)
            Field(endpoint, { endpoint = it }, "http://127.0.0.1:11434")
            Text(
                if (ollamaModels.isEmpty()) stringResource(R.string.cryo_companion_ollama_none)
                else ollamaModels.joinToString { it.first },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = CryoGlassColors.Ice
            )
            if (ollamaModels.isEmpty()) {
                Text(stringResource(R.string.cryo_companion_ollama_suggest, AssistantBrain.ollamaSuggested()), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost)
            }

            Section(stringResource(R.string.cryo_companion_cloud))
            Text(stringResource(R.string.cryo_companion_cloud_hint), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost)
            //serviços prontos: preenche o endereço e um modelo bom (a chave é da pessoa)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CLOUD_PRESETS.forEach { pr ->
                    PresetChip(pr.name, selected = base.trim().trimEnd('/') == pr.base) {
                        base = pr.base; model = pr.model
                        runCatching { if (key.isBlank()) uri.openUri(pr.keyUrl) }
                    }
                }
            }
            Field(base, { base = it }, "https://api.groq.com/openai/v1")
            Field(model, { model = it }, stringResource(R.string.cryo_companion_cloud_model))
            Field(key, { key = it }, stringResource(R.string.cryo_companion_cloud_key), secret = true)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CryoTonalButton(modifier = Modifier.weight(1f), onClick = { AssistantBrain.clearChat(); onDismiss() }) { Text(stringResource(R.string.cryo_companion_clear)) }
                CryoButton(modifier = Modifier.weight(1f), onClick = {
                    AssistantBrain.ollamaEndpoint = endpoint
                    AssistantBrain.cloudBaseUrl = base
                    AssistantBrain.cloudModel = model
                    AssistantBrain.cloudKey = key
                    saveVoice()
                    scope.launch { AssistantBrain.refresh() }
                    onDismiss()
                }) { Text(stringResource(R.string.cryo_companion_save)) }
            }
        }
    }
}

private class CloudPreset(val name: String, val base: String, val model: String, val keyUrl: String)

/** Serviços de IA na nuvem com plano grátis ou barato (modelos espertos). */
private val CLOUD_PRESETS = listOf(
    CloudPreset("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-flash-latest", "https://aistudio.google.com/apikey"),
    CloudPreset("Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b", "https://console.groq.com/keys"),
    CloudPreset("Pollinations", "https://gen.pollinations.ai/v1", "openai", "https://enter.pollinations.ai"),
    CloudPreset("OpenAI", "https://api.openai.com/v1", "gpt-5-mini", "https://platform.openai.com/api-keys")
)

@Composable
private fun PresetChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .then(if (selected) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Color.White.copy(alpha = 0.07f)))
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text, color = if (selected) CryoGlassColors.Deep else Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontWeight = FontWeight.Bold),
        color = lerp(CryoGlassColors.Ice, Color.White, 0.4f)
    )
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, secret: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = CryoGlassColors.Frost.copy(alpha = 0.45f), style = MaterialTheme.typography.bodySmall)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(CryoGlassColors.Ice),
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri)
        )
    }
}
