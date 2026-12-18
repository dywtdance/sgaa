#!/usr/bin/env bash
# 用 acme.sh 为正式域名签发 Let's Encrypt 证书，安装到 Nginx 引用的位置，并登记续期后的 reload 命令
# （一期需求 5.3：证书必须自动续期，不手动更换）。步骤见 deploy/README.md 第 10.4 节。
#
#   用法：acme-issue.sh <域名> <证书通知邮箱>
#
# 做的事：
#   1. 证书文件还不存在时，先放一张 1 天的临时自签证书，让带 443 的站点配置能通过 nginx -t 并启动；
#   2. 用 HTTP-01（webroot）向 CA 申请 ECC 证书；
#   3. acme.sh --install-cert：把证书复制到 /etc/nginx/ssl/sgaa/，并记住 reload 命令。
#      之后 acme.sh 安装时登记的每日 cron 任务自动续期，续期成功后重新复制文件并执行 reload。
#
# 可用环境变量覆盖（演练脚本 deploy/drill/https-drill.sh 用它们接测试 CA）：
#   ACME_SH        acme.sh 路径，默认 ~/.acme.sh/acme.sh
#   ACME_SERVER    CA，默认 letsencrypt（先用 letsencrypt_test 试一遍不占正式额度）
#   ACME_WEBROOT   验证文件目录，默认 /var/www/acme（与 sgaa-https.conf.template 一致）
#   ACME_EXTRA     额外参数，例如测试 CA 用 --insecure
#   ACME_RENEW_DAYS 签发后多少天续期，默认 30：Let's Encrypt 证书有效期正从 90 天缩短到 64、45 天，30 天续期都留有余量
#   SGAA_CERT_DIR  安装位置，默认 /etc/nginx/ssl/sgaa
#   SGAA_RELOAD_CMD 续期后执行的命令，默认先 nginx -t 再 systemctl reload nginx
set -euo pipefail

domain="${1:-}"
email="${2:-}"
if [[ -z "$domain" || -z "$email" ]]; then
    echo "用法：$0 <域名> <证书通知邮箱>" >&2
    exit 2
fi

ACME_SH="${ACME_SH:-$HOME/.acme.sh/acme.sh}"
ACME_SERVER="${ACME_SERVER:-letsencrypt}"
ACME_WEBROOT="${ACME_WEBROOT:-/var/www/acme}"
ACME_RENEW_DAYS="${ACME_RENEW_DAYS:-30}"
SGAA_CERT_DIR="${SGAA_CERT_DIR:-/etc/nginx/ssl/sgaa}"
SGAA_RELOAD_CMD="${SGAA_RELOAD_CMD:-nginx -t && systemctl reload nginx}"
read -r -a extra <<< "${ACME_EXTRA:-}"

if [[ ! -x "$ACME_SH" ]]; then
    echo "没有找到 acme.sh（$ACME_SH）。先按 deploy/README.md 第 10.4 节安装，再执行本脚本。" >&2
    exit 1
fi

mkdir -p "$ACME_WEBROOT" "$SGAA_CERT_DIR"
chmod 700 "$SGAA_CERT_DIR"

# 1. 首次：临时自签证书，只为让 Nginx 能带着 443 配置启动，签发成功后被覆盖
if [[ ! -s "$SGAA_CERT_DIR/fullchain.pem" || ! -s "$SGAA_CERT_DIR/privkey.pem" ]]; then
    echo "[1/3] 证书还不存在，先放一张 1 天的临时自签证书"
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 1 \
        -subj "/CN=${domain}" -keyout "$SGAA_CERT_DIR/privkey.pem" -out "$SGAA_CERT_DIR/fullchain.pem" 2>/dev/null
    chmod 600 "$SGAA_CERT_DIR/privkey.pem"
    bash -c "$SGAA_RELOAD_CMD"
else
    echo "[1/3] 已有证书文件，跳过临时证书"
fi

# 2. 签发（已签发过且未到续期时间时 acme.sh 返回 2，视为正常）
echo "[2/3] 向 ${ACME_SERVER} 申请 ${domain} 的证书（webroot ${ACME_WEBROOT}）"
set +e
"$ACME_SH" --issue --server "$ACME_SERVER" -d "$domain" -w "$ACME_WEBROOT" \
    --keylength ec-256 --days "$ACME_RENEW_DAYS" --accountemail "$email" "${extra[@]}"
rc=$?
set -e
if [[ $rc -ne 0 && $rc -ne 2 ]]; then
    echo "签发失败（acme.sh 退出码 $rc）。检查：域名已解析到本机、80 端口已放行、/.well-known/acme-challenge/ 未被跳转。" >&2
    exit $rc
fi

# 3. 安装并登记 reload 命令（续期时 acme.sh 会再次执行它）
echo "[3/3] 安装证书到 ${SGAA_CERT_DIR} 并 reload Nginx"
"$ACME_SH" --install-cert -d "$domain" --ecc \
    --key-file "$SGAA_CERT_DIR/privkey.pem" \
    --fullchain-file "$SGAA_CERT_DIR/fullchain.pem" \
    --reloadcmd "$SGAA_RELOAD_CMD" "${extra[@]}"
chmod 600 "$SGAA_CERT_DIR/privkey.pem"

openssl x509 -in "$SGAA_CERT_DIR/fullchain.pem" -noout -subject -issuer -enddate
echo "完成。续期由 acme.sh 的 cron 任务负责：crontab -l | grep acme.sh 应能看到一行。"
