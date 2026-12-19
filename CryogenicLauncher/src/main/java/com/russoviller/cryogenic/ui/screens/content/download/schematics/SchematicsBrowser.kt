package com.russoviller.cryogenic.ui.screens.content.download.schematics

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.version.installed.Version
import com.russoviller.cryogenic.schematics.CryoSchematics
import com.russoviller.cryogenic.schematics.CryoSchematics.SchematicPost
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.cryoBackground
import com.russoviller.cryogenic.ui.components.cryoGlass
import com.russoviller.cryogenic.ui.components.cryoGradient
import kotlinx.coroutines.launch
import java.util.Locale

/** Categorias do catálogo (ids do site) com ícone e nome traduzido. */
private class SchemCategory(val id: String, val icon: Int, val label: Int)

private val CATEGORIES = listOf(
    SchemCategory("FARMS", R.drawable.ic_cmenu_paw, R.string.cryo_schem_cat_farms),
    SchemCategory("CONTRAPTIONS", R.drawable.ic_settings_filled, R.string.cryo_schem_cat_contraptions),
    SchemCategory("MEGA_BUILDS", R.drawable.ic_cmenu_cube, R.string.cryo_schem_cat_mega),
    SchemCategory("HANGOUT_BASES", R.drawable.ic_home_filled, R.string.cryo_schem_cat_hangout),
    SchemCategory("STASHES", R.drawable.ic_package_2_outlined, R.string.cryo_schem_cat_stashes),
    SchemCategory("REGEARS", R.drawable.ic_cmenu_sword, R.string.cryo_schem_cat_regears),
    SchemCategory("GAMBLING_BASES", R.drawable.ic_star_filled, R.string.cryo_schem_cat_gambling)
)

private fun sortLabel(s: CryoSchematics.Sort): Int = when (s) {
    CryoSchematics.Sort.TRENDING -> R.string.cryo_schem_sort_trending
    CryoSchematics.Sort.NEWEST -> R.string.cryo_schem_sort_newest
    CryoSchematics.Sort.DOWNLOADS -> R.string.cryo_schem_sort_downloads
    CryoSchematics.Sort.LIKES -> R.string.cryo_schem_sort_likes
    CryoSchematics.Sort.RATED -> R.string.cryo_schem_sort_rated
}

private fun sortIcon(s: CryoSchematics.Sort): Int = when (s) {
    CryoSchematics.Sort.TRENDING -> R.drawable.ic_bolt
    CryoSchematics.Sort.NEWEST -> R.drawable.ic_schedule_outlined
    CryoSchematics.Sort.DOWNLOADS -> R.drawable.ic_download_2_filled
    CryoSchematics.Sort.LIKES -> R.drawable.ic_favorite_filled
    CryoSchematics.Sort.RATED -> R.drawable.ic_star_filled
}

internal fun compact(v: Int): String = when {
    v >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", v / 1_000_000f).replace(".0M", "M")
    v >= 1_000 -> String.format(Locale.ROOT, "%.1fk", v / 1_000f).replace(".0k", "k")
    else -> v.toString()
}

/** Texto claro do tema (legível em qualquer cor). */
private val accentText: Color @Composable get() = lerp(CryoGlassColors.Ice, Color.White, 0.45f)

/**
 * Navegador de schematics: pesquisa, fontes, categorias e ordem; grade com as fotos; detalhes com
 * galeria, números, materiais e o botão de baixar para a pasta schematics da versão.
 *
 * @param compact painel de dentro do jogo (filtros em linhas em vez da coluna lateral)
 */
