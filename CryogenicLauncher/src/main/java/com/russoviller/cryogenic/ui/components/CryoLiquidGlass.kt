package com.russoviller.cryogenic.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlinx.coroutines.launch

/*
 * Liquid Glass de verdade (Android 13+): o fundo do launcher é gravado numa camada e cada
 * painel de vidro desenha essa camada passando por um shader AGSL na GPU, que entorta o
 * fundo perto das bordas (lente), separa um pouco as cores (dispersão) e acende a borda
 * onde a "luz" bate. No Android 12 ou menos fica o vidro desenhado de antes.
 */

/** Só para testes: adapta o texto dos shaders ao compilador do ambiente de teste. */
internal var agslSource: (String) -> String = { it }

/** Fundo do launcher gravado para os vidros refratarem. */
object CryoBackdrop {
    /** Shaders AGSL (RuntimeShader) existem a partir do Android 13. */
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    var layer by mutableStateOf<GraphicsLayer?>(null)
        private set

    /** Canto superior esquerdo do fundo na tela. */
    var origin by mutableStateOf(Offset.Zero)
        private set

    /** Fontes gravando ao mesmo tempo (ex.: launcher atrás + editor de HUD em tela cheia): a mais nova manda. */
    private class Source(val owner: Any, var layer: GraphicsLayer, var origin: Offset)
    private val sources = ArrayList<Source>()

    internal fun publish(owner: Any, layer: GraphicsLayer, origin: Offset) {
        val entry = sources.firstOrNull { it.owner === owner }
        if (entry == null) sources.add(Source(owner, layer, origin))
        else { entry.layer = layer; entry.origin = origin }
        //só a fonte mais nova aparece nos vidros; as de baixo só ficam guardadas
        if (sources.last().owner === owner) apply(layer, origin)
    }

    internal fun withdraw(owner: Any) {
        val wasTop = sources.lastOrNull()?.owner === owner
        sources.removeAll { it.owner === owner }
        if (!wasTop) return
        //ao fechar uma tela por cima, a lente volta para o fundo que estava por baixo
        val top = sources.lastOrNull()
        if (top == null) layer = null else apply(top.layer, top.origin)
    }

    private fun apply(layer: GraphicsLayer, origin: Offset) {
        if (this.layer !== layer) this.layer = layer
        if (this.origin != origin) this.origin = origin
    }

    /** Vidro líquido real ativo agora (Liquid Glass ligado, Android 13+ e fundo gravado). */
    val active: Boolean get() = supported && CryoLiquid.on && layer != null
}

/** No fundo do launcher (imagem, vídeo ou wallpaper animado): grava o que é desenhado para os vidros. */
fun Modifier.cryoBackdropSource(enabled: Boolean = true): Modifier =
    if (!CryoBackdrop.supported || !enabled) this else this then BackdropSourceElement

private data object BackdropSourceElement : ModifierNodeElement<BackdropSourceNode>() {
    override fun create() = BackdropSourceNode()
    override fun update(node: BackdropSourceNode) = Unit
}

private class BackdropSourceNode : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var context: GraphicsContext? = null
    private var layer: GraphicsLayer? = null
    private var origin = Offset.Zero

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val position = coordinates.positionOnScreen()
        if (position.isSpecified && position != origin) {
            origin = position
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        //leitura do estado aqui: ligar/desligar o Liquid Glass redesenha este nó
        if (!CryoLiquid.on) {
            CryoBackdrop.withdraw(this@BackdropSourceNode)
            drawContent()
            return
        }
        val target = layer ?: currentValueOf(LocalGraphicsContext).let { graphics ->
            context = graphics
            graphics.createGraphicsLayer().also { layer = it }
        }
        target.record { this@draw.drawContent() }
        drawLayer(target)
        CryoBackdrop.publish(this@BackdropSourceNode, target, origin)
    }

    override fun onDetach() {
        CryoBackdrop.withdraw(this)
        layer?.let { context?.releaseGraphicsLayer(it) }
        layer = null
        context = null
    }
}

private object LensTraverseKey

/**
 * true: os vidros abaixo deste ponto deixam de refratar o wallpaper e mostram o que está realmente
 * atrás deles (ex.: a barra lateral sendo arrastada por cima da página).
 */
val LocalCryoLensOff = androidx.compose.runtime.compositionLocalOf { false }

