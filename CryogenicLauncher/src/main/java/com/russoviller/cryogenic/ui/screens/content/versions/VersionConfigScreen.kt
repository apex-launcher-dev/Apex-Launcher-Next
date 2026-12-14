/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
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

package com.russoviller.cryogenic.ui.screens.content.versions

import android.os.Build
import android.os.Vibrator
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.russoviller.cryogenic.ui.components.CryoRamInputDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.control.ControlManager
import com.russoviller.cryogenic.game.horizon.HorizonBridge
import com.russoviller.cryogenic.game.horizon.HorizonPrepareDialog
import com.russoviller.cryogenic.game.launch.RuntimeMode
import com.russoviller.cryogenic.game.multirt.RuntimesManager
import com.russoviller.cryogenic.game.plugin.driver.DriverPluginManager
import com.russoviller.cryogenic.game.renderer.ConfigurableRenderer
import com.russoviller.cryogenic.game.renderer.Renderers
import com.russoviller.cryogenic.game.support.touch_controller.VibrationHandler
import com.russoviller.cryogenic.game.version.installed.GraphicsApi
import com.russoviller.cryogenic.game.version.installed.SettingState
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.game.version.installed.VersionConfig
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.setting.unit.floatRange
import com.russoviller.cryogenic.setting.unit.getOrMin
import com.russoviller.cryogenic.ui.AndroidStringText
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.base.BaseScreen
import com.russoviller.cryogenic.ui.components.AnimatedDirection
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.IDItem
import com.russoviller.cryogenic.ui.components.LocalCryoUltra
import com.russoviller.cryogenic.ui.components.SimpleTextInputField
import com.russoviller.cryogenic.ui.components.UltraActionCard
import com.russoviller.cryogenic.ui.components.UltraGreen
import com.russoviller.cryogenic.ui.components.UltraHeader
import com.russoviller.cryogenic.ui.components.UltraIconButton
import com.russoviller.cryogenic.ui.components.UltraIconTile
import com.russoviller.cryogenic.ui.components.UltraRed
import com.russoviller.cryogenic.ui.components.UltraSegmented
import com.russoviller.cryogenic.ui.components.animated
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGradient
import com.russoviller.cryogenic.ui.components.rememberAnimatedContext
import com.russoviller.cryogenic.ui.components.rememberUltraPress
import com.russoviller.cryogenic.ui.components.ultraInset
import com.russoviller.cryogenic.ui.components.ultraPanel
import com.russoviller.cryogenic.ui.components.ultraShape
import com.russoviller.cryogenic.ui.screens.NestedNavKey
import com.russoviller.cryogenic.ui.screens.NormalNavKey
import com.russoviller.cryogenic.ui.screens.TitledNavKey
import com.russoviller.cryogenic.ui.screens.content.elements.MemoryPreview
import com.russoviller.cryogenic.ui.screens.content.elements.MicrophoneCheckOperation
import com.russoviller.cryogenic.ui.screens.content.elements.MicrophoneCheckState
import com.russoviller.cryogenic.ui.screens.content.settings.DriverSummaryLayout
import com.russoviller.cryogenic.ui.screens.content.settings.RendererConfigDialog
import com.russoviller.cryogenic.ui.screens.content.settings.RendererSummaryLayout
import com.russoviller.cryogenic.utils.logging.Logger
import com.russoviller.cryogenic.utils.platform.getMaxMemoryForSettings
import com.russoviller.cryogenic.utils.string.getMessageOrToString
import com.russoviller.cryogenic.utils.string.isNotEmptyOrBlank
import com.russoviller.cryogenic.viewmodel.ErrorViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "VersionConfigScreen"

/** 页面退出后的配置保存作用域 */
private val configSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Valores mostrados no painel "Loadout" (atualizam junto com as escolhas). */
private class ConfigUiState(config: VersionConfig) {
    var renderer by mutableStateOf(config.renderer)
    var driver by mutableStateOf(config.driver)
    var graphicsApi by mutableStateOf(config.graphicsApi?.name ?: "")
    var control by mutableStateOf(config.control)
    var java by mutableStateOf(config.javaRuntime)
    var ram by mutableIntStateOf(config.ramAllocation)
    var runtimeMode by mutableStateOf(config.runtimeMode ?: RuntimeMode.JAVA_JVM)
}

