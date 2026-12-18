package org.sgaa.member.rule;

import java.util.Set;
import java.util.regex.Pattern;

import org.sgaa.common.text.TextRules;

/**
 * 会员资料的格式规则（docs/spec/SPEC.md 2.2 节；一期变更见 docs/database.md 4.1 节）。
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

    public static final int MAJOR_MAX = 64;
    public static final int NICKNAME_MAX = 32;
    public static final int BIO_MAX = 500;
    public static final int RECOMMENDER_MAX = 20;
    public static final int APPLY_NOTE_MAX = 500;

    /** 个人中心资料编辑允许提交的字段（SPEC 4.8）。 */
    public static final Set<String> EDITABLE_PROFILE_FIELDS = Set.of("nickname", "major", "phone", "bio");

    /** 明确只读的身份字段：提交时直接提示联系秘书处（SPEC 4.8）。 */
    public static final Set<String> READONLY_IDENTITY_FIELDS = Set.of("realName", "gradYear", "real_name", "grad_year");

    /**
     * 认证申请资料（首次提交与重新提交共用），按表单顺序检查，返回第一处不通过的提示；全部通过返回 null。
     */
    public static String checkApplication(String realName, Integer gradYear, String major, String studentNo,
            String phone, String email, String recommender, String applyNote, int currentYear) {
        if (!isValidRealName(realName)) {
            return "姓名为 " + REAL_NAME_MIN + "–" + REAL_NAME_MAX + " 个字";
        }
        if (!isValidGradYear(gradYear, currentYear)) {
            return "毕业年份应在 " + MIN_GRAD_YEAR + "–" + (currentYear + GRAD_YEAR_AHEAD) + " 之间";
        }
        int majorLength = TextRules.length(TextRules.trim(major));
        if (majorLength == 0) {
            return "请填写院系专业";
        }
        if (majorLength > MAJOR_MAX) {
            return "院系专业最多 " + MAJOR_MAX + " 个字";
        }
        if (!TextRules.isBlank(studentNo) && !isValidStudentNo(studentNo)) {
            return "学号为 1–20 位字母或数字";
        }
        String contact = checkContact(phone, email);
        if (contact != null) {
            return contact;
        }
        if (TextRules.length(TextRules.trim(recommender)) > RECOMMENDER_MAX) {
            return "推荐人最多 " + RECOMMENDER_MAX + " 个字";
        }
        if (TextRules.length(TextRules.trim(applyNote)) > APPLY_NOTE_MAX) {
            return "备注最多 " + APPLY_NOTE_MAX + " 个字";
        }
        return null;
    }

    public static final int EMAIL_MAX = 128;

    /**
     * 联系方式（docs/database.md 第 7 节 2026-12-14）：邮箱必填，并且要用验证码验证（验证在 member.emailcode）；
     * 手机号选填，只作联系方式、不验证，填了的必须格式正确。按表单顺序先查邮箱。
     *
     * @return 不通过时的提示文字；通过时返回 null
     */
    public static String checkContact(String phone, String email) {
        String emailError = checkEmail(email);
        if (emailError != null) {
            return emailError;
        }
        if (!TextRules.isBlank(phone) && !isMainlandPhone(phone)) {
            return "请输入 11 位中国大陆手机号";
        }
        return null;
    }

    /** 邮箱：必填、格式正确、不超过 128 个字符（与 member.email 列宽一致）。 */
    public static String checkEmail(String email) {
        if (TextRules.isBlank(email)) {
            return "请填写邮箱";
        }
        if (TextRules.length(TextRules.trim(email)) > EMAIL_MAX) {
            return "邮箱最多 " + EMAIL_MAX + " 个字符";
        }
        if (!isEmail(email)) {
            return "请输入有效的邮箱地址";
        }
        return null;
    }

    /**
     * 检查资料编辑请求体中的字段名，拒绝任何只读或未授权字段（SPEC 4.8：姓名与毕业年份只读）。
     *
     * @return 不通过时的提示文字；全部合法返回 null
     */
    public static String checkAllowedProfileFields(Set<String> fieldNames) {
        if (fieldNames == null) {
            return null;
        }
        for (String name : fieldNames) {
            if (READONLY_IDENTITY_FIELDS.contains(name)) {
                return "姓名与毕业年份只读，如需修改请联系秘书处";
            }
            if (!EDITABLE_PROFILE_FIELDS.contains(name)) {
                return "包含不允许修改的只读字段：" + name;
            }
        }
        return null;
    }

    /**
     * 个人中心资料编辑字段校验（SPEC 4.8）：昵称（可选，填了须 1–32 字）、院系专业（必填，1–64 字）、
     * 手机号（选填，11 位中国大陆手机号）、个人简介（选填，最多 500 字）。
     */
    public static String checkProfileEdit(String nickname, String major, String phone, String bio) {
        if (nickname != null) {
            int nickLen = TextRules.length(TextRules.trim(nickname));
            if (nickLen == 0) {
                return "请填写昵称";
            }
            if (nickLen > NICKNAME_MAX) {
                return "昵称最多 " + NICKNAME_MAX + " 个字";
            }
        }
        int majorLen = TextRules.length(TextRules.trim(major));
        if (majorLen == 0) {
            return "请填写院系专业";
        }
        if (majorLen > MAJOR_MAX) {
            return "院系专业最多 " + MAJOR_MAX + " 个字";
        }
        if (!TextRules.isBlank(phone) && !isMainlandPhone(phone)) {
            return "请输入 11 位中国大陆手机号";
        }
        if (TextRules.length(TextRules.trim(bio)) > BIO_MAX) {
            return "个人简介最多 " + BIO_MAX + " 个字";
        }
        return null;
    }
}
