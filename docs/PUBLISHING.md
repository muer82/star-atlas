# 发布到 GitHub · 开源上线清单

本清单把“代码已经准备好”到“公开 GitHub 仓库 + 首个 Release 可下载”之间需要的东西集中起来。仓库已包含全部社区文件、CI、发布工作流、Issue/PR 模板、Dependabot、截图与社交预览；剩下的步骤需要你的 GitHub 账号（本清单不包含、也不要提交任何 Token 或密码）。

> 维护者本地已初始化 Git 仓库并提交了初始版本、创建了 `v0.1.0` 标签。如果你是从 zip 重新解压的副本，`.git` 不包含在源码归档中；请按“从零初始化”小节重建仓库。

## 1. 在 GitHub 创建空仓库

1. 打开 <https://github.com/new>。
2. **Repository name** 建议：`star-atlas`（或 `StarAtlas`）。
3. 选择 **Public**。
4. **不要勾选** “Add a README file”“Add .gitignore”“Choose a license”——本仓库已经包含这些文件，勾选会造成首次推送冲突。
5. 创建后复制仓库 HTTPS 地址，形如 `https://github.com/<OWNER>/<REPO>.git`。

需具备的仓库设置（创建后即可配置）：

| 设置 | 推荐值 |
|---|---|
| Description | 免费开源的 Android 原生 GitHub 项目发现、连通性诊断与公益前缀下载加速客户端（Kotlin · Compose · 本地优先） |
| Website | 留空，或填写你的项目介绍页 |
| Topics | `android`、`kotlin`、`jetpack-compose`、`material3`、`github-client`、`github-api`、`github-trending`、`gh-proxy`、`download-accelerator`、`china`、`open-source`、`privacy`、`apk` |
| Social preview | 上传 [`docs/assets/social-preview.png`](assets/social-preview.png)（1280×640） |
| Features | Issues ✅、Discussions（可选）、Sponsorships 可选、Projects 可选；Wiki 不需要 |
| Merge 方式 | 推荐 Squash merging；可关闭不需要的合并方式 |

## 2. 推送本地仓库

本地 Git 已提交 `main` 分支和 annotated tag `v0.1.0`。请先确认状态：

```bash
git status
git log --oneline --decorate -3
git tag -n
```

预期可以看到初始提交与 `v0.1.0  StarAtlas 0.1.0`。确认 `local.properties`、`dist/`、`*.jks`、`*.keystore`、`*.apk` 与 `*.log` 均未被跟踪：

```bash
git ls-files | grep -E '(local\.properties|^dist/|\.(jks|keystore|apk|log)$)' || echo "OK: no private/build files tracked"
```

初始提交使用中性署名 `StarAtlas contributors <staratlas@users.noreply.github.com>`，方便你直接推送。如果你希望 GitHub 把这次提交关联到你的账号，可在首次推送前改成自己的身份并重写提交与标签（只在尚未推送时做）：

```bash
git config user.name "你的 GitHub 显示名"
git config user.email "你的 GitHub noreply 邮箱（或已验证邮箱）"
git commit --amend --reset-author --no-edit
git tag -fa v0.1.0 -m "StarAtlas 0.1.0"
```

绑定远程并首次推送（把 `<OWNER>/<REPO>` 换成你的仓库）：

```bash
git remote add origin https://github.com/<OWNER>/<REPO>.git
git branch -M main
git push -u origin main
git push origin v0.1.0
```

使用 SSH 时远程地址改为 `git@github.com:<OWNER>/<REPO>.git`。如果本机没有 Git，推荐安装 Git for Windows 或使用 GitHub Desktop；推送时由 Git 凭据管理器 / GitHub Desktop 完成登录，**不要把 PAT 写进远程 URL、脚本或仓库文件**。

### 从零初始化（仅适用于没有 `.git` 的归档副本）

```bash
git init -b main
git add .
git commit -m "chore: initial open-source release of StarAtlas 0.1.0"
git tag -a v0.1.0 -m "StarAtlas 0.1.0"
```

若 `git add .` 后发现 `local.properties`、`dist/`、`*.apk` 或 `*.log` 被暂存，请立即执行 `git rm --cached <file>` 并检查 `.gitignore`。首次提交前也建议执行 `git diff --cached --name-only` 人工过一遍。

## 3. GitHub 仓库设置

### Actions 权限（Release 工作流需要）

进入 **Settings → Actions → General → Workflow permissions**：

- 选择 **Read and write permissions**（发布工作流需要 `contents: write` 来创建 GitHub Release、上传 APK 与校验文件）；
- 保存后，在 **Actions** 页面确认工作流没有被禁用。

CI 工作流只需要默认的只读权限；`.github/workflows/release.yml` 自己在工作流顶层声明 `permissions: contents: write`。如果 Release 工作流报 `Resource not accessible by integration`，通常是仓库的 Workflow permissions 仍是只读，改成 Read and write 后重新运行该工作流（或重新推送标签）。

