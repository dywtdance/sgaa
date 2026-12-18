# 数据库设计说明（docs/database.md）

> **本文档负责**：一期数据库的整体结构、设计约定、表之间的关系，以及每项设计决定的来由。
> **不负责**：逐列的类型与注释，这些以 Flyway 脚本为准：[`V1__init_schema.sql`](../server/src/main/resources/db/migration/V1__init_schema.sql)（表结构）、[`V2__seed_base_data.sql`](../server/src/main/resources/db/migration/V2__seed_base_data.sql)（预置数据），之后的增量见同目录 `V3` 起的脚本。本文只写脚本里看不出来的东西。
> 业务规则的权威出处仍是`docs/spec/SPEC.md` 第 2、4 节和 `docs/spec/PHASE1_REQUIREMENTS.md` 第 3 节。
>
> **状态**：已确认（2026-12-05 至 2026-12-08 与用户逐批评审）。

## 1. 设计约定

| 项目 | 约定 |
| :--- | :--- |
| 引擎与字符集 | InnoDB，`utf8mb4` / `utf8mb4_0900_ai_ci`（不区分大小写：用户名、邮箱大小写不同视为同一个）。MySQL 版本不低于 8.0（0900 系列排序规则），测试与正式环境用 8.4 LTS |
| 区分大小写的列 | 外部系统标识和文件路径用 `utf8mb4_bin`：`member_wechat.openid` / `unionid`，`wechat_event.openid` / `dedupe_key` / `event_key`，`refresh_token.token_hash` / `family_id`，`upload_file.path` / `thumb_path` |
| 主键 | `BIGINT` 自增 |
| 时间 | 一律 `DATETIME`，存北京时间；不用 `TIMESTAMP` |
| 公共字段 | `create_user`、`create_time`、`update_user`、`update_time`，由 MyBatis-Plus 自动填充；`update_time` 另有 `ON UPDATE CURRENT_TIMESTAMP` 兜底 |
| `create_user` / `update_user` | **只存后台账号 `sys_user.id`**。会员在前台的操作这两列为空，是谁由业务字段 `member_id` 记录 |
| 例外 | 纯关联表只留 `create_user`、`create_time`；日志类表只留 `create_time`（有操作人的加 `create_user`） |
| 状态字段 | 英文短字符串（`pending`、`approved`……），取值写在列注释里 |
| 删除 | 不设通用逻辑删除字段：内容用上下架 / 隐藏，会员只停用不删除 |
| 外键 | 不建物理外键，关联完整性由应用层保证；所有关联列都建索引 |
| 图片 | 一律引用 `upload_file.id`，不存完整网址。富文本正文里的图片保存为 `sgaa-file:<存储路径>`，输出前由后端替换为完整地址。存储过渡与切换见 [一期需求](spec/PHASE1_REQUIREMENTS.md) 4.4 节。保留相同对象键即可切换访问前缀 |
| 计数 | 点赞、收藏、评论、浏览、报名人数存计数列，与关联表在同一事务更新；后台提供重算 |
| 实体类 | `server/tools/gen_entities.py` 从 V1 脚本生成到各模块的 `entity`、`mapper` 包；JSON 列先映射为 `String`，生成列 `email_verified_key` 不进实体 |
| 不进数据库 | 拼图滑块验证码（答案与通过凭证）、邮箱验证码、发送频率与登录失败计数、扫码场景值、阅读去重、微信 `access_token` / `jsapi_ticket`、首页统计缓存，全部放 Redis |
| 个人信息 | 手机号、学号明文存储（2026-12-05 确认）。数据库每日备份**加密后**再上传 COS，备份所在存储桶为私有读写 |

## 2. 表一览（32 张）

