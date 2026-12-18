# 第 09 步 · 留言板与评论治理

本单用于交付和验收「留言板与评论治理」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　支持底部输入留言和回复。后台支持隐藏、恢复和敏感词管理。
- **前置条件**　第 5 步。参阅[SPEC](../spec/SPEC.md) 4.5、4.6、4.12，[走查](../spec/WALKTHROUGH.md)第十幕。
- **涉及模块**　server 互动与治理、web 留言板、admin 复核和敏感词管理。
- **边界**　不新增照片评论。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 不同身份使用底部输入框提交、回复 | 未认证请求被拒绝，允许的内容按规则发布 | 测试角色矩阵和敏感词大小写、空格变体 | `ModerationAndGuestbookApiTest.guestbookWriteFollowsRolePermissionMatrixAndAllowsApprovedMembers` 通过：游客提交留言/回复返回 401（`40100`），待审核与已驳回返回 403（`40301`），已停用返回 403（`40302`）；认证会员发布后立即公开（`status=approved`、`review_status=pending`），后台关联账号发言带「管理员」标记；停用或非留言板分类被拒绝。`sensitiveWordBlocksCaseAndWhitespaceVariantsAcrossPostsRepliesAndArticleComments` 覆盖英文大小写、半角/全角空格变体（如 `S p A m`、`SPAM`、`刷 单`、`刷　单`），留言板主留言、留言回复与文章评论均返回 400（`40001`）且不入库。`GuestbookEndpointSecurityTest` 校验 `/guestbook/**` 全部写接口均要求 `MEMBER_APPROVED` 且照片墙无任何评论接口。截图：[360 留言列表与底部输入](screenshots/09-web-guestbook-360.png)、[390 回复态与敏感词拦截保留草稿](screenshots/09-web-guestbook-reply-390.png)、[390 游客点回复弹认证面板](screenshots/09-web-guestbook-guest-390.png) |
| 2 | 后台隐藏后恢复 | 隐藏内容从非管理员列表、详情和回复中消失，恢复后重新可见 | 走查第十幕，核对直接请求与治理记录 | `ModerationAndGuestbookApiTest.hideRemovesContentEverywhereForNonAdminsAndRestoreMakesItVisibleAgain` 通过：后台可按来源/状态/复核状态/关键词筛选并显示待复核角标；复核通过保持公开；下架留言回复后从列表/详情/回复接口彻底消失且 `guestbook_post.comment_count` 减 1；下架主留言后列表消失且直接请求 `/api/guestbook/{id}`、`/api/guestbook/{id}/comments` 及发表回复均返回 404；下架文章评论后从 `/api/articles/{id}/comments` 消失且 `article.comment_count` 减 1；恢复上架后全部重新可见且计数恢复、下架原因清空；下架与恢复均发送站内通知（`content.hidden` / `content.restored`）并写入 `sys_operation_log`。`adminModerationAndSensitiveWordsEnforceIndependentPermissionsAndLogging` 校验 `comment:view`、`comment:moderate`、`sensitive-word:manage` 独立隔离以及敏感词增删改查与日志。截图：[1440 后台复核](screenshots/09-admin-moderation-1440.png)、[768 后台复核](screenshots/09-admin-moderation-768.png)、[360 后台复核](screenshots/09-admin-moderation-360.png)、[1440 敏感词管理](screenshots/09-admin-sensitive-words-1440.png)、[390 敏感词管理](screenshots/09-admin-sensitive-words-390.png) |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖留言、回复输入和后台复核。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

### 实测记录（2026-12-18）

- `mvn -B -ntp -f server/pom.xml test`：394 个用例全部通过（新增 `GuestbookEndpointSecurityTest`、`ModerationAndSensitiveWordRulesTest`、`ModerationAndGuestbookApiTest`）。
- `web/` 与 `admin/` 各自执行 `npm run type-check` 与 `npm run build`，退出码均为 0。
- 使用虚构数据在无头 Chrome + 模拟 `/api/*` 响应下检查 360、390、768、1440 四个宽度，前台留言板（认证会员列表/底部输入/回复态敏感词拦截/游客认证面板）与后台治理页（复核队列与敏感词管理）共 13 个视口场景均无横向溢出（`scrollWidth === innerWidth`）：
  - 前台留言板：[360 列表与底部输入](screenshots/09-web-guestbook-360.png)、[390 回复态与敏感词拦截](screenshots/09-web-guestbook-reply-390.png)、[390 游客认证引导](screenshots/09-web-guestbook-guest-390.png)、[768 平板](screenshots/09-web-guestbook-768.png)、[1440 桌面](screenshots/09-web-guestbook-1440.png)
  - 后台复核与敏感词：[1440 复核列表](screenshots/09-admin-moderation-1440.png)、[768 复核列表](screenshots/09-admin-moderation-768.png)、[360 复核卡片](screenshots/09-admin-moderation-360.png)、[1440 敏感词管理](screenshots/09-admin-sensitive-words-1440.png)、[390 敏感词管理](screenshots/09-admin-sensitive-words-390.png)

未覆盖：未在真机 iOS / Android 微信内实测底部输入栏随软键盘 `visualViewport` 上移表现，待进入真机联调阶段一并验收。
