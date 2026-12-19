/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * Modified by RussoViller for Cryogenic Launcher (unofficial modified version):
 * the multiplayer screen was redesigned (control deck + numbered step guide).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.russoviller.cryogenic.ui.screens.content

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.notification.NotificationManager
import com.russoviller.cryogenic.path.PathManager
import com.russoviller.cryogenic.path.URL_EASYTIER
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.terracotta.Terracotta
import com.russoviller.cryogenic.terracotta.TerracottaPrefs
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.base.BaseScreen
import com.russoviller.cryogenic.ui.components.CryoActionTile
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.CryoSegmentedTabs
import com.russoviller.cryogenic.ui.components.CryoToggleTile
import com.russoviller.cryogenic.ui.components.NotificationCheck
import com.russoviller.cryogenic.ui.components.OwnOutlinedTextField
import com.russoviller.cryogenic.ui.components.SimpleAlertDialog
import com.russoviller.cryogenic.ui.components.UltraChip
import com.russoviller.cryogenic.ui.components.UltraHeader
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGlass
import com.russoviller.cryogenic.ui.components.cryoGlassShape
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.components.verticalScrollWithBar
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.utils.file.shareFile
import com.russoviller.cryogenic.viewmodel.EventViewModel
import com.russoviller.cryogenic.viewmodel.ScreenBackStackViewModel
import com.russoviller.cryogenic.viewmodel.sendToast
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MultiplayerScreen(
    backScreenViewModel: ScreenBackStackViewModel,
    eventViewModel: EventViewModel
) {
    val context = LocalContext.current

    BaseScreen(
        screenKey = NormalNavKey.Multiplayer,
        currentKey = backScreenViewModel.mainScreen.currentKey
    ) { isVisible ->
        if (!isVisible) return@BaseScreen
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ControlDeck(
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight(),
                eventViewModel = eventViewModel,
                onShareLogs = {
                    val logFile = PathManager.FILE_TERRACOTTA_LOG
                    if (logFile.exists()) {
                        shareFile(context, logFile)
                    } else {
                        eventViewModel.sendToast(androidText(R.string.terracotta_export_log_share_null))
                    }
                }
            )
            GuidePanel(
                modifier = Modifier
                    .weight(0.56f)
                    .fillMaxHeight()
            )
        }
    }
}

private sealed interface MultiplayerOperation {
    data object None : MultiplayerOperation
    data object Notice : MultiplayerOperation
    /** Sem permissão de notificação: avisa o jogador */
    data object WarningNotification : MultiplayerOperation
}

@Composable
private fun MultiplayerOperation(
    operation: MultiplayerOperation,
    onChange: (MultiplayerOperation) -> Unit,
    onNoticeRead: () -> Unit,
    onNoticeRefused: () -> Unit
) {
    when (operation) {
        is MultiplayerOperation.None -> {}
        is MultiplayerOperation.Notice -> {
            SimpleAlertDialog(
                title = stringResource(R.string.generic_warning),
                text = stringResource(R.string.terracotta_status_uninitialized_desc),
                dismissByDialog = false,
                onDismiss = onNoticeRefused,
                onConfirm = onNoticeRead
            )
        }
        is MultiplayerOperation.WarningNotification -> {
            NotificationCheck(
                text = stringResource(R.string.notification_data_terracotta_message),
                onGranted = { onChange(MultiplayerOperation.None) },
                onIgnore = { onChange(MultiplayerOperation.None) },
                onDismiss = { onChange(MultiplayerOperation.None) }
            )
        }
    }
}

/**
 * Painel de controle: emblema animado com o estado, a chave principal, servidores próprios e ações.
 */
