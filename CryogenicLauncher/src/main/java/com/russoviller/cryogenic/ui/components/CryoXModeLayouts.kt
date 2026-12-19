package com.russoviller.cryogenic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.cmod.api.CryoMenuEntry
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle

/** Um botão do menu com o grupo dele (para os layouts dos CryoMods). */
class XModeItem(val id: String, val button: XModeButton, val group: String)

/** Ids estáveis para os botões (os sem id ganham um a partir do nome). */
fun xmodeItems(
    left: List<XModeButton>,
    right: List<XModeButton>,
    more: List<XModeButton>,
    center: XModeButton?
): List<XModeItem> {
    val used = HashSet<String>()
    fun idOf(b: XModeButton): String {
        val base = b.id ?: ("cryo." + b.label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "item" })
        var id = base
        var n = 2
        while (!used.add(id)) id = "${base}_${n++}"
        return id
    }
    val out = ArrayList<XModeItem>()
    center?.let { out += XModeItem(idOf(it), it, CryoMenuEntry.GROUP_CENTER) }
    left.forEach { out += XModeItem(idOf(it), it, CryoMenuEntry.GROUP_LEFT) }
    right.forEach { out += XModeItem(idOf(it), it, CryoMenuEntry.GROUP_RIGHT) }
    more.forEach { out += XModeItem(idOf(it), it, CryoMenuEntry.GROUP_MORE) }
    return out
}

private fun styleRadius(style: CryoMenuStyle?, def: Dp): Dp =
    style?.cornerRadiusDp?.takeIf { it >= 0f }?.coerceIn(4f, 40f)?.dp ?: def

private fun panelBrush(style: CryoMenuStyle?): Brush {
    val top = style?.backgroundTop?.takeIf { it != 0 }?.let { Color(it) } ?: CryoGlassColors.Navy.copy(alpha = 0.94f)
    val bottom = style?.backgroundBottom?.takeIf { it != 0 }?.let { Color(it) } ?: CryoGlassColors.Deep.copy(alpha = 0.96f)
    return Brush.verticalGradient(listOf(top, bottom))
}

private fun textColor(style: CryoMenuStyle?): Color = style?.text?.takeIf { it != 0 }?.let { Color(it) } ?: Color.White

@Composable
private fun ItemIcon(button: XModeButton, size: Dp, active: Boolean) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (button.danger) Modifier.background(Color(0xFFFF4D6A).copy(alpha = 0.25f)).border(1.dp, Color(0xFFFF4D6A), CircleShape)
                else if (active) Modifier.cryoBackground(cryoGradient())
                else Modifier.background(Color.White.copy(alpha = 0.08f)).border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), CircleShape)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            modifier = Modifier.size(size * 0.52f),
            painter = painterResource(button.iconRes),
            contentDescription = null,
            tint = when {
                button.danger -> Color(0xFFFF8095)
                active -> CryoGlassColors.Deep
                else -> CryoGlassColors.Ice
            }
        )
    }
}

