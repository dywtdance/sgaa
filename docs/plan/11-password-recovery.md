# 第 11 步 · 找回密码（邮箱验证码）

本单用于交付和验收「找回密码（邮箱验证码）」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　从登录页通过邮箱验证码找回密码。
- **前置条件**　第 1 步。参阅[一期需求](../spec/PHASE1_REQUIREMENTS.md) 3.4，[数据库设计](../database.md) 4.1、4.3。
- **涉及模块**　web 登录与找回密码、server 认证及邮件服务。
- **边界**　不改后台人工重置、不接短信。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 验证邮箱后重置并尝试复用验证码 | 验证码一次有效，超时、重复和超频请求被拒绝 | 模拟时间和并发提交，检查限流 | `EmailCodeStoreTest`、`EmailCodeServiceTest`、`MemberPasswordResetTest`、`MemberAuthControllerTest` 通过：验证 Redis Lua `CHECK_AND_DELETE` 原子核销、10 分钟过期、5 次输错作废、重发覆盖、8 线程并发提交与并发发信仅 1 次成功、跨用途（`BIND`/`RESET_PASSWORD`）隔离、未注册/未验证邮箱统一响应，以及发送（60 秒/邮箱 24h 10 次/IP 1h 20 次）与提交（邮箱 15m 10 次/IP 15m 30 次）限流 |
| 2 | 两台设备登录后重置 | 旧密码与全部旧 refresh token 失效，新密码可登录 | 分别刷新两台设备并验证新密码 | `MemberPasswordResetTest`、`MemberAuthControllerTest`、`MailServiceTest` 通过：设备 A（含 30 秒宽限期内旧令牌与当前令牌）和设备 B 令牌均以 `password_reset` 作废并清除当前浏览器 `sgaa_rt` Cookie；其他会员与后台令牌不受影响；旧密码登录失败、新密码可用登录名或邮箱登录；同时清理临时密码及站内信与登录失败锁定计数 |

## 3. 截图与交付

- 按 [README 验证命令](../../README.md#验证) 跑 `mvn -f server/pom.xml test`，两端分别执行 `npm run type-check` 和 `npm run build`。
- 截图覆盖找回密码、限流提示和成功态。注明视口、状态和操作，只用虚构数据。检查手机 360、390，平板 768 和桌面 1440 宽的布局。
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。

使用虚构数据（`alumni.demo@example.invalid`）在无头 Chrome + 模拟 `/api/auth/*` 响应下检查 320、360、390、768、1440 宽，均无横向溢出（`scrollWidth == innerWidth`）、无小于 13px 的可见正文/UI 字号、交互控件热区均不小于 44 × 44px：

- 登录页入口：[390](screenshots/11-login-390.png)
- 找回密码（已发送验证码态）：[360](screenshots/11-reset-form-360.png)、[390](screenshots/11-reset-form-390.png)、[768](screenshots/11-reset-form-768.png)、[1440](screenshots/11-reset-form-1440.png)
- 限流提示态（HTTP 429 冷却提示）：[360](screenshots/11-reset-ratelimit-360.png)、[390](screenshots/11-reset-ratelimit-390.png)、[768](screenshots/11-reset-ratelimit-768.png)、[1440](screenshots/11-reset-ratelimit-1440.png)
- 重置成功态：[360](screenshots/11-reset-success-360.png)、[390](screenshots/11-reset-success-390.png)、[768](screenshots/11-reset-success-768.png)、[1440](screenshots/11-reset-success-1440.png)