/** Lente de vidro: desenha o fundo refratado dentro do elemento (usar depois do clip da forma). */
internal fun Modifier.cryoLens(cornerRadius: Dp): Modifier =
    if (!CryoBackdrop.supported) this else this then LensElement(cornerRadius)

private data class LensElement(val cornerRadius: Dp) : ModifierNodeElement<LensNode>() {
    override fun create() = LensNode(cornerRadius)
    override fun update(node: LensNode) {
        if (node.cornerRadius != cornerRadius) {
            node.cornerRadius = cornerRadius
            node.dirty = true
            node.invalidateDraw()
        }
    }
}

private class LensNode(var cornerRadius: Dp) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode, TraversableNode {
    override val traverseKey: Any get() = LensTraverseKey
    /** Vidro dentro de outro vidro: o de fora já refrata o fundo, o de dentro não repete o efeito. */
    private var nested = false

    /**
     * Vidro numa janela separada (Dialog/Popup): o fundo gravado é o wallpaper puro, sem as telas por
     * cima, então a lente mostrava um pedaço ampliado e nítido do wallpaper (parecia uma imagem
     * dentro da janela). Nessas janelas o vidro fica só translúcido sobre o que está atrás.
     */
    private var otherWindow = false

    override fun onAttach() {
        nested = findNearestAncestor(this) != null
        otherWindow = runCatching {
            val view = currentValueOf(androidx.compose.ui.platform.LocalView)
            var ctx: android.content.Context? = view.context
            while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
            val decor = (ctx as? android.app.Activity)?.window?.decorView
            decor != null && view.rootView !== decor
        }.getOrDefault(false)
    }

    private var context: GraphicsContext? = null
    private var lens: GraphicsLayer? = null
    private var effectSize = IntSize.Zero
    var dirty = true
    private var origin = Offset.Zero
    private var hasOrigin = false
    private var pending = Offset.Zero
    private var settleJob: kotlinx.coroutines.Job? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val position = coordinates.positionOnScreen()
        if (!position.isSpecified || (hasOrigin && position == origin)) return
        pending = position
        val now = System.nanoTime() / 1_000_000
        //Troca de página: cada movimento do vidro refazia a lente (shader + desfoque) a cada
        //quadro, em todos os painéis da página. Durante a troca a lente só acompanha passos
        //maiores que LENS_STEP, e acerta a posição exata quando a página termina de entrar.
        if (hasOrigin && com.russoviller.cryogenic.utils.animation.SwapClock.isSwapping(now)) {
            //Estilos que escalam/giram os itens (Gelatina, Zoom, Girar, Quicar) mexem a posição em
            //todo quadro: a lente fica parada durante a entrada e só acerta no fim (refazer shader +
            //desfoque de todos os painéis a cada quadro era o que travava a troca de página)
            if (lensFrozenDuringSwap()) {
                scheduleSettle()
                return
            }
            val step = LENS_STEP_DP * requireDensityScale()
            if (kotlin.math.abs(position.x - origin.x) < step && kotlin.math.abs(position.y - origin.y) < step) {
                scheduleSettle()
                return
            }
        }
        applyOrigin(position)
    }

    private fun requireDensityScale(): Float = runCatching { currentValueOf(androidx.compose.ui.platform.LocalDensity).density }.getOrDefault(2.75f)

    private fun applyOrigin(position: Offset) {
        origin = position
        hasOrigin = true
        invalidateDraw()
    }

    private fun scheduleSettle() {
        if (settleJob?.isActive == true || !isAttached) return
        settleJob = coroutineScope.launch {
            while (true) {
                val wait = com.russoviller.cryogenic.utils.animation.SwapClock.settleAtMillis() - System.nanoTime() / 1_000_000
                if (wait <= 0) break
                kotlinx.coroutines.delay(wait + 16)
            }
            if (pending != origin) applyOrigin(pending)
        }
    }

    override fun ContentDrawScope.draw() {
        val backdrop = CryoBackdrop.layer
        val from = CryoBackdrop.origin
        if (nested || otherWindow || backdrop == null || !CryoLiquid.on || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            currentValueOf(LocalCryoLensOff)) {
            drawContent()
            return
        }
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (w <= 0 || h <= 0) {
            drawContent()
            return
        }
        val target = lens ?: currentValueOf(LocalGraphicsContext).let { graphics ->
            context = graphics
            graphics.createGraphicsLayer().also { lens = it }
        }
        val current = IntSize(w, h)
        if (dirty || current != effectSize) {
            applyEffect(target, current)
            effectSize = current
            dirty = false
        }
        target.record(current) {
            translate(from.x - origin.x, from.y - origin.y) { drawLayer(backdrop) }
        }
        drawLayer(target)
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ContentDrawScope.applyEffect(target: GraphicsLayer, size: IntSize) {
        val minSide = min(size.width, size.height).toFloat()
        val radius = cornerRadius.toPx().coerceAtMost(minSide / 2f)
        //largura da borda que entorta o fundo e quanto ela puxa
        val edge = min(24.dp.toPx(), minSide * 0.34f).coerceAtLeast(2f)
        val frost = 3.dp.toPx()
        target.renderEffect = LensEffects.get(size.width, size.height, radius, edge, frost)
    }

    override fun onDetach() {
        lens?.let { context?.releaseGraphicsLayer(it) }
        lens = null
        context = null
        dirty = true
        settleJob = null
        hasOrigin = false
    }
}

