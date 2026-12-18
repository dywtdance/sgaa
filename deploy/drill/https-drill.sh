#!/usr/bin/env bash
# HTTPS 与证书续期演练（第 15 步验收 1）。用 Docker 跑与 Debian 13 同版本的 Nginx，加上 Let's Encrypt 官方的测试 CA Pebble，
# 按 deploy/README.md 第 10 节的真实步骤走一遍，不需要域名、不碰正式流量，也不产生任何要提交的证书。
#
#   用法：deploy/drill/https-drill.sh            （仓库根目录执行；CI 的 deploy-drill 任务也调用它）
#   需要：docker、curl、openssl、git、python3；占用本机 80、443、8080、14000 端口
#   报告：同时写到 $DRILL_REPORT（默认 drill-https.md），CI 里追加到任务摘要
#
# 检查项：
#   A. 测试站点 sgaa.conf：nginx -t；页面有 CSP、nosniff，没有 HSTS；/uploads/ 有 nosniff 与沙箱 CSP
#   B. 正式站点模板：渲染 → acme-issue.sh（临时自签 → 向 Pebble 申请 → 安装 → reload）→ 443 出示 Pebble 签发的证书
#      → HTTP 跳转 HTTPS、验证路径不跳转、IP 访问被拒绝 → HSTS / CSP / nosniff → 后端 HSTS 不重复
#   C. 续期：执行 acme.sh 的 cron 入口（--force），reload 后 443 出示新证书（序列号变化），cert-check.sh 通过
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
domain=sgaa.test
nginx_image="${NGINX_IMAGE:-nginx:1.26}"
pebble_image="${PEBBLE_IMAGE:-ghcr.io/letsencrypt/pebble@sha256:0c81f05db371f436c97fb894bd6d2ab8fc9c8e2ce40f8bef8a8e15941bcd75ef}"
acme_ref="${ACME_SH_REF:-3.1.1}"
report="${DRILL_REPORT:-$PWD/drill-https.md}"
work="$(mktemp -d)"
nginx_name=sgaa-drill-nginx-$$
pebble_name=sgaa-drill-pebble-$$
failures=0
t_start=$(date +%s)

cleanup() {
    docker rm -f "$nginx_name" "$pebble_name" >/dev/null 2>&1 || true
    [[ -n "${stub_pid:-}" ]] && kill "$stub_pid" 2>/dev/null || true
    rm -rf "$work"
}
trap cleanup EXIT

: > "$report"
out() { printf '%s\n' "$*" | tee -a "$report"; }
check() {
    local name="$1"; shift
    if "$@" >/dev/null 2>&1; then
        out "| ✅ | $name |"
    else
        out "| ❌ | $name |"
        failures=$((failures + 1))
    fi
}
# 取响应头（小写化），$1 = scheme://host/path，其余为 curl 额外参数
headers() {
    local url="$1"; shift
    { curl -s -o /dev/null -D - --max-time 10 "$@" "$url" || true; } | tr -d '\r' | tr 'A-Z' 'a-z'
}
has() { grep -qF -- "$2" <<< "$1"; }
lacks() { ! grep -qF -- "$2" <<< "$1"; }