| 模块 | 表 |
| :--- | :--- |
| 会员与账号 | `member`、`member_wechat`、`member_audit_log` |
| 后台账号与权限 | `sys_user`、`sys_role`、`sys_menu`、`sys_permission`、`sys_menu_permission`、`sys_role_menu`、`sys_role_permission`、`sys_user_role` |
| 登录 | `refresh_token` |
| 分类与文件 | `category`、`upload_file` |
| 文章与照片 | `article`、`article_like`、`article_favorite`、`photo` |
| 活动 | `event`、`event_registration`、`event_photo`、`event_article` |
| 互动与治理 | `guestbook_post`、`comment`、`sensitive_word`、`sys_operation_log` |
| 通知 | `notification`、`notification_read`、`notification_delivery` |
| 微信与站点 | `wechat_config`（V4）、`wechat_event`、`site_setting` |

## 3. 表关系

```mermaid
erDiagram
    member ||--o| member_wechat : "绑定微信"
    member ||--o{ member_audit_log : "审核记录"
    sys_user |o--o| member : "关联会员账号"
    sys_user ||--o{ sys_user_role : ""
    sys_role ||--o{ sys_user_role : ""
    sys_role ||--o{ sys_role_menu : ""
    sys_menu ||--o{ sys_role_menu : ""
    sys_role ||--o{ sys_role_permission : ""
    sys_permission ||--o{ sys_role_permission : ""
    sys_menu ||--o{ sys_menu_permission : ""
    sys_permission ||--o{ sys_menu_permission : ""

    category ||--o{ article : ""
    category ||--o{ photo : ""
    category ||--o{ event : ""
    category ||--o{ guestbook_post : "主题标签"
    upload_file ||--o{ article : "封面"
    upload_file ||--o{ photo : ""
    upload_file ||--o{ event : "封面"

    article ||--o{ article_like : ""
    article ||--o{ article_favorite : ""
    member ||--o{ article_like : ""
    member ||--o{ article_favorite : ""

    event ||--o{ event_registration : ""
    member ||--o{ event_registration : ""
    event ||--o{ event_photo : "活动回顾"
    event ||--o{ event_article : "活动回顾"

    member ||--o{ guestbook_post : ""
    member ||--o{ comment : ""
    article ||--o{ comment : "target_type=article"
    guestbook_post ||--o{ comment : "target_type=guestbook_post"

    notification ||--o{ notification_read : ""
    notification ||--o{ notification_delivery : ""
```

`refresh_token` 的 `subject_id` 按 `subject_type` 指向 `member` 或 `sys_user`；`comment` 的 `target_id` 按 `target_type` 指向文章或主留言。这两处是多态关联，无法建外键，由应用层保证。

## 4. 各模块的设计要点

### 4.1 会员与账号

