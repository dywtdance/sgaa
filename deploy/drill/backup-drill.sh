#!/usr/bin/env bash
# 每日备份与隔离库恢复演练（第 15 步验收 2）。按 deploy/README.md 第 11、12 节的真实脚本走一遍：
# 只读账号 mysqldump → age 加密 → 上传私有桶 → 核对 30 天保留规则 → 用离线私钥下载、解密 → 恢复到隔离库 → 逐表核对行数。
# 对象存储用 MinIO 验证 S3 SigV4 请求，真实 COS 兼容性另验。仅在隔离的演练机运行。
#
#   用法：DRILL_MYSQL_CONTAINER=<容器名> [DRILL_SOURCE_DB=sgaa_dev] deploy/drill/backup-drill.sh
#   前提：容器里是已经由 Flyway 建好表、有数据的 MySQL 8.4，环境变量里有 MYSQL_ROOT_PASSWORD（CI 的 dev-stack 任务正是如此）
#   需要：docker、age、curl、openssl；占用本机 9000 端口
#   报告：$DRILL_REPORT（默认 drill-backup.md），CI 里追加到任务摘要
#
# 全部数据是 Flyway 预置数据与 deploy/dev/demo.sql 的虚构演示数据；密码、密钥都在临时目录里随机生成，演练结束即删除。
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
container="${DRILL_MYSQL_CONTAINER:?设置 DRILL_MYSQL_CONTAINER 为 MySQL 容器名}"
source_db="${DRILL_SOURCE_DB:-sgaa_dev}"
[[ "$source_db" == sgaa_dev ]] || { echo '演练只允许使用 sgaa_dev' >&2; exit 2; }
suffix="$(openssl rand -hex 5)"
target_db="${source_db}_restore_drill_${suffix}"
backup_user="sgaa_backup_${suffix}"
# Docker Hub 原仓库已不可拉取。演练固定 linux/amd64 镜像摘要，来源见 deploy/README.md 第 12 节。
minio_image="${MINIO_IMAGE:-ghcr.io/projekt-manager-org/minio@sha256:a1a8bd4ac40ad7881a245bab97323e18f971e4d4cba2c2007ec1bedd21cbaba2}"
mc_image="${MC_IMAGE:-ghcr.io/projekt-manager-org/mc@sha256:eb4ea9884b77704230e2423e9004d2fa738dc272876b9cc41a297d29443b8780}"
bucket=sgaa-backup-drill
report="${DRILL_REPORT:-$PWD/drill-backup.md}"
work="$(mktemp -d)"
minio_name="sgaa-drill-minio-${suffix}"
failures=0
t_start=$(date +%s)

