package com.russoviller.cryogenic.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.CmodSkins
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle
import java.util.Locale

/**
 * API 4: layouts de menu das skins dos CryoMods (menu/menu.json): Cards (mod menu), Barra lateral
 * (painel com páginas) e Colunas (click GUI). Mostram os botões do Launcher junto com os botões e
 * módulos dos mods, com as cores, cantos e fonte da skin. Configurações dos módulos num painel do
 * mesmo estilo.
 */

/** Um bloco do menu da skin: botão do Launcher, botão de mod ou módulo. */
class SkinTile(
    val key: String,
    val title: String,
    val description: String,
    val category: String,
    val iconRes: Int,
    val iconBitmap: android.graphics.Bitmap?,
    val module: CmodSkins.Item?,
    val danger: Boolean,
    val active: Boolean,
    val onClick: () -> Unit
) {
    val isModule: Boolean get() = module?.isModule == true
    val hasSettings: Boolean get() = module?.settings?.isNotEmpty() == true
}

private class SkinColors(t: CmodSkins.Theme?) {
    val accent = Color(t?.accent ?: 0xFF4FC3FF.toInt())
    val accent2 = Color(t?.accent2 ?: 0xFF8E7CFF.toInt())
    val bg = Color(t?.background ?: 0xEB0E131B.toInt())
    val bg2 = Color(t?.background2 ?: 0xF00A0E15.toInt())
    val surface = Color(t?.surface ?: 0x1AFFFFFF)
    val surfaceActive = Color(t?.surfaceActive ?: 0x404FC3FF)
    val text = Color(t?.text ?: 0xFFFFFFFF.toInt())
    val dim = Color(t?.textDim ?: 0x99FFFFFF.toInt())
    val on = Color(t?.on ?: 0xFF4FC3FF.toInt())
    val off = Color(t?.off ?: 0x33FFFFFF)
    val border = Color(t?.border ?: 0x1FFFFFFF)
    val radius = (t?.radius ?: 18f).dp
    val card = (t?.cardRadius ?: 12f).dp
    val font: FontFamily? = t?.font?.let { FontFamily(androidx.compose.ui.text.font.Typeface(it)) }
}

private val LocalSkin = staticCompositionLocalOf { SkinColors(null) }

@Composable
private fun SkinText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 13.sp,
    color: Color = LocalSkin.current.text,
    weight: FontWeight = FontWeight.Medium,
    maxLines: Int = 1,
    align: TextAlign? = null
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(fontSize = size, fontFamily = LocalSkin.current.font, fontWeight = weight, color = color, textAlign = align ?: TextAlign.Start),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun TileIcon(tile: SkinTile, size: Dp, tint: Color) {
    if (tile.iconBitmap != null) {
        Image(
            bitmap = tile.iconBitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.2f)),
            contentScale = ContentScale.Fit,
            filterQuality = if (tile.iconBitmap.width <= 32) FilterQuality.None else FilterQuality.Medium
        )
    } else {
        Icon(painter = painterResource(tile.iconRes), contentDescription = null, tint = tint, modifier = Modifier.size(size))
    }
}

/** Monta os blocos: Launcher (filtrados/renomeados/ordenados pela skin) + mods. */
@Composable
fun rememberSkinTiles(
    items: List<XModeItem>,
    skin: CmodSkins.Skin?,
    onOpen: (XModeItem) -> Unit,
    onOpenId: (String) -> Unit,
    onEditHud: () -> Unit
): List<SkinTile> {
    val context = LocalContext.current
    val mods = CmodSkins.items
    @Suppress("UNUSED_VARIABLE") val stamp = CmodSkins.stamp
    val launcherCat = skin?.builtinCategory ?: "launcher"
    val out = ArrayList<SkinTile>()
    if (skin == null || skin.builtinShow) {
        val visible = items.filter { skin == null || it.id !in skin.hide }
        val ordered = if (skin == null || skin.order.isEmpty()) visible else visible.sortedBy { i -> skin.order.indexOf(i.id).let { if (it < 0) Int.MAX_VALUE else it } }
        for (i in ordered) {
            out += SkinTile(
                key = "launcher/" + i.id,
                title = skin?.rename?.get(i.id) ?: i.button.label,
                description = "",
                category = launcherCat,
                iconRes = i.button.iconRes,
                iconBitmap = null,
                module = null,
                danger = i.button.danger,
                active = i.button.active,
                onClick = { onOpen(i) }
            )
        }
    }
    if (CmodSkins.hasWidgets()) {
        out += SkinTile("launcher/cryo.edit_hud", context.getString(R.string.cryo_hud_edit), "", launcherCat, R.drawable.ic_cryo_view_grid, null, null, false, CmodSkins.editingHud) { onEditHud() }
    }
    for (m in mods) {
        out += SkinTile(
            key = m.key, title = m.name, description = m.description, category = m.category,
            iconRes = m.icon.res, iconBitmap = m.icon.bitmap, module = m, danger = false,
            active = m.isModule && CmodSkins.isEnabled(m),
            onClick = {
                val open = CmodSkins.run(m, context)
                if (open != null) {
                    if (open == "cryo.edit_hud") onEditHud() else onOpenId(open)
                }
            }
        )
    }
    return out
}

