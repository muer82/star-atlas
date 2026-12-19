package dev.staratlas.github.feature.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.staratlas.github.core.data.AppSettings
import dev.staratlas.github.core.data.ThemeMode
import dev.staratlas.github.core.designsystem.AtlasChip
import dev.staratlas.github.core.designsystem.AtlasLogo
import dev.staratlas.github.core.designsystem.AtlasNotice
import dev.staratlas.github.core.designsystem.AtlasPrimaryButton
import dev.staratlas.github.core.designsystem.AtlasSecondaryButton
import dev.staratlas.github.core.designsystem.AtlasTag
import dev.staratlas.github.core.designsystem.AtlasTopHeader
import dev.staratlas.github.core.designsystem.LocalAtlasExtraColors
import dev.staratlas.github.core.designsystem.RepoAvatar
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.GitHubAccount
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.network.AcceleratorCatalog
import dev.staratlas.github.core.network.AcceleratorProbeResult
import dev.staratlas.github.core.network.AcceleratorSelectionMode
import dev.staratlas.github.core.network.AcceleratorSource
import dev.staratlas.github.core.network.AcceleratorState
import dev.staratlas.github.core.network.CheckState
import dev.staratlas.github.core.network.ConnectivityReport
import dev.staratlas.github.core.network.ProbeRunState
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenRepos: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val openUrl: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AtlasTopHeader(
            title = "设置",
            subtitle = "外观、加速源、偏好与账号，全部本地可控",
            modifier = Modifier.statusBarsPadding(),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "network") {
                NetworkSettingsCard(state = state, viewModel = viewModel)
            }
            item(key = "appearance") {
                AppearanceCard(settings = state.settings, viewModel = viewModel)
            }
            item(key = "preferences") {
                PreferenceSettingsCard(preferences = state.preferences, viewModel = viewModel)
            }
            item(key = "account") {
                AccountCard(
                    account = state.account,
                    settings = state.settings,
                    connecting = state.accountConnecting,
                    error = state.accountError,
                    viewModel = viewModel,
                    onOpenRepos = onOpenRepos,
                    onCreateToken = { openUrl("https://github.com/settings/tokens/new?scopes=repo&description=StarAtlas") },
                    onOpenTokens = { openUrl("https://github.com/settings/tokens") },
                )
            }
            item(key = "about") {
                AboutCard()
            }
        }
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                trailing()
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun NetworkSettingsCard(state: SettingsUiState, viewModel: SettingsViewModel) {
    val extras = LocalAtlasExtraColors.current
    val report = state.report
    val accelerator = state.accelerator
    SettingsCard(
        icon = Icons.Rounded.Bolt,
        title = "网络与加速",
        subtitle = "分层连通性诊断 · 运行时选择可用前缀",
        trailing = {
            when {
                report.isRunning || accelerator.isProbing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                report.directAvailable == true -> AtlasTag("直连可用", container = extras.successContainer, content = extras.onSuccessContainer)
                report.isComplete -> AtlasTag("直连受限", container = MaterialTheme.colorScheme.errorContainer, content = MaterialTheme.colorScheme.onErrorContainer)
                else -> AtlasTag("待诊断", container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    ) {
        Surface(shape = RoundedCornerShape(14.dp), color = extras.softBlue) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text("当前启用方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(2.dp))
                Text(
                    describeActive(state),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        report.failureTitle?.let { title ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    Text(report.failureHint.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AtlasSecondaryButton(
                text = "重新诊断",
                onClick = viewModel::diagnoseAgain,
                icon = Icons.Rounded.Refresh,
                enabled = !report.isRunning && !accelerator.isProbing,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            )
            AtlasSecondaryButton(
                text = "刷新加速源",
                onClick = viewModel::refreshSources,
                icon = Icons.Rounded.Tune,
                enabled = !accelerator.isProbing,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(9.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = viewModel::selectAuto).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = accelerator.policy.mode == AcceleratorSelectionMode.AUTO,
                onClick = viewModel::selectAuto,
                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(40.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("自动选择最快", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text("只使用运行时探测为可用的源，并选择延迟最低的一个", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AcceleratorCatalog.sources.forEachIndexed { index, source ->
            val probe = accelerator.probeFor(source.id)
            val manualSelected = accelerator.policy.mode == AcceleratorSelectionMode.MANUAL && accelerator.policy.manualSourceId == source.id
            SourceSettingsRow(
                source = source,
                probe = probe,
                selected = manualSelected,
                active = accelerator.activeSourceId == source.id,
                isProbing = accelerator.isProbing,
                onClick = { viewModel.selectManual(source.id) },
            )
            if (index != AcceleratorCatalog.sources.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(start = 40.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            "当前前缀均为第三方公益/免费服务，可用性和速度可能波动；成功结果缓存 5 分钟，失败源冷却 1 分钟。未实现 VPN/DNS 改写，因此不需要 VPN 授权。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun describeActive(state: SettingsUiState): String {
    val active = state.accelerator.activeSource
    val report = state.report
    return when {
        active == null && (state.accelerator.isProbing || report.isRunning) -> "正在探测可用线路…"
        active == null -> "未启用加速：直连与加速源当前都不可用，请切换网络或稍后重试"
        report.isRunning -> "正在重新诊断；暂用已验证的下载前缀 ${active.name}"
        report.directAvailable == true -> "直连优先；下载经前缀 ${active.name}"
        report.directAvailable == false -> "前缀加速（覆盖受限的 GitHub 请求与下载）· ${active.name}"
        else -> "等待连通性诊断；可用下载前缀为 ${active.name}"
    }
}

@Composable
private fun SourceSettingsRow(
    source: AcceleratorSource,
    probe: AcceleratorProbeResult?,
    selected: Boolean,
    active: Boolean,
    isProbing: Boolean,
    onClick: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    val available = probe?.available == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .clickable(enabled = available, onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = available,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.size(38.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    source.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (available || probe == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (active) {
                    Spacer(Modifier.width(5.dp))
                    AtlasTag("使用中", container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Text(
                if (probe != null && !probe.available) "不可用 · ${probe.error ?: "探测失败"}" else source.prefix,
                style = MaterialTheme.typography.bodySmall,
                color = if (probe != null && !probe.available) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        when {
            isProbing && probe == null -> CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
            probe == null -> Text("待检测", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            available -> Text("${probe.latencyMs ?: 0} ms", style = MaterialTheme.typography.labelMedium, color = extras.success, fontWeight = FontWeight.Bold)
            else -> Text("不可用", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun AppearanceCard(settings: AppSettings, viewModel: SettingsViewModel) {
    val canDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    SettingsCard(
        icon = Icons.Rounded.Palette,
        title = "外观与主题",
        subtitle = "蓝色品牌主题 · 首次启动默认浅色",
    ) {
        Text("底色模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                AtlasChip(
                    text = when (mode) {
                        ThemeMode.LIGHT -> "浅色"
                        ThemeMode.DARK -> "暗黑"
                        ThemeMode.SYSTEM -> "跟随系统"
                    },
                    selected = settings.themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("动态主题色（Material You）", style = MaterialTheme.typography.titleSmall, color = if (canDynamic) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (canDynamic) "Android 12+ 可使用系统壁纸取色；关闭时固定使用星图蓝色。"
                    else "需要 Android 12 及以上；当前系统仍使用默认蓝色主题。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = canDynamic && settings.dynamicColor,
                onCheckedChange = viewModel::setDynamicColor,
                enabled = canDynamic,
            )
        }
        Spacer(Modifier.height(8.dp))
        AtlasNotice(
            text = "首次启动固定为浅色，不随系统变暗。只有手动选择“暗黑”或“跟随系统”后，模式才会写入本机偏好。",
            icon = Icons.Rounded.Info,
            container = LocalAtlasExtraColors.current.softBlue,
            content = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferenceSettingsCard(preferences: UserPreferences, viewModel: SettingsViewModel) {
    val extras = LocalAtlasExtraColors.current
    SettingsCard(
        icon = Icons.Rounded.Tune,
        title = "兴趣与偏好",
        subtitle = "只存本机 · 首页按这些标签规划查询与排序",
    ) {
        Text(
            "修改后回到首页会自动按新偏好重新加载一次。取消的偏好会退出查询与主导位置，对应项目只可能作为少量探索内容出现。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text("分类", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Category.entries.forEach { category ->
                AtlasChip(
                    text = category.label,
                    selected = category.id in preferences.selectedCategoryIds,
                    onClick = { viewModel.setCategorySelected(category.id, category.id !in preferences.selectedCategoryIds) },
                )
            }
        }
        Spacer(Modifier.height(13.dp))
        Text("平台", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Platform.entries.forEach { platform ->
                AtlasChip(
                    text = platform.label,
                    selected = platform.id in preferences.selectedPlatformIds,
                    onClick = { viewModel.setPlatformSelected(platform.id, platform.id !in preferences.selectedPlatformIds) },
                )
            }
        }
        Spacer(Modifier.height(13.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("隐式偏好信号", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "点击项目 +1 · 收藏 +2 · 复制/下载转换 +1.5；只在本机参与评分。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = viewModel::resetImplicitSignals, enabled = preferences.tagSignals.isNotEmpty()) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("清除权重")
            }
        }
        if (preferences.tagSignals.isNotEmpty()) {
            val topSignals = preferences.tagSignals.entries.sortedByDescending { it.value }.take(6).mapNotNull { entry ->
                val raw = entry.key.substringAfter(':', "")
                val label = when {
                    entry.key.startsWith("category:") -> Category.byId(raw)?.label
                    entry.key.startsWith("platform:") -> Platform.byId(raw)?.label
                    else -> null
                } ?: return@mapNotNull null
                label to entry.value
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                topSignals.forEach { (label, value) ->
                    AtlasTag(
                        "$label  +${String.format(Locale.US, "%.1f", value)}",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            "已收藏 ${preferences.favorites.size} 个项目。收藏的仓库会获得额外排序加权；清除隐式权重不会取消收藏。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountCard(
    account: GitHubAccount?,
    settings: AppSettings,
    connecting: Boolean,
    error: String?,
    viewModel: SettingsViewModel,
    onOpenRepos: () -> Unit,
    onCreateToken: () -> Unit,
    onOpenTokens: () -> Unit,
) {
    var pat by remember { mutableStateOf("") }
    var showPat by remember { mutableStateOf(false) }
    val extras = LocalAtlasExtraColors.current
    SettingsCard(
        icon = Icons.Rounded.AccountCircle,
        title = "GitHub 账号（可选）",
        subtitle = "PAT 本地加密保存 · 公开功能无需登录",
        trailing = {
            if (account != null) AtlasTag("已连接", container = extras.successContainer, content = extras.onSuccessContainer)
        },
    ) {
        if (account == null) {
            Text(
                "连接后可以查看当前账号可见的仓库（包括私有仓库），并在明确开启“私有资源加速”时为私有资源生成带 PAT 的链接。浏览、转换与下载公开资源始终不需要登录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = pat,
                onValueChange = { pat = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Personal Access Token（PAT）") },
                placeholder = { Text("github_pat_… 或 ghp_…") },
                visualTransformation = if (showPat) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                isError = error != null,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    IconButton(onClick = { showPat = !showPat }) {
                        Icon(
                            if (showPat) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPat) "隐藏 Token" else "显示 Token",
                        )
                    }
                },
            )
            if (error != null) {
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AtlasPrimaryButton(
                    text = "验证并连接",
                    onClick = { viewModel.connectPat(pat) },
                    enabled = pat.isNotBlank(),
                    loading = connecting,
                    icon = Icons.Rounded.Lock,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                )
                TextButton(onClick = onCreateToken, enabled = !connecting) {
                    Text("创建 PAT")
                    Spacer(Modifier.width(3.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "读取私有仓库通常需要 classic PAT 的 repo 权限（或 fine-grained PAT 对目标仓库的 Contents / Metadata 读取权限）。\n" +
                    "Token 仅写入 Android Keystore 加持的 EncryptedSharedPreferences；不进入日志、崩溃报告、Room、DataStore 或 URL 查询参数。验证与仓库列表请求只用直连 Authorization 请求头，绝不经过第三方加速源。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("未实现 OAuth Device Flow：本工程未内置已注册的 OAuth App client_id。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RepoAvatar(account.avatarUrl, account.login, size = 50.dp)
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(account.name?.takeIf { it.isNotBlank() } ?: account.login, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("@${account.login}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (account.scopes.isNotEmpty()) "Scopes：${account.scopes.joinToString(", ")}"
                        else "未返回 OAuth Scopes（fine-grained PAT 属正常情况）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AtlasPrimaryButton(
                    text = "我的仓库",
                    onClick = onOpenRepos,
                    icon = Icons.Rounded.Inventory2,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                )
                AtlasSecondaryButton(
                    text = "断开连接",
                    onClick = viewModel::disconnectAccount,
                    icon = Icons.Rounded.Logout,
                    enabled = !connecting,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(11.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("私有资源加速（Token 前缀）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "默认关闭。开启后，转换私有资源时完整 PAT 会进入发送给所选第三方加速源的 URL 路径。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.privateAccelerationEnabled,
                    onCheckedChange = viewModel::setPrivateAcceleration,
                    enabled = !connecting,
                )
            }
            if (settings.privateAccelerationEnabled) {
                Spacer(Modifier.height(8.dp))
                AtlasNotice(
                    text = "已开启私有资源加速。请在下载页再次确认所选加速源可信；只应转换你确实需要访问的私有仓库链接。断开账号时会自动关闭此选项。",
                    icon = Icons.Rounded.LockOpen,
                    container = extras.warningContainer,
                    content = extras.onWarningContainer,
                )
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "仓库列表请求使用直连 + Authorization 请求头，若直连当前不可用会明确报错，不会将 PAT 转发给加速前缀。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpenTokens) { Text("管理 GitHub Token") }
            }
        }
    }
}

@Composable
private fun AboutCard() {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AtlasLogo(size = 42.dp)
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("星图 GitHub", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text("版本 0.1.0 · Apache-2.0 · 免费开源", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = extras.success, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.height(11.dp))
            Text(
                "一个面向中国大陆网络环境的 GitHub 开源项目发现、连通性诊断与下载链接加速客户端。应用本身不托管任何项目文件，只做发现、预览、推荐与链接转换。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(7.dp))
            Text(
                "非 GitHub 官方应用，与 GitHub, Inc. 无关联。所有内置加速前缀均为第三方公益/免费服务，可用性与速度可能波动；应用不会把任何前缀标为永久可用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(7.dp))
            Text(
                "无广告、无追踪、无付费 API、无云端账号。偏好、隐式权重、缓存与 Token 都只保存在本机；清除应用数据即可重置全部本地信息（包括加密 Token）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