* **前台会员 `member` 与后台账号 `sys_user` 分表。** 后台人员不一定是校友，两边的状态流转和安全要求不同，令牌也完全隔离（见 4.3）。同一个人可以两种账号都有。
* **前台互动资格只看 `member.status`**：`pending`、`rejected`、`disabled` 的互动权限与游客相同，与后台角色无关。
* **登录方式**：用户名或已验证的邮箱 + 密码；邮箱验证码；电脑端微信扫码；微信内静默授权。
* **找回密码**：微信扫码或邮箱验证码自助找回；都不可用时由后台重置临时密码（72 小时有效，`temp_password_expires_at`）。
* **邮箱**：申请认证时必填，并用邮箱验证码验证（2026-12-14 起）；提交时核对验证码，账号建好即为已验证。只有验证过的邮箱才唯一（生成列 `email_verified_key` 上的唯一索引）。实体类中这一列须设为只读，应用不得写入。`email` 列本身仍可空：邮箱验证上线前提交的申请可能没有邮箱，这类会员被驳回后重新提交时要补填并验证。
* **邮箱验证码**（`member.emailcode.EmailCodeService`）：6 位数字，10 分钟有效，用一次即作废，输错 5 次作废；只存 Redis，键名按用途区分并含邮箱（转小写）的 SHA-256（不同用途的验证码不能混用）。获取验证码要先过拼图滑块；同一邮箱 60 秒一次、24 小时最多 10 次，同一 IP 1 小时最多 20 次（跨用途共用冷却与频控）。注册/重提（`BIND`）获取时不检查邮箱是否已被占用，查重放在提交时、核对验证码之后，避免被用来探测某个邮箱有没有注册；被驳回后重新提交时，邮箱没改且已验证的不用再收验证码。找回密码（`RESET_PASSWORD`）仅向已验证的会员邮箱实际发信，未注册或未验证邮箱同样执行滑块与频控并返回相同的响应；提交重置时通过 Lua 脚本（`EmailCodeStore.checkAndDelete`）原子核对并删除验证码（防止并发复用），并另设同一邮箱 15 分钟 10 次、同一 IP 15 分钟 30 次的提交频控。
* **手机号**：选填，仅作联系方式，不验证，不唯一。（V1 脚本里 `member.phone` 列注释“与邮箱至少填一个”已过时，以本节为准；下次有 `member` 表的迁移时顺带改掉。）
* **前台显示**：「昵称 · 2016 届」；`grad_year` 是毕业年份，不再单独存届别。后台和报名名单显示真名。
* **隐私同意**：记在 `member.privacy_version` 与 `privacy_agreed_at`，不单独建表。
* **微信绑定可选**：网站账号（登录名 + 密码）是会员的身份，申请认证不需要微信。关联微信是旁路：关联后可在微信内免密登录、用微信扫码登录或找回密码，并能收到服务号模板消息（还须已关注服务号）。申请时已拿到微信身份的（如在微信内打开网站），随申请一起绑定；否则之后在“我的”里关联。
* **微信绑定 `member_wechat`**：一个会员一个微信，一个微信一个会员。取消关注只把 `subscribed` 置 0，绑定保留，会员在微信内照样免密登录，只是不再推送模板消息。此处理方式须写进隐私政策（`PHASE1_REQUIREMENTS.md` 待确认 8）。换绑只能由后台操作。

* **审核快照**：提交、重提只将 `gradYear` 和 `major` 写入 `member_audit_log.snapshot`。详情中的历史快照同样按这两个字段过滤，解析失败不展示。已有记录不做破坏性改写，历史数据清理随[第 14 步](plan/14-privacy.md)处理。

### 4.2 后台权限

* **查看会员信息**：`GET /api/admin/members` 和 `GET /api/admin/members/{id}` 需要 `member:view`，始终返回脱敏的 `phone`、`email`，详情中的 `studentNo` 也脱敏。完整信息只通过 `POST /api/admin/members/{id}/contact` 按人查看，另需 `member:view-contact`，返回上述三个字段，响应禁止缓存。每次返回前写 `sys_operation_log`，模块 `member`、动作 `view_contact`、目标会员 ID、操作人和请求来源，详情为空。日志写入失败则不返回明文。

* **菜单决定能看到哪些页面，操作权限决定页面里能做什么**：`sys_menu` 与 `sys_permission` 分开，通过 `sys_menu_permission` 多对多挂接（一个操作可出现在多个菜单下，如「首页轮播配置」）。
* **分工**：菜单和权限点由开发随代码在迁移脚本里登记（每个权限点都对应后端的一处 `@PreAuthorize`）；管理员在后台新建角色、勾选菜单和权限、分配给后台账号，可以修改菜单名称、排序、分组和显示。
* **勾选规则**：勾选菜单时自动勾选它的 `:view` 权限；勾选任一操作时自动勾选其所属菜单。
* **防锁死**：`sys_role.builtin = 1` 的角色（预置的 `super_admin`）不可删除、菜单与权限不可修改；不能撤销最后一名超级管理员。新增菜单或权限的迁移脚本要同时授予 `super_admin`。
* **生效时间**：access JWT 里只有账号 id，不放权限。每个请求按账号现查启用角色的权限与菜单（`system.service.AdminPrincipalService`），角色、菜单、权限的修改和账号停用都立即生效，不需要让人重新登录；前端刷新页面后侧边栏随之更新。
* **防越权**：超级管理员只能由超级管理员授予、撤销、停用和重置密码；非超级管理员分配或编辑角色时，不能授出自己没有的权限；不能停用自己、不能改自己的角色。管理账号、角色、菜单的三个页面及其目录不能停用或隐藏（`system.rule.SysRules`）。

