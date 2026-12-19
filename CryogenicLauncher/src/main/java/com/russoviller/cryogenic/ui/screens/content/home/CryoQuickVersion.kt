package com.russoviller.cryogenic.ui.screens.content.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import android.os.Build
import com.russoviller.cryogenic.ui.components.cryoBorderBrush
import com.russoviller.cryogenic.ui.components.cryoGlow
import com.russoviller.cryogenic.ui.components.cryoLiquid
import com.russoviller.cryogenic.ui.components.cryoLiquidRim
import com.russoviller.cryogenic.ui.components.cryoLensEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.version.installed.VersionsManager
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.screens.content.elements.VersionIconImage
import kotlin.math.roundToInt

/** Tempo segurando a versão para abrir a troca rápida. */
internal const val QUICK_SWITCH_PRESS_MS = 250L

/** Troca rápida de versão: aberta ao segurar a versão no cartão "Versão do Minecraft". */
internal object QuickVersionSwitch {
    /** Onde está o cartão da versão (coordenadas da janela). */
    var cardBounds: Rect? = null

    /** Cartão de onde o menu abriu; null = fechado. */
    var anchor by mutableStateOf<Rect?>(null)
        private set

    fun open() {
        anchor = cardBounds ?: Rect.Zero
    }

    fun close() {
        anchor = null
    }

    /** Tela inicial gravada (aparece desfocada por trás do vidro do menu). */
    var homeLayer: GraphicsLayer? = null

    /** Canto da tela inicial na janela. */
    var homeOrigin: Offset = Offset.Zero
}

/**
 * Vidro do menu: mostra a própria tela inicial por trás (não o wallpaper puro).
 * - Liquid Glass (Android 13+): a mesma lente dos outros vidros (bordas entortando o fundo,
 *   dispersão e brilho), com desfoque leve, e um tom do tema só o bastante para ler os nomes.
 * - Sem Liquid Glass: desfoque leve (Android 12+) e tom do tema mais fechado.
 * - Android 11 ou menos: sem desfoque, tom ainda mais fechado.
 */
@Composable
private fun Modifier.quickGlass(shape: RoundedCornerShape, corner: androidx.compose.ui.unit.Dp): Modifier {
    val panelLayer = rememberGraphicsLayer()
    var panelOrigin by remember { mutableStateOf(Offset.Zero) }
    val liquid = cryoLiquid
    val navy = CryoGlassColors.Navy
    val deep = CryoGlassColors.Deep
    val ice = CryoGlassColors.Ice
    return this
        .cryoGlow(corner, selected = true)
        .then(
            if (liquid) Modifier.drawBehind {
                //sombra macia embaixo do vidro (ele "flutua" sobre a tela), como os outros vidros
                val r = corner.toPx().coerceAtMost(size.minDimension / 2f)
                for (i in 1..4) {
                    val grow = i * 1.6.dp.toPx()
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.11f / i),
                        topLeft = Offset(-grow, -grow + 3.dp.toPx()),
                        size = Size(size.width + grow * 2, size.height + grow * 2),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r + grow),
                        style = Stroke(2.2.dp.toPx())
                    )
                }
            } else Modifier
        )
        .onGloballyPositioned { panelOrigin = it.positionInWindow() }
        .clip(shape)
        .drawWithCache {
            val home = QuickVersionSwitch.homeLayer
            val w = size.width.toInt()
            val h = size.height.toInt()
            val lens = home != null && liquid && w > 0 && h > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            val blur = home != null && !lens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val outline = shape.createOutline(size, layoutDirection, this)
            //tom do tema: claro no Liquid Glass (a tela aparece), fechado sem ele
            val tint = Brush.verticalGradient(
                when {
                    lens -> listOf(navy.copy(alpha = 0.42f), deep.copy(alpha = 0.52f))
                    blur -> listOf(navy.copy(alpha = 0.66f), deep.copy(alpha = 0.76f))
                    else -> listOf(navy.copy(alpha = 0.86f), deep.copy(alpha = 0.92f))
                }
            )
            val frost = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = if (liquid) 0.14f else 0.07f), Color.White.copy(alpha = 0.04f), ice.copy(alpha = 0.10f))
            )
            val band = minOf(size.height * 0.5f, 44.dp.toPx())
            val sheen = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = if (liquid) 0.26f else 0.12f), Color.White.copy(alpha = 0.04f), Color.Transparent), startY = 0f, endY = band
            )
            val cornerLight = Brush.linearGradient(
                listOf(Color.White.copy(alpha = if (liquid) 0.18f else 0.08f), Color.Transparent),
                start = Offset.Zero,
                end = Offset(size.width * 0.55f, minOf(size.height * 0.6f, 200.dp.toPx()))
            )
            val stroke = (if (liquid) 1.8.dp else 1.5.dp).toPx()
            val rim = if (liquid) cryoLiquidRim(1.2f) else cryoBorderBrush(1.3f)
            val rimOutline = shape.createOutline(Size(size.width - stroke, size.height - stroke), layoutDirection, this)
            val inset = stroke + 1.dp.toPx()
            val bevel = if (liquid && size.minDimension > inset * 4) shape.createOutline(Size(size.width - inset * 2, size.height - inset * 2), layoutDirection, this) else null
            if (lens) {
                val radius = corner.toPx().coerceAtMost(minOf(w, h) / 2f)
                val edge = minOf(24.dp.toPx(), minOf(w, h) * 0.34f).coerceAtLeast(2f)
                panelLayer.renderEffect = cryoLensEffect(w, h, radius, edge, 4.dp.toPx())
            } else if (blur) {
                panelLayer.renderEffect = BlurEffect(6.dp.toPx(), 6.dp.toPx(), TileMode.Clamp)
            }
            onDrawWithContent {
                if ((lens || blur) && home != null) {
                    val dx = QuickVersionSwitch.homeOrigin.x - panelOrigin.x
                    val dy = QuickVersionSwitch.homeOrigin.y - panelOrigin.y
                    panelLayer.record(IntSize(w.coerceAtLeast(1), h.coerceAtLeast(1))) {
                        translate(dx, dy) { drawLayer(home) }
                    }
                    drawLayer(panelLayer)
                }
                drawOutline(outline, tint)
                drawOutline(outline, frost)
                drawOutline(outline, cornerLight)
                drawOutline(outline, sheen)
                bevel?.let { translate(inset, inset) { drawOutline(it, Color.White.copy(alpha = 0.18f), style = Stroke(1.2.dp.toPx())) } }
                drawContent()
                translate(stroke / 2f, stroke / 2f) { drawOutline(rimOutline, rim, style = Stroke(stroke)) }
            }
        }
}

