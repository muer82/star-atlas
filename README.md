<img src="docs/assets/icon.png" width="92" align="right" alt="星图 GitHub 图标" />

# 星图 GitHub（StarAtlas）

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Platform: Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin 2.0.21](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose Material 3](https://img.shields.io/badge/UI-Compose%20Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![CI](https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?logo=githubactions&logoColor=white)](.github/workflows/ci.yml)

面向中国大陆网络环境的免费开源 GitHub 应用发现客户端：仅 Android 原生，提供 **GitHub 连通性分层诊断、公益前缀加速、按平台/分类发现项目、本地偏好推荐、Release 资产预览与可断点续传的下载加速**。

应用本身不托管任何项目文件，也不使用付费 API 或付费加速服务。所有公开内容浏览、链接转换与下载功能都不要求登录 GitHub。

> 非 GitHub 官方应用，与 GitHub, Inc. 无关联。“GitHub”仅用于指明所访问的服务。所有内置加速前缀均为第三方公益/免费服务，**可用性和速度可能波动，是否使用始终由运行时探测决定**。

![StarAtlas 社交预览](docs/assets/social-preview.png)

> **项目状态**：`v0.1.0` 是首个公开版本；可安装的 Debug APK 与 SHA-256 校验文件随 GitHub Releases 发布，推送 `v*` 标签或手动运行 Release 工作流后自动构建并附加。维护与发布流程见 [docs/PUBLISHING.md](docs/PUBLISHING.md)。

## 界面预览

以下均为 Android 15 模拟器上的真实运行截图（已缩放为预览尺寸）：

<table>
  <tr>
    <td align="center"><img src="docs/assets/screenshots/01-onboarding.jpg" width="175" alt="首次配置与连通性诊断" /><br /><sub>首次配置与连通性诊断</sub></td>
    <td align="center"><img src="docs/assets/screenshots/02-home-dark.jpg" width="175" alt="首页推荐（暗黑主题）" /><br /><sub>首页推荐（暗黑主题）</sub></td>
    <td align="center"><img src="docs/assets/screenshots/03-detail.jpg" width="175" alt="项目详情、Release 与 README" /><br /><sub>项目详情、Release 与 README</sub></td>
    <td align="center"><img src="docs/assets/screenshots/04-download-convert.jpg" width="175" alt="链接转换与下载加速" /><br /><sub>链接转换与下载加速</sub></td>
    <td align="center"><img src="docs/assets/screenshots/05-settings-dark.jpg" width="175" alt="设置（暗黑主题）" /><br /><sub>设置（暗黑主题）</sub></td>
  </tr>
</table>

## 项目概览

| 项目 | 值 |
|---|---|
| 包名 | `dev.staratlas.github` |
| 版本 | `0.1.0`（versionCode 1） |
| 下载 | 从仓库的 **Releases** 页面下载（推送 `v*` 标签后由工作流附加 Debug APK 与 SHA-256）；或按“构建”自行生成 |
| minSdk / targetSdk / compileSdk | 24 / 35 / 35 |
| 技术栈 | Kotlin 2.0.21、Jetpack Compose（Material 3）、MVVM + Repository + StateFlow、Room、DataStore Preferences、EncryptedSharedPreferences、OkHttp 4.12、kotlinx.serialization、Coil |
| 协议 | Apache License 2.0（见 [LICENSE](LICENSE)） |
| 签名 | Debug APK 使用 Android Debug 签名；正式分发前请用你自己的发布密钥重新签名 |

## 功能总览

- **首次配置引导**：首次打开先进入“GitHub 源配置”页，而不是内容流；完成诊断与加速源选择后，再经过一屏轻量兴趣偏好引导进入首页。
- **三层连通性探测**：`NetworkCapabilities` 预检 → DNS（4 个域名）→ TCP 443（每个 IP 3 秒）→ `GET https://api.github.com/rate_limit`（5 秒、仅 2xx 通过）。任一层失败即停止，后续层标为“未执行”，并给出具体说明与可操作建议。
- **纯前缀加速（内置）**：内置 6 个 gh-proxy 兼容的公益/免费前缀；启动、手动刷新或网络变化时并发做真实 GET 延迟探测（Range 0–255 并要求匹配已知内容），不把任何源硬编码为“可用”。
- **自动/手动选源**：自动模式选当前延迟最低的可用源；手动模式固定用户所选源，但所选源不可用时自动回退到最快可用源，绝不继续使用已判定不可用的源。
- **推荐流**：按用户选择的分类 × 平台生成查询，结合 stars、近期活跃、隐式信号与收藏进行本地加权；约 20% 的探索内容（每 5 项中的第 5 项）来自 Trending/热点。
- **发现页**：平台（Android、iOS、Linux、Windows、macOS、跨平台、其他）与分类（AI、网络、实用工具、安全、媒体、开发工具、其他）浏览；支持 stars / updated 排序和“加载更多”。
- **详情页**：项目摘要、全部命中平台/分类、Stars/Forks/Issues、Release 版本与资产列表、README 轻量纯文本/Markdown 预览；Release 资产一键带入转换页。
- **链接转换**：粘贴 GitHub 链接自动生成加速直链；支持 Release 资产、源码归档、Raw、Git Clone（含 SSH→HTTPS）、Release 页面、API 链接；Release 页面会读取该版本并展示资产列表供选择。
- **下载**：OkHttp + 前台服务；`.part` 文件 + `Range` 断点续传；暂停、失败重试；系统通知进度；非 APK 保存到公共 `Downloads/StarAtlas`（Android 10+ 经 MediaStore，旧系统用 MediaScanner + 存储权限）；APK 保存到应用专属下载目录，使用 FileProvider + `ACTION_VIEW` 引导系统安装。
- **设置**：重新诊断/刷新源、自动或手动选源、浅色/暗黑/跟随系统、动态色开关、偏好管理、清除隐式权重、PAT 连接/断开、私有资源加速开关、我的仓库列表、README/开源说明。
- **本地优先**：偏好、隐式权重、收藏、缓存、设置均只存本机；Token 仅存 Android Keystore 加持的加密存储；无广告、无追踪、无崩溃上报 SDK、无远程推荐服务。

## 界面结构

底部四个主入口：**首页**（推荐流）、**发现**（平台/分类浏览）、**加速**（链接转换与下载任务）、**设置**。  
二级页面：**项目详情**、**我的仓库**；首次启动另有两步式 **GitHub 源配置 / 兴趣偏好** 引导。

首次启动默认 **浅色 + 星图蓝**。只有用户在设置中手动选择“暗黑”或“跟随系统”后，主题模式才改变并持久化；Android 12+ 可额外打开 Material You 动态色（关闭时固定品牌蓝色）。

## 工程结构

单仓库、Gradle Kotlin DSL，共 11 个模块：

```text
star-atlas/
├── app/                       # Application、AppContainer、MainActivity、Compose 导航、主题入口
├── core/
│   ├── model/                 # 纯 Kotlin：数据模型、Topic 白名单、链接解析、推荐评分与查询规划
│   ├── network/               # ConnectivityProbe、AcceleratorManager、GitHubRequestExecutor、NetworkWatcher
│   ├── data/                  # GitHubApi、Room 缓存、DataStore、加密 Token、Auth/Content/Preference 仓库、转换服务
│   └── designsystem/          # 蓝色 Material 3 主题、通用组件、RepoCard、头像、空状态
├── feature/
│   ├── onboarding/            # 连通性诊断、加速策略、兴趣偏好引导
│   ├── feed/                  # 首页推荐流 + 平台/分类浏览
│   ├── detail/                # 项目详情、Release 资产、README 渲染
│   ├── download/              # 链接转换、Release 资产选择、DownloadCenter、前台服务、通知、文件保存/安装
│   └── settings/              # 外观、加速源、偏好、PAT 账号、我的仓库
├── .github/
│   ├── workflows/ci.yml       # 单元测试 + Lint + Debug APK 构建
│   ├── workflows/release.yml  # 推送 v* 标签时构建并发布 GitHub Release
│   ├── ISSUE_TEMPLATE/        # Bug / Feature 表单
│   ├── pull_request_template.md
│   └── dependabot.yml         # Gradle 与 Actions 每周依赖更新
├── docs/
│   ├── PUBLISHING.md          # 开源发布清单、仓库设置与首版发布步骤
│   └── assets/                # 图标、社交预览与真实运行截图
├── gradle/libs.versions.toml  # 版本目录
├── CONTRIBUTING.md / CODE_OF_CONDUCT.md / SECURITY.md / CHANGELOG.md / NOTICE
├── README.md
└── LICENSE
```

依赖方向：`app → feature:* → core:data / core:network / core:model / core:designsystem`。  
特性模块之间不直接依赖，由 `app` 在 `StarAtlasRoot.kt` 中完成导航与 ViewModel 工厂接线。依赖注入为手写 `AppContainer`（未引入 Hilt/Koin），以减少构建复杂度并保持单仓库独立可构建。

## 关键接口

### GitHubRequestExecutor

定义于 [`core/network/.../GitHubRequestExecutor.kt`](core/network/src/main/kotlin/dev/staratlas/github/core/network/GitHubRequestExecutor.kt)：

```kotlin
suspend fun execute(request: GitHubRequest): GitHubHttpResponse
```

- 公开请求：若最近一次探测显示直连可用（或尚未知），先直连，当前可用前缀作为后备；若显示直连不可用，只走当前前缀。网络异常或 429/503 重试耗尽后切换线路。
- 429/503：指数退避 `350 ms → 700 ms → …`，上限 1.5 秒；`Retry-After` 以秒计并封顶 3 秒；默认最多重试 2 次。
- GitHub 未认证 Search 配额耗尽时常返回 **HTTP 403**（`X-RateLimit-Remaining: 0` 或 `Retry-After`）；执行器将其视作线路级限流，不在同一线路上盲目重试，直接尝试另一条可用线路。普通的 403（无网络/配额/限流特征）作为 GitHub 的真实响应原样返回，由 API 层转为可读错误。
- 账号请求（`authenticated=true`）：**只**允许直连并附带 `Authorization: Bearer <PAT>`；若直连当前不可用直接失败，不把 Token 或 Authorization 请求头发给任何加速源。
- 私有资源前缀：仅当 `allowPrivatePrefix=true` 且用户已在设置中打开私有资源加速、且存在 PAT 时，候选加速 URL 才变为 `前缀/token/<PAT>/<原始 URL>`。
- `rateLimit` StateFlow 根据 `X-RateLimit-*` 响应头更新，供首页/浏览页显示当前接口配额。
- 统一返回 `GitHubHttpResponse(code, headers, body)`；错误消息由 `GitHubApiException` / `GitHubRequestException` 提供，不向 UI 暴露第三方异常原文。

### AcceleratorManager

定义于 [`core/network/.../Accelerator.kt`](core/network/src/main/kotlin/dev/staratlas/github/core/network/Accelerator.kt)：

```kotlin
val state: StateFlow<AcceleratorState>
suspend fun ensureFresh()
suspend fun probeAll(force: Boolean = false): List<AcceleratorProbeResult>
suspend fun selectAuto()
suspend fun selectManual(sourceId: String)
fun currentActiveSource(): AcceleratorSource?
```

- 探测结果缓存 **5 分钟**；成功结果 5 分钟内不重复探测；失败源冷却 **1 分钟**，冷却期内即使 `force=true` 也不重试；冷却结束后下一次 `probeAll` / `ensureFresh` 才允许重试。
- 所有探测在 `Dispatchers.IO` 并发执行；单源超时 8 秒，连接超时 4 秒，读取超时 7 秒。
- `state.activeSource` 永远是可用的（或为 `null`）；探测结果、最快源、策略和当前生效源均通过 StateFlow 暴露。
- 探测由 `AcceleratorProber` 接口抽象，默认实现 `HttpAcceleratorProber` 走 OkHttp；单元测试使用可控假实现验证缓存、冷却、回退与优先级。

### ConnectivityProbe

定义于 [`core/network/.../Connectivity.kt`](core/network/src/main/kotlin/dev/staratlas/github/core/network/Connectivity.kt)：

```kotlin
val report: StateFlow<ConnectivityReport>
suspend fun probe(): ConnectivityReport
```

Android 侧由 `AndroidConnectivityGateway` 实现 DNS/TCP/HTTPS 与 `NetworkCapabilities` 预检；状态机核心与 Android API 解耦，单元测试通过 `ConnectivityGateway` 注入故障。

### PreferenceRepository

定义于 [`core/data/.../PreferenceRepository.kt`](core/data/src/main/kotlin/dev/staratlas/github/core/data/PreferenceRepository.kt)：

```kotlin
interface PreferenceRepository {
    val preferences: StateFlow<UserPreferences>
    suspend fun current(): UserPreferences
    suspend fun setCategorySelected(categoryId: String, selected: Boolean)
    suspend fun setPlatformSelected(platformId: String, selected: Boolean)
    suspend fun toggleFavorite(repo: GitHubRepository)
    suspend fun recordSignal(repo: GitHubRepository, signal: ImplicitSignal, multiplier: Double = 1.0)
    suspend fun resetImplicitSignals()
}
```

实现为 `DataStorePreferenceRepository`，设置/偏好共用单一 DataStore 文件；隐式权重存为原始字符串集合（`category:<id>=<weight>`、`platform:<id>=<weight>`），不进入网络或缓存。

### GitHubAuthRepository

定义于 [`core/data/.../GitHubAuthRepository.kt`](core/data/src/main/kotlin/dev/staratlas/github/core/data/GitHubAuthRepository.kt)：

```kotlin
val account: StateFlow<GitHubAccount?>
suspend fun connectWithPat(rawToken: String): Result<GitHubAccount>
suspend fun disconnect()
suspend fun listRepositories(): Result<List<GitHubRepository>>
```

`connectWithPat` 先以一次性 `authTokenOverride` 直连 `GET /user` 验证，成功后才写入加密存储；UI 不会把 PAT 放进任何 StateFlow 或 SavedStateHandle。

## 连通性探测与加速源切换状态机

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Preflight: 启动 / 进入引导 / 手动重新诊断
    Preflight --> Complete: NetworkCapabilities 无 INTERNET 能力
    Preflight --> Dns: 有可用网络
    Dns --> Complete: 任一域名解析失败\n(DNS 污染/解析异常)
    Dns --> Tcp: 4/4 解析成功
    Tcp --> Complete: 任一域名 443 不可达\n(IP 可达但 443 被封/超时)
    Tcp --> Https: 4/4 域名 443 可达
    Https --> Complete: 非 2xx / TLS 失败 / 5 秒超时
    Https --> DirectAvailable: 2xx
    DirectAvailable --> AcceleratorProbe: 仍推荐配置下载前缀
    Complete --> AcceleratorProbe: 失败层 → 自动进入加速器启用流程
    AcceleratorProbe --> Routing: 并发探测 6 源
    Routing --> [*]
```

### 各层失败提示

| 层 | 失败时说明（摘要） |
|---|---|
| 预检 | “当前没有可用的网络连接” → 打开 Wi-Fi/移动数据，切换网络或稍后重试 |
| 1 · DNS | “DNS 解析失败：疑似 DNS 污染或解析异常”；列出失败域名；后续层未执行 |
| 2 · TCP 443 | “TCP 443 不可达：IP 可达但 443 被封/超时”；说明这是运营商/防火墙阻断的典型表现，后续层未执行 |
| 3 · HTTPS | “TLS/HTTPS 失败：疑似 TLS 握手或中间盒干扰”；显示 HTTP 状态或超时；DNS/TCP 仍标为通过 |

三层全部通过时标记 **直连可用**，同时仍提示并允许选择下载前缀，因为 Release 大文件直连可能较慢。

### 探测完成后如何选路

| 直连 | 存在可用前缀 | 路由 |
|---|---|---|
| 可用 | 有 | GitHub API/Trending 与下载默认走直连；前缀作为网络错误或 429/503 时的后备，界面上仍显示“下载前缀 xxx” |
| 可用 | 无 | 仍可浏览公开内容；转换页明确显示“当前没有可用的加速源”，不会生成伪可用链接 |
| 不可用 | 有 | 自动启用当前最快可用前缀，公开 GitHub 请求与下载经该前缀 |
| 不可用 | 无 | 阻止进入内容流；显示“切换网络 / 重新探测”的可操作提示，不静默失败 |

**手动选源不可用时的回退**：`AcceleratorState.activeSource` 回退到最快可用源；持久化的 `policy.manualSourceId` 保留，待该源重新探测为可用后再次生效。界面同时展示“使用中”的源与手动选择状态。

## 内置加速源

| 源 id / 显示名 | 前缀 | 说明 |
|---|---|---|
| `gh-proxy.com` | `https://gh-proxy.com` | 默认初始前缀（`AcceleratorCatalog.DEFAULT_SOURCE_ID`） |
| `hk.gh-proxy.org` | `https://hk.gh-proxy.org` | gh-proxy 香港节点 |
| `cdn.gh-proxy.org` | `https://cdn.gh-proxy.org` | gh-proxy CDN 节点 |
| `edgeone.gh-proxy.org` | `https://edgeone.gh-proxy.org` | gh-proxy EdgeOne 节点 |
| `ghfast.top` | `https://ghfast.top` | ghfast.top 公益节点 |
| `wget.la` | `https://wget.la` | wget.la 公益节点 |

说明：

1. 默认配置是 `gh-proxy.com`；首次探测完成后，在“自动选择最快”模式下使用**当前可用且延迟最低**的源，不一定仍是 `gh-proxy.com`。
2. 探测 URL 为 `前缀/https://raw.githubusercontent.com/github/gitignore/main/Global/VisualStudioCode.gitignore`，带 `Range: bytes=0-255`、`Cache-Control: no-cache`；要求响应成功且内容包含 `.vscode`，避免把挑战页/错误页误判为可用。
3. 并发、真实运行时探测，无任何硬编码“某源现在一定可用”。**所有源均为第三方公益/免费服务，可用性与速度可能波动**，应用与项目作者不对其可用性、内容、隐私实践或持续运营作保证。
4. 缓存只保存在进程内存中：应用重启、用户手动刷新、默认网络变化、缓存到期（5 分钟）或失败冷却结束（1 分钟）后的下一次使用会触发重新探测。
5. 未实现 VPN/DNS 改写（见“取舍说明”），因此应用不申请 VPN 权限，也不修改系统 DNS 或 hosts。

## 链接转换规则

实现位于 [`core/model/.../GitHubUrl.kt`](core/model/src/main/kotlin/dev/staratlas/github/core/model/GitHubUrl.kt)、`AcceleratorUrlBuilder` 与 `LinkConversionService`。

```text
公开资源：<前缀>/<原始 HTTPS GitHub URL>
私有资源：<前缀>/token/<PAT>/<原始 HTTPS GitHub URL>
```

示例：

```text
原始：https://github.com/owner/repo/releases/download/v1.0/app.apk
公开：https://gh-proxy.com/https://github.com/owner/repo/releases/download/v1.0/app.apk
私有：https://gh-proxy.com/token/<PAT>/https://github.com/owner/repo/releases/download/v1.0/app.apk
```

支持的类型：

- Release 资产：`github.com/<owner>/<repo>/releases/download/<tag>/<file>`（`.exe`、`.zip`、`.apk`、`.tar.gz` 等任意文件名）。
- 源码归档：`github.com/<owner>/<repo>/archive/...`、`codeload.github.com/...`。
- Raw：`raw.githubusercontent.com/...`、`github.com/<owner>/<repo>/raw/...`、`*.githubusercontent.com` 资源。
- Git Clone：HTTPS `.git` 地址；SSH `git@github.com:owner/repo.git`、`ssh://git@github.com/...` 与 `git://github.com/...` 会自动规范化为 HTTPS 地址。
- API：`api.github.com/...`（保留路径与查询参数）。
- Release 页面：`/releases`、`/releases/latest`、`/releases/tag/<tag>`、`/releases/expanded_assets/<tag>`；转换页通过 API 读取该版本资产并以列表展示，点击具体资产后生成对应直链。
- 普通仓库页面：生成可复制的加速页面链接（不显示“下载文件”按钮）。

安全校验：仅接受 HTTPS 的 GitHub 自有域名（`github.com`、`api.github.com`、`codeload.github.com`、`gist.github.com`、`raw.githubusercontent.com` 及 `*.githubusercontent.com`）；拒绝非 GitHub 域名、带用户名/密码的 URL、非 443 端口，防止把前缀拼接能力变成任意 URL 代理。HTTP 链接会被升级为 HTTPS。

### 私有资源与 PAT 边界

- 私有资源只在用户**已连接账号并明确打开“私有资源加速”**时附加 Token；该开关默认关闭，断开账号时自动关闭。
- PAT 进入 URL **路径段**（不是查询参数），因此会随完整链接发送给所选第三方前缀。请只在你信任该前缀时开启；界面会显示警告，屏幕上的链接默认脱敏为 `••••••••`。
- 复制或下载时使用完整链接。复制私有链接后，链接（含 PAT）会进入系统剪贴板；请妥善保管，不要公开粘贴。
- 账号验证（`GET /user`）与仓库列表（`GET /user/repos`）只走直连并使用 `Authorization` 请求头，不经过加速前缀。
- `EncryptedSharedPreferences` 使用 Android Keystore 的 AES-256-GCM 主密钥，文件级 AES-256-SIV/GCM；应用关闭系统备份/设备迁移（`allowBackup=false`、`dataExtractionRules` 全排除）。
- 项目不包含任何 `Log.*`、HTTP 日志拦截器、崩溃上报 SDK 或分析 SDK；错误消息不拼接原始异常文本，不把 PAT 写入 Room、DataStore、缓存、查询参数或日志。

## 内容、分类与推荐

### 数据来源与缓存

| 数据 | 来源 | 缓存 TTL | Room key 前缀 |
|---|---|---|---|
| Search 结果 | `GET api.github.com/search/repositories` | 30 分钟 | `search:` / `repo:` |
| Trending / 热点探索 | `github.com/trending` HTML 解析；不可用时由 Search 热点补充 | 1 小时 | `trending:` |
| 仓库详情 | `GET /repos/{owner}/{repo}` | 6 小时（另有进程内 seen 缓存） | `repo:` |
| Release 列表 / 单版本 | `GET /repos/{owner}/{repo}/releases[...]` | 15 分钟 | `releases:` / `release:` |
| README | `GET /repos/{owner}/{repo}/readme`（Base64 解码 UTF-8） | 30 分钟 | `readme:` |

缓存仅存本地 Room（表 `cache_entries`），应用启动时清理 7 天前的条目。网络/配额失败时可回退到过期缓存并在 UI 显示“来自本地缓存”的警告；无缓存时显示明确错误与重试按钮。

**匿名配额保护**：`SearchThrottle` 使用滑动窗口（默认每分钟最多 8 次 Search 请求；尚未到期时最多等待 6 秒，再远则返回可读的节流提示并回退缓存）。Search 结果缓存 30 分钟以避免重复请求；GitHub 未认证约 60 次/小时（Search 另有更低限额），实际配额以响应头为准，界面底部显示 `X-RateLimit-*`。连接 PAT 后账号请求使用直连与 Authorization，可使用更高配额。

### Trending 说明

GitHub 没有官方 Trending API，且 `github.com/trending` 可能返回登录/人机验证页或改版 HTML。`TrendingParser` 是尽力而为的纯解析器（不执行 HTML/JS），文章为空时自动改用 `stars:>500 pushed:><90 天前>` 的 Search 热点查询，并把同一结果写入 1 小时缓存；UI 会标注“由 GitHub Search 补充”。这避免 Trending 不可用时首页探索位直接消失。

### 平台/分类白名单

只用 **topics** 匹配，不用语言、描述或仓库名猜测：

- 平台：`android`、`ios`、`linux`、`windows`、`macos`（别名 `mac-os`、`osx`）、`cross-platform`（别名 `crossplatform`）。
- 分类：`ai`（别名 `artificial-intelligence`、`machine-learning`、`deep-learning`、`llm`）、`network`（`networking`）、`utility`（`utilities`）、`security`（`cybersecurity`）、`media`、`developer-tools`（`devtools`、`development-tools`）。
- 未命中任何白名单 topic 的维度归入 **“其他”**；一个项目可同时有多个平台/分类，在多个筛选下都会展示，详情页显示全部命中标签。
- “其他”平台/分类筛选会先请求宽泛的 GitHub 搜索结果，再在本机按 `TopicClassifier` 过滤；不强行归类，也不保证“其他”筛选的第一页一定非空（可继续加载下一页或换筛选）。

### 查询规划与评分

`RecommendationPlanner` 按当前显式偏好在本地生成最多 4 条查询：

- 分类与平台都选了：分类 × 平台组合，按隐式权重排序，取前 4 个；例如只选 **AI + Android** 时，第一条也是唯一一条查询是 `topic:android topic:ai`。
- 只选分类或只选平台：对应 `topic:<x>` 查询，最多 4 条。
- 未选偏好：首页使用 `stars:>2000` 综合热门 + Trending 探索。
- 设置中取消分类/平台后回到首页，`FeedViewModel` 在 `ON_RESUME` 比较偏好签名，自动用新偏好重新加载一个周期；被移除的组合不再进入查询，旧组合内容只可能通过热门/探索缓存出现，且被限制在探索位（约 20%）。

基础评分：

```text
score = 偏好命中数 × 2 + ln(stars + 1) + 近期活跃奖励 + 隐式信号奖励 + 收藏奖励
```

- 偏好命中数：项目命中的已选分类数 + 已选平台数。
- 近期活跃奖励按 `pushed_at`（无则 `updated_at`）：≤7 天 `+2.0`，≤30 天 `+1.0`，≤90 天 `+0.4`，≤180 天 `+0.15`，否则 0。
- 隐式信号奖励 = `min(3.0, ln(1 + 已命中标签权重和) × 0.5)`；点击 +1、收藏 +2、复制/下载转换 +1.5（收藏取消时减去 +2）。
- 收藏奖励：项目在本地收藏集合中 `+1.5`。
- 主推荐候选先按当前所有已选维度过滤（如同时选 AI 与 Android，则必须两个 topic 都命中）；探索候选排除已出现在主推荐中的项目和符合当前偏好的项目。
- 合并：前 4 项只来自主推荐；之后每 5 项中的第 5 项插入一个探索项，最多为 `limit × 20%`（40 项 → 8 个探索项）。主推荐不足时仍会插入可用探索项。

所有评分与探索比例在 `RecommendationEngine` 中本地计算，无外部推荐服务。命中数权重等常量见 `core/model/.../Recommendation.kt`。

## 下载实现

### 选型：OkHttp 自下载，而不是系统 DownloadManager

选择 OkHttp + 前台服务，原因：

1. DownloadManager 对自定义 `Range`、已下载临时文件、302 跳转后的请求头、私有 Token 路径和失败后续传的控制有限；不同厂商 ROM 的行为也不一致。
2. 自下载可以明确检测服务端是否接受 `Range`（206 与 `Content-Range` 起始偏移），并在服务端忽略 Range 返回 200 时安全地从头写入。
3. 能统一处理已选前缀、PAT 路径、错误文案、通知与取消，不把含 Token 的 URL 长期交给系统下载数据库。

### 状态与文件

- `DownloadCenter`（进程级单例）持有 `StateFlow<List<DownloadTask>>`；任务记录只在内存中，不持久化 URL（因此不会把含 PAT 的转换链接写入磁盘）。应用进程被回收后任务列表会丢失，但 `.part` 文件仍保留在 `cacheDir/atlas-downloads/<sha256(convertedUrl)>.part`，重新粘贴同一链接并从同一前缀再次下载可续传。
- `DownloadService` 是 `dataSync` 前台服务（`FOREGROUND_SERVICE_DATA_SYNC` + `FOREGROUND_SERVICE`）。单条常驻通知显示当前任务进度并提供“暂停”动作；每个任务完成后另发一条结果通知（点击回到应用安装/打开）。
- 状态：`QUEUED → RUNNING → SAVING → COMPLETED`，异常为 `FAILED`，暂停/被系统停止为 `PAUSED`。
- 续传：已有 `.part` 非空时发送 `Range: bytes=<长度>-`。仅接受起始偏移等于本地长度的 206；若收到 200 则截断重下；416 会删除失效断点并提示重试。写入循环每 64 KB 检查协程取消，取消时立即 `Call.cancel()`。
- 进度节流：约每 120 ms 更新一次 UI/通知；响应没有 `Content-Length` 时使用不确定进度条。

### 保存位置

| 类型 | 保存位置 | 系统可见性 |
|---|---|---|
| 非 APK 文件 | `Downloads/StarAtlas/<唯一文件名>` | Android 10+：MediaStore Downloads（`IS_PENDING` 流程）；Android 7–9：公共 Downloads + `MediaScannerConnection.scanFile` |
| APK | `Android/data/dev.staratlas.github/files/Download/StarAtlas/<唯一文件名>`（应用专属外部下载目录） | 不申请公共存储权限；通过 `FileProvider` 只读授权给系统安装器，`ACTION_VIEW` + `application/vnd.android.package-archive` |

同名文件自动追加 ` (1)`、` (2)` 等后缀。非 APK 的旧系统路径（Android 7–9）通过 FileProvider 的 `external-path` 暴露只读 URI，避免 `FileUriExposedException`。

APK 安装流程：点击“安装 APK”→ 检查 `canRequestPackageInstalls()`；若未授权，跳转系统 `ACTION_MANAGE_UNKNOWN_APP_SOURCES` 页面并提示返回后再次点击 → 授权后启动系统安装器。安装来自未知来源 APK 需要用户明确同意，应用不会绕过系统安装确认。

## 权限与运行时授权

| 权限 | 用途 | 运行时流程 |
|---|---|---|
| `INTERNET` | 访问 GitHub、探测加速源、下载 | 安装时授予 |
| `ACCESS_NETWORK_STATE` | `NetworkCapabilities` 预检、`NetworkWatcher` | 安装时授予 |
| `POST_NOTIFICATIONS` | 下载进度/完成通知（Android 13+） | 首次点击“下载文件”时与所需权限一起请求；若拒绝，下载仍可继续，应用内任务列表照常显示进度 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC` | 后台继续下载的前台服务（Android 14+ 必须声明类型） | 安装时授予；由用户点击下载/继续时启动 |
| `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion=28`） | 仅 Android 7–9 写入公共 Downloads | 首次下载时请求；拒绝则明确提示且不开始下载；Android 10+ 不请求此权限，改用 MediaStore |
| `REQUEST_INSTALL_PACKAGES` | 打开系统安装器安装下载的 APK | 点击“安装 APK”时检查；未授权则跳转系统“安装未知应用”授权页，用户返回后再次点击安装 |

**未声明**：`BIND_VPN_SERVICE`、`QUERY_ALL_PACKAGES`、联系人/位置/相机/麦克风等权限。  
应用使用 `ConnectivityManager.activeNetwork` + `NetworkCapabilities.NET_CAPABILITY_INTERNET`，不使用已废弃的 `activeNetworkInfo`。

### 关于 VPN 加速权限（当前版本不包含）

本版本选择只实现纯前缀方案 B，因此 **没有 `VpnService` 子类、不声明 `android.permission.BIND_VPN_SERVICE`、不会触发系统 VPN 授权框，也不会建立 VPN 隧道或修改系统 DNS/hosts**。如果未来加入方案 A，正确流程必须是：在 Manifest 中声明带 `android.permission.BIND_VPN_SERVICE` 权限的 Service，运行时先调用 `VpnService.prepare(context)` 获取系统授权 Intent，用户同意后再 `startService`，并以前台服务运行；未获授权时不得静默启用或回退到修改系统设置。当前代码不包含这条路径，避免给用户“已开启 VPN 加速”的误解。

### 备份与隐私

`android:allowBackup="false"`、`android:fullBackupContent="false"`，并在 `res/xml/atlas_backup_rules.xml` 中对云备份与设备间迁移排除全部域，避免 Token/偏好/缓存被系统备份带走。清除应用数据会一并清除加密 Token、DataStore、Room 缓存和下载任务记录（公共 Downloads 中已保存的普通文件不会被删除）。

## 取舍说明

| 取舍点 | 选择 | 理由 |
|---|---|---|
| VPN/DNS 改写（方案 A） vs 纯前缀（方案 B） | **只实现 B** | B 是规格中的必选兜底，无需 VPN 授权、不修改 DNS/hosts、可独立构建并立即交付。A 需要 `VpnService.prepare` 授权、完整 DNS 报文解析/TUN 转发、分应用流量与长连接保活等大量脆弱逻辑，不同 ROM 差异大，且仍无法保证解决所有封锁；首个可验证版本不把不可靠的 VPN 逻辑混入核心链路。应用不声明 `BIND_VPN_SERVICE`，README/设置页如实说明。 |
| 账号方式 | **PAT，非 Device Flow** | 规格允许二选一。Device Flow 需要开发者注册 OAuth App 并提供 `client_id`；本仓库不伪造/内置不属于交付者的 OAuth 应用凭据。PAT 可覆盖私有仓库列表与私有资源前缀，且可由用户完全掌控。 |
| 下载 | **OkHttp + 前台服务** | 见上文；DownloadManager 不足以可靠控制 Range、续传校验与 Token 路径。 |
| 网络库 | **OkHttp + kotlinx.serialization** | 规格允许 OkHttp 或 Ktor；统一 `GitHubRequestExecutor` 需要动态绝对 URL、线路候选、重试与 Token 边界，直接使用 OkHttp 比再包一层 Retrofit 更透明。 |
| Trending | **HTML 解析 + Search 热点回退** | GitHub 无官方 Trending API，页面可能被挑战或改版；不依赖已失效/需要密钥的第三方 scraper。回退结果会在 UI 明示。 |
| UI 依赖注入 | **手写 AppContainer** | 规格允许手写 DI；少一个注解处理链，便于单仓库离线/独立构建与审阅。 |
| SDK | compile/target **35**，minSdk 24 | 使用本仓库验证过的 AGP 8.7.3 + SDK 35 工具链。targetSdk 35（Android 15）是稳定的近期基线；Android 16+ 可后续升级 AGP 后将 compile/target 提升到 36。 |

## 构建

### 前置要求

- JDK 17（已验证 Microsoft Build of OpenJDK 17.0.21）
- Android SDK Platform 35、Build-Tools 35.0.0、Platform-Tools
- 设置 `ANDROID_HOME`（或 `ANDROID_SDK_ROOT`）环境变量，或在仓库根目录创建不提交的 `local.properties`：

```properties
sdk.dir=/path/to/Android/Sdk
```

### 命令

```bash
# macOS / Linux
chmod +x gradlew
./gradlew assembleDebug

# Windows PowerShell / CMD
gradlew.bat assembleDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。  
`dist/` 是本地发布打包目录，已写入 `.gitignore`，**不提交到 Git 仓库**；公开版本请通过 GitHub Releases 下载。CI 生成的 APK 也可从对应 Actions 运行的 Artifacts 中获取。

```bash
# 核心单元测试（model / network / data）
./gradlew :core:model:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest

# Android Lint 与构建
./gradlew :app:lintDebug :app:assembleDebug
```

Gradle Wrapper 固定为 **Gradle 8.9**。`gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 指向腾讯镜像，以方便中国大陆网络首次下载；如你的网络可直达官方分发，可改回 `https://services.gradle.org/distributions/gradle-8.9-bin.zip`。Gradle 依赖解析使用 `google()` 与 `mavenCentral()`；如企业代理需要，可在 `~/.gradle/init.gradle.kts` 或 `GRADLE_USER_HOME` 中配置镜像/代理，不需要修改源码。

### 首次安装与验收路径

1. 从仓库 Releases 下载 `StarAtlas-v0.1.0-debug.apk`（或本地构建产物 `app/build/outputs/apk/debug/app-debug.apk` / 本地 `dist/` 副本），执行 `adb install -r <apk 路径>`（Debug 签名；不同签名的正式包需先卸载）。Release 同时附带 `.sha256` 文件，可先校验。
2. 首次启动 → 自动进入“GitHub 源配置”。等待三层诊断完成，查看每层通过与失败说明；失败时查看加速源是否自动探测并选中；若都不可用，按提示切换网络/重新探测。
3. 点“下一步：选择兴趣”→ 选分类 **AI**、平台 **Android** → “开始探索”。首页前 4 项应命中 Android + AI；第 5 项（若有）为探索项。
4. 到“发现”切换平台/分类、排序并加载更多；打开一个项目查看 Release 资产与 README。
5. 到“加速”粘贴 Release / Raw / archive / clone / API 链接，确认自动生成前缀直链并可复制；粘贴 Release 页面链接应出现资产列表。
6. 连接网络后对可下载资产点“下载文件”：允许通知权限（Android 13+）或旧系统存储权限；观察应用内进度/通知；暂停后继续应续传（可查看已下载字节数从断点增加）；完成后非 APK 点“打开文件”，APK 点“安装 APK”并完成系统未知来源授权。
7. 设置中切换主题、取消 AI 偏好并返回首页，观察首页自动刷新且 AI 内容退出主导位置；在设置中切换自动/手动加速源、刷新探测，观察结果与“使用中”变化。
8. 设置 → 填入 PAT → 验证并连接 → 我的仓库应显示公开/私有仓库；开启“私有资源加速”后在下载页转换私有链接，屏幕应脱敏显示；关闭账号后开关自动关闭、公开功能仍可用。

## 测试与验证

已执行（本仓库实际运行结果见最终交付说明）：

- `./gradlew :core:model:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest :feature:download:testDebugUnitTest`：**60 项单元测试全部通过**，覆盖链接解析/拒绝规则、Topic 白名单/“其他”、查询规划、推荐评分与固定探索位、三层探测各阶段失败与短路、加速源 5 分钟缓存/1 分钟冷却/自动最快/手动回退/网络切换后失效、执行器直连优先、429/503 退避与线路切换、403 限流换线、Token 前缀仅在显式开启且请求允许时注入、Authorization 绝不发往前缀、Trending HTML 解析、Search 节流、信号编解码、GitHub API JSON/README 解码与错误映射、下载文件名清理与重名规则。
- `./gradlew :app:lintDebug`：**No issues found（0 errors / 0 warnings）**。
- `./gradlew :app:assembleDebug`：成功生成可安装 Debug APK；用 `aapt2` 与 `apksigner` 验证包名、权限、SDK 版本、签名与合并后的 Service/FileProvider。

### Android 15 模拟器实测（x86_64，API 35，WHPX）

最终 APK 已安装并运行在 Android 15（API 35）模拟器上，逐项验证：

- 首次启动进入“GitHub 源配置”，默认浅色；三层探测全部通过并显示“直连可用”，随后自动并发探测 6 个源并选中当时最快的 `cdn.gh-proxy.org`（982 ms）。设置页后续探测在模拟器网络下选中 `wget.la`，说明没有硬编码可用源。
- 选择 **AI + Android** 后首页推荐前几项均为 Android + AI 项目（例如 `morluto/rea`、`T8RIN/ImageToolbox`、`electerm/electerm`）；发现页按 Android + AI 筛选得到对应结果；详情页可加载摘要、Release 列表与 README 渲染。
- Release 资产：`T8RIN/ImageToolbox` 详情列出 8 个 APK 资产；选中后自动进入加速页并生成 Release 资产直链。粘贴 `RikkaApps/Shizuku` 的 Release 页面链接后，转换页显示该版本及 1 个资产，选择后生成 2.5 MB APK 的加速直链。
- 普通文件：下载一个 209 字节的 Raw 文件；完成后应用显示“已保存到 Downloads/StarAtlas”，`/sdcard/Download/StarAtlas/` 中存在该文件，MediaStore 查询到记录 `relative_path=Download/StarAtlas/, _size=209`。
- APK 下载与安装：将模拟器网络限速后下载 Shizuku APK，观察到 `DownloadService` 以前台服务运行；暂停后 `.part` 保留 7,315 字节、服务停止；恢复全速并点击“继续下载”后进度从 7.1 KB 续传（未从 0 开始），最终完成 2,571,773 字节（与 GitHub API 返回的资产大小一致）并删除 `.part`。点击“安装 APK”先进入系统“安装未知应用”授权页；开启后再次点击，系统 `PackageInstallerActivity` 出现 Shizuku 安装确认页。
- 通知收尾：修复后最终 APK 完成下载时，常驻进度通知被移除，只保留独立的“下载结果”通知。
- 持久化：切换到暗黑主题后像素采样确认深色背景生效；进程重启与覆盖安装后仍停留在首页，AI + Android 偏好与暗黑主题保持，证明 DataStore 持久化与首次引导状态正常。

> 实测时主机对 6 个内置前缀使用相同探测目标进行真实请求：5 个返回 206 且内容匹配标记，`wget.la` 在主机网络超时；而在模拟器网络下 `wget.la` 又成为被测得最快的可用源。这类差异正说明“某源是否可用”只能由运行时探测决定，README 不保证任何源当前可用。

### 当前验证边界

- 这是 Debug 签名构建，不包含发布密钥；上架应用商店前请自行配置 release signing、升级 targetSdk 并做真机回归。
- 已完成 Android 15 模拟器功能回归，但**没有连接实体 Android 设备**；不同厂商 ROM 的前台服务、通知、未知来源安装页和 MediaStore 行为可能有差异，建议首次真机安装后按上面的验收路径复核。未在模拟器上验证真实 GitHub PAT 登录（需要用户自己的凭据）；PAT 校验、Scopes 解析、仓库列表与 Token 注入边界由 MockWebServer 单元测试和真实 App 启动/加密存储初始化覆盖。
- 模拟器验证以 UI 层级文本、文件系统、MediaStore、服务与通知状态为依据，未进行真实用户视觉走查或无障碍专项测试。
- “所有加速源”是第三方服务，长期可用性不受本仓库控制；请以运行时探测与 UI 显示为准，不要据 README 中的列表推断某个源当前可用。

## 已知限制

- 未实现 VPN/DNS 改写、OAuth Device Flow（见取舍说明）。
- 主题/偏好/账号 Token 仅本机保存，不提供跨设备同步；卸载或清除应用数据后无法恢复加密 Token。
- 未登录时只展示 GitHub 的公开数据和 Trending；私有仓库详情中的 Release/README 不会通过匿名 API 获取，界面会说明，只提供克隆/下载链接转换。
- 下载任务记录只在进程内；被系统回收后任务列表不保留，但 `.part` 断点文件可用于同一链接的再次续传。取消/删除任务记录不会自动清理旧 `.part` 文件；清理应用缓存会清除断点（需从头下载）。
- README 渲染为安全的轻量 Markdown 纯文本子集，不加载 README 内远程图片、不执行 HTML 或脚本；复杂格式可能简化显示。
- “其他”平台/分类通过宽泛查询 + 本机过滤实现，可能比直接 topic 查询更稀疏；可继续翻页或更换筛选。
- Trending 页面结构变化/人机验证时自动回退 Search 热点，回退结果的完整 topics 可能缺失；打开详情后会通过仓库 API 补齐。

## 参与贡献与社区

这是一个欢迎社区参与的开源项目：

- 阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，了解开发环境、模块边界、安全与架构约定、测试要求和 PR 流程。
- 参与前请遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)（基于 Contributor Covenant 2.1）。
- 安全漏洞请按 [SECURITY.md](SECURITY.md) **私下**报告，不要在公开 Issue 中披露 Token、私有链接或利用细节。
- 版本变化见 [CHANGELOG.md](CHANGELOG.md)；贡献者保留著作权，无需签署 CLA，贡献按 Apache-2.0 许可。
- Bug / 功能建议请使用仓库的 Issue 表单；提交 PR 时请使用自动加载的模板并勾选验证清单。
- CI（[`.github/workflows/ci.yml`](.github/workflows/ci.yml)）在每次 push 与 PR 上运行单元测试、Lint 和 Debug 构建；Dependabot 每周检查 Gradle 依赖与 GitHub Actions。
- 维护者发布步骤、仓库描述/主题标签、社交预览、Actions 权限、分支保护与首版 Release 清单见 [docs/PUBLISHING.md](docs/PUBLISHING.md)。

## 许可证与声明

## 许可证与声明

本项目以 [Apache License 2.0](LICENSE) 发布，版权与第三方声明见 [NOTICE](NOTICE)。第三方依赖（AndroidX、Compose、Kotlin、OkHttp、Room、DataStore、Coil 等）遵循各自许可证；其版权与许可归各自作者所有。  
“GitHub”是 GitHub, Inc. 的商标；本项目为非官方独立客户端，不暗示任何背书或关联。使用本项目访问 GitHub 或第三方公益前缀时，请遵守相应服务条款及当地法律法规。