@Composable
fun VersionConfigScreen(
    mainScreenKey: TitledNavKey?,
    versionsScreenKey: TitledNavKey?,
    version: Version,
    backToMainScreen: () -> Unit,
    onCheckVulkan: (Version) -> Unit,
    showToast: (AndroidStringText) -> Unit,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    if (!version.isValid()) {
        backToMainScreen()
        return
    }

    BaseScreen(
        levels1 = listOf(
            Pair(NestedNavKey.VersionSettings::class.java, mainScreenKey)
        ),
        Triple(NormalNavKey.Versions.Config, versionsScreenKey, false)
    ) { isVisible ->
        val config = version.getVersionConfig()
        //标记本次是否修改过配置
        var configDirty by remember { mutableStateOf(false) }
        val ui = remember(config) { ConfigUiState(config) }
        val options = rememberConfigOptions()

        //salva sozinho logo depois de cada mudança (e ao sair/esconder a tela), sem depender de fechar o app
        var saveTick by remember { mutableIntStateOf(0) }
        val markDirty: () -> Unit = { configDirty = true; saveTick++ }
        LaunchedEffect(saveTick) {
            if (saveTick == 0) return@LaunchedEffect
            kotlinx.coroutines.delay(400)
            if (configDirty) {
                configDirty = false
                saveConfigAsync(config, submitError)
            }
        }
        LaunchedEffect(isVisible) {
            if (!isVisible && configDirty) {
                configDirty = false
                saveConfigAsync(config, submitError)
            }
        }
        DisposableEffect(version) {
            onDispose {
                if (configDirty) {
                    // 页面退出时统一进行保存
                    saveConfigAsync(config, submitError)
                }
            }
        }

        CompositionLocalProvider(LocalCryoUltra provides true, LocalContentColor provides CryoGlassColors.Frost) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val railCtx = rememberAnimatedContext(isVisible = isVisible)
                LoadoutRail(
                    modifier = Modifier
                        .width(250.dp)
                        .fillMaxHeight()
                        .animated(railCtx, from = AnimatedDirection.Left),
                    version = version,
                    ui = ui,
                    options = options,
                    onCheckVulkan = { onCheckVulkan(version) }
                )
                val ctx = rememberAnimatedContext(isVisible = isVisible)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .animated(ctx)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VersionConfigs(
                        config = config,
                        ui = ui,
                        options = options,
                        onConfigChanged = markDirty
                    )
                    GameConfigs(
                        config = config,
                        ui = ui,
                        options = options,
                        onConfigChanged = markDirty
                    )
                    SupportConfigs(
                        config = config,
                        onConfigChanged = markDirty,
                        onCheckVulkan = { onCheckVulkan(version) },
                        showToast = showToast
                    )
                }
            }
        }
    }
}

/** Listas de opções (renderizadores, drivers, API gráfica, controles e Java). */
private class ConfigOptions(
    val renderers: List<IDItem>,
    val drivers: List<IDItem>,
    val graphics: List<IDItem>,
    val controls: List<IDItem>,
    val javas: List<IDItem>
) {
    fun titleOf(list: List<IDItem>, id: String): String = (list.find { it.id == id } ?: list.first()).title
}

@Composable
private fun rememberConfigOptions(): ConfigOptions {
    val renderers = Renderers.getRenderers()
    val drivers = DriverPluginManager.getDriverList()
    val defaultGraphicsTitle = stringResource(R.string.settings_game_graphics_api_default)
    val defaultOpenGLTitle = stringResource(R.string.settings_game_graphics_api_default_opengl)
    val controls by ControlManager.dataList.collectAsStateWithLifecycle()
    val unspecifiedName = stringResource(R.string.generic_unspecified)
    return ConfigOptions(
        renderers = getIDList(renderers) { IDItem(it.getUniqueIdentifier(), it.getRendererName()) },
        drivers = getIDList(drivers) { IDItem(it.id, it.name) },
        graphics = getIDList(GraphicsApi.entries) {
            val title = when (it) {
                GraphicsApi.DEFAULT -> defaultGraphicsTitle
                GraphicsApi.DEFAULT_OPENGL -> defaultOpenGLTitle
                else -> it.displayName
            }
            IDItem(it.name, title)
        },
        controls = getIDList(controls.filter { it.isSupport }) {
            IDItem(
                it.file.name,
                it.controlLayout.info.name.translate().takeIf { name -> name.isNotEmptyOrBlank() } ?: unspecifiedName
            )
        },
        javas = getIDList(RuntimesManager.getRuntimes().filter { it.isCompatible() }) { IDItem(it.name, it.name) }
    )
}

/**
 * Painel lateral "Loadout": como a versão vai rodar, num relance (renderizador, driver,
 * API gráfica, controles, Java e memória), e os testes rápidos.
 */
