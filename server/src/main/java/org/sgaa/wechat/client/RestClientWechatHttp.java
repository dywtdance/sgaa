package org.sgaa.wechat.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 用 Spring RestClient（底层 JDK HttpClient）调微信接口。连接 5 秒、读取 10 秒超时：
 * 有些调用发生在用户请求里（如扫码登录），不能让微信那边的慢拖住网站。
 */
@Component
public class RestClientWechatHttp implements WechatHttp {

    private final RestClient client;

    public RestClientWechatHttp() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String get(String url) {
        try {
            return client.get().uri(URI.create(url)).retrieve().body(String.class);
        } catch (RestClientException e) {
            throw new WechatApiException("连不上微信服务器：" + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public String postJson(String url, String json) {
        try {
            return client.post().uri(URI.create(url)).contentType(MediaType.APPLICATION_JSON).body(json).retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            throw new WechatApiException("连不上微信服务器：" + e.getClass().getSimpleName(), e);
        }
    }
}
