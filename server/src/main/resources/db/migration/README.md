# 数据库迁移脚本（Flyway）

- 命名：`V<版本号>__<说明>.sql`，例如 `V1__init_schema.sql`、`V2__add_member_unionid.sql`。
- 已经在任何环境执行过的脚本**不要再修改**，改表结构一律新增脚本。
- 表结构以原型仓库 `SPEC.md` 第 7 节数据模型为起点，一期变更见 `PHASE1_REQUIREMENTS.md`；新增或修改字段时同步更新文档（`AGENTS.md` 第 5 节）。
- 字符集统一 `utf8mb4`，时区为北京时间。
- 首批建表脚本在 M0 阶段补齐。
