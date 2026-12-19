package com.russoviller.cryogenic.ui.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.account.wardrobe.toArmModel
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import com.russoviller.cryogenic.setting.AllSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Tempo que o botão precisa ficar pressionado. */
private const val HOLD_MS = 3500

/* Roteiro da cutscene, em segundos (total: 11,4 s). */
private const val T_DARK = 2.0f      // a tela termina de escurecer (limbo preto)
private const val T_STAR = 1.8f      // a estrela cadente cruza o céu (plano 1 da cena 3D)
private const val T_BOOM = 7.4f      // a estrela bate no chão: explosão, a interface troca aqui
private const val T_END = 11.4f

/** Estado do Liquid Glass e da cutscene de entrada. */
object CryoInterface2 {
    /** Cutscene tocando agora. */
    var playing by mutableStateOf(false)
        private set

    val enabled: Boolean get() = AllSettings.cryoInterface2.state

    // ------------------------------------------------ transformação sem cutscene
    /** Interface antiga (foto da tela) sendo transformada em Liquid Glass pela onda. */
    var morphing by mutableStateOf(false)
        private set
    internal var morphSnapshot: androidx.compose.ui.graphics.ImageBitmap? = null
    private var morphBitmap: android.graphics.Bitmap? = null
    /** Foto de uma janela por cima (ex.: a janela de ajustes do Liquid Glass), dissolvida na mesma onda. */
    internal var morphDialogSnapshot: androidx.compose.ui.graphics.ImageBitmap? = null
    private var morphDialogBitmap: android.graphics.Bitmap? = null
    /** Onde a janela do Launcher começa na tela (a onda é calculada nas coordenadas dela). */
    internal var morphWindowOnScreen: Offset = Offset.Zero
    /** Ponto de partida da onda (centro do botão), na janela. */
    internal var morphOrigin: Offset = Offset.Zero
    /** Progresso da onda (0..1), lido só na hora de desenhar. */
    internal val morph = mutableFloatStateOf(0f)
    /** Distância até o canto mais longe, em fração do maior lado da janela. */
    internal var morphReach = 1.2f
    internal var morphMaxDim = 1f

    /** Raio da onda (px na janela) para um progresso. */
    internal fun morphRadius(p: Float = morph.floatValue): Float = easeOut(p) * morphReach * morphMaxDim

    /** Activity de um Context (para tirar a foto da janela). */
    fun android.content.Context.activityOrNull(): android.app.Activity? = findActivity()

    /** Forma da onda da transformação atual. */
    internal var morphStyle: com.russoviller.cryogenic.setting.enums.CryoLiquidWave =
        com.russoviller.cryogenic.setting.enums.CryoLiquidWave.RANDOM
    /** Tamanho da janela na foto (px). */
    internal var morphSize: Size = Size.Zero
    /** Onda de 3 pontos: os pontos e o raio que cobre a tela inteira. */
    internal var morphPoints: List<Offset> = emptyList()
    internal var morphPointsReach = 1f

    /**
     * Troca a interface numa onda, sem cutscene: tira uma foto da tela, troca a interface na hora
     * (liga ou desliga o Liquid Glass) e a foto some na onda escolhida em Ajustes > Liquid Glass.
     * A onda "Aleatória" sai de [originInWindow] (o botão ou o ponto tocado).
     */
    internal fun startMorph(
        activity: android.app.Activity,
        originInWindow: Offset,
        scope: kotlinx.coroutines.CoroutineScope,
        target: Boolean = true,
        extraWindow: android.view.Window? = null
    ) {
        if (playing || morphing || AllSettings.cryoInterface2.getValue() == target) return
        scope.launch {
            val bmp = activity.window?.let { captureWindow(it) }
            if (bmp == null) {
                AllSettings.cryoInterface2.save(target)
                return@launch
            }
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
            val far = maxOf(
                originInWindow.getDistance(),
                (originInWindow - Offset(w, 0f)).getDistance(),
                (originInWindow - Offset(0f, h)).getDistance(),
                (originInWindow - Offset(w, h)).getDistance()
            )
            morphMaxDim = maxOf(w, h)
            morphReach = far / morphMaxDim * 1.12f + 0.05f
            morphSize = Size(w, h)
            morphStyle = runCatching {
                if (target) AllSettings.cryoLiquidWaveOn.getValue() else AllSettings.cryoLiquidWaveOff.getValue()
            }.getOrDefault(com.russoviller.cryogenic.setting.enums.CryoLiquidWave.RANDOM)
            morphPoints = listOf(Offset(w * 0.17f, h * 0.22f), Offset(w * 0.83f, h * 0.30f), Offset(w * 0.50f, h * 0.86f))
            morphPointsReach = coverRadius(morphPoints, w, h) * 1.12f
            morphBitmap = bmp
            val loc = IntArray(2)
            runCatching { activity.window.decorView.getLocationOnScreen(loc) }
            morphWindowOnScreen = Offset(loc[0].toFloat(), loc[1].toFloat())
            val extra = extraWindow?.let { runCatching { captureWindow(it) }.getOrNull() }
            morphDialogBitmap = extra
            morphDialogSnapshot = extra?.asImageBitmap()
            morphSnapshot = bmp.asImageBitmap()
            morphOrigin = originInWindow
            morph.floatValue = 0f
            morphing = true
            AllSettings.cryoInterface2.save(target)
        }
    }

    /** Menor raio que, saindo dos pontos, cobre a tela toda (amostrado numa grade). */
    private fun coverRadius(points: List<Offset>, w: Float, h: Float): Float {
        var worst = 0f
        val n = 24
        for (i in 0..n) for (j in 0..n) {
            val q = Offset(w * i / n, h * j / n)
            val near = points.minOf { (it - q).getDistance() }
            if (near > worst) worst = near
        }
        return worst
    }

