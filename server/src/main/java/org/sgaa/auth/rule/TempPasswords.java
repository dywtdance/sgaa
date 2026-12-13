package org.sgaa.auth.rule;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * 临时密码：新建后台账号、管理员重置密码时生成，只显示给操作人一次，72 小时内有效，登录后必须修改。
 *
 * <p>12 位，只用不易看错的字母和数字（同验证码字符的思路），保证至少各含一个字母和数字，
 * 满足 {@link CredentialRules#checkPassword(String, String)}。纯函数，单元测试见 TempPasswordsTest。
 */
public final class TempPasswords {

    public static final int LENGTH = 12;
    public static final Duration VALIDITY = Duration.ofHours(72);

    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String DIGITS = "23456789";
    private static final String ALL = LETTERS + DIGITS;

    private TempPasswords() {
    }

    public static String generate(RandomGenerator random) {
        char[] chars = new char[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            chars[i] = ALL.charAt(random.nextInt(ALL.length()));
        }
        // 随机挑两个不同位置，分别放一个字母和一个数字
        int letterAt = random.nextInt(LENGTH);
        int digitAt = (letterAt + 1 + random.nextInt(LENGTH - 1)) % LENGTH;
        chars[letterAt] = LETTERS.charAt(random.nextInt(LETTERS.length()));
        chars[digitAt] = DIGITS.charAt(random.nextInt(DIGITS.length()));
        return new String(chars);
    }
}