@Composable
private fun LoadoutRail(
    modifier: Modifier,
    version: Version,
    ui: ConfigUiState,
    options: ConfigOptions,
    onCheckVulkan: () -> Unit
) {
    Column(
        modifier = modifier
            .ultraPanel(shape = ultraShape(24.dp, 8.dp))
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UltraIconTile(icon = R.drawable.ic_cryo_layers, size = 46.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CONFIG // LOADOUT",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.5.sp, fontSize = 9.sp),
                    color = CryoGlassColors.Ice,
                    maxLines = 1
                )
                Text(
                    text = version.getVersionName(),
                    style = MaterialTheme.typography.titleMedium.copy(brush = Brush.horizontalGradient(listOf(Color.White, CryoGlassColors.Ice))),
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        LoadoutLine(R.drawable.ic_bolt, stringResource(R.string.versions_config_runtime_engine), stringResource(ui.runtimeMode.labelRes), ui.runtimeMode == RuntimeMode.JAVA_JVM)
        LoadoutLine(R.drawable.ic_cryo_brush, stringResource(R.string.versions_config_renderer), options.titleOf(options.renderers, ui.renderer), ui.renderer.isEmpty())
        LoadoutLine(R.drawable.ic_memory, stringResource(R.string.versions_config_vulkan_driver), options.titleOf(options.drivers, ui.driver), ui.driver.isEmpty())
        LoadoutLine(R.drawable.ic_bolt, stringResource(R.string.settings_game_graphics_api_title), options.titleOf(options.graphics, ui.graphicsApi), ui.graphicsApi.isEmpty())
        LoadoutLine(R.drawable.ic_cryo_gamepad, stringResource(R.string.versions_config_control), options.titleOf(options.controls, ui.control), ui.control.isEmpty())
        LoadoutLine(R.drawable.ic_java, stringResource(R.string.settings_game_java_runtime_title), options.titleOf(options.javas, ui.java), ui.java.isEmpty())
        LoadoutLine(
            R.drawable.ic_memory,
            stringResource(R.string.settings_game_java_memory_title),
            if (ui.ram > 0) "${ui.ram} MB" else stringResource(R.string.generic_follow_global),
            ui.ram <= 0
        )
        UltraActionCard(
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_bolt,
            title = stringResource(R.string.game_vulkan_check_title),
            onClick = onCheckVulkan
        )
    }
}

@Composable
private fun LoadoutLine(@DrawableRes icon: Int, label: String, value: String, followGlobal: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ultraInset(shape = ultraShape(12.dp, 4.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            painter = painterResource(icon),
            contentDescription = null,
            tint = CryoGlassColors.Ice
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, fontSize = 9.sp),
                color = CryoGlassColors.Ice.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (followGlobal) CryoGlassColors.Frost.copy(alpha = 0.7f) else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Seção da tela (painel com cabeçalho). */
@Composable
private fun UltraSection(
    @DrawableRes icon: Int,
    kicker: String,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ultraPanel()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        UltraHeader(icon = icon, kicker = kicker, title = title)
        content()
    }
}

/**
 * Opção com título e descrição em cima e o controle embaixo, na largura toda
 * (lado a lado o texto ficava espremido, uma sílaba por linha, em telas estreitas).
 */
@Composable
private fun OptionRow(
    title: String,
    summary: String?,
    modifier: Modifier = Modifier,
    control: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .ultraInset()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Color.White)
            summary?.let {
                Text(text = it, style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost.copy(alpha = 0.75f))
            }
        }
        control()
    }
}

/** Seguir global / Ativar / Desativar com indicador deslizante. */
@Composable
private fun TriStateRow(
    title: String,
    summary: String,
    current: SettingState,
    onChange: (SettingState) -> Unit
) {
    var value by remember { mutableStateOf(current) }
    OptionRow(title = title, summary = summary) {
        UltraSegmented(
            modifier = Modifier.fillMaxWidth(),
            options = SettingState.entries,
            selected = value,
            label = { stringResource(it.textRes) },
            onSelect = {
                value = it
                onChange(it)
            },
            dotColor = {
                when (it) {
                    SettingState.ENABLE -> UltraGreen
                    SettingState.DISABLE -> UltraRed
                    SettingState.FOLLOW_GLOBAL -> CryoGlassColors.Ice
                }
            }
        )
    }
}

/**
 * Bloco de escolha (renderizador, driver, API gráfica...): mostra o valor atual em destaque e
 * abre a janela de opções ao tocar.
 */
