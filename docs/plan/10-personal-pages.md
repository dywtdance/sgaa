# 第 10 步 · 个人中心与品牌页、隐私政策页

本单用于交付和验收「个人中心与品牌页、隐私政策页」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　提供我的报名、收藏、留言、资料编辑，以及关于、加入、联系、隐私政策和 404 页面。
- **前置条件**　第 7、9 步。参阅[SPEC](../spec/SPEC.md) 4.8–4.9，[一期需求](../spec/PHASE1_REQUIREMENTS.md) 3.4、3.6。
- **涉及模块**
  - `server/`：新增个人中心接口（`GET /api/me/summary`、`/api/me/registrations`、`/api/me/favorites`、`/api/me/contents`、`GET/PUT /api/me/profile`，均由 `@PreAuthorize("hasAuthority('MEMBER_APPROVED')")` 保护并按当前登录会员隔离）、`MemberProfileRules` 资料编辑与只读字段校验规则、`ArticleQueryService#cardsByIds` 收藏卡片查询，以及公开站点接口（`GET /api/site/brand`、`/api/site/privacy`，登记于 `SecurityConfig.MEMBER_PUBLIC`）。不改动历史 Flyway 迁移脚本。
  - `web/`：完善「我的」主页（三格数据概览、三组入口）、新增个人中心子页（`/me/registrations`、`/me/favorites`、`/me/contents`、`/me/profile`）、品牌页（`/about`、`/join`、`/contact`）、隐私政策页（`/privacy`，未确认正文标示「待补充」）、404 页（`/:pathMatch(.*)*`），并补齐正式页脚品牌与条款入口。
  - `admin/`：沿用第 04 步已有的站点设置与品牌页内容配置，无需新增页面。
- **边界**　不代写正式隐私条款，不做注销，不越界实现第 14 步的合规导出/注销流程。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 访问个人记录并编辑资料 | 只能访问自己的报名、收藏、留言。姓名与毕业年份只读，后端拒绝越权变更 | 运行 `MemberCenterApiTest`、`MemberProfileRulesTest`：交叉使用两名虚构认证会员（林远航 / 苏明月）核对报名、收藏、留言与汇总数据完全隔离；直接向 `PUT /api/me/profile` 提交 `realName`、`gradYear`、`id`、`status` 等只读字段；覆盖游客 401、待审/驳回 40301、停用 40302 | 通过。两名虚构会员记录完全隔离，未上架活动/文章与他人的已下架留言不泄露；提交只读字段返回 HTTP 400 且数据库原值不变；合法编辑仅更新本人昵称/专业/手机/简介。 |
| 2 | 走访品牌链接、隐私政策与无效路径 | 关于、加入、联系和 404 可访问，隐私正文经校友会确认后发布 | 运行 `SitePublicApiTest`、`AdminSiteSecurityTest` 并使用 Chrome 加载 `web/dist` 与虚构演示数据走查第一、六幕：访问 `/about`、`/join`、`/contact`、`/privacy`、`/invalid-page-404` 及 `/me` 各子页 | 通过。品牌页接口随后台站点设置实时同步；默认未确认隐私正文返回 `published=false`，前端明确标示「待补充」；确认发布后经 `FileUrlCodec` 与 `RichTextSanitizer` 清洗输出；404 页提供返回首页与浏览文章入口。 |

## 3. 截图与交付

- **本地构建与测试**：
  - `mvn -B -ntp -f server/pom.xml test`：419 项通过，0 失败、0 错误、0 跳过。
  - `web/`：`npm ci`、`npm run type-check`、`npm run build` 均退出码 0。
  - `admin/`：`npm ci`、`npm run type-check`、`npm run build` 均退出码 0（保留既有的 Element Plus 分块大小提示）。
- **多端响应式审计与截图**（无头 Chrome 加载 `web/dist` 与虚构演示数据，覆盖 360、390、768、1440 宽共 31 组页面×视口检查）：全部页面横向溢出 `0px`、可见交互热区均 `>= 44px`、可见文字字号均 `>= 13px`，无 `transition: all`。

| 截图 | 页面与状态 | 视口 | 横向溢出 | 热区 < 44px / 字号 < 13px |
| --- | --- | --- | --- | --- |
| [个人中心 390](screenshots/10-me-390.png) | 已认证虚构会员「远航」，身份区 + 三格概览 + 分组入口 | 390 × 844 | 0px | 0 / 0 |
| [资料编辑 360](screenshots/10-profile-360.png) | 姓名/毕业年份/邮箱只读提示 + 可编辑资料表单 | 360 × 800 | 0px | 0 / 0 |
| [资料编辑 1440](screenshots/10-profile-1440.png) | 资料编辑桌面居中表单布局 | 1440 × 900 | 0px | 0 / 0 |
| [我的报名 390](screenshots/10-registrations-390.png) | 报名中（可取消）与已结束已签到活动列表 | 390 × 844 | 0px | 0 / 0 |
| [我的收藏 390](screenshots/10-favorites-390.png) | 站内富文本与公众号文章收藏卡片及取消收藏 | 390 × 844 | 0px | 0 / 0 |
| [我的留言与评论 390](screenshots/10-contents-390.png) | 公开中与已下架（含原因）记录及跳转入口 | 390 × 844 | 0px | 0 / 0 |
| [关于我们 390](screenshots/10-about-390.png) | 口号、简介、使命、组织架构与大事记 | 390 × 844 | 0px | 0 / 0 |
| [加入我们 768](screenshots/10-join-768.png) | 预计审核时长、认证条件、双列步骤与会员权益 | 768 × 1024 | 0px | 0 / 0 |
| [联系我们 1440](screenshots/10-contact-1440.png) | 秘书处邮箱、示例二维码与双列分会联系人 | 1440 × 900 | 0px | 0 / 0 |
| [隐私政策 390](screenshots/10-privacy-390.png) | 未确认正文「待补充」状态与秘书处联系方式 | 390 × 844 | 0px | 0 / 0 |
| [404 手机 360](screenshots/10-not-found-360.png) | 无效路径错误态与返回首页/浏览文章入口 | 360 × 800 | 0px | 0 / 0 |
| [404 桌面 1440](screenshots/10-not-found-1440.png) | 桌面端 404 卡片布局与常用入口 | 1440 × 900 | 0px | 0 / 0 |

- **未决事项**：正式隐私政策正文仍待校友会确认后由后台发布（`PHASE1_REQUIREMENTS.md` 待确认 8）；个人信息导出、账号注销与后台查看留痕留待第 14 步实现。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。
