package org.sgaa.wechat.rule;

/**
 * 常见微信接口错误码对应的处理建议，给后台「微信配置」页的“测试连接”用。没收录的返回 null。
 */
public final class WechatErrors {

    private WechatErrors() {
    }

    public static String hint(int errcode) {
        return switch (errcode) {
            case -1 -> "服务器连不上 api.weixin.qq.com：检查服务器能否访问外网、DNS 是否正常";
            case 40013 -> "AppID 不正确：核对公众号后台“基本配置”里的开发者 ID";
            case 40001, 40125 -> "AppSecret 不正确：到公众号后台重置后重新填写（重置后旧的立即失效）";
            case 40164 -> "调用接口的 IP 不在白名单：到公众号后台“基本配置 → IP 白名单”加入服务器的公网 IP";
            case 89503, 89501 -> "这次调用来自新的 IP，需要公众号管理员在微信里确认，确认后再试";
            case 48001 -> "公众号没有这个接口的权限：服务号要完成微信认证";
            case 45009 -> "接口调用次数超过当日上限，明天再试";
            default -> null;
        };
    }
}
