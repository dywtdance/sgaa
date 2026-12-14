package org.sgaa.wechat.client;

/**
 * 调用微信接口的 HTTP 层，单独抽出来便于测试时替换。地址里可能带 AppSecret，实现里不要记录 URL。
 */
public interface WechatHttp {

    /** GET，返回响应体；网络失败抛 {@link WechatApiException}。 */
    String get(String url);

    /** POST JSON，返回响应体；网络失败抛 {@link WechatApiException}。 */
    String postJson(String url, String json);
}
