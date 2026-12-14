package org.sgaa.wechat.controller;

import org.sgaa.wechat.service.WechatInboundService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * 微信服务器回调（/api/wechat/callback，不需要登录，config.SecurityConfig）。这个地址填到公众号后台
 * “基本配置 → 服务器配置 → 服务器地址（URL）”，后台「微信配置」页上显示完整地址。
 * 返回纯文本：地址校验返回 echostr，推送返回 success。
 */
@RestController
@RequestMapping("/wechat/callback")
@RequiredArgsConstructor
public class WechatCallbackController {

    private static final String TEXT = "text/plain;charset=UTF-8";

    private final WechatInboundService inbound;

    @GetMapping(produces = TEXT)
    public String verify(@RequestParam String signature, @RequestParam String timestamp, @RequestParam String nonce,
            @RequestParam String echostr) {
        return inbound.verifyUrl(signature, timestamp, nonce, echostr);
    }

    @PostMapping(produces = TEXT)
    public String receive(@RequestParam String signature, @RequestParam String timestamp, @RequestParam String nonce,
            @RequestParam(name = "encrypt_type", required = false) String encryptType,
            @RequestParam(name = "msg_signature", required = false) String msgSignature,
            @RequestBody String body) {
        return inbound.receive(signature, timestamp, nonce, encryptType, msgSignature, body);
    }
}
