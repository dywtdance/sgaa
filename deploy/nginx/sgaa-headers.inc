# 网页（会员网站与管理后台）的安全头：公共头 + 内容安全策略（CSP）。
#
# CSP 取值依据（改动前先在测试站点验证，浏览器控制台出现 CSP 报错即说明漏了来源）：
# - script-src：只加载本站构建出的脚本，构建产物没有内联脚本；res.wx.qq.com / res2.wx.qq.com 留给微信 JS-SDK（第 13 步分享）。
# - style-src 'unsafe-inline'：Vue 与 Vant / Element Plus 用内联 style 属性定位，去掉会让弹层、滑块错位。
# - img-src data: blob: https:：拼图验证码是 data: 图片，图片上传预览用 blob:，正式环境图片在 COS 自定义域名（https）。
# - connect-src 'self'：接口只走本站 /api/。
# - font-src：Vant 优先用内嵌 WOFF2，仅允许其 CSS 声明的备用 WOFF 文件。升级 Vant 时复核路径。
# - frame-ancestors 'self'：不允许被其他网站嵌入（防点击劫持），与 X-Frame-Options 一致。
include /srv/sgaa/app/deploy/nginx/sgaa-headers-base.inc;
add_header Content-Security-Policy "default-src 'self'; script-src 'self' https://res.wx.qq.com https://res2.wx.qq.com; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https:; font-src 'self' data: https://at.alicdn.com/t/c/font_2553510_ciljc7axaw7.woff; connect-src 'self'; media-src 'self' https:; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'self'" always;
