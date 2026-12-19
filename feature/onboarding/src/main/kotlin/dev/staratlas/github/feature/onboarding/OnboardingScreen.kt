package dev.staratlas.github.feature.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.staratlas.github.core.designsystem.AtlasChip
import dev.staratlas.github.core.designsystem.AtlasIconButton
import dev.staratlas.github.core.designsystem.AtlasLogo
import dev.staratlas.github.core.designsystem.AtlasNotice
import dev.staratlas.github.core.designsystem.AtlasPrimaryButton
import dev.staratlas.github.core.designsystem.AtlasSecondaryButton
import dev.staratlas.github.core.designsystem.AtlasTag
import dev.staratlas.github.core.designsystem.LocalAtlasExtraColors
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.network.AcceleratorCatalog
import dev.staratlas.github.core.network.AcceleratorProbeResult
import dev.staratlas.github.core.network.AcceleratorSelectionMode
import dev.staratlas.github.core.network.AcceleratorSource
import dev.staratlas.github.core.network.AcceleratorState
import dev.staratlas.github.core.network.CheckState
import dev.staratlas.github.core.network.ConnectivityReport
import dev.staratlas.github.core.network.LayerReport
import dev.staratlas.github.core.network.ProbeLayer
import dev.staratlas.github.core.network.ProbeRunState

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinished: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) {
        if (state.finished) onFinished()
    }
    if (state.step == 2) {
        PreferenceStep(
            selectedCategories = state.selectedCategories,
            selectedPlatforms = state.selectedPlatforms,
            isFinishing = state.isFinishing,
            onBack = viewModel::backToConnectivity,
            onToggleCategory = viewModel::setCategorySelected,
            onTogglePlatform = viewModel::setPlatformSelected,
            onFinish = viewModel::finish,
        )
    } else {
        ConfigStep(state = state, viewModel = viewModel)
    }
}

@Composable
private fun ConfigStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 18.dp)) {
            item { OnboardingHero(step = 1) }
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(16.dp))
                    DiagnosticsCard(
                        report = state.report,
                        onDiagnoseAgain = viewModel::diagnoseAgain,
                    )
                    if (state.report.isComplete) {
                        Spacer(Modifier.height(12.dp))
                        EnabledAccelerationCard(
                            state = state,
                            onOpenNetworkSettings = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            onRetry = viewModel::diagnoseAgain,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    AccelerationOptionsCard(
                        accelerator = state.accelerator,
                        onAuto = viewModel::selectAuto,
                        onManual = viewModel::selectManual,
                        onRefresh = viewModel::refreshSources,
                    )
                }
            }
        }
        BottomActionBar {
            val blockedHint = when {
                state.report.isRunning -> "正在完成连通性诊断，请稍候…"
                !state.report.isComplete -> "等待连通性诊断"
                !state.canContinueFromConnectivity && state.report.directAvailable != true && state.accelerator.isProbing ->
                    "正在探测可用加速源，请稍候…"
                !state.canContinueFromConnectivity -> "直连不可用且没有可用的加速源。请切换网络或稍后重新探测。"
                else -> null
            }
            if (blockedHint != null) {
                Text(
                    blockedHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.report.isComplete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            AtlasPrimaryButton(
                text = "下一步：选择兴趣",
                onClick = viewModel::goToPreferences,
                enabled = state.canContinueFromConnectivity,
                icon = Icons.Rounded.ArrowForward,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun OnboardingHero(step: Int) {
    val extras = LocalAtlasExtraColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Brush.linearGradient(extras.heroGradient)),
    ) {
        Column(modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AtlasLogo(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text("星图 GitHub", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Spacer(Modifier.weight(1f))
                Text("免费开源 · 本地优先", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.82f))
            }
            Spacer(Modifier.height(22.dp))
            Text("GitHub 源配置", style = MaterialTheme.typography.headlineLarge, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(
                "先诊断网络卡在哪一层，再选择公开、免费且此刻真正可用的下载加速前缀。",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.88f),
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStepBadge("1", "连通性与加速源", active = step == 1)
                HeroStepBadge("2", "兴趣偏好", active = step == 2)
            }
        }
    }
}

@Composable
private fun HeroStepBadge(number: String, label: String, active: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = if (active) 0.24f else 0.10f),
        border = if (active) BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (active) 0.95f else 0.3f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) MaterialTheme.colorScheme.primary else Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = if (active) 1f else 0.72f),
            )
        }
    }
}