private fun matches(tile: SkinTile, query: String): Boolean =
    query.isBlank() || tile.title.lowercase(Locale.ROOT).contains(query.lowercase(Locale.ROOT)) ||
        tile.description.lowercase(Locale.ROOT).contains(query.lowercase(Locale.ROOT))

/** Categorias com algum bloco ("" = Todos). */
private fun categoriesOf(skin: CmodSkins.Skin?, tiles: List<SkinTile>, launcherName: String): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    val used = tiles.map { it.category }.toSet()
    skin?.categories?.forEach { if (it.id in used) out += it.id to it.name }
    val launcher = skin?.builtinCategory ?: "launcher"
    if (launcher in used && out.none { it.first == launcher }) out += launcher to (skin?.builtinName?.ifEmpty { null } ?: launcherName)
    return out
}

// ------------------------------------------------------------------ peças

@Composable
private fun SkinPanel(skin: CmodSkins.Skin?, modifier: Modifier, content: @Composable () -> Unit) {
    val c = LocalSkin.current
    val shape = RoundedCornerShape(c.radius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.bg, c.bg2)))
            .border(1.dp, c.border, shape)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
    ) {
        skin?.background?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSizeCompat().alpha(0.35f), contentScale = ContentScale.Crop)
        }
        content()
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

@Composable
private fun Brand(skin: CmodSkins.Skin?, label: String, logoSize: Dp = 30.dp) {
    val c = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val logo = skin?.logo
        if (logo != null) {
            Image(bitmap = logo.asImageBitmap(), contentDescription = null, modifier = Modifier.size(logoSize).clip(RoundedCornerShape(logoSize * 0.22f)))
        } else {
            Box(Modifier.size(logoSize).clip(RoundedCornerShape(logoSize * 0.3f)).background(Brush.linearGradient(listOf(c.accent, c.accent2))), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_cryo_snowflake), null, tint = contrastOn(c.accent), modifier = Modifier.size(logoSize * 0.6f))
            }
        }
        Column {
            SkinText(skin?.name?.ifEmpty { null } ?: label, size = 15.sp, weight = FontWeight.Bold)
            val sub = skin?.subtitle.orEmpty()
            if (sub.isNotEmpty()) SkinText(sub, size = 10.sp, color = c.dim)
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSkin.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) c.accent else c.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        SkinText(text, size = 11.sp, color = if (selected) contrastOn(c.accent) else c.text, weight = FontWeight.Bold)
    }
}

private fun contrastOn(color: Color): Color {
    val l = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return if (l > 0.6f) Color(0xFF0B1018) else Color.White
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalSkin.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(c.card))
            .background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(c.card))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = c.dim, modifier = Modifier.size(15.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) SkinText(stringResource(R.string.cryo_skin_search), size = 12.sp, color = c.dim)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 12.sp, fontFamily = c.font),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RoundButton(iconRes: Int, tint: Color, background: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(painterResource(iconRes), null, tint = tint, modifier = Modifier.size(17.dp)) }
}

@Composable
private fun TopActions(topLabel: String, onTopAction: () -> Unit, onClose: () -> Unit) {
    val c = LocalSkin.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x33FF4D6A))
                .clickable(onClick = onTopAction)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { SkinText(topLabel, size = 11.sp, color = Color(0xFFFF8095), weight = FontWeight.Bold) }
        RoundButton(R.drawable.ic_close, c.text, c.surface, onClose)
    }
}

@Composable
private fun Toggle(on: Boolean, onClick: () -> Unit) {
    val c = LocalSkin.current
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 19.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) c.on else c.off)
            .clickable(onClick = onClick)
            .padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) { Box(Modifier.size(15.dp).clip(CircleShape).background(Color.White)) }
}

