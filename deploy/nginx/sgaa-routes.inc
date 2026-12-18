# SGAA 站点的路由（server 块内引用）：
#   /api/     后端 Spring Boot（context-path 为 /api，原样转发）
#   /admin/   管理后台（admin/dist）
#   /uploads/ 测试期本地图片（正式环境改用 COS 自定义域名后可删去这一段）
#   /         会员网站（web/dist，含微信域名校验文件 MP_verify_xxx.txt，放在 web 根目录即可）
#
# 目录约定（部署时把构建产物拷到这里，deploy/README.md 第 8 节）：
#   /srv/sgaa/web/     <- web/dist/*
#   /srv/sgaa/admin/   <- admin/dist/*
#   /srv/sgaa/uploads/ <- 后端 SGAA_UPLOAD_DIR

charset utf-8;
access_log /var/log/nginx/sgaa.access.log sgaa_main;
client_max_body_size 20m;

gzip on;
gzip_types text/css application/javascript application/json image/svg+xml;
gzip_min_length 1024;

# 没有单独写 add_header 的 location（如 / 与 /admin/ 的页面回落）继承这里的网页安全头
include /srv/sgaa/app/deploy/nginx/sgaa-headers.inc;

# ---- 后端接口 ----
location /api/ {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    # 用客户端真实 IP 覆盖，不追加：后端按它做登录限流，客户端自带的 X-Forwarded-For 不能被采信。
    # 以后若在 Nginx 前面再加 CDN 或负载均衡，这里要改成按可信代理取 IP（real_ip 模块）
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header X-Request-Id $request_id;
    proxy_read_timeout 30s;
    # 接口的 nosniff、X-Frame-Options 等由 Spring Security 输出，这里不重复；
    # HSTS 统一由 Nginx 输出，隐藏后端自带的一份，避免响应里出现两条
    proxy_hide_header Strict-Transport-Security;
    add_header Strict-Transport-Security $sgaa_hsts always;
}

# ---- 管理后台 ----
location = /admin {
    return 301 /admin/;
}
location /admin/ {
    root /srv/sgaa;
    try_files $uri $uri/ /admin/index.html;
}
location ^~ /admin/assets/ {
    root /srv/sgaa;
    expires 1y;
    include /srv/sgaa/app/deploy/nginx/sgaa-headers.inc;
    add_header Cache-Control "public, immutable" always;
}

# ---- 测试期本地图片 ----
# 用户上传的文件：nosniff 让浏览器严格按 Content-Type 处理，不把伪装成图片的内容当脚本或网页执行；
# 再加一条最严的 CSP，即使有人直接打开某个文件，里面也不能运行脚本、加载外部资源。
location /uploads/ {
    root /srv/sgaa;
    expires 7d;
    include /srv/sgaa/app/deploy/nginx/sgaa-headers-base.inc;
    add_header Content-Security-Policy "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; sandbox" always;
}

# ---- 会员网站 ----
location /assets/ {
    root /srv/sgaa/web;
    expires 1y;
    include /srv/sgaa/app/deploy/nginx/sgaa-headers.inc;
    add_header Cache-Control "public, immutable" always;
}
location / {
    root /srv/sgaa/web;
    try_files $uri $uri/ /index.html;
}

# index.html 不缓存，保证发版后立即生效
location = /index.html {
    root /srv/sgaa/web;
    include /srv/sgaa/app/deploy/nginx/sgaa-headers.inc;
    add_header Cache-Control "no-cache" always;
}
