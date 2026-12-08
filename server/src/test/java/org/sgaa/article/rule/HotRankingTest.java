package org.sgaa.article.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class HotRankingTest {

    record Art(long id, long category, long score, LocalDateTime publishedAt) {
    }

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 1, 1, 0, 0);

    private static List<Long> ids(List<Art> list) {
        return list.stream().map(Art::id).toList();
    }

    @Test
    void sortsByScoreThenNewerThenOriginalOrder() {
        List<Art> input = List.of(
                new Art(1, 1, 10, T0),
                new Art(2, 1, 30, T0),
                new Art(3, 1, 10, T0.plusDays(1)),
                new Art(4, 1, 10, T0),
                new Art(5, 1, 10, null));
        List<Art> ranked = HotRanking.rank(input, Art::score, Art::publishedAt, -1);
        assertEquals(List.of(2L, 3L, 1L, 4L, 5L), ids(ranked));
        assertEquals(List.of(2L, 3L), ids(HotRanking.rank(input, Art::score, Art::publishedAt, 2)));
        assertEquals(5, input.size(), "不修改入参");
    }

    /** 原型 Property 4：热度排行非递增、同分较新在前、输出为输入子集且长度不超过上限。 */
    @Test
    void rankProperty() {
        Random random = new Random(4L);
        for (int round = 0; round < 300; round++) {
            int size = random.nextInt(12);
            List<Art> input = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                LocalDateTime at = random.nextInt(5) == 0 ? null : T0.plusHours(random.nextInt(6));
                input.add(new Art(i, random.nextInt(3), random.nextInt(4), at));
            }
            List<Art> ranked = HotRanking.rank(input, Art::score, Art::publishedAt, HotRanking.HOT_LIMIT);
            assertTrue(ranked.size() <= HotRanking.HOT_LIMIT);
            assertEquals(Math.min(size, HotRanking.HOT_LIMIT), ranked.size());
            assertTrue(new HashSet<>(input).containsAll(ranked));
            for (int i = 1; i < ranked.size(); i++) {
                Art prev = ranked.get(i - 1);
                Art cur = ranked.get(i);
                assertTrue(prev.score() >= cur.score(), "非递增");
                if (prev.score() == cur.score() && cur.publishedAt() != null) {
                    assertTrue(prev.publishedAt() != null && !prev.publishedAt().isBefore(cur.publishedAt()), "同分较新在前");
                }
            }
        }
    }

    @Test
    void relatedPrefersSameCategoryThenFillsByHotness() {
        Art current = new Art(1, 7, 100, T0);
        List<Art> published = List.of(
                current,
                new Art(2, 7, 5, T0),
                new Art(3, 8, 90, T0),
                new Art(4, 7, 50, T0),
                new Art(5, 9, 60, T0));
        List<Art> related = HotRanking.related(current, published, Art::id, Art::category,
                Art::score, Art::publishedAt, HotRanking.RELATED_LIMIT);
        assertEquals(List.of(4L, 2L, 3L), ids(related));
    }

    @Test
    void relatedWithFewArticles() {
        Art current = new Art(1, 7, 0, T0);
        assertEquals(List.of(), HotRanking.related(current, List.of(current), Art::id, Art::category,
                Art::score, Art::publishedAt, 3));
    }
}
