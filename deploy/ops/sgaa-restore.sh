#!/usr/bin/env bash
# 把一份加密备份恢复到隔离库，并逐表核对行数（deploy/README.md 第 11.5、12 节）。只用于演练和取回数据，不覆盖正在使用的库。
#
#   用法：sgaa-restore.sh --identity <age 私钥文件> (--file <备份文件> | --cos-key <对象键>)
#                         [--target-db <库名>] [--config <配置文件>] [--replace] [--drop-after]
#
#   --identity    age 私钥（离线保存的那一份），只在恢复时临时拷到操作的机器上，用完删除
#   --file        本地的 .tar.age 文件
#   --cos-key     直接从 COS 下载，例如 mysql/sgaa-sgaa_prod-20261218-033000.tar.age；
#                 用 SGAA_RESTORE_COS_CREDENTIALS 指向的有下载权限的密钥（不是服务器上那份只能上传的）
#   --target-db   恢复到的库，名字必须带 restore 或 drill，且不能等于 SGAA_BACKUP_DB。默认 <源库>_restore
#   --replace     目标库已存在时先删掉再建（默认拒绝）
#   --drop-after  核对完删除目标库（演练用）
#   --config      默认 /etc/sgaa/backup.env；只用到其中的 MySQL 容器名、源库名和 COS 地址
#
# 连接 MySQL：Docker 方式在容器里以 root 执行（用容器自带的 MYSQL_ROOT_PASSWORD），直接安装时用 root 的本机套接字；
# 也可以用 SGAA_RESTORE_DB_USER / SGAA_RESTORE_DB_PASSWORD 指定一个有建库权限的账号。
# 退出码：0 全部一致；1 出错或有表行数不一致。
set -euo pipefail
umask 077

config=/etc/sgaa/backup.env
identity="" file="" cos_key="" target="" replace=false drop_after=false
while [[ $# -gt 0 ]]; do
    case "$1" in
        --identity) identity="$2"; shift 2 ;;
        --file) file="$2"; shift 2 ;;
        --cos-key) cos_key="$2"; shift 2 ;;
        --target-db) target="$2"; shift 2 ;;
        --config) config="$2"; shift 2 ;;
        --replace) replace=true; shift ;;
        --drop-after) drop_after=true; shift ;;
        -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
        *) echo "未知参数：$1" >&2; exit 2 ;;
    esac
done

log() { printf '%s %s\n' "$(date '+%F %T')" "$*"; }
die() { log "失败：$*" >&2; exit 1; }

if [[ -r "$config" ]]; then
    set -a
    # shellcheck disable=SC1090
    . "$config"
    set +a
fi
[[ -n "$identity" && -r "$identity" ]] || die "需要 --identity <age 私钥文件>"
[[ -n "$file" || -n "$cos_key" ]] || die "需要 --file 或 --cos-key"
for tool in age gzip tar sha256sum; do
    command -v "$tool" >/dev/null || die "缺少命令 $tool"
done

source_db="${SGAA_BACKUP_DB:-}"
target="${target:-${source_db:-sgaa}_restore}"
# 防止误恢复到正在使用的库：名字必须带 restore / drill，且不等于源库
[[ "$target" =~ ^[A-Za-z0-9_]+$ ]] || die "目标库名只能含字母、数字和下划线"
[[ "$target" =~ (restore|drill) ]] || die "目标库名必须带 restore 或 drill（当前 ${target}），本脚本只恢复到隔离库"
[[ -z "$source_db" || "$target" != "$source_db" ]] || die "目标库不能是源库 ${source_db}"

mysql_admin() {
    local container="${SGAA_BACKUP_MYSQL_CONTAINER:-}"
    if [[ -n "${SGAA_RESTORE_DB_PASSWORD:-}" ]]; then
        export MYSQL_PWD="$SGAA_RESTORE_DB_PASSWORD"
        if [[ -n "$container" ]]; then
            docker exec -i -e MYSQL_PWD "$container" mysql --user="${SGAA_RESTORE_DB_USER:-root}" "$@"
        else
            mysql --user="${SGAA_RESTORE_DB_USER:-root}" "$@"
        fi
    elif [[ -n "$container" ]]; then
        # shellcheck disable=SC2016
        docker exec -i "$container" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --user=root "$@"' sh "$@"
    else
        mysql --user=root "$@"
    fi
}
# -e 查询不能把循环正在读取的 counts.tsv 送进 docker exec -i。只有导入 SQL 时需要 stdin。
sql() { mysql_admin --default-character-set=utf8mb4 -N -B "$@" </dev/null; }

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
t0=$(date +%s)

