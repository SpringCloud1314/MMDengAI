package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.dto.AccountPoolEnterResultDTO;
import com.monquiet.autogpt.dto.OpenAiWebLoginStartResponse;
import com.monquiet.autogpt.dto.OpenAiWebLoginStatusResponse;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class OpenAiWebLoginService {

    private static final String IMPORT_SOURCE = "oauth-web";
    private static final String IMPORT_STATUS = "IMPORTED";
    private static final String IMPORT_PASSWORD = "OAUTH_WEB_IMPORTED";
    private static final String AUTH_URL = "https://auth.openai.com/oauth/authorize";
    private static final String TOKEN_URL = "https://auth.openai.com/oauth/token";
    private static final String CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann";
    private static final String REDIRECT_URI = "http://localhost:1455/auth/callback";
    private static final Duration SESSION_TTL = Duration.ofMinutes(10);
    private static final MediaType FORM = MediaType.get("application/x-www-form-urlencoded");

    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private UserAccountService userAccountService;

    public OpenAiWebLoginStartResponse start(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("用户未登录");
        }
        purgeExpired();

        String state = randomUrlSafe(24);
        String verifier = randomUrlSafe(64);
        String challenge = sha256UrlSafe(verifier);
        Instant now = Instant.now();
        Instant expiresAt = now.plus(SESSION_TTL);

        Session session = new Session(userId, state, verifier, now, expiresAt);
        sessions.put(state, session);

        String authUrl = AUTH_URL
                + "?client_id=" + urlEncode(CLIENT_ID)
                + "&response_type=code"
                + "&redirect_uri=" + urlEncode(REDIRECT_URI)
                + "&scope=" + urlEncode("openid email profile offline_access")
                + "&state=" + urlEncode(state)
                + "&code_challenge=" + urlEncode(challenge)
                + "&code_challenge_method=S256"
                + "&prompt=login"
                + "&id_token_add_organizations=true"
                + "&codex_cli_simplified_flow=true";

        return OpenAiWebLoginStartResponse.builder()
                .state(state)
                .authUrl(authUrl)
                .expiresAt(formatInstant(expiresAt))
                .build();
    }

    public OpenAiWebLoginStatusResponse submitCallbackUrl(Long userId, String state, String redirectUrl) {
        Session session = requireOwnedSession(userId, state);
        if (!session.isPending()) {
            return toStatusResponse(session);
        }

        CallbackPayload payload = parseCallbackPayload(redirectUrl);
        if (!StringUtils.hasText(payload.state)) {
            session.fail("回调 URL 缺少 state");
            return toStatusResponse(session);
        }
        if (!payload.state.equals(session.getState())) {
            session.fail("回调 state 与当前授权会话不匹配");
            return toStatusResponse(session);
        }
        if (StringUtils.hasText(payload.error)) {
            session.fail("授权失败: " + payload.error);
            return toStatusResponse(session);
        }
        if (!StringUtils.hasText(payload.code)) {
            session.fail("回调 URL 缺少 code");
            return toStatusResponse(session);
        }

        try {
            exchangeCode(session, payload.code.trim());
            persistSessionAccount(session);
            session.succeed();
        } catch (Exception e) {
            String message = StringUtils.hasText(e.getMessage()) ? e.getMessage() : "授权码交换失败";
            log.warn("submit callback url failed, state={}, message={}", state, message);
            session.fail(message);
        }
        return toStatusResponse(session);
    }

    public OpenAiWebLoginStatusResponse getStatus(Long userId, String state) {
        if (!StringUtils.hasText(state)) {
            throw new IllegalArgumentException("state 不能为空");
        }
        purgeExpired();

        Session session = requireOwnedSession(userId, state);
        return toStatusResponse(session);
    }

    public String handleCallback(String state, String code, String error, String errorDescription) {
        purgeExpired();
        Session session = sessions.get(state);
        if (session == null) {
            return renderResultPage("登录会话已过期", "请回到原页面重新发起 ChatGPT 登录。", false);
        }

        if (!session.isPending()) {
            return renderResultPage("登录结果已处理", session.messageOrDefault(), session.isSuccess());
        }

        if (StringUtils.hasText(error)) {
            String message = StringUtils.hasText(errorDescription) ? errorDescription : error;
            session.fail("登录失败: " + message);
            return renderResultPage("登录失败", message, false);
        }
        if (!StringUtils.hasText(code)) {
            session.fail("登录失败: 缺少授权码");
            return renderResultPage("登录失败", "缺少授权码，请重新尝试。", false);
        }

        try {
            exchangeCode(session, code.trim());
            persistSessionAccount(session);
            session.succeed();
            return renderResultPage("登录成功", session.successDescription(), true);
        } catch (Exception e) {
            String message = StringUtils.hasText(e.getMessage()) ? e.getMessage() : "授权码交换失败";
            log.warn("openai web login callback failed, state={}, message={}", state, message);
            session.fail("登录失败: " + message);
            return renderResultPage("登录失败", message, false);
        }
    }

    private void exchangeCode(Session session, String code) throws Exception {
        String form = "grant_type=authorization_code"
                + "&client_id=" + urlEncode(CLIENT_ID)
                + "&code=" + urlEncode(code)
                + "&redirect_uri=" + urlEncode(REDIRECT_URI)
                + "&code_verifier=" + urlEncode(session.getCodeVerifier());

        Request request = new Request.Builder()
                .url(TOKEN_URL)
                .header("Accept", "application/json")
                .post(RequestBody.create(form, FORM))
                .build();

        OkHttpClient client = withProxy(defaultClient, userConfigService.getProxyUrl(session.getUserId()));
        try (Response response = client.newCall(request).execute()) {
            String raw = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new IllegalArgumentException("token 交换失败: " + response.code() + " " + shrink(raw));
            }
            JsonNode json = objectMapper.readTree(raw);
            session.setTokenJson(buildTokenConfig(json));
            session.setEmail(extractEmail(json));
            session.setAccountId(extractAccountId(json));
            session.setUpdatedAt(Instant.now());
        }
    }

    private Session requireOwnedSession(Long userId, String state) {
        Session session = sessions.get(state.trim());
        if (session == null) {
            throw new IllegalArgumentException("授权会话不存在或已过期");
        }
        if (!session.getUserId().equals(userId)) {
            throw new IllegalArgumentException("无权访问该授权会话");
        }
        return session;
    }

    private CallbackPayload parseCallbackPayload(String redirectUrl) {
        if (!StringUtils.hasText(redirectUrl)) {
            throw new IllegalArgumentException("回调 URL 不能为空");
        }
        String raw = redirectUrl.trim();
        try {
            URI uri = URI.create(raw);
            String query = uri.getRawQuery();
            if (!StringUtils.hasText(query) && raw.contains("?")) {
                query = raw.substring(raw.indexOf('?') + 1);
            }
            if (!StringUtils.hasText(query)) {
                throw new IllegalArgumentException("回调 URL 缺少查询参数");
            }
            Map<String, String> params = splitQuery(query);
            return new CallbackPayload(params.get("state"), params.get("code"), pickError(params));
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            throw new IllegalArgumentException("回调 URL 解析失败");
        }
    }

    private Map<String, String> splitQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            if (!StringUtils.hasText(pair)) {
                continue;
            }
            String[] parts = pair.split("=", 2);
            String key = java.net.URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1 ? java.net.URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            map.put(key, value);
        }
        return map;
    }

    private String pickError(Map<String, String> params) {
        String error = params.get("error");
        if (StringUtils.hasText(error)) {
            String description = params.get("error_description");
            return StringUtils.hasText(description) ? error + " - " + description : error;
        }
        return null;
    }

    private String buildTokenConfig(JsonNode json) throws Exception {
        String accessToken = json.path("access_token").asText("");
        String refreshToken = json.path("refresh_token").asText("");
        String idToken = json.path("id_token").asText("");
        int expiresIn = json.path("expires_in").asInt(0);

        JsonNode claims = parseJwtClaims(idToken);
        String email = claims.path("email").asText("");
        String accountId = pickAccountId(claims);
        if (!StringUtils.hasText(accountId)) {
            accountId = pickAccountId(parseJwtClaims(accessToken));
        }

        Instant now = Instant.now();
        Instant expired = now.plusSeconds(Math.max(expiresIn, 0));

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("id_token", idToken);
        config.put("access_token", accessToken);
        config.put("refresh_token", refreshToken);
        config.put("account_id", accountId);
        config.put("last_refresh", formatInstant(now));
        config.put("email", email);
        config.put("type", "codex");
        config.put("expired", formatInstant(expired));
        return objectMapper.writeValueAsString(config);
    }

    private String extractEmail(JsonNode json) {
        JsonNode claims = parseJwtClaims(json.path("id_token").asText(""));
        if (claims.has("email")) {
            return claims.path("email").asText("");
        }
        return "";
    }

    private String extractAccountId(JsonNode json) {
        JsonNode idClaims = parseJwtClaims(json.path("id_token").asText(""));
        String accountId = pickAccountId(idClaims);
        if (StringUtils.hasText(accountId)) {
            return accountId;
        }
        JsonNode accessClaims = parseJwtClaims(json.path("access_token").asText(""));
        return pickAccountId(accessClaims);
    }

    private String pickAccountId(JsonNode claims) {
        JsonNode auth = claims.path("https://api.openai.com/auth");
        if (auth.has("chatgpt_account_id")) {
            return auth.path("chatgpt_account_id").asText("");
        }
        return "";
    }

    private JsonNode parseJwtClaims(String token) {
        if (!StringUtils.hasText(token)) {
            return objectMapper.createObjectNode();
        }
        String[] parts = token.split("\\.");
        if (parts.length < 2) {
            return objectMapper.createObjectNode();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(padBase64(parts[1]));
            return objectMapper.readTree(new String(decoded, StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
    }

    private OpenAiWebLoginStatusResponse toStatusResponse(Session session) {
        return OpenAiWebLoginStatusResponse.builder()
                .state(session.getState())
                .status(session.getStatus().name())
                .email(session.getEmail())
                .accountId(session.getAccountId())
                .recordId(session.getRecordId())
                .persisted(session.getPersisted())
                .enteredPool(session.getEnteredPool())
                .poolState(session.getPoolState())
                .errorMessage(session.getErrorMessage())
                .createdAt(formatInstant(session.getCreatedAt()))
                .updatedAt(formatInstant(session.getUpdatedAt()))
                .expiresAt(formatInstant(session.getExpiresAt()))
                .build();
    }

    private void persistSessionAccount(Session session) {
        if (session == null) {
            throw new IllegalArgumentException("授权会话不存在");
        }
        if (!StringUtils.hasText(session.getTokenJson())) {
            throw new IllegalArgumentException("授权成功但 token 数据为空");
        }
        if (!StringUtils.hasText(session.getEmail())) {
            throw new IllegalArgumentException("授权成功但未解析到邮箱");
        }

        Long recordId = userAccountService.upsertImportedTokenAccount(
                session.getUserId(),
                session.getEmail(),
                IMPORT_PASSWORD,
                session.getTokenJson(),
                IMPORT_STATUS,
                IMPORT_SOURCE
        );
        AccountPoolEnterResultDTO enterResult = userAccountService.enterAccountsToPool(
                session.getUserId(),
                java.util.List.of(recordId),
                IMPORT_SOURCE
        );

        session.setRecordId(recordId);
        session.setPersisted(true);
        session.setEnteredPool(enterResult != null && enterResult.getPooledAccountIds() != null
                && enterResult.getPooledAccountIds().contains(recordId));
        session.setPoolState(session.getEnteredPool() ? "ACTIVE" : null);
        session.setUpdatedAt(Instant.now());
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(entry -> entry.getValue().getExpiresAt().isBefore(now));
    }

    private String randomUrlSafe(int bytes) {
        byte[] raw = new byte[bytes];
        secureRandom.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private String sha256UrlSafe(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception e) {
            throw new IllegalArgumentException("生成 code_challenge 失败");
        }
    }

    private String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String formatInstant(Instant instant) {
        return instant == null ? null : DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    private String padBase64(String raw) {
        int remainder = raw.length() % 4;
        if (remainder == 0) {
            return raw;
        }
        return raw + "====".substring(remainder);
    }

    private String renderResultPage(String title, String description, boolean success) {
        String safeTitle = escapeHtml(title);
        String safeDescription = escapeHtml(description);
        String accent = success ? "#166534" : "#991b1b";
        String bg = success ? "#dcfce7" : "#fee2e2";
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\" />"
                + "<title>" + safeTitle + "</title>"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />"
                + "<script>setTimeout(function(){window.close();},5000);</script>"
                + "</head><body style=\"margin:0;background:#f8fafc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;\">"
                + "<div style=\"max-width:560px;margin:48px auto;padding:24px;border-radius:18px;background:white;box-shadow:0 10px 30px rgba(15,23,42,.08)\">"
                + "<div style=\"display:inline-block;padding:6px 10px;border-radius:999px;background:" + bg + ";color:" + accent + ";font-size:12px;font-weight:600;\">OpenAI Web Login</div>"
                + "<h1 style=\"margin:16px 0 8px;font-size:26px;color:#0f172a;\">" + safeTitle + "</h1>"
                + "<p style=\"margin:0;color:#475569;line-height:1.7;\">" + safeDescription + "</p>"
                + "<p style=\"margin:20px 0 0;color:#64748b;font-size:14px;\">此窗口会在 5 秒后自动关闭。</p>"
                + "</div></body></html>";
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String shrink(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 180) {
            return normalized;
        }
        return normalized.substring(0, 180) + "...";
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
            if (!StringUtils.hasText(uri.getHost()) || uri.getPort() <= 0) {
                return null;
            }
            Proxy.Type type = ("socks".equalsIgnoreCase(uri.getScheme()) || "socks5".equalsIgnoreCase(uri.getScheme()))
                    ? Proxy.Type.SOCKS
                    : Proxy.Type.HTTP;
            return new Proxy(type, new InetSocketAddress(uri.getHost(), uri.getPort()));
        } catch (Exception ignored) {
            return null;
        }
    }

    private enum Status {
        PENDING,
        SUCCESS,
        ERROR
    }

    @Getter
    private static class CallbackPayload {
        private final String state;
        private final String code;
        private final String error;

        private CallbackPayload(String state, String code, String error) {
            this.state = state;
            this.code = code;
            this.error = error;
        }
    }

    @Getter
    private static class Session {
        private final Long userId;
        private final String state;
        private final String codeVerifier;
        private final Instant createdAt;
        private final Instant expiresAt;

        private volatile Status status = Status.PENDING;
        private volatile String tokenJson;
        private volatile String email;
        private volatile String accountId;
        private volatile Long recordId;
        private volatile Boolean persisted = false;
        private volatile Boolean enteredPool = false;
        private volatile String poolState;
        private volatile String errorMessage;
        private volatile Instant updatedAt;

        private Session(Long userId, String state, String codeVerifier, Instant createdAt, Instant expiresAt) {
            this.userId = userId;
            this.state = state;
            this.codeVerifier = codeVerifier;
            this.createdAt = createdAt;
            this.updatedAt = createdAt;
            this.expiresAt = expiresAt;
        }

        private boolean isPending() {
            return status == Status.PENDING;
        }

        private boolean isSuccess() {
            return status == Status.SUCCESS;
        }

        private void setEmail(String email) {
            this.email = email;
        }

        private void setAccountId(String accountId) {
            this.accountId = accountId;
        }

        private void setTokenJson(String tokenJson) {
            this.tokenJson = tokenJson;
        }

        private void setUpdatedAt(Instant updatedAt) {
            this.updatedAt = updatedAt;
        }

        private void setRecordId(Long recordId) {
            this.recordId = recordId;
        }

        private void setPersisted(Boolean persisted) {
            this.persisted = persisted;
        }

        private void setEnteredPool(Boolean enteredPool) {
            this.enteredPool = enteredPool;
        }

        private void setPoolState(String poolState) {
            this.poolState = poolState;
        }

        private void succeed() {
            this.status = Status.SUCCESS;
            this.updatedAt = Instant.now();
        }

        private void fail(String errorMessage) {
            this.status = Status.ERROR;
            this.errorMessage = errorMessage;
            this.updatedAt = Instant.now();
        }

        private String successDescription() {
            if (StringUtils.hasText(email) && Boolean.TRUE.equals(enteredPool)) {
                return "已完成账号登录并投入号池: " + email;
            }
            if (StringUtils.hasText(email) && Boolean.TRUE.equals(persisted)) {
                return "已完成账号登录并写入系统账号: " + email;
            }
            if (StringUtils.hasText(email)) {
                return "已完成账号登录: " + email;
            }
            return "已完成登录，你现在可以回到原页面继续开通 Team。";
        }

        private String messageOrDefault() {
            if (status == Status.SUCCESS) {
                return successDescription();
            }
            return StringUtils.hasText(errorMessage) ? errorMessage : "该登录流程已经处理完成。";
        }
    }
}
