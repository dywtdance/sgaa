# SGAA 站点在 http 上下文里的公共定义。sgaa.conf（测试站点）和 sgaa-https.conf.template（正式站点）都在开头引用它。
# 同一台服务器只启用其中一个站点文件，否则这里的定义会重复。

# 访问日志带 $request_id，并作为 X-Request-Id 传给后端：后端日志里的 traceId 与这里一致，
# 用户报错时给出的追踪号（响应头 X-Trace-Id）能同时在 Nginx 和后端日志里查到。
log_format sgaa_main '$remote_addr [$time_local] "$request" $status $body_bytes_sent '
                     '$request_time "$http_referer" "$http_user_agent" rid=$request_id';

# HSTS 只在 HTTPS 下发出：HTTP 测试站点上这个变量为空，add_header 遇到空值不输出该头。
# 先不带 includeSubDomains / preload：单位域名下可能还有别的子站，确认都已 HTTPS 后再加（deploy/README.md 第 10 节）。
map $scheme $sgaa_hsts {
    https   "max-age=31536000";
    default "";
}

# 不在错误页和 Server 头里暴露 Nginx 版本号
server_tokens off;