@Composable
internal fun ControlDeck(
    modifier: Modifier = Modifier,
    eventViewModel: EventViewModel,
    onShareLogs: () -> Unit
) {
    val context = LocalContext.current
    var operation by remember { mutableStateOf<MultiplayerOperation>(MultiplayerOperation.None) }

    MultiplayerOperation(
        operation = operation,
        onChange = { operation = it },
        onNoticeRead = {
            TerracottaPrefs.noticeVersion = Terracotta.TERRACOTTA_USER_NOTICE_VERSION
            operation = if (!NotificationManager.checkNotificationEnabled(context)) {
                MultiplayerOperation.WarningNotification
            } else {
                MultiplayerOperation.None
            }
        },
        onNoticeRefused = {
            AllSettings.enableTerracotta.save(false)
            operation = MultiplayerOperation.None
        }
    )

    val enabled = AllSettings.enableTerracotta.state
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .cryoGlass(shape = cryoGlassShape(24.dp), cornerRadius = 24.dp)
            .verticalScrollWithBar(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        UltraHeader(
            icon = R.drawable.ic_cryo_multiplayer,
            kicker = "CRYO // MULTIPLAYER",
            title = stringResource(R.string.terracotta)
        ) {
            UltraChip(text = if (enabled) "ON" else "OFF", solid = enabled)
        }

        //emblema: três jogadores num círculo, com anéis que pulsam quando o multiplayer está ligado
        LinkEmblem(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp),
            active = enabled
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            UltraChip(text = "P2P")
            UltraChip(text = "EasyTier", accent = CryoGlassColors.Aurora)
            UltraChip(text = "Terracotta")
        }

        CryoToggleTile(
            modifier = Modifier.fillMaxWidth(),
            iconRes = R.drawable.ic_cryo_multiplayer,
            title = stringResource(R.string.terracotta_enable),
            checked = enabled,
            onCheckedChange = { value ->
                AllSettings.enableTerracotta.save(value)
                if (value) {
                    when {
                        //ainda não leu o aviso
                        TerracottaPrefs.noticeVersion < Terracotta.TERRACOTTA_USER_NOTICE_VERSION -> {
                            operation = MultiplayerOperation.Notice
                        }
                        !NotificationManager.checkNotificationEnabled(context) -> {
                            operation = MultiplayerOperation.WarningNotification
                        }
                    }
                }
            }
        )

        //servidores (nós EasyTier) próprios
        val nodes = AllSettings.enableTerracottaNodes.state
        CryoToggleTile(
            modifier = Modifier.fillMaxWidth(),
            iconRes = R.drawable.ic_dns_outlined,
            title = stringResource(R.string.terracotta_custom_note_list),
            checked = nodes,
            enabled = enabled,
            onCheckedChange = { AllSettings.enableTerracottaNodes.save(it) }
        )
        AnimatedVisibility(visible = enabled && nodes) {
            OwnOutlinedTextField(
                modifier = Modifier.fillMaxWidth(),
                value = AllSettings.terracottaNodes.state,
                onValueChange = { AllSettings.terracottaNodes.save(it) },
                label = { Text(text = stringResource(R.string.terracotta_custom_note_list_hint)) },
                textStyle = MaterialTheme.typography.labelMedium,
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CryoActionTile(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                iconRes = R.drawable.ic_share_filled,
                title = stringResource(R.string.terracotta_export_log_share),
                enabled = enabled,
                onClick = onShareLogs
            )
            CryoActionTile(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                iconRes = R.drawable.ic_link,
                title = stringResource(R.string.terracotta_easytier),
                onClick = { eventViewModel.sendEvent(EventViewModel.Event.OpenLink(URL_EASYTIER)) }
            )
        }
    }
}

/**
 * Emblema da conexão: o ícone de três jogadores num orbe com degradê, três satélites girando numa
 * órbita e ondas saindo do centro (paradas e apagadas com o multiplayer desligado).
 */
