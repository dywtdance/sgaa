package org.sgaa.notify.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.rule.TempPasswordNotice;
import org.sgaa.support.MybatisPlusTestSupport;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

class NotificationServiceTest {

    private static final LocalDateTime EXPIRES = LocalDateTime.of(2026, 12, 16, 15, 30);

    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final NotificationService service = new NotificationService(mapper);

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Notification.class);
    }

    @BeforeEach
    void insertAssignsId() {
        when(mapper.insert(any(Notification.class))).thenAnswer(inv -> {
            inv.<Notification>getArgument(0).setId(100L);
            return 1;
        });
    }

    @Test
    void tempPasswordNoticeCarriesPasswordDeadlineAndLink() {
        when(mapper.selectList(any())).thenReturn(List.of());
        service.sendTempPassword(30L, "Ab3dEf7hJk9m", EXPIRES);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(mapper).insert(captor.capture());
        Notification n = captor.getValue();
        assertEquals(TempPasswordNotice.TYPE, n.getType());
        assertEquals(NotificationService.AUDIENCE_MEMBER, n.getAudience());
        assertEquals(30L, n.getTargetMemberId());
        assertEquals(EXPIRES, n.getExpiresAt());
        assertEquals("/me/password", n.getLink());
        assertTrue(n.getContent().contains("Ab3dEf7hJk9m"));
        verify(mapper, never()).update(isNull(), any());
    }

    @Test
    void aNewResetInvalidatesTheOldNotice() {
        when(mapper.selectList(any())).thenReturn(List.of(notice(11L, "OldPass2abcd")));
        service.sendTempPassword(30L, "Ab3dEf7hJk9m", EXPIRES);
        String rewritten = rewrittenContents().get(0);
        assertFalse(rewritten.contains("OldPass2abcd"));
        assertTrue(rewritten.contains("临时密码：已失效"));
    }

    @Test
    void overdueNoticesAreRewrittenAndCleared() {
        when(mapper.selectList(any())).thenReturn(List.of(notice(11L, "Ab3dEf7hJk9m"), notice(12L, "Zx8cVb5nMq2w")));
        assertEquals(2, service.expireOverdueTempPasswords(EXPIRES.plusHours(1)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<Notification>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(mapper, times(2)).update(isNull(), captor.capture());
        for (LambdaUpdateWrapper<Notification> w : captor.getAllValues()) {
            assertTrue(w.getSqlSet().contains("expires_at"), w.getSqlSet());
            assertTrue(w.getParamNameValuePairs().containsValue(null), "expires_at 清空，表示已处理");
            assertFalse(w.getParamNameValuePairs().values().stream()
                    .anyMatch(v -> v instanceof String s && (s.contains("Ab3dEf7hJk9m") || s.contains("Zx8cVb5nMq2w"))));
        }
    }

    @Test
    void nothingToRewrite() {
        when(mapper.selectList(any())).thenReturn(List.of());
        assertEquals(0, service.expireTempPasswords(30L));
        verify(mapper, never()).update(isNull(), any());
    }

    @Test
    void ordinaryNoticeHasNoDeadline() {
        service.toMember("member.approved", 30L, "认证已通过", "欢迎加入校友会！", "/me", "member", 30L);
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(mapper).insert(captor.capture());
        assertNull(captor.getValue().getExpiresAt());
    }

    private List<String> rewrittenContents() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<Notification>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(mapper).update(isNull(), captor.capture());
        return captor.getAllValues().stream()
                .flatMap(w -> w.getParamNameValuePairs().values().stream())
                .filter(v -> v instanceof String s && s.contains("临时密码"))
                .map(String.class::cast)
                .toList();
    }

    private static Notification notice(long id, String password) {
        Notification n = new Notification();
        n.setId(id);
        n.setType(TempPasswordNotice.TYPE);
        n.setContent(TempPasswordNotice.content(password, EXPIRES));
        n.setExpiresAt(EXPIRES);
        return n;
    }
}