/** Layout Lista: uma coluna com os botões e os nomes, na esquerda da tela. */
@Composable
fun XModeListLayout(
    items: List<XModeItem>,
    style: CryoMenuStyle?,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onOpen: (XModeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val radius = styleRadius(style, 22.dp)
    val shape = RoundedCornerShape(radius)
    val text = textColor(style)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 220.dp, max = 280.dp)
            .padding(10.dp)
            .clip(shape)
            .background(panelBrush(style))
            .border(1.dp, Brush.verticalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.7f), CryoGlassColors.Aurora.copy(alpha = 0.25f))), shape)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
            .padding(10.dp)
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 3.sp),
            fontWeight = FontWeight.Black,
            color = CryoGlassColors.Ice
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (item in items) {
                val b = item.button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((radius.value * 0.6f).coerceAtLeast(8f).dp))
                        .background(if (b.active) CryoGlassColors.Ice.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable(enabled = b.enabled) { onOpen(item) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ItemIcon(b, 30.dp, b.active)
                    Text(
                        text = b.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((radius.value * 0.6f).coerceAtLeast(8f).dp))
                .background(Color(0xFFFF4D6A).copy(alpha = 0.16f))
                .border(1.dp, Color(0xFFFF4D6A).copy(alpha = 0.6f), RoundedCornerShape((radius.value * 0.6f).coerceAtLeast(8f).dp))
                .clickable(onClick = onTopAction)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(painter = painterResource(R.drawable.ic_close), contentDescription = null, tint = Color(0xFFFF8095), modifier = Modifier.size(18.dp))
            Text(text = topLabel, color = Color(0xFFFF8095), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Layout Grade: blocos no centro da tela. */
@Composable
fun XModeGridLayout(
    items: List<XModeItem>,
    style: CryoMenuStyle?,
    title: String,
    topLabel: String,
    onTopAction: () -> Unit,
    onOpen: (XModeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val radius = styleRadius(style, 24.dp)
    val shape = RoundedCornerShape(radius)
    val tileShape = RoundedCornerShape((radius.value * 0.7f).coerceAtLeast(8f).dp)
    val text = textColor(style)
    Column(
        modifier = modifier
            .widthIn(max = 620.dp)
            .fillMaxWidth(0.86f)
            .clip(shape)
            .background(panelBrush(style))
            .border(1.dp, Brush.verticalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.7f), CryoGlassColors.Aurora.copy(alpha = 0.25f))), shape)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 3.sp),
                fontWeight = FontWeight.Black,
                color = CryoGlassColors.Ice
            )
            Text(
                text = topLabel,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFFF4D6A).copy(alpha = 0.18f))
                    .clickable(onClick = onTopAction)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                color = Color(0xFFFF8095),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium
            )
        }
        Spacer(Modifier.height(10.dp))
        val columns = 5
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (row in items.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (item in row) {
                        val b = item.button
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(tileShape)
                                .background(if (b.active) CryoGlassColors.Ice.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                                .border(1.dp, CryoGlassColors.Ice.copy(alpha = if (b.active) 0.7f else 0.25f), tileShape)
                                .clickable(enabled = b.enabled) { onOpen(item) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ItemIcon(b, 34.dp, b.active)
                            Text(
                                text = b.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Layout Barra: fileira de botões redondos embaixo, rola para o lado. */
@Composable
fun XModeBarLayout(
    items: List<XModeItem>,
    style: CryoMenuStyle?,
    title: String,
    onTopAction: () -> Unit,
    onOpen: (XModeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val radius = styleRadius(style, 30.dp)
    val shape = RoundedCornerShape(radius)
    val text = textColor(style)
    val showLabels = style?.showLabels ?: true
    Row(
        modifier = modifier
            .padding(bottom = 10.dp)
            .widthIn(max = 900.dp)
            .clip(shape)
            .background(panelBrush(style))
            .border(1.dp, Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.7f), CryoGlassColors.Aurora.copy(alpha = 0.4f))), shape)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(end = 10.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp),
            fontWeight = FontWeight.Black,
            color = CryoGlassColors.Ice
        )
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (item in items) {
                val b = item.button
                Column(
                    modifier = Modifier
                        .width(if (showLabels) 64.dp else 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = b.enabled) { onOpen(item) }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ItemIcon(b, 40.dp, b.active)
                    if (showLabels) Text(
                        text = b.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0xFFFF4D6A).copy(alpha = 0.2f))
                .border(1.dp, Color(0xFFFF4D6A), CircleShape)
                .clickable(onClick = onTopAction),
            contentAlignment = Alignment.Center
        ) {
            Icon(painter = painterResource(R.drawable.ic_close), contentDescription = null, tint = Color(0xFFFF8095), modifier = Modifier.size(20.dp))
        }
    }
}
