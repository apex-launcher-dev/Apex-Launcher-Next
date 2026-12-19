package com.russoviller.cryogenic.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.ui.components.CryoTheme
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.CryoSectionHeader
import com.russoviller.cryogenic.ui.components.CryoSegmentedTabs
import com.russoviller.cryogenic.ui.components.CryoSlider
import com.russoviller.cryogenic.ui.components.CryoToggleTile
import com.russoviller.cryogenic.ui.components.CryoWallpaper
import com.russoviller.cryogenic.ui.components.OwnOutlinedTextField
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGlass
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.components.cryoTile
import kotlin.math.max
import kotlin.math.roundToInt

// cores do tema escolhido no launcher
private val Ice: Color get() = CryoGlassColors.Ice
private val Frost: Color get() = CryoGlassColors.Frost
private val PanelBg: Color get() = CryoGlassColors.Deep.copy(alpha = 0.94f)
private val Line: Color get() = CryoGlassColors.Ice.copy(alpha = 0.33f)
private val OnIce: Color get() = CryoGlassColors.Deep
/** Cantos iguais em tudo (padrão do launcher). */
private val BarShape = RoundedCornerShape(26.dp)
private val PanelShape = RoundedCornerShape(26.dp)
private val DialogShape = RoundedCornerShape(28.dp)

private sealed interface HudSel {
    data class Btn(val id: String) : HudSel
    data class Stk(val id: String) : HudSel
}

private enum class HudPanel { NONE, PROPS, LAYERS, INFO, BEDROCK }

private class HudEditorState(initial: HudLayout) {
    var layout by mutableStateOf(initial)
    var saved by mutableStateOf(initial)
    var selected by mutableStateOf<HudSel?>(null)
    var panel by mutableStateOf(HudPanel.NONE)
    var grid by mutableStateOf(true)
    var panelLeft by mutableStateOf(false)
    var activeLayer by mutableStateOf(initial.layers.firstOrNull()?.id ?: "")
    val hiddenInEditor = mutableStateListOf<String>()
    private val undo = ArrayDeque<HudLayout>()
    var canUndo by mutableStateOf(false)
    // dois toques num controle abrem as propriedades
    var lastTapId: String? = null
    var lastTapTime = 0L

    val dirty: Boolean get() = layout != saved

    fun push() {
        undo.addLast(layout)
        if (undo.size > 60) undo.removeFirst()
        canUndo = true
    }

    fun edit(push: Boolean = true, f: (HudLayout) -> HudLayout) {
        val next = f(layout)
        if (next == layout) return
        if (push) push()
        layout = next
    }

    fun undo() {
        undo.removeLastOrNull()?.let { layout = it }
        canUndo = undo.isNotEmpty()
        if (selected != null && selectedButton() == null && selectedStick() == null) selected = null
    }

    fun selectedButton(): HudButton? = (selected as? HudSel.Btn)?.let { s -> layout.buttons.firstOrNull { it.id == s.id } }
    fun selectedStick(): HudStick? = (selected as? HudSel.Stk)?.let { s -> layout.sticks.firstOrNull { it.id == s.id } }

    fun updateButton(id: String, push: Boolean = true, f: (HudButton) -> HudButton) =
        edit(push) { l -> l.copy(buttons = l.buttons.map { if (it.id == id) f(it) else it }) }

    fun updateStick(id: String, push: Boolean = true, f: (HudStick) -> HudStick) =
        edit(push) { l -> l.copy(sticks = l.sticks.map { if (it.id == id) f(it) else it }) }

    fun visibleInEditor(layer: String) = layer !in hiddenInEditor
}

private fun HudStick.withFclDirs(up: List<HudAction>, down: List<HudAction>, left: List<HudAction>, right: List<HudAction>) =
    copy(dirs = listOf(right, up + right, up, up + left, left, down + left, down, down + right))

/**
 * Editor próprio dos esquemas FCL e PojaRush (cada esquema com seus termos e opções).
 */