/**
 * Efeito da lente do Liquid Glass para quem grava o próprio fundo (ex.: troca rápida de versão,
 * que refrata a tela inicial em vez do wallpaper puro).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun cryoLensEffect(w: Int, h: Int, radius: Float, edge: Float, frost: Float): androidx.compose.ui.graphics.RenderEffect =
    LensEffects.get(w, h, radius, edge, frost)

/** Passo mínimo (dp) para a lente acompanhar um vidro em movimento durante a troca de página. */
private const val LENS_STEP_DP = 12f

private fun lensFrozenDuringSwap(): Boolean = runCatching {
    when (com.russoviller.cryogenic.setting.AllSettings.cryoTransitionStyle.getValue()) {
        com.russoviller.cryogenic.setting.enums.CryoTransitionStyle.JELLY,
        com.russoviller.cryogenic.setting.enums.CryoTransitionStyle.ZOOM,
        com.russoviller.cryogenic.setting.enums.CryoTransitionStyle.FLIP,
        com.russoviller.cryogenic.setting.enums.CryoTransitionStyle.BOUNCE -> true
        else -> false
    }
}.getOrDefault(false)

/**
 * Efeitos da lente reaproveitados: o shader AGSL era compilado de novo para cada painel que
 * aparecia (dezenas por página), no mesmo quadro da troca. Agora ele é compilado uma vez e o
 * efeito pronto é reaproveitado entre painéis do mesmo tamanho.
 */
private object LensEffects {
    private var shader: Any? = null
    private val cache = object : LinkedHashMap<Long, androidx.compose.ui.graphics.RenderEffect>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, androidx.compose.ui.graphics.RenderEffect>?) = size > 48
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun get(w: Int, h: Int, radius: Float, edge: Float, frost: Float): androidx.compose.ui.graphics.RenderEffect {
        val key = (w.toLong() shl 40) xor (h.toLong() shl 20) xor (radius.toInt().toLong() shl 8) xor edge.toInt().toLong()
        cache[key]?.let { return it }
        val runtime = (shader as? RuntimeShader) ?: RuntimeShader(agslSource(LENS_SHADER)).also { shader = it }
        //o efeito guarda uma cópia dos valores: o mesmo shader serve para todos os tamanhos
        runtime.setFloatUniform("size", w.toFloat(), h.toFloat())
        runtime.setFloatUniform("radius", radius)
        runtime.setFloatUniform("edge", edge)
        runtime.setFloatUniform("strength", edge * 0.7f)
        runtime.setFloatUniform("dispersion", 0.12f)
        val lensEffect = RenderEffect.createRuntimeShaderEffect(runtime, "content")
        //desfoque leve antes da lente: vidro limpo, mas sem o fundo competir com o texto
        val blur = RenderEffect.createBlurEffect(frost, frost, Shader.TileMode.CLAMP)
        return RenderEffect.createChainEffect(lensEffect, blur).asComposeRenderEffect().also { cache[key] = it }
    }
}

/**
 * Lente: SDF de retângulo arredondado. Perto da borda o fundo é puxado para dentro seguindo a
 * normal (perfil de lente circular), com as cores separadas de leve; a borda virada para a luz
 * (em cima à esquerda) ganha um brilho, e a de baixo um reflexo mais fraco.
 */
