package com.russoviller.cryogenic.ui.screens.content.companion

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.russoviller.cryogenic.utils.logging.Logger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 3D da sala da Hyoka (Filament, fundo transparente sobre o wallpaper).
 *
 * Abertura: ela está sentada no sofá de pernas cruzadas, mãos no joelho, olhando para o nada →
 * olha para a pessoa → levanta e vira para a frente → uns 3 s depois o sofá some (fade) →
 * acena e se apresenta. Depois fica "viva": respira, olha para os lados quando está à toa,
 * gesticula enquanto fala, pisca sempre, mexe a boca com a voz, o cabelo balança com os
 * movimentos e, ao tocar nela, dá pulinhos sorrindo.
 *
 * As animações vêm do próprio GLB (hyoka.glb): sit_idle, sit_look, stand_up, idle, wave,
 * look_around, jump e talk. Rosto: texturas trocadas na hora (olhos abertos/fechados,
 * boca fechada/meio/aberta e o rostinho feliz).
 */
class CompanionRenderer(private val context: Context) : Choreographer.FrameCallback {
    private val tag = "CompanionRenderer"
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camera: Camera
    private val cameraEntity: Int
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swapChain: SwapChain? = null
    private val materials: UbershaderProvider
    private val assetLoader: AssetLoader
    private val resourceLoader: ResourceLoader
    private var character: FilamentAsset? = null
    private var sofa: FilamentAsset? = null
    private var sofaInScene = false
    private val choreographer = Choreographer.getInstance()
    private var startNanos = 0L
    private var lastNanos = 0L
    private var running = false

    /** Chamado uma vez quando ela vai acenar (hora do "oi"). */
    @Volatile var onGreeting: (() -> Unit)? = null
    /** true enquanto a voz está falando. */
    @Volatile var talking = false
    /** Abertura da boca vinda da voz (0..1); -1 = desconhecida (a boca anima sozinha). */
    @Volatile var mouthLevel: () -> Float = { 0f }
    /** Arrastar com o dedo gira a personagem (volta sozinha). */
    @Volatile var dragYaw = 0f
    private val poked = AtomicBoolean(false)

    // ---------------- animações ----------------
    private val anims = HashMap<String, Int>()
    private enum class Phase { SIT, LOOK, STAND, WAVE_IN, WAVE_LOOP, WAVE_OUT, LIVE }
    private var speechSeen = false
    private var waveOutPending = false
    private var phase = Phase.SIT
    private var phaseStart = 0f
    private var cur = -1
    private var curStart = 0f
    private var curLoop = false
    private var prev = -1
    private var prevLoop = false
    private var prevTime0 = 0f
    private var fadeStart = 0f
    private var fadeDur = 0f
    private var nextLook = 0f
    private var happyUntil = -1f
    private var happyFrom = 0f
    private var greeted = false

    // ---------------- rosto ----------------
    /** Uma malha de rosto por expressão: só a atual fica na cena (não depende de trocar textura). */
    private val faceEntities = HashMap<String, Int>()
    private var faceKey = ""
    private var nextBlink = 1.5f
    private var blinkEnd = 0f
    private var mouth = 0f
    private var lastVoiceLevel = 0f

    // ---------------- cabelo (molas) ----------------
    /**
     * Uma "ponta" com física presa a um osso pai: mechas do cabelo (na cabeça) e abas da roupa (no quadril).
     * [pull] = quão rápido volta ao formato, [damp] = quanto perde de velocidade, [maxAngle] = balanço máximo.
     */
    private class Strand(
        val entity: Int, val length: Float, val rest: FloatArray, val parent: Int,
        val pull: Float, val damp: Float, val maxAngle: Float, val collide: Boolean, val sway: Float = 0f
    ) {
        val phase = Random.nextFloat() * 6.28f
        val tip = FloatArray(3); val prevTip = FloatArray(3); var init = false
    }
    private val strands = ArrayList<Strand>()
    private var headEntity = 0

    companion object {
        /** Onde ela fica em pé (na frente do sofá), em metros. */
        private const val STAND_Z = 0.34f
        /** Altura do assento e frente do encosto do sofá (metros), para as abas da roupa. */
        private const val SEAT_Y = 0.47f
        private const val BACK_Z = -0.12f
        private val FACE_KEYS = listOf("e0m0", "e0m1", "e0m2", "e1m0", "e1m1", "e1m2", "happy")
    }

