package org.sgaa.wechat.service;

/**
 * 解密后的公众号参数，只在内存里（wechat.service.WechatConfigService 缓存）。
 *
 * @param token  服务器配置 Token；没填时收不到推送（无法验签）
 * @param aesKey EncodingAESKey；明文模式可为空
 * @param mode   plain / safe
 */
public record WechatSettings(String appId, String appSecret, String token, String aesKey, String mode) {

    /** 密钥不进日志。 */
    @Override
    public String toString() {
        return "WechatSettings[appId=" + appId + ", mode=" + mode + "]";
    }
}
