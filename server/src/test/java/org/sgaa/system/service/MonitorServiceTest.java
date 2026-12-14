package org.sgaa.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.sgaa.notify.service.MailService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.dto.MonitorDto;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 在本机真实读取一次服务器与 JVM 信息（OSHI 在 Windows、Linux 上都能用），MySQL、Redis 用替身模拟连不上。
 * 用来确认 OSHI 的调用在当前版本下能跑通，以及某个依赖挂了时页面其余部分照常返回。
 */
class MonitorServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void snapshotStillWorksWhenDatabaseAndRedisAreDown() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("connection refused"));
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisCallback.class))).thenThrow(new RedisConnectionFailureException("down"));
        MailService mail = mock(MailService.class);
        when(mail.configuredHost()).thenReturn(Optional.empty());
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[] {"dev"});

        MonitorService service = new MonitorService(dataSource, redis, mail, env, TestAuth.fixedClock());
        MonitorDto.Snapshot s = service.snapshot();

        assertTrue(s.server() != null || s.serverError() != null, "服务器信息要么有，要么说明原因");
        if (s.server() != null) {
            assertTrue(s.server().memoryTotal() > 0);
            assertTrue(s.server().logicalCores() > 0);
            assertTrue(s.server().cpuUsage() >= -1 && s.server().cpuUsage() <= 1);
            assertTrue(s.disks().stream().allMatch(d -> d.total() > 0 && d.usage() >= 0 && d.usage() <= 1));
        }
        assertTrue(s.process().pid() > 0);
        assertTrue(s.process().heapUsed() > 0);
        assertEquals(List.of("dev"), s.process().profiles());
        assertNull(s.process().jarName(), "测试不是从 jar 运行");
        assertNull(s.pool(), "替身数据源不是连接池");

        assertEquals(List.of("MySQL", "Redis", "邮件（SMTP）"), s.dependencies().stream().map(MonitorDto.Dependency::name).toList());
        assertEquals(List.of("down", "down", "warn"), s.dependencies().stream().map(MonitorDto.Dependency::status).toList());
        assertEquals("连接失败：SQLException", s.dependencies().get(0).detail());
    }
}