    /**
     * Liga ou desliga pelo toque em [originInWindow]: desligar e ligar sem cutscene usam a onda;
     * ligar com a cutscene ativa toca a cutscene.
     */
    fun request(
        activity: android.app.Activity?,
        originInWindow: Offset,
        scope: kotlinx.coroutines.CoroutineScope,
        /** Janela por cima do Launcher (ex.: janela de ajustes) que também se transforma na onda. */
        extraWindow: android.view.Window? = null
    ) {
        if (playing || morphing) return
        val on = AllSettings.cryoInterface2.getValue()
        val canMorph = activity != null && android.os.Build.VERSION.SDK_INT >= 26
        when {
            on && canMorph -> startMorph(activity!!, originInWindow, scope, target = false, extraWindow = extraWindow)
            on -> AllSettings.cryoInterface2.save(false)
            !AllSettings.cryoLiquidSkipCutscene.getValue() -> playing = true
            canMorph -> startMorph(activity!!, originInWindow, scope, target = true, extraWindow = extraWindow)
            else -> AllSettings.cryoInterface2.save(true)
        }
    }

    internal fun endMorph() {
        morphing = false
        morphSnapshot = null
        morph.floatValue = 0f
        morphBitmap?.let { b -> android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ b.recycle() }, 300L) }
        morphBitmap = null
        morphDialogSnapshot = null
        morphDialogBitmap?.let { b -> android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ b.recycle() }, 300L) }
        morphDialogBitmap = null
    }

    /** Centro da onda de vidro na janela durante a transformação (null = centro da tela). */
    fun waveCenter(): Offset? = when {
        morphing -> morphOrigin
        playing && cutsceneImpact != null -> cutsceneImpact
        else -> null
    }

    /** Onde a estrela cadente bate no chão (na janela): centro da explosão e da abertura. */
    internal var cutsceneImpact: Offset? = null

    /** Fator do som dos wallpapers (0..1): abaixa junto com a tela escurecendo e volta no fim. */
    val audioScale = mutableFloatStateOf(1f)

    /** Sala da Hyoka: escurece o wallpaper (0..1) e abaixa o som dele (multiplicador do volume). */
    val roomDim = mutableFloatStateOf(0f)
    val roomDuck = mutableFloatStateOf(1f)

    /** Tempo da cutscene em segundos (lido na hora de desenhar, sem recompor). */
    val time = mutableFloatStateOf(0f)

    /**
     * Raio da abertura depois da explosão, em fração do maior lado da tela: a interface nova
     * aparece por um círculo que cresce do centro (e a onda de vidro corre na borda dele).
     */
    fun revealFraction(): Float {
        if (morphing) return if (morphStyle == com.russoviller.cryogenic.setting.enums.CryoLiquidWave.RANDOM) morphRadius() / morphMaxDim else 0f
        if (!playing) return 0f
        val p = time.floatValue - T_BOOM - 0.35f
        if (p <= 0f) return 0f
        val k = (p / 2.3f).coerceIn(0f, 1f)
        val e = 1f - (1f - k) * (1f - k) * (1f - k)
        return 1.15f * e
    }

    /** Força da onda de vidro sobre a interface (0 quando parada). */
    fun waveAmplitude(): Float {
        if (morphing) {
            //a onda de vidro do Android 13+ é circular: só acompanha a onda "Aleatória"
            if (morphStyle != com.russoviller.cryogenic.setting.enums.CryoLiquidWave.RANDOM) return 0f
            val p = morph.floatValue
            return (p / 0.08f).coerceIn(0f, 1f) * (1f - p).coerceIn(0f, 1f) * 0.85f
        }
        if (!playing) return 0f
        val p = time.floatValue - T_BOOM - 0.35f
        if (p <= 0f || p >= 2.5f) return 0f
        val inK = (p / 0.25f).coerceIn(0f, 1f)
        return inK * (1f - p / 2.5f)
    }

    /** Liga (com cutscene, se não estiver ignorada) ou desliga o Liquid Glass. */
    fun toggle() {
        if (playing) return
        when {
            //voltar para a interface padrão é direto, sem cutscene
            AllSettings.cryoInterface2.getValue() -> AllSettings.cryoInterface2.save(false)
            AllSettings.cryoLiquidSkipCutscene.getValue() -> AllSettings.cryoInterface2.save(true)
            else -> playing = true
        }
    }

    internal fun finish() {
        cutsceneImpact = null
        if (!AllSettings.cryoInterface2.getValue()) AllSettings.cryoInterface2.save(true)
        audioScale.floatValue = 1f
        time.floatValue = 0f
        playing = false
    }
}

/**
 * Botão "Liquid Glass" da barra do topo.
 * Para ligar: segurar por 3,5 segundos (a pílula enche de líquido), ou um toque com
 * "Ignorar tempo de pressionar" ligado. Para voltar ao padrão: um toque.
 */
