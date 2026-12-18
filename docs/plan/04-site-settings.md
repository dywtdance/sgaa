# 第 04 步 · 后台内容基础：分类、站点设置

本单用于交付和验收「后台内容基础：分类、站点设置」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　管理分类、站名、口号、首页轮播和品牌页内容。
- **前置条件**　第 3 步。参阅[SPEC](../spec/SPEC.md) 4.9、4.12，[走查](../spec/WALKTHROUGH.md)第十一幕。
- **涉及模块**　server 分类与站点模块、admin 分类和站点设置。
- **边界**　不实现前台首页或品牌页。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 新增分类并保存站名、口号、轮播及品牌内容 | 刷新可读回修改，操作有日志 | 依次保存、刷新并核对日志和排序 | `CategoryRulesTest`、`SiteSettingRulesTest`、`AdminCategoryAndSiteSettingTest`、`AdminSiteSecurityTest` 通过（H2 MySQL 模式加载真实 V1 建表与 V2 种子数据）：新建/编辑/停用分类按固定板块与 `sort ASC, id ASC` 排序、同板块重名冲突返回 409；保存 `site.profile`、`home.banner`、`brand.about`、`brand.join`、`brand.contact`、`site.icp` 后重新查询完整读回并解析 `upload_file` 预览地址；全部写操作均落库 `sys_operation_log` |
| 2 | 只读角色直接请求写接口 | 方法有 @PreAuthorize，越权请求被拒绝，原值保留 | 以有权和无权账号执行同一操作，跑接口权限测试 | `AdminEndpointSecurityTest` 与 `AdminSiteSecurityTest` 通过：全部 `/api/admin/categories/**` 与 `/api/admin/site-settings/**` 接口均声明 `@PreAuthorize`；仅持 `category:view` 或 `site:view` 的只读角色请求各写接口均返回 403 且数据库原值不变、无新增操作日志；`site:setting` 与 `banner:manage` 权限边界相互独立 |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖分类编辑与站点设置。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

使用虚构数据在无头 Chrome + 模拟 `/api/admin/*` 响应下检查 360、390、768、1440 宽，均无页面横向溢出：

- 分类管理与编辑：[360 列表](screenshots/04-categories-360.png)、[390 编辑弹窗](screenshots/04-categories-edit-390.png)、[768 列表](screenshots/04-categories-768.png)、[1440 编辑弹窗](screenshots/04-categories-edit-1440.png)
- 站点设置（基本信息、首页轮播与品牌页）：[360 基本信息](screenshots/04-site-profile-360.png)、[390 基本信息](screenshots/04-site-profile-390.png)、[768 首页轮播](screenshots/04-site-banner-768.png)、[1440 基本信息](screenshots/04-site-profile-1440.png)、[1440 首页轮播](screenshots/04-site-banner-1440.png)、[1440 关于我们](screenshots/04-site-about-1440.png)
