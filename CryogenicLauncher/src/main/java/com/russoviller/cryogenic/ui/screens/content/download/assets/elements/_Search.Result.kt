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

package com.russoviller.cryogenic.ui.screens.content.download.assets.elements

import com.russoviller.cryogenic.ui.components.cryoChamferTile
import com.russoviller.cryogenic.ui.components.CryoShardShape
import androidx.compose.ui.graphics.Brush
import com.russoviller.cryogenic.ui.components.CryoGlassColors
import com.russoviller.cryogenic.ui.components.cryoGlass
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import com.russoviller.cryogenic.ui.components.PullToRefreshLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.russoviller.cryogenic.R
import com.russoviller.cryogenic.game.download.assets.favorites.FavoriteProjectsRepository
import com.russoviller.cryogenic.game.download.assets.platform.Platform
import com.russoviller.cryogenic.game.download.assets.platform.PlatformClasses
import com.russoviller.cryogenic.game.download.assets.platform.PlatformDisplayLabel
import com.russoviller.cryogenic.game.download.assets.platform.PlatformFilterCode
import com.russoviller.cryogenic.game.download.assets.platform.PlatformSearchData
import com.russoviller.cryogenic.game.download.assets.utils.getMcmodTitle
import com.russoviller.cryogenic.game.version.mod.InstalledMod
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.ui.AndroidStringText
import com.russoviller.cryogenic.ui.androidText
import com.russoviller.cryogenic.ui.components.MarqueeText
import com.russoviller.cryogenic.ui.components.ScalingLabel
import com.russoviller.cryogenic.ui.components.SmallOutlinedEditField
import com.russoviller.cryogenic.ui.screens.content.elements.backgroundGlass
import com.russoviller.cryogenic.ui.theme.cardColor
import com.russoviller.cryogenic.ui.theme.onCardColor
import com.russoviller.cryogenic.utils.animation.getAnimateTween
import com.russoviller.cryogenic.utils.formatNumberByLocale
import com.russoviller.cryogenic.utils.string.isEmptyOrBlank
import org.jackhuang.hmcl.addon.AddonProjectInfo

sealed interface SearchAssetsState {
    data object Searching: SearchAssetsState
    data class Success(val page: AssetsPage): SearchAssetsState
    data class Error(val message: AndroidStringText): SearchAssetsState
}

/**
 * 资源搜索结果展示列表
 * @param swapToDownload 跳转到下载详情页
 * @param installedInfo 查询项目本地是否已安装，键为平台与平台项目ID
 * @param onNavigatePage 导航到指定页面
 */