@Composable
fun HudEditor(
    initial: HudLayout,
    inGame: Boolean,
    onSave: (HudLayout) -> Boolean,
    onExit: () -> Unit,
    backSignal: Int = 0,
    onClassicEditor: (() -> Unit)? = null
) {
    val state = remember(initial) { HudEditorState(initial) }
    val scheme = initial.scheme
    val fcl = scheme == HudScheme.FCL
    val cryo = scheme == HudScheme.CRYOGENIC
    var askExit by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<((HudAction) -> Unit)?>(null) }
    var pickerKeysOnly by remember { mutableStateOf(false) }
    var savedToast by remember { mutableStateOf(false) }
    var barHidden by remember { mutableStateOf(false) }
    var barOffset by remember { mutableStateOf<Offset?>(null) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    HideSystemBars()

    fun save(): Boolean {
        val ok = onSave(state.layout)
        if (ok) state.saved = state.layout
        savedToast = ok
        return ok
    }

    fun back() {
        when {
            picker != null -> picker = null
            state.panel != HudPanel.NONE -> state.panel = HudPanel.NONE
            state.dirty -> askExit = true
            else -> onExit()
        }
    }
    if (!inGame) androidx.activity.compose.BackHandler { back() }
    androidx.compose.runtime.LaunchedEffect(backSignal) { if (backSignal > 0) back() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(if (inGame) Modifier.background(Color(0x55000000)) else Modifier)
    ) {
        //fora do jogo: o mesmo fundo do launcher (gravado para o Liquid Glass refratar) com um véu escuro
        if (!inGame) {
            EditorBackdrop()
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
        }
        val density = LocalDensity.current.density
        val geo = remember(constraints.maxWidth, constraints.maxHeight, density) {
            HudGeometry(constraints.maxWidth, constraints.maxHeight, density)
        }
        HudEditCanvas(state, geo)

        // ------------------------------------------------ barra flutuante (2 linhas, móvel, pode ocultar)
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        // sem posição escolhida: centraliza no espaço livre ao lado do painel
        val panelPx = if (state.panel != HudPanel.NONE) 346f * density else 0f
        val freeLeft = if (state.panelLeft) panelPx else 0f
        val freeW = screenW - panelPx
        val pos = barOffset ?: Offset((freeLeft + (freeW - barSize.width) / 2f).coerceIn(0f, (screenW - barSize.width).coerceAtLeast(0f)), 6f * density)
        fun moveBar(delta: Offset) {
            val p = (barOffset ?: pos) + delta
            barOffset = Offset(
                p.x.coerceIn(0f, (screenW - barSize.width).coerceAtLeast(0f)),
                p.y.coerceIn(0f, (screenH - barSize.height).coerceAtLeast(0f))
            )
        }
        val dragModifier = Modifier.pointerInput(Unit) {
            detectDragGestures { change, drag -> change.consume(); moveBar(drag) }
        }
        Box(
            modifier = Modifier
                .zIndex(2f)
                .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                .onSizeChanged { barSize = it }
        ) {
            if (barHidden) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .cryoGlass(shape = CircleShape, cornerRadius = 25.dp, glow = true)
                        .then(dragModifier)
                        .clickable { barHidden = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_edit_outlined), stringResource(R.string.hude_show_bar), tint = Ice, modifier = Modifier.size(20.dp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .cryoGlass(shape = BarShape, cornerRadius = 26.dp, glow = false)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        ToolButton(painterResource(R.drawable.ic_add), stringResource(R.string.hude_add_button)) {
                            val id = newHudId()
                            state.edit { l ->
                                val style = l.buttons.lastOrNull()?.style?.copy(image = "", imagePressed = "") ?: when (scheme) {
                                    HudScheme.FCL -> HudStyle(name = "Default")
                                    HudScheme.CRYOGENIC -> Zl2Codec.defaultStyle
                                    HudScheme.POJARUSH -> PojarushCodec.defaultButtonStyle
                                }
                                l.copy(buttons = l.buttons + HudButton(id, "?", layer = state.activeLayer, style = style))
                            }
                            state.selected = HudSel.Btn(id)
                            state.panel = HudPanel.PROPS
                        }
                        ToolText("◎", stringResource(if (fcl) R.string.hude_add_direction else R.string.hude_add_stick)) {
                            val id = newHudId()
                            state.edit { l ->
                                l.copy(sticks = l.sticks + HudStick(id, layer = state.activeLayer, x = 0.5f, y = 0.5f,
                                    follow = if (fcl) HudStickFollow.CENTER else HudStickFollow.FIXED,
                                    doubleActs = if (cryo) emptyList() else listOf(HudAction.Key(340)),
                                    lockActs = if (cryo) listOf(HudAction.Key(341)) else emptyList()))
                            }
                            state.selected = HudSel.Stk(id)
                            state.panel = HudPanel.PROPS
                        }
                        //botões do sistema de HUD Bedrock do PojaRush (só no esquema PojaRush)
                        if (scheme == HudScheme.POJARUSH) ToolText("B", stringResource(R.string.hude_bedrock), active = state.panel == HudPanel.BEDROCK) {
                            state.panel = if (state.panel == HudPanel.BEDROCK) HudPanel.NONE else HudPanel.BEDROCK
                        }
                        ToolButton(painterResource(R.drawable.ic_cryo_layers), stringResource(if (fcl) R.string.hude_groups else R.string.hude_layers),
                            active = state.panel == HudPanel.LAYERS) {
                            state.panel = if (state.panel == HudPanel.LAYERS) HudPanel.NONE else HudPanel.LAYERS
                        }
                        ToolButton(painterResource(R.drawable.ic_edit_outlined), stringResource(R.string.hude_properties),
                            active = state.panel == HudPanel.PROPS, enabled = state.selected != null) {
                            state.panel = if (state.panel == HudPanel.PROPS) HudPanel.NONE else HudPanel.PROPS
                        }
                        ToolButton(painterResource(R.drawable.ic_copy_all_outlined), stringResource(R.string.generic_copy), enabled = state.selected != null) {
                            state.selectedButton()?.let { b ->
                                val id = newHudId()
                                state.edit { l -> l.copy(buttons = l.buttons + b.copy(id = id, raw = null, x = (b.x + 0.04f).coerceAtMost(1f), y = (b.y + 0.04f).coerceAtMost(1f))) }
                                state.selected = HudSel.Btn(id)
                            }
                            state.selectedStick()?.let { s ->
                                val id = newHudId()
                                state.edit { l -> l.copy(sticks = l.sticks + s.copy(id = id, raw = null, x = (s.x + 0.05f).coerceAtMost(1f))) }
                                state.selected = HudSel.Stk(id)
                            }
                        }
                        ToolButton(painterResource(R.drawable.ic_delete_outlined), stringResource(R.string.generic_delete), enabled = state.selected != null) {
                            when (val sel = state.selected) {
                                is HudSel.Btn -> state.edit { l -> l.copy(buttons = l.buttons.filterNot { it.id == sel.id }) }
                                is HudSel.Stk -> state.edit { l -> l.copy(sticks = l.sticks.filterNot { it.id == sel.id }) }
                                null -> {}
                            }
                            state.selected = null
                            if (state.panel == HudPanel.PROPS) state.panel = HudPanel.NONE
                        }
                        ToolButton(painterResource(R.drawable.ic_undo), stringResource(R.string.hude_undo), enabled = state.canUndo) { state.undo() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        ToolText("#", stringResource(R.string.hude_grid), active = state.grid) { state.grid = !state.grid }
                        ToolButton(painterResource(R.drawable.ic_info_outlined), stringResource(R.string.hude_info), active = state.panel == HudPanel.INFO) {
                            state.panel = if (state.panel == HudPanel.INFO) HudPanel.NONE else HudPanel.INFO
                        }
                        ToolButton(painterResource(R.drawable.ic_cryo_swap), stringResource(R.string.hude_panel_side)) { state.panelLeft = !state.panelLeft }
                        ToolButton(
                            painterResource(if (savedToast) R.drawable.ic_check else R.drawable.ic_save_filled),
                            stringResource(if (savedToast) R.string.generic_saved else R.string.generic_save),
                            active = state.dirty || savedToast
                        ) { save() }
                        ToolButton(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close)) {
                            if (state.dirty) askExit = true else onExit()
                        }
                        ToolButton(painterResource(R.drawable.ic_visibility_off_outlined), stringResource(R.string.hude_hide_bar)) {
                            barHidden = true
                            state.panel = HudPanel.NONE
                        }
                        // alça para arrastar a barra
                        Column(
                            modifier = Modifier
                                .width(70.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Ice.copy(alpha = 0.12f))
                                .border(1.dp, Ice.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
                                .then(dragModifier)
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_drag_handle), stringResource(R.string.hude_move_bar), modifier = Modifier.size(20.dp), tint = Ice)
                            Text(stringResource(R.string.hude_move_bar), fontSize = 10.sp, color = Frost, maxLines = 1, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // título do esquema
        Text(
            text = scheme.title + " · " + state.layout.name + if (state.dirty) " •" else "",
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                .cryoGlass(shape = CircleShape, cornerRadius = 16.dp, glow = false).padding(horizontal = 14.dp, vertical = 5.dp),
            color = Frost, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )

        if (state.panel != HudPanel.NONE && !barHidden) {
            Column(
                modifier = Modifier
                    .align(if (state.panelLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(8.dp)
                    .width(340.dp)
                    .fillMaxHeight()
                    .cryoGlass(shape = PanelShape, cornerRadius = 26.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val openPicker: (Boolean, (HudAction) -> Unit) -> Unit = { keysOnly, cb -> pickerKeysOnly = keysOnly; picker = cb }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (state.panel) {
                            HudPanel.PROPS -> stringResource(R.string.hude_properties)
                            HudPanel.LAYERS -> stringResource(if (fcl) R.string.hude_groups else R.string.hude_layers)
                            HudPanel.BEDROCK -> stringResource(R.string.hude_bedrock)
                            HudPanel.INFO -> stringResource(R.string.hude_info)
                            HudPanel.NONE -> ""
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Ice.copy(alpha = 0.12f))
                            .border(1.dp, Ice.copy(alpha = 0.35f), CircleShape)
                            .clickable { state.panel = HudPanel.NONE },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_close), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                when (state.panel) {
                    HudPanel.PROPS -> {
                        val b = state.selectedButton()
                        val s = state.selectedStick()
                        when {
                            b != null -> ButtonProps(state, b, scheme, geo, openPicker)
                            s != null -> StickProps(state, s, scheme, openPicker)
                            else -> Text(stringResource(R.string.hude_select_hint), color = Frost, fontSize = 13.sp)
                        }
                    }
                    HudPanel.LAYERS -> LayersPanel(state, fcl)
                    HudPanel.BEDROCK -> BedrockPanel(state)
                    HudPanel.INFO -> InfoPanel(state, onClassicEditor?.let { classic ->
                        {
                            if (!state.dirty || save()) classic()
                        }
                    })
                    HudPanel.NONE -> {}
                }
            }
        }
    }

    picker?.let { cb ->
        ActionPickerDialog(
            scheme = scheme,
            keysOnly = pickerKeysOnly,
            layers = state.layout.layers,
            onPick = { a -> cb(a); picker = null },
            onDismiss = { picker = null }
        )
    }

    if (askExit) {
        Dialog(onDismissRequest = { askExit = false }) {
            Column(
                Modifier.widthIn(max = 420.dp).cryoGlass(shape = DialogShape, cornerRadius = 28.dp, window = true).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.hude_unsaved_title), color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text(stringResource(R.string.hude_unsaved_text), color = Frost, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.russoviller.cryogenic.ui.components.CryoTonalButton(modifier = Modifier.weight(1f), onClick = { askExit = false }) { Text(stringResource(R.string.generic_cancel)) }
                    com.russoviller.cryogenic.ui.components.CryoTonalButton(modifier = Modifier.weight(1f), onClick = { askExit = false; onExit() }) { Text(stringResource(R.string.hude_discard), color = Color(0xFFFF8A80)) }
                    com.russoviller.cryogenic.ui.components.CryoButton(modifier = Modifier.weight(1f), onClick = { askExit = false; if (save()) onExit() }) { Text(stringResource(R.string.generic_save)) }
                }
            }
        }
    }

    if (savedToast) {
        //sem pop-up: o botão Salvar mostra ✓ "Salvo" por um instante
        androidx.compose.runtime.LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(1600)
            savedToast = false
        }
    }
}

// ---------------------------------------------------------------------- canvas

@Composable
private fun HudEditCanvas(state: HudEditorState, geo: HudGeometry) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val currentState by rememberUpdatedState(state)
    val handleR = 14f * geo.density
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(geo) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val st = currentState
                    val l = st.layout
                    val pos = down.position
                    // 1) alça de redimensionar do selecionado
                    var mode = 0 // 0 nada, 1 mover, 2 redimensionar
                    var targetBtn: HudButton? = null
                    var targetStk: HudStick? = null
                    val selB = st.selectedButton()
                    val selS = st.selectedStick()
                    if (selB != null) {
                        val r = geo.buttonRect(selB)
                        if ((pos - r.bottomRight).getDistance() <= handleR * 1.6f) { mode = 2; targetBtn = selB }
                    } else if (selS != null) {
                        val r = geo.stickRect(selS)
                        if ((pos - r.bottomRight).getDistance() <= handleR * 1.6f) { mode = 2; targetStk = selS }
                    }
                    if (mode == 0) {
                        targetBtn = l.buttons.lastOrNull { st.visibleInEditor(it.layer) && geo.buttonRect(it).contains(pos) }
                        if (targetBtn == null) targetStk = l.sticks.lastOrNull { st.visibleInEditor(it.layer) && geo.stickRect(it).contains(pos) }
                        mode = if (targetBtn != null || targetStk != null) 1 else 0
                        st.selected = targetBtn?.let { HudSel.Btn(it.id) } ?: targetStk?.let { HudSel.Stk(it.id) }
                    }
                    if (mode == 0) return@awaitEachGesture
                    down.consume()
                    val startRect = targetBtn?.let { geo.buttonRect(it) } ?: geo.stickRect(targetStk!!)
                    var total = Offset.Zero
                    var pushed = false
                    val step = 5f * geo.density
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            // toque sem arrastar: dois toques seguidos no mesmo controle abrem as propriedades
                            if (!pushed && mode == 1) {
                                val id = targetBtn?.id ?: targetStk?.id
                                if (id != null && id == st.lastTapId && ch.uptimeMillis - st.lastTapTime < 350L) {
                                    st.panel = HudPanel.PROPS
                                    st.lastTapId = null
                                } else {
                                    st.lastTapId = id
                                    st.lastTapTime = ch.uptimeMillis
                                }
                            }
                            break
                        }
                        total += ch.positionChange()
                        ch.consume()
                        if (!pushed && total.getDistance() < 4f * geo.density) continue
                        if (!pushed) { st.push(); pushed = true }
                        fun snap(v: Float) = if (st.grid) (v / step).roundToInt() * step else v
                        if (mode == 1) {
                            val tl = Offset(snap(startRect.left + total.x), snap(startRect.top + total.y))
                            val f = geo.fractionOf(tl, startRect.size)
                            targetBtn?.let { b -> st.updateButton(b.id, push = false) { it.copy(x = f.x, y = f.y) } }
                            targetStk?.let { s -> st.updateStick(s.id, push = false) { it.copy(x = f.x, y = f.y) } }
                        } else {
                            val minPx = 16f * geo.density
                            targetBtn?.let { b ->
                                val w = max(minPx, snap(startRect.width + total.x))
                                val h = max(minPx, snap(startRect.height + total.y))
                                val f = geo.fractionOf(startRect.topLeft, Size(w, h))
                                st.updateButton(b.id, push = false) {
                                    it.copy(
                                        width = HudSize.ofPx(w, it.width, geo.width, geo.height, geo.density),
                                        height = HudSize.ofPx(h, it.height, geo.width, geo.height, geo.density),
                                        x = f.x, y = f.y
                                    )
                                }
                            }
                            targetStk?.let { s ->
                                val d = max(total.x, total.y)
                                val size = max(minPx * 2, snap(startRect.width + d))
                                val f = geo.fractionOf(startRect.topLeft, Size(size, size))
                                st.updateStick(s.id, push = false) {
                                    it.copy(size = HudSize.ofPx(size, it.size, geo.width, geo.height, geo.density), x = f.x, y = f.y)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val st = currentState
        val l = st.layout
        if (st.grid) {
            val gs = 40f * geo.density
            var x = 0f
            while (x < size.width) { drawLine(Ice.copy(alpha = 0.08f), Offset(x, 0f), Offset(x, size.height)); x += gs }
            var y = 0f
            while (y < size.height) { drawLine(Ice.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y)); y += gs }
            drawLine(Ice.copy(alpha = 0.2f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height))
            drawLine(Ice.copy(alpha = 0.2f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        }
        for (s in l.sticks) {
            if (!st.visibleInEditor(s.layer)) continue
            val dim = if (l.layers.firstOrNull { it.id == s.layer }?.visible == false) 0.5f else 1f
            drawHudStick(s, geo.stickRect(s), HudStickVisual(), 0.9f * dim, geo.density) { HudImages.bitmap(l.scheme, it) }
        }
        for (b in l.buttons) {
            if (!st.visibleInEditor(b.layer)) continue
            val dim = if (l.layers.firstOrNull { it.id == b.layer }?.visible == false) 0.5f else 1f
            drawHudButton(b, geo.buttonRect(b), false, 0.9f * dim, geo.density, measurer) { HudImages.bitmap(l.scheme, it) }
        }
        val selRect: Rect? = st.selectedButton()?.let { geo.buttonRect(it) } ?: st.selectedStick()?.let { geo.stickRect(it) }
        if (selRect != null) {
            drawRect(
                Ice, selRect.topLeft - Offset(3f, 3f), Size(selRect.width + 6f, selRect.height + 6f),
                style = Stroke(2f * geo.density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            )
            drawCircle(Ice, handleR * 0.7f, selRect.bottomRight)
            drawCircle(OnIce, handleR * 0.35f, selRect.bottomRight)
        }
    }
}

// ---------------------------------------------------------------------- barra

@Composable
private fun ToolButton(
    painter: androidx.compose.ui.graphics.painter.Painter,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    ToolCell(label, active, enabled, onClick) {
        Icon(painter, contentDescription = label, modifier = Modifier.size(19.dp), tint = if (active) OnIce else Ice)
    }
}

@Composable
private fun ToolText(glyph: String, label: String, active: Boolean = false, onClick: () -> Unit) {
    ToolCell(label, active, true, onClick) {
        Text(glyph, fontSize = 16.sp, color = if (active) OnIce else Ice, fontWeight = FontWeight.Black)
    }
}

/** Botão da barra no estilo do launcher: bolinha de vidro com o ícone e o nome embaixo. */
@Composable
private fun ToolCell(label: String, active: Boolean, enabled: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 3.dp)
            .widthIn(min = 54.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.35f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .then(
                    if (active) Modifier.cryoBackground(cryoGradient())
                    else Modifier.background(Ice.copy(alpha = 0.12f)).border(1.dp, Ice.copy(alpha = 0.28f), CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) { icon() }
        Text(label, fontSize = 10.sp, color = Color.White, fontWeight = if (active) FontWeight.Black else FontWeight.Bold, maxLines = 1)
    }
}

// ---------------------------------------------------------------------- componentes do painel (visual do launcher)

@Composable
private fun Section(title: String) {
    CryoSectionHeader(text = title, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun TextRow(label: String, value: String, singleLine: Boolean = true, onChange: (String) -> Unit) {
    OwnOutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label, fontSize = 12.sp) },
        singleLine = singleLine, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White, fontWeight = FontWeight.Bold)
    )
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, onChange: (Float) -> Unit) {
    Column(
        Modifier.fillMaxWidth().cryoTile().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                format(value), color = OnIce, fontSize = 11.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clip(CircleShape).cryoBackground(cryoGradient()).padding(horizontal = 9.dp, vertical = 2.dp)
            )
        }
        CryoSlider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, compact = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    CryoToggleTile(iconRes = null, title = label, checked = value, onCheckedChange = onChange, subtitle = hint, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun <T> ChoiceRow(label: String?, options: List<Pair<T, String>>, value: T, onChange: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (options.size <= 3) {
            CryoSegmentedTabs(
                titles = options.map { it.second },
                selected = options.indexOfFirst { it.first == value }.coerceAtLeast(0),
                onSelect = { i -> onChange(options[i].first) }
            )
        } else {
            //muitas opções (camadas): pílulas que rolam para o lado
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { (v, text) ->
                    val sel = v == value
                    Text(
                        text, maxLines = 1,
                        color = if (sel) OnIce else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape)
                            .then(if (sel) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Ice.copy(alpha = 0.10f)).border(1.dp, Ice.copy(alpha = 0.3f), CircleShape))
                            .clickable { onChange(v) }.padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun actionLabel(a: HudAction, layers: List<HudLayer>, fcl: Boolean): String = when (a) {
    is HudAction.Key -> HudKeys.label(a.glfw)
    is HudAction.Mouse -> HudKeys.mouseLabel(a.button)
    is HudAction.Scroll -> (if (a.up) "⇞ " else "⇟ ") + stringResource(R.string.hude_act_scroll) + if (a.repeat) " ∞" else ""
    HudAction.Keyboard -> "⌨ " + stringResource(R.string.hude_act_keyboard)
    HudAction.Menu -> "☰ " + stringResource(R.string.hude_act_menu)
    HudAction.MouseMode -> "🖱 " + stringResource(if (fcl) R.string.hude_act_mouse_mode else R.string.hude_act_special_mouse)
    HudAction.HideHud -> "◌ " + stringResource(R.string.hude_act_hide_hud)
    is HudAction.Text -> "“" + a.text.take(14) + "”"
    is HudAction.Layer -> (when (a.mode) { 1 -> "＋"; 2 -> "－"; else -> "⇄" }) + " " + a.ids.joinToString { id -> layers.firstOrNull { it.id == id }?.name ?: id }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsRow(
    label: String,
    acts: List<HudAction>,
    layers: List<HudLayer>,
    fcl: Boolean,
    keysOnly: Boolean = false,
    openPicker: (Boolean, (HudAction) -> Unit) -> Unit,
    onChange: (List<HudAction>) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().cryoTile().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            acts.forEachIndexed { i, a ->
                Row(
                    Modifier.clip(CircleShape).background(Ice.copy(alpha = 0.16f)).border(1.dp, Ice.copy(alpha = 0.35f), CircleShape)
                        .clickable { onChange(acts.filterIndexed { j, _ -> j != i }) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(actionLabel(a, layers, fcl), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("  ✕", color = Frost.copy(alpha = 0.6f), fontSize = 10.sp)
                }
            }
            Text(
                "＋", color = OnIce, fontWeight = FontWeight.Black, fontSize = 13.sp,
                modifier = Modifier.clip(CircleShape).cryoBackground(cryoGradient())
                    .clickable { openPicker(keysOnly) { a -> if (a !in acts) onChange(acts + a) } }
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }
    }
}

private val palette = listOf(
    0xFFFFFFFF, 0xFFCFD8DC, 0xFF888888, 0xFF444444, 0xFF000000, 0xFF7FD8FF, 0xFF2196F3, 0xFF3F51B5,
    0xFF9C27B0, 0xFFE91E63, 0xFFF44336, 0xFFFF9800, 0xFFFFEB3B, 0xFF8BC34A, 0xFF4CAF50, 0xFF009688
).map { it.toInt() }

@Composable
private fun ColorRow(label: String, value: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().cryoTile().clickable { open = true }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(String.format("#%08X", value), color = Frost.copy(alpha = 0.6f), fontSize = 10.sp)
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF666666), Color(0xFFBBBBBB))))
                .background(Color(value)).border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
        )
    }
    if (open) ColorDialog(value, onDismiss = { open = false }) { onChange(it); open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var rgb by remember { mutableStateOf(initial or 0xFF000000.toInt()) }
    var alpha by remember { mutableStateOf(((initial ushr 24) and 0xFF) / 255f) }
    var hex by remember { mutableStateOf(String.format("%08X", initial)) }
    fun current() = ((alpha * 255).roundToInt().coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 380.dp).cryoGlass(shape = DialogShape, cornerRadius = 28.dp, window = true).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF555555), Color(0xFFAAAAAA)))).background(Color(current())))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                palette.forEach { c ->
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                        .border(if ((rgb and 0xFFFFFF) == (c and 0xFFFFFF)) 3.dp else 1.dp, if ((rgb and 0xFFFFFF) == (c and 0xFFFFFF)) Ice else Line, CircleShape)
                        .clickable { rgb = c; hex = String.format("%08X", current()) })
                }
            }
            SliderRow(stringResource(R.string.hude_opacity), alpha, 0f..1f, { "${(it * 100).roundToInt()}%" }) {
                alpha = it; hex = String.format("%08X", current())
            }
            OwnOutlinedTextField(
                value = hex, singleLine = true, label = { Text("ARGB") }, shape = RoundedCornerShape(18.dp),
                onValueChange = { t ->
                    hex = t.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(8)
                    hex.toLongOrNull(16)?.let { v ->
                        val full = if (hex.length <= 6) (0xFF000000L or v) else v
                        rgb = (full.toInt() or 0xFF000000.toInt()); alpha = ((full ushr 24) and 0xFF) / 255f
                    }
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.russoviller.cryogenic.ui.components.CryoTonalButton(modifier = Modifier.weight(1f), onClick = onDismiss) { Text(stringResource(R.string.generic_cancel)) }
                com.russoviller.cryogenic.ui.components.CryoButton(modifier = Modifier.weight(1f), onClick = { onPick(current()) }) { Text(stringResource(R.string.generic_confirm)) }
            }
        }
    }
}

