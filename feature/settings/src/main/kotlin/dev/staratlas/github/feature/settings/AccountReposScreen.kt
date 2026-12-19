package dev.staratlas.github.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.TimeText

@Composable
fun AccountReposScreen(
    viewModel: AccountReposViewModel,
    onBack: () -> Unit,
    onOpenDownload: (url: String, hintPrivate: Boolean) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回设置", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("我的仓库", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text("当前 Token 可见的公开与私有仓库", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = viewModel::load, enabled = !state.isLoading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新仓库列表", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "account-repos-note") {
                AtlasNotice(
                    text = "列表通过 GET /user/repos 直连读取，包含 Token 有权访问的私有仓库。公开仓库可进入详情；“加速克隆”会带入链接到下载页，私有仓库需要在下载页再明确开启私有资源加速。",
                    icon = Icons.Rounded.Lock,
                    container = LocalAtlasExtraColors.current.softBlue,
                    content = MaterialTheme.colorScheme.onSurface,
                )
            }
            when {
                state.isLoading && state.repositories.isEmpty() -> {
                    item(key = "loading") { LoadingRepoCards(count = 3, modifier = Modifier.padding(top = 4.dp)) }
                }
                state.error != null && state.repositories.isEmpty() -> {
                    item(key = "error") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.CloudOff,
                            title = "无法读取仓库列表",
                            message = state.error.orEmpty(),
                            actionLabel = "重试",
                            onAction = viewModel::load,
                        )
                    }
                }
                state.repositories.isEmpty() -> {
                    item(key = "empty") {
                        AtlasEmptyState(
                            icon = Icons.Rounded.Inventory2,
                            title = "没有可见的仓库",
                            message = "当前 PAT 没有返回任何仓库。请确认 Token 权限包含 repo（classic）或目标仓库的 Contents / Metadata 读取权限后重试。",
                            actionLabel = "重新读取",
                            onAction = viewModel::load,
                        )
                    }
                }
                else -> {
                    items(items = state.repositories, key = { it.fullName.lowercase() + it.id }) { repo ->
                        AccountRepoCard(
                            repo = repo,
                            onOpenDetail = { onOpenDetail(repo.fullName) },
                            onClone = { onOpenDownload("https://github.com/${repo.fullName}.git", repo.private) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRepoCard(
    repo: GitHubRepository,
    onOpenDetail: () -> Unit,
    onClone: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RepoAvatar(repo.owner.avatarUrl, repo.owner.login.ifBlank { repo.fullName.substringBefore('/') }, size = 42.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        repo.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            if (!repo.language.isNullOrBlank()) append(repo.language)
                            repo.pushedAt?.let { TimeText.relative(it) }?.let {
                                if (isNotEmpty()) append(" · ")
                                append("更新于 $it")
                            }
                        }.ifBlank { "GitHub 仓库" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (repo.private) {
                    AtlasTag("私有", container = extras.warningContainer, content = extras.onWarningContainer)
                } else {
                    AtlasTag("公开", container = extras.successContainer, content = extras.onSuccessContainer)
                }
            }
            val description = repo.description
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(9.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!repo.private) {
                    AtlasSecondaryButton(
                        text = "查看详情",
                        onClick = onOpenDetail,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
                AtlasPrimaryButton(
                    text = "加速克隆",
                    onClick = onClone,
                    icon = Icons.Rounded.Bolt,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                )
            }
        }
    }
}