@Composable
private fun LinkEmblem(modifier: Modifier, active: Boolean) {
    val transition = rememberInfiniteTransition(label = "mpEmblem")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "spin"
    )
    val wave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )
    val ice = CryoGlassColors.Ice
    val aurora = CryoGlassColors.Aurora
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = center
            val orb = 30.dp.toPx()
            val orbit = size.height * 0.44f
            val k = if (active) 1f else 0.35f
            //ondas
            if (active) {
                for (i in 0 until 2) {
                    val p = (wave + i * 0.5f) % 1f
                    drawCircle(
                        color = ice.copy(alpha = (1f - p) * 0.45f),
                        radius = orb + (orbit - orb) * p,
                        center = c,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
            //órbita tracejada em pontos
            val dots = 36
            for (i in 0 until dots) {
                val a = Math.toRadians((i * 360f / dots + spin * 0.25f).toDouble())
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f * k),
                    radius = 1.2.dp.toPx(),
                    center = Offset(c.x + cos(a).toFloat() * orbit, c.y + sin(a).toFloat() * orbit)
                )
            }
            //satélites (os jogadores conectados)
            for (i in 0 until 3) {
                val a = Math.toRadians((spin + i * 120f).toDouble())
                val p = Offset(c.x + cos(a).toFloat() * orbit, c.y + sin(a).toFloat() * orbit)
                val col = if (i == 1) aurora else ice
                drawCircle(
                    brush = Brush.radialGradient(listOf(col.copy(alpha = 0.55f * k), Color.Transparent), center = p, radius = 11.dp.toPx()),
                    radius = 11.dp.toPx(),
                    center = p
                )
                drawCircle(color = Color.White.copy(alpha = 0.95f * k), radius = 3.5.dp.toPx(), center = p)
                //linha de ligação até o centro
                drawLine(
                    brush = Brush.linearGradient(listOf(col.copy(alpha = 0.5f * k), Color.Transparent), start = p, end = c),
                    start = p,
                    end = c,
                    strokeWidth = 1.dp.toPx()
                )
            }
            //halo do orbe
            drawCircle(
                brush = Brush.radialGradient(listOf(ice.copy(alpha = 0.5f * k), Color.Transparent), center = c, radius = orb * 1.9f),
                radius = orb * 1.9f,
                center = c
            )
        }
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .then(
                    if (active) Modifier.cryoBackground(cryoGradient())
                    else Modifier
                        .background(CryoGlassColors.Deep.copy(alpha = 0.7f))
                        .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(34.dp),
                painter = painterResource(R.drawable.ic_cryo_multiplayer),
                contentDescription = null,
                tint = if (active) CryoGlassColors.Deep else CryoGlassColors.Ice
            )
        }
    }
}

/** Remove o "- " do começo das linhas do tutorial (aqui viram passos numerados). */
private fun String.stepText(): String = trim().removePrefix("-").trim()

/**
 * Guia: abas em pílula (Criar sala / Entrar numa sala / Aviso) e o conteúdo em passos numerados
 * ligados por uma linha, com as notas num quadro separado.
 */
