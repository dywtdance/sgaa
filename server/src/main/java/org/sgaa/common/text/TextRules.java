package org.sgaa.common.text;

/**
 * 文本处理的公共规则。
 *
 * <p>原型（JavaScript）里的 {@code trim()} 和正则 {@code \s} 会把全角空格、不换行空格等都当作空白，
 * Java 的 {@code \s} 默认不会。这里统一按 JavaScript 的口径判断空白，保证校验结果与原型一致。
 */
public final class TextRules {

    private TextRules() {
    }

    /** 与 JavaScript {@code \s} 等价的空白判断：含全角空格 U+3000、不换行空格 U+00A0、BOM U+FEFF。 */
    public static boolean isWhitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0xFEFF;
    }

    /** 去掉首尾空白（口径同 {@link #isWhitespace(int)}）；null 视为空串。 */
    public static String trim(String s) {
        if (s == null) {
            return "";
        }
        int start = 0;
        int end = s.length();
        while (start < end) {
            int cp = s.codePointAt(start);
            if (!isWhitespace(cp)) {
                break;
            }
            start += Character.charCount(cp);
        }
        while (end > start) {
            int cp = s.codePointBefore(end);
            if (!isWhitespace(cp)) {
                break;
            }
            end -= Character.charCount(cp);
        }
        return s.substring(start, end);
    }

    /** 去掉首尾空白后是否为空。 */
    public static boolean isBlank(String s) {
        return trim(s).isEmpty();
    }

    /** 按 Unicode 码点计数的长度（一个汉字、一个表情符号都算 1），与 MySQL utf8mb4 的字符数一致。 */
    public static int length(String s) {
        return s == null ? 0 : s.codePointCount(0, s.length());
    }

    /** 去掉全部空白（口径同 {@link #isWhitespace(int)}）。 */
    public static String removeWhitespace(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        s.codePoints().filter(cp -> !isWhitespace(cp)).forEach(sb::appendCodePoint);
        return sb.toString();
    }
}
