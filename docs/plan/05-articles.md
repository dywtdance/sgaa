# 第 05 步 · 文章

本单用于交付和验收「文章」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　前台实现文章列表、搜索、详情、底部工具栏与分享面板。后端处理阅读量去重、点赞、收藏和评论。后台完成富文本编辑、清洗与上下架。
- **前置条件**　第 2、3、4 步。参阅[SPEC](../spec/SPEC.md) 2.3、4.3、4.7，[走查](../spec/WALKTHROUGH.md)第八、九幕。
- **涉及模块**　server 文章与互动、web 文章列表和详情、admin 编辑发布。
- **边界**　不接入微信签名或模板消息。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 发布、搜索、重复阅读、下架文章 | 阅读量按规则去重，下架内容对外不可见 | 走查第八、九幕，重复打开并直接访问下架链接 | `ArticleApiTest`（H2 MySQL 模式加载真实 V1 建表与 V2 种子，Redis 以内存替身模拟）通过：未上架文章不出现在列表、关键词搜索与分类筛选里，详情、评论、记阅读、点赞、发评论均返回 404；下架后同样 404、列表总数归零，重新上架保持首次发布时间；同一会员、同一游客标识重复打开只计一次，换读者再计；同一 IP 换游客标识超过每小时 30 次后不再计数；Redis 故障时不计数但详情照常返回；上一篇 / 下一篇按发布时间、相关文章同分类优先。`ArticleViewRulesTest` 覆盖读者标识优先级、游客标识格式、IP 上限与键的哈希（固定种子 20261218 的随机用例）。截图：[1440 列表](screenshots/05-list-1440.png)、[390 搜索无结果](screenshots/05-list-search-empty-390.png)、[390 下架链接](screenshots/05-missing-390.png) |
| 2 | 游客、待审、认证会员点赞收藏与评论 | 前后端遵守权限矩阵，状态和计数一致 | 分角色调用接口并核对底栏与分享面板 | `ArticleApiTest.onlyApprovedMembersCanLikeFavoriteAndComment` 通过：游客点赞、取消、收藏、评论均 401，待审核与已驳回 40301，已停用 40302，「我的收藏」筛选同样拒绝；认证会员重复点赞、重复取消幂等，计数与关系表一致，收藏筛选只列自己收藏的已上架文章。评论过敏感词，命中返回 400 并列出命中词；只列出公开评论，下架评论不返回，纯文本原样输出由前端转义。`InteractionAccessTest`、`GlobalExceptionHandlerTest` 覆盖拒绝码矩阵；`ArticleEndpointSecurityTest` 检查 `/articles/**` 下除记阅读外的每个写接口都要求 `MEMBER_APPROVED`。前台：游客与未认证会员点底栏弹认证面板，已停用提示联系秘书处。截图：[390 游客点赞](screenshots/05-gate-390.png)、[390 认证会员已赞已藏](screenshots/05-detail-tail-390.png)、[390 评论区](screenshots/05-comments-390.png)、[1440 分享面板](screenshots/05-share-panel-1440.png) |
| 3 | 保存含脚本的富文本 | 保存与输出均清洗，正文图片可读 | 运行 XSS 用例，检查存储内容与渲染结果 | `ArticleApiTest.richTextIsSanitizedOnSaveAndOnOutputAndImagesStayReadable` 通过：保存含 `<script>`、事件属性、`style`、`data:` 图片、`javascript:` 链接、`iframe` 的正文后，库里只剩白名单标签，本站图片存为 `sgaa-file:` 占位符；前台详情把占位符换回 `/uploads/...` 且对应文件存在；绕过保存直接写库的脏内容在输出前仍被清洗；后台预览与前台输出走同一套清洗。`adminSaveValidatesTypeLinkCategoryAndCover` 覆盖公众号链接格式、空正文、照片分类、缺分类与封面用途。后台编辑器（Tiptap）只产生白名单内的节点，不接受粘贴的 `data:` 图片。截图：[1440 编辑](screenshots/05-admin-edit-1440.png)、[1440 排版预览](screenshots/05-admin-preview-1440.png)、[390 排版预览](screenshots/05-admin-preview-390.png) |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖文章详情、底栏、分享面板和编辑预览。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

### 实测记录（2026-12-18）

- `mvn -B -ntp -f server/pom.xml test`：374 个用例全部通过（本步前为 349 个）。
- `web/`、`admin/` 各自执行 `npm run type-check` 与 `npm run build`，退出码均为 0。后台富文本编辑器引入 Tiptap 3（MIT），只在「文章与富文本」页按需加载。
- 使用虚构数据在无头 Chrome + 模拟 `/api/*` 响应下检查 360、390、768、1440 宽，前台列表、详情、公众号落地页、分享与认证面板，后台列表、编辑与预览共 26 个场景均无页面横向溢出：

- 文章列表：[360](screenshots/05-list-360.png)、[1440](screenshots/05-list-1440.png)、[390 搜索无结果](screenshots/05-list-search-empty-390.png)
- 文章详情与底部工具栏（游客）：[360](screenshots/05-detail-360.png)、[768](screenshots/05-detail-768.png)、[1440](screenshots/05-detail-1440.png)
- 延伸阅读与评论（认证会员，已点赞、已收藏）：[390 上下篇与相关文章](screenshots/05-detail-tail-390.png)、[390 评论区](screenshots/05-comments-390.png)
- 认证面板（游客点「点赞」）：[390](screenshots/05-gate-390.png)
- 分享：[390 微信内引导](screenshots/05-share-wechat-390.png)、[360 手机浏览器不能自动复制时的复制面板](screenshots/05-share-mobile-360.png)、[1440 电脑分享面板（真实二维码）](screenshots/05-share-panel-1440.png)
- 公众号落地页：[390](screenshots/05-wechat-landing-390.png)；内容不存在或已下架：[390](screenshots/05-missing-390.png)
- 后台：[360 列表](screenshots/05-admin-list-360.png)、[1440 列表](screenshots/05-admin-list-1440.png)、[1440 编辑](screenshots/05-admin-edit-1440.png)、[1440 排版预览](screenshots/05-admin-preview-1440.png)、[390 排版预览](screenshots/05-admin-preview-390.png)、[1440 公众号链接校验](screenshots/05-admin-wechat-1440.png)

未覆盖：没有连真实 MySQL 与 Redis 走查第八、九幕；分享引导和复制链接没有在真机微信与 iOS / Android 浏览器里验收（`docs/spec/design/mobile/README.md` 第 7 节）。
