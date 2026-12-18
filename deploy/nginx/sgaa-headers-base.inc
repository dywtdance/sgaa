# 所有响应都带的安全头。Nginx 的 add_header 不会从上层继承到已经写了 add_header 的 location，
# 所以每个带 add_header 的 location 都要重新 include 本文件（或 sgaa-headers.inc）。
add_header Strict-Transport-Security $sgaa_hsts always;
add_header X-Content-Type-Options "nosniff" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
add_header X-Frame-Options "SAMEORIGIN" always;
add_header Permissions-Policy "camera=(), microphone=(), geolocation=(), payment=(), usb=()" always;
