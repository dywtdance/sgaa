# 第 15 步 · 正式部署准备

本单用于交付和验收「正式部署准备」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　配置 HTTPS 443、证书自动续期、HSTS 和 CSP。每日通过 mysqldump 备份，加密上传私有 COS 桶并保留 30 天。准备 prod 环境模板、页脚 ICP 和公安备案号位置及上线手册。
- **前置条件**　第 3 步。参阅[一期需求](../spec/PHASE1_REQUIREMENTS.md)第 4.4、5.1、5.3 节和[部署说明](../../deploy/README.md)第 9–12 节。
- **涉及模块**　部署配置与演练、CI、站点设置与公开页脚接口、会员网站备案位。管理后台页面和历史迁移保持原样。
- **边界**　只做测试演练，不切换正式流量或提交证书。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 在隔离测试机演练 HTTPS 和续期 | 443、证书、HSTS 和 CSP 符合配置，页脚预留两类备案号 | `bash deploy/drill/https-drill.sh`，检查安全头、资源和续期。运行 `AdminSiteSecurityTest`、`SiteSettingRulesTest`，检查游客首页 | [部署演练](https://github.com/dywtdance/sgaa/actions/runs/50318816361/job/155215897567) 33 项通过。Pebble 经 HTTP-01 签发，443 续期后序列号改变，HTTP/2、跳转、HSTS、CSP 和上传资源隔离通过。[后端测试](https://github.com/dywtdance/sgaa/actions/runs/50318816361)覆盖游客读取、地址回退、非法链接拒绝和旧后台提交保留公安字段。 |
| 2 | 执行每日备份并在隔离库恢复 | mysqldump 加密上传私有 COS，保留 30 天，恢复后数据一致 | 依照[手册](../../deploy/README.md)第 11–12 节运行 `backup-drill.sh`，核查权限、保留规则、恢复行数与耗时 | [隔离恢复](https://github.com/dywtdance/sgaa/actions/runs/50318816361/job/155215898302)用 MinIO 私有桶验证 SigV4、age、SHA-256 和 30 天过期配置。匿名下载、上传账号读取、删除和越界写入均返回 403。错误私钥和非隔离目标被拒。源库与恢复库 33 张表、188 行全部一致，中文抽查通过。备份 1 秒，恢复 2 秒，演练共 14 秒。 |

## 3. 截图与交付

- 本地执行 `mvn -B -ntp -f server/pom.xml test`，403 项通过，失败、错误、跳过均为 0。`web/` 和 `admin/` 各自执行 `npm run type-check` 与 `npm run build`，五条命令退出码均为 0。后台构建有既有的分块大小提示。
- Chrome 158 加载 `web/dist` 和部署模板的 CSP，模拟游客与虚构的 `/api/site/footer` 响应。首页滚至底部检查两个链接，字体 13px、热区高 44px、Tab 顺序正确，底栏未遮挡。Vant 内嵌图标加载正常，备用字体路径通过 CSP 检查。

| 截图 | 状态 | 页面宽度 / 视口宽度 | 横向溢出 |
| --- | --- | --- | --- |
| [手机 360 × 800](screenshots/15-footer-360.png) | 双行备案 | 360 / 360 | 0px |
| [手机 390 × 844](screenshots/15-footer-390.png) | 双行备案 | 390 / 390 | 0px |
| [平板 768 × 1024](screenshots/15-footer-768.png) | 同行备案 | 768 / 768 | 0px |
| [桌面 1440 × 900](screenshots/15-footer-1440.png) | 同行备案 | 1440 / 1440 | 0px |

- 补测 320 与 1024 宽无溢出。360 宽下仅有 ICP 时展示一行，空数据或接口失败时页脚隐藏，64 字符公安备案号可换行。
- [HTTPS 与续期](screenshots/15-https.png)、[备份恢复与逐表核对](screenshots/15-backup-restore.png)为以下 CI 任务日志脱敏排版后的截图。
- [CI #27](https://github.com/dywtdance/sgaa/actions/runs/50318816361) 五项通过。证据来自隔离的 GitHub Actions 运行器，演练耗时详见[手册](../../deploy/README.md)第 12.4 节。
- **待补充**　管理后台还没有公安备案输入项。公安链接暂用 `beian.mps.gov.cn` 查询地址，正式备案后按平台下发的代码或链接替换。真实腾讯云 COS 桶的 curl 签名兼容性、实际到期删除及正式机定时执行仍须上线前核验。
- 按[PR 模板](../../.github/pull_request_template.md)逐项附实测结果、截图、CI 链接与未决问题，CI 通过后保留待审，不自动合并。
