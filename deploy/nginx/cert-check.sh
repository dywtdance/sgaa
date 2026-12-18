#!/usr/bin/env bash
# 检查站点正在使用的证书还剩多少天（deploy/README.md 第 10.5 节）。
#   用法：cert-check.sh <域名> [最少剩余天数，默认 14] [连接地址，默认 127.0.0.1:443]
# 剩余天数不足时退出码 1：可以放进 cron，配合邮件或监控提醒“自动续期没有生效”。
# 检查的是 Nginx 实际出示的证书（经 TLS 握手取得），而不是磁盘上的文件：续期了但没 reload 也能发现。
set -euo pipefail

domain="${1:-}"
min_days="${2:-14}"
connect="${3:-127.0.0.1:443}"
if [[ -z "$domain" ]]; then
    echo "用法：$0 <域名> [最少剩余天数] [连接地址]" >&2
    exit 2
fi

cert="$(openssl s_client -connect "$connect" -servername "$domain" </dev/null 2>/dev/null | openssl x509 -noout -enddate -serial)" || {
    echo "无法从 $connect 取得 $domain 的证书" >&2
    exit 1
}
end="$(sed -n 's/^notAfter=//p' <<< "$cert")"
serial="$(sed -n 's/^serial=//p' <<< "$cert")"
left=$(( ( $(date -d "$end" +%s) - $(date +%s) ) / 86400 ))
echo "domain=$domain serial=$serial notAfter=\"$end\" days_left=$left"
if (( left < min_days )); then
    echo "证书只剩 $left 天（少于 $min_days 天），自动续期可能没有生效：查看 ~/.acme.sh/acme.sh.log" >&2
    exit 1
fi
