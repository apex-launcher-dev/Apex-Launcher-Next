package com.russoviller.cryogenic.cmod

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.api.CryoClientMenu
import com.russoviller.cryogenic.cmod.api.CryoClientMenuPage
import com.russoviller.cryogenic.cmod.api.CryoGameWindow
import com.russoviller.cryogenic.cmod.api.CryoMenuListener
import com.russoviller.cryogenic.cmod.api.CryoModPrefs
import kotlin.math.roundToInt

/**
 * API 4: menu pronto no estilo "client" (Lunar/Feather): marca no topo, lista de páginas à
 * esquerda e, em cada página, cabeçalho com ícone e linhas de controles. Tudo em Views (roda na
 * tela do jogo), cantos sempre arredondados por igual.
 */
internal class CmodClientMenu(
    private val context: Context,
    private val prefs: CryoModPrefs,
    private val guard: (() -> Unit) -> Unit,
    private val brand: String,
    private val title: String
) : CryoClientMenu {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density)
    private fun dpi(v: Float) = (v * density).roundToInt()

    private var accent = 0xFF2F8CFF.toInt()
    private var background = 0xEE0E1520.toInt()
    private var panel = 0xCC152131.toInt()
    private var textColor = 0xFFFFFFFF.toInt()
    private var radius = 14f
    private var sidebarWidth = 150

    private var listener: CryoMenuListener? = null
    private var onClose: Runnable? = null
    private var window: CryoGameWindow? = null
    private val pages = LinkedHashMap<String, Page>()
    private var selected: String? = null
    private var root: FrameLayout? = null
    private var sideList: LinearLayout? = null
    private var content: FrameLayout? = null

    // ------------------------------------------------------------------ API

    override fun setAccent(color: Int): CryoClientMenu = apply { accent = color; rebuildIfShown() }

    override fun setColors(background: Int, panel: Int, text: Int): CryoClientMenu = apply {
        this.background = background
        this.panel = panel
        this.textColor = text
        rebuildIfShown()
    }

    override fun setCornerRadius(dp: Float): CryoClientMenu = apply { radius = dp.coerceIn(4f, 40f); rebuildIfShown() }

    override fun setSidebarWidth(dp: Int): CryoClientMenu = apply { sidebarWidth = dp.coerceIn(90, 320); rebuildIfShown() }

    override fun page(id: String, title: String, subtitle: String?, icon: String?): CryoClientMenuPage =
        addPage(Page(id, title, subtitle, iconByName(icon), null))

    override fun page(id: String, title: String, subtitle: String?, icon: Bitmap?): CryoClientMenuPage =
        addPage(Page(id, title, subtitle, null, icon))

    private fun addPage(p: Page): CryoClientMenuPage {
        pages[p.id] = p
        if (selected == null) selected = p.id
        rebuildIfShown()
        return p
    }

    override fun getPage(id: String): CryoClientMenuPage? = pages[id]

    override fun select(pageId: String) {
        if (pageId !in pages) return
        selected = pageId
        refreshSide()
        showPage()
    }

    override fun setListener(listener: CryoMenuListener?): CryoClientMenu = apply { this.listener = listener }

    override fun getView(): View = root ?: build().also { root = it }

    override fun bindWindow(window: CryoGameWindow) {
        this.window = window
    }

    override fun setOnClose(action: Runnable?) {
        onClose = action
    }

    // ------------------------------------------------------------------ montagem

    private fun rebuildIfShown() {
        val r = root ?: return
        r.removeAllViews()
        fill(r)
    }

    private fun round(color: Int, r: Float = radius, strokeColor: Int = 0, strokeDp: Float = 0f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r)
        if (strokeDp > 0f) setStroke(dpi(strokeDp), strokeColor)
    }

    private fun build(): FrameLayout = FrameLayout(context).also { fill(it) }

    @SuppressLint("ClickableViewAccessibility")
    private fun fill(frame: FrameLayout) {
        frame.background = round(background, radius, withAlpha(accent, 0x55), 1f)
        frame.clipToOutline = true
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        frame.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        //barra de título: "Marca | Título" + X (arrasta a janela)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(14f), dpi(8f), dpi(8f), dpi(6f))
        }
        val brandView = TextView(context).apply {
            text = brand
            setTextColor(textColor)
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sep = TextView(context).apply {
            text = "  |  "
            setTextColor(withAlpha(textColor, 0x88))
            textSize = 17f
        }
        val titleView = TextView(context).apply {
            text = title
            setTextColor(accent)
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        bar.addView(brandView)
        if (title.isNotEmpty()) {
            bar.addView(sep)
            bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            bar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val close = ImageView(context).apply {
            setImageDrawable(icon(R.drawable.ic_close, textColor))
            setPadding(dpi(7f), dpi(7f), dpi(7f), dpi(7f))
            background = round(0x00000000, 999f)
            setOnClickListener {
                guard { onClose?.run() }
                window?.close()
            }
        }
        bar.addView(close, LinearLayout.LayoutParams(dpi(34f), dpi(34f)))
        bar.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) window?.startDrag(e)
            false
        }
        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dpi(8f), 0, dpi(8f), dpi(8f))
        }
        column.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        //lista de páginas
        val side = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(2f), dpi(6f), 0)
        }
        sideList = side
        val sideScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(side)
        }
        body.addView(sideScroll, LinearLayout.LayoutParams(dpi(sidebarWidth.toFloat()), ViewGroup.LayoutParams.MATCH_PARENT))
        //divisória
        body.addView(View(context).apply { setBackgroundColor(withAlpha(textColor, 0x22)) },
            LinearLayout.LayoutParams(dpi(1f), ViewGroup.LayoutParams.MATCH_PARENT).apply { marginEnd = dpi(8f) })

        val panelFrame = FrameLayout(context).apply {
            background = round(panel, (radius - 4f).coerceAtLeast(6f), withAlpha(textColor, 0x14), 1f)
            clipToOutline = true
        }
        content = panelFrame
        body.addView(panelFrame, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        refreshSide()
        showPage()
    }

    private fun refreshSide() {
        val side = sideList ?: return
        side.removeAllViews()
        for (p in pages.values) {
            val on = p.id == selected
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpi(10f), dpi(7f), dpi(10f), dpi(7f))
                background = if (on) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(accent, withAlpha(accent, 0xB0))).apply {
                    cornerRadius = dp((radius - 4f).coerceAtLeast(6f))
                    setStroke(dpi(1f), withAlpha(Color.WHITE, 0x55))
                } else round(0x00000000, (radius - 4f).coerceAtLeast(6f))
                setOnClickListener { select(p.id) }
            }
            val iv = ImageView(context).apply {
                val d = p.bitmap?.let { android.graphics.drawable.BitmapDrawable(context.resources, it) } ?: p.iconRes?.let { icon(it, textColor) }
                setImageDrawable(d)
            }
            row.addView(iv, LinearLayout.LayoutParams(dpi(20f), dpi(20f)).apply { marginEnd = dpi(10f) })
            row.addView(TextView(context).apply {
                text = p.title
                setTextColor(textColor)
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (on) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            side.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dpi(3f) })
        }
    }

    private fun showPage() {
        val frame = content ?: return
        frame.removeAllViews()
        val p = pages[selected] ?: return
        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
        }
        //cabeçalho da página
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpi(8f))
        }
        head.addView(ImageView(context).apply {
            setImageDrawable(p.bitmap?.let { android.graphics.drawable.BitmapDrawable(context.resources, it) } ?: p.iconRes?.let { icon(it, accent) })
        }, LinearLayout.LayoutParams(dpi(34f), dpi(34f)).apply { marginEnd = dpi(12f) })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(context).apply {
            text = p.title
            setTextColor(textColor)
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        if (!p.subtitle.isNullOrEmpty()) texts.addView(TextView(context).apply {
            text = p.subtitle
            setTextColor(withAlpha(textColor, 0xC0))
            textSize = 12.5f
        })
        head.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(head)
        col.addView(View(context).apply { setBackgroundColor(withAlpha(textColor, 0x1C)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(1f)).apply { bottomMargin = dpi(6f) })
        for (row in p.rows) {
            val v = row.create()
            (v.parent as? ViewGroup)?.removeView(v)
            col.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(3f) })
        }
        scroll.addView(col)
        frame.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        scroll.alpha = 0f
        scroll.translationX = dp(10f)
        scroll.animate().alpha(1f).translationX(0f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
    }

    // ------------------------------------------------------------------ páginas e linhas

    private inner class Page(
        val id: String,
        val title: String,
        val subtitle: String?,
        val iconRes: Int?,
        val bitmap: Bitmap?
    ) : CryoClientMenuPage {
        val rows = ArrayList<Row>()
        private val values = HashMap<String, Any?>()

        private fun add(r: Row): CryoClientMenuPage {
            rows += r
            if (selected == id) showPage()
            return this
        }

        override fun toggle(key: String, label: String, def: Boolean): CryoClientMenuPage {
            values[key] = prefs.getBoolean(key, def)
            return add(ToggleRow(this, key, label))
        }

        override fun slider(key: String, label: String, min: Float, max: Float, def: Float, suffix: String?): CryoClientMenuPage {
            values[key] = prefs.getFloat(key, def).coerceIn(min, max)
            return add(SliderRow(this, key, label, min, max, suffix.orEmpty()))
        }

        override fun choice(key: String, label: String, options: Array<String>, def: Int): CryoClientMenuPage {
            val n = options.size.coerceAtLeast(1)
            values[key] = prefs.getInt(key, def).coerceIn(0, n - 1)
            return add(ChoiceRow(this, key, label, options))
        }

        override fun button(key: String, label: String, icon: String?): CryoClientMenuPage = add(ButtonRow(key, label, iconByName(icon)))

        override fun info(text: String): CryoClientMenuPage = add(InfoRow(text))

        override fun text(title: String?, body: String): CryoClientMenuPage = add(TextRow(title, body))

        override fun custom(view: View): CryoClientMenuPage = add(CustomRow(view))

        override fun getValue(key: String): Any? = values[key]

        override fun setValue(key: String, value: Any?) {
            store(key, value, notify = false)
            rows.forEach { it.refresh() }
        }

        fun value(key: String): Any? = values[key]

        fun store(key: String, value: Any?, notify: Boolean) {
            values[key] = value
            when (value) {
                is Boolean -> prefs.putBoolean(key, value)
                is Float -> prefs.putFloat(key, value)
                is Int -> prefs.putInt(key, value)
            }
            if (notify) listener?.let { l -> guard { l.onChange(key, value) } }
        }
    }

    private abstract inner class Row {
        abstract fun create(): View
        open fun refresh() {}

        fun labelView(text: String, iconRes: Int? = null): View {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            if (iconRes != null) row.addView(ImageView(context).apply { setImageDrawable(icon(iconRes, withAlpha(textColor, 0xD0))) },
                LinearLayout.LayoutParams(dpi(16f), dpi(16f)).apply { marginEnd = dpi(8f) })
            row.addView(TextView(context).apply {
                this.text = text
                setTextColor(textColor)
                textSize = 13.5f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            return row
        }

        fun rowFrame(): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(10f), dpi(6f), dpi(8f), dpi(6f))
            background = round(withAlpha(Color.WHITE, 0x08), (radius - 6f).coerceAtLeast(6f))
            minimumHeight = dpi(36f)
        }
    }

    private inner class ToggleRow(private val page: Page, private val key: String, private val label: String) : Row() {
        private var sw: CmodSwitch? = null
        override fun create(): View {
            val row = rowFrame()
            row.addView(labelView(label), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val s = CmodSwitch(context, accent, page.value(key) as? Boolean ?: false) { on -> page.store(key, on, notify = true) }
            sw = s
            row.addView(s, LinearLayout.LayoutParams(dpi(40f), dpi(22f)))
            row.setOnClickListener { s.toggle() }
            return row
        }

        override fun refresh() {
            sw?.setChecked(page.value(key) as? Boolean ?: false, animate = true)
        }
    }

    private inner class SliderRow(
        private val page: Page, private val key: String, private val label: String,
        private val min: Float, private val max: Float, private val suffix: String
    ) : Row() {
        private var title: TextView? = null
        private var bar: CmodSlider? = null
        private fun format(v: Float): String = if (max - min >= 10f) v.roundToInt().toString() else ((v * 10f).roundToInt() / 10f).toString()

        private fun caption(v: Float): CharSequence {
            val sb = android.text.SpannableStringBuilder("$label: ")
            val start = sb.length
            sb.append(format(v)).append(suffix)
            sb.setSpan(android.text.style.ForegroundColorSpan(accent), start, sb.length, 0)
            return sb
        }

        override fun create(): View {
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(4f))
            }
            val v = page.value(key) as? Float ?: min
            val t = TextView(context).apply {
                text = caption(v)
                setTextColor(textColor)
                textSize = 13.5f
            }
            title = t
            col.addView(t)
            val s = CmodSlider(context, accent, textColor, min, max, v, { nv -> t.text = caption(nv) }) { nv -> page.store(key, nv, notify = true) }
            bar = s
            col.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(24f)))
            return col
        }

        override fun refresh() {
            val v = page.value(key) as? Float ?: return
            bar?.setValue(v)
            title?.text = caption(v)
        }
    }

    private inner class ChoiceRow(private val page: Page, private val key: String, private val label: String, private val options: Array<String>) : Row() {
        private var valueView: TextView? = null
        override fun create(): View {
            val row = rowFrame()
            row.addView(labelView("$label:"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            fun arrow(res: Int, delta: Int) = ImageView(context).apply {
                setImageDrawable(icon(res, accent))
                setPadding(dpi(4f), dpi(4f), dpi(4f), dpi(4f))
                background = round(withAlpha(Color.WHITE, 0x10), 8f, withAlpha(textColor, 0x22), 1f)
                setOnClickListener {
                    if (options.isEmpty()) return@setOnClickListener
                    val cur = page.value(key) as? Int ?: 0
                    val next = (cur + delta + options.size) % options.size
                    page.store(key, next, notify = true)
                    refresh()
                }
            }
            row.addView(arrow(R.drawable.ic_keyboard_arrow_left, -1), LinearLayout.LayoutParams(dpi(28f), dpi(28f)))
            val tv = TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(textColor)
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                background = round(withAlpha(Color.WHITE, 0x08), 8f)
                setPadding(dpi(6f), 0, dpi(6f), 0)
            }
            valueView = tv
            row.addView(tv, LinearLayout.LayoutParams(dpi(86f), dpi(28f)).apply { marginStart = dpi(4f); marginEnd = dpi(4f) })
            row.addView(arrow(R.drawable.ic_keyboard_arrow_right, 1), LinearLayout.LayoutParams(dpi(28f), dpi(28f)))
            refresh()
            return row
        }

        override fun refresh() {
            val i = page.value(key) as? Int ?: 0
            valueView?.text = options.getOrNull(i).orEmpty()
        }
    }

    private inner class ButtonRow(private val key: String, private val label: String, private val iconRes: Int?) : Row() {
        override fun create(): View = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dpi(10f), dpi(8f), dpi(10f), dpi(8f))
            background = round(withAlpha(accent, 0x30), (radius - 6f).coerceAtLeast(6f), withAlpha(accent, 0xA0), 1f)
            if (iconRes != null) addView(ImageView(context).apply { setImageDrawable(icon(iconRes, accent)) },
                LinearLayout.LayoutParams(dpi(16f), dpi(16f)).apply { marginEnd = dpi(8f) })
            addView(TextView(context).apply {
                text = label
                setTextColor(textColor)
                textSize = 13.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })
            setOnClickListener { listener?.let { l -> guard { l.onChange(key, null) } } }
        }
    }

    private inner class InfoRow(private val text: String) : Row() {
        override fun create(): View = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(10f), dpi(7f), dpi(10f), dpi(7f))
            background = round(withAlpha(accent, 0x1C), (radius - 6f).coerceAtLeast(6f), withAlpha(accent, 0x55), 1f)
            addView(ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_info_filled, accent)) },
                LinearLayout.LayoutParams(dpi(18f), dpi(18f)).apply { marginEnd = dpi(10f) })
            addView(TextView(context).apply {
                this.text = this@InfoRow.text
                setTextColor(accent)
                textSize = 12.5f
            })
        }
    }

    private inner class TextRow(private val title: String?, private val body: String) : Row() {
        override fun create(): View = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(4f), dpi(4f), dpi(4f), dpi(4f))
            if (!title.isNullOrEmpty()) addView(TextView(context).apply {
                text = title
                setTextColor(textColor)
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })
            addView(TextView(context).apply {
                text = body
                setTextColor(withAlpha(textColor, 0xD0))
                textSize = 12.5f
                setLineSpacing(0f, 1.15f)
            })
        }
    }

    private inner class CustomRow(private val view: View) : Row() {
        override fun create(): View = view
    }

    // ------------------------------------------------------------------ util

    private fun icon(res: Int, tint: Int): Drawable? = ContextCompat.getDrawable(context, res)?.mutate()?.apply {
        colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
    }

    private fun iconByName(name: String?): Int? = when (name?.lowercase()) {
        null, "" -> null
        "bolt" -> R.drawable.ic_bolt
        "shield" -> R.drawable.ic_cmenu_shield
        "music" -> R.drawable.ic_music_note
        "paw" -> R.drawable.ic_cmenu_paw
        "eye" -> R.drawable.ic_visibility_outlined
        "gear" -> R.drawable.ic_settings_filled
        "info" -> R.drawable.ic_info_outlined
        "star" -> R.drawable.ic_star_filled
        "sword" -> R.drawable.ic_cmenu_sword
        "user" -> R.drawable.ic_person_outlined
        "world" -> R.drawable.ic_public
        "palette" -> R.drawable.ic_cmenu_palette
        "keyboard" -> R.drawable.ic_keyboard_filled
        "chart" -> R.drawable.ic_cmenu_chart
        "map" -> R.drawable.ic_cmenu_map
        "cube" -> R.drawable.ic_cmenu_cube
        "heart" -> R.drawable.ic_favorite_filled
        "clock" -> R.drawable.ic_schedule_outlined
        "bell" -> R.drawable.ic_cmenu_bell
        "target" -> R.drawable.ic_cmenu_target
        else -> R.drawable.ic_extension_outlined
    }

    companion object {
        fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255) * Color.alpha(color) / 255) shl 24)
    }
}