@Composable
fun SchematicsBrowser(version: Version?, compact: Boolean, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CryoSchematics.load() }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var sortName by rememberSaveable { mutableStateOf(CryoSchematics.Sort.TRENDING.name) }
    val sort = CryoSchematics.Sort.valueOf(sortName)
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val all = CryoSchematics.posts
    val sources = CryoSchematics.enabledSources
    val shown = remember(all, query, category, sort, sources) { CryoSchematics.filter(all, query, category, sort) }
    val counts = remember(all, sources) {
        all.filter { sources.isEmpty() || it.source in sources }.groupingBy { it.category }.eachCount()
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query, category, sort, sources) { gridState.requestScrollToItem(0) }

    Box(modifier = modifier.fillMaxSize()) {
        if (compact) {
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchCapsule(query, { query = it }, Modifier.weight(1f))
                    RefreshButton { CryoSchematics.load(force = true) }
                }
                ChipRow {
                    Pill(stringResource(R.string.cryo_schem_cat_all), R.drawable.ic_cryo_view_grid, category == null, counts.values.sum()) { category = null }
                    CATEGORIES.forEach { c ->
                        val n = counts[c.id] ?: 0
                        if (n > 0) Pill(stringResource(c.label), c.icon, category == c.id, n) { category = if (category == c.id) null else c.id }
                    }
                }
                ChipRow {
                    CryoSchematics.Sort.entries.forEach { s -> Pill(stringResource(sortLabel(s)), sortIcon(s), sort == s, null) { sortName = s.name } }
                    CryoSchematics.sources.forEach { src -> SourcePill(src) }
                }
                Results(shown, version, compact = true, gridState = gridState, modifier = Modifier.weight(1f), onOpen = { openKey = it.key }) {
                    CryoSchematics.load(force = true)
                }
            }
        } else {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterRail(
                    modifier = Modifier.width(232.dp).fillMaxHeight(),
                    version = version,
                    counts = counts,
                    total = counts.values.sum(),
                    category = category,
                    onCategory = { category = it },
                    sort = sort,
                    onSort = { sortName = it.name }
                )
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SearchCapsule(query, { query = it }, Modifier.weight(1f))
                        CountBadge(shown.size)
                        RefreshButton { CryoSchematics.load(force = true) }
                    }
                    Results(shown, version, compact = false, gridState = gridState, modifier = Modifier.weight(1f), onOpen = { openKey = it.key }) {
                        CryoSchematics.load(force = true)
                    }
                }
            }
        }

        val open = openKey?.let { k -> all.firstOrNull { it.key == k } }
        AnimatedVisibility(visible = open != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(150))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { openKey = null }
            )
        }
        AnimatedVisibility(
            visible = open != null,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(200)) + scaleIn(tween(240), initialScale = 0.92f),
            exit = fadeOut(tween(150)) + scaleOut(tween(160), targetScale = 0.95f)
        ) {
            var last by remember { mutableStateOf<SchematicPost?>(null) }
            if (open != null) last = open
            last?.let { DetailPanel(it, version, compact) { openKey = null } }
        }
        BackHandler(enabled = openKey != null) { openKey = null }
    }
}

// ------------------------------------------------------------------ peças

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun SearchCapsule(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(CryoGlassColors.Navy.copy(alpha = 0.78f), CryoGlassColors.Deep.copy(alpha = 0.72f))))
            .border(1.dp, Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.55f), CryoGlassColors.Aurora.copy(alpha = 0.35f))), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = accentText, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(stringResource(R.string.cryo_schem_search), color = Color.White.copy(alpha = 0.45f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                cursorBrush = SolidColor(CryoGlassColors.Ice),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).clickable { onChange("") }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun RefreshButton(onClick: () -> Unit) {
    val loading = CryoSchematics.state == CryoSchematics.LoadState.LOADING
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(CryoGlassColors.Ice.copy(alpha = 0.14f))
            .border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.45f), CircleShape).clickable(enabled = !loading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = CryoGlassColors.Ice)
        else Icon(painterResource(R.drawable.ic_restart_alt), null, tint = accentText, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun CountBadge(n: Int) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(compact(n), color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
        Text("SCHEMATICS", color = accentText.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 8.sp, letterSpacing = 1.5.sp))
    }
}

