# 多 Agent 与开发者协作规范（AGENTS.md）

本规范适用于 SGAA 校友会网站一期正式工程的开发者与 Agent。所有路径从本仓库根目录起算。

> **开工前必读**：本项目有多个 Agent 并行工作。动手前先读第 0 节，确认要改的文件是否有人在改、要写的内容应该放进哪份文档。

## 0. 并行协作与文档规范

### 0.0 本地规范与原型边界

`docs/spec/` 是正式工程的需求、设计与验收依据。基线来自 `dywtdance/sgaa-prototype` 的 `a5d516e`，已按后续决策修订。原型仓库保持只读，不要求下载原型或查阅外部计划。调整约定时先登记，再修改本仓库的权威文档，随后同步实现与验证。原型本身需要修正时仍在交付中单列建议，由用户决定。

### 0.1 先读哪些文档

| 文档 | 负责的内容 | 什么时候读 |
| :--- | :--- | :--- |
| `AGENTS.md`（本文） | 协作规则、安全与业务底线、交付前检查 | 每次开工 |
| `README.md` | 本仓库目录结构、本地启动、部署方式 | 第一次拉取代码时 |
| `deploy/README.md` | 测试服务器安装与本机连接、后端与 Nginx 发布、正式 HTTPS 切换、每日备份与隔离恢复 | 第一次搭环境、改部署、发布或演练时 |
| `docs/database.md` | 数据库设计约定、表关系、设计决定记录 | 写任何涉及数据的代码之前 |
| `docs/spec/SPEC.md` | 功能基线：角色、权限矩阵、页面清单、12 个功能模块、原型数据模型 | 实现任何功能之前 |
| `docs/spec/PHASE1_REQUIREMENTS.md` | 一期相对原型的**变更**：范围、微信对接、登录与账号、通知、正式环境、备案、待确认事项 | 实现任何功能之前。与 `docs/spec/SPEC.md` 冲突时以它为准 |
| `docs/spec/DESIGN.md` | 方向 A，唯一视觉规范，含等高线和四处毛玻璃 | 写任何界面样式之前 |
| `docs/spec/design/mobile/README.md` | 手机端版面规范：导航结构（底部五个标签：首页、照片、文章、活动、我的）、各页布局、触控与安全区、状态页 | 写 `web/` 页面之前 |
| `docs/spec/WALKTHROUGH.md` | 功能走查清单，可当作验收用例 | 自测与验收时 |
| `docs/spec/WECHAT_TEST.md` | 测试号、回调与验收 | 联调微信时 |
| [`docs/plan/01–16`](README.md#一期任务单) | 每一步的范围、依赖、验收标准和测试证据 | 按编号开工前 |
| `docs/plan/TASK_TEMPLATE.md`、`.github/pull_request_template.md` | 任务边界、逐条验收与截图 | 拆分任务、交付 PR 时 |

后续开发按 `docs/plan/` 中对应编号的任务单执行。一个 PR 只完成一步，覆盖该步涉及的前台、后台和后端，逐条提供验证结果。界面变更附手机端截图，CI 必须通过，不自动合并。

### 0.2 一份事实只写一处

同一条规则只能有一个权威出处。其他文档需要用到时，写"见 `文件名` 第 X 节"，不要复制内容。复制出来的内容迟早会和原文不一致，而且没人知道该信哪个。

| 内容 | 权威出处 |
| :--- | :--- |
| 角色状态、权限矩阵 | `docs/spec/SPEC.md` 第 2 节 |
| 页面与链接清单 | `docs/spec/SPEC.md` 第 3 节 |
| 功能模块的交互细节 | `docs/spec/SPEC.md` 第 4 节；一期有变更的部分见 `docs/spec/PHASE1_REQUIREMENTS.md` 第 3 节 |
| 设计变量、字号、组件状态 | `docs/spec/DESIGN.md` 第 3、4 节 |
| 手机端版面与导航 | `docs/spec/design/mobile/README.md` |
| 登录态（双令牌） | `README.md`“登录态” |
| 微信对接、登录与账号、通知 | `docs/spec/PHASE1_REQUIREMENTS.md` 3.3 至 3.5 节 |
| 环境与部署、迁移 | `docs/spec/PHASE1_REQUIREMENTS.md` 4.4 节；本仓库的落地方式见 `README.md` |
| 待确认事项及其结论 | `docs/spec/PHASE1_REQUIREMENTS.md` 第 7 节 |
| 演示步骤 | `docs/spec/WALKTHROUGH.md` |
| 数据库表结构（逐列定义） | `server/src/main/resources/db/migration/` 下的 Flyway 脚本 |
| 数据库设计约定、表关系与决定记录 | `docs/database.md` |

发现两份文档说法不一致时：一期范围内以 `docs/spec/PHASE1_REQUIREMENTS.md` 为准；视觉以 `docs/spec/DESIGN.md` 为准。

### 0.3 文件归属与占用登记

多个 Agent 同时改同一个文件会互相覆盖。开工前按下表确认文件归属；归属"全体"的共享文件，修改前先在本文件 0.4 节登记一行，写明要改哪个章节，改完后删除或标记完成。

| 文件 / 目录 | 归属 | 修改规则 |
| :--- | :--- | :--- |
| `server/` | 后端 | 按业务模块分包（第 2 节）；改动接口、字段、状态枚举时遵守第 5 节 |
| `web/` | 前端（会员网站） | 版面以 `docs/spec/design/mobile/README.md` 为准；样式守住第 2 节的视觉底线 |
| `admin/` | 前端（管理后台） | 同上，桌面优先、手机可用 |
| `deploy/` | 全体 | Nginx、编排、备份脚本；改前登记 |
| `docs/` | 全体 | 工程文档；改前登记。`docs/database.md` 的表结构变更必须与新的 Flyway 脚本同时提交 |
| `AGENTS.md` | 全体 | 只增不删既有规则；新增规则要有章节号；改前登记 |
| `README.md` | 全体 | 只维护目录结构、快速开始和文档索引；改前登记 |
| `docs/spec/` | 全体 | 按 0.2 节维护，原型仓库只读 |

### 0.4 正在修改的章节（占用登记）

> 用法：改共享文件前，在下表加一行；改完把"状态"改为"已完成"或删除该行。登记超过一天未完成的行，后来者可以先核对文件实际内容再接手。

| 文件 | 章节 | 在改的内容 | 状态 |
| :--- | :--- | :--- | :--- |
| `server/`（`site`、`article`、`event`、`config`）、`web/`（首页与组件）、`AGENTS.md`、`docs/plan/08-home.md` 与截图 | 第 08 步 | 首页聚合接口、方向 A 首页与多端验收（feat/home） | 已完成 |
| `server/` 活动、CSV 与安全配置、`web/` 与 `admin/` 活动页、`docs/database.md` 4.4、`docs/plan/07-events.md` 与截图 | 第 07 步 | 活动、报名、名单、签到与导出（feat/events） | 已完成 |
| `server/`（`common.file`、`photo`、`config`）、`web/`（照片墙）、`admin/`（照片管理）、`AGENTS.md`、`docs/` | 第 06 步：照片墙与 EXIF 方向矫正/脱敏 | 第 06 步照片墙（feat/photos） | 已完成 |
| `server/`（`site`）、`admin/`（分类与站点设置）、`AGENTS.md`、`docs/` | 第 04 步：后台分类管理与站点设置 | 第 04 步后台内容基础（feat/site-settings） | 已完成 |
| `server/`（`member`、`notify`、`config`）、`web/`、`AGENTS.md`、`docs/` | 找回密码（邮箱验证码）及文档 | 第 11 步找回密码（feat/password-recovery） | 已完成 |
| `AGENTS.md`、`README.md`、`docs/`、`deploy/`、`server/`、`admin/`、CI | 环境、验证、任务单及审查项 | 第 1 步审查修复 | 已完成 |
| `AGENTS.md`、`README.md`、`docs/`、`deploy/`、环境配置、CI 与 PR 模板 | 规范索引、需求、设计、本机开发与验证 | 开工准备（codex/project-prep） | 已完成 |
| `AGENTS.md`、`README.md` | 全文 | 从原型仓库复制并按 `server/`、`web/`、`admin/` 新结构改写路径 | 已完成 |
| `AGENTS.md`、`README.md` | 0.1、0.2、0.3 节，第 3 节第 3、4 条，第 5 节 | 对齐双令牌登录态与 `docs/spec/design/mobile/README.md` | 已完成 |
| `docs/database.md`、`db/migration/V1`、`V2`、`AGENTS.md` 0.1 与 0.2 节、`README.md` 文档索引 | 新建 | 一期数据库设计（31 张表）与预置数据 | 已完成 |
| `deploy/`、`application-dev.yml`、`application-prod.yml`、`README.md` 本地开发 | 新建 / 修改 | 测试服务器 Docker Compose 运行 MySQL 8.4 与 Redis 8；本机经 SSH 隧道连接 | 已完成 |
| `deploy/README.md`、`deploy/native/`、`deploy/mysql/init/` | 新建 / 修改 | 增加直接安装 MySQL 与 Redis 的运维备用方式，与 Docker 方式等价 | 已完成 |
| `server/` 公共层、`rule`、`entity`、`mapper`；`AGENTS.md` 第 2 节 | 新建 | 后端公共层、原型业务规则移植与单元测试、31 张表的实体与 Mapper | 已完成 |
| `server/` Lombok、日志；`AGENTS.md` 第 2 节、第 6 节 | 新建 / 修改 | 接入 Lombok；请求追踪号、访问日志、脱敏、日志分级与滚动 | 已完成 |
| `server/` common.html、common.file、common.qr、site.controller；`AGENTS.md` 第 3 节 | 新建 | 富文本清洗、图片地址占位符、文件存储接口与本地实现、分享二维码 | 已完成 |
| `server/` auth、config.SecurityConfig、system（登录相关）；`AGENTS.md` 第 3 节第 3 条；`README.md` 登录态与环境变量；`docs/database.md` 第 5 节 | 新建 / 修改 | M1 后台登录与令牌：两条过滤链、JWT、refresh token 轮换、图形验证码、登录限流、首个超级管理员 | 已完成 |
| `admin/src` 登录、改密、框架、系统管理四页；`server/` system（账号、角色、菜单、操作日志）；`docs/database.md` 4.2、4.3、第 7 节 | 新建 / 修改 | M1 后台前端框架与账号、角色、菜单管理；权限改为每次请求现查 | 已完成（前端待 `npm run type-check`） |
| `server/` member、notify、wechat（凭据）、site.service；`web/src` 登录、认证申请、我的、改密；`admin/src` 会员审核页 | 新建 / 修改 | M1 会员认证申请、审核、停用恢复与前台登录；站内通知写入 | 已完成（微信扫码在 M1-5 接入） |
| `web/src` App.vue、我的 | 修改 | 进入“我的”和收到新通知时重新读取账号信息：审核通过后前台仍显示“审核中” | 已完成 |
| `server/` member（申请可不带微信）；`web/src` 认证申请页、申请草稿；`README.md` 环境变量；`docs/database.md` 4.1、第 7 节 | 修改 | 关联微信改为可选：申请认证不再需要微信，微信作为登录旁路与推送渠道（用户 2026-12-14 确认） | 已完成 |
| `server/` notify（收件箱、临时密码通知）、member（重置密码）、config.SecurityConfig；`web/src` 我的通知、一级页面顶栏；`admin/src` 通知铃铛、会员重置密码；`AGENTS.md` 第 3 节第 3 条；`docs/database.md` 4.6、第 7 节 | 新建 / 修改 | M1-6 站内通知收件箱（会员与后台）、后台重置会员密码 | 已完成 |
| `server/` auth（邮箱验证码）、notify（发信）、member（申请与重新提交）、config.SecurityConfig、`pom.xml`、`application*.yml`；`web/src` 认证申请页；`README.md` 环境变量；`docs/database.md` 4.1、4.6、第 7 节 | 新建 / 修改 | 申请认证时邮箱必填并验证（6 位验证码，SMTP 发信），手机号选填（用户 2026-12-14 确认） | 已完成（`mvn test` 待用户在本机跑） |
| `server/` auth.captcha、auth.rule、member 与 system 的登录接口、config.SecurityConfig；`web/src`、`admin/src` 登录页与验证码组件、认证申请页；`docs/database.md` 第 1、7 节 | 新建 / 修改 / 删除 | 字符验证码换成弹窗拼图滑块：获取邮箱验证码、前台与后台登录统一使用（用户 2026-12-14 确认） | 已完成（`mvn test` 待用户在本机跑） |
| `deploy/README.md` 第 8、9 节、`deploy/app/`（新建）、`README.md` 构建与部署 | 新建 / 修改 | 测试服务器部署后端（jar + systemd）与 Nginx，80 端口对外，供微信测试号回调（用户 2026-12-14 确认用 jar 直接运行） | 已完成（待在服务器上实际走一遍） |
| `server/` system（服务监控）、`pom.xml`（OSHI）、`db/migration/V3`；`admin/src` 服务监控页；`docs/database.md` 第 6、7 节；`AGENTS.md` 第 2 节 | 新建 / 修改 | 后台「服务监控」页：服务器、后端进程、连接池、MySQL / Redis / 邮件状态、磁盘（用户 2026-12-14 提出） | 已完成 |
| `docs/database.md` 第 1、7 节；`deploy/README.md` 第 1、8、9 节 | 修改 | 测试（演示）环境与正式环境按腾讯云账号完全隔离；图片最终使用独立 COS 桶，过渡期见 `docs/spec/PHASE1_REQUIREMENTS.md` 4.4 节 | 已完成 |
| `server/` wechat（配置、回调、access_token、推送处理）、common.crypto、config（CryptoConfig、SecurityConfig）、`db/migration/V4`、`application-*.yml`；`admin/src` 微信配置页；`README.md`、`deploy/` 环境变量；`docs/database.md` 第 2、4.7、6、7 节 | 新建 / 修改 | M1-5 第一批：微信参数加密存库与后台配置页、回调接口、access_token 缓存、关注 / 取关处理 | 已完成（`mvn test` 待用户在本机跑） |
| `server/` article、interaction（文章评论）、moderation（敏感词校验）、member.rule（互动资格）、auth / member.security（拒绝码）、config.SecurityConfig（`MEMBER_PUBLIC`）、common.GlobalExceptionHandler、site.service（公众号二维码）；`web/src` 文章列表与详情、分享与认证面板、路由两行；`admin/src` 文章编辑发布、富文本编辑器（Tiptap）、路由 `ArticleList` 一行、操作日志动作名；`docs/plan/05-articles.md`、`docs/database.md` 4.4、4.5 与第 7 节 | 新建 / 修改 | 第 05 步 · 文章（feat/articles） | 已完成 |
| `server/` interaction（留言板与回复）、moderation（复核队列、下架/恢复与敏感词增删改查）、config.SecurityConfig（`MEMBER_PUBLIC`）；`web/src` 留言板、路由与入口；`admin/src` 留言与评论管理页、路由 `ModerationCenter` 与操作日志标签；`docs/plan/09-moderation.md`、`docs/database.md` 4.5 | 新建 / 修改 | 第 09 步 · 留言板与评论治理（feat/moderation） | 已完成 |
| `deploy/`（nginx、ops、drill、mysql/init、compose、环境模板）、`server/`（`site` 页脚接口）、`web/`（页脚）、`.github/workflows/ci.yml`、`.gitignore`、`AGENTS.md`、`README.md`、`deploy/README.md`、`docs/plan/15-production-readiness.md`、`docs/plan/screenshots/15-*.png` | 新建 / 修改 | 第 15 步 · 正式部署准备（feat/production-readiness） | 已完成 |
| `server/`（`member` 个人中心、`site` 品牌与隐私公开接口、`article` 收藏卡片、`config.SecurityConfig`）、`web/`（个人中心子页、品牌页、隐私政策页、404 与页脚）、`AGENTS.md`、`docs/plan/10-personal-pages.md`、`docs/plan/screenshots/10-*.png` | 新建 / 修改 | 第 10 步 · 个人中心与品牌页、隐私政策页（feat/personal-pages） | 已完成 |

### 0.5 写文档的约定

* **每份文档开头写明用途**：一句话说明它负责什么、不负责什么、和哪些文档相关。
* **章节编号保持稳定**：其他文档通过"文件名 + 章节号"引用，新增内容排在末尾或用新编号，不要插入中间导致编号后移。
* **区分状态**：用"已确认""建议""待补充"三种标记，含义与 `docs/spec/PHASE1_REQUIREMENTS.md` 开头一致。没有用户明确答复的内容不能写成"已确认"。
* **结论要有来处**：写"已确认"时，能对应到用户的明确答复；写外部事实（价格、政策、接口限制）时附官方链接和查询日期。
* **示例数据标明来源**：文档里出现的姓名、手机号、邮箱要么取自原型演示数据，要么明显是虚构的，不要混入真实个人信息。
* **新建文档必须登记**：在 `README.md` 的文档索引表加一行，在 0.1 节按需加一行。没有登记的文档等于不存在。

## 1. 当前阶段定位与核心约束

> **阶段说明**：原型已经评审通过，本仓库是一期正式工程，需求见 `docs/spec/PHASE1_REQUIREMENTS.md`。原型的 `file://` 直接打开、禁用 ES Module、禁用构建工具等约束**只适用于原型仓库**，不适用于本仓库。

* **技术栈（已确认）**：
  * `server/`：JDK 21 + Spring Boot 4.x + MyBatis-Plus（`mybatis-plus-spring-boot4-starter`）+ MySQL 8 + Redis，Flyway 管理表结构。
  * `web/`：会员网站，Vue 3 + Vite + TypeScript + Vue Router（history 模式）+ Pinia + Vant 4，手机优先。
  * `admin/`：管理后台，Vue 3 + Vite + TypeScript + Vue Router（history 模式）+ Pinia + Element Plus，桌面优先、手机可用。
* **Nginx 按路径路由**：`/` 会员网站，`/admin/` 管理后台，`/api/` 后端。后端 `context-path` 为 `/api`，Nginx 原样转发；前端用真实路径，未命中的路径回落到各自的 `index.html`。配置见 `deploy/nginx/sgaa.conf`。
* **单体应用**：全部组件运行在一台 2 核 4G 服务器上，按业务模块分包，不拆微服务。

## 2. 模块职责边界

* **`server/`（包名 `org.sgaa`）**：
  * 按业务分包：`auth`、`wechat`、`member`、`article`、`photo`、`event`、`interaction`、`moderation`、`notify`、`site`、`system`（后台账号、角色、菜单、权限、操作日志、服务监控），公共代码放 `common`，框架配置放 `config`。每个模块内部再分 `controller`、`service`、`mapper`、`entity`、`dto`、`rule`。
  * `rule` 包只放纯业务规则：不依赖 Spring、数据库和当前时间（时间由参数传入），每条规则都要有单元测试，随机用例固定随机种子。
  * `entity` 与 `mapper` 由 `server/tools/gen_entities.py` 从 `V1__init_schema.sql` 生成，字段与表一一对应。之后改表结构时，新增 Flyway 脚本并手工同步实体，不要重新生成覆盖。
  * **Lombok 使用约定**（配置见 `server/lombok.config`）：实体用 `@Getter` `@Setter`，**不用 `@Data`**（它生成的 `toString` 会把密码哈希、令牌哈希打进日志，`equals`/`hashCode` 基于可变字段也容易出错）；Service 等 Spring Bean 用 `@RequiredArgsConstructor` 做构造器注入，字段声明为 `private final`；需要日志的类用 `@Slf4j`。DTO 优先用 Java `record`。
  * 接口统一返回 `common.ApiResponse`，出错抛 `common.BizException`（错误码见 `common.ErrorCode`），由 `common.GlobalExceptionHandler` 转成 HTTP 状态码；不要在 Controller 里自己 try-catch 拼错误返回。
  * **权限判定集中在后端一处**，取代原型的 `getEffectiveRole()`、`canInteract()`、`isAdmin()`。不得在单个接口里写死角色判断绕过会员审核状态。
  * 业务规则（手机号校验、毕业年份范围、热度分公式、CSV 转义、敏感词匹配等）以 `docs/spec/SPEC.md` 第 4 节和 `docs/spec/PHASE1_REQUIREMENTS.md` 第 3 节为准；先写成测试用例，再写实现。
  * 表结构变更只能新增 Flyway 脚本，已执行过的脚本不得修改。
* **`web/` 与 `admin/`**：
  * 只调用后端接口，不在前端保存业务数据；前端的权限判断只用于控制显示。
  * 请求统一走 `src/api/` 的封装；图片等文件地址由后端返回，前端不拼接存储路径。
  * **视觉定稿为方向 A，以 `docs/spec/DESIGN.md` 为准**。组件复用两端各自的 `src/styles/tokens.css`。现有变量仍为旧版，后续样式任务按规范同步。
  * 守住无 `< 13px` 正文/UI 字号、WCAG AA 对比度（`>= 4.5:1`）、禁用 `transition: all`、兼容 `prefers-reduced-motion` 以及"标题直出开篇、少用嵌套卡片与装饰胶囊"的公共底线。重大视觉调整须先确认并更新规范。

## 3. 安全与业务规则底线

以下规则来自原型，一期全部由后端实现并校验（第 5 节），前端只做对应的显示控制。

1. **XSS 防护**：
   * 任何纯文本字段（姓名、届别、留言内容、评论内容、文章标题、摘要）输出时必须转义；前端不得用 `v-html` 渲染纯文本字段。
   * 富文本正文（文章 `contentHtml`）在保存前和输出前都必须经过白名单清洗（后端用 jsoup `Safelist`，规则对应原型的 `sanitizeRichHtml()`）；前端只能对清洗后的富文本使用 `v-html`。
   * 富文本统一走 `common.html.RichTextSanitizer` 与 `common.file.FileUrlCodec`：保存时先清洗、再把本站图片地址换成 `sgaa-file:` 占位符；输出时先换回完整地址、再清洗。图片只能引用上传后的地址，不接受 `data:` 内嵌图片（与原型不同）。
2. **权限与运营边界不可绕过**：
   * 照片墙保持**纯展示**，不开放评论区。
   * 新注册用户默认状态为 `pending`，未批准前有效角色必须为 `pending`，禁止发表评论或留言。
   * 第一期互动采用**认证即发 + 先发后管**：认证会员（`approved`）与管理员新发表的文章评论、留言板主留言及留言评论，初始状态为 `approved`（立即公开展示）；管理员后台保留将任意留言/评论设为 `hidden`（下架隐藏）或恢复 `approved` 的权限。
   * **文章浏览量、点赞与收藏**：游客可浏览文章（累计浏览量），但**点赞与收藏仅限认证会员与管理员**；游客或 `pending` 用户点击点赞/收藏时，前端跳转校友认证页，后端拒绝请求。
   * **系统通知与管理员审核通知**：注册申请提交后自动为管理员生成审核通知；审批结果与内容下架同步推送个人通知；全站系统公告面向所有角色可见。一期通知渠道与模板消息见 `docs/spec/PHASE1_REQUIREMENTS.md` 3.5 节。
   * **活动栏目与报名权限**：未认证用户可浏览已发布活动，但报名必须跳转认证页、后端拒绝；认证会员报名时必须校验剩余名额（`capacity > 0` 时不得超额，名额在数据库条件更新或行锁中扣减）；管理员后台可配置首页滚动消息条 / Banner 及活动"显示在首页"开关。
   * 未上架（`unpublished`）的照片/文章与已下架（`hidden` / `rejected`）的留言/评论，不得出现在非管理员可访问的任何接口返回中。
3. **登录态（双令牌）**：
   * access JWT 只放在前端内存里，随 `Authorization` 请求头发送，**不得写入 `localStorage`、`sessionStorage` 或普通 Cookie**；refresh token 只放在 HttpOnly Cookie 里，前端代码不读取、不转存。
   * 服务端只保存 refresh token 的哈希，每次刷新轮换；旧 refresh token 被重复使用时作废该用户全部令牌。管理员重置密码、会员改密、封禁后作废该会员全部 refresh token。
   * 轮换后 30 秒内旧 refresh token 再次出现，视为同一浏览器多个标签页同时刷新：只发新的 access token，不换 Cookie，也不算重复使用（`auth.rule.RefreshTokenRules`）。
   * 前台与后台的令牌互不通用：签名密钥（`SGAA_JWT_SECRET`、`SGAA_ADMIN_JWT_SECRET`）、JWT 的 `aud`、Cookie 名称与路径都分开；后台改密、停用账号同样作废该账号全部 refresh token。
   * 每个后台接口（`/api/admin/**`，登录相关的 `/api/admin/auth/**` 除外）都必须在方法上写 `@PreAuthorize("hasAuthority('<权限编码>')")`，`AdminEndpointSecurityTest` 会检查；只登录不校验权限的后台接口不允许出现。前台游客可访问的接口在 `config.SecurityConfig.MEMBER_PUBLIC` 里登记，其余默认要登录。
   * 例外：`/api/admin/me/**` 只处理当前后台账号自己的数据（如自己的通知），只要求登录；返回的内容必须在服务层按该账号的权限过滤（例如新的认证申请通知只给有 `member:audit` 的人），不得借此路径返回他人数据或执行管理操作。
   * 后台会员列表和详情默认脱敏。完整信息必须单独授权、留痕，审核快照只取允许的字段，见 `docs/database.md` 4.1、4.2 节。
   * JWT 签名密钥只在环境变量里，测试与正式环境不同。
   * 原有的 XSS 转义与富文本白名单照常执行，作为第二层防护。
4. **多端响应式适配**：
   * `web/` 手机优先，`admin/` 桌面优先，两者都要兼顾桌面端（`>= 1024px`）、平板端（`681px–1023px`）与移动端（`<= 680px`），避免固定宽度导致小屏横向滚动或按钮遮挡；手机端 360px 宽不得出现横向滚动。
   * 手机端底部标签栏、顶部栏、44px 触控热区与安全区按 `docs/spec/design/mobile/README.md` 执行。

## 4. 变更后的最低验证要求

任何 Agent 修改代码后，交付前应至少完成与改动范围对应的检查：

1. `server/`：`mvn -f server/pom.xml test` 通过；新增或修改的业务规则、权限判定有对应测试用例。
2. `web/`、`admin/`：在对应目录执行 `npm run type-check` 与 `npm run build`，均返回退出码 `0`。
3. 若新增/变更页面与交互样式，核对 `docs/spec/DESIGN.md` 中的底线（无 `transition: all`、无 `< 13px` UI 字体、保留 `prefers-reduced-motion` 及三端响应式断点）。
4. 若改动了 Nginx 路由、端口、环境变量或部署方式，同步更新 `README.md` 与 `deploy/`。
5. 若新增了角色、字段、视觉方向或演示步骤，同步更新 `docs/spec/` 下对应文档。

---

## 5. 正式工程的额外要求（一期开发）

以下约束适用于本仓库全部代码。技术方案详见 `docs/spec/PHASE1_REQUIREMENTS.md` 第 4 节。

* **工程位置**：本仓库 `.`，远程 `git@github.com:dywtdance/sgaa.git`，目录结构见 `README.md`。不往原型仓库里加任何正式工程代码。
* **权限判定只在后端**：原型的 `getEffectiveRole()`、`canInteract()`、`isAdmin()` 是前端判定，正式版必须由后端接口校验，前端判定只用于控制显示。第 3 节第 2、3 条列出的所有"不得出现""仅限""必须跳转"规则，都要有对应的后端校验和测试用例。
* **XSS**：`escapeHtml()` 与 `sanitizeRichHtml()` 的白名单逻辑要在后端再实现一次，保存前清洗，不能只信任前端。
* **接口变更同步文档**：新增或修改接口、字段、状态枚举时，同步更新本仓库的接口说明；涉及 `docs/spec/SPEC.md` 第 7 节数据模型或 `docs/spec/PHASE1_REQUIREMENTS.md` 的，按 0.0 节同步修订。
* **两套环境，只换配置不换代码**：开发期在个人测试服务器（公网 IP）上用微信测试号联调，之后迁移到单位的正式服务器并用正式服务号。按 `README.md` 的配置表显式选择本机、测试站点或正式环境，三者不得混用。部署密钥只从环境变量注入，公众号运行参数由后台维护，敏感字段按 `docs/database.md` 4.7 节加密。禁止提交真实参数。微信相关功能用测试号开发和测试，不要因为正式服务号还没下来而搁置。背景与共识见 `docs/spec/PHASE1_REQUIREMENTS.md` 4.4 节开头。
* **仓库是公开的**：远程仓库对所有人可见。`.env`、证书、私钥、`application-local.yml` 已在 `.gitignore` 中排除；提交前检查 diff，不要把密钥、服务器 IP、真实个人信息提交进来。
* **测试数据**：开发、联调、截图、文档里一律使用虚构数据。不要把校友会预览时录入的真实个人信息复制到正式环境以外的任何地方，也不要写进文档、测试用例或提交记录。

## 6. 日志规范

日志用来排查问题和追溯操作，会长期保留、可能被多人查看。实现见 `server/src/main/java/org/sgaa/common/log/`，格式与滚动见 `application.yml` 的 `logging` 节。

* **追踪号**：每个请求有一个追踪号（`traceId`），由 `RequestLogFilter` 分配，优先沿用 Nginx 的 `$request_id`，并通过响应头 `X-Trace-Id` 返回前端。前端出错提示里附上它（`ApiError.traceId`），用户报错时凭它在 Nginx 和后端日志里找到同一次请求。认证过滤器识别出身份后调用 `LogContext.putUser(...)`，每行日志都会带上 `member:12` 或 `admin:3`。
* **访问日志**：每个请求结束时在 `sgaa.access` 日志器记一行：方法、路径、状态码、耗时、IP。不记查询参数、请求体和响应体。超过 `sgaa.log.slow-request-ms` 的请求按 WARN 记为慢请求。
* **级别**：
  * ERROR：需要人处理的问题，如未处理的异常、外部服务（微信、COS、邮件）调用失败且重试也失败。带完整堆栈。
  * WARN：异常但系统还能继续，如慢请求、微信推送失败后的重试、令牌被重复使用（疑似被盗）。
  * INFO：值得追溯的业务事件，如登录成功与失败、审核通过与驳回、停用与恢复、重置密码、下架内容、导出名单、角色变更；以及 401、403、429。写清是谁对什么做了什么，例如 `审核通过 memberId=12`。
  * DEBUG：开发排查用，如参数校验失败、SQL。各环境默认 INFO，禁止默认打印 SQL 和参数。
* **不得写进日志的内容**：密码（含临时密码）、验证码、access token、refresh token 及其哈希、JWT 签名密钥、微信 AppSecret 与 `access_token`、Cookie 原文、身份证号。手机号、邮箱、openid 只记脱敏值，用 `LogMasks.phone(...)`、`LogMasks.email(...)`、`LogMasks.id(...)`；令牌类只记长度，用 `LogMasks.secret(...)`。不要直接打印实体对象或请求 DTO。
* **用占位符，不拼字符串**：写 `log.info("审核通过 memberId={}", id)`，不写 `log.info("审核通过 " + id)`；异常对象作为最后一个参数传入，不要只记 `e.getMessage()`。
* **业务追溯以表为准**：会员审核记在 `member_audit_log`，后台操作记在 `sys_operation_log`。日志会被切分删除（保留 30 天），不能代替这两张表。
