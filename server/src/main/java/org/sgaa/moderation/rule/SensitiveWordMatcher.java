package org.sgaa.moderation.rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.sgaa.common.text.TextRules;

/**
 * 敏感词匹配：忽略英文大小写和文字中夹杂的空白（docs/spec/SPEC.md 4.6 节）。移植自原型 normalizeForMatch、findSensitiveHits。
 *
 * <p>敏感词入库前也用 {@link #normalize(String)} 处理（docs/database.md 4.5 节），这样唯一索引能挡住重复词。
 */
public final class SensitiveWordMatcher {

    private SensitiveWordMatcher() {
    }

    /** 转小写、去掉全部空白（含全角空格）。 */
    public static String normalize(String text) {
        return TextRules.removeWhitespace(text).toLowerCase(Locale.ROOT);
    }

    /**
     * 返回命中的原词，去重并保持词表顺序；没有命中返回空列表。
     */
    public static List<String> findHits(String text, Collection<String> words) {
        if (words == null || words.isEmpty()) {
            return List.of();
        }
        String target = normalize(text);
        Set<String> hits = new LinkedHashSet<>();
        for (String w : words) {
            String key = normalize(w);
            if (!key.isEmpty() && target.contains(key)) {
                hits.add(w);
            }
        }
        return new ArrayList<>(hits);
    }
}
