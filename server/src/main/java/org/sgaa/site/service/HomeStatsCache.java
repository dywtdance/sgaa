package org.sgaa.site.service;

import java.util.function.Supplier;

import org.sgaa.site.dto.HomeDto;
import org.sgaa.site.rule.HomeRules;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 首页统计短时缓存（docs/database.md 第 1 节：首页统计缓存放 Redis，TTL 60 秒）。
 *
 * <p>Redis 不可用或测试环境未注入时直接回源数据库，记 WARN，保证首页可用不报 500。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HomeStatsCache {

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final JsonMapper jsonMapper;

    public HomeDto.Stats getOrLoad(Supplier<HomeDto.Stats> loader) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return loader.get();
        }
        try {
            String cached = redis.opsForValue().get(HomeRules.STATS_CACHE_KEY);
            if (cached != null && !cached.isBlank()) {
                return jsonMapper.readValue(cached, HomeDto.Stats.class);
            }
        } catch (RuntimeException e) {
            log.warn("读取首页统计缓存失败，回源数据库", e);
            return loader.get();
        }
        HomeDto.Stats fresh = loader.get();
        try {
            redis.opsForValue().set(HomeRules.STATS_CACHE_KEY, jsonMapper.writeValueAsString(fresh),
                    HomeRules.STATS_CACHE_TTL);
        } catch (RuntimeException e) {
            log.warn("写入首页统计缓存失败，忽略", e);
        }
        return fresh;
    }
}
