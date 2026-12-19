# Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 的组织方式，版本号遵循语义化版本（SemVer）。日期使用 UTC+8。

## [Unreleased]

### Planned

- 根据社区反馈改进真实设备兼容性、Trending 解析与 README 覆盖范围；
- 评估是否需要可选的正式发布签名构建说明；
- 继续补充下载恢复与网络异常路径的自动化覆盖。

## [0.1.0] - 2026-12-19

首个公开可用的开源版本。

### Added

- 11 模块 Android 原生工程：`:app`、`:core:model`、`:core:network`、`:core:data`、`:core:designsystem` 与 5 个 `feature:*` 模块；Kotlin、Jetpack Compose Material 3、MVVM + Repository + StateFlow、Room、DataStore、OkHttp、kotlinx.serialization、Coil。
- 首次启动“GitHub 源配置”引导：NetworkCapabilities 预检 → DNS（4 域名）→ TCP 443（3 秒）→ HTTPS `rate_limit`（5 秒），失败即停并给出逐层原因与建议。
- 6 个内置公益/免费 gh-proxy 兼容前缀的运行时探测；成功缓存 5 分钟、失败冷却 1 分钟、网络切换时重置；自动选最快、手动选源不可用时回退最快可用源，不把任何源硬编码为可用。
- 统一 `GitHubRequestExecutor`：直连/前缀线路切换、网络失败与 429/503 退避、403 限流换线、`Retry-After` 上限处理、配额响应头解析；账号请求只走直连并附带 Authorization；私有资源前缀必须显式开启。
- 链接自动转换：Release 资产、源码归档、Raw、Git Clone（SSH 自动规范化为 HTTPS）、API、Release 页面；Release 页面自动读取该版本资产列表；私有资源 PAT 路径格式及显示脱敏。
- 首页推荐：分类 × 平台查询规划（最多 4 条）、本地加权评分、固定约 20% 探索位、Trending HTML 解析及 Search 热点回退。
- 发现页：平台/分类白名单筛选、Stars/最近更新排序、宽泛查询 + 本机“其他”过滤、加载更多。
- 详情页：项目摘要、全部命中标签、Release 列表与资产选择、安全 README Markdown 预览。
- 下载：OkHttp 前台服务、持久通知进度、`.part` + Range 断点续传（校验 206 起始偏移、处理 416、服务端忽略 Range 时安全重下）、取消/继续/重试；Android 10+ 经 MediaStore 保存到 `Downloads/StarAtlas`，Android 7–9 使用公共目录 + MediaScanner；APK 存应用专属目录并经 FileProvider 调起系统安装器。
- 账号（可选）：PAT 经 `GET /user` 直连验证后写入 EncryptedSharedPreferences；我的仓库列表（含私有仓库）；私有资源加速开关；断开账号自动关闭开关。
- 设置：重新诊断、刷新/自动/手动选源、浅色/暗黑/跟随系统、Android 12+ 动态色、兴趣偏好与隐式权重清除、PAT 连接管理。
- 隐私与安全：不包含广告、追踪、崩溃上报或 HTTP 日志拦截器；Token 不写 DataStore/Room/查询参数/日志；禁止系统备份与设备迁移；剪贴板敏感标签；临时文件仅按转换链接哈希命名。
- 工程化：Gradle Wrapper 8.9、版本目录、60 项 JUnit 测试、Android Lint 基线、GitHub Actions CI、标签触发或手动运行的 Release 工作流、Issue/PR 模板、Dependabot、公开仓库文档与发布清单。

### Verified

- `./gradlew :core:model:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest :feature:download:testDebugUnitTest`：60/60 通过。
- `./gradlew :app:lintDebug`：No issues found（0 errors / 0 warnings）。
- `./gradlew :app:assembleDebug`：成功；`apksigner` v2 签名校验通过；`aapt2` 校验包名、版本、权限与 min/target SDK。
- Android 15（API 35）模拟器主链路实测：首次配置与选源、AI + Android 推荐、筛选、详情与 README、Release 页面资产列表、Raw 文件 MediaStore 保存、Shizuku APK 在 7,315 字节处暂停后续传至完整 2,577,773 字节、FileProvider 触发系统“安装未知应用”授权页及安装确认页、下载结束后常驻进度通知移除、暗黑主题/偏好/引导状态跨进程与覆盖安装保留。

### Known limitations

- 不实现 VPN/DNS 改写；不实现 OAuth Device Flow（无可用的已注册 OAuth App client_id）；账号采用 PAT。
- 未在实体 Android 设备上回归；未用真实 GitHub PAT 在模拟器登录（账号逻辑由 MockWebServer 单元测试覆盖）。
- 下载任务记录仅在进程内存，进程被回收后任务列表不保留但 `.part` 可用于同一 URL/前缀再次续传。
- 所有第三方前缀可用性/速度可能波动，以运行时探测结果为准。
