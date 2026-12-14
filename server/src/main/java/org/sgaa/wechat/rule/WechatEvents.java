package org.sgaa.wechat.rule;

import java.util.Map;

/**
 * 微信推送里与业务有关的几条规则：去重键、扫码场景值。
 */
public final class WechatEvents {

    public static final String SUBSCRIBE = "subscribe";
    public static final String UNSUBSCRIBE = "unsubscribe";
    public static final String SCAN = "SCAN";
    /** 未关注用户扫带参数二维码先关注，关注事件的 EventKey 带这个前缀。 */
    private static final String SCENE_PREFIX = "qrscene_";

    private WechatEvents() {
    }

    /**
     * 去重键（docs/database.md 4.7）：普通消息用 MsgId；事件没有 MsgId，用 openid + CreateTime + 事件类型。
     * 微信 5 秒内没收到响应会重试 3 次，重试的报文这些字段不变。
     */
    public static String dedupeKey(Map<String, String> m) {
        String msgId = m.get("MsgId");
        if (msgId != null && !msgId.isEmpty()) {
            return "msg:" + msgId;
        }
        return "evt:" + m.getOrDefault("FromUserName", "") + ":" + m.getOrDefault("CreateTime", "") + ":"
                + m.getOrDefault("Event", "");
    }

    /**
     * 扫带参数二维码的场景值：已关注的人扫码是 SCAN 事件，EventKey 就是场景值；
     * 未关注的人扫码先关注，subscribe 事件的 EventKey 是 {@code qrscene_<场景值>}。其他情况返回 null。
     */
    public static String scene(Map<String, String> m) {
        if (!"event".equals(m.get("MsgType"))) {
            return null;
        }
        String event = m.get("Event");
        String key = m.get("EventKey");
        if (key == null || key.isEmpty()) {
            return null;
        }
        if (SCAN.equals(event)) {
            return key;
        }
        if (SUBSCRIBE.equals(event) && key.startsWith(SCENE_PREFIX)) {
            String scene = key.substring(SCENE_PREFIX.length());
            return scene.isEmpty() ? null : scene;
        }
        return null;
    }
}