/** Chave liga/desliga em pílula (bolinha que desliza). */
internal class CmodSwitch(context: Context, private val accent: Int, checked: Boolean, private val onChange: (Boolean) -> Unit) : View(context) {
    private var on = checked
    private var pos = if (checked) 1f else 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(2f * context.resources.displayMetrics.density, 0f, 1f, 0x60000000)
    }
    private val rect = RectF()
    private var anim: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        setOnClickListener { toggle() }
    }

    fun toggle() {
        setChecked(!on, animate = true)
        onChange(on)
    }

    fun setChecked(value: Boolean, animate: Boolean) {
        on = value
        anim?.cancel()
        val target = if (value) 1f else 0f
        if (!animate) {
            pos = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(pos, target).apply {
            duration = 160
            interpolator = DecelerateInterpolator()
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val pad = h * 0.12f
        rect.set(pad, pad, w - pad, h - pad)
        val off = 0x55FFFFFF
        track.color = blend(off, accent, pos)
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, track)
        val r = rect.height() / 2f - pad * 0.6f
        val cx = rect.left + rect.height() / 2f + (rect.width() - rect.height()) * pos
        canvas.drawCircle(cx, h / 2f, r, thumb)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).roundToInt() and 0xFF
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Barra deslizante fina com bolinha (valor contínuo). */
internal class CmodSlider(
    context: Context,
    private val accent: Int,
    private val textColor: Int,
    private val min: Float,
    private val max: Float,
    initial: Float,
    private val onMove: (Float) -> Unit,
    private val onDone: (Float) -> Unit
) : View(context) {
    private var value = initial
    private val density = context.resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 4f * context.resources.displayMetrics.density }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setValue(v: Float) {
        value = v.coerceIn(min, max)
        invalidate()
    }

    private fun fraction() = if (max > min) (value - min) / (max - min) else 0f

    override fun onDraw(canvas: Canvas) {
        val pad = 8f * density
        val y = height / 2f
        val x0 = pad
        val x1 = width - pad
        val xv = x0 + (x1 - x0) * fraction()
        trackPaint.color = CmodClientMenu.withAlpha(textColor, 0x30)
        canvas.drawLine(x0, y, x1, y, trackPaint)
        trackPaint.color = accent
        canvas.drawLine(x0, y, xv, y, trackPaint)
        thumb.color = accent
        canvas.drawCircle(xv, y, 7f * density, thumb)
        thumb.color = Color.WHITE
        canvas.drawCircle(xv, y, 3.2f * density, thumb)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pad = 8f * density
        val f = ((event.x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
        val v = min + (max - min) * f
        val snapped = if (max - min >= 10f) v.roundToInt().toFloat() else (v * 10f).roundToInt() / 10f
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                value = snapped; onMove(value); invalidate()
            }
            MotionEvent.ACTION_MOVE -> { value = snapped; onMove(value); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                value = snapped; onMove(value); invalidate(); onDone(value)
            }
        }
        return true
    }
}
