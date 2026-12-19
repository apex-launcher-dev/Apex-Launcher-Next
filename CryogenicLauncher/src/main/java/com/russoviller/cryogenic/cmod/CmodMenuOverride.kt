package com.russoviller.cryogenic.cmod

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.russoviller.cryogenic.cmod.api.CryoMenuEntry
import com.russoviller.cryogenic.cmod.api.CryoMenuHost
import com.russoviller.cryogenic.cmod.api.CryoMenuRenderer
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle
import com.russoviller.cryogenic.ui.components.CryoSpec
import com.russoviller.cryogenic.ui.components.CryoTheme

/**
 * API 4: o que os CryoMods mudaram no menu Cryo-Mode (só no processo do jogo).
 *
 * - [style]: layout (Dock, Lista, Grade, Barra), cores, cantos, rótulo e escurecimento; as cores
 *   também tingem os painéis do menu (o tema do Launcher na tela do jogo).
 * - [renderer]: menu inteiro trocado por uma View do mod.
 */
object CmodMenuOverride {
    class Styled(val owner: String, val style: CryoMenuStyle)
    class Rendered(val owner: String, val renderer: CryoMenuRenderer)

    var style by mutableStateOf<Styled?>(null)
        private set
    var renderer by mutableStateOf<Rendered?>(null)
        private set

    /** Pedido de abrir o menu (e, se não vazio, uma entrada). */
    var openRequest by mutableStateOf<String?>(null)

    /** Botões do menu na última vez que ele montou (para getMenuEntries). */
    @Volatile var entries: List<CryoMenuEntry> = emptyList()

    private var baseSpec: CryoSpec? = null

    fun setStyle(owner: String, value: CryoMenuStyle?) {
        if (value == null) {
            if (style?.owner == owner) {
                style = null
                restoreTheme()
            }
            return
        }
        style = Styled(owner, copy(value))
        applyTheme(value)
    }

    fun setRenderer(owner: String, value: CryoMenuRenderer?) {
        if (value == null) {
            if (renderer?.owner == owner) renderer = null
            return
        }
        renderer = Rendered(owner, value)
    }

    /** O mod parou: tira o que ele mudou. */
    fun clearOwner(owner: String) {
        setStyle(owner, null)
        setRenderer(owner, null)
    }

    /** Fim da partida. */
    fun reset() {
        style = null
        renderer = null
        openRequest = null
        entries = emptyList()
        restoreTheme()
    }

    private fun copy(s: CryoMenuStyle) = CryoMenuStyle().apply {
        layout = s.layout.coerceIn(CryoMenuStyle.LAYOUT_DOCK, CryoMenuStyle.LAYOUT_COLUMNS)
        accent = s.accent
        accent2 = s.accent2
        backgroundTop = s.backgroundTop
        backgroundBottom = s.backgroundBottom
        text = s.text
        cornerRadiusDp = s.cornerRadiusDp
        label = s.label?.take(24)
        scrim = s.scrim
        showLabels = s.showLabels
    }

    /** As cores do estilo viram o tema da tela do jogo (menu, painéis, HUD do Launcher). */
    private fun applyTheme(s: CryoMenuStyle) {
        if (s.accent == 0 && s.accent2 == 0 && s.backgroundTop == 0 && s.backgroundBottom == 0 && s.text == 0) {
            restoreTheme()
            return
        }
        val base = baseSpec ?: CryoTheme.spec.also { baseSpec = it }
        val ice = if (s.accent != 0) Color(s.accent) else base.ice
        val aurora = if (s.accent2 != 0) Color(s.accent2) else if (s.accent != 0) Color(s.accent) else base.aurora
        CryoTheme.spec = base.copy(
            ice = ice,
            iceSoft = if (s.accent != 0) ice.copy(alpha = 1f).let { Color(it.red * 0.8f, it.green * 0.8f, it.blue * 0.8f) } else base.iceSoft,
            aurora = aurora,
            frost = if (s.text != 0) Color(s.text) else base.frost,
            navy = if (s.backgroundTop != 0) Color(s.backgroundTop) else base.navy,
            deep = if (s.backgroundBottom != 0) Color(s.backgroundBottom) else base.deep,
            gradient = if (s.accent != 0) listOf(ice, aurora) else base.gradient
        )
    }

    private fun restoreTheme() {
        baseSpec?.let { CryoTheme.spec = it }
        baseSpec = null
    }

    // ------------------------------------------------------------------ ícones

    private val iconCache = HashMap<Int, Bitmap?>()

    fun iconBitmap(context: Context, res: Int): Bitmap? = iconCache.getOrPut(res) {
        runCatching {
            val d = ContextCompat.getDrawable(context, res) ?: return@runCatching null
            val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.setTint(android.graphics.Color.WHITE)
            d.draw(Canvas(bmp))
            bmp
        }.getOrNull()
    }

    /** Host passado para o menu do mod. */
    class Host(
        private val activity: Activity,
        private val list: List<CryoMenuEntry>,
        private val onOpen: (String) -> Unit,
        private val onClose: () -> Unit
    ) : CryoMenuHost {
        override fun getActivity(): Activity = activity
        override fun getEntries(): List<CryoMenuEntry> = list
        override fun open(entryId: String) = onOpen(entryId)
        override fun close() = onClose()
        override fun getStyle(): CryoMenuStyle = CmodMenuOverride.style?.style ?: CryoMenuStyle()
    }
}
