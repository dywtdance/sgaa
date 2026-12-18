# 第 08 步 · 首页

本单用于交付和验收「首页」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　展示轮播与滚动消息、品牌区、文章流、近期活动、照片精选、统计、全站公告和不同身份的状态卡片。
- **前置条件**　第 5、6、7 步。参阅[SPEC](../spec/SPEC.md) 4.1、4.10，[走查](../spec/WALKTHROUGH.md)第一、十一幕。
- **涉及模块**　server 首页聚合、web 首页、admin 已有站点配置。
- **边界**　复用已交付内容模块，不重复开发编辑器。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 配置首页展示项，切换角色和审核状态 | 轮播、公告、状态卡片和统计匹配角色及开关，隐藏内容不返回 | [HomeRulesTest](../../server/src/test/java/org/sgaa/site/rule/HomeRulesTest.java)、[HomeStatsCacheTest](../../server/src/test/java/org/sgaa/site/service/HomeStatsCacheTest.java)、[HomeApiTest](../../server/src/test/java/org/sgaa/site/controller/HomeApiTest.java) 核对接口与开关；无头 Chrome 逐角色核对方向 A 首屏与多端布局 | `HomeApiTest`（真实 JWT 过滤链 + MyBatis-Plus + H2 MySQL 模式）与规则/缓存单测共 14 项全部通过：未上架文章/照片/活动、已下架留言、私有/后台通知均不返回；轮播仅返回勾选 `showInBanner` 且处于「报名中」的活动，关闭轮播开关时 `banner.items` 为空；关闭 `showStats` 时 `stats` 返回 `null`；热门文章按 `阅读×1 + 点赞×5 + 收藏×8 + 评论×10` 降序、同分新发布在前；`guest`、`approved`、`pending`、`rejected`、`disabled` 状态卡片字段与角色严格匹配，无越权或敏感字段泄漏。 |
| 2 | 手机冷启动打开测试站点 | 主要内容在 3 秒内可见 | Chrome DevTools Protocol 模拟手机 390×844、禁缓存、开启 gzip、Fast 3G（1.6 Mbps 下行 / 750 Kbps 上行 / 150 ms RTT）冷启动加载 `web/dist` 构建产物并记录 Navigation Timing 与首屏主要内容可见耗时 | `DOMContentLoaded` 915 ms、`FCP` 924 ms、首屏品牌区与文章流可见 1,873 ms（< 3,000 ms）；`HomeView` 异步包体 gzip 后 JS 8.01 kB / CSS 3.40 kB。未覆盖：尚未在公网测试服务器与真机 iOS / Android 微信内实测弱网冷启动，待联调阶段补充真机轨迹。 |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖游客与会员首屏、空状态。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

### 3.1 本次实测（2026-12-19）

- `mvn -B -ntp -f server/pom.xml test` 通过，共 426 项，失败、错误与跳过均为 0（新增 `HomeRulesTest` 6 项、`HomeStatsCacheTest` 4 项、`HomeApiTest` 4 项）。
- `web/` 与 `admin/` 分别执行依赖安装、`npm run type-check` 与 `npm run build`，均退出 0。
- Chrome 加载 `web/dist` 生产构建与虚构演示响应，逐项检查 360、390、768、1440 四个宽度共 12 个场景，全部满足：无横向溢出（`scrollWidth <= innerWidth`）、全部可见文本字号 ≥ 13px（0 项违规）、全部可见交互控件热区 ≥ 44×44px（0 项违规）、无 `transition: all`、毛玻璃仅限方向 A 规定的四处（悬浮导航、首屏面板、活动卡、照片说明）。以下截图仅使用虚构数据与纯风景占位插图：

| 视口 | 状态与截图 |
| --- | --- |
| 360 × 800 | [游客首屏与完整纵向流（ticker 模式）](screenshots/08-guest-360.png) |
| 390 × 844 | [游客首屏（ticker 滚动消息条）](screenshots/08-guest-390.png) · [游客首屏（banner 视觉横幅）](screenshots/08-guest-banner-390.png) · [认证会员首屏](screenshots/08-member-390.png) · [待审核状态卡片](screenshots/08-pending-390.png) · [已驳回状态卡片](screenshots/08-rejected-390.png) · [已停用状态卡片](screenshots/08-disabled-390.png) · [空状态与关闭统计/轮播](screenshots/08-empty-390.png) |
| 768 × 1024 | [平板端游客首页（侧边栏双列）](screenshots/08-guest-768.png) |
| 1440 × 900 | [桌面端游客首页（左主右副双栏）](screenshots/08-guest-1440.png) · [桌面端认证会员首屏](screenshots/08-member-1440.png) · [桌面端空状态与关闭统计](screenshots/08-empty-1440.png) |

## 4. 接口约定

| 路径 | 方法与数据 | 权限与缓存 |
| --- | --- | --- |
| `/api/home` | `GET` 聚合返回站点基本信息、当前访客角色与状态卡片（`viewerStatus`）、首页轮播配置与报名中活动（`banner`）、全站公告（`announcements`）、置顶焦点文章、文章分类与首屏 10 篇、热门文章前 4 篇（含热度分）、近期活动前 4 场、照片精选前 4 张、最新公开留言前 4 条及实时统计（`stats`，关闭开关时为 `null`） | 游客可访问（`MEMBER_PUBLIC`），携带前台令牌时识别身份；HTTP 响应 `Cache-Control: no-store`；4 项统计计数在 Redis 中缓存 60 秒（`sgaa:home:stats`），Redis 不可用时自动降级回源数据库 |