// ---------------------------------------------------------------------- painéis

@Composable
private fun visibilityOptions() = listOf(
    HudVisibility.ALWAYS to stringResource(R.string.hude_vis_always),
    HudVisibility.IN_GAME to stringResource(R.string.hude_vis_game),
    HudVisibility.IN_MENU to stringResource(R.string.hude_vis_menu)
)

@Composable
private fun LayerChoice(state: HudEditorState, fcl: Boolean, value: String, onChange: (String) -> Unit) {
    val layers = state.layout.layers
    if (layers.isEmpty()) return
    ChoiceRow(
        stringResource(if (fcl) R.string.hude_group else R.string.hude_layer),
        layers.map { it.id to it.name }, value.takeIf { v -> layers.any { it.id == v } } ?: layers.first().id, onChange
    )
}

@Composable
private fun SizeRows(label: String, size: HudSize, geo: HudGeometry, fcl: Boolean, onChange: (HudSize) -> Unit) {
    ChoiceRow(
        label,
        listOf(true to stringResource(if (fcl) R.string.hude_size_absolute else R.string.hude_size_dp), false to stringResource(R.string.hude_size_percent)),
        size.dp != null
    ) { dp ->
        val px = size.px(geo.width, geo.height, geo.density)
        onChange(if (dp) size.copy(dp = (px / geo.density).roundToInt().toFloat()) else size.copy(dp = null, fraction = (px / (if (size.ofWidth) geo.width else geo.height)).coerceIn(0.01f, 1f)))
    }
    if (size.dp != null) {
        SliderRow(label + " (dp)", size.dp, 10f..400f, { "${it.roundToInt()} dp" }) { onChange(size.copy(dp = it.roundToInt().toFloat())) }
    } else {
        SliderRow(label + " (%)", size.fraction * 100f, 1f..100f, { String.format("%.1f%%", it) }) {
            onChange(size.copy(fraction = (it * 10).roundToInt() / 1000f))
        }
        ChoiceRow(null, listOf(false to stringResource(R.string.hude_ref_height), true to stringResource(R.string.hude_ref_width)), size.ofWidth) {
            onChange(size.copy(ofWidth = it))
        }
    }
}