# ---- 准备：假的前端构建产物、上传文件、后端桩 ----
mkdir -p "$work/srv/web/assets" "$work/srv/admin/assets" "$work/srv/uploads/2026/12" "$work/ssl" "$work/acme" "$work/conf"
echo '<!doctype html><title>drill web</title>' > "$work/srv/web/index.html"
echo '<!doctype html><title>drill admin</title>' > "$work/srv/admin/index.html"
# 扩展名是 .png、内容却是网页：nosniff 让浏览器按 image/png 处理，不会当网页执行
echo '<html><script>alert(1)</script></html>' > "$work/srv/uploads/2026/12/drill.png"
cat > "$work/stub.py" <<'PY'
from http.server import BaseHTTPRequestHandler, HTTPServer
class H(BaseHTTPRequestHandler):
    def do_GET(self):
        body = b'{"code":0,"data":{"status":"UP"}}'
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        # 模拟 Spring Security 在 HTTPS 下自带的 HSTS：Nginx 应隐藏它，只留自己的一条
        self.send_header("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def log_message(self, *a):
        pass
HTTPServer(("127.0.0.1", 8080), H).serve_forever()
PY
python3 "$work/stub.py" &
stub_pid=$!

run_nginx() {  # $1 = 站点配置文件
    docker rm -f "$nginx_name" >/dev/null 2>&1 || true
    docker run -d --name "$nginx_name" --network host \
        -v "$root:/srv/sgaa/app:ro" \
        -v "$work/srv/web:/srv/sgaa/web:ro" -v "$work/srv/admin:/srv/sgaa/admin:ro" \
        -v "$work/srv/uploads:/srv/sgaa/uploads:ro" \
        -v "$work/ssl:/etc/nginx/ssl/sgaa:ro" -v "$work/acme:/var/www/acme:ro" \
        -v "$1:/etc/nginx/conf.d/default.conf:ro" \
        "$nginx_image" >/dev/null
    for _ in $(seq 1 20); do
        curl -s -o /dev/null --max-time 1 http://127.0.0.1/ && return 0
        sleep 0.5
    done
    docker logs "$nginx_name" >&2
    return 1
}

out "## HTTPS 与证书续期演练"
out ""
out "Nginx 镜像 \`$nginx_image\`（与 Debian 13 软件源同为 1.26），测试 CA Pebble，acme.sh $acme_ref，测试域名 \`$domain\`（解析指向 127.0.0.1）。"
out ""
out "| 结果 | 检查项 |"
out "| --- | --- |"

# ---- A. 测试站点（HTTP）----
cp "$root/deploy/nginx/sgaa.conf" "$work/conf/http.conf"
docker run --rm -v "$root:/srv/sgaa/app:ro" -v "$work/conf/http.conf:/etc/nginx/conf.d/default.conf:ro" \
    "$nginx_image" nginx -t > "$work/nginx-t-http.log" 2>&1 \
    && out "| ✅ | A1 测试站点 sgaa.conf：\`nginx -t\` 通过 |" \
    || { out "| ❌ | A1 测试站点 sgaa.conf：\`nginx -t\` 失败 |"; cat "$work/nginx-t-http.log" >&2; failures=$((failures + 1)); }
run_nginx "$work/conf/http.conf"
h="$(headers http://127.0.0.1/)"
check "A2 HTTP 页面带 CSP（default-src 'self'）" has "$h" "content-security-policy: default-src 'self'"
check "A3 HTTP 页面带 X-Content-Type-Options: nosniff" has "$h" "x-content-type-options: nosniff"
check "A4 HTTP 测试站点不发 HSTS（避免浏览器记住一个没有证书的 IP）" lacks "$h" "strict-transport-security"
h="$(headers http://127.0.0.1/uploads/2026/12/drill.png)"
check "A5 /uploads/ 带 nosniff（第 03 步遗留）" has "$h" "x-content-type-options: nosniff"
check "A6 /uploads/ 带沙箱 CSP（default-src 'none' … sandbox）" has "$h" "content-security-policy: default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; sandbox"
check "A7 /uploads/ 按扩展名返回 image/png" has "$h" "content-type: image/png"
h="$(headers http://127.0.0.1/api/health)"
check "A8 /api/ 经 Nginx 转发到后端，HTTP 下不带 HSTS" lacks "$h" "strict-transport-security"

# ---- B. 正式站点（HTTPS）----
bash "$root/deploy/nginx/render-https-conf.sh" "$domain" "$work/conf/https.conf" >/dev/null
check "B1 render-https-conf.sh 渲染模板（不留 __SGAA_DOMAIN__）" bash -c "! grep -q __SGAA_DOMAIN__ '$work/conf/https.conf' && grep -q 'server_name $domain;' '$work/conf/https.conf'"
check "B2 render-https-conf.sh 拒绝非法域名" bash -c "! bash '$root/deploy/nginx/render-https-conf.sh' 'evil.cn; include /etc/passwd' - "

# 只提供 90 天的测试证书，避免随机选中 6 天证书而触发 14 天到期告警。让 CA 直接验证 Nginx 的 HTTP-01 路径。
cat > "$work/pebble.json" <<'JSON'
{"pebble":{
  "listenAddress":"127.0.0.1:14000",
  "certificate":"test/certs/localhost/cert.pem", "privateKey":"test/certs/localhost/key.pem",
  "httpPort":80, "tlsPort":443,
  "profiles":{"default":{"description":"SGAA drill","validityPeriod":7776000}}
}}
JSON
docker run -d --name "$pebble_name" --network host --add-host "$domain:127.0.0.1" \
    -e PEBBLE_VA_NOSLEEP=1 -e PEBBLE_WFE_NONCEREJECT=0 -v "$work/pebble.json:/pebble.json:ro" \
    "$pebble_image" -config /pebble.json >/dev/null
for _ in $(seq 1 30); do curl -sk --max-time 1 https://127.0.0.1:14000/dir >/dev/null && break; sleep 1; done
git clone -q --depth 1 --branch "$acme_ref" https://github.com/acmesh-official/acme.sh.git "$work/acme.sh-src"
(cd "$work/acme.sh-src" && ./acme.sh --install --nocron --home "$work/acme-home" --accountemail drill@sgaa.test >/dev/null)

# 演练里的 reload：Nginx 容器还没起来时启动它，起来了就先 nginx -t 再 reload（正式环境是 nginx -t && systemctl reload nginx）
cat > "$work/reload.sh" <<SH
#!/usr/bin/env bash
set -e
if docker ps --format '{{.Names}}' | grep -qx $nginx_name && [[ "\$(docker inspect -f '{{.HostConfig.Binds}}' $nginx_name)" == *https.conf* ]]; then
    docker exec $nginx_name nginx -t
    docker exec $nginx_name nginx -s reload
    sleep 1
else
    docker rm -f $nginx_name >/dev/null 2>&1 || true
    docker run -d --name $nginx_name --network host \\
        -v "$root:/srv/sgaa/app:ro" -v "$work/srv/web:/srv/sgaa/web:ro" -v "$work/srv/admin:/srv/sgaa/admin:ro" \\
        -v "$work/srv/uploads:/srv/sgaa/uploads:ro" -v "$work/ssl:/etc/nginx/ssl/sgaa:ro" -v "$work/acme:/var/www/acme:ro" \\
        -v "$work/conf/https.conf:/etc/nginx/conf.d/default.conf:ro" $nginx_image >/dev/null
    sleep 2
fi
echo "\$(date '+%F %T') reload" >> "$work/reload.log"
SH
chmod +x "$work/reload.sh"
docker rm -f "$nginx_name" >/dev/null 2>&1 || true

t_issue=$(date +%s)
export HTTPS_INSECURE=1   # Pebble 的 ACME 接口用自签证书，只在演练里跳过校验
if ACME_SH="$work/acme-home/acme.sh" ACME_SERVER="https://127.0.0.1:14000/dir" ACME_WEBROOT="$work/acme" \
    SGAA_CERT_DIR="$work/ssl" SGAA_RELOAD_CMD="$work/reload.sh" \
    ACME_EXTRA="--home $work/acme-home" \
    bash "$root/deploy/nginx/acme-issue.sh" "$domain" drill@sgaa.test > "$work/issue.log" 2>&1; then
    out "| ✅ | B3 acme-issue.sh：临时自签证书 → 向 CA 申请 → 安装 → reload，耗时 $(( $(date +%s) - t_issue ))s |"
else
    out "| ❌ | B3 acme-issue.sh 失败 |"
    grep -Ei 'error|invalid|failed|失败|timeout|connect' "$work/issue.log" >&2 || true
    docker inspect -f '{{.State.Status}} {{.State.ExitCode}}' "$pebble_name" >&2
    exit 1
fi
docker exec "$nginx_name" nginx -t > "$work/nginx-t-https.log" 2>&1 \
    && out "| ✅ | B4 正式站点配置：\`nginx -t\` 通过 |" \
    || { out "| ❌ | B4 正式站点配置：\`nginx -t\` 失败 |"; cat "$work/nginx-t-https.log" >&2; failures=$((failures + 1)); }

cert_info() { openssl s_client -connect 127.0.0.1:443 -servername "$domain" </dev/null 2>/dev/null | openssl x509 -noout -issuer -serial -enddate; }
c1="$(cert_info || true)"
serial1="$(sed -n 's/^serial=//p' <<< "$c1")"
check "B5 443 出示 CA 签发的证书（issuer 为 Pebble，不是临时自签）" bash -c "grep -qi 'issuer=.*pebble' <<< '$c1'"
check "B6 私钥权限 600，证书目录 700" bash -c "[[ \$(stat -c %a '$work/ssl/privkey.pem') == 600 && \$(stat -c %a '$work/ssl') == 700 ]]"

R=(--resolve "$domain:443:127.0.0.1" --resolve "$domain:80:127.0.0.1")
h="$(headers "http://$domain/articles/12?from=share" "${R[@]}")"
check "B7 HTTP 301 跳转到 HTTPS，保留路径与参数" bash -c "grep -q '^http/1.1 301' <<< '$h' && grep -qF 'location: https://$domain/articles/12?from=share' <<< '$h'"
mkdir -p "$work/acme/.well-known/acme-challenge"
echo drill-token > "$work/acme/.well-known/acme-challenge/drill-token"
check "B8 /.well-known/acme-challenge/ 在 HTTP 上直接返回（续期验证不被跳转）" bash -c "[[ \$(curl -s --max-time 5 ${R[*]} http://$domain/.well-known/acme-challenge/drill-token) == drill-token ]]"
check "B9 用 IP 访问 HTTP：连接被断开（444）" bash -c "curl -s --max-time 5 http://127.0.0.1/; [[ \$? == 52 ]]"
check "B10 用 IP 访问 HTTPS：拒绝 TLS 握手，不出示证书" bash -c "! openssl s_client -connect 127.0.0.1:443 </dev/null 2>/dev/null | grep -q 'BEGIN CERTIFICATE'"
check "B11 TLS 1.3 可用，TLS 1.1 建立不了连接" bash -c "curl -sk --tlsv1.3 --max-time 5 ${R[*]} -o /dev/null https://$domain/ && ! curl -sk --tlsv1.1 --tls-max 1.1 --max-time 5 ${R[*]} -o /dev/null https://$domain/"

h="$(headers "https://$domain/" -k --http2 "${R[@]}")"
check "B12 HTTPS 走 HTTP/2" has "$h" "http/2 200"
check "B13 HTTPS 页面带 HSTS max-age=31536000" has "$h" "strict-transport-security: max-age=31536000"
check "B14 HTTPS 页面带 CSP（含 frame-ancestors 'self'、object-src 'none'）" bash -c "grep -qF \"frame-ancestors 'self'\" <<< \"\$1\" && grep -qF \"object-src 'none'\" <<< \"\$1\"" _ "$h"
check "B15 HTTPS 页面带 nosniff、Referrer-Policy、X-Frame-Options、Permissions-Policy" bash -c "for x in 'x-content-type-options: nosniff' 'referrer-policy: strict-origin-when-cross-origin' 'x-frame-options: sameorigin' 'permissions-policy: camera=()'; do grep -qF \"\$x\" <<< \"\$1\" || exit 1; done" _ "$h"
check "B16 不暴露 Nginx 版本号" bash -c "grep -q '^server: nginx\$' <<< \"\$1\"" _ "$h"
h="$(headers "https://$domain/admin/" -k "${R[@]}")"
check "B17 管理后台 /admin/ 同样带 HSTS 与 CSP" bash -c "grep -qF 'strict-transport-security: max-age=31536000' <<< \"\$1\" && grep -qF \"content-security-policy: default-src 'self'\" <<< \"\$1\"" _ "$h"
h="$(headers "https://$domain/index.html" -k "${R[@]}")"
check "B18 index.html：no-cache 且仍带安全头" bash -c "grep -qF 'cache-control: no-cache' <<< \"\$1\" && grep -qF 'strict-transport-security' <<< \"\$1\"" _ "$h"
h="$(headers "https://$domain/uploads/2026/12/drill.png" -k "${R[@]}")"
check "B19 HTTPS /uploads/：nosniff + 沙箱 CSP + HSTS" bash -c "grep -qF 'x-content-type-options: nosniff' <<< \"\$1\" && grep -qF 'sandbox' <<< \"\$1\" && grep -qF 'strict-transport-security: max-age=31536000' <<< \"\$1\"" _ "$h"
h="$(headers "https://$domain/api/health" -k "${R[@]}")"
check "B20 /api/：只有一条 HSTS（后端自带的被隐藏），不叠加页面 CSP" bash -c "[[ \$(grep -c '^strict-transport-security' <<< \"\$1\") == 1 ]] && grep -qF 'strict-transport-security: max-age=31536000' <<< \"\$1\" && ! grep -q '^content-security-policy' <<< \"\$1\"" _ "$h"

# ---- C. 续期 ----
t_renew=$(date +%s)
if "$work/acme-home/acme.sh" --cron --home "$work/acme-home" --force > "$work/renew.log" 2>&1; then
    c2="$(cert_info || true)"
    serial2="$(sed -n 's/^serial=//p' <<< "$c2")"
    out "| ✅ | C1 acme.sh --cron --force（与每日 cron 同一入口）续期成功，耗时 $(( $(date +%s) - t_renew ))s |"
    check "C2 续期后自动执行 reload，443 出示新证书（序列号 ${serial1:0:8}… → ${serial2:0:8}…）" bash -c "[[ -n '$serial2' && '$serial1' != '$serial2' ]]"
else
    out "| ❌ | C1 续期失败 |"; cat "$work/renew.log" >&2; failures=$((failures + 1))
fi
check "C3 reload 被调用（首次签发 + 续期，共 $(wc -l < "$work/reload.log" 2>/dev/null || echo 0) 次）" bash -c "[[ \$(wc -l < '$work/reload.log') -ge 3 ]]"
if cc="$(bash "$root/deploy/nginx/cert-check.sh" "$domain" 14 127.0.0.1:443 2>&1)"; then
    out "| ✅ | C4 cert-check.sh：$(sed 's/serial=[^ ]*/serial=…/' <<< "$cc") |"
else
    out "| ❌ | C4 cert-check.sh：$cc |"; failures=$((failures + 1))
fi
check "C5 cert-check.sh 在剩余天数不足时报警（阈值设为 100000 天）" bash -c "! bash '$root/deploy/nginx/cert-check.sh' '$domain' 100000 127.0.0.1:443"

out ""
out "合计耗时 $(( $(date +%s) - t_start ))s，失败 ${failures} 项。"
[[ -n "${GITHUB_STEP_SUMMARY:-}" ]] && cat "$report" >> "$GITHUB_STEP_SUMMARY"
exit $(( failures > 0 ))