@Composable
fun ResultListLayout(
    modifier: Modifier = Modifier,
    classes: PlatformClasses,
    searchState: SearchAssetsState,
    controllerHeight: Dp = 60.dp,
    controllerMinScale: Float = 0.9f,
    controllerMinAlpha: Float = 0.8f,
    onReload: () -> Unit = {},
    onPreviousPage: (pageNumber: Int) -> Unit,
    onNextPage: (pageNumber: Int, isLastPage: Boolean) -> Unit,
    onNavigatePage: (Int) -> Unit,
    swapToDownload: (Platform, projectId: String, iconUrl: String?) -> Unit = { _, _, _ -> },
    installedInfo: ((Platform, projectId: String) -> InstalledMod?)? = null
) {
    PullToRefreshLayout(
        modifier = modifier,
        isRefreshing = false,
        enabled = searchState !is SearchAssetsState.Searching,
        onRefresh = onReload
    ) {
        when (searchState) {
            is SearchAssetsState.Searching -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(all = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.width(168.dp),
                        wavelength = 32.dp
                    )
                }
            }
            is SearchAssetsState.Success -> {
                val page = searchState.page

                val listState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                val maxCollapsePx = with(LocalDensity.current) { controllerHeight.toPx() }

                //计算缩放比例，滑动偏移限制在0 ~ maxCollapsePx之间
                val fraction by remember {
                    derivedStateOf {
                        val index = listState.firstVisibleItemIndex
                        val offset = listState.firstVisibleItemScrollOffset.toFloat()

                        when {
                            index > 0 -> 1f
                            else -> (offset.coerceIn(0f, maxCollapsePx) / maxCollapsePx)
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    //Cryo Discover: grade de cartões verticais
                    DiscoverGrid(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 84.dp),
                        classes = classes,
                        data = page.data,
                        swapToDownload = swapToDownload,
                        installedInfo = installedInfo
                    )

                    val targetScale = 1f - (1f - controllerMinScale) * fraction
                    val animatedScale by animateFloatAsState(targetScale)
                    val targetAlpha = 1f - (1f - controllerMinAlpha) * fraction
                    val animatedAlpha by animateFloatAsState(targetAlpha)

                    //paginação flutuante embaixo, no centro
                    Row(
                        modifier = Modifier
                            .height(controllerHeight)
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                            .graphicsLayer {
                                alpha = animatedAlpha
                                scaleX = animatedScale
                                scaleY = animatedScale
                                transformOrigin = TransformOrigin(0.5f, 1f)
                            }
                    ) {
                        PageController(
                            modifier = Modifier.padding(end = 6.dp),
                            page = page,
                            onPreviousPage = {
                                onPreviousPage(page.pageNumber)
                            },
                            onNextPage = {
                                onNextPage(page.pageNumber, page.isLastPage)
                            },
                            onNavigatePage = onNavigatePage,
                        )
                    }
                }
            }
            is SearchAssetsState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(all = 12.dp)
                ) {
                    ScalingLabel(
                        modifier = Modifier.align(Alignment.Center),
                        text = {
                            AndroidStringText(
                                text = androidText(
                                    R.string.download_assets_failed_to_get_result,
                                    searchState.message
                                )
                            )
                        },
                        onClick = onReload
                    )
                }
            }
        }
    }
}

/** Páginas mostradas como botões: a primeira, a última e as vizinhas da atual (0 = reticências). */
internal fun visiblePageNumbers(current: Int, total: Int, around: Int = 1): List<Int> {
    if (total <= 0) return listOf(current.coerceAtLeast(1))
    if (total <= 5 + around * 2) return (1..total).toList()
    val result = ArrayList<Int>()
    val from = (current - around).coerceAtLeast(2)
    val to = (current + around).coerceAtMost(total - 1)
    result += 1
    if (from > 2) result += 0
    for (n in from..to) result += n
    if (to < total - 1) result += 0
    result += total
    return result
}

/**
 * Paginação: botões redondos de anterior/próxima com texto, números das páginas próximas para
 * pular direto e toque no "N / total" para digitar a página.
 */
