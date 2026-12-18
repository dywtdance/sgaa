package org.sgaa.site.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.sgaa.site.dto.HomeDto;
import org.sgaa.site.rule.HomeRules;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import tools.jackson.databind.json.JsonMapper;

class HomeStatsCacheTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void fallsBackToLoaderWhenRedisBeanAbsent() {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        HomeStatsCache cache = new HomeStatsCache(provider, jsonMapper);
        HomeDto.Stats expected = new HomeDto.Stats(10, 8, 6, 4);
        assertEquals(expected, cache.getOrLoad(() -> expected));
    }

    @Test
    void readsFromRedisOnHitAndSkipsLoader() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(HomeRules.STATS_CACHE_KEY))
                .thenReturn("{\"approvedMembers\":12,\"publishedPhotos\":5,\"publishedArticles\":7,\"approvedGuestbookPosts\":9}");

        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);

        AtomicInteger calls = new AtomicInteger();
        HomeStatsCache cache = new HomeStatsCache(provider, jsonMapper);
        HomeDto.Stats result = cache.getOrLoad(() -> {
            calls.incrementAndGet();
            return new HomeDto.Stats(1, 1, 1, 1);
        });

        assertEquals(new HomeDto.Stats(12, 5, 7, 9), result);
        assertEquals(0, calls.get());
    }

    @Test
    void populatesRedisOnMiss() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(HomeRules.STATS_CACHE_KEY)).thenReturn(null);

        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);

        HomeStatsCache cache = new HomeStatsCache(provider, jsonMapper);
        HomeDto.Stats fresh = new HomeDto.Stats(3, 4, 5, 6);
        assertEquals(fresh, cache.getOrLoad(() -> fresh));

        verify(ops).set(eq(HomeRules.STATS_CACHE_KEY), any(String.class), eq(HomeRules.STATS_CACHE_TTL));
    }

    @Test
    void degradesGracefullyWhenRedisThrows() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RuntimeException("redis down"));

        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);

        HomeStatsCache cache = new HomeStatsCache(provider, jsonMapper);
        HomeDto.Stats fresh = new HomeDto.Stats(2, 3, 4, 5);
        assertEquals(fresh, cache.getOrLoad(() -> fresh));
    }
}
