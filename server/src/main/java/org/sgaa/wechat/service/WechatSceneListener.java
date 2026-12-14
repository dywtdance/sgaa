package org.sgaa.wechat.service;

/**
 * 有人扫了本站生成的带参数二维码（SCAN 事件，或未关注时扫码关注的 subscribe 事件）。
 * 电脑端关联微信、扫码登录由 M1-5 第二批实现这个接口；没有实现时扫码事件只落库。
 */
public interface WechatSceneListener {

    /**
     * @param scene      场景值（已去掉 qrscene_ 前缀）
     * @param openid     扫码人的 openid
     * @param subscribed 扫码后是否已关注（扫码事件发生时一定已关注）
     */
    void onScan(String scene, String openid, boolean subscribed);
}