### 4.3 登录令牌

前台与后台机制相同：短期 access JWT（15 分钟，只放前端内存，随 `Authorization` 请求头发送）+ 长期 refresh token（HttpOnly、SameSite=Strict 的 Cookie，正式环境加 Secure，只发往本领域的认证接口）。区别只在参数：

| | 前台 | 后台 |
| :--- | :--- | :--- |
| 接口 | `/api/auth/*` | `/api/admin/auth/*` |
| JWT 签名密钥 | 前台密钥 | 另一把后台密钥 |
| refresh Cookie | `sgaa_rt`，路径 `/api/auth` | `sgaa_admin_rt`，路径 `/api/admin/auth` |
| refresh token 有效期 | 30 天 | 7 天 |
| `refresh_token.subject_type` | `member` | `admin` |

`refresh_token` 只存 SHA-256 哈希；每次刷新轮换，旧令牌标记 `used_at`，新令牌沿用同一 `family_id`（同一次登录）。已用过的旧令牌在 30 秒后再次出现，判定为被盗用，作废该账号的全部令牌（AGENTS.md 3.3）；30 秒内再次出现是同一浏览器多个标签页同时刷新，只发新的 access token。退出时作废本次登录的令牌链；改密、停用、重置密码时作废该账号的全部令牌，写 `revoked_at` 与 `revoke_reason`。过期或作废超过 7 天的记录每天凌晨清理。

### 4.4 内容与活动

* **分类 `category`**：文章、照片、活动分类和留言板主题标签共用，按 `scope` 区分，管理员维护。停用的分类不能再选，已有内容保留。
* **文章**：`published_at` 为空表示从未发布；上一篇 / 下一篇按它排序。热度分按原型公式查询时计算，不存列。阅读去重在 Redis，确认是新的一次阅读才给 `view_count` 加 1。
  * 读者标识：登录会员按会员 id；游客按每个标签页的随机标识（前台存 `sessionStorage`，关闭标签页即失效，不是登录凭据）；取不到标识时按 IP。同一读者同一篇 12 小时内只计一次（`SET NX` 带过期时间）。
  * 防刷：没有登录的读者，同一 IP 每篇每小时最多计 30 次，挡住脚本换标识刷量。Redis 的键只含读者标识与 IP 的 SHA-256，不存原始 IP。
  * Redis 不可用时这次不计数，文章照常返回，记一条 WARN。规则见 `article.rule.ArticleViewRules`。
  * 上下架只改 `status`；`published_at` 只在第一次上架时写入，下架再上架保持原发布时间与原有的阅读、点赞、收藏、评论数据。下架后前台的列表、详情、搜索、收藏、相关文章、上下篇与评论接口一律不返回它。
  * 点赞、收藏以 `(article_id, member_id)` 为主键，重复点赞、重复取消都是幂等的；计数列与关系表在同一事务里增减，只在真正插入或删除了一行时才变。
* **活动状态**：表里只存管理员设定的 `published` / `closed` / `unpublished`；「报名中、名额已满、报名已截止、已结束」按时间和人数实时计算。
* **防超员**：报名时用一条条件更新扣名额，返回 0 行即名额不足，不需要加锁：

  ```sql
  UPDATE event SET registered_count = registered_count + #{n}
  WHERE id = #{id} AND (capacity = 0 OR registered_count + #{n} <= capacity)
  ```

