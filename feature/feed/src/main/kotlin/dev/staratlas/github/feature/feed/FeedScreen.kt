package dev.staratlas.github.feature.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.staratlas.github.core.designsystem.AtlasChip
import dev.staratlas.github.core.designsystem.AtlasEmptyState
import dev.staratlas.github.core.designsystem.AtlasIconButton
import dev.staratlas.github.core.designsystem.AtlasLogo
import dev.staratlas.github.core.designsystem.AtlasNotice
import dev.staratlas.github.core.designsystem.AtlasSecondaryButton
import dev.staratlas.github.core.designsystem.AtlasTag
import dev.staratlas.github.core.designsystem.AtlasTopHeader
import dev.staratlas.github.core.designsystem.LoadingRepoCards
import dev.staratlas.github.core.designsystem.LocalAtlasExtraColors
import dev.staratlas.github.core.designsystem.RepoCard
import dev.staratlas.github.core.model.BrowseSort
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.OTHER_TAXONOMY_ID
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.model.TimeText
import dev.staratlas.github.core.model.TopicClassifier
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.network.RateLimitInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    onOpenRepo: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AtlasTopHeader(
            title = "发现好项目",
            subtitle = "开源世界，在手机上轻松探索、收藏与加速",
            modifier = Modifier.statusBarsPadding(),
            trailing = {
                AtlasLogo(size = 36.dp)
                Spacer(Modifier.width(8.dp))
                AtlasIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "刷新推荐",
                    onClick = viewModel::refresh,
                    enabled = !state.isLoading,
                )
            },
        )
        if (state.isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "preference-summary") { PreferenceSummaryCard(state.preferences) }

            when {
                state.isLoading && state.items.isEmpty() -> {
                    item(key = "loading") { LoadingRepoCards(count = 3, modifier = Modifier.padding(top = 4.dp)) }
                }
                state.error != null && state.items.isEmpty() -> {
                    item(key = "error") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.CloudOff,
                            title = "暂时没能加载推荐",
                            message = state.error + "\n\n可在设置中重新诊断网络与加速源，或直接重试。",
                            actionLabel = "重试",
                            onAction = viewModel::refresh,
                        )
                    }
                }
                state.items.isEmpty() -> {
                    item(key = "empty") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.Explore,
                            title = "这里还没有项目",
                            message = "当前偏好组合可能太窄。请到设置里调整分类或平台，然后返回刷新。",
                            actionLabel = "再试一次",
                            onAction = viewModel::refresh,
                        )
                    }
                }
                else -> {
                    item(key = "feed-title") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)) {
                            Text(
                                if (state.preferences.hasExplicitPreferences) "为你推荐" else "热门与新鲜项目",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                state.lastUpdated?.let { "更新于 ${formatClock(it)}" } ?: "本地生成",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.warnings.isNotEmpty()) {
                        items(state.warnings.size, key = { "warning-$it" }) { index ->
                            AtlasNotice(
                                text = state.warnings[index],
                                icon = Icons.Rounded.Info,
                                container = LocalAtlasExtraColors.current.warningContainer,
                                content = LocalAtlasExtraColors.current.onWarningContainer,
                            )
                        }
                    }
                    itemsIndexed(
                        items = state.items,
                        key = { _, item -> item.repo.fullName.lowercase() },
                    ) { _, item ->
                        RepoCard(
                            repo = item.repo,
                            taxonomy = item.taxonomy,
                            isFavorite = item.repo.fullName in favorites,
                            isExploration = item.isExploration,
                            onClick = { onOpenRepo(item.repo.fullName) },
                            onFavoriteClick = { viewModel.toggleFavorite(item.repo) },
                        )
                    }
                    item(key = "rate-limit") {
                        state.rateLimit?.let { RateLimitFooter(it) }
                    }
                    item(key = "feed-footer") {
                        Text(
                            "推荐分数 = 偏好命中 × 2 + ln(stars + 1) + 近期活跃奖励，再叠加本机隐式信号。\n每 5 项保留 1 项探索内容；所有计算都在本机完成。",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferenceSummaryCard(preferences: UserPreferences) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = extras.softBlue,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
    ) {
        Column(modifier = Modifier.padding(start = 15.dp, end = 15.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (preferences.hasExplicitPreferences) "正在按你的偏好推荐" else "先看看热门项目",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        if (preferences.hasExplicitPreferences) {
                            "命中偏好标签的项目优先，并保留约 20% 的新鲜探索"
                        } else {
                            "综合热门 + 热点探索；到设置中挑选兴趣后可获得更精准的推荐"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (preferences.hasExplicitPreferences) {
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    preferences.selectedCategoryIds.mapNotNull(Category::byId).forEach { category ->
                        AtlasTag(category.label, container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary)
                    }
                    preferences.selectedPlatformIds.mapNotNull(Platform::byId).forEach { platform ->
                        AtlasTag(platform.label, container = MaterialTheme.colorScheme.surface, content = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun RateLimitFooter(rateLimit: RateLimitInfo) {
    val extras = LocalAtlasExtraColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(if (rateLimit.remaining > 0) extras.success else MaterialTheme.colorScheme.error))
        Spacer(Modifier.width(6.dp))
        Text(
            "GitHub API 配额：剩余 ${rateLimit.remaining} / ${rateLimit.limit} · 约 ${TimeText.formatRateReset(rateLimit.resetEpochSeconds)}后重置",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatClock(epochMillis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))

@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    onOpenRepo: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AtlasTopHeader(
            title = "发现",
            subtitle = "按平台与分类浏览公开开源项目",
            modifier = Modifier.statusBarsPadding(),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "filters") {
                BrowseFilters(state = state, viewModel = viewModel)
            }
            if (state.isLoading && state.items.isEmpty()) {
                item(key = "loading") { LoadingRepoCards(count = 3, modifier = Modifier.padding(top = 4.dp)) }
            } else {
                if (state.notice != null) {
                    item(key = "notice") {
                        AtlasNotice(
                            text = state.notice.orEmpty(),
                            icon = Icons.Rounded.Info,
                            container = LocalAtlasExtraColors.current.warningContainer,
                            content = LocalAtlasExtraColors.current.onWarningContainer,
                        )
                    }
                }
                if (state.error != null && state.items.isEmpty()) {
                    item(key = "error") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.CloudOff,
                            title = "浏览加载失败",
                            message = state.error.orEmpty(),
                            actionLabel = "重试",
                            onAction = viewModel::retry,
                        )
                    }
                } else if (state.items.isEmpty()) {
                    item(key = "empty") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.Explore,
                            title = "这个组合暂时没有项目",
                            message = if (state.hasMore) {
                                "当前页没有命中该筛选的项目，可以继续加载下一页，或换一个平台/分类。"
                            } else {
                                "试试切换平台或分类。未命中白名单 topic 的项目会进入“其他”，不会按名称或语言强行归类。"
                            },
                            actionLabel = if (state.hasMore) "继续加载下一页" else null,
                            onAction = if (state.hasMore) viewModel::loadMore else null,
                        )
                    }
                } else {
                    item(key = "result-meta") {
                        Row(
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "已展示 ${state.items.size} 个项目",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (state.fromCache) "来自本地缓存" else "按 ${state.sort.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    itemsIndexed(
                        items = state.items,
                        key = { _, repo -> repo.fullName.lowercase() },
                    ) { _, repo ->
                        RepoCard(
                            repo = repo,
                            taxonomy = TopicClassifier.classify(repo.topics),
                            isFavorite = repo.fullName in favorites,
                            onClick = { onOpenRepo(repo.fullName) },
                            onFavoriteClick = { viewModel.toggleFavorite(repo) },
                        )
                    }
                    item(key = "pagination") {
                        Box(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                            when {
                                state.isLoadingMore -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("正在加载下一页…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                state.hasMore -> AtlasSecondaryButton(
                                    text = "加载更多",
                                    onClick = viewModel::loadMore,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                else -> Text(
                                    "已经到底了 · 仅展示 GitHub 搜索返回的公开仓库",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item(key = "rate-limit") { state.rateLimit?.let { RateLimitFooter(it) } }
                }
            }
        }
    }
}

@Composable
private fun BrowseFilters(state: BrowseUiState, viewModel: BrowseViewModel) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(vertical = 13.dp)) {
            Text(
                "平台",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AtlasChip("全部平台", selected = state.platformId == null, onClick = { viewModel.selectPlatform(null) })
                Platform.entries.forEach { platform ->
                    AtlasChip(
                        text = platform.label,
                        selected = state.platformId == platform.id,
                        onClick = { viewModel.selectPlatform(platform.id) },
                    )
                }
                AtlasChip(
                    text = "其他",
                    selected = state.platformId == OTHER_TAXONOMY_ID,
                    onClick = { viewModel.selectPlatform(OTHER_TAXONOMY_ID) },
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            Spacer(Modifier.height(10.dp))
            Text(
                "分类",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AtlasChip("全部分类", selected = state.categoryId == null, onClick = { viewModel.selectCategory(null) })
                Category.entries.forEach { category ->
                    AtlasChip(
                        text = category.label,
                        selected = state.categoryId == category.id,
                        onClick = { viewModel.selectCategory(category.id) },
                    )
                }
                AtlasChip(
                    text = "其他",
                    selected = state.categoryId == OTHER_TAXONOMY_ID,
                    onClick = { viewModel.selectCategory(OTHER_TAXONOMY_ID) },
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("排序", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BrowseSort.entries.forEach { sort ->
                    AtlasChip(
                        text = sort.label,
                        selected = state.sort == sort,
                        onClick = { viewModel.selectSort(sort) },
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                "标签只从 topics 白名单匹配；未命中任何白名单 topic 的项目归入“其他”。“其他”筛选会先在 GitHub 拉取宽泛结果，再在本机过滤。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
        }
    }
}
