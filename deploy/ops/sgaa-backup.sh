#!/usr/bin/env bash
# SGAA 数据库每日备份：mysqldump → gzip → age 加密 → 上传私有 COS 桶（deploy/README.md 第 11 节）。
#
#   用法：sgaa-backup.sh [--config 配置文件] [run | check-retention]
#     run              （默认）做一次备份并上传
#     check-retention  读取桶的生命周期规则，核对备份前缀是否按 SGAA_BACKUP_RETENTION_DAYS 天过期
#   配置文件默认 /etc/sgaa/backup.env，模板 deploy/ops/backup.env.example。
#
# 一份备份是一个对象 sgaa-<库名>-<时间>.tar.age，解密后是：
#   dump.sql.gz  mysqldump（--single-transaction，一致性快照，不锁表）
#   counts.tsv   导出后逐表统计的行数，恢复时用来核对
#   meta.txt     库名、时间、MySQL 版本、dump.sql.gz 的 SHA-256
# 上传用 curl 自带的 AWS SigV4 签名（COS 兼容 S3 接口），不需要另装 COS 工具；密钥从 curl 配置文件读取，不出现在命令行里。
#
# 日志只写时间、大小、耗时和对象键，不写密码、密钥。任何一步失败都以非 0 退出，由 systemd 记为失败（sgaa-backup.service）。
set -euo pipefail
umask 077

config=/etc/sgaa/backup.env
action=run
while [[ $# -gt 0 ]]; do
    case "$1" in
        --config) config="$2"; shift 2 ;;
        run|check-retention) action="$1"; shift ;;
        -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
        *) echo "未知参数：$1" >&2; exit 2 ;;
    esac
done

log() { printf '%s %s\n' "$(date '+%F %T')" "$*"; }
die() { log "失败：$*" >&2; exit 1; }

[[ -r "$config" ]] || die "读不到配置文件 $config"
set -a
# shellcheck disable=SC1090
. "$config"
set +a

: "${SGAA_BACKUP_COS_URL:?配置里缺 SGAA_BACKUP_COS_URL}"
: "${SGAA_BACKUP_COS_REGION:?配置里缺 SGAA_BACKUP_COS_REGION}"
: "${SGAA_BACKUP_COS_CREDENTIALS:?配置里缺 SGAA_BACKUP_COS_CREDENTIALS}"
SGAA_BACKUP_COS_PREFIX="${SGAA_BACKUP_COS_PREFIX:-mysql/}"
SGAA_BACKUP_RETENTION_DAYS="${SGAA_BACKUP_RETENTION_DAYS:-30}"
[[ -r "$SGAA_BACKUP_COS_CREDENTIALS" ]] || die "读不到 COS 密钥文件 $SGAA_BACKUP_COS_CREDENTIALS"

# 带 SigV4 签名的 curl；密钥在 -K 指定的配置文件里
cos_curl() {
    curl --silent --show-error --fail-with-body --retry 3 --retry-delay 5 \
        --aws-sigv4 "aws:amz:${SGAA_BACKUP_COS_REGION}:s3" -K "$SGAA_BACKUP_COS_CREDENTIALS" "$@"
}

check_retention() {
    local xml days
    xml="$(cos_curl "${SGAA_BACKUP_COS_URL}/?lifecycle")" || die "读取桶的生命周期规则失败（子账号需要 GetBucketLifecycle 权限）"
    # Transition 也有 Days。只核对已启用、覆盖整个备份前缀的 Expiration。
    days="$(python3 -c '
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.stdin).getroot()
for node in root.iter():
    node.tag = node.tag.rsplit("}", 1)[-1]
for rule in root.findall("Rule"):
    scope = rule.find("Filter")
    if scope is not None and len(scope) != 1:
        continue
    prefix = (scope if scope is not None else rule).findtext("Prefix")
    expiration = rule.findtext("Expiration/Days")
    if prefix == sys.argv[1] and rule.findtext("Status") == "Enabled" and expiration:
        print(expiration.strip())
' "$SGAA_BACKUP_COS_PREFIX" <<< "$xml")" || die "无法解析生命周期配置，请检查 XML 和 python3"
    if [[ -z "$days" ]]; then
        die "未找到已启用且覆盖整个 ${SGAA_BACKUP_COS_PREFIX} 前缀的过期规则，请按 deploy/README.md 第 11.1 节检查"
    fi
    if [[ "$days" != "$SGAA_BACKUP_RETENTION_DAYS" ]]; then
        die "前缀 ${SGAA_BACKUP_COS_PREFIX} 的过期天数是 ${days}，应为 ${SGAA_BACKUP_RETENTION_DAYS}"
    fi
    log "保留策略正常：前缀 ${SGAA_BACKUP_COS_PREFIX} 的对象 ${days} 天后自动删除"
}

if [[ "$action" == check-retention ]]; then
    check_retention
    exit 0
fi

: "${SGAA_BACKUP_DB:?配置里缺 SGAA_BACKUP_DB}"
: "${SGAA_BACKUP_DB_USER:?配置里缺 SGAA_BACKUP_DB_USER}"
: "${SGAA_BACKUP_DB_PASSWORD:?配置里缺 SGAA_BACKUP_DB_PASSWORD}"
: "${SGAA_BACKUP_AGE_RECIPIENTS:?配置里缺 SGAA_BACKUP_AGE_RECIPIENTS}"
SGAA_BACKUP_DIR="${SGAA_BACKUP_DIR:-/var/backups/sgaa}"
SGAA_BACKUP_LOCAL_KEEP_DAYS="${SGAA_BACKUP_LOCAL_KEEP_DAYS:-7}"
[[ "$SGAA_BACKUP_DB" =~ ^[A-Za-z0-9_]+$ ]] || die "库名只能含字母、数字和下划线"
[[ -r "$SGAA_BACKUP_AGE_RECIPIENTS" ]] || die "读不到 age 公钥文件 $SGAA_BACKUP_AGE_RECIPIENTS"
for tool in age gzip tar sha256sum openssl curl; do
    command -v "$tool" >/dev/null || die "缺少命令 $tool（apt install age 等，见 deploy/README.md 第 11.2 节）"