* **报名**：一人一场一条（`uk_event_registration`），提交即确认；取消后重新报名复用原行。`capacity = 0` 表示不限名额。

### 4.5 互动与治理

* **评论合表**：文章评论与留言评论都在 `comment`，用 `target_type` + `target_id` 区分。
* **先发后审**：新内容 `status = approved`（立即公开）、`review_status = pending`（待复核）；管理员复核后改为 `reviewed`，下架改 `hidden`，可选填 `hide_reason` 随通知发给作者。
* **作者一律是会员**：后台人员在前台发言用 `sys_user.member_id` 关联的会员账号，前台显示「管理员」或「运营」标记；没有关联会员的后台账号不能在前台发言。
* **敏感词**：保存前转小写、去空格（含全角空格），唯一索引保证不重复。发表文章评论、留言板主留言与留言回复时逐条匹配，命中即拒绝发布，并提示命中的词（`moderation.service.SensitiveWordService`）；后台在「留言与评论管理」维护敏感词增删改查（`sensitive-word:manage`）。
* **留言板与评论治理**：留言板主留言与单层回复只对认证会员开放发布，游客可浏览公开内容；主留言下架后从前台列表、详情、回复列表与回复提交接口彻底隐藏（直接访问返回 404）；后台下架与恢复在同一事务内同步增减 `article.comment_count` 或 `guestbook_post.comment_count`，并向作者写入站内通知（`content.hidden` / `content.restored`）。
* **文章评论**：只对认证会员开放；文章未上架时既不能发也看不到。前台只列出 `status = approved` 的评论，作者显示「昵称 · 届别」（没有昵称用姓名），关联了在用后台账号的会员显示「管理员」标记。
* **后台操作日志 `sys_operation_log`**：导出报名名单、下架 / 恢复内容、重置密码、换绑微信、分配角色、修改角色权限等都记一条。会员审核流转记在 `member_audit_log`，不重复记。

### 4.6 通知

* **一个事件、多个渠道**：业务只发布事件，通知模块写 `notification`（站内），并按需在 `notification_delivery` 记录微信模板消息、邮件的外发结果。外发失败不影响站内通知。
* **受众**：`all` 全站公告（游客也能看，游客已读状态存在浏览器本地）；`member` 发给某个会员；`admin` 按 `required_permission` 发给拥有该权限的后台账号（如新的认证申请发给有 `member:audit` 的人）。
* **临时密码通知**：72 小时后或会员改密后，正文中的临时密码替换为「已失效」；微信模板消息**不带密码**，只提示到站内信查看。
  * 落地方式：通知类型 `password.reset`，`expires_at` 为临时密码截止时间。会员改密、管理员再次重置时立即改写正文并清空 `expires_at`；过期的由每小时一次的定时任务改写；两次任务之间过期的，读取时按「已失效」显示（`notify.rule.TempPasswordNotice`）。
  * 临时密码同时显示给执行重置的管理员一次：只在电脑上用、又忘了密码的会员登录不了、看不到站内信，需要管理员线下告知（`docs/spec/PHASE1_REQUIREMENTS.md` 3.4）。
* **收件箱与已读**（`notify.service.NotificationInboxService`）：会员看到发给自己的通知和全站公告；后台账号看到 `required_permission` 为空或是自己拥有的权限的后台通知。已读写 `notification_read`（`INSERT IGNORE`，重复标记不报错）。**账号创建之前发出的通知一律算已读**，新账号不会一进来就有一堆未读。会员临时密码改密前也能看通知（微信内免密登录的会员要从站内信里拿到临时密码）。
* **验证码邮件**：只在 `notification_delivery` 记"发过、发给谁、成功与否"，验证码本身不入库。落地方式：`channel = email`、`notification_id` 为空，`template_code` 按用途分别为 `email.verify`（申请认证/重提）和 `email.password_reset`（找回密码）；申请时账号还没建，`recipient_type = member`、`recipient_id` 为空，找回密码时写入对应会员 ID。发送失败记 `failed`，`error_msg` 里的邮箱地址打码（`notify.service.MailService`）。