@Composable
private fun DiagnosticsCard(report: ConnectivityReport, onDiagnoseAgain: () -> Unit) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("连通性诊断", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text("分层探测 · 失败即停", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    report.runState == ProbeRunState.RUNNING -> Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text("探测中", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    report.isComplete && report.directAvailable == true -> AtlasTag(
                        "直连可用",
                        container = extras.successContainer,
                        content = extras.onSuccessContainer,
                    )
                    report.isComplete -> AtlasTag(
                        "直连受限",
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    else -> AtlasTag("等待探测", container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))

            if (report.isRunning && report.activeLayer == null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.2.dp)
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("预检网络能力", style = MaterialTheme.typography.titleSmall)
                        Text("通过 NetworkCapabilities 检查当前网络是否具备 INTERNET 能力", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            LayerRow(report.dns)
            if (report.dns.state == CheckState.FAILED || report.dns.state == CheckState.PASSED) Spacer(Modifier.height(2.dp))
            LayerRow(report.tcp)
            if (report.tcp.state == CheckState.FAILED || report.tcp.state == CheckState.PASSED) Spacer(Modifier.height(2.dp))
            LayerRow(report.https)

            when {
                report.isComplete && report.directAvailable == true -> {
                    Spacer(Modifier.height(10.dp))
                    AtlasNotice(
                        text = "三层全部通过，直连可用。仍推荐配置下载加速前缀：Release 大文件直连可能较慢。",
                        icon = Icons.Rounded.CheckCircle,
                        container = extras.successContainer,
                        content = extras.onSuccessContainer,
                    )
                }
                report.isComplete && report.failureTitle != null -> {
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer) {
                        Column(modifier = Modifier.fillMaxWidth().padding(13.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(report.failureTitle.orEmpty(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                report.failureHint.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                            )
                        }
                    }
                }
            }

            if (report.isComplete) {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    AtlasSecondaryButton(
                        text = "重新诊断",
                        onClick = onDiagnoseAgain,
                        icon = Icons.Rounded.Refresh,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerRow(layer: LayerReport) {
    val extras = LocalAtlasExtraColors.current
    val (container, content) = when (layer.state) {
        CheckState.PASSED -> extras.successContainer to extras.onSuccessContainer
        CheckState.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        CheckState.RUNNING -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        CheckState.PENDING -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        CheckState.SKIPPED -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(container),
            contentAlignment = Alignment.Center,
        ) {
            when (layer.state) {
                CheckState.PASSED -> Icon(Icons.Rounded.Check, contentDescription = "通过", tint = content, modifier = Modifier.size(18.dp))
                CheckState.FAILED -> Icon(Icons.Rounded.Close, contentDescription = "失败", tint = content, modifier = Modifier.size(18.dp))
                CheckState.RUNNING -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = content)
                CheckState.SKIPPED -> Icon(Icons.Rounded.Remove, contentDescription = "未执行", tint = content, modifier = Modifier.size(16.dp))
                CheckState.PENDING -> Text("${layer.layer.number}", style = MaterialTheme.typography.labelMedium, color = content, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${layer.layer.number} · ${layer.layer.title}",
                style = MaterialTheme.typography.titleSmall,
                color = if (layer.state == CheckState.SKIPPED || layer.state == CheckState.PENDING) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                layer.summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (layer.state == CheckState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (layer.state == CheckState.FAILED && layer.details.any { !it.passed }) {
                Spacer(Modifier.height(4.dp))
                layer.details.filterNot { it.passed }.forEach { detail ->
                    Text(
                        "${detail.label}：${detail.value}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EnabledAccelerationCard(
    state: OnboardingUiState,
    onOpenNetworkSettings: () -> Unit,
    onRetry: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    val accelerator = state.accelerator
    val active = accelerator.activeSource
    val direct = state.report.directAvailable == true
    when {
        active != null -> {
            val latency = accelerator.probeFor(active.id)?.latencyMs
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = extras.softBlue,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("当前启用的加速方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (direct) "直连优先 + 下载前缀加速" else "前缀加速（共享受限的 GitHub 请求与下载）",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            buildString {
                                append(if (direct) "下载经 " else "经 ")
                                append(active.name)
                                if (latency != null) append(" · ${latency} ms")
                                append("（${if (accelerator.policy.mode == AcceleratorSelectionMode.AUTO) "自动最快" else "手动优先"}）")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (direct) "GitHub API 与页面优先直连；下载链接使用运行时探测选出的前缀。" else
                                "直连探测未全部通过，应用已自动切换到可用的公益前缀；该方式不修改系统 DNS 或 VPN。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        accelerator.isProbing -> {
            AtlasNotice(
                text = "直连未完全可用，正在并发探测 ${AcceleratorCatalog.sources.size} 个内置加速前缀的实时延迟…",
                icon = Icons.Rounded.Bolt,
                container = extras.softBlue,
                content = MaterialTheme.colorScheme.onSurface,
            )
        }
        direct -> {
            AtlasNotice(
                text = "直连可用，但下载加速前缀当前暂无可用节点。仍可继续浏览公开内容；下载若较慢，请稍后重新探测。",
                icon = Icons.Rounded.Info,
                container = extras.warningContainer,
                content = extras.onWarningContainer,
            )
        }
        else -> {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(21.dp))
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("直连不可用，且所有加速源暂不可用", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "请切换 Wi-Fi / 移动数据后点击“重新探测”，或稍后重试。所有源的可用性均来自刚刚的运行时探测，未启用任何硬编码兜底或静默失败。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AtlasSecondaryButton(
                            text = "打开网络设置",
                            onClick = onOpenNetworkSettings,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        )
                        AtlasSecondaryButton(
                            text = "重新探测",
                            onClick = onRetry,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccelerationOptionsCard(
    accelerator: AcceleratorState,
    onAuto: () -> Unit,
    onManual: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.cardBorder),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("加速策略", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text("下载加速的前缀来源 · 可自动或手动", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (accelerator.isProbing) {
                    CircularProgressIndicator(Modifier.padding(11.dp).size(20.dp), strokeWidth = 2.2.dp)
                } else {
                    AtlasIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "重新探测加速源",
                        onClick = onRefresh,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onAuto).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = accelerator.policy.mode == AcceleratorSelectionMode.AUTO,
                    onClick = onAuto,
                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动选择最快", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("使用此刻可用且探测延迟最低的前缀", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            AcceleratorCatalog.sources.forEachIndexed { index, source ->
                val probe = accelerator.probeFor(source.id)
                val selected = accelerator.policy.mode == AcceleratorSelectionMode.MANUAL &&
                    accelerator.policy.manualSourceId == source.id
                SourceRow(
                    source = source,
                    probe = probe,
                    selected = selected,
                    active = accelerator.activeSourceId == source.id,
                    fastest = accelerator.fastestSourceId == source.id,
                    isProbing = accelerator.isProbing,
                    onClick = { onManual(source.id) },
                )
                if (index != AcceleratorCatalog.sources.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 40.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "所有前缀均为第三方公益/免费服务，可用性与速度可能波动。成功结果缓存 5 分钟，失败源冷却 1 分钟后才可重试；不含任何“永久可用”假设。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: AcceleratorSource,
    probe: AcceleratorProbeResult?,
    selected: Boolean,
    active: Boolean,
    fastest: Boolean,
    isProbing: Boolean,
    onClick: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    val available = probe?.available == true
    val canSelect = available
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = canSelect, onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = canSelect,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.size(40.dp),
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
                    Spacer(Modifier.width(6.dp))
                    AtlasTag("使用中", container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
                } else if (fastest && !active) {
                    Spacer(Modifier.width(6.dp))
                    AtlasTag("最快", container = extras.successContainer, content = extras.onSuccessContainer)
                }
            }
            Text(
                source.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (probe != null && !probe.available) {
                Text(
                    "不可用 · ${probe.error ?: "探测失败"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            isProbing && probe == null -> {
                CircularProgressIndicator(Modifier.padding(end = 6.dp).size(16.dp), strokeWidth = 2.dp)
            }
            probe == null -> Text("待检测", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            available -> Text(
                "${probe.latencyMs ?: 0} ms",
                style = MaterialTheme.typography.labelLarge,
                color = extras.success,
                fontWeight = FontWeight.Bold,
            )
            else -> Text("不可用", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun BottomActionBar(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        shadowElevation = 12.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp), content = content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferenceStep(
    selectedCategories: Set<String>,
    selectedPlatforms: Set<String>,
    isFinishing: Boolean,
    onBack: () -> Unit,
    onToggleCategory: (String, Boolean) -> Unit,
    onTogglePlatform: (String, Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val extras = LocalAtlasExtraColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 14.dp)) {
            item {
                OnboardingHero(step = 2)
            }
            item {
                Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                    Spacer(Modifier.height(18.dp))
                    Text("你更关心哪些方向？", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "只用于在本机排序推荐流。可多选，也可以跳过；取消某项后，下一次刷新会重新生成查询。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Category, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("分类", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        Spacer(Modifier.width(8.dp))
                        Text("${selectedCategories.size} 已选", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(9.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Category.entries.forEach { category ->
                            AtlasChip(
                                text = category.label,
                                selected = category.id in selectedCategories,
                                onClick = { onToggleCategory(category.id, category.id !in selectedCategories) },
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("平台", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        Spacer(Modifier.width(8.dp))
                        Text("${selectedPlatforms.size} 已选", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(9.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Platform.entries.forEach { platform ->
                            AtlasChip(
                                text = platform.label,
                                selected = platform.id in selectedPlatforms,
                                onClick = { onTogglePlatform(platform.id, platform.id !in selectedPlatforms) },
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    val summary = when {
                        selectedCategories.isEmpty() && selectedPlatforms.isEmpty() ->
                            "尚未选择偏好：首页会先展示综合热门项目，并保留 20% 的探索内容。公开浏览、下载加速和链接转换都不受影响。"
                        selectedCategories.isNotEmpty() && selectedPlatforms.isNotEmpty() ->
                            "已选 ${selectedCategories.size} 个分类 × ${selectedPlatforms.size} 个平台。首页会优先匹配这些标签的项目，并在每 5 项中保留 1 项探索内容。"
                        else -> "已选 ${selectedCategories.size} 个分类、${selectedPlatforms.size} 个平台。首页会优先展示命中任一已选维度的项目。"
                    }
                    AtlasNotice(
                        text = summary,
                        icon = Icons.Rounded.AutoAwesome,
                        container = extras.softBlue,
                        content = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 2.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "偏好、收藏与隐式信号（点击 / 收藏 / 转换）只保存在这台设备上，不需要 GitHub 登录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        BottomActionBar {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AtlasSecondaryButton(
                    text = "上一步",
                    onClick = onBack,
                    icon = Icons.Rounded.ArrowBack,
                    modifier = Modifier.weight(0.38f),
                    enabled = !isFinishing,
                )
                AtlasPrimaryButton(
                    text = if (selectedCategories.isEmpty() && selectedPlatforms.isEmpty()) "使用热门推荐" else "开始探索",
                    onClick = onFinish,
                    icon = Icons.Rounded.ArrowForward,
                    loading = isFinishing,
                    modifier = Modifier.weight(0.62f),
                )
            }
            if (selectedCategories.isNotEmpty() || selectedPlatforms.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text(
                        "跳过偏好，直接进入",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isFinishing, onClick = onFinish)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
