package com.russoviller.cryogenic.cmod

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * API 4: desenha as camadas do lado cliente dos mods (CryoCanvas) por cima do jogo. Não pega
 * toques. Redesenha só quando chega um quadro novo de alguma camada.
 */
internal class CmodClientOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(3f * resources.displayMetrics.density, 0f, 1f, 0xB0000000.toInt())
    }
    private val rect = RectF()
    private val path = Path()
    private val invalidator = Runnable { invalidate() }

    init {
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        CmodClientBridge.onFrame = { removeCallbacks(invalidator); post(invalidator) }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        CmodClientBridge.onFrame = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        //atrás do menu Cryo-Mode não desenha (fica por cima de tudo)
        if (CmodSkins.menuVisible) return
        for ((key, list) in CmodClientBridge.layers) {
            if (key in CmodClientBridge.hiddenLayers) continue
            val mod = key.substringBefore('\u0000')
            for (op in list.ops) draw(canvas, op, w, h, mod)
        }
    }

    private val pixel = Paint().apply { isFilterBitmap = false }
    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val dst = RectF()

    private fun bitmap(canvas: Canvas, bmp: android.graphics.Bitmap?, cx: Float, cy: Float, bw: Float, bh: Float, rotation: Float, alpha: Float, sharp: Boolean) {
        if (bmp == null || bw <= 0f) return
        val height = if (bh > 0f) bh else bw * bmp.height / bmp.width.coerceAtLeast(1)
        if (bw > width * 4f || height > this.height * 4f) return
        val p = if (sharp) pixel else smooth
        p.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        dst.set(cx - bw / 2f, cy - height / 2f, cx + bw / 2f, cy + height / 2f)
        if (rotation != 0f) {
            canvas.save()
            canvas.rotate(rotation, cx, cy)
            canvas.drawBitmap(bmp, null, dst, p)
            canvas.restore()
        } else canvas.drawBitmap(bmp, null, dst, p)
    }

    private fun draw(canvas: Canvas, op: CmodDrawList.Op, w: Float, h: Float, mod: String) {
        when (op) {
            is CmodDrawList.Op.Line -> {
                stroke.color = op.color
                stroke.strokeWidth = op.width * density
                canvas.drawLine(op.x1 * w, op.y1 * h, op.x2 * w, op.y2 * h, stroke)
            }
            is CmodDrawList.Op.Rect -> {
                rect.set(op.x * w, op.y * h, (op.x + op.w) * w, (op.y + op.h) * h)
                val r = op.radius * density
                val p = if (op.stroke > 0f) stroke.apply { strokeWidth = op.stroke * density; color = op.color } else fill.apply { color = op.color }
                if (r > 0f) canvas.drawRoundRect(rect, r, r, p) else canvas.drawRect(rect, p)
            }
            is CmodDrawList.Op.Circle -> {
                val p = if (op.stroke > 0f) stroke.apply { strokeWidth = op.stroke * density; color = op.color } else fill.apply { color = op.color }
                canvas.drawCircle(op.x * w, op.y * h, op.radius * density, p)
            }
            is CmodDrawList.Op.Text -> {
                text.color = op.color
                text.textSize = op.size * density
                text.textAlign = when (op.align) { 1 -> Paint.Align.CENTER; 2 -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
                //y é o topo do texto; "\n" quebra a linha
                var ty = op.y * h - text.ascent()
                val lineH = text.fontSpacing
                for (line in op.text.split('\n')) {
                    canvas.drawText(line, op.x * w, ty, text)
                    ty += lineH
                }
            }
            is CmodDrawList.Op.Item -> {
                val s = op.size * density
                bitmap(canvas, CmodGameAssets.item(op.id), op.x * w + s / 2f, op.y * h + s / 2f, s, s, 0f, 1f, true)
            }
            is CmodDrawList.Op.Image -> {
                val bmp = CmodGameAssets.modImage(mod, op.name) ?: return
                val bw = op.w * density
                val bh = if (op.h > 0f) op.h * density else bw * bmp.height / bmp.width.coerceAtLeast(1)
                bitmap(canvas, bmp, op.x * w + bw / 2f, op.y * h + bh / 2f, bw, bh, 0f, 1f, false)
            }
            is CmodDrawList.Op.ImageRot -> bitmap(canvas, CmodGameAssets.modImage(mod, op.name), op.x * w, op.y * h, op.w * density, op.h * density, op.rotation, op.alpha, false)
            is CmodDrawList.Op.Dot -> {
                fill.color = op.color
                canvas.drawCircle(op.x * w, op.y * h, (op.radius * h).coerceIn(0.5f, h), fill)
            }
            is CmodDrawList.Op.WorldImage -> {
                val bmp = CmodGameAssets.modImage(mod, op.name) ?: return
                val bh = op.size * h
                bitmap(canvas, bmp, op.x * w, op.y * h, bh * bmp.width / bmp.height.coerceAtLeast(1), bh, op.rotation, op.alpha, false)
            }
            is CmodDrawList.Op.WorldItem -> {
                val s = op.size * h
                bitmap(canvas, CmodGameAssets.item(op.id), op.x * w, op.y * h, s, s, 0f, 1f, true)
            }
            is CmodDrawList.Op.Path -> {
                val pts = op.points
                if (pts.size < 4) return
                path.reset()
                path.moveTo(pts[0] * w, pts[1] * h)
                var i = 2
                while (i + 1 < pts.size) {
                    path.lineTo(pts[i] * w, pts[i + 1] * h)
                    i += 2
                }
                if (op.closed) path.close()
                stroke.color = op.color
                stroke.strokeWidth = op.width * density
                canvas.drawPath(path, stroke)
            }
        }
    }
}
