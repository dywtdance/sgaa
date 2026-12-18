#!/usr/bin/env bash
# 用正式域名生成正式站点的 Nginx 配置（deploy/README.md 第 10.3 节）。
#   用法：render-https-conf.sh <域名> [输出文件]
#   默认输出 /etc/nginx/sites-available/sgaa-https.conf；输出文件为 - 时打印到标准输出。
# 只替换 __SGAA_DOMAIN__，不改其他内容；之后仓库里的模板有更新，重新执行本脚本再 nginx -t && systemctl reload nginx。
set -euo pipefail

domain="${1:-}"
out="${2:-/etc/nginx/sites-available/sgaa-https.conf}"
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# 只接受普通域名（小写字母、数字、连字符和点），避免把别的内容写进配置
if [[ ! "$domain" =~ ^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]{1,62}$ ]]; then
    echo "用法：$0 <域名> [输出文件]；域名只能含小写字母、数字、连字符和点，例如 www.example.cn" >&2
    exit 2
fi

rendered="$(sed "s/__SGAA_DOMAIN__/${domain}/g" "$here/sgaa-https.conf.template")"
if [[ "$out" == "-" ]]; then
    printf '%s\n' "$rendered"
else
    printf '%s\n' "$rendered" > "$out"
    echo "已生成 $out（域名 $domain）。下一步：ln -sf $out /etc/nginx/sites-enabled/ && nginx -t && systemctl reload nginx"
fi
