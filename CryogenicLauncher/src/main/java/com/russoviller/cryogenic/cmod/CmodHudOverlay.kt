package com.russoviller.cryogenic.cmod

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * API 4: widgets de HUD das skins do menu (módulos com "widget"), desenhados pelo Launcher por
 * cima do jogo com as informações que o CryoBridge lê do Minecraft: texto com {placeholders},
 * keystrokes (W A S D, cliques, CPS, espaço), armadura/mãos com durabilidade, efeitos, bússola e
 * imagem. Nada é instalado no jogo.
 *
 * Fora do modo de edição não pega toques. No modo de edição ("Editar HUD" no menu) os widgets são
 * arrastados e o tamanho muda com - e +.
 */
@SuppressLint("ViewConstructor")
internal class CmodHudOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val pixel = Paint().apply { isFilterBitmap = false }
    private val rect = RectF()
    private val bounds = LinkedHashMap<String, RectF>()
    private val invalidator = Runnable { invalidate() }

    private var dragKey: String? = null
    private var selectedKey: String? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0f
    private var startY = 0f
    private val buttons = HashMap<String, RectF>()

    init {
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        CmodSkins.onHudChanged = { removeCallbacks(invalidator); post(invalidator) }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        CmodSkins.onHudChanged = null
    }

    // ------------------------------------------------------------------ propriedades

    /** Valor de uma propriedade do widget; "$id" lê a configuração "id" do módulo. */
    private fun raw(item: CmodSkins.Item, key: String): Any? {
        val v = item.widget?.json?.opt(key) ?: return null
        if (v is String && v.startsWith("$")) return CmodSkins.setting(item, v.substring(1))
        return v
    }

    private fun color(item: CmodSkins.Item, key: String, def: Int): Int = raw(item, key)?.let { CmodSkins.parseColor(it, def) } ?: def
    private fun num(item: CmodSkins.Item, key: String, def: Float): Float = when (val v = raw(item, key)) {
        is Number -> v.toFloat()
        is String -> v.toFloatOrNull() ?: def
        else -> def
    }
    private fun bool(item: CmodSkins.Item, key: String, def: Boolean): Boolean = when (val v = raw(item, key)) {
        is Boolean -> v
        is String -> if (v.isEmpty()) def else v == "true" || v == "1"
        is Number -> v.toInt() != 0
        else -> def
    }
    private fun str(item: CmodSkins.Item, key: String, def: String): String = raw(item, key)?.toString() ?: def

    // ------------------------------------------------------------------ desenho

    override fun onDraw(canvas: Canvas) {
        bounds.clear()
        buttons.clear()
        val editing = CmodSkins.editingHud
        if (!editing && (CmodSkins.menuVisible || !CmodSkins.inWorld())) return
        val font = CmodSkins.skin?.theme?.font
        text.typeface = if (font != null) Typeface.create(font, Typeface.BOLD) else Typeface.DEFAULT_BOLD
        for (item in CmodSkins.hudItems()) {
            runCatching { drawWidget(canvas, item, editing) }
        }
        if (editing) drawEditBar(canvas)
    }

    private fun drawWidget(canvas: Canvas, item: CmodSkins.Item, editing: Boolean) {
        val w = item.widget ?: return
        val s = CmodSkins.hudScale(item) * density
        val size = measure(item, w, s)
        val x = (CmodSkins.hudX(item) * width).coerceIn(0f, (width - size.first).coerceAtLeast(0f))
        val y = (CmodSkins.hudY(item) * height).coerceIn(0f, (height - size.second).coerceAtLeast(0f))
        bounds[item.key] = RectF(x, y, x + size.first, y + size.second)
        canvas.save()
        canvas.translate(x, y)
        when (w.type) {
            "keystrokes" -> keystrokes(canvas, item, s)
            "armor" -> armor(canvas, item, s)
            "effects" -> effects(canvas, item, s, editing)
            "compass" -> compass(canvas, item, s, size.first)
            "image" -> image(canvas, item, size.first, size.second)
            else -> textBox(canvas, item, s, textOf(item, w), size.first)
        }
        canvas.restore()
        if (editing) {
            val r = bounds[item.key]!!
            stroke.pathEffect = DashPathEffect(floatArrayOf(6 * density, 4 * density), 0f)
            stroke.strokeWidth = 1.5f * density
            stroke.color = if (item.key == selectedKey) 0xFFFFFFFF.toInt() else 0x99FFFFFF.toInt()
            rect.set(r.left - 3 * density, r.top - 3 * density, r.right + 3 * density, r.bottom + 3 * density)
            canvas.drawRoundRect(rect, 6 * density, 6 * density, stroke)
            stroke.pathEffect = null
        }
    }

    private fun textOf(item: CmodSkins.Item, w: CmodSkins.Widget): String = when (w.type) {
        "cps" -> str(item, "text", "{cps} CPS")
        "fps" -> str(item, "text", "{fps} FPS")
        "coords", "coordinates" -> str(item, "text", "XYZ: {bx} {by} {bz}")
        "direction", "facing" -> str(item, "text", "{facing} ({axis})")
        "clock" -> str(item, "text", "{clock}")
        else -> str(item, "text", item.name)
    }.let { CmodSkins.format(it) }

    /** Tamanho do widget em px. */
    private fun measure(item: CmodSkins.Item, w: CmodSkins.Widget, s: Float): Pair<Float, Float> {
        return when (w.type) {
            "keystrokes" -> {
                val k = num(item, "keySize", 26f) * s
                val g = num(item, "gap", 3f) * s
                var h = k * 2 + g
                if (bool(item, "mouse", true)) h += g + k * (if (bool(item, "cps", true)) 1.15f else 0.85f)
                if (bool(item, "space", false)) h += g + k * 0.5f
                (k * 3 + g * 2) to h
            }
            "armor" -> {
                val n = armorStacks(item).size.coerceAtLeast(1)
                val icon = num(item, "iconSize", 18f) * s
                val pad = num(item, "padding", 6f) * s
                text.textSize = num(item, "textSize", 12f) * s
                if (bool(item, "horizontal", false)) (pad * 2 + n * (icon + text.measureText("1561") + pad)) to (pad * 2 + icon)
                else (pad * 2 + icon + 5 * s + text.measureText(if (str(item, "mode", "value") == "value/max") "1561/1561" else "1561")) to (pad * 2 + n * icon + (n - 1) * 3 * s)
            }
            "effects" -> {
                val n = CmodSkins.effects().size.coerceAtLeast(1)
                val icon = num(item, "iconSize", 18f) * s
                val pad = num(item, "padding", 6f) * s
                text.textSize = num(item, "textSize", 11f) * s
                (pad * 2 + icon + 6 * s + text.measureText("Regeneration III  1:23")) to (pad * 2 + n * icon + (n - 1) * 3 * s)
            }
            "compass" -> (num(item, "width", 180f) * s) to (num(item, "height", 26f) * s)
            "image" -> {
                val bmp = CmodGameAssets.modImage(item.modId, str(item, "image", ""))
                val iw = num(item, "width", 64f) * s
                iw to (if (bmp != null) iw * bmp.height / bmp.width.coerceAtLeast(1) else iw)
            }
            else -> {
                text.textSize = num(item, "textSize", 12f) * s
                val pad = num(item, "padding", 6f) * s
                val lines = textOf(item, w).split('\n')
                val tw = lines.maxOf { text.measureText(it) }
                val minW = num(item, "minWidth", 0f) * s
                (maxOf(tw, minW) + pad * 2) to (lines.size * text.fontSpacing + pad * 2 - (text.fontSpacing - text.textSize) * 0.6f)
            }
        }
    }

    private fun box(canvas: Canvas, item: CmodSkins.Item, w: Float, h: Float, s: Float) {
        val bg = color(item, "background", 0x80000000.toInt())
        if (bg ushr 24 == 0) return
        fill.color = bg
        val r = num(item, "radius", 8f).coerceAtLeast(2f) * s
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, fill)
        val border = color(item, "border", 0)
        if (border ushr 24 != 0) {
            stroke.color = border
            stroke.strokeWidth = s
            rect.inset(s / 2, s / 2)
            canvas.drawRoundRect(rect, r, r, stroke)
        }
    }

    private fun shadow(item: CmodSkins.Item, s: Float) {
        if (bool(item, "shadow", true)) text.setShadowLayer(2f * s, 0f, s * 0.8f, 0xA0000000.toInt()) else text.clearShadowLayer()
    }

    private fun textBox(canvas: Canvas, item: CmodSkins.Item, s: Float, value: String, w: Float) {
        text.textSize = num(item, "textSize", 12f) * s
        val pad = num(item, "padding", 6f) * s
        val lines = value.split('\n')
        val h = lines.size * text.fontSpacing + pad * 2 - (text.fontSpacing - text.textSize) * 0.6f
        box(canvas, item, w, h, s)
        text.color = color(item, "color", 0xFFFFFFFF.toInt())
        shadow(item, s)
        val align = str(item, "align", "left")
        text.textAlign = when (align) { "center" -> Paint.Align.CENTER; "right" -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
        val tx = when (align) { "center" -> w / 2; "right" -> w - pad; else -> pad }
        var ty = pad - text.ascent()
        val accent = color(item, "accent", 0)
        for (line in lines) {
            //"Rótulo: valor" com a cor de destaque no rótulo
            if (accent ushr 24 != 0 && line.contains(": ") && align == "left") {
                val label = line.substringBefore(": ") + ": "
                text.color = accent
                canvas.drawText(label, tx, ty, text)
                text.color = color(item, "color", 0xFFFFFFFF.toInt())
                canvas.drawText(line.substring(label.length), tx + text.measureText(label), ty, text)
            } else canvas.drawText(line, tx, ty, text)
            ty += text.fontSpacing
        }
        text.textAlign = Paint.Align.LEFT
    }

    private fun keystrokes(canvas: Canvas, item: CmodSkins.Item, s: Float) {
        val k = num(item, "keySize", 26f) * s
        val g = num(item, "gap", 3f) * s
        val r = num(item, "radius", 6f).coerceAtLeast(2f) * s
        val bg = color(item, "background", 0x80000000.toInt())
        val pressed = color(item, "pressed", 0xD9FFFFFF.toInt())
        val fg = color(item, "color", 0xFFFFFFFF.toInt())
        val fgPressed = color(item, "pressedColor", 0xFF000000.toInt())
        val labels = item.widget?.json?.optJSONObject("labels") ?: JSONObject()
        text.textSize = num(item, "textSize", 12f) * s
        text.textAlign = Paint.Align.CENTER
        shadow(item, s)
        fun key(x: Float, y: Float, w: Float, h: Float, label: String, down: Boolean, sub: String? = null) {
            fill.color = if (down) pressed else bg
            rect.set(x, y, x + w, y + h)
            canvas.drawRoundRect(rect, r, r, fill)
            text.color = if (down) fgPressed else fg
            if (down) text.clearShadowLayer() else shadow(item, s)
            if (sub == null) {
                canvas.drawText(label, x + w / 2, y + h / 2 - (text.ascent() + text.descent()) / 2, text)
            } else {
                val big = text.textSize
                canvas.drawText(label, x + w / 2, y + h * 0.42f - (text.ascent() + text.descent()) / 2, text)
                text.textSize = big * 0.62f
                canvas.drawText(sub, x + w / 2, y + h * 0.78f - (text.ascent() + text.descent()) / 2, text)
                text.textSize = big
            }
        }
        key(k + g, 0f, k, k, labels.optString("forward", "W"), CmodSkins.keyDown(0))
        key(0f, k + g, k, k, labels.optString("left", "A"), CmodSkins.keyDown(2))
        key(k + g, k + g, k, k, labels.optString("back", "S"), CmodSkins.keyDown(1))
        key((k + g) * 2, k + g, k, k, labels.optString("right", "D"), CmodSkins.keyDown(3))
        var y = (k + g) * 2
        val full = k * 3 + g * 2
        if (bool(item, "mouse", true)) {
            val cps = bool(item, "cps", true)
            val mh = k * (if (cps) 1.15f else 0.85f)
            val mw = (full - g) / 2
            key(0f, y, mw, mh, labels.optString("attack", "LMB"), CmodSkins.keyDown(7), if (cps) "${CmodSkins.stats["cps"] ?: "0"} CPS" else null)
            key(mw + g, y, mw, mh, labels.optString("use", "RMB"), CmodSkins.keyDown(8), if (cps) "${CmodSkins.stats["rcps"] ?: "0"} CPS" else null)
            y += mh + g
        }
        if (bool(item, "space", false)) {
            fill.color = if (CmodSkins.keyDown(4)) pressed else bg
            rect.set(0f, y, full, y + k * 0.5f)
            canvas.drawRoundRect(rect, r, r, fill)
            fill.color = if (CmodSkins.keyDown(4)) fgPressed else fg
            rect.set(full * 0.3f, y + k * 0.23f, full * 0.7f, y + k * 0.29f)
            canvas.drawRoundRect(rect, k * 0.03f, k * 0.03f, fill)
        }
        text.textAlign = Paint.Align.LEFT
    }

    private fun armorStacks(item: CmodSkins.Item): List<CmodSkins.StackInfo?> {
        val keys = ArrayList<String>()
        if (bool(item, "hand", true)) keys += "mh"
        if (bool(item, "offhand", false)) keys += "oh"
        keys.addAll(0, listOf("a0", "a1", "a2", "a3"))
        val list = keys.map { CmodSkins.stack(it) }
        //no modo de edição mostra exemplo
        if (CmodSkins.editingHud && list.all { it == null }) {
            return listOf("diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots", "diamond_sword")
                .map { CmodSkins.StackInfo("minecraft:$it", 1, 40, 500) }
        }
        return if (bool(item, "hideEmpty", true)) list.filterNotNull() else list
    }

    private fun durabilityColor(f: Float): Int = when {
        f > 0.6f -> 0xFF7CFC6E.toInt()
        f > 0.3f -> 0xFFFFD54A.toInt()
        else -> 0xFFFF5A4A.toInt()
    }

    private fun armor(canvas: Canvas, item: CmodSkins.Item, s: Float) {
        val stacks = armorStacks(item)
        val icon = num(item, "iconSize", 18f) * s
        val pad = num(item, "padding", 6f) * s
        val horizontal = bool(item, "horizontal", false)
        text.textSize = num(item, "textSize", 12f) * s
        val mode = str(item, "mode", "value")
        val n = stacks.size.coerceAtLeast(1)
        val w: Float
        val h: Float
        if (horizontal) {
            w = pad * 2 + n * (icon + text.measureText("1561") + pad)
            h = pad * 2 + icon
        } else {
            w = pad * 2 + icon + 5 * s + text.measureText(if (mode == "value/max") "1561/1561" else "1561")
            h = pad * 2 + n * icon + (n - 1) * 3 * s
        }
        box(canvas, item, w, h, s)
        shadow(item, s)
        val byDurability = bool(item, "colorByDurability", true)
        var x = pad
        var y = pad
        for (st in stacks) {
            if (st != null) {
                val bmp: Bitmap? = CmodGameAssets.item(st.id)
                if (bmp != null) {
                    rect.set(x, y, x + icon, y + icon)
                    canvas.drawBitmap(bmp, null, rect, pixel)
                }
                val label = when {
                    st.max > 0 && mode == "percent" -> "${(st.fraction * 100).roundToInt()}%"
                    st.max > 0 && mode == "value/max" -> "${st.durability}/${st.max}"
                    st.max > 0 && mode == "bar" -> ""
                    st.max > 0 -> st.durability.toString()
                    st.count > 1 -> st.count.toString()
                    else -> ""
                }
                text.color = if (st.max > 0 && byDurability) durabilityColor(st.fraction) else color(item, "color", 0xFFFFFFFF.toInt())
                val tx = x + icon + 5 * s
                if (mode == "bar" && st.max > 0) {
                    val bw = text.measureText("1561")
                    fill.color = 0x66000000
                    rect.set(tx, y + icon * 0.4f, tx + bw, y + icon * 0.6f)
                    canvas.drawRoundRect(rect, icon * 0.1f, icon * 0.1f, fill)
                    fill.color = durabilityColor(st.fraction)
                    rect.set(tx, y + icon * 0.4f, tx + bw * st.fraction, y + icon * 0.6f)
                    canvas.drawRoundRect(rect, icon * 0.1f, icon * 0.1f, fill)
                } else canvas.drawText(label, tx, y + icon / 2 - (text.ascent() + text.descent()) / 2, text)
            }
            if (horizontal) x += icon + text.measureText("1561") + pad else y += icon + 3 * s
        }
    }

    private fun roman(n: Int): String = arrayOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").getOrElse(n) { (n + 1).toString() }

    private fun effects(canvas: Canvas, item: CmodSkins.Item, s: Float, editing: Boolean) {
        var list = CmodSkins.effects()
        if (list.isEmpty() && editing) list = listOf(CmodSkins.EffectInfo("minecraft:speed", 1, 1700), CmodSkins.EffectInfo("minecraft:strength", 0, 640))
        if (list.isEmpty()) return
        val icon = num(item, "iconSize", 18f) * s
        val pad = num(item, "padding", 6f) * s
        text.textSize = num(item, "textSize", 11f) * s
        val w = pad * 2 + icon + 6 * s + text.measureText("Regeneration III  1:23")
        val h = pad * 2 + list.size * icon + (list.size - 1) * 3 * s
        box(canvas, item, w, h, s)
        shadow(item, s)
        var y = pad
        for (e in list) {
            CmodGameAssets.effect(e.id)?.let {
                rect.set(pad, y, pad + icon, y + icon)
                canvas.drawBitmap(it, null, rect, pixel)
            }
            text.color = color(item, "color", 0xFFFFFFFF.toInt())
            val name = CmodSkins.pretty(e.id) + " " + roman(e.amplifier)
            val ty = y + icon / 2 - (text.ascent() + text.descent()) / 2
            canvas.drawText(name, pad + icon + 6 * s, ty, text)
            text.color = color(item, "accent", 0xFFB0B8C8.toInt())
            text.textAlign = Paint.Align.RIGHT
            canvas.drawText(e.time, w - pad, ty, text)
            text.textAlign = Paint.Align.LEFT
            y += icon + 3 * s
        }
    }

    private fun compass(canvas: Canvas, item: CmodSkins.Item, s: Float, w: Float) {
        val h = num(item, "height", 26f) * s
        box(canvas, item, w, h, s)
        val yaw = CmodSkins.stats["yaw"]?.toFloatOrNull() ?: 0f
        //yaw 0 = sul (180° na bússola)
        val heading = ((yaw + 180f) % 360f + 360f) % 360f
        val span = num(item, "span", 180f)
        val pxPerDeg = w / span
        text.textSize = num(item, "textSize", 11f) * s
        text.textAlign = Paint.Align.CENTER
        shadow(item, s)
        val accent = color(item, "accent", 0xFFFF5A4A.toInt())
        val names = mapOf(0 to "N", 45 to "NE", 90 to "E", 135 to "SE", 180 to "S", 225 to "SW", 270 to "W", 315 to "NW")
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        var d = ((heading - span / 2) / 15f).toInt() * 15 - 15
        while (d <= heading + span / 2 + 15) {
            val deg = ((d % 360) + 360) % 360
            val x = w / 2 + (d - heading) * pxPerDeg
            val label = names[deg]
            if (label != null) {
                text.color = if (deg == 0) accent else color(item, "color", 0xFFFFFFFF.toInt())
                canvas.drawText(label, x, h / 2 - (text.ascent() + text.descent()) / 2, text)
            } else {
                fill.color = 0x99FFFFFF.toInt()
                canvas.drawRect(x - s / 2, h * 0.35f, x + s / 2, h * 0.65f, fill)
            }
            d += 15
        }
        canvas.restore()
        fill.color = accent
        canvas.drawRect(w / 2 - s, 0f, w / 2 + s, h * 0.22f, fill)
        text.textAlign = Paint.Align.LEFT
    }

    private fun image(canvas: Canvas, item: CmodSkins.Item, w: Float, h: Float) {
        val bmp = CmodGameAssets.modImage(item.modId, str(item, "image", "")) ?: return
        rect.set(0f, 0f, w, h)
        fill.alpha = (num(item, "alpha", 1f).coerceIn(0f, 1f) * 255).toInt()
        fill.isFilterBitmap = !bool(item, "pixelated", false)
        canvas.drawBitmap(bmp, null, rect, fill)
        fill.alpha = 255
    }

    // ------------------------------------------------------------------ edição

    private fun pill(canvas: Canvas, key: String, label: String, x: Float, y: Float, accent: Boolean): Float {
        text.textSize = 13f * density
        text.clearShadowLayer()
        val w = text.measureText(label) + 26 * density
        val h = 34 * density
        rect.set(x, y, x + w, y + h)
        fill.color = if (accent) (CmodSkins.skin?.theme?.accent ?: 0xFF4FC3FF.toInt()) else 0xE6151B26.toInt()
        canvas.drawRoundRect(rect, h / 2, h / 2, fill)
        text.color = if (accent) 0xFF0B1018.toInt() else 0xFFFFFFFF.toInt()
        text.textAlign = Paint.Align.CENTER
        canvas.drawText(label, x + w / 2, y + h / 2 - (text.ascent() + text.descent()) / 2, text)
        text.textAlign = Paint.Align.LEFT
        buttons[key] = RectF(rect)
        return w
    }

    private fun drawEditBar(canvas: Canvas) {
        fill.color = 0x33000000
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val y = 12 * density
        val gap = 8 * density
        val labels = listOf("minus" to "−", "plus" to "+", "reset" to context.getString(com.russoviller.cryogenic.R.string.cryo_hud_reset), "done" to context.getString(com.russoviller.cryogenic.R.string.cryo_hud_done))
        text.textSize = 13f * density
        val total = labels.sumOf { (text.measureText(it.second) + 26 * density).toDouble() }.toFloat() + gap * (labels.size - 1)
        var x = (width - total) / 2
        for ((k, l) in labels) x += pill(canvas, k, l, x, y, k == "done") + gap
        if (CmodSkins.hudItems().isEmpty()) {
            text.textSize = 13f * density
            text.color = 0xFFFFFFFF.toInt()
            text.textAlign = Paint.Align.CENTER
            canvas.drawText(context.getString(com.russoviller.cryogenic.R.string.cryo_hud_empty), width / 2f, height / 2f, text)
            text.textAlign = Paint.Align.LEFT
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!CmodSkins.editingHud) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                for ((k, r) in buttons) if (r.contains(event.x, event.y)) {
                    when (k) {
                        "done" -> CmodSkins.editingHud = false
                        "reset" -> CmodSkins.resetHud()
                        "minus", "plus" -> selectedItem()?.let { CmodSkins.setHudScale(it, CmodSkins.hudScale(it) + if (k == "plus") 0.1f else -0.1f) }
                    }
                    invalidate()
                    return true
                }
                dragKey = bounds.entries.lastOrNull { it.value.contains(event.x, event.y) }?.key
                dragKey?.let { key ->
                    selectedKey = key
                    val r = bounds[key]!!
                    startX = r.left
                    startY = r.top
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val key = dragKey ?: return true
                val item = CmodSkins.items.firstOrNull { it.key == key } ?: return true
                val r = bounds[key] ?: return true
                if (abs(event.x - downX) + abs(event.y - downY) < 2) return true
                val nx = (startX + event.x - downX).coerceIn(0f, (width - r.width()).coerceAtLeast(0f))
                val ny = (startY + event.y - downY).coerceIn(0f, (height - r.height()).coerceAtLeast(0f))
                CmodSkins.setHudPosition(item, nx / width, ny / height)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragKey != null) CmodSkins.commitHud()
                dragKey = null
            }
        }
        return true
    }

    private fun selectedItem(): CmodSkins.Item? = CmodSkins.items.firstOrNull { it.key == selectedKey }

    @Suppress("unused")
    private fun fmt(v: Float) = String.format(Locale.ROOT, "%.1f", v)
}