### 安全功能

进入 **Settings → Code security and analysis**（界面名称可能随 GitHub 更新略有变化）：

- 开启 **Private vulnerability reporting**（对应 [SECURITY.md](../SECURITY.md) 的私下报告流程）；
- 开启 **Dependabot alerts** 与 **Dependabot security updates**；仓库根目录的 `.github/dependabot.yml` 会负责版本更新 PR；
- 开启 **Secret scanning** 与 **Push protection**（公开仓库可用），避免误提交 PAT / keystore；
- 不需要添加任何 Secrets：CI/Release 使用自动生成的 `GITHUB_TOKEN`，本项目没有付费 API 或云端部署密钥。

### 分支保护

进入 **Settings → Branches → Add branch protection rule**（或 Rulesets），保护 `main`：

- 要求 Pull Request 才能合并（个人维护者可允许管理员直接合并，或选择 0 个必需审批）；
- 要求状态检查 **“Unit tests, lint and debug APK”**（CI 工作流的 job 显示名）通过后再合并；
- 禁止 force push 与删除分支；
- 可选：要求线性历史、要求对话解决。

单人维护时，可以先在分支提交 PR 让 CI 跑一遍再 squash 合并，避免直接向 `main` 推未经检查的提交。

### Issue 与 PR 模板

仓库推送后，**Issues → New issue** 会出现 “Bug Report / 问题反馈”“Feature Request / 功能建议” 两个表单；新建 PR 会自动加载 `.github/pull_request_template.md`。`blank_issues_enabled: false` 会隐藏空白 Issue，Bug 与建议请走表单；安全报告请走 Security Advisories。

## 4. 发布首个版本（v0.1.0）

推送 `v0.1.0` 标签会自动触发 `.github/workflows/release.yml`。如果标签尚未创建，也可以在仓库 **Actions → Release → Run workflow** 中手动运行，`tag` 输入 `v0.1.0`；工作流会构建并创建缺失的带注释标签，然后发布 Release：

1. 在 **Actions** 页面确认 `Release` 工作流运行成功；它会运行 60 项单元测试、Android Lint、构建 Debug APK。
2. 工作流会把以下两个文件附加到 GitHub Release：
   - `StarAtlas-v0.1.0-debug.apk`（Android Debug 签名，可直接侧载安装）；
   - `StarAtlas-v0.1.0-debug.apk.sha256`（对应 SHA-256）。
3. 在 **Releases** 页面检查标题、自动生成的 Release Notes、APK 与校验文件是否齐全；下载后可执行：

```bash
sha256sum -c StarAtlas-v0.1.0-debug.apk.sha256
```

（Windows PowerShell：`Get-FileHash .\StarAtlas-v0.1.0-debug.apk -Algorithm SHA256`，与 `.sha256` 文件内容对照。）
4. 用 Android 7.0+ 真机或模拟器安装并走一遍 README 中的“首次安装与验收路径”。

> 为什么 Release 是 Debug APK？开源仓库不持有维护者的私有签名密钥，CI 也无法替你生成可信的正式签名。Debug APK 与源码构建产物一致、可直接安装验证；若你计划上架应用商店或正式分发，请在本地配置自己的 release signingConfig 与密钥保管流程，**绝不要把 keystore 或密码提交到仓库或 Actions 日志**。可参考 README 的“取舍说明”和“已知限制”。

### 后续版本发布流程

1. 更新 `app/build.gradle.kts` 中的 `versionCode`（递增整数）与 `versionName`（语义化版本）。
2. 更新 [CHANGELOG.md](../CHANGELOG.md)，将 `Unreleased` 内容整理到新版本标题下。
3. 本地运行全部测试、Lint 与构建（命令见 [CONTRIBUTING.md](../CONTRIBUTING.md)）。
4. 提交并打标签，例如：

```bash
git add app/build.gradle.kts CHANGELOG.md
git commit -m "chore(release): prepare v0.1.1"
git tag -a v0.1.1 -m "StarAtlas 0.1.1"
git push origin main
git push origin v0.1.1
```

只有名称以 `v` 开头的标签会触发自动发布；手动运行时输入的 `tag` 必须以 `v` 开头。包含 `-rc`、`-beta`、`-alpha` 的标签会被标记为预发布版本（prerelease）。

## 5. 首次公开后的推荐动作

