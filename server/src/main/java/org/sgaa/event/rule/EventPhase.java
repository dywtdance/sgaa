package org.sgaa.event.rule;

/**
 * 活动在前台展示的状态，按时间与人数实时计算，不入库（docs/spec/SPEC.md 4.4 节）。
 * 编码与原型 eventStatusInfo 的 key 一致，前端据此显示文字和样式。
 */
public enum EventPhase {

    UNPUBLISHED("unpublished", "已下架"),
    ENDED("ended", "已结束"),
    DEADLINE("deadline", "报名已截止"),
    FULL("full", "名额已满"),
    OPEN("open", "报名中");

    private final String code;
    private final String text;

    EventPhase(String code, String text) {
        this.code = code;
        this.text = text;
    }

    public String code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 只有「报名中」开放报名入口，也只有它会出现在首页轮播。 */
    public boolean isRegistrationOpen() {
        return this == OPEN;
    }
}
