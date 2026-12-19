package com.russoviller.cryogenic.ui.components

import kotlin.math.PI
import androidx.compose.ui.graphics.BlendMode
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Cena 3D da cutscene do Liquid Glass: o personagem (skin da conta, modelo de jogador do Minecraft
 * montado em cubos com um quadradinho por pixel da skin), uma câmera de cinema com perspectiva e
 * três planos, e a estrela cadente andando no mundo 3D até bater no chão do limbo.
 * Tudo desenhado num drawVertices só por quadro (sem biblioteca 3D).
 */

// ---------------------------------------------------------------- vetores

internal class V3(@JvmField var x: Float, @JvmField var y: Float, @JvmField var z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = sqrt(x * x + y * y + z * z)
    fun norm(): V3 { val l = len(); return if (l < 1e-6f) V3(0f, 0f, 0f) else V3(x / l, y / l, z / l) }
}

private fun lerp(a: V3, b: V3, k: Float) = V3(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.z + (b.z - a.z) * k)
private fun lerpF(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun smoothK(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

/** Gira em torno do eixo Y: ângulo positivo leva a frente (+z) para +x. */
private fun rotY(p: V3, a: Float, c: V3): V3 {
    val s = sin(a); val co = cos(a)
    val dx = p.x - c.x; val dz = p.z - c.z
    return V3(c.x + dx * co + dz * s, p.y, c.z - dx * s + dz * co)
}

/** Gira em torno do eixo X: ângulo positivo leva a frente (+z) para cima (+y). */
private fun rotX(p: V3, a: Float, c: V3): V3 {
    val s = sin(a); val co = cos(a)
    val dy = p.y - c.y; val dz = p.z - c.z
    return V3(p.x, c.y + dy * co + dz * s, c.z - dy * s + dz * co)
}

// ---------------------------------------------------------------- câmera

internal class Cam(val eye: V3, target: V3, val fovDeg: Float) {
    val f = (target - eye).norm()
    val r = f.cross(V3(0f, 1f, 0f)).norm()
    val u = r.cross(f)

    /** Projeta na tela; z = profundidade (<= 0 atrás da câmera). */
    fun project(p: V3, size: Size, out: FloatArray): Float {
        val d = p - eye
        val z = d.dot(f)
        val focal = size.height * 0.5f / kotlin.math.tan(Math.toRadians(fovDeg / 2.0)).toFloat()
        if (z > 0.01f) {
            out[0] = size.width / 2f + focal * d.dot(r) / z
            out[1] = size.height / 2f - focal * d.dot(u) / z
        }
        return z
    }

    fun focal(size: Size) = size.height * 0.5f / kotlin.math.tan(Math.toRadians(fovDeg / 2.0)).toFloat()
}

// ---------------------------------------------------------------- modelo do jogador

internal enum class Part { HEAD, BODY, RARM, LARM, RLEG, LLEG }

/** Uma face de um cubo: grade de pixels da skin (cores já lidas). */
internal class Face(
    val part: Part,
    val p0: V3, val du: V3, val dv: V3,
    val nu: Int, val nv: Int,
    val normal: V3,
    val colors: IntArray,          // nu*nv, ARGB (0 = vazio)
    val faceShade: Float
)

class PlayerModel private constructor(private val faces: List<Face>) {
    companion object {
        /** Monta o modelo a partir da skin (PNG). [slim] null = detecta pela skin. */
        fun from(png: ByteArray?, fallback: ByteArray, slim: Boolean?): PlayerModel {
            val bmp = runCatching { png?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
                ?: BitmapFactory.decodeByteArray(fallback, 0, fallback.size)
            val w = bmp.width
            val h = bmp.height
            val scale = (w / 64).coerceAtLeast(1)
            val src = IntArray(w * h)
            bmp.getPixels(src, 0, w, 0, 0, w, h)
            bmp.recycle()
            val legacy = h * 2 == w
            //textura 64x64 (skins antigas 64x32 ganham braço e perna esquerdos espelhados)
            val tex = IntArray(64 * 64)
            for (y in 0 until 64) for (x in 0 until 64) {
                val sy = y * scale
                val sx = x * scale
                if (sy < h && sx < w) tex[y * 64 + x] = src[sy * w + sx]
            }
            if (legacy) {
                mirrorLimb(tex, 0, 16, 16, 48, 4, 12, 4)   // perna
                mirrorLimb(tex, 40, 16, 32, 48, 4, 12, 4)  // braço
            }
            val isSlim = slim ?: ((tex[20 * 64 + 54] ushr 24) == 0 && !legacy)
            val aw = if (isSlim) 3 else 4
            val faces = ArrayList<Face>(80)
            fun box(part: Part, x0: Float, y0: Float, z0: Float, bw: Int, bh: Int, bd: Int, u: Int, v: Int, inflate: Float, overlay: Boolean) {
                addBox(faces, tex, part, x0, y0, z0, bw, bh, bd, u, v, inflate, overlay)
            }
            box(Part.HEAD, -4f, 24f, -4f, 8, 8, 8, 0, 0, 0f, false)
            box(Part.HEAD, -4f, 24f, -4f, 8, 8, 8, 32, 0, 0.5f, true)
            box(Part.BODY, -4f, 12f, -2f, 8, 12, 4, 16, 16, 0f, false)
            box(Part.BODY, -4f, 12f, -2f, 8, 12, 4, 16, 32, 0.25f, true)
            box(Part.RARM, -4f - aw, 12f, -2f, aw, 12, 4, 40, 16, 0f, false)
            box(Part.RARM, -4f - aw, 12f, -2f, aw, 12, 4, 40, 32, 0.25f, true)
            box(Part.LARM, 4f, 12f, -2f, aw, 12, 4, 32, 48, 0f, false)
            box(Part.LARM, 4f, 12f, -2f, aw, 12, 4, 48, 48, 0.25f, true)
            box(Part.RLEG, -4f, 0f, -2f, 4, 12, 4, 0, 16, 0f, false)
            box(Part.RLEG, -4f, 0f, -2f, 4, 12, 4, 0, 32, 0.25f, true)
            box(Part.LLEG, 0f, 0f, -2f, 4, 12, 4, 16, 48, 0f, false)
            box(Part.LLEG, 0f, 0f, -2f, 4, 12, 4, 0, 48, 0.25f, true)
            return PlayerModel(faces)
        }

        /** Copia um membro da direita para a esquerda espelhado (como o jogo faz com skins 64x32). */
        private fun mirrorLimb(tex: IntArray, su: Int, sv: Int, du: Int, dv: Int, w: Int, h: Int, d: Int) {
            fun copy(sx: Int, sy: Int, dx: Int, dy: Int, rw: Int, rh: Int) {
                for (y in 0 until rh) for (x in 0 until rw) tex[(dy + y) * 64 + dx + x] = tex[(sy + y) * 64 + sx + (rw - 1 - x)]
            }
            copy(su + d, sv, du + d, dv, w, d)                 // topo
            copy(su + d + w, sv, du + d + w, dv, w, d)         // baixo
            copy(su, sv + d, du + d + w, dv + d, d, h)         // lado direito -> esquerdo
            copy(su + d, sv + d, du + d, dv + d, w, h)         // frente
            copy(su + d + w, sv + d, du, dv + d, d, h)         // lado esquerdo -> direito
            copy(su + d + d + w, sv + d, du + d + d + w, dv + d, w, h) // costas
        }

        private fun addBox(
            out: MutableList<Face>, tex: IntArray, part: Part,
            x0: Float, y0: Float, z0: Float, w: Int, h: Int, d: Int, u: Int, v: Int, e: Float, overlay: Boolean
        ) {
            val ax0 = x0 - e; val ay0 = y0 - e; val az0 = z0 - e
            val ax1 = x0 + w + e; val ay1 = y0 + h + e; val az1 = z0 + d + e
            val sx = (w + 2 * e) / w; val sy = (h + 2 * e) / h; val sz = (d + 2 * e) / d
            fun region(ru: Int, rv: Int, nu: Int, nv: Int): IntArray {
                val c = IntArray(nu * nv)
                for (j in 0 until nv) for (i in 0 until nu) {
                    var px = tex[(rv + j) * 64 + ru + i]
                    val a = px ushr 24
                    px = if (overlay) { if (a < 20) 0 else px or (0xFF shl 24) } else px or (0xFF shl 24)
                    c[j * nu + i] = px
                }
                return c
            }
            // frente (+z)
            out += Face(part, V3(ax0, ay1, az1), V3(sx, 0f, 0f), V3(0f, -sy, 0f), w, h, V3(0f, 0f, 1f), region(u + d, v + d, w, h), 0.9f)
            // costas (-z)
            out += Face(part, V3(ax1, ay1, az0), V3(-sx, 0f, 0f), V3(0f, -sy, 0f), w, h, V3(0f, 0f, -1f), region(u + d + d + w, v + d, w, h), 0.9f)
            // lado direito do personagem (-x)
            out += Face(part, V3(ax0, ay1, az0), V3(0f, 0f, sz), V3(0f, -sy, 0f), d, h, V3(-1f, 0f, 0f), region(u, v + d, d, h), 0.78f)
            // lado esquerdo (+x)
            out += Face(part, V3(ax1, ay1, az1), V3(0f, 0f, -sz), V3(0f, -sy, 0f), d, h, V3(1f, 0f, 0f), region(u + d + w, v + d, d, h), 0.78f)
            // topo (+y)
            out += Face(part, V3(ax0, ay1, az0), V3(sx, 0f, 0f), V3(0f, 0f, sz), w, d, V3(0f, 1f, 0f), region(u + d, v, w, d), 1f)
            // baixo (-y)
            out += Face(part, V3(ax0, ay0, az1), V3(sx, 0f, 0f), V3(0f, 0f, -sz), w, d, V3(0f, -1f, 0f), region(u + d + w, v, w, d), 0.6f)
        }
    }

    // buffers reaproveitados entre quadros
    private var verts = FloatArray(0)
    private var cols = IntArray(0)
    private val tmp = FloatArray(2)
    private val paint = android.graphics.Paint().apply { isAntiAlias = false }

    /**
     * Desenha o personagem na [pose].
     * @param mirror reflexo na água (espelhado no chão, ondulando e mais escuro)
     */
    internal fun draw(
        scope: DrawScope, cam: Cam, pose: Pose, light: V3, lightPower: Float, lightTint: Color, alpha: Float,
        mirror: Boolean = false, time: Float = 0f, sink: Float = 0f
    ) {
        if (alpha <= 0f) return
        val size = scope.size
        val o = V3(0f, 0f, 0f)
        val waist = V3(0f, 12f, 0f)
        val neck = V3(0f, 24f, 0f)
        val rShoulder = V3(-5f, 22f, 0f)
        val lShoulder = V3(5f, 22f, 0f)
        val rHip = V3(-2f, 12f, 0f)
        val lHip = V3(2f, 12f, 0f)
        // pose no espaço do corpo; depois inclinação do tronco (cintura), giro do corpo e posição
        fun local(p: V3, part: Part, normal: Boolean): V3 {
            fun c(v: V3) = if (normal) o else v
            var q = p
            when (part) {
                Part.HEAD -> { q = rotX(q, pose.headPitch, c(neck)); q = rotY(q, pose.headYaw, c(neck)) }
                Part.RARM -> q = rotX(q, pose.rArm, c(rShoulder))
                Part.LARM -> q = rotX(q, pose.lArm, c(lShoulder))
                Part.RLEG -> q = rotX(q, pose.rLeg, c(rHip))
                Part.LLEG -> q = rotX(q, pose.lLeg, c(lHip))
                else -> {}
            }
            if (part != Part.RLEG && part != Part.LLEG) q = rotX(q, pose.lean, c(waist))
            q = rotY(q, pose.bodyYaw, o)
            if (!normal) q = V3(q.x, q.y + pose.bob - sink, q.z)
            if (mirror) {
                q = if (normal) V3(q.x, -q.y, q.z) else V3(q.x + sin(q.y * 0.35f + time * 2.4f) * 0.55f, -q.y, q.z)
            }
            return q
        }
        class Vis(val face: Face, val depth: Float, val n: V3, val p0: V3, val du: V3, val dv: V3)
        val vis = ArrayList<Vis>(faces.size)
        var quads = 0
        for (fc in faces) {
            val n = local(fc.normal, fc.part, true)
            val p0 = local(fc.p0, fc.part, false)
            val pu = local(fc.p0 + fc.du, fc.part, false) - p0
            val pv = local(fc.p0 + fc.dv, fc.part, false) - p0
            val center = p0 + pu * (fc.nu / 2f) + pv * (fc.nv / 2f)
            if (n.dot(center - cam.eye) >= 0f) continue
            val depth = (center - cam.eye).dot(cam.f)
            if (depth < 1f) continue
            vis += Vis(fc, depth, n, p0, pu, pv)
            quads += fc.nu * fc.nv
        }
        vis.sortByDescending { it.depth }
        if (verts.size < quads * 12) { verts = FloatArray(quads * 12); cols = IntArray(quads * 6) }
        var vi = 0
        var ci = 0
        val fill = V3(0.25f, 0.55f, 0.8f).norm()
        val rim = cam.f * -1f
        val tr = lightTint.red; val tg = lightTint.green; val tb = lightTint.blue
        val a = (255 * alpha).toInt().coerceIn(0, 255)
        for (v in vis) {
            val fc = v.face
            val key = max(0f, v.n.dot(light)) * lightPower
            val fl = max(0f, v.n.dot(fill)) * 0.16f
            // contorno azulado: destaca o personagem no escuro
            val rimK = (1f - abs(v.n.dot(rim))) * 0.10f
            val base = (0.20f + fl) * fc.faceShade
            var lr = base + key * tr + rimK * 0.55f
            var lg = base + key * tg + rimK * 0.75f
            var lb = base + key * tb + rimK
            if (mirror) { lr *= 0.45f; lg *= 0.55f; lb *= 0.75f }
            val gw = fc.nu + 1
            val gh = fc.nv + 1
            val gx = FloatArray(gw * gh)
            val gy = FloatArray(gw * gh)
            var bad = false
            for (j in 0 until gh) for (i in 0 until gw) {
                val p = V3(v.p0.x + v.du.x * i + v.dv.x * j, v.p0.y + v.du.y * i + v.dv.y * j, v.p0.z + v.du.z * i + v.dv.z * j)
                if (cam.project(p, size, tmp) < 0.5f) { bad = true; break }
                gx[j * gw + i] = tmp[0]; gy[j * gw + i] = tmp[1]
            }
            if (bad) continue
            for (j in 0 until fc.nv) for (i in 0 until fc.nu) {
                val c = fc.colors[j * fc.nu + i]
                if (c == 0) continue
                // altura do pixel em relação à superfície da água (y = 0)
                val cy = v.p0.y + v.du.y * (i + 0.5f) + v.dv.y * (j + 0.5f)
                // o reflexo só mostra o que está fora da água
                if (mirror && cy > 0f) continue
                var r = min(255f, ((c shr 16) and 0xFF) * lr)
                var g = min(255f, ((c shr 8) and 0xFF) * lg)
                var b = min(255f, (c and 0xFF) * lb)
                var pa = a
                if (!mirror && cy < 0f) {
                    // dentro da água: cor puxada para o azul do mar e mais apagada conforme afunda
                    val k = (0.42f + (-cy) * 0.11f).coerceAtMost(0.86f)
                    r += (WATER_R - r) * k; g += (WATER_G - g) * k; b += (WATER_B - b) * k
                    pa = (a * (1f - 0.30f * k)).toInt()
                }
                val col = (pa shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
                val i00 = j * gw + i; val i10 = i00 + 1; val i01 = i00 + gw; val i11 = i01 + 1
                verts[vi++] = gx[i00]; verts[vi++] = gy[i00]
                verts[vi++] = gx[i10]; verts[vi++] = gy[i10]
                verts[vi++] = gx[i11]; verts[vi++] = gy[i11]
                verts[vi++] = gx[i00]; verts[vi++] = gy[i00]
                verts[vi++] = gx[i11]; verts[vi++] = gy[i11]
                verts[vi++] = gx[i01]; verts[vi++] = gy[i01]
                repeat(6) { cols[ci++] = col }
            }
        }
        if (vi == 0) return
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawVertices(
                android.graphics.Canvas.VertexMode.TRIANGLES, vi, verts, 0, null, 0, cols, 0, null, 0, 0, paint
            )
        }
    }
}

/** Cor da água rasa (para as partes do personagem que ficam submersas). */
private const val WATER_R = 14f
private const val WATER_G = 32f
private const val WATER_B = 58f

/** Quanto os pés do personagem afundam na água (unidades = pixels da skin). */
internal const val SINK = 4f

/** Pose do personagem (ângulos em radianos). */
internal class Pose {
    var bodyYaw = 0f
    var headYaw = 0f      // relativo ao corpo
    var headPitch = 0f    // + olha para cima
    var lean = 0f         // tronco inclinado para trás (+)
    var rArm = 0f
    var lArm = 0f
    var rLeg = 0f
    var lLeg = 0f
    var bob = 0f
}

private fun wrapPi(a: Float): Float {
    var x = a
    while (x > Math.PI) x -= (2 * Math.PI).toFloat()
    while (x < -Math.PI) x += (2 * Math.PI).toFloat()
    return x
}

// ---------------------------------------------------------------- roteiro 3D

/** Tempos dos planos (s). */
internal const val SHOT1 = 1.8f   // céu: o cometa cruza o céu
internal const val SHOT2 = 3.5f   // close de baixo: o personagem olha para cima seguindo o cometa
internal const val SHOT3 = 5.4f   // por trás do personagem: zoom suave no cometa caindo no mar

/** Caminho do cometa no mundo (Catmull-Rom com tempos), até o impacto na água em [tBoom]. */
internal fun starWorld(t: Float, tBoom: Float): V3 {
    val keys = floatArrayOf(SHOT1 - 0.2f, SHOT2 - 0.2f, 4.7f, SHOT3 + 0.1f, tBoom)
    val pts = arrayOf(
        V3(-260f, 170f, 300f),
        V3(-70f, 105f, 95f),
        V3(4f, 58f, 6f),
        V3(80f, 72f, -150f),
        IMPACT
    )
    if (t <= keys[0]) return pts[0]
    if (t >= keys[4]) return pts[4]
    var s = 0
    while (s < 3 && t > keys[s + 1]) s++
    val k = (t - keys[s]) / (keys[s + 1] - keys[s])
    val p0 = if (s == 0) pts[0] - (pts[1] - pts[0]) else pts[s - 1]
    val p1 = pts[s]
    val p2 = pts[s + 1]
    val p3 = if (s + 2 > 4) pts[4] + (pts[4] - pts[3]) else pts[s + 2]
    val k2 = k * k; val k3 = k2 * k
    return (p1 * 2f + (p2 - p0) * k + (p0 * 2f - p1 * 5f + p2 * 4f - p3) * k2 + (p1 * 3f - p0 - p2 * 3f + p3) * k3) * 0.5f
}

/** Ponto da água onde o cometa cai. */
internal val IMPACT = V3(150f, 0f, -360f)

/** Câmera de cada plano. */
internal fun cutsceneCam(t: Float, tBoom: Float): Cam = when {
    t < SHOT2 -> {
        // 1) ao lado do personagem olhando o céu; acompanha o cometa
        val k = smoothK((t - SHOT1) / (SHOT2 - SHOT1))
        val star = starWorld(t, tBoom)
        Cam(V3(14f, 26f, 40f), lerp(V3(-160f, 190f, 260f), star, 0.55f + 0.25f * k), 62f)
    }
    t < SHOT3 -> {
        // 2) close de baixo para cima no rosto, girando devagar
        val k = smoothK((t - SHOT2) / (SHOT3 - SHOT2))
        val ang = lerpF(0.55f, -0.35f, k)
        Cam(V3(sin(ang) * 25f, 17f + k * 2f, cos(ang) * 25f), V3(0f, 25f + k * 2f, 0f), 50f)
    }
    else -> {
        // 3) por trás do personagem; quando ele vira para ver o cometa, a câmera dá um zoom suave nele
        val k = smoothK((t - SHOT3) / (tBoom - SHOT3))
        val zoom = smoothK((t - 5.9f) / (tBoom - 0.1f - 5.9f))
        val star = starWorld(min(t, tBoom), tBoom)
        val base = V3(70f, 36f - k * 10f, -230f)
        Cam(V3(20f + k * 3f, 11f, 60f + k * 6f), lerp(base, star, 0.85f * zoom), lerpF(60f, 22f, zoom))
    }
}

private class Mote(val p: V3, val s: Float, val ph: Float)
private class SkyStar(val dir: V3, val s: Float, val ph: Float)
private class Glint(val x: Float, val z: Float, val ph: Float)

/** Estado e desenho da cena 3D. */
class CutsceneScene(val model: PlayerModel?) {
    private val pose = Pose()
    private var lastT = -1f
    // giro: ângulo contínuo do olhar (sem pulo de ±π), alvo suavizado e velocidades das molas
    private var yawRaw = Float.NaN
    private var yawT = 0f
    private var yawV = 0f
    private var bodyV = 0f
    private var headV = 0f
    private var pitchV = 0f
    private val tmp = FloatArray(2)
    private val motes = Random(77).let { r ->
        List(90) { Mote(V3(-220f + r.nextFloat() * 440f, 4f + r.nextFloat() * 160f, -420f + r.nextFloat() * 600f), 0.5f + r.nextFloat() * 1.3f, r.nextFloat() * 6.28f) }
    }
    private val sky = Random(5).let { r ->
        List(260) {
            val a = r.nextFloat() * 6.2832f
            val y = 0.03f + r.nextFloat() * 0.97f
            val h = sqrt(1f - y * y)
            SkyStar(V3(cos(a) * h, y, sin(a) * h), 0.4f + r.nextFloat() * r.nextFloat() * 1.6f, r.nextFloat() * 6.28f)
        }
    }
    private val glints = Random(9).let { r -> List(140) { Glint(-300f + r.nextFloat() * 600f, -520f + r.nextFloat() * 620f, r.nextFloat() * 6.28f) } }

    /** Ponto da tela onde o cometa cai (câmera do plano 3 no momento do impacto). */
    fun impactOnScreen(size: Size, tBoom: Float): Offset {
        val cam = cutsceneCam(tBoom, tBoom)
        return if (cam.project(IMPACT, size, tmp) > 0f) Offset(tmp[0], tmp[1]) else Offset(size.width * 0.6f, size.height * 0.7f)
    }

    /**
     * Anima como o personagem do Minecraft, com molas criticamente amortecidas (sem trancos): o olhar
     * vira primeiro, a cabeça acompanha e o corpo inteiro gira junto, rígido, até ficar de frente.
     * Braços, pernas e tronco não se mexem.
     */
    private fun updatePose(t: Float, dt: Float, star: V3, tBoom: Float) {
        val neck = V3(0f, 26f - SINK, 0f)
        val look = when {
            t < SHOT1 + 0.4f -> V3(0f, 30f - SINK, 200f)
            t >= tBoom -> IMPACT
            else -> star
        }
        val d = look - neck
        val horiz = sqrt(d.x * d.x + d.z * d.z)
        val pitch = atan2(d.y, horiz).coerceIn(-0.45f, 1.15f)
        val raw = atan2(d.x, d.z)
        if (yawRaw.isNaN()) { yawRaw = raw; yawT = raw; pose.bodyYaw = raw }
        // com a estrela quase em cima da cabeça o ângulo horizontal fica instável: muda devagar
        yawRaw += wrapPi(raw - yawRaw) * smoothK((horiz - 4f) / 30f)
        if (dt <= 0f) return
        // olhar: mola com velocidade limitada
        spring(yawT, yawV, yawRaw, 3.4f, dt).let { yawT = it[0]; yawV = it[1].coerceIn(-2.6f, 2.6f) }
        // corpo: vem atrás do olhar, mais devagar
        spring(pose.bodyYaw, bodyV, yawT, 1.7f, dt).let { pose.bodyYaw = it[0]; bodyV = it[1] }
        // cabeça: o que falta para o corpo, com limite suave do pescoço
        val headTarget = 1.05f * kotlin.math.tanh((yawT - pose.bodyYaw) / 1.05f)
        spring(pose.headYaw, headV, headTarget, 7f, dt).let { pose.headYaw = it[0]; headV = it[1] }
        // olhar para cima: só a cabeça (o tronco não inclina, igual ao jogo)
        spring(pose.headPitch, pitchV, pitch, 5.5f, dt).let { pose.headPitch = it[0]; pitchV = it[1] }
        pose.lean = 0f
        // como o personagem do Minecraft: o corpo só gira, braços e pernas ficam parados
        pose.rLeg = 0f
        pose.lLeg = 0f
        pose.rArm = 0f
        pose.lArm = 0f
        pose.bob = 0f
    }

    /** Mola criticamente amortecida (integração implícita, estável com qualquer dt). Devolve [x, v]. */
    private fun spring(x: Float, v: Float, target: Float, w: Float, dt: Float): FloatArray {
        val f = 1f + 2f * dt * w
        val hoo = dt * w * w
        val hhoo = dt * hoo
        val inv = 1f / (f + hhoo)
        return floatArrayOf((f * x + dt * v + hhoo * target) * inv, (v + hoo * (target - x)) * inv)
    }

    fun draw(scope: DrawScope, t: Float, tBoom: Float, alpha: Float, ice: Color, aurora: Color) {
        if (alpha <= 0f || t < SHOT1) return
        val size = scope.size
        val cam = cutsceneCam(t, tBoom)
        val star = starWorld(t, tBoom)
        val dt = if (lastT < 0f) 0.016f else (t - lastT).coerceIn(0f, 0.1f)
        lastT = t
        updatePose(t, dt, star, tBoom)

        // céu e mar: linha do horizonte
        val far = V3(cam.eye.x + cam.f.x * 100000f, 0f, cam.eye.z + cam.f.z * 100000f)
        val horizon = if (cam.project(far, size, tmp) > 0f) tmp[1].coerceIn(-size.height, size.height * 2f) else size.height * 2f
        val hz = horizon.coerceIn(0f, size.height)
        scope.drawRect(
            Brush.verticalGradient(listOf(Color(0xFF000104), Color(0xFF03050C), Color(0xFF080D1C)), startY = 0f, endY = max(1f, hz)),
            Offset.Zero, Size(size.width, hz), alpha = alpha
        )
        // estrelas fixas no céu (longe, só giram com a câmera)
        for (st in sky) {
            val z = cam.project(cam.eye + st.dir * 5000f, size, tmp)
            if (z < 1f || tmp[1] > horizon) continue
            val tw = 0.55f + 0.45f * sin(t * 2.6f + st.ph)
            scope.drawCircle(Color(0xFFDDE7FF).copy(alpha = (0.55f * tw * alpha).coerceIn(0f, 1f)), st.s * scope.density * 0.6f, Offset(tmp[0], tmp[1]))
        }
        // mar raso escuro
        if (horizon < size.height) {
            scope.drawRect(
                Brush.verticalGradient(listOf(Color(0xFF0A1226), Color(0xFF040812), Color(0xFF010205)), startY = hz, endY = size.height),
                Offset(0f, hz), Size(size.width, size.height - hz), alpha = alpha
            )
            // névoa clara na linha do horizonte
            scope.drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, aurora.copy(alpha = 0.06f * alpha), Color.Transparent), startY = hz - 28f * scope.density, endY = hz + 28f * scope.density),
                Offset(0f, hz - 28f * scope.density), Size(size.width, 56f * scope.density)
            )
        }
        val starNear = (1f - (star - V3(0f, 20f, 0f)).len() / 260f).coerceIn(0f, 1f)
        // reflexo do cometa na água: coluna de brilhos tremendo
        if (t < tBoom && horizon < size.height) drawStarReflection(scope, cam, t, star, alpha, ice, aurora)
        // reflexo do personagem
        val toStar = (star - V3(0f, 20f, 0f)).norm()
        model?.draw(scope, cam, pose, V3(toStar.x, -toStar.y, toStar.z), 0.2f + 0.9f * starNear * starNear, Color(0xFFCFC0FF), alpha * 0.42f, mirror = true, time = t, sink = SINK)
        // superfície: brilhinhos, ondinhas em volta dos pés e a luz embaixo dele
        drawWater(scope, cam, t, star, alpha, ice, aurora, starNear)
        // poeira no ar
        for (m in motes) {
            val p = V3(m.p.x, m.p.y + sin(t * 0.8f + m.ph) * 3f, m.p.z)
            val z = cam.project(p, size, tmp)
            if (z < 4f) continue
            val rr = (cam.focal(size) * m.s * 0.35f / z).coerceIn(0.4f, 5f)
            val tw = 0.5f + 0.5f * sin(t * 2.2f + m.ph)
            scope.drawCircle(ice.copy(alpha = (0.35f * tw * alpha).coerceIn(0f, 1f)), rr, Offset(tmp[0], tmp[1]))
        }
        // personagem e cometa na ordem certa
        val starBehind = (star - cam.eye).dot(cam.f) > (V3(0f, 20f, 0f) - cam.eye).dot(cam.f)
        if (starBehind) drawComet(scope, cam, t, tBoom, alpha, ice, aurora)
        if (model != null) {
            legWaterline(scope, cam, t, alpha, ice, front = false)
            model.draw(scope, cam, pose, toStar, 0.22f + 1.15f * starNear * starNear, Color(0xFFD9C8FF), alpha, sink = SINK)
            legWaterline(scope, cam, t, alpha, ice, front = true)
        }
        if (!starBehind) drawComet(scope, cam, t, tBoom, alpha, ice, aurora)
        drawBars(scope, t, tBoom)
    }

    private fun drawWater(scope: DrawScope, cam: Cam, t: Float, star: V3, alpha: Float, ice: Color, aurora: Color, near: Float) {
        val size = scope.size
        // brilhinhos na água, mais fortes perto do reflexo do cometa
        for (g in glints) {
            val z = cam.project(V3(g.x, 0f, g.z), size, tmp)
            if (z < 6f) continue
            val toward = (1f - abs(g.x - star.x) / 160f).coerceIn(0f, 1f) * (if (star.y > 0f) 1f else 0f)
            val fl = max(0f, sin(t * 3.3f + g.ph * 3f))
            val a = (0.06f + 0.5f * toward) * fl * alpha
            if (a < 0.01f) continue
            val w = (cam.focal(size) * 1.6f / z).coerceIn(1f, 14f)
            scope.drawLine(ice.copy(alpha = a.coerceIn(0f, 1f)), Offset(tmp[0] - w, tmp[1]), Offset(tmp[0] + w, tmp[1]), max(1f, w * 0.18f), StrokeCap.Round)
        }
        // luz embaixo do personagem (fica mais forte com o cometa perto)
        ellipse3(scope, cam, V3(0f, 0f, 0f), 18f, Brush.radialGradient(listOf(aurora.copy(alpha = (0.10f + 0.30f * near) * alpha), ice.copy(alpha = 0.05f * alpha), Color.Transparent)))
        // ondinhas lentas em volta das pernas (a água mexe com o corpo parado)
        for (i in 0 until 3) {
            val ph = ((t * 0.32f + i / 3f) % 1f)
            val r = 5f + ph * 30f
            ring3(scope, cam, V3(0f, 0f, 0f), r, ice.copy(alpha = (1f - ph) * (1f - ph) * 0.22f * alpha), 1.1f * scope.density)
        }
    }

    /**
     * Linha da água em volta de cada perna (metade de trás antes do personagem, metade da frente depois),
     * com uma espuminha que treme: é o que faz parecer que ele está pisando dentro da água.
     */
    private fun legWaterline(scope: DrawScope, cam: Cam, t: Float, alpha: Float, ice: Color, front: Boolean) {
        val size = scope.size
        for (side in floatArrayOf(-2f, 2f)) {
            val leg = if (side < 0f) pose.rLeg else pose.lLeg
            // perna inclinada: o ponto onde ela cruza a água anda um pouco para frente/trás
            val off = kotlin.math.tan(leg) * (12f - SINK)
            val lx = cos(pose.bodyYaw) * side + sin(pose.bodyYaw) * off
            val lz = -sin(pose.bodyYaw) * side + cos(pose.bodyYaw) * off
            val toCam = V3(cam.eye.x - lx, 0f, cam.eye.z - lz).norm()
            val path = androidx.compose.ui.graphics.Path()
            var started = false
            for (i in 0..24) {
                val a = i / 24f * 6.2832f
                val rr = 3.1f + 0.25f * sin(a * 3f + t * 5f + side)
                val px = lx + cos(a) * rr
                val pz = lz + sin(a) * rr
                val isFront = (cos(a) * toCam.x + sin(a) * toCam.z) > 0f
                if (isFront != front) { started = false; continue }
                val z = cam.project(V3(px, 0f, pz), size, tmp)
                if (z < 2f) { started = false; continue }
                if (!started) { path.moveTo(tmp[0], tmp[1]); started = true } else path.lineTo(tmp[0], tmp[1])
            }
            scope.drawPath(path, ice.copy(alpha = 0.22f * alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(3.2f * scope.density, cap = StrokeCap.Round))
            scope.drawPath(path, Color.White.copy(alpha = 0.55f * alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(1.1f * scope.density, cap = StrokeCap.Round))
        }
    }

    private fun drawStarReflection(scope: DrawScope, cam: Cam, t: Float, star: V3, alpha: Float, ice: Color, aurora: Color) {
        val size = scope.size
        if (star.y <= 0f) return
        val mz = cam.project(V3(star.x, -star.y, star.z), size, tmp)
        if (mz < 2f) return
        val mx = tmp[0]; val my = tmp[1]
        val gz = cam.project(V3(star.x, 0f, star.z), size, tmp)
        if (gz < 2f) return
        val top = tmp[1]
        val w = (cam.focal(size) * 6f / mz).coerceIn(3f, size.width * 0.06f)
        val steps = 16
        for (i in 0..steps) {
            val k = i / steps.toFloat()
            val y = lerpF(top, my, k)
            val flick = 0.5f + 0.5f * sin(t * 9f + i * 1.7f)
            val ww = w * (0.6f + 0.8f * flick) * (1f - 0.4f * k)
            scope.drawLine(
                (if (i % 2 == 0) ice else aurora).copy(alpha = (0.35f * flick * (1f - k * 0.6f) * alpha).coerceIn(0f, 1f)),
                Offset(mx - ww + sin(t * 4f + i) * w * 0.3f, y), Offset(mx + ww + sin(t * 4f + i) * w * 0.3f, y),
                max(1f, w * 0.16f), StrokeCap.Round
            )
        }
    }

    /**
     * Raio de luz (difração) passando pelo centro: losango bem fino, brilho forte no meio que some
     * até as pontas, como o brilho de uma estrela de verdade numa lente.
     */
    private fun ray(scope: DrawScope, c: Offset, angle: Float, len: Float, halfW: Float, color: Color, a: Float) {
        if (len <= 0.5f || a <= 0.004f) return
        val dx = cos(angle); val dy = sin(angle)
        val nx = -dy; val ny = dx
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(c.x + dx * len, c.y + dy * len)
            //lados levemente curvos para dentro: ponta fina e afiada, base cheia no centro
            quadraticTo(c.x + dx * len * 0.12f + nx * halfW * 0.35f, c.y + dy * len * 0.12f + ny * halfW * 0.35f, c.x + nx * halfW, c.y + ny * halfW)
            quadraticTo(c.x - dx * len * 0.12f + nx * halfW * 0.35f, c.y - dy * len * 0.12f + ny * halfW * 0.35f, c.x - dx * len, c.y - dy * len)
            quadraticTo(c.x - dx * len * 0.12f - nx * halfW * 0.35f, c.y - dy * len * 0.12f - ny * halfW * 0.35f, c.x - nx * halfW, c.y - ny * halfW)
            quadraticTo(c.x + dx * len * 0.12f - nx * halfW * 0.35f, c.y + dy * len * 0.12f - ny * halfW * 0.35f, c.x + dx * len, c.y + dy * len)
            close()
        }
        scope.drawPath(
            path,
            Brush.radialGradient(
                0f to color.copy(alpha = a.coerceIn(0f, 1f)),
                0.10f to color.copy(alpha = (a * 0.85f).coerceIn(0f, 1f)),
                0.35f to color.copy(alpha = (a * 0.32f).coerceIn(0f, 1f)),
                0.7f to color.copy(alpha = (a * 0.08f).coerceIn(0f, 1f)),
                1f to Color.Transparent,
                center = c, radius = len
            ),
            blendMode = BlendMode.Plus
        )
    }

    /**
     * Cabeça da estrela cadente no estilo de um brilho de estrela fotografado: núcleo branco
     * estourado com halo macio, 2 raios longos (vertical e horizontal) e 2 na diagonal, vários raios
     * finos e curtos entre eles, e poeirinha brilhante em volta. Os raios não giram (é a lente que
     * faz o brilho, então ele fica parado na tela) e só "respiram" de leve, como uma estrela cintilando.
     */
    private fun drawStarHead(scope: DrawScope, head: Offset, r: Float, t: Float, alpha: Float, ice: Color, aurora: Color) {
        val tw = 1f + 0.06f * sin(t * 11f) + 0.04f * sin(t * 23f + 1.3f)
        // halo grande e macio (luz espalhada no ar)
        scope.drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.55f * alpha),
                0.18f to ice.copy(alpha = 0.32f * alpha),
                0.5f to aurora.copy(alpha = 0.10f * alpha),
                1f to Color.Transparent,
                center = head, radius = r * 7f
            ),
            radius = r * 7f, center = head, blendMode = BlendMode.Plus
        )
        // raios finos e curtos entre os principais (cada um com tamanho próprio)
        for (k in 0 until 16) {
            if (k % 4 == 0) continue
            val ang = (k * 22.5f) * (PI.toFloat() / 180f) + 0.04f * sin(k * 1.7f)
            val lenK = 2.6f + 2.2f * (0.5f + 0.5f * sin(k * 2.39f + 0.7f))
            val flick = 0.8f + 0.2f * sin(t * (7f + k) + k)
            ray(scope, head, ang, r * lenK * flick * tw, r * 0.055f, Color.White, 0.42f * alpha)
        }
        // raios na diagonal: médios
        for (k in 0 until 2) {
            val ang = (45f + k * 90f) * (PI.toFloat() / 180f)
            ray(scope, head, ang, r * 8.4f * tw, r * 0.38f, ice, 0.42f * alpha)
            ray(scope, head, ang, r * 7.6f * tw, r * 0.12f, Color.White, alpha)
        }
        // raios principais: vertical (o mais longo) e horizontal
        ray(scope, head, (PI / 2).toFloat(), r * 12.5f * tw, r * 0.5f, ice, 0.38f * alpha)
        ray(scope, head, (PI / 2).toFloat(), r * 11.5f * tw, r * 0.15f, Color.White, alpha)
        ray(scope, head, 0f, r * 10.5f * tw, r * 0.45f, ice, 0.34f * alpha)
        ray(scope, head, 0f, r * 9.6f * tw, r * 0.14f, Color.White, alpha)
        // poeirinha brilhante em volta da estrela
        for (k in 0 until 26) {
            val a = k * 2.399f
            val d = r * (2.4f + 7.5f * ((k * 0.618f) % 1f))
            val p = Offset(head.x + cos(a) * d, head.y + sin(a) * d * 0.92f)
            val blink = max(0f, sin(t * (3f + (k % 5)) + k * 1.3f))
            val sz = max(0.6f * scope.density, r * (0.05f + 0.07f * ((k * 0.37f) % 1f)))
            scope.drawCircle(Color.White.copy(alpha = (0.85f * blink * alpha).coerceIn(0f, 1f)), sz, p, blendMode = BlendMode.Plus)
            if (k % 6 == 0 && blink > 0.6f) {
                // algumas viram cruzinhas de luz
                val l = sz * 4.5f * blink
                ray(scope, p, 0f, l, sz * 0.5f, Color.White, 0.8f * alpha * blink)
                ray(scope, p, (PI / 2).toFloat(), l, sz * 0.5f, Color.White, 0.8f * alpha * blink)
            }
        }
        // núcleo estourado (branco puro no meio, borda levemente gelada)
        scope.drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = alpha),
                0.45f to Color.White.copy(alpha = alpha),
                0.75f to ice.copy(alpha = 0.55f * alpha),
                1f to Color.Transparent,
                center = head, radius = r * 1.7f
            ),
            radius = r * 1.7f, center = head
        )
    }

    /**
     * Estrela cadente: cabeça no estilo de brilho de estrela fotografado e rastro de meteoro de
     * verdade — miolo branco quente logo atrás da cabeça, que esfria para gelo e some, uma luz larga
     * e fraca em volta (o ar brilhando), um leve tremor de brilho ao longo dele e fagulhas que se
     * soltam, ficam para trás devagar e apagam.
     */
    private fun drawComet(scope: DrawScope, cam: Cam, t: Float, tBoom: Float, alpha: Float, ice: Color, aurora: Color) {
        if (t >= tBoom) return
        val size = scope.size
        val n = 56
        val span = 1.15f
        val pts = ArrayList<Offset>(n + 1)
        val zs = ArrayList<Float>(n + 1)
        for (i in 0..n) {
            val tt = t - span * i / n
            if (tt < SHOT1 - 0.2f) break
            val z = cam.project(starWorld(tt, tBoom), size, tmp)
            if (z < 2f) break
            val o = Offset(tmp[0], tmp[1])
            if (pts.isNotEmpty() && (o - pts.last()).getDistance() > size.maxDimension) break
            pts += o; zs += z
        }
        if (pts.isEmpty()) return
        val head = pts[0]
        val r = (cam.focal(size) * 2.6f / zs[0]).coerceIn(2.8f * scope.density, size.minDimension * 0.03f)
        if (pts.size >= 3) {
            //tremor do brilho ao longo do rastro (o meteoro queima de forma irregular)
            fun ribbon(widthK: Float, power: Double, upTo: Float = 1f, wobble: Float = 0f): androidx.compose.ui.graphics.Path {
                val last = ((pts.size - 1) * upTo).toInt().coerceAtLeast(2)
                val left = ArrayList<Offset>(last + 1)
                val right = ArrayList<Offset>(last + 1)
                for (i in 0..last) {
                    val a = pts[max(0, i - 1)]
                    val b = pts[min(last, i + 1)]
                    var dx = b.x - a.x; var dy = b.y - a.y
                    val l = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                    dx /= l; dy /= l
                    val k = i / last.toFloat()
                    val wob = 1f + wobble * sin(k * 23f - t * 17f) * k
                    //a largura cresce um pouco logo atrás da cabeça (o rastro "abre") e afina até sumir
                    val open = smoothK(k / 0.12f)
                    val w = r * widthK * (0.35f + 0.65f * open) * Math.pow((1f - k).toDouble(), power).toFloat() * wob
                    left += Offset(pts[i].x - dy * w, pts[i].y + dx * w)
                    right += Offset(pts[i].x + dy * w, pts[i].y - dx * w)
                }
                return androidx.compose.ui.graphics.Path().apply {
                    moveTo(left[0].x, left[0].y)
                    for (i in 1 until left.size) lineTo(left[i].x, left[i].y)
                    for (i in right.indices.reversed()) lineTo(right[i].x, right[i].y)
                    close()
                }
            }
            fun at(k: Float) = pts[((pts.size - 1) * k).toInt().coerceIn(0, pts.size - 1)]
            //cintilação do rastro inteiro (o meteoro queima de forma irregular)
            val shimmer = 0.88f + 0.08f * sin(t * 19f) + 0.04f * sin(t * 43f + 0.8f)
            // luz larga em volta (ar ionizado brilhando): várias camadas finas empilhadas para a
            // borda ficar macia, como um brilho desfocado, sem contorno duro
            val glowLayers = floatArrayOf(3.8f, 3.0f, 2.3f, 1.7f, 1.2f, 0.8f)
            for ((li, wk) in glowLayers.withIndex()) {
                val reach = 1f - li * 0.06f
                scope.drawPath(ribbon(wk, 0.75 + li * 0.08, upTo = reach), Brush.linearGradient(
                    0f to ice.copy(alpha = 0.075f * shimmer * alpha), 0.3f to ice.copy(alpha = 0.05f * shimmer * alpha),
                    0.6f to aurora.copy(alpha = 0.03f * alpha), 1f to Color.Transparent,
                    start = head, end = at(reach)
                ), blendMode = BlendMode.Plus)
            }
            // corpo do rastro: gelo, mais curto (também em camadas, borda macia)
            for ((li, wk) in floatArrayOf(0.9f, 0.6f, 0.38f).withIndex()) {
                val reach = 0.8f - li * 0.12f
                scope.drawPath(ribbon(wk, 1.1 + li * 0.2, upTo = reach), Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.32f * shimmer * alpha), 0.3f to ice.copy(alpha = 0.22f * shimmer * alpha), 1f to Color.Transparent,
                    start = head, end = at(reach)
                ), blendMode = BlendMode.Plus)
            }
            // miolo branco quente, curto e afiado
            scope.drawPath(ribbon(0.2f, 1.6, upTo = 0.45f), Brush.linearGradient(
                0f to Color.White.copy(alpha = alpha), 0.5f to Color.White.copy(alpha = 0.5f * alpha), 1f to Color.Transparent,
                start = head, end = at(0.45f)
            ), blendMode = BlendMode.Plus)
            // fagulhas: soltam do rastro, ficam para trás, esfriam (branco → gelo → violeta) e apagam
            for (i in 0 until 34) {
                val life = ((t * 0.9f + i * 0.0294f) % 1f)
                val born = t - life * 1.1f
                if (born < SHOT1) continue
                val pos = ((life * 0.7f + (i % 5) * 0.035f) * (pts.size - 1)).toInt().coerceIn(0, pts.size - 2)
                val a = pts[pos]
                val b = pts[pos + 1]
                var dx = b.x - a.x; var dy = b.y - a.y
                val l = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                dx /= l; dy /= l
                val side = sin(i * 2.399f) * r * (0.4f + 2.6f * life)
                val fall = life * life * r * 1.8f
                val c = Offset(a.x - dy * side, a.y + dx * side + fall)
                val heat = 1f - life
                val col = when {
                    heat > 0.66f -> Color.White
                    heat > 0.33f -> ice
                    else -> aurora
                }
                val flick = 0.6f + 0.4f * sin(t * 21f + i * 1.9f)
                val fa = (heat * heat * flick * alpha).coerceIn(0f, 1f)
                val sr = max(0.5f * scope.density, r * 0.16f * (0.4f + heat))
                // risquinho na direção do movimento (motion blur) + pontinho
                scope.drawLine(col.copy(alpha = fa * 0.7f), c, Offset(c.x + dx * sr * 5f, c.y + dy * sr * 5f), sr * 0.9f, StrokeCap.Round, blendMode = BlendMode.Plus)
                scope.drawCircle(col.copy(alpha = fa), sr, c, blendMode = BlendMode.Plus)
            }
        }
        drawStarHead(scope, head, r, t, alpha, ice, aurora)
    }

    private fun ellipse3(scope: DrawScope, cam: Cam, c: V3, radius: Float, brush: Brush) {
        val size = scope.size
        val z = cam.project(c, size, tmp)
        if (z < 2f) return
        val cx = tmp[0]; val cy = tmp[1]
        cam.project(V3(c.x + radius, 0f, c.z), size, tmp); val rx = abs(tmp[0] - cx).coerceAtLeast(abs(radius * cam.focal(size) / z))
        cam.project(V3(c.x, 0f, c.z + radius), size, tmp); val ry = abs(tmp[1] - cy).coerceAtLeast(rx * 0.15f)
        scope.drawOval(brush, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f))
    }

    private fun ring3(scope: DrawScope, cam: Cam, c: V3, radius: Float, color: Color, width: Float) {
        if (color.alpha <= 0.005f) return
        val size = scope.size
        val path = androidx.compose.ui.graphics.Path()
        var started = false
        for (i in 0..40) {
            val a = i / 40f * 6.2832f
            val z = cam.project(V3(c.x + cos(a) * radius, 0f, c.z + sin(a) * radius), size, tmp)
            if (z < 2f) { started = false; continue }
            if (!started) { path.moveTo(tmp[0], tmp[1]); started = true } else path.lineTo(tmp[0], tmp[1])
        }
        scope.drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width))
    }

    private fun drawBars(scope: DrawScope, t: Float, tBoom: Float) {
        val size = scope.size
        // faixas de cinema e corte entre os planos (piscada no preto)
        val bar = size.height * 0.085f * smoothK((t - SHOT1) / 0.6f) * (1f - smoothK((t - tBoom) / 0.3f))
        if (bar > 0f) {
            scope.drawRect(Color.Black, Offset.Zero, Size(size.width, bar))
            scope.drawRect(Color.Black, Offset(0f, size.height - bar), Size(size.width, bar))
        }
        var cut = 0f
        for (c in floatArrayOf(SHOT2, SHOT3)) cut = max(cut, 1f - smoothK(abs(t - c) / 0.14f))
        cut = max(cut, 1f - smoothK((t - SHOT1) / 0.5f))
        if (cut > 0f) scope.drawRect(Color.Black.copy(alpha = cut))
    }
}
