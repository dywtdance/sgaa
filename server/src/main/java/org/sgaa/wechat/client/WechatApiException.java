package org.sgaa.wechat.client;

/**
 * 微信接口返回错误（errcode 不为 0），或连不上微信服务器（errcode 为 -1）。
 * message 是微信返回的 errmsg，可能是英文，给管理员看时配合 wechat.rule.WechatErrors 的中文提示。
 */
public class WechatApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 连不上微信服务器、超时、响应不是 JSON。 */
    public static final int NETWORK = -1;

    private final int errcode;

    public WechatApiException(int errcode, String errmsg) {
        super(errmsg);
        this.errcode = errcode;
    }

    public WechatApiException(String message, Throwable cause) {
        super(message, cause);
        this.errcode = NETWORK;
    }

    public int errcode() {
        return errcode;
    }
}
