package org.sgaa.auth.rule;

/**
 * 拼图滑块的判定规则：拼块是否对准缺口，拖动过程像不像人手。不依赖 Spring、Redis 和当前时间。
 *
 * <p>轨迹是前端在拖动中记下的点 {@code [毫秒, 横坐标]}，毫秒从按下开始算。只做几项宽松的检查，宁可放过少量脚本，
 * 也不要误伤正常用户：滑块和字符验证码一样挡不住专门写的识图脚本，真正兜底的是接口的频率限制。
 */
public final class SliderCaptchaRules {

    /** 与缺口位置相差不超过这么多逻辑像素算对准。 */
    public static final int TOLERANCE = 5;
    public static final int MIN_POINTS = 4;
    public static final int MAX_POINTS = 600;
    /** 从按下到松手至少这么久：人手拖到位一般要半秒以上。 */
    public static final int MIN_DURATION_MS = 300;
    public static final int MAX_DURATION_MS = 60_000;
    /** 轨迹最后一点与提交的位置最多差这么多。 */
    private static final int END_TOLERANCE = 2;
    /** 少于这么多步的轨迹不判断是否匀速。 */
    private static final int MECHANICAL_MIN_POINTS = 6;

    private SliderCaptchaRules() {
    }

    /**
     * @param answerX 缺口的横坐标
     * @param x       拼块松手时的横坐标
     * @param track   拖动轨迹
     * @return null 表示通过；否则为不通过的原因代号，只用于日志
     */
    public static String check(int answerX, int x, int[][] track) {
        if (Math.abs(x - answerX) > TOLERANCE) {
            return "offset";
        }
        if (track == null || track.length < MIN_POINTS || track.length > MAX_POINTS) {
            return "track_size";
        }
        int previous = Integer.MIN_VALUE;
        for (int[] point : track) {
            if (point == null || point.length != 2) {
                return "track_format";
            }
            if (point[0] < previous) {
                return "track_time";
            }
            previous = point[0];
        }
        int[] first = track[0];
        int[] last = track[track.length - 1];
        long duration = (long) last[0] - first[0];
        if (duration < MIN_DURATION_MS) {
            return "too_fast";
        }
        if (duration > MAX_DURATION_MS) {
            return "too_slow";
        }
        if (Math.abs(last[1] - x) > END_TOLERANCE) {
            return "track_end";
        }
        if (isMechanical(track)) {
            return "mechanical";
        }
        return null;
    }

    /**
     * 每一步的时间间隔和位移都完全一样：脚本匀速拖动的特征，人手做不到。
     * 只看两者同时恒定：键盘方向键每次移动的距离相同，但按键的间隔不会分毫不差。
     */
    static boolean isMechanical(int[][] track) {
        if (track.length < MECHANICAL_MIN_POINTS) {
            return false;
        }
        int dt = track[1][0] - track[0][0];
        int dx = track[1][1] - track[0][1];
        for (int i = 2; i < track.length; i++) {
            if (track[i][0] - track[i - 1][0] != dt || track[i][1] - track[i - 1][1] != dx) {
                return false;
            }
        }
        return true;
    }
}
