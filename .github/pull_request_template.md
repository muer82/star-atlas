## 变更摘要

<!-- 这个 PR 解决什么问题？主要改了什么？关联 Issue：Fixes #... / Closes #... -->

## 变更类型

- [ ] Bug 修复
- [ ] 新功能
- [ ] 重构 / 性能优化
- [ ] 测试 / CI
- [ ] 文档 / 社区文件
- [ ] 依赖升级
- [ ] 其他（请说明）

## 实现要点

<!-- 说明关键设计决定、边界条件与可能的风险；UI 变化请附截图（浅色/暗色，必要时含小屏或大字体）。 -->

## 验证记录

<!-- 写明运行的命令与结果；Android 运行时改动请写明模拟器/真机步骤与观察结果。不要粘贴 PAT 或含 Token 的链接。 -->

- [ ] `:core:model:test` 通过
- [ ] `:core:network:testDebugUnitTest` 通过
- [ ] `:core:data:testDebugUnitTest` 通过
- [ ] `:feature:download:testDebugUnitTest` 通过
- [ ] `:app:lintDebug` 无问题
- [ ] `:app:assembleDebug` 构建成功
- [ ] 已在模拟器/真机手动验证（请在下方写明设备、Android 版本与步骤）

## 安全与架构检查

- [ ] 没有提交 PAT、Token 链接、私有仓库信息、签名密钥、`local.properties`、构建产物或日志。
- [ ] 所有 GitHub 请求仍经过 `GitHubRequestExecutor`，没有绕过直连/前缀切换与 Token 边界。
- [ ] 没有硬编码任何加速源“一定可用”；新增/修改的源仍由运行时探测、缓存与冷却决定。
- [ ] 若涉及私有资源前缀，用户必须显式开启，UI 默认脱敏，日志/错误/状态中不出现 Token。
- [ ] 已为逻辑改动补充或更新测试，并同步更新 README / CHANGELOG（如适用）。
- [ ] 我同意按项目的 Apache-2.0 许可证贡献这些改动，并遵守 CODE_OF_CONDUCT.md。