- **Pin 仓库**：在个人主页或组织主页将 StarAtlas 置顶；
- **完善 About**：复制第 1 节的 Description 与 Topics，上传社交预览；
- **发布公告**：在仓库的 Releases 中确认下载链接，可在 README 顶部徽章旁补充真实 Release 链接（例如 `https://github.com/<OWNER>/<REPO>/releases/latest`，需要你替换为真实地址；不要把占位符当成可用链接提交）；
- **建立首个 Good First Issue**：例如“适配更多真实设备的前台服务/MediaStore 行为”“补充更多 Trending 页面夹具”；
- **检查 Dependabot PR**：首次开启后 Dependabot 会扫描版本目录与 Actions；合并前让 CI 跑完；
- **隐私/许可证复核**：仓库不应包含真实 PAT、私有仓库链接、签名密钥或未授权素材；Apache-2.0 全文与 `NOTICE` 已包含。截图来自干净模拟器，不含个人数据；README 已声明非 GitHub 官方应用与第三方前缀不保证可用。

## 6. 本仓库已包含的开源文件对照表

| 用途 | 路径 |
|---|---|
| 许可证全文 | [`LICENSE`](../LICENSE) |
| 版权、第三方软件与商标声明 | [`NOTICE`](../NOTICE) |
| 项目主页、功能、构建、架构、安全与验收记录 | [`README.md`](../README.md) |
| 贡献指南（环境、约定、测试、PR） | [`CONTRIBUTING.md`](../CONTRIBUTING.md) |
| 行为准则（Contributor Covenant 2.1） | [`CODE_OF_CONDUCT.md`](../CODE_OF_CONDUCT.md) |
| 安全策略与私下漏洞报告 | [`SECURITY.md`](../SECURITY.md) |
| 版本变更记录 | [`CHANGELOG.md`](../CHANGELOG.md) |
| CI（测试 + Lint + Debug APK） | [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) |
| Release（标签触发并上传 APK + SHA-256） | [`.github/workflows/release.yml`](../.github/workflows/release.yml) |
| Dependabot（Gradle 与 Actions） | [`.github/dependabot.yml`](../.github/dependabot.yml) |
| Issue 表单与 config | [`.github/ISSUE_TEMPLATE/`](../.github/ISSUE_TEMPLATE/) |
| PR 模板 | [`.github/pull_request_template.md`](../.github/pull_request_template.md) |
| 图标、社交预览、真实运行截图 | [`docs/assets/`](assets/) |
| 编辑器与行尾规范 | [`.editorconfig`](../.editorconfig)、[`.gitattributes`](../.gitattributes) |
| 忽略规则（密钥、local.properties、dist、日志等） | [`.gitignore`](../.gitignore) |

## 7. 常见问题

| 现象 | 排查 / 解决 |
|---|---|
| 克隆后 `./gradlew` 提示 Permission denied | `git update-index --chmod=+x gradlew` 或执行 `chmod +x gradlew`；CI 中已自动执行。 |
| 首次下载 Gradle 很慢/失败 | 本地 Wrapper 默认使用腾讯镜像；GitHub Actions 中工作流会切换到官方 `services.gradle.org`。如你的网络环境不同，可修改 `gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl`。 |
| CI 中 `sdkmanager` 报 license 未接受 | 工作流已执行 `yes \| sdkmanager --licenses`，并显式安装 `platforms;android-35`、`build-tools;35.0.0`、`platform-tools`；若 GitHub 托管镜像更新了路径，请检查 setup-android 步骤日志。 |
| Release 工作流没有创建 Release | 确认推送的是 `v*` 标签（不是普通分支提交）；Actions 未禁用；Workflow permissions 为 Read and write；查看 Actions 日志中的权限错误。 |
| Release 工作流未触发 | 通过 GitHub 网页创建 Release 时自动生成的标签不一定会触发 `push` 事件。推荐用 `git tag` 创建并 `git push origin vX.Y.Z`；也可以在 **Actions → Release → Run workflow** 手动运行并填入以 `v` 开头的标签，工作流会创建缺失的标签并发布。 |
| `git push` 被拒绝（non-fast-forward） | 仓库是新建空仓库；若网页初始化了 README，先 `git pull --rebase origin main` 解决冲突再推送。 |
| 担心 Release APK 不是正式签名 | 正常：公开工作流只发布 Debug 签名 APK。需要正式签名请自行在本地配置 signingConfig 构建与分发，并妥善保管密钥。 |
| 想修改仓库名或所有者 | GitHub 会自动重定向旧地址；README 中的链接均为相对路径，不依赖用户名。CHANGELOG 与文档中的 Release 下载链接请在真实仓库创建后追加。 |

## 8. 不要提交或公开的内容

- GitHub PAT、OAuth token、`Authorization` 头、含 `token/<PAT>` 的私有加速链接；
- `*.jks`、`*.keystore`、`keystore.properties`、签名密码、`local.properties`；
- 带个人账号信息的 `adb logcat`、真实私有仓库名、未脱敏截图或录屏；
- `dist/`、`app/build/`、`*/build/` 中的构建产物与 APK；
- 从网络下载的第三方 APK、项目文件或来源不明的图片/字体；
- 付费 API key、云服务凭据或任何后端密钥——本项目不需要它们。
