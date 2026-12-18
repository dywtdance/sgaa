#!/bin/bash
# 建库和账号，互不相通。按 .env 里填了哪些密码决定建哪些：
#   sgaa_dev   (SGAA_DEV_DB_PASSWORD)   —— 测试服务器：本机开发通过 SSH 隧道连接，可以随时删库重建
#   sgaa_test  (SGAA_TEST_DB_PASSWORD)  —— 测试服务器：部署在上面的后端连接，给校友会预览
#   sgaa_prod  (SGAA_PROD_DB_PASSWORD)  —— 正式服务器：正式后端连接（deploy/.env.prod.example）
#   sgaa_backup(SGAA_BACKUP_DB_PASSWORD)—— 只读备份账号，可读 sgaa_test / sgaa_prod（deploy/README.md 第 11 节）
# 测试服务器填 dev、test 两个；正式服务器只填 prod 和 backup，不建开发与测试库。至少要填一个库的密码。
# 表结构由后端启动时的 Flyway 自动创建，这里只建空库。
#
# 两种运行方式共用本脚本（deploy/README.md）：
#   方式 A（Docker）：MySQL 官方镜像在首次初始化（数据目录为空）时自动执行，之后不再执行。
#                     要重建：停掉容器，删除 deploy/data/mysql 后重新 up（数据全部丢失）。
#                     已经初始化过的服务器要补建账号时，按方式 B 的命令在容器里再执行一次（第 11.3 节）。
#   方式 B（直接安装）：手动执行一次：
#                     set -a; . deploy/.env; set +a
#                     sudo -E env MYSQL_ROOT_PASSWORD= bash deploy/mysql/init/01-create-databases.sh
#                     MYSQL_ROOT_PASSWORD 为空时，用 root 的本机套接字认证（直接安装时的约定）。
# 脚本可重复执行：库和账号已存在时跳过创建，只补授权。
# 不加 set -e：MySQL 镜像可能以 source 方式执行本脚本，set 选项会带进它的入口脚本

if [ -z "${SGAA_DEV_DB_PASSWORD:-}${SGAA_TEST_DB_PASSWORD:-}${SGAA_PROD_DB_PASSWORD:-}" ]; then
    echo "未设置任何库的密码：测试服务器填 SGAA_DEV_DB_PASSWORD、SGAA_TEST_DB_PASSWORD，正式服务器填 SGAA_PROD_DB_PASSWORD" >&2
    exit 1
fi

if [ -n "${MYSQL_ROOT_PASSWORD:-}" ]; then
    SGAA_MYSQL_ARGS=(-uroot "-p${MYSQL_ROOT_PASSWORD}")
else
    SGAA_MYSQL_ARGS=(-uroot)
fi

sql=""
for name in dev test prod; do
    var="SGAA_$(echo "$name" | tr '[:lower:]' '[:upper:]')_DB_PASSWORD"
    password="${!var:-}"
    [ -n "$password" ] || continue
    echo "建库与账号 sgaa_${name}"
    sql+="
CREATE DATABASE IF NOT EXISTS sgaa_${name} DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'sgaa_${name}'@'%' IDENTIFIED BY '${password}';
GRANT ALL PRIVILEGES ON sgaa_${name}.* TO 'sgaa_${name}'@'%';"
done

# 只读备份账号：只能从本机（容器内或本机套接字）连接，只授 mysqldump --single-transaction 需要的权限；不备份 sgaa_dev
if [ -n "${SGAA_BACKUP_DB_PASSWORD:-}" ]; then
    echo "建只读备份账号 sgaa_backup"
    sql+="
CREATE USER IF NOT EXISTS 'sgaa_backup'@'localhost' IDENTIFIED BY '${SGAA_BACKUP_DB_PASSWORD}';"
    for name in test prod; do
        var="SGAA_$(echo "$name" | tr '[:lower:]' '[:upper:]')_DB_PASSWORD"
        [ -n "${!var:-}" ] || continue
        sql+="
GRANT SELECT, SHOW VIEW, TRIGGER, LOCK TABLES ON sgaa_${name}.* TO 'sgaa_backup'@'localhost';"
    done
fi

mysql "${SGAA_MYSQL_ARGS[@]}" <<EOSQL
${sql}
FLUSH PRIVILEGES;
EOSQL
