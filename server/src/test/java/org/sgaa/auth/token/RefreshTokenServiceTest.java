package org.sgaa.auth.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.entity.RefreshToken;
import org.sgaa.auth.mapper.RefreshTokenMapper;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;

class RefreshTokenServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.now(TestAuth.fixedClock());
    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.8", "JUnit");

    private final RefreshTokenMapper mapper = mock(RefreshTokenMapper.class);
    private final RefreshTokenService service = new RefreshTokenService(mapper, TestAuth.properties(), TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(RefreshToken.class);
    }

    @Test
    void issueStoresOnlyTheHashAndStartsANewFamily() {
        String raw = service.issue(TokenRealm.ADMIN, 3, CLIENT);
        RefreshToken saved = captureInsert();
        assertEquals(TokenHashes.sha256Hex(raw), saved.getTokenHash());
        assertNotEquals(raw, saved.getTokenHash());
        assertEquals("admin", saved.getSubjectType());
        assertEquals(3L, saved.getSubjectId());
        assertEquals(36, saved.getFamilyId().length());
        assertEquals(NOW.plusDays(7), saved.getExpiresAt());
        assertEquals("10.0.0.8", saved.getIp());
    }

    @Test
    void rotateMarksOldTokenUsedAndIssuesSameFamily() {
        String raw = TokenHashes.newRefreshToken();
        when(mapper.selectOne(any())).thenReturn(stored(raw, "member", null, null));
        when(mapper.update(isNull(), any())).thenReturn(1);

        RefreshResult result = service.rotate(TokenRealm.MEMBER, raw, CLIENT);

        assertEquals(RefreshResult.Status.ROTATED, result.status());
        assertEquals(9L, result.subjectId());
        RefreshToken next = captureInsert();
        assertEquals("family-1", next.getFamilyId());
        assertEquals(TokenHashes.sha256Hex(result.newRefreshToken()), next.getTokenHash());
        assertEquals(NOW.plusDays(30), next.getExpiresAt());
    }

    @Test
    void malformedTokenNeverTouchesTheDatabase() {
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.MEMBER, "bad", CLIENT).status());
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.MEMBER, null, CLIENT).status());
        verifyNoInteractions(mapper);
    }

    @Test
    void tokenFromOtherRealmIsInvalid() {
        String raw = TokenHashes.newRefreshToken();
        when(mapper.selectOne(any())).thenReturn(stored(raw, "member", null, null));
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.ADMIN, raw, CLIENT).status());
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void reuseAfterGraceRevokesAllTokensOfTheAccount() {
        String raw = TokenHashes.newRefreshToken();
        when(mapper.selectOne(any())).thenReturn(stored(raw, "member", NOW.minusMinutes(5), null));
        RefreshResult result = service.rotate(TokenRealm.MEMBER, raw, CLIENT);
        assertEquals(RefreshResult.Status.INVALID, result.status());
        verify(mapper, times(1)).update(isNull(), any());
        verify(mapper, never()).insert(any(RefreshToken.class));
    }

    @Test
    void reuseWithinGraceOnlyIssuesAccessToken() {
        String raw = TokenHashes.newRefreshToken();
        when(mapper.selectOne(any())).thenReturn(stored(raw, "member", NOW.minusSeconds(3), null));
        RefreshResult result = service.rotate(TokenRealm.MEMBER, raw, CLIENT);
        assertEquals(RefreshResult.Status.ACCESS_ONLY, result.status());
        assertNull(result.newRefreshToken());
        verify(mapper, never()).insert(any(RefreshToken.class));
    }

    @Test
    void losingAConcurrentRotationFallsBackToAccessOnly() {
        String raw = TokenHashes.newRefreshToken();
        RefreshToken token = stored(raw, "admin", null, null);
        when(mapper.selectOne(any())).thenReturn(token);
        when(mapper.update(isNull(), any())).thenReturn(0);
        when(mapper.selectById(token.getId())).thenReturn(stored(raw, "admin", NOW, null));
        assertEquals(RefreshResult.Status.ACCESS_ONLY, service.rotate(TokenRealm.ADMIN, raw, CLIENT).status());

        when(mapper.selectById(token.getId())).thenReturn(stored(raw, "admin", NOW, NOW));
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.ADMIN, raw, CLIENT).status());
    }

    @Test
    void expiredOrRevokedTokensAreInvalid() {
        String raw = TokenHashes.newRefreshToken();
        RefreshToken expired = stored(raw, "member", null, null);
        expired.setExpiresAt(NOW.minusSeconds(1));
        when(mapper.selectOne(any())).thenReturn(expired);
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.MEMBER, raw, CLIENT).status());

        when(mapper.selectOne(any())).thenReturn(stored(raw, "member", null, NOW.minusDays(1)));
        assertEquals(RefreshResult.Status.INVALID, service.rotate(TokenRealm.MEMBER, raw, CLIENT).status());
        verify(mapper, never()).update(any(), any());
    }

    private RefreshToken captureInsert() {
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(mapper).insert(captor.capture());
        assertNotNull(captor.getValue());
        return captor.getValue();
    }

    private static RefreshToken stored(String raw, String realm, LocalDateTime usedAt, LocalDateTime revokedAt) {
        RefreshToken t = new RefreshToken();
        t.setId(100L);
        t.setSubjectType(realm);
        t.setSubjectId(9L);
        t.setTokenHash(TokenHashes.sha256Hex(raw));
        t.setFamilyId("family-1");
        t.setExpiresAt(NOW.plusDays(10));
        t.setUsedAt(usedAt);
        t.setRevokedAt(revokedAt);
        return t;
    }
}
