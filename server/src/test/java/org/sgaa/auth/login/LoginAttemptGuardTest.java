package org.sgaa.auth.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.sgaa.auth.TokenRealm;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;

class LoginAttemptGuardTest {

    private final RedisCounter counter = mock(RedisCounter.class);
    private final LoginAttemptGuard guard = new LoginAttemptGuard(counter);

    @Test
    void messageWarnsWhenFewAttemptsRemain() {
        assertEquals("用户名或密码错误", LoginAttemptGuard.failureMessage(1).getMessage());
        assertEquals("用户名或密码错误", LoginAttemptGuard.failureMessage(2).getMessage());
        assertEquals("用户名或密码错误，还可尝试 2 次", LoginAttemptGuard.failureMessage(3).getMessage());
        assertEquals("用户名或密码错误，还可尝试 1 次", LoginAttemptGuard.failureMessage(4).getMessage());
        BizException locked = LoginAttemptGuard.failureMessage(5);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, locked.getErrorCode());
        assertEquals(ErrorCode.LOGIN_FAILED, LoginAttemptGuard.failureMessage(1).getErrorCode());
    }

    @Test
    void accountKeyIgnoresCaseAndRealmsAreSeparate() {
        when(counter.increment(anyString(), eq(LoginAttemptGuard.WINDOW))).thenReturn(1L);
        guard.recordFailure(TokenRealm.ADMIN, "Admin", "10.0.0.1");
        verify(counter).increment("sgaa:login-fail:admin:user:admin", LoginAttemptGuard.WINDOW);
        verify(counter).increment("sgaa:login-fail:admin:ip:10.0.0.1", LoginAttemptGuard.WINDOW);
        guard.recordFailure(TokenRealm.MEMBER, "Admin", "10.0.0.1");
        verify(counter).increment("sgaa:login-fail:member:user:admin", LoginAttemptGuard.WINDOW);
    }

    @Test
    void lockedAccountOrIpIsRejectedBeforeCheckingPassword() {
        when(counter.get("sgaa:login-fail:admin:user:admin")).thenReturn(5L);
        assertThrows(BizException.class, () -> guard.checkAllowed(TokenRealm.ADMIN, "ADMIN", "10.0.0.1"));

        when(counter.get("sgaa:login-fail:admin:user:other")).thenReturn(0L);
        when(counter.get("sgaa:login-fail:admin:ip:10.0.0.2")).thenReturn(20L);
        assertThrows(BizException.class, () -> guard.checkAllowed(TokenRealm.ADMIN, "other", "10.0.0.2"));

        when(counter.get("sgaa:login-fail:admin:ip:10.0.0.3")).thenReturn(19L);
        guard.checkAllowed(TokenRealm.ADMIN, "other", "10.0.0.3");
    }
}