    init {
        Filament.init()
        Gltfio.init()
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        camera.setExposure(1f)
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = true; sampleCount = 4 }
        view.dithering = View.Dithering.NONE
        renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; setClearColor(0.0, 0.0, 0.0, 0.0) }
        materials = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materials, EntityManager.get())
        resourceLoader = ResourceLoader(engine)
        uiHelper.isOpaque = false
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
            }
            override fun onDetachedFromSurface() {
                swapChain?.let { engine.destroySwapChain(it); engine.flushAndWait() }
                swapChain = null
            }
            override fun onResized(width: Int, height: Int) {
                view.viewport = Viewport(0, 0, width, height)
                camera.setProjection(28.0, width.toDouble() / max(1, height), 0.05, 50.0, Camera.Fov.VERTICAL)
            }
        }
    }

    fun attach(textureView: TextureView) {
        uiHelper.attachTo(textureView)
        if (character == null) load()
        start()
    }

    private fun readAsset(path: String): ByteBuffer? = runCatching {
        context.assets.open(path).use { input ->
            val bytes = input.readBytes()
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }
        }
    }.onFailure { Logger.warning(tag, "Missing asset $path", it) }.getOrNull()

    private fun loadGlb(path: String): FilamentAsset? {
        val buf = readAsset(path) ?: return null
        val asset = assetLoader.createAsset(buf) ?: return null
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        scene.addEntities(asset.entities)
        return asset
    }

    private fun load() {
        character = loadGlb("companion/hyoka.glb")
        sofa = loadGlb("companion/sofa.glb")
        sofaInScene = sofa != null
        //o sofá é transparente só durante o fade; com depth write ele se desenha como opaco
        sofa?.instance?.materialInstances?.forEach { runCatching { it.setDepthWrite(true) } }
        val ch = character ?: return
        ch.instance.animator.let { a ->
            for (i in 0 until a.animationCount) anims[a.getAnimationName(i)] = i
            Logger.info(tag, "Animations: ${anims.keys}")
        }
        //rosto: uma malha por expressão; começa com olhos abertos e boca fechada
        FACE_KEYS.forEach { k -> ch.getFirstEntityByName("Face_$k").takeIf { it != 0 }?.let { faceEntities[k] = it } }
        faceEntities.forEach { (k, e) -> if (k != "e0m0") scene.remove(e) }
        faceKey = "e0m0"
        Logger.info(tag, "Face expressions: ${faceEntities.keys}")
        //cabelo: ossos com mola
        val tm = engine.transformManager
        headEntity = ch.getFirstEntityByName("Head")
        //cabelo solto (balança bem quando ela pula ou vira a cabeça)
        for ((name, len) in listOf("HairB" to 0.34f, "HairL" to 0.26f, "HairR" to 0.26f)) {
            val e = ch.getFirstEntityByName(name)
            if (e == 0 || headEntity == 0) continue
            val m = FloatArray(16); tm.getTransform(tm.getInstance(e), m)
            strands += Strand(e, len, m, headEntity, pull = 2.1f, damp = 1.5f, maxAngle = 0.95f, collide = false, sway = 0.11f)
        }
        //abas compridas da roupa: penduradas no quadril, com gravidade, e deitam no assento do sofá
        val hips = ch.getFirstEntityByName("Hips")
        for ((name, len) in listOf("TailL" to 0.30f, "TailR" to 0.30f, "TailB" to 0.22f)) {
            val e = ch.getFirstEntityByName(name)
            if (e == 0 || hips == 0) continue
            val m = FloatArray(16); tm.getTransform(tm.getInstance(e), m)
            strands += Strand(e, len, m, hips, pull = 2.4f, damp = 3.0f, maxAngle = 1.45f, collide = true)
        }
        camera.lookAt(0.0, 0.98, 4.2, 0.0, 0.80, 0.25, 0.0, 1.0, 0.0)
    }

    fun start() {
        if (running) return
        running = true
        lastNanos = 0L
        choreographer.postFrameCallback(this)
    }

    fun pause() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    private val lookRequest = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Faz ela olhar em volta agora (quando solta uma frase parada). */
    fun lookAround() { lookRequest.set(true) }

    private fun pickTalk(not: String): String {
        val options = listOf("talk", "talk_b", "talk_c").filter { it != not && anims.containsKey(it) }
        return if (options.isEmpty()) "talk" else options[Random.nextInt(options.size)]
    }

    /** Laço atual chegando no fim de uma volta. */
    private fun loopEnd(now: Float, margin: Float): Boolean {
        val d = max(0.01f, dur(cur)); val local = (now - curStart) % d
        return now - curStart > d * 0.9f && (local > d - margin || local < 0.02f)
    }

    /** Toque nela: pulinhos felizes (depois que ela já levantou). */
    fun poke() { poked.set(true) }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        choreographer.postFrameCallback(this)
        if (startNanos == 0L) startNanos = frameTimeNanos
        //pausado: o tempo da cena não anda
        if (lastNanos != 0L && frameTimeNanos - lastNanos > 250_000_000L) startNanos += frameTimeNanos - lastNanos - 16_000_000L
        val dt = if (lastNanos == 0L) 1f / 60f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(1f / 240f, 1f / 20f)
        lastNanos = frameTimeNanos
        val t = (frameTimeNanos - startNanos) / 1e9f
        runCatching { update(t, dt) }.onFailure { Logger.warning(tag, "update failed", it) }
        val sc = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    private fun ease(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }
    private fun dur(i: Int): Float = character?.instance?.animator?.getAnimationDuration(i) ?: 0f

    private fun play(name: String, now: Float, fade: Float, loop: Boolean) {
        val i = anims[name] ?: return
        if (i == cur) return
        if (cur >= 0) { prev = cur; prevLoop = curLoop; prevTime0 = animTime(cur, now - curStart, curLoop) }
        cur = i; curStart = now; curLoop = loop
        fadeStart = now; fadeDur = fade
    }

    private fun animTime(i: Int, local: Float, loop: Boolean): Float {
        val d = max(0.001f, dur(i))
        //o Animator do Filament dá a volta no tempo (fmod): exatamente no fim, a animação pulava pro
        //primeiro quadro, e a mistura com o próximo movimento dava um "corte seco". Para um tiquinho antes.
        return if (loop) local % d else min(local, d - 0.002f).coerceAtLeast(0f)
    }

    private fun curDone(now: Float, early: Float = 0f) = cur < 0 || now - curStart >= dur(cur) - early

    private fun setPhase(p: Phase, now: Float) { phase = p; phaseStart = now }

    private fun update(t: Float, dt: Float) {
        val ch = character ?: return
        val tm = engine.transformManager

        // ---------- roteiro ----------
        var sofaAlpha = 1f
        when (phase) {
            Phase.SIT -> {
                play("sit_idle", t, 0f, true)
                if (t - phaseStart > 1.6f) { setPhase(Phase.LOOK, t); play("sit_look", t, 0.45f, false) }
            }
            Phase.LOOK -> if (curDone(t)) { setPhase(Phase.STAND, t); play("stand_up", t, 0.08f, false) }
            Phase.STAND -> {
                //o sofá some enquanto ela termina de levantar
                val d = dur(cur)
                sofaAlpha = 1f - ease((t - phaseStart - (d - 0.75f)) / 0.7f)
                //o aceno começa antes do fim do levantar e os dois se misturam: sem parada no meio
                if (curDone(t, 0.38f)) { setPhase(Phase.WAVE_IN, t); play("wave_in", t, 0.55f, false); greet() }
            }
            Phase.WAVE_IN -> {
                sofaAlpha = 0f
                if (curDone(t)) { setPhase(Phase.WAVE_LOOP, t); play("wave_loop", t, 0.12f, true); speechSeen = false; waveOutPending = false }
            }
            Phase.WAVE_LOOP -> {
                sofaAlpha = 0f
                //dois tchauzinhos com o braço todo e abaixa (a fala continua com a animação de falar)
                if (talking) speechSeen = true
                val inLoop = t - phaseStart
                if (!waveOutPending && inLoop > dur(cur) - 0.15f) waveOutPending = true
                //o laço tem dois vai-e-volta: pode sair no fim de qualquer um
                val period = max(0.01f, dur(cur) / 2f)
                val local = (t - curStart) % period
                if (waveOutPending && (local < 0.06f || local > period - 0.04f)) { setPhase(Phase.WAVE_OUT, t); play("wave_out", t, 0.12f, false) }
            }
            Phase.WAVE_OUT -> {
                sofaAlpha = 0f
                if (curDone(t, 0.25f)) { setPhase(Phase.LIVE, t); play(if (talking) pickTalk("") else "idle", t, 0.6f, true); nextLook = t + 6f + Random.nextFloat() * 5f }
            }
            Phase.LIVE -> {
                sofaAlpha = 0f
                val curName = anims.entries.firstOrNull { it.value == cur }?.key ?: ""
                val wantLook = lookRequest.getAndSet(false)
                when {
                    poked.getAndSet(false) && curName != "jump" -> {
                        //mistura longa: o pulo começa com um instantinho parado, então vem macio de qualquer movimento (falando, olhando...)
                        play("jump", t, 0.5f, false); happyFrom = t + 0.2f; happyUntil = t + dur(anims["jump"] ?: 0)
                    }
                    curName == "jump" -> if (curDone(t, 0.4f)) play(if (talking) pickTalk("") else "idle", t, 0.65f, true)
                    //falando: troca de gesto no fim de cada laço (nunca o mesmo duas vezes seguidas)
                    talking -> when {
                        !curName.startsWith("talk") -> play(pickTalk(""), t, 0.7f, true)
                        loopEnd(t, 0.06f) -> play(pickTalk(curName), t, 0.9f, true)
                    }
                    curName.startsWith("talk") -> { play("idle", t, 0.8f, true); nextLook = t + 7f + Random.nextFloat() * 5f }
                    curName == "look_around" || curName == "idle_b" -> if (curDone(t, 0.6f)) {
                        play("idle", t, 0.9f, true); nextLook = t + 8f + Random.nextFloat() * 6f
                    }
                    wantLook -> play("look_around", t, 0.7f, false)
                    t > nextLook -> play(if (Random.nextFloat() < 0.5f) "look_around" else "idle_b", t, 0.8f, false)
                    else -> play("idle", t, 0.8f, true)
                }
            }
        }
        if (phase != Phase.LIVE) poked.set(false)

        // ---------- corpo inteiro: arrastar gira em volta dela ----------
        val m = FloatArray(16)
        yawAround(m, dragYaw, STAND_Z)
        tm.setTransform(tm.getInstance(ch.root), m)
        dragYaw *= exp(-3.5f * dt)

        // ---------- esqueleto ----------
        val a = ch.instance.animator
        if (cur >= 0) {
            a.applyAnimation(cur, animTime(cur, t - curStart, curLoop))
            if (prev >= 0 && fadeDur > 0f && t - fadeStart < fadeDur) {
                a.applyCrossFade(prev, animTime(prev, prevTime0 + (t - fadeStart), prevLoop), ease((t - fadeStart) / fadeDur))
            }
        }
        updateHair(t, dt, sofaAlpha > 0.02f)
        a.updateBoneMatrices()

        updateFace(t, dt)
        updateSofa(sofaAlpha)
    }

    private fun greet() {
        if (greeted) return
        greeted = true
        onGreeting?.let { cb -> android.os.Handler(android.os.Looper.getMainLooper()).post { cb() } }
    }

    // ---------------------------------------------------------------------------------------------
    // rosto: piscar sempre, boca com a voz, carinha feliz nos pulinhos

    private fun updateFace(t: Float, dt: Float) {
        if (faceEntities.isEmpty()) return
        if (t >= nextBlink) {
            blinkEnd = t + 0.12f
            //às vezes pisca duas vezes seguidas
            nextBlink = if (Random.nextFloat() < 0.18f) t + 0.32f else t + 2.2f + Random.nextFloat() * 3.6f
        }
        val eyesClosed = t < blinkEnd
        var target = 0f
        if (talking) {
            val lv = runCatching { mouthLevel() }.getOrDefault(0f)
            if (lv > 0.05f) lastVoiceLevel = t
            //sem nível da voz (voz do Android, ou o volume não chegou): a boca mexe sozinha enquanto ela fala
            val synth = lv < 0f || t - lastVoiceLevel > 1.0f
            target = if (synth) (0.5f + 0.5f * sin(t * 12.5f) * sin(t * 4.7f + 1.3f)).coerceIn(0f, 1f) else lv
        } else lastVoiceLevel = t
        //no sofá: quando ela inclina a cabeça pra tela, abre e fecha a boquinha uma vez
        if (phase == Phase.LOOK) {
            val u = ((t - phaseStart) - 1.55f) / 0.9f
            if (u in 0f..1f) target = max(target, 0.75f * sin(u * PI.toFloat()))
        }
        mouth += (target - mouth) * (1f - exp(-dt * 22f))
        val key = when {
            t in happyFrom..happyUntil -> "happy"
            else -> "e${if (eyesClosed) 1 else 0}m${when { mouth < 0.16f -> 0; mouth < 0.48f -> 1; else -> 2 }}"
        }
        if (key != faceKey) {
            val next = faceEntities[key] ?: return
            //coloca a expressão nova antes de tirar a velha: nunca fica um quadro sem rosto
            scene.addEntity(next)
            faceEntities[faceKey]?.let { scene.remove(it) }
            faceKey = key
        }
    }

    // ---------------------------------------------------------------------------------------------
    // cabelo: cada mecha é uma "ponta" com inércia e gravidade presa ao osso da cabeça

    private val hw = FloatArray(16)
    private fun updateHair(t: Float, dt: Float, onSofa: Boolean) {
        if (strands.isEmpty()) return
        val tm = engine.transformManager
        val hr = FloatArray(9)
        var parentNow = -1
        for (s in strands) {
            if (s.parent != parentNow) {
                parentNow = s.parent
                tm.getWorldTransform(tm.getInstance(s.parent), hw)
                //rotação do osso pai (sem a escala do armature)
                for (c in 0..2) {
                    val l = sqrt(hw[c * 4] * hw[c * 4] + hw[c * 4 + 1] * hw[c * 4 + 1] + hw[c * 4 + 2] * hw[c * 4 + 2]).coerceAtLeast(1e-6f)
                    hr[c * 3] = hw[c * 4] / l; hr[c * 3 + 1] = hw[c * 4 + 1] / l; hr[c * 3 + 2] = hw[c * 4 + 2] / l
                }
            }
            val damp = exp(-dt * s.damp)
            val pull = 1f - exp(-dt * s.pull)
            val maxAngle = s.maxAngle
            val r = s.rest
            //pivô no mundo
            val px = hw[0] * r[12] + hw[4] * r[13] + hw[8] * r[14] + hw[12]
            val py = hw[1] * r[12] + hw[5] * r[13] + hw[9] * r[14] + hw[13]
            val pz = hw[2] * r[12] + hw[6] * r[13] + hw[10] * r[14] + hw[14]
            //direção da mecha "presa" à cabeça (eixo -Y do osso em repouso)
            val lx = -r[4]; val ly = -r[5]; val lz = -r[6]
            var cx = hr[0] * lx + hr[3] * ly + hr[6] * lz
            var cy = hr[1] * lx + hr[4] * ly + hr[7] * lz
            var cz = hr[2] * lx + hr[5] * ly + hr[8] * lz
            val cl = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-6f); cx /= cl; cy /= cl; cz /= cl
            val L = s.length
            if (!s.init) {
                s.tip[0] = px + cx * L; s.tip[1] = py + cy * L; s.tip[2] = pz + cz * L
                s.tip.copyInto(s.prevTip); s.init = true
            }
            //inércia + gravidade + leve brisa
            val vx = (s.tip[0] - s.prevTip[0]) * damp
            val vy = (s.tip[1] - s.prevTip[1]) * damp
            val vz = (s.tip[2] - s.prevTip[2]) * damp
            s.tip.copyInto(s.prevTip)
            s.tip[0] += vx
            s.tip[1] += vy - 9.8f * dt * dt
            s.tip[2] += vz
            //volta para o formato do penteado, com um balanço leve e contínuo (brisa) no cabelo
            val ph = s.phase
            val sx = s.sway * (sin(t * 1.15f + ph) + 0.35f * sin(t * 2.7f + ph * 1.7f))
            val sz = s.sway * 0.6f * sin(t * 0.85f + ph * 2.3f)
            s.tip[0] += (px + (cx + sx) * L - s.tip[0]) * pull
            s.tip[1] += (py + cy * L - s.tip[1]) * pull
            s.tip[2] += (pz + (cz + sz) * L - s.tip[2]) * pull
            //assento e encosto do sofá: a aba deita em cima em vez de atravessar
            if (s.collide && onSofa) collideSofa(s.tip)
            //comprimento fixo
            var dx = s.tip[0] - px; var dy = s.tip[1] - py; var dz = s.tip[2] - pz
            val dl = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f); dx /= dl; dy /= dl; dz /= dl
            //limite do balanço
            var dot = (cx * dx + cy * dy + cz * dz).coerceIn(-1f, 1f)
            var ang = acos(dot)
            if (ang > maxAngle) {
                val k = maxAngle / ang
                dx = cx + (dx - cx) * k; dy = cy + (dy - cy) * k; dz = cz + (dz - cz) * k
                val n = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f); dx /= n; dy /= n; dz /= n
                dot = (cx * dx + cy * dy + cz * dz).coerceIn(-1f, 1f); ang = acos(dot)
            }
            s.tip[0] = px + dx * L; s.tip[1] = py + dy * L; s.tip[2] = pz + dz * L
            //rotação: eixo (presa x atual) no espaço da cabeça
            var ax = cy * dz - cz * dy; var ay = cz * dx - cx * dz; var az = cx * dy - cy * dx
            val al = sqrt(ax * ax + ay * ay + az * az)
            val local = r.copyOf()
            if (al > 1e-5f && ang > 1e-4f) {
                ax /= al; ay /= al; az /= al
                val hx = hr[0] * ax + hr[1] * ay + hr[2] * az
                val hy = hr[3] * ax + hr[4] * ay + hr[5] * az
                val hz = hr[6] * ax + hr[7] * ay + hr[8] * az
                val rot = axisAngle(hx, hy, hz, ang)
                for (c in 0..2) for (row in 0..2) {
                    local[c * 4 + row] = rot[row] * r[c * 4] + rot[3 + row] * r[c * 4 + 1] + rot[6 + row] * r[c * 4 + 2]
                }
            }
            tm.setTransform(tm.getInstance(s.entity), local)
        }
    }

    private fun collideSofa(p: FloatArray) {
        if (p[0] < -0.62f || p[0] > 0.62f || p[2] > 0.30f) return
        if (p[1] < SEAT_Y && p[2] > BACK_Z) p[1] = SEAT_Y
        if (p[2] < BACK_Z && p[1] < 0.86f) p[2] = BACK_Z
    }

    /** Matriz 3x3 (coluna principal) de rotação em volta de um eixo unitário. */
    private fun axisAngle(x: Float, y: Float, z: Float, a: Float): FloatArray {
        val c = cos(a); val s = sin(a); val k = 1 - c
        return floatArrayOf(
            c + x * x * k, y * x * k + z * s, z * x * k - y * s,
            x * y * k - z * s, c + y * y * k, z * y * k + x * s,
            x * z * k + y * s, y * z * k - x * s, c + z * z * k
        )
    }

    /** Giro em Y em volta do ponto (0, 0, z). */
    private fun yawAround(out: FloatArray, yawDeg: Float, z: Float) {
        val r = Math.toRadians(yawDeg.toDouble())
        val c = cos(r).toFloat(); val sn = sin(r).toFloat()
        out.fill(0f)
        out[0] = c; out[2] = -sn
        out[5] = 1f
        out[8] = sn; out[10] = c
        out[12] = -sn * z; out[14] = z - c * z; out[15] = 1f
    }

    private fun updateSofa(alpha: Float) {
        val s = sofa ?: return
        if (alpha <= 0.001f) {
            if (sofaInScene) { scene.removeEntities(s.entities); sofaInScene = false }
            return
        }
        if (!sofaInScene) { scene.addEntities(s.entities); sofaInScene = true }
        s.instance.materialInstances.forEach { mi ->
            mi.setParameter("baseColorFactor", Colors.RgbaType.LINEAR, 1f, 1f, 1f, alpha)
        }
    }

    /** Recomeça a cena de entrada. */
    fun replay() {
        startNanos = 0L; lastNanos = 0L; greeted = false
        phase = Phase.SIT; phaseStart = 0f; cur = -1; prev = -1; happyUntil = -1f
        strands.forEach { it.init = false }
    }

    fun destroy() {
        pause()
        uiHelper.detach()
        character?.let { scene.removeEntities(it.entities); assetLoader.destroyAsset(it) }
        sofa?.let { if (sofaInScene) scene.removeEntities(it.entities); assetLoader.destroyAsset(it) }
        character = null; sofa = null
        faceEntities.clear()
        resourceLoader.destroy()
        assetLoader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        swapChain?.let { engine.destroySwapChain(it) }
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
    }
}