internal const val LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float edge;
uniform float strength;
uniform float dispersion;

half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 rel = p - c;
    float2 q = abs(rel) - (c - float2(radius));
    float outside = length(max(q, float2(0.0)));
    float d = outside + min(max(q.x, q.y), 0.0) - radius;
    float inside = -d;
    float t = clamp(1.0 - inside / edge, 0.0, 1.0);

    float2 s = float2(rel.x >= 0.0 ? 1.0 : -1.0, rel.y >= 0.0 ? 1.0 : -1.0);
    float2 n;
    if (q.x > 0.0 && q.y > 0.0) {
        n = normalize(q) * s;
    } else if (q.x > q.y) {
        n = float2(s.x, 0.0);
    } else {
        n = float2(0.0, s.y);
    }

    float bend = 1.0 - sqrt(max(1.0 - t * t, 0.0));
    float2 off = -n * strength * bend;

    half4 g = content.eval(p + off);
    half4 r = content.eval(p + off * (1.0 + dispersion));
    half4 b = content.eval(p + off * (1.0 - dispersion));
    half4 col = half4(r.r, g.g, b.b, g.a);

    float rim = smoothstep(0.55, 1.0, t);
    float lit = clamp(dot(n, normalize(float2(-0.6, -1.0))), 0.0, 1.0);
    float back = clamp(dot(n, normalize(float2(0.6, 1.0))), 0.0, 1.0);
    half glow = half(rim * (lit * lit * 0.42 + back * back * 0.16));
    col.rgb = col.rgb + half3(glow) * col.a + half3(glow * 0.35);
    col.a = max(col.a, glow);
    // fora do retângulo arredondado não desenha nada (borda suavizada em 1 px): sem isso os cantos
    // mostravam um quadrado reto e bem transparente (fundo refratado + brilho da borda)
    half cover = half(clamp(0.5 - d, 0.0, 1.0));
    return col * cover;
}
"""

// ------------------------------------------------------------------ onda da cutscene

/**
 * Onda de choque da cutscene sobre a interface (Android 13+): um anel que se expande a partir do
 * centro e entorta a interface por onde passa, com as cores separadas.
 */
@androidx.compose.runtime.Composable
fun Modifier.cryoShockwave(
    radiusFraction: () -> Float,
    amplitude: () -> Float,
    /** centro da onda na janela (null = centro da tela) */
    centerInWindow: () -> Offset? = { null }
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val shader = androidx.compose.runtime.remember { RuntimeShader(agslSource(SHOCKWAVE_SHADER)) }
    val origin = androidx.compose.runtime.remember { floatArrayOf(0f, 0f) }
    return this
        .then(Modifier.onGloballyPositioned { c ->
            val p = c.positionInWindow()
            origin[0] = p.x
            origin[1] = p.y
        })
        .graphicsLayer {
        val a = amplitude()
        if (a <= 0.01f || size.minDimension <= 0f) {
            renderEffect = null
            return@graphicsLayer
        }
        val c = centerInWindow()
        if (c != null) shader.setFloatUniform("uCenter", c.x - origin[0], c.y - origin[1])
        else shader.setFloatUniform("uCenter", size.width / 2f, size.height / 2f)
        shader.setFloatUniform("uRadius", size.maxDimension * radiusFraction())
        shader.setFloatUniform("uWidth", 46.dp.toPx())
        shader.setFloatUniform("uAmp", a * 14.dp.toPx())
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

internal const val SHOCKWAVE_SHADER = """
uniform shader content;
uniform float2 uCenter;
uniform float uRadius;
uniform float uWidth;
uniform float uAmp;

half4 main(float2 p) {
    float2 d = p - uCenter;
    float dist = length(d);
    float x = (dist - uRadius) / uWidth;
    float w = exp(-x * x * 2.5);
    float2 n = dist > 0.001 ? d / dist : float2(0.0);
    float off = sin(x * 3.14159) * w * uAmp;
    half4 g = content.eval(p - n * off);
    half4 r = content.eval(p - n * off * 1.12);
    half4 b = content.eval(p - n * off * 0.88);
    half4 col = half4(r.r, g.g, b.b, g.a);
    col.rgb = col.rgb + half3(0.6, 0.85, 1.0) * half(w * 0.18) * col.a;
    return col;
}
"""
