package org.sgaa.member.rule;

import java.util.regex.Pattern;

import org.sgaa.common.text.TextRules;

/**
 * 会员资料的格式规则（sgaa/SPEC.md 2.2 节；一期变更见 docs/database.md 4.1 节）。
 *
 * <p>移植自原型 app.js 的 {@code SgaaHelpers}：isMainlandPhone、isEmail、isValidName、
 * isValidGradYear、isValidStudentId。所有方法先去掉首尾空白再判断，口径同原型。
 */
public final class MemberProfileRules {

    /** 毕业年份下限。 */
    public static final int MIN_GRAD_YEAR = 1950;
    /** 毕业年份上限 = 当前年份 + 4（在读学生填预计毕业年份）。 */
    public static final int GRAD_YEAR_AHEAD = 4;
    public static final int REAL_NAME_MIN = 2;
    public static final int REAL_NAME_MAX = 20;

    /** 中国大陆手机号：1 开头、第二位 3–9、共 11 位。 */
    private static final Pattern MAINLAND_PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    /** 与原型相同的宽松邮箱格式：x@y.z，各段不含空白和 @。 */
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$", Pattern.UNICODE_CHARACTER_CLASS);
    /** 学号：1–20 位字母或数字。 */
    private static final Pattern STUDENT_NO = Pattern.compile("^[A-Za-z0-9]{1,20}$");

    private MemberProfileRules() {
    }

    public static boolean isMainlandPhone(String phone) {
        return MAINLAND_PHONE.matcher(TextRules.trim(phone)).matches();
    }

    public static boolean isEmail(String email) {
        return EMAIL.matcher(TextRules.trim(email)).matches();
    }

    /** 真实姓名：去掉首尾空白后 2–20 个字（按码点计数）。 */
    public static boolean isValidRealName(String name) {
        int len = TextRules.length(TextRules.trim(name));
        return len >= REAL_NAME_MIN && len <= REAL_NAME_MAX;
    }

    /** 毕业年份：1950 至 {@code currentYear + 4}。 */
    public static boolean isValidGradYear(Integer year, int currentYear) {
        return year != null && year >= MIN_GRAD_YEAR && year <= currentYear + GRAD_YEAR_AHEAD;
    }

    /** 学号：1–20 位字母或数字。学号选填，调用方对空值应跳过本校验。 */
    public static boolean isValidStudentNo(String studentNo) {
        return STUDENT_NO.matcher(TextRules.trim(studentNo)).matches();
    }

    /**
     * 联系方式：手机号与邮箱至少填一个；填了的必须格式正确。
     *
     * @return 不通过时的提示文字；通过时返回 null
     */
    public static String checkContact(String phone, String email) {
        boolean hasPhone = !TextRules.isBlank(phone);
        boolean hasEmail = !TextRules.isBlank(email);
        if (!hasPhone && !hasEmail) {
            return "手机号和邮箱至少填写一项";
        }
        if (hasPhone && !isMainlandPhone(phone)) {
            return "请输入 11 位中国大陆手机号";
        }
        if (hasEmail && !isEmail(email)) {
            return "请输入有效的邮箱地址";
        }
        return null;
    }
}