### 4.7 微信与站点

* **`wechat_config`**（V4）：一个环境只对接一个公众号，表里只有 id = 1 一行，在后台「系统管理 → 微信配置」维护（权限 `wechat:config`，默认只给超级管理员），保存后立即生效。AppSecret、Token、EncodingAESKey 以 AES-256-GCM 密文存放（`common.crypto.SecretCipher`，格式 `v1:<Base64>`，加密时以列的用途作附加认证数据），主密钥是环境变量 `SGAA_SECRET_KEY`；页面只显示“已设置”，从不回显。主密钥换了或丢了，已存的密文解不开，页面提示重新填写。
* **回调 `/api/wechat/callback`**：GET 做服务器地址校验，POST 收推送。明文模式的签名不覆盖报文，所以只收 5 分钟内的时间戳，同一 timestamp + nonce 第二次出现时只回 success 不处理；安全模式另核对 msg_signature 并解密，解密后核对 AppID。测试号只支持明文模式，正式服务号一律用安全模式。
* **`wechat_event`**：先落库再返回，保证 5 秒内响应微信；`dedupe_key` 唯一索引去重，普通消息用 `MsgId`，事件用 openid + `CreateTime` + 事件类型。异步处理，保留 90 天。
* **`site_setting`**：每个键存一块 JSON。分会联系人、组织架构、大事记都在这里，数量少、只在品牌页展示；以后分会要有自己的页面和管理员时再拆表。

## 5. 首个后台账号

迁移脚本**不预置任何后台账号**，仓库里不出现密码或密码哈希。启动引导（`system.service.AdminBootstrap`）：`sys_user` 为空时，后端按环境变量 `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD` 创建首个账号，授予 `super_admin`，并设 `must_change_password = 1`，首次登录必须改密；改密前后台只允许访问“当前用户”“修改密码”“退出”三个接口。已有后台账号时这两个变量被忽略。

## 6. 预置数据（V2 起）

* 内置角色 `super_admin`，拥有全部菜单与权限。
* 后台菜单 5 个目录、12 个页面；操作权限 36 个，挂接关系见脚本。V3 在「系统管理」下加了「服务监控」页面和 `monitor:view` 权限；V4 加了「微信配置」页面和 `wechat:config` 权限，V5 在「会员审核」下增加 `member:view-contact`，默认仅授予 `super_admin`，共 14 个页面、39 个权限。
* 默认分类取自原型，管理员可改。
* 站点设置骨架：键齐全、内容为空，上线前由管理员录入真实内容（上线检查清单「数据与内容」）。
* 不预置敏感词和任何演示数据。

## 7. 决定记录