/** Pílula de filtro: ícone, texto e a quantidade. */
@Composable
private fun Pill(text: String, icon: Int, selected: Boolean, count: Int?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .then(if (selected) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Color.White.copy(alpha = 0.07f)))
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(painterResource(icon), null, tint = if (selected) CryoGlassColors.Deep else accentText, modifier = Modifier.size(15.dp))
        Text(text, color = if (selected) CryoGlassColors.Deep else Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        if (count != null) {
            Text(
                compact(count),
                color = if (selected) CryoGlassColors.Deep.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            )
        }
    }
}

@Composable
private fun SourcePill(src: CryoSchematics.Source) {
    val enabled = CryoSchematics.enabledSources
    val on = enabled.isEmpty() || src.id in enabled
    Pill(src.name, R.drawable.ic_public, on, CryoSchematics.posts.count { it.source == src.id }) {
        val all = CryoSchematics.sources.map { it.id }.toSet()
        val current = enabled.ifEmpty { all }
        val next = if (src.id in current) current - src.id else current + src.id
        //nenhuma ou todas = todas
        CryoSchematics.enabledSources = if (next.isEmpty() || next == all) emptySet() else next
    }
}

@Composable
private fun RailLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
        color = accentText.copy(alpha = 0.85f),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, fontSize = 10.sp)
    )
}

@Composable
private fun RailRow(text: String, icon: Int, selected: Boolean, trailing: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(Brush.horizontalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.32f), CryoGlassColors.Aurora.copy(alpha = 0.14f)))) else Modifier)
            .border(1.dp, if (selected) CryoGlassColors.Ice.copy(alpha = 0.6f) else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(8.dp))
                .then(if (selected) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Color.White.copy(alpha = 0.08f))),
            contentAlignment = Alignment.Center
        ) { Icon(painterResource(icon), null, tint = if (selected) CryoGlassColors.Deep else accentText, modifier = Modifier.size(14.dp)) }
        Text(text, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Black else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) Text(trailing, color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
    }
}

/** Coluna de filtros (tela do Launcher). */
@Composable
private fun FilterRail(
    modifier: Modifier,
    version: Version?,
    counts: Map<String, Int>,
    total: Int,
    category: String?,
    onCategory: (String?) -> Unit,
    sort: CryoSchematics.Sort,
    onSort: (CryoSchematics.Sort) -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Column(modifier.cryoGlass(shape = shape, cornerRadius = 26.dp).clip(shape).padding(12.dp)) {
        //marca da aba
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).cryoBackground(cryoGradient()), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_cryo_schematic), null, tint = CryoGlassColors.Deep, modifier = Modifier.size(22.dp))
            }
            Column {
                Text(stringResource(R.string.cryo_schem_title), color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                Text("BLUEPRINT // INDEX", color = accentText.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 8.sp, letterSpacing = 1.5.sp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            RailLabel(stringResource(R.string.cryo_schem_sources))
            val enabled = CryoSchematics.enabledSources
            RailRow(stringResource(R.string.cryo_schem_all_sources), R.drawable.ic_cryo_layers, enabled.isEmpty(), null) { CryoSchematics.enabledSources = emptySet() }
            CryoSchematics.sources.forEach { src ->
                val on = src.id in enabled
                RailRow(src.name, R.drawable.ic_public, on, compact(CryoSchematics.posts.count { it.source == src.id })) {
                    CryoSchematics.enabledSources = if (on) enabled - src.id else enabled + src.id
                }
            }
            RailLabel(stringResource(R.string.cryo_schem_categories))
            RailRow(stringResource(R.string.cryo_schem_cat_all), R.drawable.ic_cryo_view_grid, category == null, compact(total)) { onCategory(null) }
            CATEGORIES.forEach { c ->
                val n = counts[c.id] ?: 0
                if (n > 0 || category == c.id) RailRow(stringResource(c.label), c.icon, category == c.id, compact(n)) { onCategory(c.id) }
            }
            RailLabel(stringResource(R.string.cryo_schem_sort))
            CryoSchematics.Sort.entries.forEach { s -> RailRow(stringResource(sortLabel(s)), sortIcon(s), sort == s, null) { onSort(s) } }
        }
        Spacer(Modifier.height(8.dp))
        DestinationCard(version)
    }
}

