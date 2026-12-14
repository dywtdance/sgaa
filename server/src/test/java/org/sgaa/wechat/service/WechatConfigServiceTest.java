package org.sgaa.wechat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Base64;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.crypto.SecretCipher;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.sgaa.wechat.dto.WechatConfigDto;
import org.sgaa.wechat.entity.WechatConfig;
import org.sgaa.wechat.entity.WechatEvent;
import org.sgaa.wechat.mapper.WechatConfigMapper;
import org.sgaa.wechat.mapper.WechatEventMapper;
import org.springframework.context.ApplicationEventPublisher;

/** 微信配置的保存、加密与立即生效。AppID、密钥均为虚构。 */
class WechatConfigServiceTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String APP_ID = "wx0123456789abcdef";
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final String AES = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    private static final AdminPrincipal ME = new AdminPrincipal(1, "admin", "管理员", false, Set.of("wechat:config"));
    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.2", "JUnit");

    private final WechatConfigMapper mapper = mock(WechatConfigMapper.class);
    private final WechatEventMapper eventMapper = mock(WechatEventMapper.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final SecretCipher cipher = new SecretCipher(KEY);
    private WechatConfig row;

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(WechatConfig.class, WechatEvent.class);
    }

    @BeforeEach
    void setUp() {
        row = new WechatConfig();
        row.setId(1L);
        row.setEncryptMode("plain");
        when(mapper.selectById(1L)).thenAnswer(inv -> row);
    }

    private WechatConfigService service(SecretCipher c) {
        return new WechatConfigService(mapper, eventMapper, c, operationLog, events, "http://203.0.113.10/");
    }

    @Test
    void firstSaveEncryptsSecretsAndTakesEffectImmediately() {
        WechatConfigService service = service(cipher);
        assertTrue(service.current().isEmpty());

        service.update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "sgaaToken2026", "", "plain"), ME, CLIENT);

        assertFalse(row.getAppSecretEnc().contains(SECRET), "库里只有密文");
        assertTrue(row.getAppSecretEnc().startsWith("v1:"));
        WechatSettings s = service.current().orElseThrow();
        assertEquals(SECRET, s.appSecret());
        assertEquals("sgaaToken2026", s.token());
        assertNull(s.aesKey());
        assertFalse(s.toString().contains(SECRET), "toString 不带密钥");
        verify(events).publishEvent(new WechatConfigChangedEvent(null, APP_ID));
        ArgumentCaptor<Object> detail = ArgumentCaptor.forClass(Object.class);
        verify(operationLog).record(eq(1L), eq("wechat"), eq("update"), eq("wechat_config"), eq(1L), detail.capture(),
                eq(CLIENT));
        assertFalse(detail.getValue().toString().contains(SECRET), "操作日志里没有密钥");

        WechatConfigDto.View view = service.view();
        assertTrue(view.appSecretSet());
        assertTrue(view.tokenSet());
        assertFalse(view.aesKeySet());
        assertEquals("http://203.0.113.10/api/wechat/callback", view.callbackUrl());
    }

    @Test
    void blankSecretsKeepTheOldOnesButChangingAppIdNeedsANewSecret() {
        WechatConfigService service = service(cipher);
        service.update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "sgaaToken2026", AES, "safe"), ME, CLIENT);
        String sealedSecret = row.getAppSecretEnc();

        service.update(new WechatConfigDto.UpdateRequest(APP_ID, "", "", "", "safe"), ME, CLIENT);
        assertEquals(sealedSecret, row.getAppSecretEnc(), "留空不修改");
        assertEquals(AES, service.current().orElseThrow().aesKey());

        assertEquals("更换 AppID 时要同时填写新的 AppSecret", assertThrows(BizException.class,
                () -> service.update(new WechatConfigDto.UpdateRequest("wxfedcba9876543210", "", "", "", "safe"), ME,
                        CLIENT)).getMessage());
    }

    @Test
    void validationAndMissingMasterKey() {
        WechatConfigService service = service(cipher);
        assertThrows(BizException.class,
                () -> service.update(new WechatConfigDto.UpdateRequest("wx123", SECRET, "sgaaToken2026", "", "plain"), ME, CLIENT));
        assertEquals("请填写 Token", assertThrows(BizException.class,
                () -> service.update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "", "", "plain"), ME, CLIENT))
                .getMessage());
        assertEquals("安全模式要填写 EncodingAESKey", assertThrows(BizException.class,
                () -> service.update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "sgaaToken2026", "", "safe"), ME,
                        CLIENT)).getMessage());

        BizException noKey = assertThrows(BizException.class, () -> service(new SecretCipher(""))
                .update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "sgaaToken2026", "", "plain"), ME, CLIENT));
        assertEquals(ErrorCode.WECHAT_UNAVAILABLE, noKey.getErrorCode());
        verify(mapper, never()).updateById(any(WechatConfig.class));
        verify(operationLog, never()).record(anyLong(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void undecryptableConfigIsReportedNotCrashed() {
        service(cipher).update(new WechatConfigDto.UpdateRequest(APP_ID, SECRET, "sgaaToken2026", "", "plain"), ME, CLIENT);
        byte[] other = new byte[32];
        other[0] = 7;
        WechatConfigService rotated = service(new SecretCipher(Base64.getEncoder().encodeToString(other)));

        assertTrue(rotated.current().isEmpty());
        assertTrue(rotated.view().problem().contains("重新填写"));
        assertEquals(ErrorCode.WECHAT_UNAVAILABLE, assertThrows(BizException.class, rotated::require).getErrorCode());
    }
}
