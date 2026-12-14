package org.sgaa.wechat.dto;

import java.time.LocalDateTime;

/** 后台「微信配置」页（wechat.controller.AdminWechatConfigController）。密钥只返回“设没设”，从不回显。 */
public final class WechatConfigDto {

    private WechatConfigDto() {
    }

    /**
     * @param callbackUrl    填到公众号后台“服务器地址（URL）”的地址，由 SGAA_PUBLIC_BASE_URL 拼出
     * @param secretKeyReady 服务器是否配了 SGAA_SECRET_KEY；没配不能保存密钥
     * @param problem        读取配置出错的原因（如主密钥换过、密文解不开），正常为 null
     * @param lastEventAt    最近一次收到微信推送的时间，用来确认服务器配置已生效
     */
    public record View(String appId, boolean appSecretSet, boolean tokenSet, boolean aesKeySet, String encryptMode,
            String callbackUrl, boolean secretKeyReady, String problem, LocalDateTime lastEventAt) {
    }

    /**
     * 保存。密钥类字段留空表示不修改；换 AppID 时必须同时填新的 AppSecret。
     */
    public record UpdateRequest(String appId, String appSecret, String token, String encodingAesKey,
            String encryptMode) {

        @Override
        public String toString() {
            return "UpdateRequest[appId=" + appId + ", encryptMode=" + encryptMode + "]";
        }
    }

    /**
     * 测试连接：用当前参数向微信换一次 access_token。
     *
     * @param hint 失败时的处理建议（如把服务器 IP 加进白名单）
     */
    public record TestResult(boolean ok, String message, String hint) {
    }
}