private val PanelWidth = 340.dp

/**
 * Menu da troca rápida: vidro do tema mostrando a tela inicial desfocada por trás,
 * à esquerda do cartão da versão, no alto. Cada versão entra deslizando; a que está em uso
 * fica com o degradê do tema e o selo "EM USO".
 */
@Composable
internal fun QuickVersionOverlay() {
    val anchor = QuickVersionSwitch.anchor
    var lastAnchor by remember { mutableStateOf(Rect.Zero) }
    if (anchor != null) lastAnchor = anchor
    var rootOffset by remember { mutableStateOf(Offset.Zero) }

    BackHandler(enabled = anchor != null) { QuickVersionSwitch.close() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOffset = it.positionInWindow() }
    ) {
        val density = LocalDensity.current
        //fundo: escurece de leve e fecha ao tocar fora
        AnimatedVisibility(visible = anchor != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.12f))))
                    .pointerInput(Unit) { detectTapGestures { QuickVersionSwitch.close() } }
            )
        }

        //posição: à esquerda do cartão, alinhado ao topo dele
        val panelW = with(density) { PanelWidth.toPx() }
        val margin = with(density) { 10.dp.toPx() }
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val cardLeft = lastAnchor.left - rootOffset.x
        val cardTop = lastAnchor.top - rootOffset.y
        val x = (cardLeft - panelW - margin * 1.4f).coerceIn(margin, (maxW - panelW - margin).coerceAtLeast(margin))
        val minHeight = with(density) { 240.dp.toPx() }
        val y = cardTop.coerceIn(margin, (maxH - minHeight - margin).coerceAtLeast(margin))
        val maxPanelH = with(density) { (maxH - y - margin).toDp() }.coerceAtMost(420.dp)

        AnimatedVisibility(
            modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
            visible = anchor != null,
            enter = fadeIn(tween(200)) +
                scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.86f, transformOrigin = TransformOrigin(1f, 0f)) +
                slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 8 },
            exit = fadeOut(tween(140)) + scaleOut(tween(160), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f)) +
                slideOutHorizontally(tween(160)) { it / 10 }
        ) {
            QuickVersionPanel(maxHeight = maxPanelH)
        }
    }
}

/** Uma linha do menu (separada da Version para a prévia). */
internal class QuickRow(
    val name: String,
    val minecraft: String?,
    val loader: String?,
    val selected: Boolean,
    val icon: @Composable (Modifier) -> Unit,
    val onClick: () -> Unit
)