@Composable
fun Interface2Button(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val wave = rememberCryoClock(1400, enabled = progress.value > 0f)
    val skipHold = AllSettings.cryoLiquidSkipHold.state
    val hint = stringResource(R.string.cryo_ui2_hold_hint)
    val on = CryoInterface2.enabled
    var center by remember { mutableStateOf(Offset.Zero) }
    //liga: sem cutscene, a onda sai deste botão
    fun activate() {
        CryoInterface2.request(context.findActivity(), center, scope)
    }
    Row(
        modifier = modifier
            .height(38.dp)
            .onGloballyPositioned { center = it.boundsInWindow().center }
            .then(if (on) Modifier.cryoGlow(19.dp, selected = true, strength = 0.8f) else Modifier)
            .cryoGlass(shape = cryoGlassShape(19.dp), glow = false, cornerRadius = 19.dp, selected = on)
            .drawWithContent {
                //enchimento do "segurar": líquido com a frente ondulando
                val p = progress.value
                if (p > 0f) {
                    val front = size.width * p
                    val amp = 3.dp.toPx() * (1f - p * 0.5f)
                    val phase = wave.value * 6.2832f
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(front, 0f)
                        val steps = 12
                        for (i in 0..steps) {
                            val y = size.height * i / steps
                            lineTo(front + sin(phase + i * 0.9f) * amp, y)
                        }
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(path, brush = Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.18f), Color.White.copy(alpha = 0.36f))))
                }
                drawContent()
            }
            .pointerInput(on, skipHold) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (on) {
                        //ligado: um toque volta para a interface padrão
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            //desliga numa onda que sai deste botão
                            CryoInterface2.request(context.findActivity(), center, scope)
                        }
                        return@awaitEachGesture
                    }
                    if (skipHold) {
                        //sem tempo de pressionar: um toque liga
                        if (waitForUpOrCancellation() != null) {
                            hapticConfirm(view)
                            activate()
                        }
                        return@awaitEachGesture
                    }
                    var completed = false
                    val job: Job = scope.launch {
                        progress.snapTo(0f)
                        var tick = 1
                        progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)) {
                            //pulsos leves a cada quarto do caminho
                            if (value >= tick * 0.25f && tick < 4) {
                                tick++
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        completed = true
                        hapticConfirm(view)
                        activate()
                        progress.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (!completed) {
                        val short = progress.value < 0.12f
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(220)) }
                        if (short) com.russoviller.cryogenic.utils.CryoToast.makeText(context, hint, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .cryoBackground(cryoGradient()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(17.dp),
                painter = painterResource(R.drawable.ic_star_filled),
                contentDescription = null,
                tint = CryoGlassColors.Deep
            )
        }
        Text(
            text = "Liquid Glass",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1
        )
    }
}

internal tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Foto exata da janela (inclui vídeo do wallpaper e efeitos), pelo PixelCopy. */
private suspend fun captureWindow(window: android.view.Window): android.graphics.Bitmap? {
    if (android.os.Build.VERSION.SDK_INT < 26) return null
    val view = window.decorView
    if (view.width <= 0 || view.height <= 0) return null
    val bmp = runCatching { android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888) }
        .getOrNull() ?: return null
    return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        runCatching {
            android.view.PixelCopy.request(window, bmp, { result ->
                if (result == android.view.PixelCopy.SUCCESS) cont.resumeWith(Result.success(bmp)) else {
                    bmp.recycle()
                    cont.resumeWith(Result.success(null))
                }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        }.onFailure {
            bmp.recycle()
            cont.resumeWith(Result.success(null))
        }
    }
}

