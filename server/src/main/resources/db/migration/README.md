# 数据库迁移脚本（Flyway）

- 命名：`V<版本号>__<说明>.sql`，例如 `V1__init_schema.sql`、`V2__add_member_unionid.sql`。
- 已经在任何环境执行过的脚本**不要再修改**，改表结构一律新增脚本。
- 新增或修改字段时同步更新 `docs/database.md`（`AGENTS.md` 第 5 节）。
- 字符集统一 `utf8mb4`，时区为北京时间。
- 现有脚本：`V1__init_schema.sql`（一期 31 张表）、`V2__seed_base_data.sql`（内置角色、后台菜单与权限、默认分类、站点设置骨架）、`V3__add_server_monitor.sql`（「服务监控」菜单与 `monitor:view` 权限）、`V4__add_wechat_config.sql`（`wechat_config` 表、「微信配置」菜单与 `wechat:config` 权限）、`V5__member_contact_permission.sql`（查看会员完整信息的独立权限）。设计说明见 `docs/database.md`。
- 新增后台菜单或操作权限时，在新脚本里登记，并同时授予内置角色 `super_admin`。
- 迁移脚本里不得出现任何账号密码或密码哈希；首个后台账号由后端启动时按环境变量创建（`docs/database.md` 第 5 节）。
