package org.sgaa.wechat.service;

/**
 * 一个微信用户在本服务号下的身份。
 *
 * @param openid     服务号 openid
 * @param unionid    开放平台 unionid，服务号未绑定开放平台时为空
 * @param subscribed 是否已关注服务号（扫码事件、关注事件可以确定；静默授权时不确定，按 false）
 */
public record WechatIdentity(String openid, String unionid, boolean subscribed) {

    @Override
    public String toString() {
        // openid 是个人标识，日志里要脱敏（AGENTS.md 第 6 节），这里不输出
        return "WechatIdentity[subscribed=" + subscribed + "]";
    }
}