/** Contorno da onda: um círculo com ondulações em várias direções (forma orgânica, não um anel perfeito). */
private fun morphWavePath(center: Offset, radius: Float, phase: Float, amp: Float): Path = Path().apply {
    val steps = 120
    for (i in 0..steps) {
        val a = i / steps.toFloat() * 6.2832f
        val wobble = 0.055f * sin(5f * a + phase) + 0.035f * sin(8f * a - phase * 1.7f) + 0.022f * sin(13f * a + phase * 0.6f)
        val r = (radius * (1f + wobble * amp)).coerceAtLeast(0f)
        val x = center.x + cos(a) * r
        val y = center.y + sin(a) * r
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Transformação da interface (ligar sem cutscene ou desligar o Liquid Glass): a foto da interface
 * antiga fica por cima e vai sendo "dissolvida" pela onda escolhida (aleatória a partir do toque,
 * de cima, de baixo, da esquerda ou de 3 pontos que se juntam). Na frente da onda corre um aro de
 * vidro brilhante. 1,5 s.
 */
@Composable
fun Interface2Morph(
    modifier: Modifier = Modifier,
    /** true: desenha a foto da janela de cima (ajustes), seguindo a onda da tela principal. */
    overWindow: Boolean = false
) {
    if (!CryoInterface2.morphing) return
    val img = (if (overWindow) CryoInterface2.morphDialogSnapshot else CryoInterface2.morphSnapshot) ?: return
    //pos: onde o Canvas está na própria janela (para a foto); shift: deslocamento das
    //coordenadas da onda (janela do Launcher) para as do Canvas
    var pos by remember { mutableStateOf(Offset.Zero) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    if (!overWindow) LaunchedEffect(img) {
        val start = withFrameNanos { it }
        val duration = 1500_000_000L
        while (true) {
            val now = withFrameNanos { it }
            val p = ((now - start).toFloat() / duration).coerceIn(0f, 1f)
            CryoInterface2.morph.floatValue = p
            if (p >= 1f) break
        }
        CryoInterface2.endMorph()
    }
    Canvas(modifier = modifier.onGloballyPositioned {
        pos = it.positionInWindow()
        shift = if (overWindow) it.positionOnScreen() - CryoInterface2.morphWindowOnScreen else pos
    }) {
        val p = CryoInterface2.morph.floatValue
        val full = CryoInterface2.morphSize.takeIf { it.width > 0f && it.height > 0f } ?: size
        val phase = p * 9f
        val fade = (1f - p).coerceIn(0f, 1f)
        when (val style = CryoInterface2.morphStyle) {
            com.russoviller.cryogenic.setting.enums.CryoLiquidWave.RANDOM -> {
                val origin = CryoInterface2.morphOrigin - shift
                val radius = CryoInterface2.morphRadius(p)
                val amp = 1f - p * 0.4f
                val hole = morphWavePath(origin, radius, phase, amp)
                clipPath(hole, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
                    drawImage(img, topLeft = Offset(-pos.x, -pos.y))
                    drawFrontGlow(origin, radius)
                }
                if (radius > 1f) {
                    drawRim(hole, fade)
                    drawPath(morphWavePath(origin, (radius - 9.dp.toPx()).coerceAtLeast(0f), phase + 0.8f, amp), color = CryoGlassColors.Aurora.copy(alpha = 0.35f * fade), style = Stroke(width = 2.dp.toPx()))
                    drawPath(morphWavePath(origin, (radius * 0.72f).coerceAtLeast(0f), -phase, amp * 0.8f), color = Color.White.copy(alpha = 0.22f * fade), style = Stroke(width = 1.5.dp.toPx()))
                }
            }
            com.russoviller.cryogenic.setting.enums.CryoLiquidWave.THREE_POINTS -> {
                //três ondas nascem em pontos diferentes (uma depois da outra) e se juntam
                val reach = CryoInterface2.morphPointsReach
                val circles = CryoInterface2.morphPoints.mapIndexed { index, point ->
                    val delay = index * 0.09f
                    val k = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
                    Triple(point - shift, easeOut(k) * reach, index)
                }
                var hole = Path()
                circles.forEach { (c, r, index) ->
                    if (r > 0.5f) {
                        val wave = morphWavePath(c, r, phase + index * 2.1f, 1f - p * 0.4f)
                        val union = Path()
                        union.op(hole, wave, androidx.compose.ui.graphics.PathOperation.Union)
                        hole = union
                    }
                }
                clipPath(hole, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
                    drawImage(img, topLeft = Offset(-pos.x, -pos.y))
                    circles.forEach { (c, r, _) -> if (r > 0.5f) drawFrontGlow(c, r) }
                }
                drawRim(hole, fade)
            }
            else -> {
                //frente reta ondulada atravessando a tela
                val vertical = style != com.russoviller.cryogenic.setting.enums.CryoLiquidWave.LEFT_RIGHT
                val along = if (vertical) full.height else full.width
                val across = if (vertical) full.width else full.height
                val amp = 22.dp.toPx() * (1f - p * 0.35f)
                val band = 64.dp.toPx()
                val front = easeOut(p) * (along + amp * 2f + band) - amp
                fun map(a: Float, f: Float): Offset = when (style) {
                    com.russoviller.cryogenic.setting.enums.CryoLiquidWave.BOTTOM_UP -> Offset(a, full.height - f)
                    com.russoviller.cryogenic.setting.enums.CryoLiquidWave.LEFT_RIGHT -> Offset(f, a)
                    else -> Offset(a, f)
                } - shift
                fun wobble(a: Float, ph: Float): Float {
                    val x = a / across * 6.2832f
                    return amp * (0.55f * sin(3f * x + ph) + 0.3f * sin(7f * x - ph * 1.7f) + 0.15f * sin(13f * x + ph * 0.6f))
                }
                val steps = 90
                val line = Path()
                val hole = Path().apply {
                    val m0 = map(0f, -band * 4f)
                    moveTo(m0.x, m0.y)
                    val m1 = map(across, -band * 4f)
                    lineTo(m1.x, m1.y)
                    for (i in steps downTo 0) {
                        val a = across * i / steps
                        val q = map(a, front + wobble(a, phase))
                        lineTo(q.x, q.y)
                    }
                    close()
                }
                for (i in 0..steps) {
                    val a = across * i / steps
                    val q = map(a, front + wobble(a, phase))
                    if (i == 0) line.moveTo(q.x, q.y) else line.lineTo(q.x, q.y)
                }
                clipPath(hole, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
                    drawImage(img, topLeft = Offset(-pos.x, -pos.y))
                    //faixa de gelo à frente da onda
                    drawRect(
                        brush = Brush.linearGradient(
                            0f to Color.White.copy(alpha = 0.26f),
                            1f to Color.Transparent,
                            start = map(0f, front),
                            end = map(0f, front + band)
                        )
                    )
                }
                if (front > -amp) {
                    drawRim(line, fade)
                    val inner = Path()
                    val trail = Path()
                    for (i in 0..steps) {
                        val a = across * i / steps
                        val q = map(a, front - 9.dp.toPx() + wobble(a, phase + 0.8f))
                        val t = map(a, front * 0.72f + wobble(a, -phase) * 0.8f)
                        if (i == 0) { inner.moveTo(q.x, q.y); trail.moveTo(t.x, t.y) } else { inner.lineTo(q.x, q.y); trail.lineTo(t.x, t.y) }
                    }
                    drawPath(inner, color = CryoGlassColors.Aurora.copy(alpha = 0.35f * fade), style = Stroke(width = 2.dp.toPx()))
                    drawPath(trail, color = Color.White.copy(alpha = 0.22f * fade), style = Stroke(width = 1.5.dp.toPx()))
                }
            }
        }
    }
}

/** Faixa de gelo à frente de uma onda circular: a interface antiga começa a virar vidro. */
private fun DrawScope.drawFrontGlow(origin: Offset, radius: Float) {
    val band = 64.dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            0f to Color.Transparent,
            (radius / (radius + band)).coerceIn(0f, 0.999f) to Color.White.copy(alpha = 0.26f),
            1f to Color.Transparent,
            center = origin,
            radius = radius + band
        ),
        radius = radius + band,
        center = origin
    )
}

/** Aro de vidro na frente da onda: brilho largo + linha clara. */
private fun DrawScope.drawRim(path: Path, fade: Float) {
    drawPath(path, color = CryoGlassColors.Ice.copy(alpha = 0.22f * fade + 0.06f), style = Stroke(width = 26.dp.toPx()))
    drawPath(path, color = Color.White.copy(alpha = 0.75f * fade + 0.1f), style = Stroke(width = 3.dp.toPx()))
}

private fun hapticConfirm(view: android.view.View) {
    val type = if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM
    else android.view.HapticFeedbackConstants.LONG_PRESS
    view.performHapticFeedback(type)
}

private fun smooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun easeOut(x: Float): Float {
    val t = 1f - x.coerceIn(0f, 1f)
    return 1f - t * t * t
}

private class Spark(val angle: Float, val speed: Float, val size: Float, val tint: Int, val drag: Float, val twinkle: Float)
private class Dot(val x: Float, val y: Float, val size: Float, val phase: Float)
private class Burst(val x: Float, val y: Float, val at: Float, val tint: Int, val sparks: List<Spark>)
private class Shard(val angle: Float, val speed: Float, val size: Float, val spin: Float, val tint: Int)
private class Ember(val x: Float, val delay: Float, val speed: Float, val sway: Float, val size: Float, val phase: Float)

/** Sons da cutscene (gerados para o Cryogenic). SoundPool: toca sem travar a animação. */
private class CutsceneSounds(context: android.content.Context) {
    private val pool = android.media.SoundPool.Builder()
        .setMaxStreams(5)
        .setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_GAME)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val loaded = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val ocean: Int
    private val twinkle: Int
    private val flyby: Int
    private val fall: Int
    private val impact: Int

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded.add(id) }
        ocean = pool.load(context, R.raw.cryo_cutscene_ocean, 1)
        twinkle = pool.load(context, R.raw.cryo_comet_twinkle, 1)
        flyby = pool.load(context, R.raw.cryo_comet_flyby, 1)
        fall = pool.load(context, R.raw.cryo_comet_fall, 1)
        impact = pool.load(context, R.raw.cryo_comet_impact, 1)
    }

    private fun play(id: Int, volume: Float, l: Float = 1f, r: Float = 1f) {
        if (id in loaded) pool.play(id, volume * l, volume * r, 1, 0, 1f)
    }

    /** mar raso + grave no escuro */
    fun ocean() = play(ocean, 0.55f)
    /** o cometa aparece no céu */
    fun twinkle() = play(twinkle, 0.75f)
    /** passa por cima do personagem (da esquerda para a direita) */
    fun flyby() = play(flyby, 0.9f, 0.85f, 1f)
    /** mergulho até a água (termina no impacto) */
    fun fall() = play(fall, 0.85f)
    /** impacto na água */
    fun impact() = play(impact, 1f)
    fun release() = runCatching { pool.release() }
}