@Composable
private fun PickerTile(
    @DrawableRes icon: Int,
    label: String,
    value: String,
    followGlobal: Boolean,
    modifier: Modifier = Modifier,
    detail: (@Composable () -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val (source, scale) = rememberUltraPress()
    Column(
        modifier = modifier
            .heightIn(min = 104.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .ultraInset()
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UltraIconTile(icon = icon, size = 36.dp)
            Text(
                modifier = Modifier.weight(1f),
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, fontSize = 10.sp),
                color = CryoGlassColors.Ice,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            extra?.invoke()
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_arrow_drop_down_rounded),
                contentDescription = null,
                tint = CryoGlassColors.Ice
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = if (followGlobal) CryoGlassColors.Frost.copy(alpha = 0.75f) else Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        detail?.let {
            CompositionLocalProvider(LocalContentColor provides CryoGlassColors.Frost) { it() }
        }
    }
}

/** Janela de escolha: cartões com nome, detalhes e marcação da opção atual. */
@Composable
private fun UltraPickerDialog(
    @DrawableRes icon: Int,
    title: String,
    items: List<IDItem>,
    currentId: String,
    onDismiss: () -> Unit,
    detail: (@Composable (IDItem) -> Unit)? = null,
    onPick: (IDItem) -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalCryoUltra provides true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .heightIn(max = 560.dp)
                    .ultraPanel()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UltraHeader(icon = icon, kicker = "SELECT // ${items.size}", title = title) {
                    UltraIconButton(icon = R.drawable.ic_close, onClick = onDismiss, size = 36.dp)
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 230.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        val selected = item.id == currentId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .ultraInset(selected = selected)
                                .clickable {
                                    onPick(item)
                                    onDismiss()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                detail?.let {
                                    CompositionLocalProvider(LocalContentColor provides CryoGlassColors.Frost) { it(item) }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (selected) Modifier.cryoBackground(cryoGradient())
                                        else Modifier.border(1.5.dp, CryoGlassColors.Ice.copy(alpha = 0.5f), CircleShape)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) Icon(
                                    modifier = Modifier.size(15.dp),
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = CryoGlassColors.Deep
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Duas colunas de blocos (ou uma, se a tela for estreita). */
@Composable
private fun TwoColumns(vararg blocks: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 520.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.toList().chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun VersionConfigs(
    config: VersionConfig,
    ui: ConfigUiState,
    options: ConfigOptions,
    onConfigChanged: () -> Unit
) {
    val renderers = Renderers.getRenderers()
    val drivers = DriverPluginManager.getDriverList()
    var picker by remember { mutableStateOf<String?>(null) }
    val configurableRenderer = remember(ui.renderer) {
        if (ui.renderer.isNotEmpty()) {
            renderers.filterIsInstance<ConfigurableRenderer>()
                .find { it.getUniqueIdentifier() == ui.renderer }
                ?.takeIf { it.configSpec.entries.isNotEmpty() }
        } else null
    }
    var showConfigDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var horizonTick by remember { mutableIntStateOf(0) }
    var showHorizonPrepareDialog by remember { mutableStateOf(false) }
    val horizonNativePresent = remember(context, horizonTick) { HorizonBridge.isNativeRuntimeAvailable(context) }
    val horizonDataReady = remember(context, horizonTick) { HorizonBridge.isResourcesPrepared(context) }
    val horizonVersionReady = remember(horizonNativePresent, horizonDataReady) { horizonNativePresent && horizonDataReady }

    if (showHorizonPrepareDialog) {
        HorizonPrepareDialog(
            context = context,
            onDismiss = {
                showHorizonPrepareDialog = false
                horizonTick++
            },
            onPrepared = {
                horizonTick++
            }
        )
    }

    UltraSection(R.drawable.ic_cryo_layers, "CONFIG // VERSION", stringResource(R.string.versions_config_version_settings)) {
        OptionRow(
            title = stringResource(R.string.versions_config_runtime_engine),
            summary = buildString {
                append(stringResource(R.string.versions_config_runtime_engine_summary))
                append('\n')
                append(
                    stringResource(
                        when {
                            !horizonNativePresent -> R.string.runtime_horizon_missing
                            horizonDataReady -> R.string.runtime_horizon_ready
                            else -> R.string.runtime_horizon_needs_data
                        }
                    )
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UltraSegmented(
                    modifier = Modifier.fillMaxWidth(),
                    options = RuntimeMode.entries,
                    selected = ui.runtimeMode,
                    label = { stringResource(it.labelRes) },
                    onSelect = { mode ->
                        ui.runtimeMode = mode
                        if (config.runtimeMode != mode) {
                            config.runtimeMode = mode
                            configSaveScope.launch { runCatching { config.saveWithThrowable() } }
                            onConfigChanged()
                        }
                    },
                    dotColor = { mode ->
                        when (mode) {
                            RuntimeMode.JAVA_JVM -> CryoGlassColors.Ice
                            RuntimeMode.HORIZON_RUST -> if (horizonVersionReady) UltraGreen else UltraRed
                        }
                    }
                )
                androidx.compose.material3.OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = horizonNativePresent,
                    onClick = { showHorizonPrepareDialog = true }
                ) {
                    Text(
                        text = stringResource(
                            if (horizonDataReady) R.string.horizon_reverify_button
                            else R.string.horizon_prepare_button
                        )
                    )
                }
            }
        }
        TriStateRow(
            title = stringResource(R.string.versions_config_isolation_title),
            summary = stringResource(R.string.versions_config_isolation_summary),
            current = config.isolationType,
            onChange = { type ->
                if (config.isolationType != type) {
                    config.isolationType = type
                    onConfigChanged()
                }
            }
        )
        TriStateRow(
            title = stringResource(R.string.settings_game_skip_game_integrity_check_title),
            summary = stringResource(R.string.settings_game_skip_game_integrity_check_summary),
            current = config.skipGameIntegrityCheck,
            onChange = { type ->
                if (config.skipGameIntegrityCheck != type) {
                    config.skipGameIntegrityCheck = type
                    onConfigChanged()
                }
            }
        )
        TwoColumns(
            { m ->
                PickerTile(
                    modifier = m,
                    icon = R.drawable.ic_cryo_brush,
                    label = stringResource(R.string.versions_config_renderer),
                    value = options.titleOf(options.renderers, ui.renderer),
                    followGlobal = ui.renderer.isEmpty(),
                    detail = renderers.find { it.getUniqueIdentifier() == ui.renderer }?.let { r -> { RendererSummaryLayout(r) } },
                    extra = configurableRenderer?.let {
                        {
                            UltraIconButton(
                                icon = R.drawable.ic_settings_filled,
                                onClick = { showConfigDialog = true },
                                filled = true,
                                size = 32.dp,
                                contentDescription = stringResource(R.string.settings_renderer_config_title)
                            )
                        }
                    },
                    onClick = { picker = "renderer" }
                )
            },
            { m ->
                PickerTile(
                    modifier = m,
                    icon = R.drawable.ic_memory,
                    label = stringResource(R.string.versions_config_vulkan_driver),
                    value = options.titleOf(options.drivers, ui.driver),
                    followGlobal = ui.driver.isEmpty(),
                    detail = drivers.find { it.id == ui.driver }?.let { d -> { DriverSummaryLayout(d) } },
                    onClick = { picker = "driver" }
                )
            },
            { m ->
                PickerTile(
                    modifier = m,
                    icon = R.drawable.ic_bolt,
                    label = stringResource(R.string.settings_game_graphics_api_title),
                    value = options.titleOf(options.graphics, ui.graphicsApi),
                    followGlobal = ui.graphicsApi.isEmpty(),
                    detail = {
                        Text(
                            text = stringResource(R.string.settings_game_graphics_api_summary),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = { picker = "graphics" }
                )
            },
            { m ->
                PickerTile(
                    modifier = m,
                    icon = R.drawable.ic_cryo_gamepad,
                    label = stringResource(R.string.versions_config_control),
                    value = options.titleOf(options.controls, ui.control),
                    followGlobal = ui.control.isEmpty(),
                    onClick = { picker = "control" }
                )
            }
        )
    }

    if (showConfigDialog && configurableRenderer != null) {
        RendererConfigDialog(
            renderer = configurableRenderer,
            versionFolder = config.getVersionPath(),
            onDismissRequest = { showConfigDialog = false }
        )
    }

    when (picker) {
        "renderer" -> UltraPickerDialog(
            icon = R.drawable.ic_cryo_brush,
            title = stringResource(R.string.versions_config_renderer),
            items = options.renderers,
            currentId = ui.renderer,
            onDismiss = { picker = null },
            detail = { item -> renderers.find { it.getUniqueIdentifier() == item.id }?.let { RendererSummaryLayout(it) } }
        ) { item ->
            if (config.renderer != item.id) {
                config.renderer = item.id
                ui.renderer = item.id
                onConfigChanged()
            }
        }
        "driver" -> UltraPickerDialog(
            icon = R.drawable.ic_memory,
            title = stringResource(R.string.versions_config_vulkan_driver),
            items = options.drivers,
            currentId = ui.driver,
            onDismiss = { picker = null },
            detail = { item -> drivers.find { it.id == item.id }?.let { DriverSummaryLayout(it) } }
        ) { item ->
            if (config.driver != item.id) {
                config.driver = item.id
                ui.driver = item.id
                onConfigChanged()
            }
        }
        "graphics" -> UltraPickerDialog(
            icon = R.drawable.ic_bolt,
            title = stringResource(R.string.settings_game_graphics_api_title),
            items = options.graphics,
            currentId = ui.graphicsApi,
            onDismiss = { picker = null }
        ) { item ->
            if (config.graphicsApi?.name != item.id) {
                config.graphicsApi = GraphicsApi.entries.find { it.name == item.id }
                ui.graphicsApi = item.id
                onConfigChanged()
            }
        }
        "control" -> UltraPickerDialog(
            icon = R.drawable.ic_cryo_gamepad,
            title = stringResource(R.string.versions_config_control),
            items = options.controls,
            currentId = ui.control,
            onDismiss = { picker = null }
        ) { item ->
            if (config.control != item.id) {
                config.control = item.id
                ui.control = item.id
                onConfigChanged()
            }
        }
    }
}

@Composable
private fun GameConfigs(
    config: VersionConfig,
    ui: ConfigUiState,
    options: ConfigOptions,
    onConfigChanged: () -> Unit
) {
    var javaPicker by remember { mutableStateOf(false) }
    UltraSection(R.drawable.ic_videogame_asset_outlined, "CONFIG // GAME", stringResource(R.string.versions_config_game_settings)) {
        TwoColumns(
            { m ->
                PickerTile(
                    modifier = m,
                    icon = R.drawable.ic_java,
                    label = stringResource(R.string.settings_game_java_runtime_title),
                    value = options.titleOf(options.javas, ui.java),
                    followGlobal = ui.java.isEmpty(),
                    detail = {
                        Text(
                            text = stringResource(R.string.versions_config_java_runtime_summary),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = { javaPicker = true }
                )
            },
            { m -> RamTile(modifier = m, config = config, ui = ui, onConfigChanged = onConfigChanged) }
        )

        var gameArgs by remember { mutableStateOf(config.gameArgs) }
        ArgsField(
            title = stringResource(R.string.versions_config_game_args_title),
            summary = stringResource(R.string.versions_config_game_args_summary),
            hint = stringResource(R.string.versions_config_disable_if_blank),
            value = gameArgs,
            onValueChange = { value ->
                gameArgs = value
                if (config.gameArgs != value) {
                    config.gameArgs = value
                    onConfigChanged()
                }
            }
        )
        var jvmArgs by remember { mutableStateOf(config.jvmArgs) }
        ArgsField(
            title = stringResource(R.string.settings_game_jvm_args_title),
            summary = stringResource(R.string.settings_game_jvm_args_summary),
            hint = stringResource(R.string.versions_config_follow_global_if_blank),
            value = jvmArgs,
            onValueChange = { value ->
                jvmArgs = value
                if (config.jvmArgs != value) {
                    config.jvmArgs = value
                    onConfigChanged()
                }
            }
        )
        var serverIp by remember { mutableStateOf(config.serverIp) }
        ArgsField(
            title = stringResource(R.string.versions_config_auto_join_server_ip_title),
            summary = stringResource(R.string.versions_config_auto_join_server_ip_summary),
            hint = stringResource(R.string.versions_config_disable_if_blank),
            value = serverIp,
            onValueChange = { value ->
                serverIp = value
                if (config.serverIp != value) {
                    config.serverIp = value
                    onConfigChanged()
                }
            }
        )
    }

    if (javaPicker) {
        UltraPickerDialog(
            icon = R.drawable.ic_java,
            title = stringResource(R.string.settings_game_java_runtime_title),
            items = options.javas,
            currentId = ui.java,
            onDismiss = { javaPicker = false }
        ) { item ->
            if (config.javaRuntime != item.id) {
                config.javaRuntime = item.id
                ui.java = item.id
                onConfigChanged()
            }
        }
    }
}

/** Memória: chave "seguir global" + barra com ajuste fino e prévia da RAM do aparelho. */
@Composable
private fun RamTile(
    modifier: Modifier,
    config: VersionConfig,
    ui: ConfigUiState,
    onConfigChanged: () -> Unit
) {
    val context = LocalContext.current
    val range = AllSettings.ramAllocation.floatRange.start..getMaxMemoryForSettings(context).toFloat()
    val defaultValue = AllSettings.ramAllocation.getOrMin()
    var custom by remember { mutableStateOf(config.ramAllocation >= range.start) }
    var value by remember {
        val v = config.ramAllocation.takeIf { it >= range.start } ?: defaultValue
        mutableIntStateOf(min(v, range.endInclusive.toInt()))
    }
    fun commit(v: Int) {
        config.ramAllocation = v
        ui.ram = v
        onConfigChanged()
    }
    Column(
        modifier = modifier
            .ultraInset()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UltraIconTile(icon = R.drawable.ic_memory, size = 36.dp)
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.settings_game_java_memory_title).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, fontSize = 10.sp),
                color = CryoGlassColors.Ice,
                maxLines = 2
            )
            Switch(
                checked = custom,
                onCheckedChange = {
                    custom = it
                    value = defaultValue
                    commit(if (it) value else -1)
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = CryoGlassColors.Ice,
                    checkedThumbColor = CryoGlassColors.Deep,
                    uncheckedTrackColor = CryoGlassColors.Deep,
                    uncheckedThumbColor = CryoGlassColors.Frost,
                    uncheckedBorderColor = CryoGlassColors.Ice.copy(alpha = 0.5f)
                )
            )
        }
        var typing by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = custom) { typing = true }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (custom) "$value MB" else stringResource(R.string.generic_follow_global),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = if (custom) FontFamily.Monospace else null),
                fontWeight = FontWeight.Black,
                color = if (custom) Color.White else CryoGlassColors.Frost.copy(alpha = 0.75f)
            )
            if (custom) Icon(
                modifier = Modifier.size(16.dp),
                painter = painterResource(R.drawable.ic_edit_filled),
                contentDescription = stringResource(R.string.cryo_ram_type_title),
                tint = CryoGlassColors.Ice
            )
        }
        if (typing) {
            CryoRamInputDialog(
                current = value,
                min = range.start.toInt(),
                max = range.endInclusive.toInt(),
                onConfirm = { v -> value = v; commit(v) },
                onDismiss = { typing = false }
            )
        }
        Row(
            modifier = Modifier.alpha(if (custom) 1f else 0.4f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            UltraIconButton(icon = R.drawable.ic_remove, onClick = {
                value = (value - 64).coerceAtLeast(range.start.toInt()); commit(value)
            }, enabled = custom, size = 30.dp)
            Slider(
                modifier = Modifier.weight(1f),
                value = value.toFloat(),
                onValueChange = { value = it.roundToInt() },
                onValueChangeFinished = { commit(value) },
                valueRange = range,
                enabled = custom,
                colors = SliderDefaults.colors(
                    thumbColor = CryoGlassColors.Ice,
                    activeTrackColor = CryoGlassColors.Ice,
                    inactiveTrackColor = CryoGlassColors.Ice.copy(alpha = 0.18f)
                )
            )
            UltraIconButton(icon = R.drawable.ic_add, onClick = {
                value = (value + 64).coerceAtMost(range.endInclusive.toInt()); commit(value)
            }, enabled = custom, size = 30.dp)
        }
        AnimatedVisibility(visible = custom && value >= 256) {
            MemoryPreview(
                modifier = Modifier.fillMaxWidth(),
                preview = value.takeIf { it >= 256 }?.toDouble()
            )
        }
    }
}

@Composable
private fun ArgsField(
    title: String,
    summary: String,
    hint: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ultraInset()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UltraIconTile(icon = R.drawable.ic_terminal_outlined, size = 32.dp, muted = true)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Color.White)
                Text(text = summary, style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost.copy(alpha = 0.75f))
            }
        }
        SimpleTextInputField(
            modifier = Modifier.fillMaxWidth(),
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            contextPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
            textStyle = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontFamily = FontFamily.Monospace),
            hint = {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = CryoGlassColors.Frost.copy(alpha = 0.5f),
                    maxLines = 1
                )
            }
        )
    }
}

