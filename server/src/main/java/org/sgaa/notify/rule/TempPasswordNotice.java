package org.sgaa.notify.rule;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

import org.sgaa.auth.rule.TempPasswords;

/**
 * 管理员重置会员密码后发给会员的站内信（docs/spec/PHASE1_REQUIREMENTS.md 3.4“重置密码”，docs/database.md 4.6）。
 *
 * <p>正文含临时密码。72 小时后、会员改密后、或管理员再次重置后，正文里的临时密码替换为「已失效」：
 * 数据库里的正文由 notify.service.NotificationService 改写；定时任务赶不上的那段时间，读取时用 {@link #expired} 判断后再替换。
 * 纯函数，单元测试见 TempPasswordNoticeTest。
 */
public final class TempPasswordNotice {

    /** notification.type */
    public static final String TYPE = "password.reset";
    public static final String TITLE = "登录密码已重置";
    /** 点击后去改密页 */
    public static final String LINK = "/me/password";
    public static final String INVALID = "已失效";

    private static final String LABEL = "临时密码：";
    private static final Pattern PASSWORD = Pattern.compile(LABEL + "[A-Za-z0-9]{" + TempPasswords.LENGTH + "}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private TempPasswordNotice() {
    }

    public static String content(String tempPassword, LocalDateTime expiresAt) {
        return "管理员已为你重置登录密码。" + LABEL + tempPassword + "，" + TIME.format(expiresAt)
                + " 前有效。用它登录后需要先设置新密码。如果你没有申请重置，请联系秘书处。";
    }

    /** 把正文里的临时密码换成「已失效」；没有临时密码的正文原样返回。 */
    public static String invalidate(String content) {
        return content == null ? null : PASSWORD.matcher(content).replaceAll(LABEL + INVALID);
    }

    /** expiresAt 为空表示不是临时密码通知，或已经改写过。 */
    public static boolean expired(LocalDateTime expiresAt, LocalDateTime now) {
        return expiresAt != null && !now.isBefore(expiresAt);
    }
}