@Composable
internal fun GuidePanel(modifier: Modifier = Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    Column(
        modifier = modifier
            .cryoGlass(shape = cryoGlassShape(24.dp), cornerRadius = 24.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CryoSegmentedTabs(
            titles = listOf(
                stringResource(R.string.terracotta_tutorial_host_tab),
                stringResource(R.string.terracotta_tutorial_guest_tab),
                stringResource(R.string.terracotta_confirm_title)
            ),
            selected = tab,
            onSelect = { tab = it }
        )
        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "mpGuide",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollWithBar(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (page) {
                    0 -> {
                        GuideKicker("01 // " + stringResource(R.string.terracotta_tutorial_host_tip).trimEnd(':'))
                        StepList(
                            listOf(
                                stringResource(R.string.terracotta_tutorial_step_enable_multiplayer),
                                stringResource(R.string.terracotta_tutorial_step_open_multiplayer_menu),
                                stringResource(R.string.terracotta_tutorial_host_step_become_host),
                                stringResource(R.string.terracotta_tutorial_host_step_open_lan),
                                stringResource(R.string.terracotta_tutorial_step_vpn_permission),
                                stringResource(R.string.terracotta_tutorial_host_step_copy_invite),
                                stringResource(R.string.terracotta_tutorial_host_step_send_invite)
                            )
                        )
                        NotesBox(
                            listOf(
                                stringResource(R.string.terracotta_tutorial_step_offline_account_support),
                                stringResource(R.string.terracotta_tutorial_step_interoperability)
                            )
                        )
                    }
                    1 -> {
                        GuideKicker("02 // " + stringResource(R.string.terracotta_tutorial_guest_tip).trimEnd(':'))
                        StepList(
                            listOf(
                                stringResource(R.string.terracotta_tutorial_step_enable_multiplayer),
                                stringResource(R.string.terracotta_tutorial_step_open_multiplayer_menu),
                                stringResource(R.string.terracotta_tutorial_guest_step_become_guest),
                                stringResource(R.string.terracotta_tutorial_step_vpn_permission),
                                stringResource(R.string.terracotta_tutorial_guest_step_join_room)
                            )
                        )
                        NotesBox(
                            listOf(
                                stringResource(R.string.terracotta_tutorial_step_offline_account_support),
                                stringResource(R.string.terracotta_tutorial_step_interoperability),
                                stringResource(R.string.terracotta_tutorial_guest_step_alternate_server)
                            )
                        )
                    }
                    else -> {
                        GuideKicker("03 // " + stringResource(R.string.terracotta_confirm_title))
                        NoticeTile(R.drawable.ic_description_outlined, stringResource(R.string.terracotta_confirm_software))
                        NoticeTile(R.drawable.ic_public, stringResource(R.string.terracotta_confirm_p2p))
                        NoticeTile(R.drawable.ic_warning_outlined, stringResource(R.string.terracotta_confirm_law))
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideKicker(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, shadow = null),
            fontWeight = FontWeight.Bold,
            color = CryoGlassColors.Ice,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.5f), Color.Transparent)))
        )
    }
}

/** Passos numerados: número num círculo com degradê e uma linha ligando um passo ao próximo. */
@Composable
private fun StepList(steps: List<String>) {
    Column {
        steps.forEachIndexed { index, raw ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(30.dp)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .cryoBackground(cryoGradient()),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace, shadow = null),
                            fontWeight = FontWeight.Black,
                            color = CryoGlassColors.Deep
                        )
                    }
                    if (index < steps.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .weight(1f)
                                .clip(CircleShape)
                                .background(Brush.verticalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.7f), CryoGlassColors.Aurora.copy(alpha = 0.25f))))
                        )
                    }
                }
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 5.dp, bottom = if (index < steps.lastIndex) 14.dp else 2.dp),
                    text = raw.stepText(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
            }
        }
    }
}

/** Quadro de notas: ícone de informação e os itens com marcador de gelo. */
@Composable
private fun NotesBox(notes: List<String>) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(CryoGlassColors.Aurora.copy(alpha = 0.16f), CryoGlassColors.Ice.copy(alpha = 0.06f))))
            .border(1.dp, CryoGlassColors.Aurora.copy(alpha = 0.45f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                modifier = Modifier.size(18.dp),
                painter = painterResource(R.drawable.ic_info_outlined),
                contentDescription = null,
                tint = CryoGlassColors.Aurora
            )
            Text(
                text = stringResource(R.string.terracotta_tutorial_note_title).trimEnd(':'),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
        }
        notes.forEach { note ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(CryoGlassColors.Ice)
                )
                Text(
                    modifier = Modifier.weight(1f),
                    text = note.stepText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CryoGlassColors.Frost
                )
            }
        }
    }
}

/** Item do aviso: ícone num quadradinho arredondado e o texto. */
@Composable
private fun NoticeTile(icon: Int, text: String) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.3f), shape)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .cryoBackground(cryoGradient()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                modifier = Modifier.size(18.dp),
                painter = painterResource(icon),
                contentDescription = null,
                tint = CryoGlassColors.Deep
            )
        }
        Text(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp),
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White
        )
        Spacer(Modifier.width(0.dp))
    }
}
