package org.sgaa.wechat.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.crypto.SecretCipher;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.sgaa.wechat.dto.WechatConfigDto;
import org.sgaa.wechat.entity.WechatConfig;
import org.sgaa.wechat.entity.WechatEvent;
import org.sgaa.wechat.mapper.WechatConfigMapper;
import org.sgaa.wechat.mapper.WechatEventMapper;
import org.sgaa.wechat.rule.WechatConfigRules;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.extern.slf4j.Slf4j;

/**
 * 微信公众号参数（表 wechat_config，docs/database.md 第 7 节 2026-12-14）：后台「微信配置」维护，保存后立即生效。
 *
 * <p>解密后的参数缓存在内存里（单台服务器），保存时刷新缓存，并发布 {@link WechatConfigChangedEvent}，
 * 让 access_token 等缓存跟着作废。密钥从不回显，也不写进操作日志。
 */
@Slf4j
@Service
public class WechatConfigService {

    static final String P_APP_SECRET = "wechat.app_secret";
    static final String P_TOKEN = "wechat.token";
    static final String P_AES_KEY = "wechat.aes_key";
    static final String CALLBACK_PATH = "/api/wechat/callback";

    private final WechatConfigMapper mapper;
    private final WechatEventMapper eventMapper;
    private final SecretCipher cipher;
    private final OperationLogService operationLog;
    private final ApplicationEventPublisher events;
    private final String publicBaseUrl;

    private volatile Optional<WechatSettings> cache;
    private volatile String problem;

    public WechatConfigService(WechatConfigMapper mapper, WechatEventMapper eventMapper, SecretCipher cipher,
            OperationLogService operationLog, ApplicationEventPublisher events,
            @Value("${sgaa.public-base-url}") String publicBaseUrl) {
        this.mapper = mapper;
        this.eventMapper = eventMapper;
        this.cipher = cipher;
        this.operationLog = operationLog;
        this.events = events;
        this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                : publicBaseUrl;
    }

    /** 当前参数；AppID 或 AppSecret 没配、或密文解不开时为空。 */
    public Optional<WechatSettings> current() {
        Optional<WechatSettings> c = cache;
        if (c == null) {
            c = reload();
        }
        return c;
    }

    /** 没配置时抛出 {@link ErrorCode#WECHAT_UNAVAILABLE}。 */
    public WechatSettings require() {
        return current().orElseThrow(() -> new BizException(ErrorCode.WECHAT_UNAVAILABLE, "微信功能还没有配置好"));
    }

    public WechatConfigDto.View view() {
        WechatConfig row = row();
        current();
        WechatEvent last = eventMapper.selectOne(new LambdaQueryWrapper<WechatEvent>()
                .select(WechatEvent::getId, WechatEvent::getCreateTime)
                .orderByDesc(WechatEvent::getId)
                .last("LIMIT 1"));
        return new WechatConfigDto.View(row.getAppId(), row.getAppSecretEnc() != null, row.getTokenEnc() != null,
                row.getAesKeyEnc() != null, row.getEncryptMode(), publicBaseUrl + CALLBACK_PATH, cipher.available(),
                problem, last == null ? null : last.getCreateTime());
    }

