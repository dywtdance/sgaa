# 第 07 步 · 活动

本单用于交付和验收「活动」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　提供活动列表、详情、状态判定、底部报名按钮与取消报名。通过数据库条件更新扣减名额。后台支持活动编辑、报名名单、签到和 CSV 导出。
- **前置条件**　第 2、3、4 步。参阅[SPEC](../spec/SPEC.md) 2.3、4.4、4.12，[走查](../spec/WALKTHROUGH.md)第七幕。
- **涉及模块**　server 活动与报名、web 活动列表及详情、admin 活动管理。
- **边界**　不做个人中心报名列表。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 多人同时争抢最后名额，再取消 | 不超员，取消恢复名额，截止状态正确 | [EventApiTest](../../server/src/test/java/org/sgaa/event/controller/EventApiTest.java) 多线程、独立连接、真实事务与 V1 表 | 3 席先报 2 人，12 个线程争 1 席，1 成功、11 冲突。取消原单后有效人数与计数均为 1，重报后均为 3。满额、余量不足、手动截止、超时、结束和计数为零时的取消均被拒绝。 |
| 2 | 游客或未认证会员直接报名或取消 | 后端拒绝，页面引导认证 | 同一接口测试走 JWT 过滤链、方法权限及数据库，Chrome 分身份点击报名 | 游客 401，待审和驳回 40301，停用 40302。未增加报名与通知。游客可申请认证，待审可查看进度，驳回可重提，停用提示联系秘书处。认证会员可报名与取消。下架活动从列表消失，详情与认证会员写请求均为 404。 |
| 3 | 后台签到和导出 | 权限生效，名单与签到一致，导出有留痕 | 走查第七幕，核对下载文件、[CsvWriterTest](../../server/src/test/java/org/sgaa/common/csv/CsvWriterTest.java) 和操作日志 | 整笔 2 人签到后从 1/6 变为 3/6，下载 CSV 核对签到结果，撤销后恢复 1/6。重复签到、已取消报名签到均被拒绝。签到与取消并发仅一方成功。编辑、发布、下架、签到、撤销及导出留痕。越权 403 不改数据、不写成功日志。 |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖报名底栏、满额状态与签到页。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

### 3.1 本次实测

- `mvn -B -ntp -f server/pom.xml test` 通过，410 项，失败、错误和跳过均为 0。活动接口测试 9 项，使用 H2 的 MySQL 模式。CSV 用例验证 BOM、CRLF、逗号、双引号、字段内换行和以 `=`、`+`、`-`、`@`、Tab、CR、LF 开头的单元格。
- `web/` 和 `admin/` 各自执行 `npm run type-check`、`npm run build` 均退出 0。后台 Vite 对公共入口给出大于 500 kB 的提示。
- Chrome 加载构建产物，身份与通知角标使用虚构响应，活动请求接本机 Spring MockMvc 与 H2。覆盖错误手机号、人数 8、报名 2 人、取消、往期回顾、编辑保存、签到、撤销、CSV 下载和只读权限。通过文件内容核对中文与签到列，未实测 Excel 客户端或微信真机。
- 各视口均检查活动列表、详情、满额、后台列表、编辑抽屉和签到抽屉，文档与内容区均未横向溢出。以下截图仅使用虚构数据。

| 视口 | 操作与截图 |
| --- | --- |
| 360 × 800 | [打开满额活动，报名按钮禁用](screenshots/07-full-360.png) |
| 390 × 844 | [活动列表](screenshots/07-list-390.png) · [剩余 4 席的报名底栏](screenshots/07-detail-390.png) · [报名 2 人后的凭证与取消入口](screenshots/07-registered-390.png) · [手机签到](screenshots/07-roster-390.png) |
| 768 × 1024 | [平板查看报名名单](screenshots/07-roster-768.png) |
| 1440 × 900 | [双列活动列表](screenshots/07-list-1440.png) · [后台活动管理](screenshots/07-admin-1440.png) · [签到后核对人数](screenshots/07-check-in-1440.png) |

## 4. 接口约定

路径均以 `/api` 开头。活动进度 `started` 由开始时间决定，未开始的活动可提前报名。报名状态 `phase` 见 SPEC 4.4，编码见 `EventPhase`。时间按北京时间传输。并发与重报见 [数据库设计 4.4](../database.md)。

| 路径 | 方法与数据 | 权限 |
| --- | --- | --- |
| `/events` | GET 分页，`filter=all/open/closed/past/mine`，closed 合并满额与截止，mine 只匹配当前认证会员的有效报名 | 公开，仅返回上架活动 |
| `/events/{id}` | GET 活动、纯文本详情、上架回顾与本人有效报名凭证 | 公开，下架返回 404 |
| `/events/{id}/registration` | POST 提交 `name/phone/attendees/remark`，DELETE 取消本人未签到、未结束的报名。余量不足返回 40901，其他状态冲突返回 40900 | MEMBER_APPROVED |
| `/admin/events`、`/{id}`、`/categories`（后两项相对活动管理根路径） | GET 分页（keyword、status）、编辑详情、活动分类 | event:view |
| `/admin/events`、`/admin/events/{id}`、`/admin/events/options` | POST 新建下架草稿、PUT 编辑（含封面、首页开关与回顾关联）、GET 搜索可关联的已上架照片与文章 | event:edit |
| `/admin/events/{id}/status` | PUT 设置 `status=published/closed/unpublished` | event:publish |
| `/admin/events/{id}/registrations`、其下 `/{registrationId}/check-in` | GET 有效名单、PUT 指定目标 `checkedIn`，重复操作返回 409。签到人数按整笔累加 | event:registration |
| `/admin/events/{id}/export` | GET 下载有效名单 CSV，含 UTF-8 BOM | event:export |

全站轮播配置复用第 04 步 `banner:manage`，首页展示由第 08 步接入。操作日志仅记操作对象、状态或数量，不写报名人的联系方式或备注。
