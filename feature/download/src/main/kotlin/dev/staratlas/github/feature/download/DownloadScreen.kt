package dev.staratlas.github.feature.download

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.staratlas.github.core.designsystem.AtlasLogo
import dev.staratlas.github.core.designsystem.AtlasNotice
import dev.staratlas.github.core.designsystem.AtlasPrimaryButton
import dev.staratlas.github.core.designsystem.AtlasSecondaryButton
import dev.staratlas.github.core.designsystem.AtlasTag
import dev.staratlas.github.core.designsystem.AtlasTopHeader
import dev.staratlas.github.core.designsystem.LocalAtlasExtraColors
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubReleaseAsset
import dev.staratlas.github.core.model.GitHubResource
import dev.staratlas.github.core.model.GitHubResourceType
import dev.staratlas.github.core.model.TimeText

private fun showToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun copyLink(context: Context, label: String, text: String, sensitive: Boolean) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(if (sensitive) "$label（敏感）" else label, text)
    clipboard.setPrimaryClip(clip)
}

private fun readClipboard(context: Context): String? {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}

@Composable
fun DownloadScreen(
    viewModel: DownloadViewModel,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val storageGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == true
        if (!storageGranted) {
            showToast(context, "未授予存储权限，无法保存到公共下载目录。")
        } else {
            val started = viewModel.startDownload()
            if (!started) {
                showToast(context, "下载未开始：请检查链接类型与可用加速源。")
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                result[Manifest.permission.POST_NOTIFICATIONS] != true
            ) {
                showToast(context, "已开始下载；通知权限未开启，进度可在应用内查看。")
            }
        }
    }

    val beginDownload: () -> Unit = {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (needed.isEmpty()) {
            if (!viewModel.startDownload()) showToast(context, "下载未开始：请检查链接类型与可用加速源。")
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    val openFile: (DownloadTask) -> Unit = { task ->
        val intent = DownloadCenter.openIntent(context, task)
        if (intent == null) {
            showToast(context, "找不到已保存的文件，可能已被移动或删除。")
        } else {
            runCatching { context.startActivity(intent) }.onFailure {
                showToast(context, "没有可用于打开该文件的应用。")
            }
        }
    }

    val installApk: (DownloadTask) -> Unit = { task ->
        if (!DownloadCenter.canRequestPackageInstalls(context)) {
            runCatching { context.startActivity(DownloadCenter.unknownSourcesSettingsIntent(context)) }
            showToast(context, "请允许“星图 GitHub”安装未知应用，然后返回再次点击“安装 APK”。")
        } else {
            val intent = DownloadCenter.installIntent(context, task)
            if (intent == null) {
                showToast(context, "安装包不存在或无法读取，请重新下载。")
            } else {
                runCatching { context.startActivity(intent) }.onFailure {
                    showToast(context, "无法启动系统安装器，请稍后重试。")
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AtlasTopHeader(
            title = "下载加速",
            subtitle = "粘贴 GitHub 链接，一键生成公益前缀加速直链",
            modifier = Modifier.statusBarsPadding(),
            trailing = { AtlasLogo(size = 36.dp) },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "input") {
                LinkInputCard(
                    state = state,
                    onInputChanged = viewModel::onInputChanged,
                    onClear = viewModel::clearInput,
                    onPaste = {
                        val pasted = readClipboard(context)
                        if (pasted.isNullOrBlank()) showToast(context, "剪贴板为空，或当前没有可读取的文本。")
                        else viewModel.onInputChanged(pasted)
                    },
                )
            }
            val resource = state.resource
            if (resource?.type == GitHubResourceType.RELEASE_PAGE) {
                item(key = "release-assets") {
                    ReleaseAssetsCard(
                        assets = state.releaseAssets,
                        selectedUrl = resource.url,
                        onSelectAsset = { viewModel.onInputChanged(it.browserDownloadUrl) },
                        onRetry = viewModel::retryReleaseLookup,
                    )
                }
            }
            if (resource != null) {
                item(key = "output") {
                    OutputArea(
                        state = state,
                        onCopy = {
                            val url = state.convertedUrl
                            if (url != null) {
                                viewModel.recordConversionUse()
                                copyLink(context, "GitHub 加速链接", url, sensitive = state.privateTokenIncluded)
                                showToast(
                                    context,
                                    if (state.privateTokenIncluded) "已复制含 Token 的私有加速链接，请妥善保管" else "已复制加速链接",
                                )
                            }
                        },
                        onDownload = beginDownload,
                        onRefreshSources = viewModel::refreshSources,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
            if (resource != null || state.privateAccelerationAvailable || state.privateHint) {
                item(key = "private-access") {
                    PrivateAccessCard(
                        state = state,
                        onToggle = viewModel::setPrivateAcceleration,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
            if (state.tasks.isNotEmpty()) {
                item(key = "task-heading") {
                    Row(
                        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("下载任务", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        Spacer(Modifier.width(8.dp))
                        AtlasTag("${state.tasks.size} 个", container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(items = state.tasks, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onPause = { viewModel.pauseTask(task.id) },
                        onResume = { viewModel.retryTask(task.id) },
                        onRemove = { viewModel.removeTask(task.id) },
                        onInstall = { installApk(task) },
                        onOpen = { openFile(task) },
                    )
                }
            }
            item(key = "download-notes") {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "下载使用 OkHttp 并发送 Range 请求续传；暂停、失败或网络中断后，点击“继续”会从已接收的字节处续传（服务端忽略 Range 时会安全地从头下载）。\n" +
                            "非 APK 文件保存到公共目录 Downloads/StarAtlas（Android 10+ 通过 MediaStore 发布并显示在媒体库）；APK 保存在应用专属目录，通过 FileProvider 交给系统安装器。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkInputCard(
    state: DownloadUiState,
    onInputChanged: (String) -> Unit,
    onClear: () -> Unit,
    onPaste: () -> Unit,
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
                Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
                Text("原始 GitHub 链接", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                AtlasTag("自动转换", container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.input,
                onValueChange = onInputChanged,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        "https://github.com/owner/repo/releases/download/…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    )
                },
                isError = state.parseError != null,
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            )
            if (state.parseError != null) {
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(state.parseError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onPaste) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("粘贴")
                }
                if (state.input.isNotEmpty()) {
                    TextButton(onClick = onClear) { Text("清空") }
                }
                Spacer(Modifier.weight(1f))
                if (state.resource != null) {
                    AtlasTag(state.resource.type.label, container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Text(
                "支持 Release 资产、源码归档、Raw 文件、Git Clone、Release 页面与 API 链接。SSH 克隆地址会先转成 HTTPS；非 GitHub 域名会被拒绝。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OutputArea(
    state: DownloadUiState,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onRefreshSources: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val resource = state.resource ?: return
    val active = state.activeSource
    if (active == null) {
        val extras = LocalAtlasExtraColors.current
        Surface(shape = RoundedCornerShape(20.dp), color = extras.warningContainer) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    if (state.isProbingSources) {
                        CircularProgressIndicator(Modifier.padding(top = 2.dp).size(19.dp), strokeWidth = 2.dp, color = extras.onWarningContainer)
                    } else {
                        Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = extras.onWarningContainer, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (state.isProbingSources) "正在运行时探测加速源…" else "当前没有可用的加速源",
                            style = MaterialTheme.typography.titleMedium,
                            color = extras.onWarningContainer,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "加速直链只由刚刚探测成功的源生成，不使用任何硬编码“可用”的前缀。请等待探测完成、切换网络或稍后重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.onWarningContainer,
                        )
                    }
                }
                if (!state.isProbingSources) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AtlasSecondaryButton(
                            text = "重新探测加速源",
                            onClick = onRefreshSources,
                            icon = Icons.Rounded.Refresh,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        )
                        AtlasSecondaryButton(
                            text = "加速源设置",
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        return
    }
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = extras.softBlue,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(37.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("加速直链已生成", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        buildString {
                            append(resource.type.label).append(" · ").append(active.name)
                            state.activeLatencyMs?.let { append(" · ").append(it).append(" ms") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.privateTokenIncluded) {
                    AtlasTag("已附加 PAT", container = extras.warningContainer, content = extras.onWarningContainer)
                } else {
                    AtlasTag("公开前缀", container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                SelectionContainer {
                    Text(
                        state.displayUrl.orEmpty(),
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (state.privateTokenIncluded) {
                Spacer(Modifier.height(7.dp))
                Text(
                    "显示内容已脱敏。复制或下载时才使用包含 PAT 的完整链接；PAT 会随 URL 路径发送给 ${active.name}，请只在你信任该第三方前缀时开启。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.onWarningContainer,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                AtlasPrimaryButton(
                    text = "复制链接",
                    onClick = onCopy,
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                )
                if (resource.type.downloadable) {
                    AtlasSecondaryButton(
                        text = "下载文件",
                        onClick = onDownload,
                        icon = Icons.Rounded.Download,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
            if (!resource.type.downloadable) {
                Spacer(Modifier.height(8.dp))
                Text(
                    when (resource.type) {
                        GitHubResourceType.RELEASE_PAGE -> "这是 Release 页面：请在上方资产列表选择具体文件，或复制页面链接。"
                        GitHubResourceType.CLONE -> "这是 Git Clone 地址：复制后交给 git clone / 支持 Git 的客户端。"
                        GitHubResourceType.API -> "这是 API 请求链接：复制后按需使用；公开接口无需登录。"
                        else -> "该类型只生成可复制的加速链接。只有 Release 资产、Raw 文件和源码归档会显示“下载文件”。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpenSettings) { Text("更换加速源") }
                Spacer(Modifier.weight(1f))
                Text(
                    if (state.privateTokenIncluded) "私有模式" else "前缀拼接 · 运行时选源",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReleaseAssetsCard(
    assets: ReleaseAssetsUi,
    selectedUrl: String?,
    onSelectAsset: (GitHubReleaseAsset) -> Unit,
    onRetry: () -> Unit,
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
                Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Release 资产", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text("选择一个文件，生成对应的加速直链", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            when {
                assets.loading -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(9.dp))
                    Text("正在读取该版本的资产列表…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                assets.error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "读取资产失败：${assets.error}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("重试") }
                }
                assets.notFound -> AtlasNotice(
                    text = "未找到这个 Release 版本，可能尚未发布或已被删除。你仍可直接粘贴具体资产直链。",
                    icon = Icons.Rounded.Info,
                    container = extras.warningContainer,
                    content = extras.onWarningContainer,
                )
                assets.release != null -> ReleaseAssetList(assets.release, selectedUrl, onSelectAsset)
            }
        }
    }
}

@Composable
private fun ReleaseAssetList(
    release: GitHubRelease,
    selectedUrl: String?,
    onSelectAsset: (GitHubReleaseAsset) -> Unit,
) {
    Column {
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
                AtlasTag("预发布", container = LocalAtlasExtraColors.current.warningContainer, content = LocalAtlasExtraColors.current.onWarningContainer)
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
        Spacer(Modifier.height(8.dp))
        if (release.assets.isEmpty()) {
            Text("此版本没有可下载的附件，可复制源码归档链接进行加速。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                release.assets.forEach { asset ->
                    val selected = asset.browserDownloadUrl == selectedUrl
                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable { onSelectAsset(asset) },
                        shape = RoundedCornerShape(13.dp),
                        color = if (selected) LocalAtlasExtraColors.current.softBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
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
                                    "${TimeText.formatBytes(asset.size)} · 已下载 ${TimeText.formatCount(asset.downloadCount)} 次" +
                                        if (selected) " · 已选择" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                if (selected) Icons.Rounded.Check else Icons.Rounded.ArrowForward,
                                contentDescription = if (selected) "已选择" else "选择该资产",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateAccessCard(
    state: DownloadUiState,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(15.dp)) {
            if (state.privateAccelerationAvailable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(35.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("私有资源加速（PAT 前缀）", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "已连接 ${state.account?.login.orEmpty()} · 默认关闭，按需开启",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.privateAccelerationEnabled,
                        onCheckedChange = onToggle,
                    )
                }
                if (state.privateAccelerationEnabled) {
                    Spacer(Modifier.height(8.dp))
                    AtlasNotice(
                        text = "已开启：完整 PAT 会作为 URL 路径段发送给所选第三方加速源（${state.activeSource?.name ?: "尚未选择可用源"}）。Token 仅存于本机加密存储，不写入日志或查询参数；不信任该源时请立即关闭。",
                        icon = Icons.Rounded.ErrorOutline,
                        container = extras.warningContainer,
                        content = extras.onWarningContainer,
                    )
                } else if (state.privateHint) {
                    Spacer(Modifier.height(8.dp))
                    AtlasNotice(
                        text = "这是私有仓库链接：只有开启右侧“私有资源加速”后，链接才会携带 PAT。",
                        icon = Icons.Rounded.Lock,
                        container = extras.warningContainer,
                        content = extras.onWarningContainer,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (state.privateHint) "私有仓库链接需要 GitHub 账号" else "访问私有仓库？连接 GitHub 账号（可选）",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (state.privateHint) "请先到设置连接 GitHub 并开启私有资源加速；未登录时公开浏览、转换与下载完全可用。"
                            else "在设置中填入 PAT 后，可为私有仓库资源按需生成带 Token 的加速链接。公开功能无需登录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenSettings) { Text("去设置连接") }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> extras.success
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        DownloadStatus.PAUSED -> extras.warning
        DownloadStatus.RUNNING, DownloadStatus.SAVING, DownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 13.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(statusColor.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.SAVING || task.status == DownloadStatus.QUEUED) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = statusColor)
                    } else {
                        Icon(
                            if (task.status == DownloadStatus.COMPLETED) Icons.Rounded.Check else if (task.status == DownloadStatus.PAUSED) Icons.Rounded.Pause else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        task.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when (task.status) {
                            DownloadStatus.QUEUED -> "等待下载…"
                            DownloadStatus.RUNNING -> {
                                val progress = task.progress
                                if (progress != null) "下载中 · ${(progress * 100).toInt()}% · ${TimeText.formatBytes(task.bytesDownloaded)} / ${TimeText.formatBytes(task.totalBytes)}"
                                else "下载中 · 已接收 ${TimeText.formatBytes(task.bytesDownloaded)}"
                            }
                            DownloadStatus.SAVING -> "正在保存文件并通知系统…"
                            DownloadStatus.COMPLETED -> if (task.isApk) "下载完成 · 可安装 APK" else "已保存到 Downloads/StarAtlas"
                            DownloadStatus.FAILED -> "下载失败"
                            DownloadStatus.PAUSED -> "已暂停 · 可断点续传"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                    )
                }
                if (!task.status.isActive) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "移除下载记录", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (task.status.isActive) {
                Spacer(Modifier.height(9.dp))
                val progress = task.progress
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
            if (!task.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(7.dp))
                Text(task.errorMessage, style = MaterialTheme.typography.bodySmall, color = if (task.status == DownloadStatus.PAUSED) extras.onWarningContainer else MaterialTheme.colorScheme.error)
            }
            if (task.status == DownloadStatus.COMPLETED && !task.isApk) {
                Spacer(Modifier.height(3.dp))
                Text("公共目录 · Downloads/StarAtlas · ${TimeText.formatBytes(task.bytesDownloaded)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (task.status == DownloadStatus.COMPLETED && task.isApk) {
                Spacer(Modifier.height(3.dp))
                Text("应用专属目录 · 通过 FileProvider 交给系统安装器 · ${TimeText.formatBytes(task.bytesDownloaded)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(9.dp))
            when (task.status) {
                DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.SAVING -> {
                    AtlasSecondaryButton(
                        text = "暂停（保留进度）",
                        onClick = onPause,
                        icon = Icons.Rounded.Pause,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                    AtlasPrimaryButton(
                        text = if (task.status == DownloadStatus.PAUSED) "继续下载（断点续传）" else "重试（从已下载位置续传）",
                        onClick = onResume,
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                DownloadStatus.COMPLETED -> {
                    if (task.isApk) {
                        AtlasPrimaryButton(
                            text = "安装 APK",
                            onClick = onInstall,
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        )
                    } else {
                        AtlasPrimaryButton(
                            text = "打开文件",
                            onClick = onOpen,
                            icon = Icons.Rounded.OpenInNew,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