// ------------------------------------------------------------------ configurações de um módulo

@Composable
fun SkinSettings(item: CmodSkins.Item, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalSkin.current
    @Suppress("UNUSED_VARIABLE") val stamp = CmodSkins.stamp
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(c.radius))
            .background(Brush.verticalGradient(listOf(c.bg, c.bg2)))
            .border(1.dp, c.accent.copy(alpha = 0.5f), RoundedCornerShape(c.radius))
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val t = item.icon
            if (t.bitmap != null) Image(t.bitmap.asImageBitmap(), null, Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)))
            else Icon(painterResource(t.res), null, tint = c.accent, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                SkinText(item.name, size = 15.sp, weight = FontWeight.Bold)
                if (item.description.isNotEmpty()) SkinText(item.description, size = 11.sp, color = c.dim, maxLines = 2)
            }
            if (item.isModule) Toggle(CmodSkins.isEnabled(item)) { CmodSkins.toggle(item) }
            RoundButton(R.drawable.ic_close, c.text, c.surface, onClose)
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in item.settings) SettingRow(item, s)
        }
    }
}

private val PALETTE = listOf("#FFFFFF", "#FF5A4A", "#FF9F43", "#FFD54A", "#7CFC6E", "#2EE6A6", "#4FC3FF", "#4A7DFF", "#9B6BFF", "#FF5FD2", "#1A1A1A")

@Composable
private fun SettingRow(item: CmodSkins.Item, s: CmodSkins.Setting) {
    val c = LocalSkin.current
    val value = CmodSkins.setting(item, s.id)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(c.card))
            .background(c.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SkinText(s.name, size = 12.sp, weight = FontWeight.Bold)
                if (s.description.isNotEmpty()) SkinText(s.description, size = 10.sp, color = c.dim, maxLines = 2)
            }
            when (s.type) {
                "toggle" -> Toggle(value == "true") { CmodSkins.setSetting(item, s.id, (value != "true").toString()) }
                "choice" -> {
                    val opts = s.options.ifEmpty { listOf(value) }
                    val idx = opts.indexOf(value).coerceAtLeast(0)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundButton(R.drawable.ic_keyboard_arrow_left, c.text, c.off) { CmodSkins.setSetting(item, s.id, opts[(idx - 1 + opts.size) % opts.size]) }
                        SkinText(opts[idx], Modifier.widthIn(min = 64.dp).padding(horizontal = 6.dp), size = 12.sp, color = c.accent, weight = FontWeight.Bold, align = TextAlign.Center)
                        RoundButton(R.drawable.ic_keyboard_arrow_right, c.text, c.off) { CmodSkins.setSetting(item, s.id, opts[(idx + 1) % opts.size]) }
                    }
                }
                "slider" -> SkinText(formatNum(value.toFloatOrNull() ?: s.min, s.step), size = 12.sp, color = c.accent, weight = FontWeight.Bold)
                "color" -> Box(Modifier.size(22.dp).clip(CircleShape).background(Color(CmodSkins.parseColor(value, -1))).border(1.dp, c.border, CircleShape))
            }
        }
        when (s.type) {
            "slider" -> {
                val v = (value.toFloatOrNull() ?: s.min).coerceIn(minOf(s.min, s.max), maxOf(s.min, s.max))
                val steps = if (s.step > 0f) (((s.max - s.min) / s.step).toInt() - 1).coerceIn(0, 200) else 0
                Slider(
                    value = v,
                    onValueChange = { nv ->
                        val snapped = if (s.step > 0f) (Math.round((nv - s.min) / s.step) * s.step + s.min) else nv
                        CmodSkins.setSetting(item, s.id, formatNum(snapped, s.step))
                    },
                    valueRange = minOf(s.min, s.max)..maxOf(s.min, s.max),
                    steps = steps,
                    colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.off)
                )
            }
            "color" -> Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (hex in s.options.ifEmpty { PALETTE }) {
                    val col = CmodSkins.parseColor(hex, -1)
                    val sel = CmodSkins.parseColor(value, 0) == col
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(Color(col))
                            .border(if (sel) 2.dp else 1.dp, if (sel) c.accent else c.border, CircleShape)
                            .clickable { CmodSkins.setSetting(item, s.id, hex) }
                    )
                }
            }
            "text" -> BasicTextField(
                value = value,
                onValueChange = { CmodSkins.setSetting(item, s.id, it.take(200)) },
                singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 12.sp, fontFamily = c.font),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(c.card)).background(c.off).padding(8.dp)
            )
        }
    }
}