@Composable
internal fun PageController(
    modifier: Modifier = Modifier,
    page: AssetsPage,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onNavigatePage: (Int) -> Unit
) {
    var editPageNumber by remember { mutableStateOf(false) }
    val canPrevious = page.pageNumber > 1
    val canNext = !page.isLastPage

    @Composable
    fun StepButton(iconRes: Int, text: String, enabled: Boolean, iconFirst: Boolean, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .alpha(if (enabled) 1f else 0.35f)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .then(
                    if (enabled) Modifier.background(Brush.horizontalGradient(listOf(CryoGlassColors.IceSoft, CryoGlassColors.Aurora)))
                    else Modifier.background(Color.White.copy(alpha = 0.08f))
                )
                .clickable(enabled = enabled) {
                    editPageNumber = false
                    onClick()
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val tint = if (enabled) CryoGlassColors.Deep else CryoGlassColors.Frost
            if (iconFirst) Icon(modifier = Modifier.size(20.dp), painter = painterResource(iconRes), contentDescription = null, tint = tint)
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(shadow = null),
                fontWeight = FontWeight.Black,
                color = tint,
                maxLines = 1
            )
            if (!iconFirst) Icon(modifier = Modifier.size(20.dp), painter = painterResource(iconRes), contentDescription = null, tint = tint)
        }
    }

    Row(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(CryoGlassColors.Deep.copy(alpha = 0.94f))
            .border(1.dp, com.russoviller.cryogenic.ui.components.cryoBorderBrush(), androidx.compose.foundation.shape.CircleShape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StepButton(
            iconRes = R.drawable.ic_arrow_left_rounded,
            text = stringResource(R.string.cryo_page_previous),
            enabled = canPrevious,
            iconFirst = true,
            onClick = onPreviousPage
        )

        if (editPageNumber) {
            var numberText by remember { mutableStateOf("${page.pageNumber}") }
            fun confirm() {
                val number = numberText.toIntOrNull()?.coerceIn(1, page.totalPage.coerceAtLeast(1))
                editPageNumber = false
                if (number != null && number != page.pageNumber) onNavigatePage(number)
            }
            SmallOutlinedEditField(
                modifier = Modifier
                    .height(38.dp)
                    .width(76.dp),
                value = numberText,
                onValueChange = { value ->
                    if (value.isEmpty() || (value.length <= 5 && value.all { it.isDigit() })) numberText = value
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                keyboardOptions = KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(onGo = { confirm() }, onDone = { confirm() }),
                singleLine = true
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Brush.horizontalGradient(listOf(CryoGlassColors.IceSoft, CryoGlassColors.Aurora)))
                    .clickable { confirm() },
                contentAlignment = Alignment.Center
            ) {
                Icon(modifier = Modifier.size(18.dp), painter = painterResource(R.drawable.ic_check), contentDescription = null, tint = CryoGlassColors.Deep)
            }
        } else {
            visiblePageNumbers(page.pageNumber, page.totalPage).forEach { number ->
                if (number == 0) {
                    Text(
                        modifier = Modifier.padding(horizontal = 2.dp),
                        text = "…",
                        style = MaterialTheme.typography.labelLarge,
                        color = CryoGlassColors.Frost.copy(alpha = 0.6f)
                    )
                } else {
                    val current = number == page.pageNumber
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .widthIn(min = 34.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .then(
                                if (current) Modifier.background(CryoGlassColors.Ice.copy(alpha = 0.22f))
                                    .border(1.5.dp, CryoGlassColors.Ice, androidx.compose.foundation.shape.CircleShape)
                                else Modifier.background(Color.White.copy(alpha = 0.06f))
                            )
                            .clickable {
                                if (current) {
                                    if (page.totalPage > 1) editPageNumber = true
                                } else {
                                    onNavigatePage(number)
                                }
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = number.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(shadow = null),
                            fontWeight = if (current) FontWeight.Black else FontWeight.Bold,
                            color = if (current) Color.White else CryoGlassColors.Frost.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        StepButton(
            iconRes = R.drawable.ic_arrow_right_rounded,
            text = stringResource(R.string.cryo_page_next),
            enabled = canNext,
            iconFirst = false,
            onClick = onNextPage
        )
    }
}

@Composable
private fun ResultList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    classes: PlatformClasses,
    data: List<Pair<PlatformSearchData, AddonProjectInfo?>>,
    swapToDownload: (Platform, projectId: String, iconUrl: String?) -> Unit = { _, _, _ -> },
    installedInfo: ((Platform, projectId: String) -> InstalledMod?)? = null
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding
    ) {
        items(data) { (item, mcmod) ->
            val platform = remember(item) { item.platform() }
            val title = remember(item) { item.platformTitle() }
            val description = remember(item) { item.platformDescription() }
            val iconUrl = remember(item) { item.platformIconUrl() }
            val author = remember(item) { item.platformAuthor() }
            val downloads = remember(item) { item.platformDownloadCount() }
            val modloaders = remember(item) { item.platformModLoaders() }
            val categories = remember(item, classes) { item.platformCategories(classes) }
            val isInstalled = installedInfo?.invoke(platform, item.platformId()) != null
            val isFavorite = FavoriteProjectsRepository.isFavorite(platform, item.platformId())

            ResultProjectLayout(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                platform = platform,
                title = mcmod.getMcmodTitle(title, context),
                description = description,
                iconUrl = iconUrl,
                author = author,
                downloads = downloads,
                modloaders = modloaders,
                categories = categories?.sortedWith { o1, o2 -> o1.index() - o2.index() },
                isInstalled = isInstalled,
                isFavorite = isFavorite,
                onFavoriteClick = {
                    FavoriteProjectsRepository.toggle(item, classes)
                },
                onClick = {
                    swapToDownload(platform, item.platformId(), iconUrl)
                }
            )
        }
    }
}

@Composable
fun ResultProjectLayout(
    modifier: Modifier = Modifier,
    platform: Platform,
    title: String,
    description: String,
    classes: PlatformClasses? = null,
    iconUrl: String? = null,
    author: String? = null,
    downloads: Long = 0L,
    modloaders: List<PlatformDisplayLabel>? = null,
    categories: List<PlatformFilterCode>? = null,
    isInstalled: Boolean = false,
    isFavorite: Boolean = false,
    onFavoriteClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    influencedByBackground: Boolean = true,
    color: Color = cardColor(influencedByBackground),
    contentColor: Color = onCardColor(),
    blur: Int = AllSettings.backgroundBlur.state,
    onClick: () -> Unit = {}
) {
    val context = LocalContext.current

    val scale = remember { Animatable(initialValue = 0.95f) }
    LaunchedEffect(Unit) {
        scale.animateTo(targetValue = 1f, animationSpec = getAnimateTween())
    }

    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .graphicsLayer { scaleY = scale.value; scaleX = scale.value }
            .discoverGlass(22.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 12.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AssetsIcon(
            modifier = Modifier
                .clip(shape = RoundedCornerShape(14.dp))
                .border(1.5.dp, Brush.linearGradient(listOf(CryoGlassColors.Ice, CryoGlassColors.Aurora.copy(alpha = 0.4f))), RoundedCornerShape(14.dp))
                .align(Alignment.CenterVertically),
            size = 76.dp,
            iconUrl = iconUrl
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    modifier = Modifier.weight(1f, fill = false),
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                author?.let {
                    Text(
                        text = stringResource(R.string.download_assets_result_authors, it),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee(Int.MAX_VALUE),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                modloaders?.forEach { modloader ->
                    CryoChip(text = modloader.getDisplayName(), accent = true)
                }
                categories?.forEach { category ->
                    CryoChip(text = stringResource(category.getDisplayName()), accent = false)
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(CryoGlassColors.IceSoft, CryoGlassColors.Aurora)))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    modifier = Modifier.size(16.dp),
                    painter = painterResource(R.drawable.ic_download_2_outlined),
                    contentDescription = null,
                    tint = CryoGlassColors.Deep
                )
                Text(
                    text = formatNumberByLocale(context, downloads),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = CryoGlassColors.Deep
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (classes != null) {
                    ClassesIdentifier(classes = classes)
                }
                if (isInstalled) {
                    InstalledModBadge()
                }
                onFavoriteClick?.let { onFavorite ->
                    FavoriteToggleLabel(
                        isFavorite = isFavorite,
                        onClick = onFavorite
                    )
                }
            }
        }
    }
}

@Composable
private fun CryoChip(text: String, accent: Boolean) {
    com.russoviller.cryogenic.ui.components.CryoTag(text = text, accent = if (accent) CryoGlassColors.Ice else CryoGlassColors.Frost, muted = !accent)
}

@Composable
fun ProjectTitleHead(
    modifier: Modifier = Modifier,
    platform: Platform,
    title: String,
    author: String?,
    classes: PlatformClasses? = null,
    reserveAuthor: Boolean = false
) {
    //标题栏、作者栏、平台标签
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        //标题栏、作者栏
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                modifier = Modifier
                    .weight(0.6f, fill = false)
                    .basicMarquee(iterations = Int.MAX_VALUE),
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
            )
            author?.let {
                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                )
                MarqueeText(
                    modifier = Modifier
                        .weight(0.4f, fill = false)
                        .alpha(0.7f),
                    text = stringResource(R.string.download_assets_result_authors, it),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (author == null && reserveAuthor) {
                //作者信息缺失时保留占位
                Text(
                    modifier = Modifier
                        .weight(0.4f, fill = false)
                        .alpha(0.7f),
                    text = "",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }
        //资源的类别
        classes?.let {
            ClassesIdentifier(classes = it)
        }
        //平台标签
        PlatformIdentifier(platform = platform)
    }
}