@Composable
private fun SupportConfigs(
    config: VersionConfig,
    onConfigChanged: () -> Unit,
    onCheckVulkan: () -> Unit,
    showToast: (AndroidStringText) -> Unit
) {
    val context = LocalContext.current
    val vibrator = remember(context) { context.getSystemService<Vibrator>() }
    var touchVibrateKind by remember { mutableStateOf(config.touchVibrateKind) }
    val effectiveVibrateKind = touchVibrateKind ?: VibrationHandler.VibrateKind.default
    var touchVibrateDuration by remember { mutableIntStateOf(config.touchVibrateDuration) }
    var microphoneState by remember { mutableStateOf<MicrophoneCheckState>(MicrophoneCheckState.None) }
    MicrophoneCheckOperation(
        state = microphoneState,
        changeState = { microphoneState = it },
        onShowToast = showToast,
    )

    UltraSection(R.drawable.ic_cryo_gamepad, "CONFIG // SUPPORT", stringResource(R.string.versions_config_support_settings)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .ultraInset()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = stringResource(R.string.versions_config_vibrate_kind_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Color.White)
            Text(text = stringResource(R.string.versions_config_vibrate_kind_summary), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost.copy(alpha = 0.75f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VibrationHandler.VibrateKind.entries.forEach { kind ->
                    val enabled = kind == VibrationHandler.VibrateKind.ONE_SHOT || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    val selected = kind == effectiveVibrateKind
                    Text(
                        modifier = Modifier
                            .alpha(if (enabled) 1f else 0.4f)
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (selected) Modifier.cryoBackground(cryoGradient())
                                else Modifier
                                    .background(CryoGlassColors.Deep.copy(alpha = 0.6f))
                                    .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            )
                            .clickable(enabled = enabled) {
                                touchVibrateKind = kind
                                vibrator?.let { v ->
                                    VibrationHandler.vibrate(vibrator = v, vibrateDuration = touchVibrateDuration, vibrateKind = kind)
                                }
                                if (config.touchVibrateKind != kind) {
                                    config.touchVibrateKind = kind
                                    onConfigChanged()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        text = stringResource(
                            when (kind) {
                                VibrationHandler.VibrateKind.ONE_SHOT -> R.string.vibrate_kind_one_shot
                                VibrationHandler.VibrateKind.CLICK -> R.string.vibrate_kind_click
                                VibrationHandler.VibrateKind.DOUBLE_CLICK -> R.string.vibrate_kind_double_click
                                VibrationHandler.VibrateKind.HEAVY_CLICK -> R.string.vibrate_kind_heavy_click
                                VibrationHandler.VibrateKind.TICK -> R.string.vibrate_kind_tick
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                        color = if (selected) CryoGlassColors.Deep else CryoGlassColors.Frost
                    )
                }
            }
            AnimatedVisibility(effectiveVibrateKind == VibrationHandler.VibrateKind.ONE_SHOT) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = stringResource(R.string.versions_config_vibrate_duration_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(text = stringResource(R.string.versions_config_vibrate_duration_summary), style = MaterialTheme.typography.labelSmall, color = CryoGlassColors.Frost.copy(alpha = 0.75f))
                        }
                        Text(
                            text = "$touchVibrateDuration ms",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Black,
                            color = CryoGlassColors.Ice
                        )
                    }
                    Slider(
                        value = touchVibrateDuration.toFloat(),
                        onValueChange = {
                            touchVibrateDuration = it.roundToInt()
                            config.touchVibrateDuration = touchVibrateDuration
                            onConfigChanged()
                        },
                        onValueChangeFinished = {
                            vibrator?.let { v ->
                                VibrationHandler.vibrate(vibrator = v, vibrateDuration = touchVibrateDuration, vibrateKind = touchVibrateKind)
                            }
                        },
                        valueRange = 80f..500f,
                        colors = SliderDefaults.colors(
                            thumbColor = CryoGlassColors.Ice,
                            activeTrackColor = CryoGlassColors.Ice,
                            inactiveTrackColor = CryoGlassColors.Ice.copy(alpha = 0.18f)
                        )
                    )
                }
            }
        }
        TwoColumns(
            { m ->
                UltraActionCard(
                    modifier = m,
                    icon = R.drawable.ic_bolt,
                    title = stringResource(R.string.game_vulkan_check_title),
                    subtitle = stringResource(R.string.game_vulkan_check_text),
                    onClick = onCheckVulkan
                )
            },
            { m ->
                UltraActionCard(
                    modifier = m,
                    icon = R.drawable.ic_terminal_outlined,
                    title = stringResource(R.string.versions_config_microphone_check_title),
                    subtitle = stringResource(R.string.versions_config_microphone_check_summary),
                    onClick = { microphoneState = MicrophoneCheckState.Start }
                )
            }
        )
    }
}

@Composable
private fun <E> getIDList(list: List<E>, toIDItem: (E) -> IDItem): List<IDItem> {
    return list.map {
        toIDItem(it)
    }.toMutableList().apply {
        add(0, IDItem("", stringResource(R.string.generic_follow_global)))
    }
}

private fun saveConfigAsync(
    config: VersionConfig,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    configSaveScope.launch {
        runCatching {
            config.saveWithThrowable()
        }.onFailure { e ->
            Logger.error(TAG, "Failed to save version config!", e)
            submitError(
                ErrorViewModel.ThrowableMessage(
                    title = androidText(R.string.versions_config_failed_to_save),
                    message = androidText(e.getMessageOrToString())
                )
            )
        }
    }
}
