package org.sgaa.wechat.controller;

import java.util.Map;
import java.util.UUID;

import org.sgaa.common.ApiResponse;
import org.sgaa.wechat.service.WechatIdentity;
import org.sgaa.wechat.service.WechatTicketService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 仅供开发联调：微信测试号接通之前，模拟“扫码关联微信”，生成一个虚构 openid 的微信身份凭据，
 * 用来走通认证申请流程。
 *
 * <p>只有本机 dev 环境显式设置 {@code SGAA_WECHAT_SIMULATE=true} 时才注册。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@Profile("dev")
@ConditionalOnProperty(name = "sgaa.wechat.dev-simulate", havingValue = "true")
public class DevWechatController {

    private final WechatTicketService tickets;

    @PostConstruct
    void warn() {
        log.warn("已打开微信扫码模拟（SGAA_WECHAT_SIMULATE=true）：任何人都能不经微信提交认证申请，只能在本机开发时使用");
    }

    @PostMapping("/dev/wechat-ticket")
    public ApiResponse<Map<String, String>> simulateScan() {
        String openid = "dev_" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        return ApiResponse.ok(Map.of("wechatTicket", tickets.issue(new WechatIdentity(openid, null, true))));
    }
}
