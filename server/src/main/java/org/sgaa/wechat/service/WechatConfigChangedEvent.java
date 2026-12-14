package org.sgaa.wechat.service;

/**
 * 后台改了微信配置。access_token 等按 AppID 缓存的东西据此作废。
 *
 * @param oldAppId 修改前的 AppID，第一次配置时为 null
 */
public record WechatConfigChangedEvent(String oldAppId, String newAppId) {
}
