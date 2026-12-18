package com.gymbooking.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class WechatAuthClient {

    private static final Logger log = LoggerFactory.getLogger(WechatAuthClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String appId;
    private final String appSecret;
    private final String jscode2SessionUrl;

    public WechatAuthClient(
            ObjectMapper objectMapper,
            @Value("${app.wechat.app-id:}") String appId,
            @Value("${app.wechat.app-secret:}") String appSecret,
            @Value("${app.wechat.jscode2session-url:https://api.weixin.qq.com/sns/jscode2session}") String jscode2SessionUrl
    ) {
        this.restClient = RestClient.create();
        this.objectMapper = objectMapper;
        this.appId = appId;
        this.appSecret = appSecret;
        this.jscode2SessionUrl = jscode2SessionUrl;
    }

    public String exchangeCodeForOpenid(String jsCode) {
        if (jsCode == null || jsCode.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信登录凭证 code 不能为空");
        }
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "服务端尚未配置微信 AppID/AppSecret，无法完成微信登录");
        }

        URI uri = UriComponentsBuilder.fromUriString(jscode2SessionUrl)
                .queryParam("appid", appId)
                .queryParam("secret", appSecret)
                .queryParam("js_code", jsCode.trim())
                .queryParam("grant_type", "authorization_code")
                .build(true)
                .toUri();

        String body;
        try {
            body = restClient.get().uri(uri).retrieve().body(String.class);
        } catch (Exception ex) {
            log.warn("WeChat jscode2session request failed: {}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信身份核验服务暂不可用，请稍后重试");
        }

        try {
            JsonNode node = objectMapper.readTree(body);
            int errCode = node.path("errcode").asInt(0);
            String openid = node.path("openid").asText("");
            if (errCode != 0 || openid.isBlank()) {
                log.warn("WeChat jscode2session rejected with errcode={}", errCode);
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "微信登录凭证无效或已过期，请重新登录");
            }
            return openid;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse WeChat jscode2session response");
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信身份核验响应解析失败");
        }
    }
}