private fun formatNum(v: Float, step: Float): String =
    if (step >= 1f && v == Math.round(v).toFloat()) Math.round(v).toString() else String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')

// ------------------------------------------------------------------ layouts

@Composable
fun XModeSkinLayout(
    skin: CmodSkins.Skin,
    tiles: List<SkinTile>,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onClose: () -> Unit
) {
    val colors = remember(skin) { SkinColors(skin.theme) }
    var settingsOf by remember { mutableStateOf<CmodSkins.Item?>(null) }
    CompositionLocalProvider(LocalSkin provides colors) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val boxHeight = maxHeight
            val launcherName = stringResource(R.string.cryo_skin_launcher)
            when (skin.layout) {
                CryoMenuStyle.LAYOUT_COLUMNS -> ColumnsLayout(skin, tiles, title, topLabel, onTopAction, onClose, launcherName) { settingsOf = it }
                CryoMenuStyle.LAYOUT_SIDEBAR -> SkinPanel(
                    skin,
                    Modifier.fillMaxWidth(skin.width).fillMaxHeight(skin.height).widthIn(max = 980.dp)
                ) { SidebarLayout(skin, tiles, title, topLabel, onTopAction, onClose, launcherName) { settingsOf = it } }
                else -> SkinPanel(
                    skin,
                    Modifier.fillMaxWidth(skin.width).fillMaxHeight(skin.height).widthIn(max = 1000.dp)
                ) { CardsLayout(skin, tiles, title, topLabel, onTopAction, onClose, launcherName) { settingsOf = it } }
            }
            settingsOf?.let { item ->
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                        .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { settingsOf = null },
                    contentAlignment = Alignment.Center
                ) {
                    SkinSettings(item, { settingsOf = null }, Modifier.widthIn(max = 420.dp).fillMaxWidth(0.9f).heightIn(max = boxHeight * 0.86f))
                }
            }
        }
    }
}

/** Cards (estilo mod menu): abas, pesquisa e uma grade de cards com Ativado/Desativado. */
@Composable
private fun CardsLayout(
    skin: CmodSkins.Skin,
    tiles: List<SkinTile>,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onClose: () -> Unit,
    launcherName: String,
    onSettings: (CmodSkins.Item) -> Unit
) {
    val c = LocalSkin.current
    var cat by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val cats = categoriesOf(skin, tiles, launcherName)
    val shown = tiles.filter { (cat.isEmpty() || it.category == cat) && matches(it, query) }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Brand(skin, title)
            Spacer(Modifier.weight(1f))
            if (skin.search) SearchField(query, { query = it }, Modifier.width(180.dp))
            TopActions(topLabel, onTopAction, onClose)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(stringResource(R.string.cryo_skin_all), cat.isEmpty()) { cat = "" }
            for ((id, name) in cats) Chip(name, cat == id) { cat = id }
        }
        Spacer(Modifier.height(10.dp))
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { SkinText(stringResource(R.string.cryo_skin_nothing), color = c.dim) }
        } else LazyVerticalGrid(
            columns = if (skin.columns > 0) GridCells.Fixed(skin.columns) else GridCells.Adaptive(150.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(shown, key = { it.key }) { tile -> Card(tile, onSettings) }
        }
    }
}

@Composable
private fun Card(tile: SkinTile, onSettings: (CmodSkins.Item) -> Unit) {
    val c = LocalSkin.current
    val shape = RoundedCornerShape(c.card)
    val on = tile.active
    val disabledLook = tile.isModule && !on
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp)
            .clip(shape)
            .background(if (on) c.surfaceActive else c.surface)
            .border(1.dp, if (on) c.accent.copy(alpha = 0.6f) else c.border, shape)
            .clickable(onClick = tile.onClick)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SkinText(tile.title, Modifier.weight(1f), size = 12.sp, weight = FontWeight.Bold, color = if (disabledLook) c.dim else c.text)
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Box(Modifier.alpha(if (disabledLook) 0.55f else 1f)) {
                TileIcon(tile, 34.dp, if (tile.danger) Color(0xFFFF8095) else if (on) c.accent else c.text)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tile.hasSettings) {
                Box(
                    Modifier.size(26.dp).clip(RoundedCornerShape(c.card * 0.6f)).background(c.off).clickable { tile.module?.let(onSettings) },
                    contentAlignment = Alignment.Center
                ) { Icon(painterResource(R.drawable.ic_settings_filled), null, tint = c.dim, modifier = Modifier.size(14.dp)) }
            }
            val label = when {
                tile.isModule -> stringResource(if (on) R.string.cryo_skin_enabled else R.string.cryo_skin_disabled)
                else -> stringResource(R.string.cryo_skin_open)
            }
            Box(
                Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(c.card * 0.6f))
                    .background(if (tile.isModule) (if (on) c.on else c.off) else c.off)
                    .clickable(onClick = tile.onClick),
                contentAlignment = Alignment.Center
            ) {
                SkinText(label, size = 11.sp, weight = FontWeight.Bold, color = if (tile.isModule && on) contrastOn(c.on) else c.text)
            }
        }
    }
}