/**
 * Cutscene de entrada do Liquid Glass, por cima de qualquer tela:
 * a tela escurece, nasce uma estrela (som de brilho), ela carrega (som subindo) e explode
 * (estrondo, ondas, raios de luz, faíscas, estilhaços, fogos secundários e brasas caindo).
 * O clarão esconde a troca para o Liquid Glass e depois some mostrando a interface nova. Dura 11 segundos.
 */
@Composable
fun Interface2Cutscene(modifier: Modifier = Modifier) {
    if (!CryoInterface2.playing) return
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val time = CryoInterface2.time
    val palette = listOf(Color.White, CryoGlassColors.Ice, CryoGlassColors.Aurora, Color(0xFFFF8AD8), Color(0xFFFFE08A))
    val sparks = remember {
        val r = Random(2026)
        List(260) {
            Spark(
                angle = r.nextFloat() * 6.2832f,
                speed = 0.25f + r.nextFloat() * 1.05f,
                size = 1.0f + r.nextFloat() * 2.8f,
                tint = r.nextInt(5),
                drag = 1.4f + r.nextFloat() * 2.2f,
                twinkle = r.nextFloat() * 6.2832f
            )
        }
    }
    val bursts = remember {
        val r = Random(91)
        List(7) { i ->
            Burst(
                x = 0.12f + r.nextFloat() * 0.76f,
                y = 0.12f + r.nextFloat() * 0.66f,
                at = 0.35f + i * 0.17f + r.nextFloat() * 0.1f,
                tint = 1 + r.nextInt(4),
                sparks = List(34) { Spark(it / 34f * 6.2832f + r.nextFloat() * 0.2f, 0.6f + r.nextFloat() * 0.5f, 1.2f + r.nextFloat() * 1.4f, 0, 2.6f, r.nextFloat() * 6.2832f) }
            )
        }
    }
    val shards = remember {
        val r = Random(33)
        List(46) { Shard(r.nextFloat() * 6.2832f, 0.3f + r.nextFloat() * 0.8f, 5f + r.nextFloat() * 9f, (r.nextFloat() - 0.5f) * 900f, r.nextInt(3)) }
    }
    val embers = remember {
        val r = Random(12)
        List(130) { Ember(r.nextFloat(), r.nextFloat() * 1.6f, 0.12f + r.nextFloat() * 0.22f, 8f + r.nextFloat() * 22f, 0.8f + r.nextFloat() * 2f, r.nextFloat() * 6.2832f) }
    }
    val dots = remember {
        val r = Random(57)
        List(130) { Dot(r.nextFloat(), r.nextFloat(), 0.8f + r.nextFloat() * 2.2f, r.nextFloat() * 6.2832f) }
    }
    //ninguém toca nem volta durante a cutscene
    BackHandler(enabled = true) {}
    val sounds = remember { runCatching { CutsceneSounds(context.applicationContext) }.getOrNull() }
    DisposableEffect(Unit) {
        //saiu da tela no meio (app fechado, tela trocada): a interface nova entra mesmo assim
        onDispose {
            sounds?.release()
            if (CryoInterface2.playing) CryoInterface2.finish()
        }
    }
    LaunchedEffect(Unit) {
        var start = -1L
        var switched = false
        var playedOcean = false
        var playedFlyby = false
        var playedAppear = false
        var playedCharge = false
        var playedBoom = false
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0) start = now
            val t = (now - start) / 1_000_000_000f
            time.floatValue = t
            //som do fundo: abaixa no mesmo ritmo da tela escurecendo, fica mudo na estrela e na
            //explosão e volta devagar enquanto a interface nova aparece
            val pb = t - T_BOOM
            CryoInterface2.audioScale.floatValue = when {
                t < T_DARK -> 1f - smooth(t / T_DARK)
                pb < 1.2f -> 0f
                else -> smooth((pb - 1.2f) / (T_END - T_BOOM - 1.2f))
            }
            if (!playedOcean && t >= T_DARK - 0.6f) { playedOcean = true; sounds?.ocean() }
            if (!playedAppear && t >= T_STAR) {
                playedAppear = true
                sounds?.twinkle()
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
            //o pico do som de passagem bate com o cometa passando por cima da cabeça (4,7 s)
            if (!playedFlyby && t >= 4.05f) { playedFlyby = true; sounds?.flyby() }
            //o mergulho termina exatamente no impacto
            if (!playedCharge && t >= T_BOOM - 2.0f) { playedCharge = true; sounds?.fall() }
            if (!playedBoom && t >= T_BOOM) {
                playedBoom = true
                sounds?.impact()
                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
            if (!switched && t >= T_BOOM + 0.2f) {
                switched = true
                AllSettings.cryoInterface2.save(true)
            }
            if (t >= T_END) break
        }
        CryoInterface2.finish()
    }

    val ice = CryoGlassColors.Ice
    val aurora = CryoGlassColors.Aurora
    //cena 3D: personagem com a skin da conta (cubos por pixel) e a câmera de cinema
    val account by com.russoviller.cryogenic.game.account.AccountsManager.currentAccountFlow.collectAsState()
    val scene by androidx.compose.runtime.produceState<CutsceneScene?>(null, account) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val arm = account?.skinModelType?.toArmModel()
                val skin = account?.getSkinFile()?.takeIf { it.exists() }?.readBytes()
                val fallback = context.assets.open(if (arm == com.russoviller.petlib.ArmModel.Slim) "skin/alex.png" else "skin/steve.png").use { it.readBytes() }
                CutsceneScene(PlayerModel.from(skin, fallback, arm?.let { it == com.russoviller.petlib.ArmModel.Slim }))
            }.getOrElse { CutsceneScene(null) }
        }
    }
    var canvasPos by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().onGloballyPositioned {
            canvasPos = it.positionInWindow()
            val sz = Size(it.size.width.toFloat(), it.size.height.toFloat())
            CryoInterface2.cutsceneImpact = canvasPos + (scene?.impactOnScreen(sz, T_BOOM) ?: Offset(sz.width / 2f, sz.height / 2f))
        }) {
            val t = time.floatValue
            val p = t - T_BOOM                       // tempo desde a explosão
            val unit = size.minDimension
            val reach = size.maxDimension * 0.75f
            //tremor da tela na explosão
            val quake = if (p in 0f..0.9f) (1f - p / 0.9f) * unit * 0.018f else 0f
            val impact = scene?.impactOnScreen(size, T_BOOM) ?: Offset(size.width / 2f, size.height / 2f)
            val center = Offset(impact.x + sin(t * 97f) * quake, impact.y + cos(t * 83f) * quake)

            // 1) a tela escurece; depois da explosão a interface nova aparece por um círculo de
            //    vidro que cresce do centro (a onda entorta a interface na borda dele)
            val night = Color(0xFF02040A)
            if (p < 0.35f) {
                drawRect(color = night.copy(alpha = smooth(t / T_DARK).coerceIn(0f, 1f)))
            } else {
                val fade = 1f - smooth((p - 2.2f) / 0.6f)
                if (fade > 0f) {
                    val hole = CryoInterface2.revealFraction() * size.maxDimension
                    val feather = unit * 0.22f
                    val outer = hole + feather
                    drawRect(
                        brush = Brush.radialGradient(
                            0f to Color.Transparent,
                            (hole / outer).coerceIn(0f, 0.999f) to Color.Transparent,
                            1f to night.copy(alpha = fade),
                            center = impact,
                            radius = outer.coerceAtLeast(1f)
                        )
                    )
                    //aro de luz na borda da abertura
                    if (hole > 0f) drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color.Transparent,
                            ((hole - feather * 0.25f) / outer).coerceIn(0f, 0.999f) to Color.Transparent,
                            (hole / outer).coerceIn(0f, 0.999f) to ice.copy(alpha = 0.55f * fade),
                            1f to Color.Transparent,
                            center = impact,
                            radius = outer.coerceAtLeast(1f)
                        ),
                        radius = outer.coerceAtLeast(1f),
                        center = impact
                    )
                }
            }

            // 2) poeira de estrelas no fundo; é puxada para a estrela enquanto ela carrega
            //poeira 2D só enquanto escurece; depois a cena 3D tem a própria poeira
            val dustAlpha = smooth((t - 0.6f) / 1.0f) * (1f - smooth((t - 1.4f) / 0.4f))
            if (dustAlpha > 0f) {
                val pull = 0f
                for (d in dots) {
                    val x = d.x * size.width + (center.x - d.x * size.width) * pull
                    val y = d.y * size.height + (center.y - d.y * size.height) * pull
                    val twinkle = 0.45f + 0.55f * sin(t * 2.4f + d.phase)
                    val a = (dustAlpha * twinkle).coerceIn(0f, 1f)
                    val rr = d.size.dp.toPx() * (1f - pull * 0.5f)
                    //gotinhas de vidro: corpo gelado translúcido, aro claro e um ponto de brilho
                    drawCircle(color = ice.copy(alpha = a * 0.35f), radius = rr, center = Offset(x, y))
                    drawCircle(color = Color.White.copy(alpha = a * 0.7f), radius = rr, center = Offset(x, y), style = Stroke(rr * 0.25f))
                    drawCircle(color = Color.White.copy(alpha = a), radius = rr * 0.32f, center = Offset(x - rr * 0.35f, y - rr * 0.35f))
                }
            }

            // 3) cena 3D: céu com a estrela, close de baixo do personagem olhando para cima, e a
            //    estrela descendo até bater no chão do limbo (some no clarão da explosão)
            scene?.draw(this, t, T_BOOM, 1f - smooth(p / 0.12f), ice, aurora)

            // 5) explosão: no ponto em que a estrela bateu no chão
            if (p >= 0f) {
                // núcleo de plasma que se expande
                val core = (p / 0.9f).coerceIn(0f, 1f)
                if (core < 1f) {
                    val cr = reach * 0.55f * easeOut(core)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 1f - core), ice.copy(alpha = 0.7f * (1f - core)), aurora.copy(alpha = 0.35f * (1f - core)), Color.Transparent),
                            center = center,
                            radius = cr.coerceAtLeast(1f)
                        ),
                        radius = cr.coerceAtLeast(1f),
                        center = center
                    )
                }
                // raios de luz girando
                val rays = (p / 1.8f).coerceIn(0f, 1f)
                if (rays < 1f) {
                    val a = (1f - rays) * 0.5f
                    rotate(degrees = p * 40f, pivot = center) {
                        for (i in 0 until 18) {
                            val ang = i * 20f * (3.14159f / 180f)
                            val len = reach * (0.6f + 0.4f * ((i * 7) % 5) / 5f) * easeOut(rays * 2f)
                            val w = (if (i % 2 == 0) 0.07f else 0.035f)
                            val path = Path().apply {
                                moveTo(center.x, center.y)
                                lineTo(center.x + cos(ang - w) * len, center.y + sin(ang - w) * len)
                                lineTo(center.x + cos(ang + w) * len, center.y + sin(ang + w) * len)
                                close()
                            }
                            drawPath(
                                path,
                                brush = Brush.radialGradient(listOf(Color.White.copy(alpha = a), (if (i % 3 == 0) aurora else ice).copy(alpha = a * 0.5f), Color.Transparent), center = center, radius = len.coerceAtLeast(1f))
                            )
                        }
                    }
                }
                // ondas de choque (5, cores alternadas)
                for (i in 0 until 5) {
                    val k = ((p - i * 0.13f) / (1.5f + i * 0.15f)).coerceIn(0f, 1f)
                    if (k > 0f && k < 1f) {
                        val color = when (i % 3) { 0 -> ice; 1 -> aurora; else -> Color(0xFFFF8AD8) }
                        drawCircle(
                            color = color.copy(alpha = (1f - k) * 0.85f),
                            radius = reach * easeOut(k) * (1f - i * 0.06f),
                            center = center,
                            style = Stroke(width = (12f - i * 2f).dp.toPx() * (1f - k * 0.7f))
                        )
                    }
                }
                // reflexo de lente horizontal
                val flare = (p / 1.2f).coerceIn(0f, 1f)
                if (flare < 1f) {
                    val fw = size.width * (0.3f + 0.9f * easeOut(flare))
                    val fh = 6.dp.toPx() * (1f - flare)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, ice.copy(alpha = 0.8f * (1f - flare)), Color.White.copy(alpha = 1f - flare), ice.copy(alpha = 0.8f * (1f - flare)), Color.Transparent),
                            startX = center.x - fw / 2f,
                            endX = center.x + fw / 2f
                        ),
                        topLeft = Offset(center.x - fw / 2f, center.y - fh / 2f),
                        size = Size(fw, fh.coerceAtLeast(0.5f))
                    )
                }
                // faíscas principais: saem rápido, freiam no ar e caem com gravidade
                val pk = (p / 3.4f).coerceIn(0f, 1f)
                if (pk < 1f) {
                    val gravity = unit * 0.16f
                    for (s in sparks) {
                        val dist = reach * s.speed * (1f - kotlin.math.exp(-s.drag * p)) / s.drag * 2.2f
                        val dir = Offset(cos(s.angle), sin(s.angle))
                        val fall = gravity * p * p * 0.5f
                        val pos = Offset(center.x + dir.x * dist, center.y + dir.y * dist + fall)
                        val vel = kotlin.math.exp(-s.drag * p)
                        val tail = Offset(pos.x - dir.x * reach * 0.06f * vel * s.speed, pos.y - dir.y * reach * 0.06f * vel * s.speed - gravity * p * 0.03f)
                        val blink = 0.55f + 0.45f * sin(p * 18f + s.twinkle)
                        val a = ((1f - pk) * (if (p > 1f) blink else 1f)).coerceIn(0f, 1f)
                        val color = palette[s.tint].copy(alpha = a)
                        drawLine(color = color, start = tail, end = pos, strokeWidth = s.size.dp.toPx() * 0.7f, cap = StrokeCap.Round)
                        drawCircle(color = color, radius = s.size.dp.toPx() * (1f - pk * 0.6f), center = pos)
                    }
                }
                // estilhaços de vidro girando
                val sk = (p / 2.4f).coerceIn(0f, 1f)
                if (sk < 1f) {
                    for (sh in shards) {
                        val dist = reach * sh.speed * easeOut(sk) * 0.9f
                        val pos = Offset(center.x + cos(sh.angle) * dist, center.y + sin(sh.angle) * dist + unit * 0.1f * sk * sk)
                        val sz = sh.size.dp.toPx()
                        rotate(degrees = sh.spin * p, pivot = pos) {
                            val path = Path().apply {
                                moveTo(pos.x, pos.y - sz)
                                lineTo(pos.x + sz * 0.55f, pos.y + sz * 0.6f)
                                lineTo(pos.x - sz * 0.5f, pos.y + sz * 0.35f)
                                close()
                            }
                            drawPath(path, color = palette[sh.tint].copy(alpha = 0.55f * (1f - sk)))
                            drawPath(path, color = Color.White.copy(alpha = 0.9f * (1f - sk)), style = Stroke(1.dp.toPx()))
                        }
                    }
                }
                // fogos secundários espalhados pela tela
                for (b in bursts) {
                    val bp = p - b.at
                    if (bp < 0f || bp > 1.4f) continue
                    val bk = bp / 1.4f
                    val bc = Offset(b.x * size.width, b.y * size.height)
                    val br = unit * 0.16f
                    if (bp < 0.25f) {
                        drawCircle(color = Color.White.copy(alpha = 1f - bp / 0.25f), radius = br * 0.3f * (bp / 0.25f), center = bc)
                    }
                    drawCircle(color = palette[b.tint].copy(alpha = (1f - bk) * 0.7f), radius = br * easeOut(bk), center = bc, style = Stroke(2.dp.toPx() * (1f - bk)))
                    for (s in b.sparks) {
                        val d = br * s.speed * (1f - kotlin.math.exp(-s.drag * bp)) / s.drag * 3f
                        val pos = Offset(bc.x + cos(s.angle) * d, bc.y + sin(s.angle) * d + unit * 0.05f * bp * bp)
                        drawCircle(color = palette[b.tint].copy(alpha = (1f - bk).coerceIn(0f, 1f)), radius = s.size.dp.toPx() * (1f - bk * 0.5f), center = pos)
                    }
                }
                // brasas brilhantes caindo devagar enquanto a interface nova aparece
                for (e in embers) {
                    val ep = p - 0.6f - e.delay
                    if (ep < 0f || ep > 2.6f) continue
                    val ek = ep / 2.6f
                    val x = e.x * size.width + sin(ep * 2.2f + e.phase) * e.sway.dp.toPx()
                    val y = size.height * (-0.05f + e.speed * ep * 1.6f) + (e.phase * 30f)
                    val a = (sin(ek * 3.14159f) * (0.6f + 0.4f * sin(ep * 9f + e.phase))).coerceIn(0f, 1f)
                    drawCircle(color = palette[(e.phase * 10).toInt() % 5].copy(alpha = a), radius = e.size.dp.toPx(), center = Offset(x, y))
                    drawCircle(color = Color.White.copy(alpha = a * 0.25f), radius = e.size.dp.toPx() * 3f, center = Offset(x, y))
                }
                // clarão branco: sobe em 0,12 s, segura (a interface troca por baixo) e some
                //clarão curto: as faíscas aparecem logo depois, sobre o fundo ainda escuro
                val flash = when {
                    p < 0.12f -> p / 0.12f
                    p < 0.4f -> 1f
                    else -> 1f - smooth((p - 0.4f) / 0.75f)
                }
                if (flash > 0f) drawRect(color = Color.White.copy(alpha = (flash * 0.96f).coerceIn(0f, 1f)))
            }
        }

        // 6) título
        Column(
            modifier = Modifier.graphicsLayer {
                val p = time.floatValue - T_BOOM
                alpha = (smooth((p - 0.9f) / 0.7f) * (1f - smooth((p - 3.0f) / 0.7f))).coerceIn(0f, 1f)
                val s = 0.92f + 0.08f * easeOut((p - 0.9f) / 1.4f)
                scaleX = s
                scaleY = s
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val shadow = Shadow(color = Color.Black.copy(alpha = 0.75f), blurRadius = 24f)
            Text(
                text = "LIQUID GLASS",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                    shadow = shadow
                ),
                color = Color.White
            )
            Text(
                text = "APEX LAUNCHER",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 8.sp,
                    shadow = shadow
                ),
                color = ice
            )
        }
    }
}