# 1. 取得备份文件
if [[ -n "$cos_key" ]]; then
    creds="${SGAA_RESTORE_COS_CREDENTIALS:-${SGAA_BACKUP_COS_CREDENTIALS:-}}"
    : "${SGAA_BACKUP_COS_URL:?配置里缺 SGAA_BACKUP_COS_URL}"
    : "${SGAA_BACKUP_COS_REGION:?配置里缺 SGAA_BACKUP_COS_REGION}"
    [[ -r "$creds" ]] || die "读不到下载用的 COS 密钥文件（SGAA_RESTORE_COS_CREDENTIALS）"
    [[ "$cos_key" =~ ^[A-Za-z0-9/_.-]+\.tar\.age$ ]] || die "对象键格式不对：$cos_key"
    log "从 COS 下载 key=${cos_key}"
    curl --silent --show-error --fail --retry 3 --aws-sigv4 "aws:amz:${SGAA_BACKUP_COS_REGION}:s3" -K "$creds" \
        -o "$work/backup.tar.age" "${SGAA_BACKUP_COS_URL}/${cos_key}" || die "下载失败"
    file="$work/backup.tar.age"
fi
[[ -r "$file" ]] || die "读不到备份文件 $file"
t_get=$(date +%s)

# 2. 解密、解包、校验
age -d -i "$identity" "$file" | tar -x -C "$work" || die "解密失败：私钥不对，或文件不完整"
for f in dump.sql.gz counts.tsv meta.txt; do
    [[ -s "$work/$f" ]] || die "备份里缺少 $f"
done
expected_sha="$(sed -n 's/^dump_sha256=//p' "$work/meta.txt")"
actual_sha="$(sha256sum "$work/dump.sql.gz" | cut -d' ' -f1)"
[[ "$expected_sha" == "$actual_sha" ]] || die "dump.sql.gz 校验和不一致"
log "解密与校验通过：$(tr '\n' ' ' < "$work/meta.txt")"
t_dec=$(date +%s)

# 3. 建隔离库并导入
exists="$(sql -e "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = '${target}'")"
if [[ "$exists" != 0 ]]; then
    $replace || die "库 ${target} 已存在；确认可以删除后加 --replace"
    log "删除已存在的隔离库 ${target}"
    sql -e "DROP DATABASE \`${target}\`"
fi
sql -e "CREATE DATABASE \`${target}\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
log "导入到隔离库 ${target}"
gzip -dc "$work/dump.sql.gz" | mysql_admin --default-character-set=utf8mb4 "$target" || die "导入失败"
t_imp=$(date +%s)

# 4. 逐表核对行数
mismatch=0
checked=0
printf '%-36s %10s %10s  %s\n' "表" "备份时" "恢复后" "结果"
while IFS=$'\t' read -r table expected; do
    [[ "$table" =~ ^[A-Za-z0-9_]+$ ]] || die "counts.tsv 里有意外的表名"
    actual="$(sql -e "SELECT COUNT(*) FROM \`${target}\`.\`${table}\`" 2>/dev/null || echo "缺表")"
    if [[ "$actual" == "$expected" ]]; then
        result="一致"
    else
        result="不一致"
        mismatch=$((mismatch + 1))
    fi
    printf '%-36s %10s %10s  %s\n' "$table" "$expected" "$actual" "$result"
    checked=$((checked + 1))
done < "$work/counts.tsv"
restored_tables="$(sql -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '${target}' AND table_type = 'BASE TABLE'")"
expected_tables=$(wc -l < "$work/counts.tsv")
[[ "$checked" -gt 0 && "$checked" == "$expected_tables" ]] || die "核对不完整：应查 ${expected_tables} 张表，实查 ${checked} 张"
[[ "$restored_tables" == "$expected_tables" ]] || { log "表数量不一致：备份 ${expected_tables}，恢复后 ${restored_tables}"; mismatch=$((mismatch + 1)); }

if $drop_after; then
    sql -e "DROP DATABASE \`${target}\`"
    log "已删除隔离库 ${target}"
fi

log "恢复耗时：取文件=$((t_get - t0))s 解密校验=$((t_dec - t_get))s 导入=$((t_imp - t_dec))s 合计=$(( $(date +%s) - t0 ))s"
if (( mismatch > 0 )); then
    log "有 ${mismatch} 处不一致。备份时段若有写入，个别表相差几行属正常，请结合 meta.txt 的时间判断" >&2
    exit 1
fi
log "全部 ${expected_tables} 张表行数一致"