| 日期 | 决定 | 来由 |
| :--- | :--- | :--- |
| 2026-12-05 | 后台权限做成角色 + 菜单 + 操作权限，全部由管理员配置；菜单与权限点由开发登记 | 用户提出角色需细粒度、可扩展；后台将来会加统计等功能，不同角色看到的界面不同 |
| 2026-12-05 | 前台 `member` 与后台 `sys_user` 分表，令牌分开签发 | 用户提出；后台人员不一定是校友，令牌隔离 |
| 2026-12-05 | `sys_user.member_id` 可空；文章保留可编辑的显示作者，另记 `create_user` | 用户确认 |
| 2026-12-05 | 分类建表；文章评论与留言评论合表；取消关注只标记未关注 | 用户确认 |
| 2026-12-05 | 手机号、学号明文存储；备份加密、存储桶私有 | 用户确认，不做字段加密 |
| 2026-12-05 | 每张表带 `create_user`、`create_time`、`update_user`、`update_time` | 用户提出 |
| 2026-12-08 | `member` 增加 `username`、`nickname`、`avatar`；不建 `privacy_consent` 表，同意记录记在会员表 | 用户提出 |
| 2026-12-08 | 防锁死用 `sys_role.builtin`，不设"拥有全部权限"标记；菜单与权限多对多 | 用户确认 |
| 2026-12-08 | 前台显示「昵称 · xx 届」；手机号与邮箱二选一 | 用户确认 |
| 2026-12-08 | 用微信扫码代替短信做找回密码与电脑端登录；邮箱验证码纳入一期（M3 开发，M6 用正式域名验证送达）；短信留到二期 | 用户确认。已同步至 [一期需求](spec/PHASE1_REQUIREMENTS.md) 3.4、3.5 节 |
| 2026-12-08 | 图片引用 `upload_file.id`，富文本图片存 `sgaa-file:` 路径；计数列冗余；`capacity = 0` 不限；报名即确认 | 用户确认 |
| 2026-12-08 | 临时密码通知 72 小时失效且模板消息不带密码；后台人员以关联会员账号在前台发言；下架原因选填；品牌页内容存 JSON | 用户确认 |
| 2026-12-08 | 整库 `utf8mb4_0900_ai_ci`；openid、令牌哈希、文件路径等标识列用 `utf8mb4_bin` 区分大小写 | 用户确认。openid 由大小写字母混合组成，文件路径在 Linux 与 COS 上区分大小写 |
| 2026-12-08 | 后台权限不写进 access JWT，每次请求现查；角色变更立即生效，不再为此作废 refresh token | M1 实现时调整：后台访问量小，现查代价低，免去改角色后强制重新登录 |
| 2026-12-08 | refresh token 重复使用设 30 秒宽限期，超过即作废该账号全部令牌 | M1 实现时补充：同一浏览器多标签页同时刷新会让旧令牌在几秒内重复出现，不应判为盗用 |
| 2026-12-13 | 账号创建之前的通知算已读；后台通知接口放在 `/api/admin/me/**`，只要求登录、按账号权限过滤内容 | M1-6 实现时补充：全站公告与历史后台通知不应让新账号一开始就满屏未读；个人收件箱没有对应的权限点 |
| 2026-12-13 | 临时密码通知的正文在失效时改写数据库，而不只是显示时遮住 | M1-6 实现时补充：数据库与备份里不长期留着临时密码明文 |
| 2026-12-13 | 微信公众号参数（AppID、AppSecret 等）存数据库，在后台由超级管理员维护，改后重启生效 | 用户确认。AppSecret、EncodingAESKey 加密存储（解密密钥放环境变量）、页面只显示“已设置”为实现建议，M1-5 落地时一并确认 |
| 2026-12-14 | 微信参数落地为 `wechat_config` 表（V4）：AppSecret、Token、EncodingAESKey 加密存储，主密钥为环境变量 `SGAA_SECRET_KEY`，页面只显示“已设置”；保存后立即生效，不用重启。正式服务号用安全模式 | 用户确认，取代 2026-12-13 的“改后重启生效”。Token 也加密：它是推送验签的共享密钥，泄露后可伪造扫码事件 |
| 2026-12-14 | 关联微信改为可选：申请认证只需网站账号与资料，微信是登录的旁路（免密 / 扫码登录）和模板消息推送的渠道，可在注册后再关联 | 用户确认，见 [一期需求](spec/PHASE1_REQUIREMENTS.md) 3.4 节 |
| 2026-12-14 | 申请认证时邮箱必填且须验证（6 位验证码），手机号选填、只作联系方式不验证；邮箱验证提前到 M1-5 之前做，开发与测试期用个人邮箱的 SMTP 授权码发信，上线前换单位邮箱或腾讯云邮件推送 | 用户确认。原因：不验证就直接建出账号不合理。取代 2026-12-08 “邮箱验证码 M3 开发”的时间安排，以及“手机号和邮箱至少填一项”的申请规则 |
| 2026-12-14 | 获取邮箱验证码时过安全验证，提交申请时不再要；邮箱是否已被占用在提交时、核对验证码之后才查；验证码有效期、频率限制见 4.1 | 邮箱验证落地时补充：发信是能被滥用的一步，安全验证放在这里；提交时有邮箱验证码挡着，不必再验证一次。只有收到验证码的人才能看到“邮箱已注册”，避免探测 |
| 2026-12-14 | 测试（演示）环境与正式环境完全隔离，只共用代码。测试环境在开发者个人的腾讯云账号下：现有轻量服务器、个人域名与个人备案、微信测试号、个人邮箱，只放虚构数据，会作为演示环境使用一段时间。正式环境由客户单位的账号另行开通：服务器、单位名下的域名与单位备案、公安联网备案、正式服务号、存储桶、公司邮箱；真实校友数据只进正式环境 | 用户确认。依据：单位备案只能接入单位账号（或其法定代表人本人的账号）下的服务器；校友会网站是组织性质并有留言、评论等互动功能，不宜用个人备案；校友个人信息的处理者是校友会，数据应在其名下。正式环境的准备清单见 `deploy/README.md` 第 9 节 |
| 2026-12-14 | 图片最终存 COS，本机与测试用开发者账号下的桶，正式用单位独立桶，`upload_file.path` 为对象键，不加环境前缀 | 用户确认。上传方式、缩略图与读写权限等细节在接入 COS 时确认 |
| 2026-12-17 | 测试期无备案域名时暂存服务器本地，通过 Nginx 提供访问。后续保持相对路径切换到对应 COS 桶 | 用户确认，见 [一期需求](spec/PHASE1_REQUIREMENTS.md) 4.4 节 |
| 2026-12-14 | 后台增加「服务监控」页（V3 脚本登记菜单与 `monitor:view`）：服务器整机信息用 OSHI 读取，后端进程用 JDK 管理接口，MySQL、Redis 当场探测；不引入 Spring Boot Admin | 用户提出，要求用成熟的第三方包。OSHI（MIT）是 Java 读取系统信息的通行做法；Spring Boot Admin 要另起一套界面和登录，与本后台的权限体系接不上，在 2 核 4G 上也多占内存 |
| 2026-12-14 | 字符图形验证码换成弹窗拼图滑块，前台登录、后台登录、获取邮箱验证码统一使用；自建（Java2D 生成背景与拼块），不接第三方验证码服务。拖动结果先换一张 2 分钟有效的一次性凭证，再随登录或发信请求提交；每道题只能交一次 | 用户确认（交互更顺手）。自建不依赖外部服务、不收费、不加载第三方脚本。滑块与字符验证码一样挡不住专门的识图脚本，防刷仍靠接口频率限制与登录失败锁定 |
| 2026-12-18 | 文章阅读去重：会员按 id、游客按标签页随机标识、没有标识按 IP，12 小时内同一读者同一篇只计一次；游客同一 IP 每篇每小时最多计 30 次；Redis 不可用时不计数但照常返回文章 | 第 05 步实现时补充。SPEC 4.3 要求“关闭标签页前同一读者只计一次”，标签页标识正好对应；12 小时上限防止标签页长期不关时永不再计。IP 上限防止脚本清空标识刷量，取 30 是给同一出口 IP 下的多位校友（单位、学校网络）留出余量 |
| 2026-12-18 | 前台点赞、收藏、评论的拒绝统一由后端判定：游客 401，待审核与已驳回 40301，已停用 40302，前端据此弹认证面板或提示联系秘书处 | 第 05 步实现时补充。判定集中在 `member.rule.InteractionAccess`，接口方法只写 `@PreAuthorize("hasAuthority('MEMBER_APPROVED')")`，由 `GlobalExceptionHandler` 按当前身份给出拒绝码（AGENTS.md 第 2 节“权限判定集中在后端一处”） |