@Composable
private fun QuickVersionPanel(maxHeight: androidx.compose.ui.unit.Dp) {
    val versions by VersionsManager.versions.collectAsStateWithLifecycle()
    val current by VersionsManager.currentVersion.collectAsStateWithLifecycle()
    val rows = versions.map { item ->
        val info = remember(item) { item.getVersionInfo() }
        QuickRow(
            name = item.getVersionName(),
            minecraft = info?.minecraftVersion,
            loader = info?.loaderInfos?.firstOrNull()?.loader?.displayName,
            selected = item.getVersionName() == current?.getVersionName(),
            icon = { m -> VersionIconImage(modifier = m, version = item, fill = true) },
            onClick = {
                if (item.getVersionName() != current?.getVersionName()) VersionsManager.saveVersion(item)
                QuickVersionSwitch.close()
            }
        )
    }
    QuickVersionPanelContent(maxHeight, rows)
}

@Composable
internal fun QuickVersionPanelContent(maxHeight: androidx.compose.ui.unit.Dp, rows: List<QuickRow>) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .width(PanelWidth)
            .heightIn(max = maxHeight)
            .quickGlass(shape, 28.dp)
            //brilho do tema no topo do vidro
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(CryoGlassColors.Ice.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.85f, 0f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.85f, 0f)
                )
            }
            //não deixa o toque passar para o fundo
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(14.dp)
    ) {
        //cabeçalho: floco no degradê do tema, título e quantidade
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .cryoBackground(cryoGradient()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    modifier = Modifier.size(19.dp),
                    painter = painterResource(R.drawable.ic_cryo_snowflake),
                    contentDescription = null,
                    tint = CryoGlassColors.Deep
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cryo_home_quick_switch),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.5.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
                Text(
                    text = "CRYO // VERSIONS",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontSize = 9.sp),
                    color = androidx.compose.ui.graphics.lerp(CryoGlassColors.Ice, Color.White, 0.55f).copy(alpha = 0.75f)
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CryoGlassColors.Ice.copy(alpha = 0.16f))
                    .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = rows.size.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        //linha em degradê com pontas redondas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    drawLine(
                        brush = Brush.horizontalGradient(listOf(Color.Transparent, CryoGlassColors.Ice, CryoGlassColors.Aurora, Color.Transparent)),
                        start = Offset(0f, size.height / 2),
                        end = Offset(size.width, size.height / 2),
                        strokeWidth = size.height,
                        cap = StrokeCap.Round
                    )
                }
        )
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            rows.forEachIndexed { index, row -> QuickVersionRow(index, row) }
        }
    }
}

@Composable
private fun QuickVersionRow(index: Int, row: QuickRow) {
    val selected = row.selected
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    //cada linha entra deslizando, uma depois da outra
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(40L * index.coerceAtMost(10))
        appear.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
    }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear.value
                translationX = (1f - appear.value) * 40.dp.toPx()
                val s = if (pressed) 0.97f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .then(
                if (selected) Modifier.background(CryoGlassColors.Deep.copy(alpha = 0.30f)).background(
                    Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.30f), CryoGlassColors.Aurora.copy(alpha = 0.18f)))
                ) else Modifier
                    //fundo do tema por trás do nome: legível mesmo com a tela inicial aparecendo pelo vidro
                    .background(CryoGlassColors.Deep.copy(alpha = 0.34f))
                    .background(Color.White.copy(alpha = if (pressed) 0.12f else 0.05f))
            )
            .border(
                width = if (selected) 1.4.dp else 1.dp,
                brush = if (selected) Brush.horizontalGradient(listOf(CryoGlassColors.Ice, CryoGlassColors.Aurora))
                else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.14f), CryoGlassColors.Ice.copy(alpha = 0.10f))),
                shape = shape
            )
            .clickable(interactionSource = interaction, indication = null, onClick = row.onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        //ícone com anel em degradê na versão em uso
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .then(if (selected) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Color.White.copy(alpha = 0.10f)))
                .padding(2.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(CryoGlassColors.Deep.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            row.icon(Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                row.minecraft?.let { MiniTag(it, CryoGlassColors.Ice) }
                row.loader?.let { MiniTag(it, CryoGlassColors.Aurora) }
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .cryoBackground(cryoGradient())
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.cryo_versions_in_use),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
                    fontWeight = FontWeight.Bold,
                    color = CryoGlassColors.Deep,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniTag(text: String, accent: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = 0.22f))
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
            //texto clareado: legível em qualquer tema (vermelho escuro, rosa no Liquid Glass...)
            color = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.6f),
            maxLines = 1
        )
    }
}