@Composable
private fun DestinationCard(version: Version?) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, CryoGlassColors.Ice.copy(alpha = 0.25f), shape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(painterResource(R.drawable.ic_folder_filled), null, tint = accentText, modifier = Modifier.size(18.dp))
        Text(
            if (version != null) stringResource(R.string.cryo_schem_dest, version.getVersionName()) else stringResource(R.string.cryo_schem_no_version),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Results(
    shown: List<SchematicPost>,
    version: Version?,
    compact: Boolean,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    modifier: Modifier,
    onOpen: (SchematicPost) -> Unit,
    onRetry: () -> Unit
) {
    val state = CryoSchematics.state
    Box(modifier.fillMaxWidth()) {
        when {
            shown.isEmpty() && (state == CryoSchematics.LoadState.LOADING || state == CryoSchematics.LoadState.IDLE) -> CenterMessage(stringResource(R.string.cryo_schem_loading), loading = true)
            shown.isEmpty() && state == CryoSchematics.LoadState.ERROR -> CenterMessage(
                stringResource(R.string.cryo_schem_error) + (CryoSchematics.error?.let { "\n$it" } ?: ""),
                action = stringResource(R.string.cryo_schem_retry),
                onAction = onRetry
            )
            shown.isEmpty() -> CenterMessage(stringResource(R.string.cryo_schem_empty))
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(if (compact) 168.dp else 184.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown, key = { it.key }) { post -> SchematicCard(post, version) { onOpen(post) } }
            }
        }
    }
}

@Composable
private fun CenterMessage(text: String, loading: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) CircularProgressIndicator(color = CryoGlassColors.Ice, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        else Icon(painterResource(R.drawable.ic_cryo_schematic), null, tint = accentText.copy(alpha = 0.6f), modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(10.dp))
        Text(text, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).cryoBackground(cryoGradient()).clickable(onClick = onAction).padding(horizontal = 20.dp, vertical = 9.dp)
            ) { Text(action, color = CryoGlassColors.Deep, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun categoryName(id: String): String = CATEGORIES.firstOrNull { it.id == id }?.let { stringResource(it.label) }
    ?: id.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }

/** Cartão: foto grande, categoria, nota, botão de baixar e números embaixo. */
@Composable
private fun SchematicCard(post: SchematicPost, version: Version?, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(CryoGlassColors.Navy.copy(alpha = 0.85f), CryoGlassColors.Deep.copy(alpha = 0.92f))))
            .border(1.dp, Brush.verticalGradient(listOf(CryoGlassColors.Ice.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f))), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).padding(5.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.35f))) {
            SchemImage(post.thumbnailUrl ?: post.images.firstOrNull(), 480, 300, post.title, Modifier.fillMaxSize())
            //sombra embaixo para o texto
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            Row(Modifier.align(Alignment.TopStart).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (post.category.isNotBlank()) GlassTag(categoryName(post.category))
                if (post.featuredOn != null) GlassTag("★", gold = true)
            }
            if (post.starCount > 0) {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) { GlassTag(String.format(Locale.ROOT, "★ %.1f", post.starAvg)) }
            }
            if (post.dimensions.isNotEmpty()) {
                Text(
                    post.dimensions,
                    modifier = Modifier.align(Alignment.BottomStart).padding(9.dp),
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(7.dp)) { DownloadButton(post, version, size = 36.dp) }
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
            Text(post.title, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(post.author, Modifier.weight(1f), color = accentText.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MiniStat(R.drawable.ic_download_2_filled, compact(post.downloads))
                MiniStat(R.drawable.ic_favorite_filled, compact(post.likes))
            }
        }
    }
}

@Composable
private fun MiniStat(icon: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(painterResource(icon), null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(12.dp))
        Text(text, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
    }
}