cleanup() {
    docker rm -f "$minio_name" >/dev/null 2>&1 || true
    root_sql "DROP DATABASE IF EXISTS \`${target_db}\`; DROP USER IF EXISTS '${backup_user}'@'localhost';" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT

: > "$report"
out() { printf '%s\n' "$*" | tee -a "$report"; }
pass() { out "| ✅ | $* |"; }
fail() { out "| ❌ | $* |"; failures=$((failures + 1)); }
check() { local name="$1"; shift; if "$@" >/dev/null 2>&1; then pass "$name"; else fail "$name"; fi; }
rand() { openssl rand -hex 16; }
# shellcheck disable=SC2016
root_sql() { docker exec "$container" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N -B --default-character-set=utf8mb4 -e "$1"' sh "$1"; }
mkdir "$work/mc"
mc() { docker run --rm --network host --user "$(id -u):$(id -g)" -e HOME=/work -v "$work/mc:/work" "$mc_image" --config-dir /work/.mc "$@"; }

for tool in docker age age-keygen curl openssl python3; do command -v "$tool" >/dev/null || { echo "缺少 $tool" >&2; exit 1; }; done

out "## 每日备份与隔离库恢复演练"
out ""
out "MySQL 8.4（源库 \`$source_db\`），对象存储用 MinIO 模拟私有 COS 桶，加密工具 age $(age --version)。"
out ""
out "| 结果 | 检查项 |"
out "| --- | --- |"

# ---- 1. 私有桶、30 天生命周期、两把权限不同的密钥 ----
minio_user="drill$(rand | cut -c1-8)"; minio_pass="$(rand)"
docker run -d --name "$minio_name" -p 127.0.0.1:9000:9000 -e MINIO_ROOT_USER="$minio_user" -e MINIO_ROOT_PASSWORD="$minio_pass" \
    "$minio_image" server /data >/dev/null
for _ in $(seq 1 30); do curl -sf --max-time 1 http://127.0.0.1:9000/minio/health/live && break; sleep 1; done
put_key="put$(rand | cut -c1-8)"; put_secret="$(rand)"
cat > "$work/mc/put-only.json" <<JSON
{"Version":"2012-10-17","Statement":[
 {"Effect":"Allow","Action":["s3:PutObject"],"Resource":["arn:aws:s3:::${bucket}/mysql/*"]},
 {"Effect":"Allow","Action":["s3:GetLifecycleConfiguration"],"Resource":["arn:aws:s3:::${bucket}"]}]}
JSON
mc alias set drill http://127.0.0.1:9000 "$minio_user" "$minio_pass" >/dev/null
mc mb "drill/$bucket" >/dev/null
mc ilm rule add --expire-days 30 --prefix "mysql/" "drill/$bucket" >/dev/null
mc admin user add drill "$put_key" "$put_secret" >/dev/null
mc admin policy create drill sgaa-backup-put /work/put-only.json >/dev/null
mc admin policy attach drill sgaa-backup-put --user "$put_key" >/dev/null
pass "私有桶 \`$bucket\`：生命周期规则 mysql/ 前缀 30 天过期；备份密钥只允许 PutObject 与读取生命周期"

printf 'user = "%s:%s"\n' "$put_key" "$put_secret" > "$work/backup-cos.curlrc"
printf 'user = "%s:%s"\n' "$minio_user" "$minio_pass" > "$work/restore-cos.curlrc"
chmod 600 "$work"/*.curlrc

# ---- 2. 只读备份账号、age 密钥对、备份配置 ----
backup_db_pass="$(rand)"
root_sql "CREATE USER '${backup_user}'@'localhost' IDENTIFIED BY '${backup_db_pass}';
GRANT SELECT, SHOW VIEW, TRIGGER, LOCK TABLES ON \`${source_db}\`.* TO '${backup_user}'@'localhost';"
age-keygen -o "$work/backup-identity.txt" 2>/dev/null
age-keygen -y "$work/backup-identity.txt" > "$work/backup-recipients.txt"
cat > "$work/backup.env" <<ENV
SGAA_BACKUP_DB=${source_db}
SGAA_BACKUP_DB_USER=${backup_user}
SGAA_BACKUP_DB_PASSWORD=${backup_db_pass}
SGAA_BACKUP_MYSQL_CONTAINER=${container}
SGAA_BACKUP_AGE_RECIPIENTS=${work}/backup-recipients.txt
SGAA_BACKUP_DIR=${work}/backups
SGAA_BACKUP_LOCAL_KEEP_DAYS=7
SGAA_BACKUP_COS_URL=http://127.0.0.1:9000/${bucket}
SGAA_BACKUP_COS_REGION=us-east-1
SGAA_BACKUP_COS_PREFIX=mysql/
SGAA_BACKUP_COS_CREDENTIALS=${work}/backup-cos.curlrc
SGAA_BACKUP_RETENTION_DAYS=30
ENV
pass "备份账号（SELECT、SHOW VIEW、TRIGGER、LOCK TABLES）；age 密钥对，备份脚本只使用公钥"

# ---- 3. 备份 ----
t0=$(date +%s)
if bash "$root/deploy/ops/sgaa-backup.sh" --config "$work/backup.env" run > "$work/backup.log" 2>&1; then
    pass "sgaa-backup.sh run：$(grep -o '备份完成.*' "$work/backup.log" | sed 's/key=[^ ]*\///')"
else
    fail "sgaa-backup.sh run 失败"; cat "$work/backup.log" >&2; exit 1
fi
t_backup=$(( $(date +%s) - t0 ))
file="$(ls "$work/backups"/sgaa-*.tar.age 2>/dev/null | head -1)"
key="mysql/$(basename "${file:-none}")"
check "本地只留密文：文件以 age-encryption.org/v1 开头，不含明文 SQL" bash -c "head -c 21 '$file' | grep -q '^age-encryption.org/v1' && ! grep -aq 'CREATE TABLE' '$file'"
check "对象已写入私有桶（mc stat ${key}）" mc stat "drill/$bucket/$key"
check "匿名访问对象被拒绝（HTTP 403）" bash -c "[[ \$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:9000/$bucket/$key) == 403 ]]"
# 用服务器上那把“只能上传”的密钥访问，返回 HTTP 状态码
put_key_status() {  # $1 = 方法，$2 = 对象路径
    curl -s -o /dev/null -w '%{http_code}' -X "$1" -H 'Content-Length: 0' \
        --aws-sigv4 "aws:amz:us-east-1:s3" -K "$work/backup-cos.curlrc" "http://127.0.0.1:9000/$bucket/$2"
}
check "服务器上的备份密钥不能下载备份（403）" test "$(put_key_status GET "$key")" = 403
check "服务器上的备份密钥不能删除备份（403）" test "$(put_key_status DELETE "$key")" = 403
check "备份密钥写不了 mysql/ 以外的路径（403）" test "$(put_key_status PUT other/x)" = 403
if r="$(bash "$root/deploy/ops/sgaa-backup.sh" --config "$work/backup.env" check-retention 2>&1)"; then
    pass "sgaa-backup.sh check-retention：$(sed 's/^[0-9-]* [0-9:]* //' <<< "$r")"
else
    fail "check-retention：$r"
fi
mc ilm rule add --expire-days 90 --prefix "other/" "drill/$bucket" >/dev/null
mc ilm rule rm --all --force "drill/$bucket" >/dev/null
check "生命周期规则被删掉时 check-retention 报错" bash -c "! bash '$root/deploy/ops/sgaa-backup.sh' --config '$work/backup.env' check-retention"
mc ilm rule add --expire-days 30 --prefix "mysql/" "drill/$bucket" >/dev/null

# 用独立响应验证容易误判的 XML，真实签名和生命周期读写由上面的 MinIO 检查覆盖。
reject_rule() (
    export fixture="<LifecycleConfiguration><Rule><Filter><Prefix>mysql/</Prefix></Filter>$1</Rule></LifecycleConfiguration>"
    curl() { printf '%s' "$fixture"; }
    export -f curl
    ! bash "$root/deploy/ops/sgaa-backup.sh" --config "$work/backup.env" check-retention
)
check "拒绝已停用的 30 天过期规则" reject_rule '<Status>Disabled</Status><Expiration><Days>30</Days></Expiration>'
check "拒绝只有 30 天存储类型转换的规则" reject_rule '<Status>Enabled</Status><Transition><Days>30</Days></Transition>'
check "拒绝 90 天过期规则" reject_rule '<Status>Enabled</Status><Expiration><Days>90</Days></Expiration>'

# ---- 4. 恢复到隔离库 ----
check "恢复脚本拒绝写入源库 ${source_db}" bash -c "! bash '$root/deploy/ops/sgaa-restore.sh' --config '$work/backup.env' --identity '$work/backup-identity.txt' --file '$file' --target-db '$source_db'"
check "恢复脚本拒绝不带 restore/drill 的库名" bash -c "! bash '$root/deploy/ops/sgaa-restore.sh' --config '$work/backup.env' --identity '$work/backup-identity.txt' --file '$file' --target-db sgaa_test"
age-keygen -o "$work/wrong-identity.txt" 2>/dev/null
check "用错误的私钥无法解密" bash -c "! bash '$root/deploy/ops/sgaa-restore.sh' --config '$work/backup.env' --identity '$work/wrong-identity.txt' --file '$file' --target-db '$target_db'"

t0=$(date +%s)
if SGAA_RESTORE_COS_CREDENTIALS="$work/restore-cos.curlrc" bash "$root/deploy/ops/sgaa-restore.sh" --config "$work/backup.env" \
    --identity "$work/backup-identity.txt" --cos-key "$key" --target-db "$target_db" > "$work/restore.log" 2>&1; then
    pass "sgaa-restore.sh：从私有桶下载 → 解密校验 → 导入 \`$target_db\`，$(grep -o '全部 [0-9]* 张表行数一致' "$work/restore.log")"
else
    fail "sgaa-restore.sh 失败或有不一致"; cat "$work/restore.log" >&2
fi
t_restore=$(( $(date +%s) - t0 ))

# 再与源库现值逐表对比一次（演练期间没有写入，应完全相同）
tables="$(root_sql "SELECT table_name FROM information_schema.tables WHERE table_schema='${source_db}' AND table_type='BASE TABLE' ORDER BY table_name")"
diff_count=0; table_total=0; row_total=0
rows_md=""
while IFS= read -r t; do
    a="$(root_sql "SELECT COUNT(*) FROM \`${source_db}\`.\`$t\`")"
    b="$(root_sql "SELECT COUNT(*) FROM \`${target_db}\`.\`$t\`" 2>/dev/null || echo 缺表)"
    table_total=$((table_total + 1)); row_total=$((row_total + a))
    [[ "$a" == "$b" ]] || diff_count=$((diff_count + 1))
    rows_md+="| \`$t\` | $a | $b | $([[ "$a" == "$b" ]] && echo 一致 || echo 不一致) |"$'\n'
done <<< "$tables"
expected_total="$(wc -l <<< "$tables")"
check "与源库现值逐表核对：${table_total} 张表、${row_total} 行，不一致 ${diff_count} 张" \
    test "$((table_total == expected_total && diff_count == 0))" -eq 1
demo_rows="$(root_sql "SELECT COUNT(*) FROM \`${target_db}\`.article WHERE title LIKE '【演示】%'")"
check "抽查内容：隔离库里能查到演示文章（${demo_rows} 篇，中文标题未乱码）" test "$demo_rows" -ge 1
root_sql "DROP DATABASE \`${target_db}\`"
left="$(root_sql "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = '${target_db}'")"
check "演练结束删除隔离库" test "$left" = 0

out ""
out "耗时：备份 ${t_backup}s，恢复（下载、解密、导入、核对）${t_restore}s，整个演练 $(( $(date +%s) - t_start ))s。失败 ${failures} 项。"
out ""
out "<details><summary>逐表行数（源库 / 隔离库）</summary>"
out ""
out "| 表 | 源库 | 隔离库 | 结果 |"
out "| --- | ---: | ---: | --- |"
printf '%s' "$rows_md" | tee -a "$report"
out ""
out "</details>"
out ""
out '```'
sed 's/^[0-9-]* [0-9:]* //' "$work/backup.log" | grep -v '^$' | tee -a "$report"
sed 's/^[0-9-]* [0-9:]* //' "$work/restore.log" | grep -v '^$' | tee -a "$report"
out '```'
[[ -n "${GITHUB_STEP_SUMMARY:-}" ]] && cat "$report" >> "$GITHUB_STEP_SUMMARY"
exit $(( failures > 0 ))