/** Barra lateral: marca e páginas à esquerda; módulos com descrição à direita. */
@Composable
private fun SidebarLayout(
    skin: CmodSkins.Skin,
    tiles: List<SkinTile>,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onClose: () -> Unit,
    launcherName: String,
    onSettings: (CmodSkins.Item) -> Unit
) {
    val c = LocalSkin.current
    val launcherCat = skin.builtinCategory
    val launcherTitle = skin.builtinName.ifEmpty { launcherName }
    val modulesTitle = skin.modulesName.ifEmpty { stringResource(R.string.cryo_skin_modules) }
    val modTiles = tiles.filter { it.category != launcherCat || it.module != null }
    val launcherTiles = tiles.filter { it.category == launcherCat && it.module == null }
    var page by remember { mutableStateOf(if (modTiles.isEmpty()) 1 else 0) }
    var cat by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxHeight().width(190.dp).background(Color.Black.copy(alpha = 0.18f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Brand(skin, title, 34.dp)
            Spacer(Modifier.height(14.dp))
            @Composable
            fun nav(index: Int, icon: Int, text: String) {
                val sel = page == index
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(c.card)).background(if (sel) c.surface else Color.Transparent)
                        .clickable { page = index; cat = "" }.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(painterResource(icon), null, tint = if (sel) c.accent else c.dim, modifier = Modifier.size(18.dp))
                    SkinText(text, size = 13.sp, color = if (sel) c.text else c.dim, weight = if (sel) FontWeight.Bold else FontWeight.Medium)
                }
            }
            if (modTiles.isNotEmpty()) nav(0, R.drawable.ic_cryo_view_grid, modulesTitle)
            if (launcherTiles.isNotEmpty()) nav(1, R.drawable.ic_cryo_snowflake, launcherTitle)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(c.card)).background(Color(0x26FF4D6A)).clickable(onClick = onTopAction)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(painterResource(R.drawable.ic_close), null, tint = Color(0xFFFF8095), modifier = Modifier.size(16.dp))
                SkinText(topLabel, size = 12.sp, color = Color(0xFFFF8095), weight = FontWeight.Bold)
            }
        }
        val list = if (page == 0) modTiles else launcherTiles
        val cats = if (page == 0) categoriesOf(skin, modTiles, launcherName).filter { it.first != launcherCat } else emptyList()
        val shown = list.filter { (cat.isEmpty() || it.category == cat) && matches(it, query) }
        Column(Modifier.weight(1f).fillMaxHeight().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SkinText(if (page == 0) modulesTitle else launcherTitle, size = 20.sp, weight = FontWeight.Bold)
                    if (skin.subtitle.isNotEmpty()) SkinText(skin.subtitle, size = 11.sp, color = c.dim)
                }
                if (skin.search) SearchField(query, { query = it }, Modifier.width(200.dp))
                Spacer(Modifier.width(8.dp))
                RoundButton(R.drawable.ic_close, c.text, c.surface, onClose)
            }
            if (cats.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(stringResource(R.string.cryo_skin_all), cat.isEmpty()) { cat = "" }
                    for ((id, name) in cats) Chip(name, cat == id) { cat = id }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (skin.columns > 0) skin.columns.coerceAtMost(3) else 2),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown, key = { it.key }) { tile -> SidebarRow(tile, onSettings) }
            }
        }
    }
}