@Composable
private fun GlassTag(text: String, gold: Boolean = false) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f))
            .border(1.dp, if (gold) Color(0xFFFFD54A) else Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, color = if (gold) Color(0xFFFFD54A) else Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Botão redondo de baixar: progresso em anel, ✓ quando já está na pasta. */
@Composable
private fun DownloadButton(post: SchematicPost, version: Version?, size: Dp) {
    val scope = rememberCoroutineScope()
    val p = CryoSchematics.progress[post.key]
    //o arquivo no disco é olhado uma vez por cartão (não a cada quadro da rolagem)
    val onDisk = remember(version, post.key) { CryoSchematics.isDownloaded(version, post) }
    val done = p != null && p > 1f || (p == null && onDisk)
    val running = p != null && p in 0f..1f
    val failed = p != null && p < 0f
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                when {
                    done -> Modifier.background(Color(0xFF2EC27E))
                    failed -> Modifier.background(Color(0xFFE5484D))
                    else -> Modifier.cryoBackground(cryoGradient())
                }
            )
            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
            .clickable(enabled = version != null && !running) { version?.let { CryoSchematics.download(it, post) } },
        contentAlignment = Alignment.Center
    ) {
        if (running) {
            val anim by animateFloatAsState(p ?: 0f, label = "dl")
            CircularProgressIndicator(progress = { anim }, modifier = Modifier.size(size - 8.dp), strokeWidth = 3.dp, color = CryoGlassColors.Deep, trackColor = Color.White.copy(alpha = 0.3f))
        } else {
            Icon(
                painterResource(if (done) R.drawable.ic_check else if (failed) R.drawable.ic_restart_alt else R.drawable.ic_download_2_filled),
                null,
                tint = if (done || failed) Color.White else CryoGlassColors.Deep,
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}

// ------------------------------------------------------------------ detalhes

@Composable
private fun DetailPanel(post: SchematicPost, version: Version?, compact: Boolean, onClose: () -> Unit) {
    LaunchedEffect(post.key) { CryoSchematics.loadDetails(post) }
    val full = CryoSchematics.details[post.key] ?: post
    val images = full.images.ifEmpty { post.images }
    val uri = LocalUriHandler.current
    val shape = RoundedCornerShape(30.dp)
    BoxWithConstraints(Modifier.fillMaxSize().padding(if (compact) 6.dp else 18.dp), contentAlignment = Alignment.Center) {
        val wide = maxWidth > 640.dp
        Box(
            Modifier
                .widthIn(max = 980.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .cryoGlass(shape = shape, cornerRadius = 30.dp, selected = true, window = true)
                .clip(shape)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
        ) {
            if (wide) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Gallery(images, Modifier.weight(1.25f).fillMaxHeight())
                    Info(full, version, Modifier.weight(1f).fillMaxHeight(), onOpenSite = { CryoSchematics.pageUrl(full)?.let { runCatching { uri.openUri(it) } } })
                }
            } else {
                Column(Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Gallery(images, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
                    Info(full, version, Modifier.fillMaxWidth(), scroll = false, onOpenSite = { CryoSchematics.pageUrl(full)?.let { runCatching { uri.openUri(it) } } })
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(14.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { Icon(painterResource(R.drawable.ic_close), null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}

/**
 * Pedido de imagem com tamanho fixo: a foto é decodificada já pequena (o site manda fotos grandes);
 * dentro do jogo, com a memória disputada pelo Minecraft, decodificar várias fotos inteiras de uma vez
 * ao trocar de página podia derrubar o processo.
 */
@Composable
private fun rememberSchemImage(url: String?, w: Int, h: Int): Any? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val inGame = com.russoviller.cryogenic.ui.components.CryoTheme.inGame
    //no jogo as fotos são decodificadas ainda menores
    val scale = if (inGame) 0.7f else 1f
    return remember(url, w, h, inGame) {
        url?.let { SchemImageLoader.request(context, it, (w * scale).toInt(), (h * scale).toInt(), inGame) }
    }
}

/** Foto de schematic. No jogo: carregador que nunca cancela conexão (cancelar fecha o jogo). */
@Composable
private fun SchemImage(url: String?, w: Int, h: Int, contentDescription: String?, modifier: Modifier) {
    if (com.russoviller.cryogenic.ui.components.CryoTheme.inGame) {
        GameSchemImage(url, (w * 0.7f).toInt(), (h * 0.7f).toInt(), contentDescription, modifier)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    AsyncImage(
        model = rememberSchemImage(url, w, h),
        imageLoader = remember { SchemImageLoader.get(context) },
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

@Composable
private fun GameSchemImage(url: String?, w: Int, h: Int, contentDescription: String?, modifier: Modifier) {
    val k = url?.let { SchemNetImages.key(it, w, h) }
    if (k != null) {
        DisposableEffect(k) {
            SchemNetImages.want(url, w, h)
            onDispose { SchemNetImages.unwant(k) }
        }
    }
    //lê o estado para recompor quando a foto ficar pronta
    k?.let { SchemNetImages.ready[it] }
    val bmp = k?.let { SchemNetImages.get(it) }
    if (bmp != null) {
        androidx.compose.foundation.Image(bitmap = bmp, contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier)
    }
}

@Composable
private fun Gallery(images: List<String>, modifier: Modifier) {
    val pager = rememberPagerState { images.size.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.4f))) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            SchemImage(images.getOrNull(page), 1280, 800, null, Modifier.fillMaxSize())
        }
        if (images.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(images.size.coerceAtMost(12)) { i ->
                    val sel = pager.currentPage == i
                    Box(
                        Modifier.height(6.dp).width(if (sel) 18.dp else 6.dp).clip(RoundedCornerShape(50))
                            .then(if (sel) Modifier.cryoBackground(cryoGradient()) else Modifier.background(Color.White.copy(alpha = 0.45f)))
                            .clickable { scope.launch { pager.animateScrollToPage(i) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun Info(post: SchematicPost, version: Version?, modifier: Modifier, scroll: Boolean = true, onOpenSite: () -> Unit) {
    val scope = rememberCoroutineScope()
    Column(modifier.then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(top = 6.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("SCHEMATIC // " + post.category.replace('_', ' '), color = accentText.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp))
        Text(post.title, modifier = Modifier.padding(end = 44.dp), color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.cryo_schem_by, post.author), color = accentText, style = MaterialTheme.typography.labelLarge)
        if (post.featuredOn != null) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FFD54A)).border(1.dp, Color(0x99FFD54A), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(painterResource(R.drawable.ic_star_filled), null, tint = Color(0xFFFFD54A), modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.cryo_schem_featured) + " · " + post.featuredOn, color = Color(0xFFFFE08A), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        //números em dois por linha
        val stats = buildList {
            if (post.dimensions.isNotEmpty()) add(Triple(R.drawable.ic_cmenu_cube, R.string.cryo_schem_dimensions, post.dimensions))
            if (post.blockCount > 0) add(Triple(R.drawable.ic_cryo_layers, R.string.cryo_schem_blocks, compact(post.blockCount)))
            add(Triple(R.drawable.ic_download_2_filled, R.string.cryo_schem_downloads, compact(post.downloads)))
            if (post.views > 0) add(Triple(R.drawable.ic_visibility_outlined, R.string.cryo_schem_views, compact(post.views)))
            add(Triple(R.drawable.ic_favorite_filled, R.string.cryo_schem_likes, compact(post.likes)))
            if (post.starCount > 0) add(Triple(R.drawable.ic_star_filled, R.string.cryo_schem_rating, String.format(Locale.ROOT, "%.1f (%d)", post.starAvg, post.starCount)))
        }
        stats.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (icon, label, value) -> StatTile(icon, stringResource(label), value, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        //baixar
        val p = CryoSchematics.progress[post.key]
        val done = p != null && p > 1f || (p == null && CryoSchematics.isDownloaded(version, post))
        val running = p != null && p in 0f..1f
        val failed = p != null && p < 0f
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50))
                    .then(if (done) Modifier.background(Color(0xFF2EC27E)) else if (failed) Modifier.background(Color(0xFFE5484D)) else Modifier.cryoBackground(cryoGradient()))
                    .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .clickable(enabled = version != null && !running) { version?.let { CryoSchematics.download(it, post) } },
                contentAlignment = Alignment.Center
            ) {
                if (running) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((p ?: 0f).coerceIn(0.02f, 1f)).align(Alignment.CenterStart).background(Color.White.copy(alpha = 0.35f)))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        painterResource(if (done) R.drawable.ic_check else if (failed) R.drawable.ic_restart_alt else R.drawable.ic_download_2_filled),
                        null, tint = if (done || failed) Color.White else CryoGlassColors.Deep, modifier = Modifier.size(20.dp)
                    )
                    Text(
                        when {
                            version == null -> stringResource(R.string.cryo_schem_no_version)
                            running -> "${((p ?: 0f) * 100).toInt()}%"
                            done -> stringResource(R.string.cryo_schem_downloaded)
                            failed -> stringResource(R.string.cryo_schem_failed)
                            else -> stringResource(R.string.cryo_schem_download)
                        },
                        color = if (done || failed) Color.White else CryoGlassColors.Deep,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).clickable(onClick = onOpenSite),
                contentAlignment = Alignment.Center
            ) { Icon(painterResource(R.drawable.ic_link), stringResource(R.string.cryo_schem_open_site), tint = Color.White, modifier = Modifier.size(20.dp)) }
        }
        if (version != null) {
            Text(stringResource(R.string.cryo_schem_dest, version.getVersionName()) + " · " + stringResource(R.string.cryo_schem_requires), color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall)
        }
        if (post.description.isNotBlank()) {
            SectionLabel(stringResource(R.string.cryo_schem_description))
            Text(post.description, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
        }
        if (post.materials.isNotEmpty()) {
            SectionLabel(stringResource(R.string.cryo_schem_materials))
            post.materials.sortedByDescending { it.count }.take(40).forEach { m ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(prettyBlock(m.name), Modifier.weight(1f), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stacks(m.count), color = accentText, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace))
                }
            }
        }
        Text("The Schematic Index · schematicindex.com", color = Color.White.copy(alpha = 0.35f), style = MaterialTheme.typography.labelSmall)
    }
}

private fun prettyBlock(id: String): String = id.substringAfter(':').split('_').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ROOT) } }

/** "1.234 (19 pk + 18)" — pilhas de 64 ajudam a separar o material. */
private fun stacks(n: Int): String = if (n >= 64) "$n · ${n / 64}×64" + (if (n % 64 > 0) "+${n % 64}" else "") else n.toString()

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = accentText.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp))
}

@Composable
private fun StatTile(icon: Int, label: String, value: String, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(CryoGlassColors.Ice.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = accentText, modifier = Modifier.size(15.dp))
        }
        Column {
            Text(value, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(label, color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Suppress("unused")
private val keepTextStyle = TextStyle()

/** Aba Schematics da tela de downloads: salva na versão selecionada. */
@Composable
fun SchematicsScreen(
    mainScreenKey: com.russoviller.cryogenic.ui.screens.TitledNavKey?,
    downloadScreenKey: com.russoviller.cryogenic.ui.screens.TitledNavKey?
) {
    com.russoviller.cryogenic.ui.base.BaseScreen(
        levels1 = listOf(Pair(com.russoviller.cryogenic.ui.screens.NestedNavKey.Download::class.java, mainScreenKey)),
        Triple(com.russoviller.cryogenic.ui.screens.NormalNavKey.Schematics, downloadScreenKey, false)
    ) { isVisible ->
        val version by com.russoviller.cryogenic.game.version.installed.VersionsManager.currentVersion.collectAsStateWithLifecycle()
        AnimatedVisibility(visible = isVisible, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            SchematicsBrowser(version = version, compact = false)
        }
    }
}
