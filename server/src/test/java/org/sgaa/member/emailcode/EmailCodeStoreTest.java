package org.sgaa.member.emailcode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 校验 EmailCodeStore 原子核销脚本与返回值映射；不连真实 Redis。 */
class EmailCodeStoreTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final EmailCodeStore store = new EmailCodeStore(redis);

    @Test
    void checkAndDeleteReturnsRedisScriptResultAndTreatsNullAsMissing() {
        List<String> keys = List.of("sgaa:email-code:reset-password:abc");
        when(redis.execute(EmailCodeStore.CHECK_AND_DELETE, keys, "123456", "5"))
                .thenReturn(0L, -1L, 3L, null);

        assertEquals(EmailCodeStore.MATCHED, store.checkAndDelete(keys.getFirst(), "123456", 5));
        assertEquals(EmailCodeStore.MISSING, store.checkAndDelete(keys.getFirst(), "123456", 5));
        assertEquals(3L, store.checkAndDelete(keys.getFirst(), "123456", 5));
        assertEquals(EmailCodeStore.MISSING, store.checkAndDelete(keys.getFirst(), "123456", 5));
    }

    @Test
    void checkAndDeleteScriptDeletesOnMatchBeforeReturningZero() {
        String lua = EmailCodeStore.CHECK_AND_DELETE.getScriptAsString();
        int matchIdx = lua.indexOf("if code == ARGV[1]");
        int delIdx = lua.indexOf("redis.call('DEL', KEYS[1])", matchIdx);
        int zeroIdx = lua.indexOf("return 0", matchIdx);
        assertTrue(matchIdx >= 0 && delIdx > matchIdx && zeroIdx > delIdx,
                "匹配分支必须在同一 Lua 脚本内先 DEL 再 return 0");
        assertTrue(lua.contains("HINCRBY") && lua.contains("n >= tonumber(ARGV[2])"),
                "输错分支必须累加失败次数并在达上限时删除");
    }
}
