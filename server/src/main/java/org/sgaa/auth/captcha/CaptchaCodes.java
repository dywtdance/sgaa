package org.sgaa.auth.captcha;

import java.util.random.RandomGenerator;

/**
 * 验证码字符：只用不易看错的数字和大写字母，去掉了 0/O/D/Q、1/I/L/J、B、G、S、Z、V 这类彼此相像的字形。
 * 校验时不区分大小写。
 * 4 位共 23⁴ ≈ 28 万种组合，配合“5 分钟有效、只能用一次”和登录失败限流足够。
 */
public final class CaptchaCodes {

    public static final String ALPHABET = "23456789ACEFHKMNPRTUWXY";

    private CaptchaCodes() {
    }

    public static String random(RandomGenerator random, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
