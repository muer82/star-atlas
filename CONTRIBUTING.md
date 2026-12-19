# 参与贡献 · Contributing to StarAtlas

感谢你愿意改进星图 GitHub！无论是修 Bug、补测试、改文档、优化中文文案还是提出新想法，都欢迎。

## 行为准则

参与本项目即表示你同意遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。请保持尊重、耐心与建设性；技术分歧对事不对人。

## 许可

本项目使用 [Apache License 2.0](LICENSE)。你提交的代码、文档、测试与素材将通过 Pull Request 以同一许可证贡献给本项目；你保留自己作品的著作权，无需签署额外的 CLA。请只提交你有权贡献的内容，不要粘贴来源不明的代码或图片。

## 开发环境

- JDK 17
- Android SDK Platform 35、Build-Tools 35.0.0、Platform-Tools
- Git、Python 3（仅用于可选的发布脚本）
- 推荐使用最新稳定版 Android Studio；不要求特定 IDE，命令行即可完成全部构建

首次准备：

```bash
git clone https://github.com/<OWNER>/<REPO>.git
cd <REPO>

# 方式一：环境变量
export ANDROID_HOME="$HOME/Android/Sdk"
# Windows PowerShell: $env:ANDROID_HOME = "C:\Users\<you>\AppData\Local\Android\Sdk"

# 方式二：仓库根目录 local.properties（不要提交）
# sdk.dir=/absolute/path/to/Android/Sdk
```

常用命令：

```bash
./gradlew :core:model:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest :feature:download:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Windows 使用 `gradlew.bat`。Gradle Wrapper 固定为 8.9；`gradle-wrapper.properties` 默认使用腾讯镜像，CI 工作流会自动切回官方分发地址。不要把个人 `local.properties`、签名文件、真实 PAT 或内网地址提交到仓库。

## 架构与代码约定

- 模块与依赖方向：`app → feature:* → core:*`。特性模块之间不要直接依赖，页面跳转由 `app/StarAtlasApp.kt` 接线。
- 采用 MVVM + Repository + 单向数据流；ViewModel 通过 `StateFlow` 暴露 UI 状态。屏幕 Composable 接收状态与事件回调，不直接调用网络。
- **所有 GitHub 网络请求必须走 `GitHubRequestExecutor`**，以保留直连/前缀切换、配额退避与 Token 安全边界。不要另建绕过执行器的 OkHttp 调用；共享的 `OkHttpClient` 由 `AppContainer` 提供。
- **不得硬编码任何加速源“当前可用”**。新增内置源时只改 `AcceleratorCatalog` 的目录，并让运行时探测与缓存/冷却继续决定 `activeSource`。
- **PAT 不得进入**日志、异常文本、DataStore、Room、URL 查询参数、`SavedStateHandle` 或 UI State 的明文字段。账号请求只允许直连并带 `Authorization` 头；前缀 Token 路径仅用于用户明确开启的私有资源转换。
- 缓存 TTL 与查询规划集中在 `ContentRepository` / `RecommendationPlanner`；不要绕过 `RecommendationEngine` 在 UI 中自行排序。探索位固定约 20%，新增排序逻辑需同步更新测试与 README。
- 分类只从 topics 白名单匹配；未命中的维度归入“其他”，不要按语言、仓库名或描述猜测。
- 新依赖需要说明用途并确认许可证与 Apache-2.0 兼容；优先复用版本目录 `gradle/libs.versions.toml`，不要在多个模块写死版本号。
- 代码格式遵循 `.editorconfig` 与官方 Kotlin 风格，保持中文用户文案简洁准确。不要大规模重排无关文件。

## 测试要求

提交 Bug 修复或功能时，请在 PR 中说明验证方式：

- **逻辑改动**：为纯逻辑、状态机、缓存/冷却、Token 规则或解析器补充 JUnit 测试，并运行全部单元测试。
- **Android 运行时改动**（下载、通知、FileProvider、MediaStore、权限、服务）：至少构建 `assembleDebug` 并在模拟器或真机说明复现/验证步骤；附 `adb` 观察结果、日志或截图（务必先脱敏）。
- **UI/文案改动**：附浅色与暗色模式、小屏/大屏或字体放大后的截图（如适用），确认不会截断核心操作。
- 提交前请运行：

```bash
./gradlew :core:model:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest :feature:download:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

当前基线：60 项单元测试通过、Lint 无问题、Debug APK 可构建、Android 15 模拟器主链路已验证（详见 README）。

## Issue 与 Pull Request

- **安全漏洞**：不要公开开 Issue，请按 [SECURITY.md](SECURITY.md) 私下报告。
- **Bug**：使用 Bug Report 表单，提供系统/机型、应用版本、网络环境、复现步骤、期望与实际。截图或日志中的 PAT、私有仓库 URL、Token 路径必须打码。
- **功能建议**：使用 Feature Request 表单，先描述要解决的问题，再描述方案与替代方案。涉及新加速源、付费服务或云端依赖的建议请先确认符合“免费、开源、本地优先”的定位。
- **PR**：一个 PR 聚焦一个主题；说明动机、实现要点、测试证据与用户可见变化。请先搜索是否已有相近 PR；大型重构或 UI 改版建议先开 Issue 对齐方向。
- **提交信息**：建议使用 Conventional Commits 前缀（`feat:`、`fix:`、`docs:`、`test:`、`chore:`、`ci:`），例如 `fix(download): remove foreground notification after completion`。不强制，但请保持标题清晰。
- **审查**：维护者可能请求补充测试、截图或调整安全边界；合并前 CI 必须通过。请及时回应审查意见，不要强制推送覆盖他人提交。

## 发布流程

维护者发布步骤、仓库设置、标签与 GitHub Releases 说明见 [docs/PUBLISHING.md](docs/PUBLISHING.md)。普通贡献者无需执行发布操作。

再次感谢你的贡献！