@Composable
private fun TriggerBox(
    title: String,
    t: HudTrigger,
    state: HudEditorState,
    fcl: Boolean,
    showKeep: Boolean,
    showRepeat: Boolean,
    openPicker: (Boolean, (HudAction) -> Unit) -> Unit,
    onChange: (HudTrigger) -> Unit
) {
    ActionsRow(title, t.acts, state.layout.layers, fcl, openPicker = openPicker) { onChange(t.copy(acts = it)) }
    if (showKeep) SwitchRow(stringResource(if (fcl) R.string.hude_fcl_auto_keep else R.string.hude_keep), t.keep,
        stringResource(R.string.hude_keep_hint)) { onChange(t.copy(keep = it)) }
    if (showRepeat) SwitchRow(stringResource(if (fcl) R.string.hude_fcl_auto_click else R.string.hude_spam), t.repeat,
        stringResource(R.string.hude_repeat_hint)) { onChange(t.copy(repeat = it)) }
}

@Composable
private fun ColumnScope.ButtonProps(
    state: HudEditorState,
    b: HudButton,
    scheme: HudScheme,
    geo: HudGeometry,
    openPicker: (Boolean, (HudAction) -> Unit) -> Unit
) {
    val fcl = scheme == HudScheme.FCL
    fun upd(push: Boolean = true, f: (HudButton) -> HudButton) = state.updateButton(b.id, push, f)
    Text(stringResource(R.string.hude_button), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
    TextRow(stringResource(R.string.hude_text), b.text) { v -> upd(false) { it.copy(text = v) } }
    LayerChoice(state, fcl, b.layer) { v -> upd { it.copy(layer = v) } }
    ChoiceRow(stringResource(R.string.hude_visibility), visibilityOptions(), b.visibility) { v -> upd { it.copy(visibility = v) } }

    Section(stringResource(R.string.hude_size_position))
    SizeRows(stringResource(R.string.hude_width), b.width, geo, fcl) { v -> upd { it.copy(width = v) } }
    SizeRows(stringResource(R.string.hude_height), b.height, geo, fcl) { v -> upd { it.copy(height = v) } }
    SliderRow("X", b.x * 100f, 0f..100f, { String.format("%.1f%%", it) }) { v -> upd(false) { it.copy(x = (v * 10).roundToInt() / 1000f) } }
    SliderRow("Y", b.y * 100f, 0f..100f, { String.format("%.1f%%", it) }) { v -> upd(false) { it.copy(y = (v * 10).roundToInt() / 1000f) } }

    when (scheme) {
        HudScheme.FCL -> {
            Section(stringResource(R.string.hude_events))
            TriggerBox(stringResource(R.string.hude_fcl_press), b.press, state, true, true, true, openPicker) { v -> upd { it.copy(press = v) } }
            TriggerBox(stringResource(R.string.hude_fcl_long), b.long, state, true, true, true, openPicker) { v -> upd { it.copy(long = v) } }
            TriggerBox(stringResource(R.string.hude_fcl_click), b.tap, state, true, true, false, openPicker) { v -> upd { it.copy(tap = v) } }
            TriggerBox(stringResource(R.string.hude_fcl_double), b.double, state, true, true, false, openPicker) { v -> upd { it.copy(double = v) } }
            Section(stringResource(R.string.hude_options))
            SwitchRow(stringResource(R.string.hude_fcl_pointer_follow), b.look, stringResource(R.string.hude_look_hint)) { v -> upd { it.copy(look = v) } }
            SwitchRow(stringResource(R.string.hude_fcl_movable), b.movable, stringResource(R.string.hude_movable_hint)) { v -> upd { it.copy(movable = v) } }
            SwitchRow(stringResource(R.string.hude_swipe), b.swipe, stringResource(R.string.hude_swipe_hint)) { v -> upd { it.copy(swipe = v) } }
        }
        HudScheme.POJARUSH -> {
            Section(stringResource(R.string.hude_actions))
            TriggerBox(stringResource(R.string.hude_pr_press), b.press, state, false, false, true, openPicker) { v -> upd { it.copy(press = v) } }
            if (b.press.repeat) SliderRow(stringResource(R.string.hude_spam_cps), b.repeatCps, 1f..40f, { "${it.roundToInt()}/s" }) { v ->
                upd(false) { it.copy(repeatCps = v.roundToInt().toFloat()) }
            }
            ActionsRow(stringResource(R.string.hude_pr_tap), b.tap.acts, state.layout.layers, false, openPicker = openPicker) { v -> upd { it.copy(tap = it.tap.copy(acts = v)) } }
            ActionsRow(stringResource(R.string.hude_pr_toggle), b.toggle.acts, state.layout.layers, false, openPicker = openPicker) { v ->
                upd { it.copy(toggle = HudTrigger(v, keep = true)) }
            }
            Section(stringResource(R.string.hude_options))
            SwitchRow(stringResource(R.string.hude_swipe), b.swipe, stringResource(R.string.hude_swipe_hint)) { v -> upd { it.copy(swipe = v) } }
            SwitchRow(stringResource(R.string.hude_pr_penetrable), b.look, stringResource(R.string.hude_look_hint)) { v -> upd { it.copy(look = v) } }
            SwitchRow(stringResource(R.string.hude_pr_interactive), b.interactive, stringResource(R.string.hude_interactive_hint)) { v -> upd { it.copy(interactive = v) } }
        }
        HudScheme.CRYOGENIC -> {
            Section(stringResource(R.string.hude_actions))
            ActionsRow(stringResource(R.string.hude_cryo_events), b.press.acts, state.layout.layers, false, openPicker = openPicker) { v ->
                upd { it.copy(press = it.press.copy(acts = v)) }
            }
            Section(stringResource(R.string.hude_options))
            SwitchRow(stringResource(R.string.hude_cryo_toggleable), b.press.keep, stringResource(R.string.hude_keep_hint)) { v -> upd { it.copy(press = it.press.copy(keep = v)) } }
            SwitchRow(stringResource(R.string.hude_swipe), b.swipe, stringResource(R.string.hude_swipe_hint)) { v -> upd { it.copy(swipe = v) } }
            SwitchRow(stringResource(R.string.hude_pr_penetrable), b.look, stringResource(R.string.hude_look_hint)) { v -> upd { it.copy(look = v) } }
        }
    }

    Section(stringResource(R.string.hude_image))
    ImageRow(stringResource(R.string.hude_image), scheme, b.style.image) { v -> upd { it.copy(style = it.style.copy(image = v)) } }
    if (b.style.image.isNotEmpty()) ImageRow(stringResource(R.string.hude_image_pressed), scheme, b.style.imagePressed) { v ->
        upd { it.copy(style = it.style.copy(imagePressed = v)) }
    }

    Section(stringResource(R.string.hude_style))
    if (fcl) TextRow(stringResource(R.string.hude_style_name), b.style.name) { v -> upd(false) { it.copy(style = it.style.copy(name = v)) } }
    StyleRows(b.style, scheme, stick = false) { v -> upd { it.copy(style = v) } }
}

@Composable
private fun StyleRows(st: HudStyle, scheme: HudScheme, stick: Boolean, onChange: (HudStyle) -> Unit) {
    val fcl = scheme == HudScheme.FCL
    val cryo = scheme == HudScheme.CRYOGENIC
    ColorRow(stringResource(R.string.hude_color_fill), st.fill) { onChange(st.copy(fill = it)) }
    ColorRow(stringResource(R.string.hude_color_fill_pressed), st.fillPressed) { onChange(st.copy(fillPressed = it)) }
    ColorRow(stringResource(R.string.hude_color_stroke), st.stroke) {
        onChange(if (fcl || cryo) st.copy(stroke = it) else st.copy(stroke = it, strokePressed = it))
    }
    if ((fcl || cryo) && !stick) ColorRow(stringResource(R.string.hude_color_stroke_pressed), st.strokePressed) { onChange(st.copy(strokePressed = it)) }
    if (!stick) {
        ColorRow(stringResource(R.string.hude_color_text), st.text) { onChange(st.copy(text = it)) }
        ColorRow(stringResource(R.string.hude_color_text_pressed), st.textPressed) { onChange(st.copy(textPressed = it)) }
        SliderRow(stringResource(R.string.hude_text_size), st.textSp, if (cryo) 2f..30f else 6f..40f, { "${it.roundToInt()} sp" }) {
            onChange(st.copy(textSp = it.roundToInt().toFloat()))
        }
    }
    if (cryo) {
        SliderRow(stringResource(R.string.hude_stroke_width), st.strokeDp, 0f..20f, { "${it.roundToInt()} dp" }) {
            onChange(st.copy(strokeDp = it.roundToInt().toFloat()))
        }
        SliderRow(stringResource(R.string.hude_corner_radius), (st.radiusPercent ?: 0f), 0f..50f, { "${it.roundToInt()}%" }) {
            onChange(st.copy(radiusPercent = it.roundToInt().toFloat()))
        }
    } else {
        SliderRow(stringResource(R.string.hude_stroke_width), st.strokeDp, 0f..10f, { String.format("%.1f dp", it) }) {
            onChange(st.copy(strokeDp = (it * 10).roundToInt() / 10f))
        }
        if (!stick) {
            SliderRow(stringResource(R.string.hude_corner_radius), st.radiusDp.coerceAtMost(100f), 0f..100f, { if (it >= 100f) "○" else "${it.roundToInt()} dp" }) {
                onChange(st.copy(radiusDp = if (it >= 99.5f) 500f else it.roundToInt().toFloat()))
            }
        }
    }
    if (!fcl) SliderRow(stringResource(R.string.hude_opacity), st.opacity, 0f..1f, { "${(it * 100).roundToInt()}%" }) {
        onChange(st.copy(opacity = (it * 100).roundToInt() / 100f))
    }
}

@Composable
private fun ColumnScope.StickProps(
    state: HudEditorState,
    s: HudStick,
    scheme: HudScheme,
    openPicker: (Boolean, (HudAction) -> Unit) -> Unit
) {
    val fcl = scheme == HudScheme.FCL
    val cryo = scheme == HudScheme.CRYOGENIC
    fun upd(push: Boolean = true, f: (HudStick) -> HudStick) = state.updateStick(s.id, push, f)
    val layers = state.layout.layers
    Text(stringResource(if (fcl) R.string.hude_direction else R.string.hude_stick), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
    LayerChoice(state, fcl, s.layer) { v -> upd { it.copy(layer = v) } }
    ChoiceRow(stringResource(R.string.hude_visibility), visibilityOptions(), s.visibility) { v -> upd { it.copy(visibility = v) } }
    Section(stringResource(R.string.hude_size_position))
    SliderRow(stringResource(R.string.hude_size) + " (%)", (if (s.size.dp == null) s.size.fraction else 0.45f) * 100f, if (cryo) 20f..100f else 10f..100f, { String.format("%.1f%%", it) }) { v ->
        upd(false) { it.copy(size = HudSize(null, (v * 10).roundToInt() / 1000f, it.size.ofWidth)) }
    }
    SliderRow("X", s.x * 100f, 0f..100f, { String.format("%.1f%%", it) }) { v -> upd(false) { it.copy(x = (v * 10).roundToInt() / 1000f) } }
    SliderRow("Y", s.y * 100f, 0f..100f, { String.format("%.1f%%", it) }) { v -> upd(false) { it.copy(y = (v * 10).roundToInt() / 1000f) } }

    if (fcl) {
        ChoiceRow(stringResource(R.string.hude_fcl_style_type),
            listOf(HudStickMode.ROCKER to stringResource(R.string.hude_fcl_rocker), HudStickMode.DPAD to stringResource(R.string.hude_fcl_buttons)), s.mode
        ) { v -> upd { it.copy(mode = v) } }
        Section(stringResource(R.string.hude_keys))
        val up = s.dirs[2]; val down = s.dirs[6]; val left = s.dirs[4]; val right = s.dirs[0]
        ActionsRow(stringResource(R.string.hude_dir_up), up, layers, true, keysOnly = true, openPicker = openPicker) { v -> upd { it.withFclDirs(v, down, left, right) } }
        ActionsRow(stringResource(R.string.hude_dir_down), down, layers, true, keysOnly = true, openPicker = openPicker) { v -> upd { it.withFclDirs(up, v, left, right) } }
        ActionsRow(stringResource(R.string.hude_dir_left), left, layers, true, keysOnly = true, openPicker = openPicker) { v -> upd { it.withFclDirs(up, down, v, right) } }
        ActionsRow(stringResource(R.string.hude_dir_right), right, layers, true, keysOnly = true, openPicker = openPicker) { v -> upd { it.withFclDirs(up, down, left, v) } }
        Section(stringResource(R.string.hude_options))
        ChoiceRow(stringResource(R.string.hude_fcl_follow),
            listOf(
                HudStickFollow.FIXED to stringResource(R.string.hude_fcl_follow_fixed),
                HudStickFollow.CENTER to stringResource(R.string.hude_fcl_follow_center),
                HudStickFollow.FOLLOW to stringResource(R.string.hude_fcl_follow_free)
            ), s.follow
        ) { v -> upd { it.copy(follow = v) } }
        SwitchRow(stringResource(R.string.hude_fcl_sneak), s.doubleActs.isNotEmpty(), stringResource(R.string.hude_fcl_sneak_hint)) { v ->
            upd { it.copy(doubleActs = if (v) listOf(HudAction.Key(340)) else emptyList(), doubleKeep = true) }
        }
        if (s.doubleActs.isNotEmpty()) ActionsRow(stringResource(R.string.hude_fcl_sneak_key), s.doubleActs.take(1), layers, true, keysOnly = true,
            openPicker = openPicker) { v -> upd { it.copy(doubleActs = v.takeLast(1)) } }
    } else {
        Section(stringResource(R.string.hude_directions))
        val names = listOf(R.string.hude_dir_e, R.string.hude_dir_ne, R.string.hude_dir_n, R.string.hude_dir_nw,
            R.string.hude_dir_w, R.string.hude_dir_sw, R.string.hude_dir_s, R.string.hude_dir_se)
        names.forEachIndexed { i, res ->
            ActionsRow(stringResource(res), s.dirs[i], layers, false, openPicker = openPicker) { v ->
                upd { it.copy(dirs = it.dirs.mapIndexed { j, d -> if (j == i) v else d }) }
            }
        }
        Section(stringResource(R.string.hude_options))
        if (!cryo) {
            ActionsRow(stringResource(R.string.hude_pr_double_tap), s.doubleActs, layers, false, openPicker = openPicker) { v -> upd { it.copy(doubleActs = v, doubleKeep = true) } }
            SwitchRow(stringResource(R.string.hude_pr_auto_run), s.autoRun, stringResource(R.string.hude_pr_auto_run_hint)) { v -> upd { it.copy(autoRun = v) } }
        }
    }
    SliderRow(stringResource(R.string.hude_dead_zone), s.deadZone * 100f, 0f..90f, { "${it.roundToInt()}%" }) { v -> upd(false) { it.copy(deadZone = v.roundToInt() / 100f) } }
    SwitchRow(stringResource(R.string.hude_can_lock), s.canLock, stringResource(R.string.hude_can_lock_hint)) { v -> upd { it.copy(canLock = v) } }
    if (s.canLock) {
        SliderRow(stringResource(R.string.hude_lock_threshold), s.lockThreshold * 100f, 0f..100f, { "${it.roundToInt()}%" }) { v ->
            upd(false) { it.copy(lockThreshold = v.roundToInt() / 100f) }
        }
        if (!fcl) ActionsRow(stringResource(R.string.hude_pr_lock_actions), s.lockActs, layers, false, openPicker = openPicker) { v -> upd { it.copy(lockActs = v) } }
    }
    if (cryo) return
    if (s.mode == HudStickMode.ROCKER) {
        Section(stringResource(R.string.hude_image))
        ImageRow(stringResource(R.string.hude_image_stick_bg), scheme, s.style.image) { v -> upd { it.copy(style = it.style.copy(image = v)) } }
        ImageRow(stringResource(R.string.hude_image_stick_knob), scheme, s.style.imagePressed) { v -> upd { it.copy(style = it.style.copy(imagePressed = v)) } }
    }
    Section(stringResource(R.string.hude_style))
    if (fcl) TextRow(stringResource(R.string.hude_style_name), s.style.name) { v -> upd(false) { it.copy(style = it.style.copy(name = v)) } }
    StyleRows(s.style, scheme, stick = true) { v -> upd { it.copy(style = v) } }
    if (s.mode == HudStickMode.ROCKER) {
        ColorRow(stringResource(R.string.hude_color_knob), s.style.knobFill) { v -> upd { it.copy(style = it.style.copy(knobFill = v)) } }
        ColorRow(stringResource(R.string.hude_color_knob_stroke), s.style.knobStroke) { v -> upd { it.copy(style = it.style.copy(knobStroke = v)) } }
        SliderRow(stringResource(R.string.hude_knob_size), s.style.knobRatio * 100f, 10f..90f, { "${it.roundToInt()}%" }) { v ->
            upd(false) { it.copy(style = it.style.copy(knobRatio = v.roundToInt() / 100f)) }
        }
        if (fcl) SliderRow(stringResource(R.string.hude_corner_radius), s.style.radiusRatio * 200f, 0f..100f, { "${it.roundToInt()}%" }) { v ->
            upd(false) { it.copy(style = it.style.copy(radiusRatio = v.roundToInt() / 200f, knobRadiusRatio = v.roundToInt() / 200f)) }
        }
    } else {
        ColorRow(stringResource(R.string.hude_color_text), s.style.text) { v -> upd { it.copy(style = it.style.copy(text = v, textPressed = v)) } }
        SliderRow(stringResource(R.string.hude_corner_radius), s.style.radiusDp.coerceAtMost(100f), 0f..100f, { "${it.roundToInt()} dp" }) { v ->
            upd(false) { it.copy(style = it.style.copy(radiusDp = v.roundToInt().toFloat())) }
        }
        SliderRow(stringResource(R.string.hude_dpad_gap), s.style.gapRatio * 100f, 0f..30f, { "${it.roundToInt()}%" }) { v ->
            upd(false) { it.copy(style = it.style.copy(gapRatio = v.roundToInt() / 100f)) }
        }
    }
}

@Composable
private fun ColumnScope.LayersPanel(state: HudEditorState, fcl: Boolean) {
    var renaming by remember { mutableStateOf<HudLayer?>(null) }
    Text(stringResource(R.string.hude_layers_hint), color = Frost.copy(alpha = 0.7f), fontSize = 11.sp)
    state.layout.layers.forEach { layer ->
        val active = layer.id == state.activeLayer
        val count = state.layout.buttons.count { it.layer == layer.id } + state.layout.sticks.count { it.layer == layer.id }
        Column(
            Modifier.fillMaxWidth().cryoTile(active = active)
                .clickable { state.activeLayer = layer.id }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(layer.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.hude_layer_count, count), color = Frost.copy(alpha = 0.6f), fontSize = 10.sp)
                }
                val eye = state.visibleInEditor(layer.id)
                Icon(
                    painterResource(if (eye) R.drawable.ic_visibility_outlined else R.drawable.ic_visibility_off_outlined), null,
                    tint = Ice, modifier = Modifier.size(30.dp).clip(CircleShape).clickable {
                        if (eye) state.hiddenInEditor.add(layer.id) else state.hiddenInEditor.remove(layer.id)
                    }.padding(5.dp)
                )
                Icon(painterResource(R.drawable.ic_edit_outlined), null, tint = Frost,
                    modifier = Modifier.size(30.dp).clip(CircleShape).clickable { renaming = layer }.padding(6.dp))
                if (state.layout.layers.size > 1) Icon(painterResource(R.drawable.ic_delete_outlined), null, tint = Color(0xFFFF8A80),
                    modifier = Modifier.size(30.dp).clip(CircleShape).clickable {
                        val fallback = state.layout.layers.first { it.id != layer.id }.id
                        state.edit { l ->
                            l.copy(
                                layers = l.layers.filterNot { it.id == layer.id },
                                buttons = l.buttons.map { if (it.layer == layer.id) it.copy(layer = fallback) else it },
                                sticks = l.sticks.map { if (it.layer == layer.id) it.copy(layer = fallback) else it }
                            )
                        }
                        if (state.activeLayer == layer.id) state.activeLayer = fallback
                    }.padding(6.dp))
            }
            SwitchRow(stringResource(R.string.hude_layer_visible), layer.visible) { v ->
                state.edit { l -> l.copy(layers = l.layers.map { if (it.id == layer.id) it.copy(visible = v) else it }) }
            }
            if (!fcl) ChoiceRow(null, visibilityOptions(), layer.visibility) { v ->
                state.edit { l -> l.copy(layers = l.layers.map { if (it.id == layer.id) it.copy(visibility = v) else it }) }
            }
        }
    }
    TextButton(onClick = {
        val n = state.layout.layers.size + 1
        val id = if (fcl) newHudId() else "layer$n"
        state.edit { l -> l.copy(layers = l.layers + HudLayer(id, (if (fcl) "Group " else "layer") + n)) }
        state.activeLayer = id
    }) { Text("＋ " + stringResource(if (fcl) R.string.hude_add_group else R.string.hude_add_layer), color = Ice, fontWeight = FontWeight.Bold) }

    renaming?.let { layer ->
        var text by remember(layer.id) { mutableStateOf(layer.name) }
        Dialog(onDismissRequest = { renaming = null }) {
            Column(
                Modifier.widthIn(max = 400.dp).cryoGlass(shape = DialogShape, cornerRadius = 28.dp, window = true).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextRow(stringResource(R.string.generic_rename), text) { text = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.russoviller.cryogenic.ui.components.CryoTonalButton(modifier = Modifier.weight(1f), onClick = { renaming = null }) { Text(stringResource(R.string.generic_cancel)) }
                    com.russoviller.cryogenic.ui.components.CryoButton(modifier = Modifier.weight(1f), onClick = {
                        val name = text.trim().ifEmpty { layer.name }
                        state.edit { l -> l.copy(layers = l.layers.map { if (it.id == layer.id) it.copy(name = name) else it }) }
                        renaming = null
                    }) { Text(stringResource(R.string.generic_confirm)) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.InfoPanel(state: HudEditorState, onClassic: (() -> Unit)?) {
    val l = state.layout
    TextRow(stringResource(R.string.control_manage_create_new_name), l.name) { v -> state.edit(false) { it.copy(name = v) } }
    TextRow(stringResource(R.string.control_manage_create_new_author), l.author) { v -> state.edit(false) { it.copy(author = v) } }
    TextRow(stringResource(R.string.control_manage_create_new_version_name), l.version) { v -> state.edit(false) { it.copy(version = v) } }
    TextRow(stringResource(R.string.control_manage_info_description), l.description, singleLine = false) { v -> state.edit(false) { it.copy(description = v) } }
    Text(
        stringResource(R.string.hude_stats, l.buttons.size, l.sticks.size, l.layers.size),
        color = Frost.copy(alpha = 0.7f), fontSize = 11.sp
    )
    if (onClassic != null) {
        Section(stringResource(R.string.hude_classic_title))
        Text(stringResource(R.string.hude_classic_hint), color = Frost.copy(alpha = 0.7f), fontSize = 11.sp)
        Text(
            stringResource(R.string.hude_classic_open), color = OnIce, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(CircleShape).cryoBackground(cryoGradient()).clickable(onClick = onClassic)
                .padding(vertical = 12.dp)
        )
    }
}

// ---------------------------------------------------------------------- imagens

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageRow(label: String, scheme: HudScheme, value: String, onChange: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var gallery by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) runCatching {
            val name = hudUriName(context, uri) ?: "image.png"
            context.contentResolver.openInputStream(uri)?.use { HudImages.save(scheme, name, it) }
        }.getOrNull()?.let { onChange(it); version++ }
    }
    val bmp = remember(value, version) { if (value.isEmpty()) null else HudImages.bitmap(scheme, value) }
    Row(
        Modifier.fillMaxWidth().cryoTile().padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x22FFFFFF)).border(1.dp, Line, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            else Text(if (value.isEmpty()) "—" else "?", color = Frost, fontSize = 14.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    value.isEmpty() -> stringResource(R.string.hude_image_none)
                    bmp == null -> stringResource(R.string.hude_image_missing, value)
                    else -> value
                },
                color = if (value.isNotEmpty() && bmp == null) Color(0xFFFF8A80) else Frost.copy(alpha = 0.6f),
                fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text("PNG", color = OnIce, fontWeight = FontWeight.Black, fontSize = 11.sp,
            modifier = Modifier.clip(CircleShape).cryoBackground(cryoGradient()).clickable { launcher.launch("image/*") }.padding(horizontal = 10.dp, vertical = 5.dp))
        Icon(painterResource(R.drawable.ic_cryo_layers), stringResource(R.string.hude_image_gallery), tint = Ice,
            modifier = Modifier.size(28.dp).clip(CircleShape).clickable { gallery = true }.padding(4.dp))
        if (value.isNotEmpty()) Icon(painterResource(R.drawable.ic_close), stringResource(R.string.generic_delete), tint = Color(0xFFFF8A80),
            modifier = Modifier.size(28.dp).clip(CircleShape).clickable { onChange("") }.padding(5.dp))
    }
    if (gallery) {
        val files = remember(version) { runCatching { HudImages.list(scheme) }.getOrDefault(emptyList()) }
        Dialog(onDismissRequest = { gallery = false }) {
            Column(
                Modifier.widthIn(max = 520.dp).heightIn(max = 460.dp).cryoGlass(shape = DialogShape, cornerRadius = 28.dp, window = true).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.hude_image_gallery), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
                if (files.isEmpty()) Text(stringResource(R.string.hude_image_gallery_empty), color = Frost, fontSize = 12.sp)
                FlowRow(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    files.forEach { f ->
                        val ref = f.nameWithoutExtension
                        val img = remember(f.absolutePath) { HudImages.bitmap(scheme, f.name) }
                        Column(
                            Modifier.width(78.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (ref == value) Ice.copy(alpha = 0.25f) else Color(0x14FFFFFF))
                                .clickable { onChange(ref); gallery = false }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                                if (img != null) androidx.compose.foundation.Image(img, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                            }
                            Text(ref, color = Frost, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { gallery = false; launcher.launch("image/*") }) { Text("＋ PNG", color = Ice) }
                    TextButton(onClick = { gallery = false }) { Text(stringResource(R.string.generic_close), color = Frost) }
                }
            }
        }
    }
}

/** Nome do arquivo escolhido pelo usuário. */
fun hudUriName(context: android.content.Context, uri: android.net.Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

/** Esconde as barras do sistema (botões de navegação) enquanto o editor está aberto. */
@Composable
private fun HideSystemBars() {
    val view = androidx.compose.ui.platform.LocalView.current
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.DisposableEffect(view) {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            ?: (context as? android.app.Activity)?.window
            ?: generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()?.window
        if (window != null) {
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
}

// ---------------------------------------------------------------------- escolher ação

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionPickerDialog(
    scheme: HudScheme,
    keysOnly: Boolean,
    layers: List<HudLayer>,
    onPick: (HudAction) -> Unit,
    onDismiss: () -> Unit
) {
    val fcl = scheme == HudScheme.FCL
    val cryo = scheme == HudScheme.CRYOGENIC
    var textMode by remember { mutableStateOf(false) }
    var layerMode by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        HideSystemBars()
        Column(
            Modifier.fillMaxWidth(0.92f).heightIn(max = 540.dp).cryoGlass(shape = DialogShape, cornerRadius = 28.dp, window = true).padding(16.dp)
        ) {
            Text(stringResource(R.string.hude_pick_action), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable
                fun chip(label: String, accent: Boolean = false, onClick: () -> Unit) {
                    Text(
                        label, color = if (accent) OnIce else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape)
                            .then(if (accent) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Ice.copy(alpha = 0.10f)).border(1.dp, Ice.copy(alpha = 0.3f), CircleShape))
                            .clickable(onClick = onClick)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                when {
                    textMode -> {
                        TextRow(stringResource(R.string.hude_act_text), text) { text = it }
                        Row { chip(stringResource(R.string.generic_confirm), accent = true) { if (text.isNotEmpty()) onPick(HudAction.Text(text)) } }
                    }
                    layerMode -> {
                        Text(stringResource(if (fcl) R.string.hude_groups else R.string.hude_layers), color = Frost, fontSize = 12.sp)
                        layers.forEach { layer ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(layer.name, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                chip("⇄ " + stringResource(R.string.hude_layer_toggle)) { onPick(HudAction.Layer(listOf(layer.id), 0)) }
                                chip("＋ " + stringResource(R.string.hude_layer_show)) { onPick(HudAction.Layer(listOf(layer.id), 1)) }
                                chip("－ " + stringResource(R.string.hude_layer_hide)) { onPick(HudAction.Layer(listOf(layer.id), 2)) }
                            }
                        }
                    }
                    else -> {
                        if (!keysOnly) {
                            Text(stringResource(R.string.hude_pick_special), color = Ice, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chip("LMB · " + stringResource(R.string.hude_mouse_left)) { onPick(HudAction.Mouse(HudKeys.MOUSE_LEFT)) }
                                chip("RMB · " + stringResource(R.string.hude_mouse_right)) { onPick(HudAction.Mouse(HudKeys.MOUSE_RIGHT)) }
                                chip("MMB · " + stringResource(R.string.hude_mouse_middle)) { onPick(HudAction.Mouse(HudKeys.MOUSE_MIDDLE)) }
                                chip("⇞ " + stringResource(R.string.hude_act_scroll_up)) { onPick(HudAction.Scroll(true)) }
                                chip("⇟ " + stringResource(R.string.hude_act_scroll_down)) { onPick(HudAction.Scroll(false)) }
                                if (!fcl) {
                                    chip("⇞ " + stringResource(R.string.hude_act_scroll_up) + " ∞") { onPick(HudAction.Scroll(true, true)) }
                                    chip("⇟ " + stringResource(R.string.hude_act_scroll_down) + " ∞") { onPick(HudAction.Scroll(false, true)) }
                                }
                                chip("☰ " + stringResource(R.string.hude_act_menu)) { onPick(HudAction.Menu) }
                                chip("⌨ " + stringResource(R.string.hude_act_keyboard)) { onPick(HudAction.Keyboard) }
                                chip("🖱 " + stringResource(if (fcl) R.string.hude_act_mouse_mode else R.string.hude_act_special_mouse)) { onPick(HudAction.MouseMode) }
                                if (scheme == HudScheme.POJARUSH) chip("◌ " + stringResource(R.string.hude_act_hide_hud)) { onPick(HudAction.HideHud) }
                                chip("“…” " + stringResource(R.string.hude_act_text)) { textMode = true }
                                chip("⇄ " + stringResource(if (fcl) R.string.hude_groups else R.string.hude_layers)) { layerMode = true }
                            }
                        }
                        Text(stringResource(R.string.hude_pick_keys), color = Ice, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            HudKeys.all.forEach { k ->
                                val usable = when (scheme) {
                                    HudScheme.FCL -> k.evdev != null
                                    HudScheme.POJARUSH -> k.android != null
                                    HudScheme.CRYOGENIC -> true
                                }
                                if (usable) chip(k.label) { onPick(HudAction.Key(k.glfw)) }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (textMode || layerMode) TextButton(onClick = { textMode = false; layerMode = false }) { Text(stringResource(R.string.generic_back), color = Frost) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_cancel), color = Frost) }
            }
        }
    }
}

/** Fundo do editor fora do jogo: o wallpaper do launcher (imagem) ou o wallpaper padrão; os dois alimentam o Liquid Glass. */
@Composable
private fun EditorBackdrop() {
    val bg: com.russoviller.cryogenic.viewmodel.BackgroundViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    if (bg.isValid && bg.isImage) {
        com.russoviller.cryogenic.ui.screens.content.elements.Background(viewModel = bg, modifier = Modifier.fillMaxSize(), allowVideo = false)
    } else {
        CryoWallpaper(modifier = Modifier.fillMaxSize(), animated = false, backdrop = true)
    }
}

/** Editor em tela cheia (menu de HUDs fora do jogo). */
@Composable
fun HudEditorDialog(initial: HudLayout, onSave: (HudLayout) -> Boolean, onExit: () -> Unit, onClassicEditor: (() -> Unit)? = null) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        HudEditor(initial, inGame = false, onSave = onSave, onExit = onExit, onClassicEditor = onClassicEditor)
    }
}

// ---------------------------------------------------------------------- Bedrock (PojaRush)

/** Um botão (ou o joystick) do HUD Bedrock do PojaRush para colocar no HUD aberto. */
private class BedrockPart(val name: String, val button: HudButton? = null, val stick: HudStick? = null) {
    val image: String get() = button?.style?.image ?: stick?.style?.image.orEmpty()
}

/** Nome legível a partir da imagem do botão ("pick_block_pressed" → "Pick block"). */
private fun bedrockName(image: String, text: String): String {
    val base = image.replace(Regex("(?i)_?(pressed|prass|prassed)$"), "").replace('_', ' ').trim()
    val name = base.ifBlank { text }.lowercase().replaceFirstChar { it.uppercase() }
    return if (text.isNotBlank() && !name.equals(text, true)) "$name · $text" else name
}

/** Botões do HUD Bedrock padrão do PojaRush (assets/hud/pojarush_bedrock_default.json), sem repetidos. */
private fun bedrockParts(context: android.content.Context): List<BedrockPart> = runCatching {
    val text = context.assets.open("hud/pojarush_bedrock_default.json").use { it.readBytes().decodeToString() }
    val l = PojarushCodec.parse(text, "Bedrock")
    val seen = HashSet<String>()
    val buttons = l.buttons.mapNotNull { b ->
        val key = b.style.image.lowercase() + "|" + b.triggers.flatMap { it.acts }
        if (!seen.add(key)) null else BedrockPart(bedrockName(b.style.image, b.text), button = b)
    }
    buttons + l.sticks.map { BedrockPart(bedrockName(it.style.image.ifBlank { "joystick" }, ""), stick = it) }
}.getOrDefault(emptyList())

@Composable
private fun ColumnScope.BedrockPanel(state: HudEditorState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val parts = remember { bedrockParts(context) }
    fun layerFor(l: HudLayout): Pair<HudLayout, String> {
        val id = state.activeLayer.ifBlank { l.layers.firstOrNull()?.id ?: "main" }
        val withLayer = if (l.layers.any { it.id == id }) l else l.copy(layers = l.layers + HudLayer(id, id))
        state.activeLayer = id
        return withLayer to id
    }
    fun add(list: List<BedrockPart>) {
        var lastId: String? = null
        var stick = false
        state.edit { l0 ->
            val (l, layer) = layerFor(l0)
            val newButtons = list.mapNotNull { p -> p.button?.copy(id = newHudId(), layer = layer, raw = p.button.raw) }
            val newSticks = list.mapNotNull { p -> p.stick?.copy(id = newHudId(), layer = layer, raw = p.stick.raw) }
            lastId = newSticks.lastOrNull()?.id?.also { stick = true } ?: newButtons.lastOrNull()?.id
            l.copy(buttons = l.buttons + newButtons, sticks = l.sticks + newSticks)
        }
        lastId?.let { state.selected = if (stick) HudSel.Stk(it) else HudSel.Btn(it) }
    }
    Text(stringResource(R.string.hude_bedrock_title), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
    Text(stringResource(R.string.hude_bedrock_hint), color = Frost.copy(alpha = 0.7f), fontSize = 11.sp)
    if (parts.isEmpty()) {
        Text(stringResource(R.string.control_manage_list_empty), color = Frost, fontSize = 13.sp)
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).cryoBackground(cryoGradient()).clickable { add(parts) }.padding(12.dp),
        horizontalArrangement = Arrangement.Center
    ) { Text(stringResource(R.string.hude_bedrock_add_all), color = OnIce, fontWeight = FontWeight.Black, fontSize = 13.sp) }
    parts.forEach { p ->
        Row(
            Modifier.fillMaxWidth().cryoTile()
                .clickable { add(listOf(p)) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val bmp = remember(p.image) { if (p.image.isBlank()) null else HudImages.bitmap(HudScheme.POJARUSH, p.image) }
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x33000000))
                    .border(1.dp, Line, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxSize().padding(3.dp))
                else Text(if (p.stick != null) "◎" else p.button?.text?.take(3).orEmpty().ifBlank { "B" }, color = Ice, fontWeight = FontWeight.Black, fontSize = 12.sp, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (p.stick != null) stringResource(R.string.hude_add_stick)
                    else p.button?.triggers?.flatMap { it.acts }?.joinToString(" · ") { a -> bedrockActLabel(a) }.orEmpty(),
                    color = Frost.copy(alpha = 0.65f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text("+", color = Ice, fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
    }
}

private fun bedrockActLabel(a: HudAction): String = when (a) {
    is HudAction.Key -> HudKeys.byGlfw(a.glfw)?.label ?: "?"
    is HudAction.Mouse -> when (a.button) { 0 -> "LMB"; 1 -> "RMB"; else -> "MMB" }
    is HudAction.Scroll -> if (a.up) "Scroll ↑" else "Scroll ↓"
    HudAction.Keyboard -> "⌨"
    HudAction.Menu -> "☰"
    HudAction.MouseMode -> "🖱"
    HudAction.HideHud -> "◌"
    is HudAction.Text -> a.text
    is HudAction.Layer -> "▤"
}