@Composable
private fun SidebarRow(tile: SkinTile, onSettings: (CmodSkins.Item) -> Unit) {
    val c = LocalSkin.current
    val shape = RoundedCornerShape(c.card)
    val on = tile.active
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(shape)
            .background(if (on) c.surfaceActive else c.surface)
            .border(1.dp, if (on) c.accent.copy(alpha = 0.55f) else c.border, shape)
            .clickable(onClick = tile.onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(c.card * 0.7f)).background(c.off), contentAlignment = Alignment.Center) {
            TileIcon(tile, 20.dp, if (tile.danger) Color(0xFFFF8095) else if (on) c.accent else c.text)
        }
        Column(Modifier.weight(1f)) {
            SkinText(tile.title, size = 13.sp, weight = FontWeight.Bold)
            if (tile.description.isNotEmpty()) SkinText(tile.description, size = 11.sp, color = c.dim)
        }
        if (tile.hasSettings) {
            Box(Modifier.size(28.dp).clip(CircleShape).clickable { tile.module?.let(onSettings) }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_settings_filled), null, tint = c.dim, modifier = Modifier.size(17.dp))
            }
        }
        if (tile.isModule) Toggle(on, tile.onClick)
    }
}

/** Colunas (click GUI): um painel por categoria, lado a lado; configurações abrem embaixo do módulo. */
@Composable
private fun ColumnsLayout(
    skin: CmodSkins.Skin,
    tiles: List<SkinTile>,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onClose: () -> Unit,
    launcherName: String,
    onSettings: (CmodSkins.Item) -> Unit
) {
    val c = LocalSkin.current
    val cats = categoriesOf(skin, tiles, launcherName).toMutableList()
    val other = tiles.filter { t -> cats.none { it.first == t.category } }
    if (other.isNotEmpty()) cats += "\u0000other" to (skin.modulesName.ifEmpty { stringResource(R.string.cryo_skin_modules) })
    var expanded by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            for ((id, name) in cats) {
                val list = if (id == "\u0000other") other else tiles.filter { it.category == id }
                val catIcon = skin.categories.firstOrNull { it.id == id }?.icon
                Column(
                    Modifier.width(168.dp).clip(RoundedCornerShape(c.radius))
                        .background(Brush.verticalGradient(listOf(c.bg, c.bg2)))
                        .border(1.dp, c.border, RoundedCornerShape(c.radius))
                        .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                ) {
                    Row(
                        Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        if (catIcon?.bitmap != null) Image(catIcon.bitmap.asImageBitmap(), null, Modifier.size(16.dp))
                        else Icon(painterResource(catIcon?.res ?: R.drawable.ic_cryo_view_grid), null, tint = c.accent, modifier = Modifier.size(16.dp))
                        SkinText(name, size = 13.sp, weight = FontWeight.Bold)
                    }
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (tile in list) {
                            val on = tile.active
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(c.card * 0.6f))
                                    .background(if (on) c.surfaceActive else Color.Transparent)
                                    .clickable(onClick = tile.onClick)
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SkinText(
                                    tile.title, Modifier.weight(1f), size = 12.sp,
                                    color = if (tile.danger) Color(0xFFFF8095) else if (on) c.accent else c.text,
                                    weight = if (on) FontWeight.Bold else FontWeight.Medium, align = TextAlign.Center
                                )
                                if (tile.hasSettings) {
                                    Box(Modifier.size(20.dp).clip(CircleShape).clickable { expanded = if (expanded == tile.key) null else tile.key }, contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (expanded == tile.key) c.accent else c.dim))
                                    }
                                }
                            }
                            if (expanded == tile.key) tile.module?.let { m ->
                                Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (s in m.settings) SettingRow(m, s)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(c.bg).border(1.dp, c.border, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Brand(skin, title, 24.dp)
            TopActions(topLabel, onTopAction, onClose)
        }
    }
}

// ------------------------------------------------------------------ módulos nos layouts antigos

/** Painel com os módulos/botões dos mods (layouts Dock, Lista, Grade e Barra). */
@Composable
fun SkinModulesPanel(skin: CmodSkins.Skin?, tiles: List<SkinTile>, modifier: Modifier = Modifier) {
    val colors = remember(skin) { SkinColors(skin?.theme) }
    var settingsOf by remember { mutableStateOf<CmodSkins.Item?>(null) }
    var query by remember { mutableStateOf("") }
    CompositionLocalProvider(LocalSkin provides colors) {
        Box(modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                SearchField(query, { query = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(240.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tiles.filter { it.module != null && matches(it, query) }, key = { it.key }) { SidebarRow(it) { m -> settingsOf = m } }
                }
            }
            settingsOf?.let { item ->
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { settingsOf = null }, contentAlignment = Alignment.Center) {
                    SkinSettings(item, { settingsOf = null }, Modifier.widthIn(max = 420.dp).fillMaxWidth(0.92f))
                }
            }
        }
    }
}

@Suppress("unused")
private val keepImports = listOf(ColorFilter::class)