done

# MySQL 客户端：Docker 方式在容器里执行，直接安装时用本机套接字。密码经 MYSQL_PWD 环境变量传入，不出现在命令行
export MYSQL_PWD="$SGAA_BACKUP_DB_PASSWORD"
mysql_tool() {
    if [[ -n "${SGAA_BACKUP_MYSQL_CONTAINER:-}" ]]; then
        docker exec -i -e MYSQL_PWD "$SGAA_BACKUP_MYSQL_CONTAINER" "$@"
    else
        "$@"
    fi
}
sql() {
    mysql_tool mysql --user="$SGAA_BACKUP_DB_USER" --default-character-set=utf8mb4 -N -B "$SGAA_BACKUP_DB" -e "$1"
}

mkdir -p "$SGAA_BACKUP_DIR"
chmod 700 "$SGAA_BACKUP_DIR"
stamp="$(date +%Y%m%d-%H%M%S)"
name="sgaa-${SGAA_BACKUP_DB}-${stamp}.tar.age"
work="$(mktemp -d "$SGAA_BACKUP_DIR/.work-XXXXXX")"
trap 'rm -rf "$work"' EXIT
t0=$(date +%s)

log "开始备份 db=${SGAA_BACKUP_DB}"

# 1. 导出。--single-transaction 在一个一致性快照里读所有 InnoDB 表，备份期间网站照常读写
mysql_tool mysqldump --user="$SGAA_BACKUP_DB_USER" --single-transaction --quick --hex-blob --triggers \
    --no-tablespaces --set-gtid-purged=OFF --default-character-set=utf8mb4 "$SGAA_BACKUP_DB" \
    | gzip -6 > "$work/dump.sql.gz"
gzip -dc "$work/dump.sql.gz" | tail -n 1 | grep -q '^-- Dump completed' || die "mysqldump 输出不完整（没有 Dump completed 结尾）"
t_dump=$(date +%s)

# 2. 逐表行数（恢复后核对用）。导出后另外统计：备份时段若有写入，个别表可能相差几行，恢复脚本会标出
tables="$(sql "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' ORDER BY table_name")"
[[ -n "$tables" ]] || die "库 ${SGAA_BACKUP_DB} 里没有表"
count_sql=""
while IFS= read -r t; do
    [[ "$t" =~ ^[A-Za-z0-9_]+$ ]] || die "表名含意外字符：$t"
    count_sql+="${count_sql:+ UNION ALL }SELECT '$t', COUNT(*) FROM \`$t\`"
done <<< "$tables"
sql "$count_sql" > "$work/counts.tsv"
table_count=$(wc -l < "$work/counts.tsv")
row_total=$(awk -F'\t' '{s += $2} END {print s + 0}' "$work/counts.tsv")

{
    echo "db=${SGAA_BACKUP_DB}"
    echo "created_at=$(date '+%F %T %z')"
    echo "mysql_version=$(sql 'SELECT VERSION()')"
    echo "dump_sha256=$(sha256sum "$work/dump.sql.gz" | cut -d' ' -f1)"
    echo "tables=${table_count}"
    echo "rows=${row_total}"
} > "$work/meta.txt"

# 3. 打包并用 age 公钥加密；只有离线保存的私钥能解开
tar -C "$work" -cf - dump.sql.gz counts.tsv meta.txt | age -R "$SGAA_BACKUP_AGE_RECIPIENTS" -o "$work/$name"
head -c 21 "$work/$name" | grep -q '^age-encryption.org/v1' || die "加密结果不是 age 格式"
t_enc=$(date +%s)

# 4. 上传。带 Content-MD5，COS 收到的内容与本地不一致时拒绝写入
key="${SGAA_BACKUP_COS_PREFIX}${name}"
md5="$(openssl dgst -md5 -binary "$work/$name" | openssl base64)"
sha="$(sha256sum "$work/$name" | cut -d' ' -f1)"
cos_curl --upload-file "$work/$name" -H "Content-MD5: ${md5}" -H "x-amz-content-sha256: ${sha}" \
    -H "Content-Type: application/octet-stream" -o /dev/null "${SGAA_BACKUP_COS_URL}/${key}" \
    || die "上传 COS 失败 key=${key}"
t_up=$(date +%s)

# 5. 本地留一份密文，删掉超过保留天数的旧文件
mv "$work/$name" "$SGAA_BACKUP_DIR/$name"
find "$SGAA_BACKUP_DIR" -maxdepth 1 -name 'sgaa-*.tar.age' -mtime +"$SGAA_BACKUP_LOCAL_KEEP_DAYS" -print -delete \
    | sed 's/^/删除本地旧备份 /'

size=$(stat -c %s "$SGAA_BACKUP_DIR/$name")
log "备份完成 key=${key} size=${size}B tables=${table_count} rows=${row_total} 导出=$((t_dump - t0))s 加密=$((t_enc - t_dump))s 上传=$((t_up - t_enc))s 合计=$(( $(date +%s) - t0 ))s"
date '+%F %T %z' > "$SGAA_BACKUP_DIR/last-success"
