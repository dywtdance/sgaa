package org.sgaa.moderation.rule;

import org.sgaa.common.text.TextRules;

/**
 * 敏感词表维护的纯业务规则（表 sensitive_word，docs/spec/SPEC.md 4.6、docs/database.md 4.5）。
 * 入库前先转小写、去全部空白，再校验非空与长度上限。不依赖 Spring 与数据库。
 */
public final class SensitiveWordRules {

    /** 与 sensitive_word.word 列长度一致。 */
    public static final int WORD_MAX = 50;

    private SensitiveWordRules() {
    }

    /** 标准化敏感词：转小写、去掉全部空白（含全角空格）。 */
    public static String normalize(String raw) {
        return SensitiveWordMatcher.normalize(raw);
    }

    /**
     * 校验标准化后的敏感词。
     *
     * @return 不通过时的提示文字；通过时返回 null
     */
    public static String checkNormalized(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return "请输入敏感词";
        }
        if (TextRules.length(normalized) > WORD_MAX) {
            return "敏感词不能超过 " + WORD_MAX + " 字";
        }
        return null;
    }
}
