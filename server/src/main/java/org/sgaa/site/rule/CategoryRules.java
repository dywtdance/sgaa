package org.sgaa.site.rule;

import java.util.List;
import java.util.Set;

import org.sgaa.common.text.TextRules;

/**
 * 分类维护的纯业务规则（表 category，docs/database.md 4.4）：
 * 文章、照片、活动分类与留言板主题标签共用，按 scope 区分；停用后不能再选，已有内容保留。
 * 不依赖 Spring、数据库和当前时间。
 */
public final class CategoryRules {

    public static final String SCOPE_ARTICLE = "article";
    public static final String SCOPE_PHOTO = "photo";
    public static final String SCOPE_EVENT = "event";
    public static final String SCOPE_GUESTBOOK = "guestbook";

    /** 页面展示时的固定板块顺序。 */
    public static final List<String> SCOPE_ORDER = List.of(
            SCOPE_ARTICLE, SCOPE_PHOTO, SCOPE_EVENT, SCOPE_GUESTBOOK);

    public static final Set<String> SCOPES = Set.copyOf(SCOPE_ORDER);

    public static final String STATUS_ENABLED = "enabled";
    public static final String STATUS_DISABLED = "disabled";
    public static final Set<String> STATUSES = Set.of(STATUS_ENABLED, STATUS_DISABLED);

    public static final int NAME_MAX = 32;
    public static final int SORT_MIN = 0;
    public static final int SORT_MAX = 9999;

    private CategoryRules() {
    }

    public static String checkScope(String scope) {
        String s = TextRules.trim(scope);
        if (s.isEmpty() || !SCOPES.contains(s)) {
            return "请选择有效的分类板块（文章、照片、活动或留言板）";
        }
        return null;
    }

    public static String checkName(String name) {
        String s = TextRules.trim(name);
        int len = TextRules.length(s);
        if (len == 0) {
            return "请填写分类名称";
        }
        if (len > NAME_MAX) {
            return "分类名称最多 " + NAME_MAX + " 个字";
        }
        return null;
    }

    public static String checkSort(Integer sort) {
        if (sort == null || sort < SORT_MIN || sort > SORT_MAX) {
            return "排序值应在 " + SORT_MIN + "–" + SORT_MAX + " 之间";
        }
        return null;
    }

    public static String checkStatus(String status) {
        String s = TextRules.trim(status);
        if (!STATUSES.contains(s)) {
            return "分类状态只能为启用或停用";
        }
        return null;
    }

    /** 列表排序时按固定板块顺序比较。 */
    public static int scopeRank(String scope) {
        int idx = SCOPE_ORDER.indexOf(scope);
        return idx >= 0 ? idx : SCOPE_ORDER.size();
    }
}
