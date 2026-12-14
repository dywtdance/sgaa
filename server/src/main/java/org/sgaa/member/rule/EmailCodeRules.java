package org.sgaa.member.rule;

import java.util.Locale;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

/**
 * 邮箱验证码的纯规则（docs/database.md 第 7 节 2026-12-14）：6 位数字，10 分钟有效，只能用一次，输错 5 次作废。
 * 不依赖 Spring、Redis 和当前时间；存取与限流在 member.emailcode.EmailCodeService。
 */
public final class EmailCodeRules {

    public static final int LENGTH = 6;
    /** 同一个验证码累计输错这么多次即作废，要重新获取。 */
    public static final int MAX_FAILURES = 5;

    private static final Pattern CODE = Pattern.compile("^\\d{" + LENGTH + "}$");

    private EmailCodeRules() {
    }

    /** 6 位数字，可以以 0 开头。 */
    public static String newCode(RandomGenerator random) {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append((char) ('0' + random.nextInt(10)));
        }
        return sb.toString();
    }

    /** 去掉首尾空白后是 6 位数字。格式不对的不去 Redis 比对，也不计入输错次数。 */
    public static boolean isWellFormed(String code) {
        return code != null && CODE.matcher(code.trim()).matches();
    }

    /**
     * 验证码按邮箱存取时用的键：去空白、转小写。数据库的排序规则不区分大小写（docs/database.md 第 1 节），
     * Name@Example.com 与 name@example.com 是同一个邮箱，验证码也必须是同一个。
     */
    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** 两个邮箱是否同一个（忽略首尾空白与大小写）。 */
    public static boolean sameEmail(String a, String b) {
        return a != null && b != null && normalizeEmail(a).equals(normalizeEmail(b));
    }

    /**
     * 输错后的提示。
     *
     * @param failures 这个验证码累计输错的次数（含本次），至少为 1
     */
    public static String failureMessage(int failures) {
        int left = MAX_FAILURES - failures;
        if (left <= 0) {
            return "邮箱验证码错误次数过多，请重新获取";
        }
        return "邮箱验证码错误，还可以再试 " + left + " 次";
    }
}