    /** 保存。密钥类字段留空表示不修改。 */
    public void update(WechatConfigDto.UpdateRequest req, AdminPrincipal me, ClientInfo client) {
        WechatConfig row = row();
        String appId = TextRules.trim(req.appId());
        String appSecret = TextRules.trim(req.appSecret());
        String token = TextRules.trim(req.token());
        String aesKey = TextRules.trim(req.encodingAesKey());
        String mode = TextRules.isBlank(req.encryptMode()) ? WechatConfigRules.MODE_PLAIN : req.encryptMode().trim();

        require(WechatConfigRules.checkAppId(appId));
        require(WechatConfigRules.checkMode(mode));
        boolean appIdChanged = !Objects.equals(appId, row.getAppId());
        if (appSecret.isEmpty() && (row.getAppSecretEnc() == null || appIdChanged)) {
            throw BizException.badRequest(appIdChanged && row.getAppId() != null ? "更换 AppID 时要同时填写新的 AppSecret"
                    : "请填写 AppSecret");
        }
        if (token.isEmpty() && row.getTokenEnc() == null) {
            throw BizException.badRequest("请填写 Token");
        }
        if (WechatConfigRules.MODE_SAFE.equals(mode) && aesKey.isEmpty() && row.getAesKeyEnc() == null) {
            throw BizException.badRequest("安全模式要填写 EncodingAESKey");
        }
        if (!appSecret.isEmpty()) {
            require(WechatConfigRules.checkAppSecret(appSecret));
        }
        if (!token.isEmpty()) {
            require(WechatConfigRules.checkToken(token));
        }
        if (!aesKey.isEmpty()) {
            require(WechatConfigRules.checkAesKey(aesKey));
        }
        if ((!appSecret.isEmpty() || !token.isEmpty() || !aesKey.isEmpty()) && !cipher.available()) {
            throw new BizException(ErrorCode.WECHAT_UNAVAILABLE, "服务器没有配置 SGAA_SECRET_KEY，不能保存密钥，请联系运维");
        }

        List<String> changed = new ArrayList<>();
        String oldAppId = row.getAppId();
        row.setAppId(appId);
        row.setEncryptMode(mode);
        if (!appSecret.isEmpty()) {
            row.setAppSecretEnc(cipher.encrypt(appSecret, P_APP_SECRET));
            changed.add("appSecret");
        }
        if (!token.isEmpty()) {
            row.setTokenEnc(cipher.encrypt(token, P_TOKEN));
            changed.add("token");
        }
        if (!aesKey.isEmpty()) {
            row.setAesKeyEnc(cipher.encrypt(aesKey, P_AES_KEY));
            changed.add("encodingAesKey");
        }
        mapper.updateById(row);
        reload();
        events.publishEvent(new WechatConfigChangedEvent(oldAppId, appId));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("appId", appId);
        detail.put("encryptMode", mode);
        detail.put("changedSecrets", changed);
        operationLog.record(me.id(), "wechat", "update", "wechat_config", WechatConfig.SINGLETON_ID, detail, client);
        log.info("修改微信配置 appId={} mode={} changed={} by admin:{}", appId, mode, changed, me.id());
    }

    /** 重新读库并解密。解不开（主密钥换过、密文被改）时记下原因，参数按没配置处理。 */
    synchronized Optional<WechatSettings> reload() {
        WechatConfig row = row();
        Optional<WechatSettings> loaded = Optional.empty();
        String error = null;
        if (row.getAppId() != null && row.getAppSecretEnc() != null) {
            try {
                loaded = Optional.of(new WechatSettings(row.getAppId(),
                        cipher.decrypt(row.getAppSecretEnc(), P_APP_SECRET),
                        row.getTokenEnc() == null ? null : cipher.decrypt(row.getTokenEnc(), P_TOKEN),
                        row.getAesKeyEnc() == null ? null : cipher.decrypt(row.getAesKeyEnc(), P_AES_KEY),
                        row.getEncryptMode()));
            } catch (IllegalStateException e) {
                error = e.getMessage() + "。请重新填写 AppSecret、Token 和 EncodingAESKey";
                log.error("微信配置无法解密：{}", e.getMessage());
            }
        }
        problem = error;
        cache = loaded;
        return loaded;
    }

    private WechatConfig row() {
        WechatConfig row = mapper.selectById(WechatConfig.SINGLETON_ID);
        if (row == null) {
            // V4 脚本已插入这一行；被手工删掉时补回
            row = new WechatConfig();
            row.setId(WechatConfig.SINGLETON_ID);
            row.setEncryptMode(WechatConfigRules.MODE_PLAIN);
            mapper.insert(row);
        }
        return row;
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
