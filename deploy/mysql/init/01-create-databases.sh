#!/bin/bash
# 建两个库、两个账号，互不相通：
#   sgaa_dev  —— 本机开发通过 SSH 隧道连接，可以随时删库重建
#   sgaa_test —— 部署在测试服务器上的后端连接，给校友会预览
# 表结构由后端启动时的 Flyway 自动创建，这里只建空库。
#
# 两种运行方式共用本脚本（deploy/README.md）：
#   方式 A（Docker）：MySQL 官方镜像在首次初始化（数据目录为空）时自动执行，之后不再执行。
#                     要重建：停掉容器，删除 deploy/data/mysql 后重新 up（数据全部丢失）。
#   方式 B（直接安装）：手动执行一次：
#                     set -a; . deploy/.env; set +a
#                     sudo -E env MYSQL_ROOT_PASSWORD= bash deploy/mysql/init/01-create-databases.sh
#                     MYSQL_ROOT_PASSWORD 为空时，用 root 的本机套接字认证（直接安装时的约定）。
# 脚本可重复执行：库和账号已存在时跳过创建，只补授权。

: "${SGAA_DEV_DB_PASSWORD:?未设置 SGAA_DEV_DB_PASSWORD}"
: "${SGAA_TEST_DB_PASSWORD:?未设置 SGAA_TEST_DB_PASSWORD}"

if [ -n "${MYSQL_ROOT_PASSWORD:-}" ]; then
    SGAA_MYSQL_ARGS=(-uroot "-p${MYSQL_ROOT_PASSWORD}")
else
    SGAA_MYSQL_ARGS=(-uroot)
fi

mysql "${SGAA_MYSQL_ARGS[@]}" <<EOSQL
CREATE DATABASE IF NOT EXISTS sgaa_dev  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS sgaa_test DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'sgaa_dev'@'%'  IDENTIFIED BY '${SGAA_DEV_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'sgaa_test'@'%' IDENTIFIED BY '${SGAA_TEST_DB_PASSWORD}';

GRANT ALL PRIVILEGES ON sgaa_dev.*  TO 'sgaa_dev'@'%';
GRANT ALL PRIVILEGES ON sgaa_test.* TO 'sgaa_test'@'%';
FLUSH PRIVILEGES;
EOSQL
