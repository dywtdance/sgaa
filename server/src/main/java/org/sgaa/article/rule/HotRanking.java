package org.sgaa.article.rule;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * 热门文章排序与相关文章（docs/spec/SPEC.md 4.3 节）。移植自原型 rankHotArticles、getRelatedArticles。
 *
 * <p>排序规则：热度降序；同分时发布时间较新的在前（未发布的视为最旧）；仍相同则保持传入顺序。
 * 不修改传入的列表。
 */
public final class HotRanking {

    /** 首页“热门文章”条数。 */
    public static final int HOT_LIMIT = 4;
    /** 文章末尾“相关文章”条数。 */
    public static final int RELATED_LIMIT = 3;

    private HotRanking() {
    }

    /**
     * @param limit 取前几篇；小于 0 表示全部
     */
    public static <T> List<T> rank(List<T> items, ToLongFunction<T> score,
                                   Function<T, LocalDateTime> publishedAt, int limit) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        record Entry<E>(E item, long score, LocalDateTime publishedAt, int index) {
        }
        List<Entry<T>> entries = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            T item = items.get(i);
            entries.add(new Entry<>(item, score.applyAsLong(item), publishedAt.apply(item), i));
        }
        Comparator<LocalDateTime> newerFirst = Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder());
        entries.sort(Comparator.<Entry<T>>comparingLong(Entry::score).reversed()
                .thenComparing(Entry::publishedAt, newerFirst)
                .thenComparingInt(Entry::index));
        int n = limit < 0 ? entries.size() : Math.min(limit, entries.size());
        List<T> result = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            result.add(entries.get(i).item());
        }
        return result;
    }

    /**
     * 相关文章：从已上架文章中排除当前文章，同分类的按热度排在前面，不足再按热度用其他分类补足。
     *
     * @param published 已上架的全部文章（可包含当前文章，会被排除）
     */
    public static <T, K> List<T> related(T current, List<T> published, Function<T, K> id, Function<T, ?> category,
                                         ToLongFunction<T> score, Function<T, LocalDateTime> publishedAt, int limit) {
        if (published == null || published.isEmpty() || limit == 0) {
            return List.of();
        }
        K currentId = id.apply(current);
        Object currentCategory = category.apply(current);
        List<T> same = new ArrayList<>();
        List<T> others = new ArrayList<>();
        for (T a : published) {
            if (Objects.equals(id.apply(a), currentId)) {
                continue;
            }
            (Objects.equals(category.apply(a), currentCategory) ? same : others).add(a);
        }
        List<T> result = new ArrayList<>(rank(same, score, publishedAt, -1));
        result.addAll(rank(others, score, publishedAt, -1));
        return limit < 0 || result.size() <= limit ? result : new ArrayList<>(result.subList(0, limit));
    }
}
