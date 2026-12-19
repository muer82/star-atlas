# 安全策略 · Security Policy

## 支持的版本

| 版本 | 是否接收安全修复 |
|---|---|
| `0.1.x`（当前） | ✅ |
| 更早或未知构建 | ❌，请先升级到最新 Release 或自行从 `main` 构建 |

我们只为最新发布线提供安全更新；这是社区维护的开源项目，修复时间取决于维护者可用时间与问题严重程度。

## 私下报告漏洞

**请不要在公开 Issue、Discussion、PR、截图或日志中披露漏洞细节、PAT、Token 链接或私有仓库信息。**

首选方式：在 GitHub 仓库的 **Security → Advisories → Report a vulnerability** 私下提交 GitHub Security Advisory。若该入口暂不可用，请打开一个不含利用细节的 Issue，只说明“需要私下安全联系”，由维护者建立私密渠道。请尽量包含：

- 受影响的版本、构建方式与 Android 版本/机型；
- 漏洞类别与影响（例如 Token 泄漏、任意 URL 代理、路径穿越、下载文件覆盖）；
- 最小复现步骤或概念验证（PoC），在报告中附上，不要公开；
- 你建议的修复方向（如有）。

如果误把 PAT 或私有链接贴到了公开位置：请立即到 GitHub 设置中 **撤销该 Token**，再清理相关内容；仅删除评论不足以消除已泄漏凭据的风险。

## 安全模型与审查重点

星图 GitHub 的威胁模型假设设备操作系统、Android Keystore 与用户自己选择的第三方加速前缀之外的网络环境均可能不可信。请特别关注以下边界：

1. **PAT 存储与展示**：PAT 仅应写入 Android Keystore 加持的 `EncryptedSharedPreferences`，不得进入日志、崩溃报告、Room、DataStore、查询参数或普通 UI State。账号 API 与 `Authorization` 请求头只能发往直连 GitHub，绝不能经过加速前缀。
2. **私有前缀需明确同意**：`前缀/token/<PAT>/<原始 URL>` 会把 PAT 作为 URL 路径段发送给所选第三方前缀。代码必须要求用户同时满足“已连接账号 + 开启私有资源加速 + 发起私有前缀转换”；Token 的开启必须显式，断开账号时要自动关闭。UI 中应默认脱敏。
3. **URL 白名单**：只允许 HTTPS 的 GitHub 自有域名（`github.com`、`api.github.com`、`codeload.github.com`、`gist.github.com`、`raw.githubusercontent.com` 与 `*.githubusercontent.com`），拒绝 userinfo、非 443 端口、非 GitHub 域名与危险 scheme，避免把前缀拼接变成任意 URL 代理或 SSRF 跳板。
4. **下载文件处理**：文件名需清理路径分隔符、控制字符、保留字符并限制长度；发布时避免覆盖已有文件；APK 与其他文件分开存放；FileProvider 只暴露约定的下载目录，URI 授权最小化。不要引入 Zip Slip、任意文件写入或可执行脚本自动运行。
5. **README 与外部内容**：README 只做安全的 Markdown 纯文本子集渲染，不执行 HTML/JS，不加载远程图片；Trending HTML 只解析，不执行。不要改成不安全的 WebView。
6. **网络错误与日志**：不得把未知异常原文、包含 PAT 的 URL 或 Authorization 请求头发到日志、崩溃上报或用户可见的错误。第三方依赖不得引入遥测/分析 SDK。
7. **运行时权限**：不要申请与功能无关的权限；不要绕过系统安装确认、VPN 授权或未知来源授权。当前版本不实现 VPN。

以下问题通常**不在**本项目保证范围内：第三方公益前缀本身的可用性/隐私实践/内容篡改、已被攻破或 root 的设备、用户主动把含 Token 的完整链接或剪贴板内容泄露给第三方、GitHub 服务自身的安全问题。与这些边界有关的、能影响本应用用户的风险仍欢迎报告，我们会判断并说明处理方式。

## 依赖与供应链

- 依赖版本固定在 `gradle/libs.versions.toml` 与 Gradle Wrapper 中；
- Dependabot 每周检查 Gradle 依赖与 GitHub Actions；
- 不提交签名密钥、PAT、`local.properties`、`dist` 构建产物或日志；
- CI 在拉取请求上运行测试、Lint 与 Debug 构建；发布工作流使用最小 `contents: write` 权限并只响应版本标签。

感谢你帮助保护使用者和贡献者。