/**
 * Estrela: núcleo branco com halo, 4 pontas principais com degradê (branco → gelo → transparente),
 * 4 pontas finas na diagonal, raios de difração longos e um anel de brilho. Cresce enquanto carrega.
 */
private fun DrawScope.drawStar(center: Offset, r: Float, t: Float, charge: Float, ice: Color, aurora: Color) {
    if (r <= 0f) return
    //halo grande e macio
    val glow = r * (8f + 10f * charge)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.45f + 0.35f * charge), ice.copy(alpha = 0.30f), aurora.copy(alpha = 0.14f), Color.Transparent),
            center = center,
            radius = glow
        ),
        radius = glow,
        center = center
    )
    //anel de brilho fino em volta do núcleo
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color.Transparent, ice.copy(alpha = 0.55f), Color.Transparent),
            center = center,
            radius = r * 2.6f
        ),
        radius = r * 2.6f,
        center = center,
        style = Stroke(width = r * 0.35f)
    )
    //raios de difração: linhas bem finas e longas, piscando de leve
    val flicker = 0.75f + 0.25f * sin(t * 9f)
    for (k in 0 until 4) {
        val a = (k * 90f + 45f + t * 6f) * (3.14159f / 180f)
        val len = r * (9f + 9f * charge) * flicker
        val dir = Offset(cos(a), sin(a))
        drawLine(
            brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), start = center, end = center + dir * len),
            start = center,
            end = center + dir * len,
            strokeWidth = r * 0.07f + 0.6f
        )
        drawLine(
            brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), start = center, end = center - dir * len),
            start = center,
            end = center - dir * len,
            strokeWidth = r * 0.07f + 0.6f
        )
    }
    /** Estrela fina de 4 pontas (curvas cúbicas com controles perto do centro: braços finos e pontudos). */
    fun sparkle(lv: Float, lh: Float): Path = Path().apply {
        val cv = lv * 0.09f
        val ch = lh * 0.09f
        moveTo(center.x, center.y - lv)
        cubicTo(center.x, center.y - cv, center.x + ch, center.y, center.x + lh, center.y)
        cubicTo(center.x + ch, center.y, center.x, center.y + cv, center.x, center.y + lv)
        cubicTo(center.x, center.y + cv, center.x - ch, center.y, center.x - lh, center.y)
        cubicTo(center.x - ch, center.y, center.x, center.y - cv, center.x, center.y - lv)
        close()
    }
    val spin = t * 10f
    //pontas finas na diagonal
    rotate(degrees = 45f + spin, pivot = center) {
        val l = r * (2.6f + 2.4f * charge)
        drawPath(
            sparkle(l, l),
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.85f), ice.copy(alpha = 0.7f), Color.Transparent),
                center = center,
                radius = l
            )
        )
    }
    //pontas principais (vertical um pouco mais longa)
    rotate(degrees = spin, pivot = center) {
        val lv = r * (4.6f + 5.4f * charge)
        val lh = r * (3.8f + 4.2f * charge)
        drawPath(
            sparkle(lv, lh),
            brush = Brush.radialGradient(
                0f to Color.White,
                0.3f to Color.White,
                0.6f to ice,
                0.88f to aurora.copy(alpha = 0.55f),
                1f to Color.Transparent,
                center = center,
                radius = lv
            )
        )
    }
    //núcleo
    drawCircle(
        brush = Brush.radialGradient(listOf(Color.White, Color.White, ice.copy(alpha = 0.6f), Color.Transparent), center = center, radius = r * 1.3f),
        radius = r * 1.3f,
        center = center
    )
}
