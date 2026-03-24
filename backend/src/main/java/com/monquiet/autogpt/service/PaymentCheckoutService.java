package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.dto.PaymentCheckoutRequest;
import com.monquiet.autogpt.dto.PaymentCheckoutResponse;
import com.monquiet.autogpt.dto.SyncTokenRequest;
import com.monquiet.autogpt.dto.SyncTokenResponse;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;

@Service
@Slf4j
public class PaymentCheckoutService {

    private static final String CHECKOUT_URL = "https://chatgpt.com/backend-api/payments/checkout";
    private static final String TEAM_CHECKOUT_PREFIX = "https://chatgpt.com/checkout/openai_llc/";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final String DEFAULT_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.3.1 Safari/605.1.15";
    private static final String DEFAULT_ACCEPT_LANGUAGE = "zh-CN,zh;q=0.9,en;q=0.8";

    @Autowired
    private SyncTokenService syncTokenService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultClient;

    public PaymentCheckoutResponse createPlusCheckout(Long userId, PaymentCheckoutRequest request) {
        String body = "{\"plan_type\":\"plus\",\"checkout_ui_mode\":\"hosted\",\"cancel_url\":\"https://chatgpt.com/\",\"success_url\":\"https://chatgpt.com/\"}";
        JsonNode json = executeCheckout(userId, request, body);
        String url = json.has("url") ? json.get("url").asText("") : "";
        if (!StringUtils.hasText(url)) {
            throw new IllegalArgumentException(pickDetail(json, "生成 Plus 支付链接失败"));
        }
        return PaymentCheckoutResponse.builder().url(url).build();
    }

    public PaymentCheckoutResponse createTeamCheckout(Long userId, PaymentCheckoutRequest request) {
        String body = "{\"plan_name\":\"chatgptteamplan\",\"team_plan_data\":{\"workspace_name\":\"MyTeam\",\"price_interval\":\"month\",\"seat_quantity\":5},\"promo_campaign\":{\"promo_campaign_id\":\"team-1-month-free\",\"is_coupon_from_query_param\":true},\"checkout_ui_mode\":\"custom\"}";
        JsonNode json = executeCheckout(userId, request, body);
        String sessionId = json.has("checkout_session_id") ? json.get("checkout_session_id").asText("") : "";
        if (!StringUtils.hasText(sessionId)) {
            throw new IllegalArgumentException(pickDetail(json, "生成 Team 付款入口失败"));
        }
        return PaymentCheckoutResponse.builder().url(TEAM_CHECKOUT_PREFIX + sessionId).build();
    }

    public PaymentCheckoutResponse createTeamCheckoutWithAccessToken(Long userId, String accessToken) {
        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("access_token 缺失");
        }
        String body = "{\"plan_name\":\"chatgptteamplan\",\"team_plan_data\":{\"workspace_name\":\"MyTeam\",\"price_interval\":\"month\",\"seat_quantity\":5},\"promo_campaign\":{\"promo_campaign_id\":\"team-1-month-free\",\"is_coupon_from_query_param\":true},\"checkout_ui_mode\":\"custom\"}";
        JsonNode json = executeCheckoutWithToken(userId, accessToken, body);
        String sessionId = json.has("checkout_session_id") ? json.get("checkout_session_id").asText("") : "";
        if (!StringUtils.hasText(sessionId)) {
            throw new IllegalArgumentException(pickDetail(json, "生成 Team 付款入口失败"));
        }
        return PaymentCheckoutResponse.builder().url(TEAM_CHECKOUT_PREFIX + sessionId).build();
    }

    private JsonNode executeCheckout(Long userId, PaymentCheckoutRequest request, String body) {
        SyncTokenRequest tokenRequest = SyncTokenRequest.builder()
                .accountId(request != null ? request.getAccountId() : null)
                .email(request != null ? request.getEmail() : null)
                .forceRefresh(request != null ? request.getForceRefresh() : null)
                .build();
        SyncTokenResponse tokenResponse = syncTokenService.getAccessToken(userId, tokenRequest);
        String token = tokenResponse.getAccessToken();
        if (!StringUtils.hasText(token)) {
            throw new IllegalArgumentException("access_token 缺失");
        }

        return executeCheckoutWithToken(userId, token, body);
    }

    private JsonNode executeCheckoutWithToken(Long userId, String token, String body) {
        String proxyUrl = userConfigService.getProxyUrl(userId);
        OkHttpClient client = withProxy(defaultClient, proxyUrl);
        Request requestObj = new Request.Builder()
                .url(CHECKOUT_URL)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Accept-Language", DEFAULT_ACCEPT_LANGUAGE)
                .header("Origin", "https://chatgpt.com")
                .header("Referer", "https://chatgpt.com/")
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(body, JSON))
                .build();

        try (Response response = client.newCall(requestObj).execute()) {
            String raw = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                log.warn("checkout request failed, userId={}, status={}, proxyConfigured={}, body={}, response={}",
                        userId,
                        response.code(),
                        StringUtils.hasText(proxyUrl),
                        body,
                        shrink(raw));
                String detail = extractErrorDetail(raw);
                if (StringUtils.hasText(detail)) {
                    throw new IllegalArgumentException("支付接口请求失败: " + response.code() + " - " + detail);
                }
                throw new IllegalArgumentException("支付接口请求失败: " + response.code());
            }
            log.info("checkout request success, userId={}, proxyConfigured={}, body={}",
                    userId,
                    StringUtils.hasText(proxyUrl),
                    body);
            return objectMapper.readTree(raw);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            throw new IllegalArgumentException("支付接口异常: " + e.getMessage());
        }
    }

    private OkHttpClient withProxy(OkHttpClient base, String proxyUrl) {
        Proxy proxy = buildProxy(proxyUrl);
        if (proxy == null) {
            return base;
        }
        return base.newBuilder().proxy(proxy).build();
    }

    private Proxy buildProxy(String proxyUrl) {
        if (!StringUtils.hasText(proxyUrl)) {
            return null;
        }
        try {
            URI uri = URI.create(proxyUrl.trim());
            String host = uri.getHost();
            int port = uri.getPort();
            if (!StringUtils.hasText(host) || port <= 0) {
                return null;
            }
            String scheme = uri.getScheme();
            Proxy.Type type;
            if ("socks".equalsIgnoreCase(scheme) || "socks5".equalsIgnoreCase(scheme)) {
                type = Proxy.Type.SOCKS;
            } else if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                type = Proxy.Type.HTTP;
            } else {
                return null;
            }
            return new Proxy(type, new InetSocketAddress(host, port));
        } catch (Exception e) {
            return null;
        }
    }

    private String pickDetail(JsonNode json, String fallback) {
        if (json == null) {
            return fallback;
        }
        if (json.has("detail")) {
            return json.get("detail").asText(fallback);
        }
        if (json.has("message")) {
            return json.get("message").asText(fallback);
        }
        return fallback;
    }

    private String extractErrorDetail(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            JsonNode json = objectMapper.readTree(raw);
            if (json.has("detail") && StringUtils.hasText(json.get("detail").asText())) {
                return json.get("detail").asText();
            }
            if (json.has("message") && StringUtils.hasText(json.get("message").asText())) {
                return json.get("message").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String shrink(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 500) {
            return normalized;
        }
        return normalized.substring(0, 500) + "...";
    }
}
