package dev.staratlas.github.feature.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.staratlas.github.core.designsystem.AtlasEmptyState
import dev.staratlas.github.core.designsystem.AtlasNotice
import dev.staratlas.github.core.designsystem.AtlasPrimaryButton
import dev.staratlas.github.core.designsystem.AtlasSecondaryButton
import dev.staratlas.github.core.designsystem.AtlasTag
import dev.staratlas.github.core.designsystem.LoadingRepoCards
import dev.staratlas.github.core.designsystem.LocalAtlasExtraColors
import dev.staratlas.github.core.designsystem.RepoAvatar
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubReleaseAsset
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.TimeText
import dev.staratlas.github.core.model.TopicClassifier

@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onBack: () -> Unit,
    onOpenDownload: (url: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val repo = state.repo
    val isFavorite = repo != null && repo.fullName in favorites

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "项目详情",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            IconButton(
                onClick = {
                    repo?.let { runCatching { uriHandler.openUri(it.htmlUrl.ifBlank { "https://github.com/${it.fullName}" }) } }
                },
                enabled = repo != null,
            ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = "在浏览器打开 GitHub 原页", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = viewModel::toggleFavorite, enabled = repo != null) {
                Icon(
                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏项目",
                    tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                repo == null && state.repoLoading -> item(key = "loading") { LoadingRepoCards(count = 2) }
                repo == null && state.repoError != null -> item(key = "error") {
                    AtlasEmptyState(
                        icon = Icons.Rounded.CloudOff,
                        title = "项目加载失败",
                        message = state.repoError.orEmpty(),
                        actionLabel = "重试",
                        onAction = viewModel::loadRepository,
                    )
                }
                repo != null -> {
                    item(key = "hero") {
                        DetailHero(repo)
                    }
                    item(key = "actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AtlasPrimaryButton(
                                text = "加速克隆 / 下载",
                                onClick = { onOpenDownload("https://github.com/${repo.fullName}.git") },
                                icon = Icons.Rounded.Bolt,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                            )
                            AtlasSecondaryButton(
                                text = "GitHub 原页",
                                onClick = {
                                    runCatching { uriHandler.openUri(repo.htmlUrl.ifBlank { "https://github.com/${repo.fullName}" }) }
                                },
                                icon = Icons.Rounded.OpenInNew,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            )
                        }
                    }
                    if (repo.private) {
                        item(key = "private-note") {
                            AtlasNotice(
                                text = "这是私有仓库。匿名 API 无法读取它的 Release 与 README；克隆/下载链接可在转换页开启私有资源加速。",
                                icon = Icons.Rounded.Bolt,
                                container = LocalAtlasExtraColors.current.warningContainer,
                                content = LocalAtlasExtraColors.current.onWarningContainer,
                            )
                        }
                    }
                    item(key = "releases") {
                        ReleasesCard(
                            state = state,
                            onRetry = { viewModel.loadReleases(force = true) },
                            onToggle = viewModel::toggleExpanded,
                            onSelectAsset = { asset -> onOpenDownload(asset.browserDownloadUrl) },
                        )
                    }
                    item(key = "readme") {
                        ReadmeCard(state = state, onRetry = { viewModel.loadReadme(force = true) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(repo: GitHubRepository) {
    val extras = LocalAtlasExtraColors.current
    val taxonomy = TopicClassifier.classify(repo.topics)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(extras.softBlue, MaterialTheme.colorScheme.surface),
                    ),
                )
                .padding(17.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RepoAvatar(repo.owner.avatarUrl, repo.owner.login.ifBlank { repo.fullName.substringBefore('/') }, size = 58.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        repo.fullName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        buildString {
                            if (!repo.language.isNullOrBlank()) append(repo.language)
                            repo.license?.spdxId?.takeIf { it != "NOASSERTION" }?.let {
                                if (isNotEmpty()) append(" · ")
                                append(it)
                            }
                            repo.createdAt?.let { TimeText.relative(it) }?.let {
                                if (isNotEmpty()) append(" · ")
                                append("创建于 $it")
                            }
                        }.ifBlank { "开源项目" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val description = repo.description
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(13.dp))
                Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(15.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("Stars", TimeText.formatCount(repo.stars), Modifier.weight(1f))
                StatTile("Forks", TimeText.formatCount(repo.forks), Modifier.weight(1f))
                StatTile("Issues", TimeText.formatCount(repo.openIssues), Modifier.weight(1f))
            }
            Spacer(Modifier.height(13.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                taxonomy.categories.forEach { AtlasTag(it.label) }
                if (taxonomy.categories.isEmpty()) AtlasTag("分类：其他")
                taxonomy.platforms.forEach { platform ->
                    AtlasTag(platform.label, container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                if (taxonomy.platforms.isEmpty()) AtlasTag("平台：其他", container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer)
                if (repo.archived) AtlasTag("已归档", container = extras.warningContainer, content = extras.onWarningContainer)
                if (repo.fork) AtlasTag("Fork", container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "平台与分类仅从 topics 白名单匹配，未命中任何白名单 topic 的维度标为“其他”。最近推送：${repo.pushedAt?.let { TimeText.relative(it) } ?: "未知"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReleasesCard(
    state: DetailUiState,
    onRetry: () -> Unit,
    onToggle: (String) -> Unit,
    onSelectAsset: (GitHubReleaseAsset) -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("版本与资产", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text("选择 Release 资产，带入下载加速转换页", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.releasesLoading && state.releases.isNotEmpty()) {
                    CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(10.dp))
            when {
                state.releasesLoading && state.releases.isEmpty() -> InlineLoading("正在读取 Release 与资产列表…")
                state.releasesError != null && state.releases.isEmpty() -> InlineError(state.releasesError, onRetry)
                state.releases.isEmpty() -> Text(
                    "该项目暂未发布 Release。你仍可在上方加速克隆地址，或在转换页粘贴源码归档 / Raw / API 链接。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    state.releases.forEachIndexed { index, release ->
                        ReleaseItem(
                            release = release,
                            expanded = state.expandedTag == release.tagName,
                            onToggle = { onToggle(release.tagName) },
                            onSelectAsset = onSelectAsset,
                        )
                        if (index != state.releases.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }
                    if (state.releasesError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "刷新 Release 失败：${state.releasesError} 当前显示之前读取的结果。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseItem(
    release: GitHubRelease,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelectAsset: (GitHubReleaseAsset) -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        release.tagName.ifBlank { release.name.ifBlank { "未命名版本" } },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (release.prerelease) {
                        Spacer(Modifier.width(6.dp))
                        AtlasTag("预发布", container = extras.warningContainer, content = extras.onWarningContainer)
                    }
                    if (release.draft) {
                        Spacer(Modifier.width(6.dp))
                        AtlasTag("草稿", container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (release.name.isNotBlank() && release.name != release.tagName) {
                    Text(release.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "${TimeText.formatDate(release.publishedAt ?: release.createdAt)} · ${release.assets.size} 个资产",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "收起资产" else "展开资产",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(4.dp))
            if (release.assets.isEmpty()) {
                Text("此版本没有可下载的附件，可复制源码归档链接进行加速。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    release.assets.forEach { asset ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable { onSelectAsset(asset) },
                            shape = RoundedCornerShape(13.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        asset.name.ifBlank { "未命名资产" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${TimeText.formatBytes(asset.size)} · 已下载 ${TimeText.formatCount(asset.downloadCount)} 次",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Rounded.ArrowForward, contentDescription = "转换此资产链接", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
        }
    }
}

@Composable
private fun ReadmeCard(state: DetailUiState, onRetry: () -> Unit) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Article, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Text("README 预览", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (state.readmeLoading && state.readme != null) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                else if (!state.readmeLoading) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新 README", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text("轻量 Markdown 纯文本渲染 · 不执行 README 内的 HTML 或脚本", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            when {
                state.readmeLoading && state.readme == null -> InlineLoading("正在读取 README…")
                state.readmeError != null && state.readme == null -> InlineError(state.readmeError, onRetry)
                state.readme.isNullOrBlank() -> Text(
                    "该项目暂无 README 文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                else -> {
                    MarkdownText(markdown = state.readme, modifier = Modifier.fillMaxWidth())
                    if (state.readmeError != null) {
                        Text(
                            "刷新 README 失败：${state.readmeError} 当前显示之前读取的内容。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineLoading(text: String) {
    Row(modifier = Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(9.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InlineError(message: String, onRetry: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("重试") }
    }
}
