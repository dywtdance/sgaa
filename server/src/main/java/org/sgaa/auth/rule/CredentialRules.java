package org.sgaa.auth.rule;

import java.util.regex.Pattern;

/**
 * 登录名与密码规则，前台会员与后台账号共用。纯函数，单元测试见 CredentialRulesTest。
 *
 * <p>返回值为 null 表示通过，否则为直接显示给用户的提示。
 */
public final class CredentialRules {

    public static final int USERNAME_MIN = 4;
    public static final int USERNAME_MAX = 32;
    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 64;

    /** 字母开头，只含字母、数字、下划线。登录名不区分大小写（库表排序规则为 ai_ci）。 */
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");
    private static final Pattern HAS_LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern HAS_DIGIT = Pattern.compile("[0-9]");

    private CredentialRules() {
    }

    public static String checkUsername(String username) {
        if (username == null || username.isEmpty()) {
            return "请输入登录名";
        }
        if (username.length() < USERNAME_MIN || username.length() > USERNAME_MAX) {
            return "登录名长度为 " + USERNAME_MIN + "–" + USERNAME_MAX + " 位";
        }
        if (!USERNAME.matcher(username).matches()) {
            return "登录名以字母开头，只能包含字母、数字和下划线";
        }
        return null;
    }

    /**
     * 密码：8–64 位，至少包含一个字母和一个数字，不能与登录名相同，不能含空白字符。
     *
     * @param username 用于比较“不能与登录名相同”，可为 null
     */
    public static String checkPassword(String password, String username) {
        if (password == null || password.isEmpty()) {
            return "请输入密码";
        }
        if (password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX) {
            return "密码长度为 " + PASSWORD_MIN + "–" + PASSWORD_MAX + " 位";
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            return "密码不能包含空格";
        }
        if (!HAS_LETTER.matcher(password).find() || !HAS_DIGIT.matcher(password).find()) {
            return "密码至少包含一个字母和一个数字";
        }
        if (username != null && password.equalsIgnoreCase(username)) {
            return "密码不能与登录名相同";
        }
        return null;
    }
}
