package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.monquiet.autogpt.config.AuthConfigProperties;
import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.util.InMemoryCookieJar;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.io.IOException;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLHandshakeException;
import org.springframework.util.StringUtils;

@Slf4j
@Service
public class OpenAiRegistrationService {
    private static final String AUTH_URL = "https://auth.openai.com/oauth/authorize";
    private static final String TOKEN_URL = "https://auth.openai.com/oauth/token";
    private static final String CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann";
    private static final String DEFAULT_REDIRECT_URI = "http://localhost:1455/auth/callback";
    private static final String DEFAULT_SCOPE = "openid email profile offline_access";
    private static final String DEFAULT_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.3.1 Safari/605.1.15";
    private static final String CHROME_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultClient;

    @Autowired
    @Qualifier("impersonatorOkHttpClient")
    private OkHttpClient impersonatorClient;

    @Autowired
    @Qualifier("safariImpersonatorOkHttpClient")
    private OkHttpClient safariImpersonatorClient;

    @Autowired
    @Qualifier("tls12OkHttpClient")
    private OkHttpClient tls12Client;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RegistrationLogService registrationLogService;

    @Autowired
    private AuthConfigProperties authConfigProperties;

    private static class OAuthStart {
        private final String authUrl;
        private final String state;
        private final String codeVerifier;
        private final String redirectUri;

        private OAuthStart(String authUrl, String state, String codeVerifier, String redirectUri) {
            this.authUrl = authUrl;
            this.state = state;
            this.codeVerifier = codeVerifier;
            this.redirectUri = redirectUri;
        }
    }

    private static class OtpValidationResult {
        private final boolean success;
        private final String continueUrl;

        private OtpValidationResult(boolean success, String continueUrl) {
            this.success = success;
            this.continueUrl = continueUrl;
        }
    }

    private static class WorkspaceSelectResult {
        private final String continueUrl;
        private final String orgId;
        private final String projectId;

        private WorkspaceSelectResult(String continueUrl, String orgId, String projectId) {
            this.continueUrl = continueUrl;
            this.orgId = orgId;
            this.projectId = projectId;
        }
    }

    private static class MailAuth {
        private final String adminPassword;
        private final String bearerToken;

        private MailAuth(String adminPassword, String bearerToken) {
            this.adminPassword = adminPassword;
            this.bearerToken = bearerToken;
        }
    }

    private static class ProxySettings {
        private final Proxy proxy;
        private final String username;
        private final String password;

        private ProxySettings(Proxy proxy, String username, String password) {
            this.proxy = proxy;
            this.username = username;
            this.password = password;
        }
    }

    /**
     * 第一步：调用 CF Mail API 创建随机前缀的新邮箱
     */
    public String[] generateTempEmail(UserConfig config) {
        String proxyUrl = config != null ? config.getProxyUrl() : null;
        OkHttpClient client = withProxy(defaultClient, proxyUrl);
        OkHttpClient tls12ProxyClient = withProxy(tls12Client, proxyUrl);
        return generateTempEmail(config, client, tls12ProxyClient);
    }

    private String[] generateTempEmail(UserConfig config, OkHttpClient client, OkHttpClient tls12ProxyClient) {
        if (config == null || !StringUtils.hasText(config.getMailDomain()) || !StringUtils.hasText(config.getCfMailApiBase())) {
            return null;
        }
        String apiBase = config.getCfMailApiBase().trim().replaceAll("/+$", "");
        String prefix = generateRandomString(10);
        String assumedEmail = prefix + "@" + config.getMailDomain();
        log.info("[*] 邮箱创建通道: primary={} fallback={}", describeProxy(client), describeProxy(tls12ProxyClient));
        log.info("[*] 准备请求邮箱: {}", assumedEmail);

        List<Request> requests = new ArrayList<>();

        ObjectNode bodyCreate = objectMapper.createObjectNode();
        bodyCreate.put("local", prefix);
        bodyCreate.put("domainIndex", 0);
        requests.add(buildMailCreateRequest(apiBase + "/api/create", bodyCreate, config));

        ObjectNode bodyAdminApi = objectMapper.createObjectNode();
        bodyAdminApi.put("name", prefix);
        bodyAdminApi.put("domain", config.getMailDomain());
        requests.add(buildMailCreateRequest(apiBase + "/api/admin/new_address", bodyAdminApi, config));

        ObjectNode bodyApi = objectMapper.createObjectNode();
        bodyApi.put("name", prefix);
        bodyApi.put("domain", config.getMailDomain());
        requests.add(buildMailCreateRequest(apiBase + "/api/new_address", bodyApi, config));

        ObjectNode bodyAdmin = objectMapper.createObjectNode();
        bodyAdmin.put("name", prefix);
        requests.add(buildMailCreateRequest(apiBase + "/admin/new_address", bodyAdmin, config));

        for (Request request : requests) {
            try (Response response = executeWithTlsFallback(request, client, tls12ProxyClient)) {
                String body = response.body() != null ? response.body().string() : "";
                if (!response.isSuccessful() || !StringUtils.hasText(body)) {
                    log.warn("[Warn] 创建邮箱端点失败: {} status={}", request.url(), response.code());
                    continue;
                }
                JsonNode root = objectMapper.readTree(body);
                String actualEmail = firstText(root, "email", "address");
                if (!StringUtils.hasText(actualEmail)) {
                    actualEmail = assumedEmail;
                }
                String mailToken = firstText(root, "jwt", "token", "access_token");
                log.info("[*] 邮箱地址创建成功: {} (endpoint={})", actualEmail, request.url().encodedPath());
                return new String[]{actualEmail, mailToken};
            } catch (Exception e) {
                log.warn("[Warn] 创建邮箱端点异常: {} err={}", request.url(), e.getMessage());
            }
        }
        return null;
    }

    private Request buildMailCreateRequest(String url, JsonNode body, UserConfig config) {
        RequestBody payload = RequestBody.create(body.toString(), JSON);
        Request.Builder builder = new Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", DEFAULT_UA)
                .post(payload);
        applyMailAuthHeaders(builder, config, null);
        return builder.build();
    }

    private void applyMailAuthHeaders(Request.Builder builder, UserConfig config, String mailToken) {
        if (builder == null) {
            return;
        }
        MailAuth auth = resolveMailAuth(config, mailToken);
        String adminPass = auth.adminPassword;
        if (StringUtils.hasText(adminPass) && !"********".equals(adminPass)) {
            builder.header("x-admin-auth", adminPass);
            builder.header("x-admin-password", adminPass);
        }
        String token = auth.bearerToken;
        if (StringUtils.hasText(token) && !"******".equals(token)) {
            builder.header("Authorization", "Bearer " + token);
            builder.header("x-jwt-token", token);
            builder.header("cookie", "iding-session=" + token + "; session=" + token);
        }
    }

    /**
     * 兼容 admin 密码与 JWT 的组合格式:
     * 1) 纯密码: "admin_password"
     * 2) 复合串: "admin_password|jwt_token" / "admin_password||jwt_token" / "admin_password::jwt_token"
     * 3) JSON: {"password":"...","token":"..."} / {"pass":"...","jwt":"..."}
     */
    private MailAuth resolveMailAuth(UserConfig config, String mailTokenOverride) {
        String adminRaw = config != null ? trimToNull(config.getAdminPasswordsEnc()) : null;
        String adminPass = adminRaw;
        String token = null;

        if (StringUtils.hasText(adminRaw)) {
            String trimmed = adminRaw.trim();
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                try {
                    JsonNode json = objectMapper.readTree(trimmed);
                    adminPass = firstText(json, "password", "pass", "admin_password", "admin");
                    token = firstText(json, "token", "jwt", "access_token");
                } catch (Exception ignored) {
                }
            } else if (trimmed.contains("||")) {
                String[] parts = trimmed.split("\\|\\|", 2);
                adminPass = trimToNull(parts[0]);
                token = parts.length > 1 ? trimToNull(parts[1]) : null;
            } else if (trimmed.contains("::")) {
                String[] parts = trimmed.split("::", 2);
                adminPass = trimToNull(parts[0]);
                token = parts.length > 1 ? trimToNull(parts[1]) : null;
            } else if (trimmed.contains("|")) {
                String[] parts = trimmed.split("\\|", 2);
                adminPass = trimToNull(parts[0]);
                token = parts.length > 1 ? trimToNull(parts[1]) : null;
            }
        }

        if (StringUtils.hasText(mailTokenOverride)) {
            token = trimToNull(mailTokenOverride);
        }
        return new MailAuth(trimToNull(adminPass), trimToNull(token));
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null || fields == null) {
            return null;
        }
        for (String field : fields) {
            if (node.has(field) && StringUtils.hasText(node.get(field).asText())) {
                return node.get(field).asText();
            }
        }
        return null;
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    /**
     * 完整注册流程（迁移自 python/gptgo.py 的 run 逻辑）
     */
    public RegistrationResult registerOnce(UserConfig config) {
        return registerOnce(config, null);
    }

    public RegistrationResult registerOnce(UserConfig config, Long userId) {
        long startAt = System.currentTimeMillis();
        Long logId = null;
        if (userId != null) {
            try {
                logId = registrationLogService.start(userId);
            } catch (Exception e) {
                log.warn("注册日志初始化失败: {}", e.getMessage());
            }
        }

        boolean v4StrictFlow = authConfigProperties != null && Boolean.TRUE.equals(authConfigProperties.getUseV4StrictFlow());
        if (v4StrictFlow) {
            return registerOncePythonAligned(config, userId, logId, startAt, true);
        }
        if (authConfigProperties != null && Boolean.TRUE.equals(authConfigProperties.getUsePythonAlignedFlow())) {
            return registerOncePythonAligned(config, userId, logId, startAt, false);
        }

        if (config == null) {
            return fail(logId, "INIT", null, null, "config is null", startAt);
        }

        MailAuth runtimeMailAuth = resolveMailAuth(config, null);
        log.info("[*] 注册配置: userId={}, hasCustomConfig={}, mailDomain={}, cfMailApiBase={}, hasAdminPassword={}, hasJwtToken={}, proxyUrl={}",
                userId,
                config.getHasCustomConfig(),
                config.getMailDomain(),
                config.getCfMailApiBase(),
                StringUtils.hasText(runtimeMailAuth.adminPassword),
                StringUtils.hasText(runtimeMailAuth.bearerToken),
                redactProxyUrl(config.getProxyUrl()));

        String runtimeProxyUrl = trimToNull(config.getProxyUrl());
        boolean mailOtpBypassProxy = Boolean.TRUE.equals(config.getMailOtpBypassProxy());
        String proxySource = StringUtils.hasText(config.getProxySource()) ? config.getProxySource() : "UNKNOWN";
        log.info("[*] 注册代理策略: source={}, proxy={}, mailOtpBypassProxy={}",
                proxySource, redactProxyUrl(runtimeProxyUrl), mailOtpBypassProxy);

        OkHttpClient proxyDefaultClient = withProxy(defaultClient, runtimeProxyUrl);
        OkHttpClient proxyTls12Client = withProxy(tls12Client, runtimeProxyUrl);
        OkHttpClient proxyChromeClient = withProxy(impersonatorClient, runtimeProxyUrl);
        OkHttpClient proxySafariClient = withProxy(safariImpersonatorClient, runtimeProxyUrl);

        OkHttpClient mailDefaultClient = mailOtpBypassProxy ? defaultClient : proxyDefaultClient;
        OkHttpClient mailTls12Client = mailOtpBypassProxy ? tls12Client : proxyTls12Client;

        boolean useImpersonator = authConfigProperties != null && Boolean.TRUE.equals(authConfigProperties.getOauthUseImpersonator());
        OkHttpClient strictSafariClient = useImpersonator ? withV4StrictHeaders(proxySafariClient, "safari") : proxySafariClient;
        OkHttpClient flowAuthClient = useImpersonator ? strictSafariClient : proxyDefaultClient;
        OkHttpClient flowTokenClient = proxyDefaultClient;
        if (useImpersonator) {
            log.info("[*] 默认流启用 impersonator: auth/sentinel=safari, token=default");
        }

        registrationLogService.updateStage(logId, "EMAIL_CREATE", null);
        String[] emailInfo = generateTempEmail(config, mailDefaultClient, mailTls12Client);
        if (emailInfo == null || emailInfo.length == 0 || emailInfo[0] == null) {
            return fail(logId, "EMAIL_CREATE", null, null, "创建临时邮箱失败", startAt);
        }
        String email = emailInfo[0];
        String mailToken = emailInfo.length > 1 ? emailInfo[1] : null;
        registrationLogService.updateStage(logId, "OAUTH_AUTHORIZE", email);

        InMemoryCookieJar cookieJar = new InMemoryCookieJar();
        OkHttpClient authClient = flowAuthClient.newBuilder()
                .cookieJar(cookieJar)
                .build();
        OkHttpClient authTls12Client = proxyTls12Client.newBuilder()
                .cookieJar(cookieJar)
                .build();
        OkHttpClient authNoRedirectClient = authClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        OkHttpClient authNoRedirectTls12Client = authTls12Client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        OkHttpClient oauthClient = flowAuthClient.newBuilder()
                .cookieJar(cookieJar)
                .build();
        OkHttpClient oauthTls12Client = proxyTls12Client.newBuilder()
                .cookieJar(cookieJar)
                .build();

        OAuthStart oauth = generateOauthStart();
        log.info("[*] OAuth 授权 URL: {}", oauth.authUrl);

        Request authReq = new Request.Builder()
                .url(oauth.authUrl)
                .header("User-Agent", DEFAULT_UA)
                .header("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build();
        try (Response resp = executeAuthRequest(oauthClient, oauthTls12Client, authReq)) {
            if (resp.body() != null) {
                resp.body().close();
            }
            log.info("[*] OAuth 响应状态: {}", resp.code());
        } catch (Exception e) {
            return fail(logId, "OAUTH_AUTHORIZE", email, null, "OAuth 授权请求失败: " + e.getMessage(), startAt);
        }

        String did = cookieJar.getCookieValue("oai-did", "auth.openai.com");
        if (did == null || did.isEmpty()) {
            return fail(logId, "OAUTH_AUTHORIZE", email, null, "未获取到 oai-did", startAt);
        }
        log.info("[*] Device ID: {}", did);
        log.info("[*] OAuth Cookies: {}", cookieJar.getCookieNames("auth.openai.com"));

        String sentinelToken;
        try {
            registrationLogService.updateStage(logId, "SENTINEL", email);
            sentinelToken = requestSentinelToken(strictSafariClient, proxyTls12Client, did);
        } catch (Exception e) {
            return fail(logId, "SENTINEL", email, null, "Sentinel 请求失败: " + e.getMessage(), startAt);
        }

        String sentinelHeader = buildSentinelHeader(did, sentinelToken);
        log.info("[*] Sentinel token ready");

        try {
            RegistrationResult result = runRegistrationFlow(
                    authClient,
                    authTls12Client,
                    authNoRedirectClient,
                    authNoRedirectTls12Client,
                    mailDefaultClient,
                    mailTls12Client,
                    flowTokenClient,
                    cookieJar,
                    config,
                    email,
                    mailToken,
                    oauth,
                    sentinelHeader,
                    logId,
                    startAt
            );
            if (result != null) {
                return result;
            }
        } catch (Exception e) {
            return fail(logId, "FLOW_EXCEPTION", email, null, "注册流程异常: " + e.getMessage(), startAt);
        }

        return fail(logId, "UNKNOWN", email, null, "注册流程未知失败", startAt);
    }

    private RegistrationResult registerOncePythonAligned(UserConfig config, Long userId, Long logId, long startAt) {
        return registerOncePythonAligned(config, userId, logId, startAt, false);
    }

    private RegistrationResult registerOncePythonAligned(UserConfig config, Long userId, Long logId, long startAt, boolean v4StrictMode) {
        if (config == null) {
            return fail(logId, "INIT", null, null, "config is null", startAt);
        }

        MailAuth initialMailAuth = resolveMailAuth(config, null);
        log.info("[PyAlign][Step-0] 注册已经开始，用户真实配置: userId={}, hasCustomConfig={}, mailDomain={}, cfMailApiBase={}, hasAdminPassword={}, hasJwtToken={}, proxyUrl={}",
                userId,
                config.getHasCustomConfig(),
                config.getMailDomain(),
                config.getCfMailApiBase(),
                StringUtils.hasText(initialMailAuth.adminPassword),
                StringUtils.hasText(initialMailAuth.bearerToken),
                redactProxyUrl(config.getProxyUrl()));

        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                log.info("[PyAlign][Step-0] 开始注册流程 attempt={}/{}", attempt, maxAttempts);
                String runtimeProxyUrl = trimToNull(config.getProxyUrl());
                boolean mailOtpBypassProxy = Boolean.TRUE.equals(config.getMailOtpBypassProxy());
                String proxySource = StringUtils.hasText(config.getProxySource()) ? config.getProxySource() : "UNKNOWN";
                log.info("[PyAlign][Step-0] 代理策略: source={}, proxy={}, mailOtpBypassProxy={}",
                        proxySource, redactProxyUrl(runtimeProxyUrl), mailOtpBypassProxy);

                OkHttpClient proxyDefaultClient = withProxy(defaultClient, runtimeProxyUrl);
                OkHttpClient proxyTls12Client = withProxy(tls12Client, runtimeProxyUrl);
                OkHttpClient proxyChromeClient = withProxy(impersonatorClient, runtimeProxyUrl);
                OkHttpClient proxySafariClient = withProxy(safariImpersonatorClient, runtimeProxyUrl);
                OkHttpClient mailDefaultClient = mailOtpBypassProxy ? defaultClient : proxyDefaultClient;
                OkHttpClient mailTls12Client = mailOtpBypassProxy ? tls12Client : proxyTls12Client;
                boolean useImpersonator = v4StrictMode
                        || (authConfigProperties != null && Boolean.TRUE.equals(authConfigProperties.getOauthUseImpersonator()));
                OkHttpClient flowSafariClient = useImpersonator ? withV4StrictHeaders(proxySafariClient, "safari") : proxySafariClient;
                log.info("[PyAlign][Step-0] 客户端通道: auth={} authTls12={} token={} mail={} mailTls12={}",
                        describeProxy(flowSafariClient),
                        describeProxy(proxyTls12Client),
                        describeProxy(proxyDefaultClient),
                        describeProxy(mailDefaultClient),
                        describeProxy(mailTls12Client));
                if (v4StrictMode) {
                    log.info("[PyAlign][Strict] 已启用 v4 严格模式: Safari/Chrome 指纹 + 增强请求头");
                } else if (useImpersonator) {
                    log.info("[PyAlign] 已启用 impersonator 模式: Safari/Chrome 指纹 + 增强请求头");
                }

                boolean skipNetCheck = authConfigProperties != null && Boolean.TRUE.equals(authConfigProperties.getSkipNetCheck());
                if (!skipNetCheck) {
                    log.info("[PyAlign][Step-1] 网络连通性检查");
                    Request traceReq = new Request.Builder()
                            .url("https://cloudflare.com/cdn-cgi/trace")
                            .header("User-Agent", DEFAULT_UA)
                            .get()
                            .build();
                    try (Response traceResp = executeWithTlsFallback(traceReq, flowSafariClient, proxyTls12Client)) {
                        String traceBody = traceResp.body() != null ? traceResp.body().string() : "";
                        String loc = "";
                        for (String line : traceBody.split("\n")) {
                            if (line.startsWith("loc=")) {
                                loc = line.substring(4).trim();
                                break;
                            }
                        }
                        log.info("[PyAlign][Step-1] 当前 IP 所在地: {}", loc);
                        if ("CN".equalsIgnoreCase(loc) || "HK".equalsIgnoreCase(loc)) {
                            return fail(logId, "NET_CHECK", null, null, "网络检查失败：当前所在地不支持，请检查代理", startAt);
                        }
                    } catch (Exception e) {
                        return fail(logId, "NET_CHECK", null, null, "网络检查失败: " + e.getMessage(), startAt);
                    }
                } else {
                    log.info("[PyAlign][Step-1] 已跳过网络检查");
                }

                log.info("[PyAlign][Step-2] 创建临时邮箱");
                registrationLogService.updateStage(logId, "EMAIL_CREATE", null);
                String[] emailInfo = generateTempEmail(config, mailDefaultClient, mailTls12Client);
                if (emailInfo == null || emailInfo.length == 0 || emailInfo[0] == null) {
                    return fail(logId, "EMAIL_CREATE", null, null, "创建临时邮箱失败", startAt);
                }
                String email = emailInfo[0];
                String mailToken = emailInfo.length > 1 ? emailInfo[1] : null;
                registrationLogService.updateStage(logId, "OAUTH_AUTHORIZE", email);

                log.info("[PyAlign][Step-3] OAuth 授权初始化");
                InMemoryCookieJar cookieJar = new InMemoryCookieJar();
                OkHttpClient authClient = flowSafariClient.newBuilder()
                        .cookieJar(cookieJar)
                        .build();
                OkHttpClient authTls12Client = proxyTls12Client.newBuilder()
                        .cookieJar(cookieJar)
                        .build();
                OkHttpClient authNoRedirectClient = authClient.newBuilder()
                        .followRedirects(false)
                        .followSslRedirects(false)
                        .build();
                OkHttpClient authNoRedirectTls12Client = authTls12Client.newBuilder()
                        .followRedirects(false)
                        .followSslRedirects(false)
                        .build();

                OAuthStart oauth = generateOauthStart();
                log.info("[PyAlign][Step-3] OAuth 授权 URL: {}", oauth.authUrl);
                Request authReq = new Request.Builder()
                        .url(oauth.authUrl)
                        .header("User-Agent", DEFAULT_UA)
                        .header("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8")
                        .get()
                        .build();
                try (Response resp = executeAuthRequest(authClient, authTls12Client, authReq)) {
                    if (resp.body() != null) {
                        resp.body().close();
                    }
                    log.info("[PyAlign][Step-3] OAuth 响应状态: {}", resp.code());
                }

                String did = cookieJar.getCookieValue("oai-did", "auth.openai.com");
                if (did == null || did.isEmpty()) {
                    return fail(logId, "OAUTH_AUTHORIZE", email, null, "未获取到 oai-did", startAt);
                }
                log.info("[PyAlign][Step-3] Device ID: {}", did);
                log.info("[PyAlign][Step-3] OAuth Cookies: {}", cookieJar.getCookieNames("auth.openai.com"));

                log.info("[PyAlign][Step-4] 请求 Sentinel Token");
                registrationLogService.updateStage(logId, "SENTINEL", email);
                String sentinelToken = requestSentinelToken(flowSafariClient, flowSafariClient, did);
                String sentinelHeader = buildSentinelHeader(did, sentinelToken);
                log.info("[PyAlign][Step-4] Sentinel token ready");

                log.info("[PyAlign][Step-5] 提交注册表单(SIGNUP)");
                registrationLogService.updateStage(logId, "SIGNUP", email);
                String signupBody = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"screen_hint\":\"signup\"}";
                Request signupReq = new Request.Builder()
                        .url("https://auth.openai.com/api/accounts/authorize/continue")
                        .header("origin", "https://auth.openai.com")
                        .header("referer", "https://auth.openai.com/create-account")
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("openai-sentinel-token", sentinelHeader)
                        .header("User-Agent", DEFAULT_UA)
                        .post(RequestBody.create(signupBody, JSON))
                        .build();
                int signupStatus;
                try (Response signupResp = executeAuthRequest(authClient, authTls12Client, signupReq)) {
                    signupStatus = signupResp.code();
                    String body = signupResp.body() != null ? signupResp.body().string() : "";
                    log.info("[PyAlign][Step-5] 提交注册表单状态: {}", signupStatus);
                    if (signupStatus == 403) {
                        log.warn("[PyAlign][Step-5] SIGNUP 403，准备重试");
                        if (attempt < maxAttempts) {
                            try {
                                Thread.sleep(10_000L);
                            } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                            }
                            continue;
                        }
                        return fail(logId, "SIGNUP", email, null, "提交注册表单失败: 403 " + body, startAt);
                    }
                    if (signupStatus != 200) {
                        return fail(logId, "SIGNUP", email, null, "提交注册表单失败: " + signupStatus + " " + body, startAt);
                    }
                }

                log.info("[PyAlign][Step-6] 提交密码注册");
                registrationLogService.updateStage(logId, "REGISTER", email);
                String password = generatePassword();
                String registerBody = "{\"password\":\"" + password + "\",\"username\":\"" + email + "\"}";
                Request registerReq = new Request.Builder()
                        .url("https://auth.openai.com/api/accounts/user/register")
                        .header("origin", "https://auth.openai.com")
                        .header("referer", "https://auth.openai.com/create-account/password")
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("openai-sentinel-token", sentinelHeader)
                        .header("User-Agent", DEFAULT_UA)
                        .post(RequestBody.create(registerBody, JSON))
                        .build();

                String continueUrl = "";
                String pageType = "";
                try (Response registerResp = executeAuthRequest(authClient, authTls12Client, registerReq)) {
                    if (registerResp.code() != 200 || registerResp.body() == null) {
                        String body = registerResp.body() != null ? registerResp.body().string() : "";
                        return fail(logId, "REGISTER", email, password, "提交注册失败: " + registerResp.code() + " " + body, startAt);
                    }
                    JsonNode json = objectMapper.readTree(registerResp.body().string());
                    continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
                    JsonNode page = json.get("page");
                    if (page != null && page.has("type")) {
                        pageType = page.get("type").asText("");
                    }
                    log.info("[PyAlign][Step-6] 注册响应 continue_url: {}", continueUrl);
                    log.info("[PyAlign][Step-6] 注册响应 page.type: {}", pageType);
                }

                boolean needOtp = continueUrl.contains("email-verification") || continueUrl.contains("verify");
                if (!needOtp && !pageType.isEmpty()) {
                    String lower = pageType.toLowerCase();
                    needOtp = lower.contains("verification") || lower.contains("otp");
                }

                if (needOtp) {
                    log.info("[PyAlign][Step-7] 需要邮箱验证，开始发送 OTP");
                    registrationLogService.updateStage(logId, "OTP_SEND", email);
                    if (continueUrl != null && !continueUrl.isEmpty()) {
                        String otpSendUrl = continueUrl.startsWith("http") ? continueUrl : "https://auth.openai.com" + continueUrl;
                        Request otpSendReq = new Request.Builder()
                                .url(otpSendUrl)
                                .header("origin", "https://auth.openai.com")
                                .header("referer", "https://auth.openai.com/create-account/password")
                                .header("accept", "application/json")
                                .header("content-type", "application/json")
                                .header("openai-sentinel-token", sentinelHeader)
                                .header("User-Agent", DEFAULT_UA)
                                .post(RequestBody.create("{}", JSON))
                                .build();
                        try (Response otpResp = executeWithRetry(authClient, authTls12Client, otpSendReq, 2)) {
                            log.info("[PyAlign][Step-7] OTP 发送状态: {}", otpResp.code());
                        }
                    }

                    log.info("[PyAlign][Step-8] 等待 OTP");
                    registrationLogService.updateStage(logId, "OTP_WAIT", email);
                    String code = waitForOtpCode(email, mailToken, config, mailDefaultClient, mailTls12Client);
                    if (code == null || code.isEmpty()) {
                        return fail(logId, "OTP_WAIT", email, password, "未收到 OTP", startAt);
                    }

                    log.info("[PyAlign][Step-9] 校验 OTP");
                    registrationLogService.updateStage(logId, "OTP_VALIDATE", email);
                    String codeBody = "{\"code\":\"" + code + "\"}";
                    Request codeReq = new Request.Builder()
                            .url("https://auth.openai.com/api/accounts/email-otp/validate")
                            .header("origin", "https://auth.openai.com")
                            .header("referer", "https://auth.openai.com/email-verification")
                            .header("accept", "application/json")
                            .header("content-type", "application/json")
                            .header("openai-sentinel-token", sentinelHeader)
                            .header("User-Agent", DEFAULT_UA)
                            .post(RequestBody.create(codeBody, JSON))
                            .build();
                    try (Response codeResp = executeWithRetry(authClient, authTls12Client, codeReq, 2)) {
                        if (codeResp.code() != 200) {
                            String body = codeResp.body() != null ? codeResp.body().string() : "";
                            return fail(logId, "OTP_VALIDATE", email, password, "OTP 校验失败: " + codeResp.code() + " " + body, startAt);
                        }
                    }
                } else {
                    log.info("[PyAlign][Step-7] 无需邮箱验证，跳过 OTP");
                }

                log.info("[PyAlign][Step-10] 创建账户");
                registrationLogService.updateStage(logId, "CREATE_ACCOUNT", email);
                String createAccountBody = buildRandomAccountProfileBody();
                Request createReq = new Request.Builder()
                        .url("https://auth.openai.com/api/accounts/create_account")
                        .header("origin", "https://auth.openai.com")
                        .header("referer", "https://auth.openai.com/about-you")
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("User-Agent", DEFAULT_UA)
                        .post(RequestBody.create(createAccountBody, JSON))
                        .build();
                String createAccountRespBody = "";
                try (Response createResp = executeWithRetry(authClient, authTls12Client, createReq, 2)) {
                    createAccountRespBody = createResp.body() != null ? createResp.body().string() : "";
                    if (createResp.code() != 200) {
                        return fail(logId, "CREATE_ACCOUNT", email, password, "创建账户失败: " + createResp.code() + " " + createAccountRespBody, startAt);
                    }
                }

                return finalizePostCreateFlow(
                        authClient,
                        authTls12Client,
                        authNoRedirectClient,
                        authNoRedirectTls12Client,
                        proxyDefaultClient,
                        cookieJar,
                        email,
                        password,
                        oauth,
                        sentinelHeader,
                        createAccountRespBody,
                        "",
                        config,
                        mailToken,
                        mailDefaultClient,
                        mailTls12Client,
                        logId,
                        startAt
                );
            } catch (Exception e) {
                return fail(logId, "FLOW_EXCEPTION", null, null, "注册流程异常: " + e.getMessage(), startAt);
            }
        }

        return fail(logId, "SIGNUP", null, null, "SIGNUP 403 重试后仍失败", startAt);
    }

    private RegistrationResult runRegistrationFlow(OkHttpClient authClient,
                                                   OkHttpClient authTls12Client,
                                                   OkHttpClient authNoRedirectClient,
                                                   OkHttpClient authNoRedirectTls12Client,
                                                   OkHttpClient defaultClient,
                                                   OkHttpClient tls12Client,
                                                   OkHttpClient tokenClient,
                                                   InMemoryCookieJar cookieJar,
                                                   UserConfig config,
                                                   String email,
                                                   String mailToken,
                                                   OAuthStart oauth,
                                                   String sentinelHeader,
                                                   Long logId,
                                                   long startAt) throws IOException {
        registrationLogService.updateStage(logId, "SIGNUP", email);
        String signupBody = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"screen_hint\":\"signup\"}";
        Request signupReq = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/authorize/continue")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/create-account")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("openai-sentinel-token", sentinelHeader)
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(signupBody, JSON))
                .build();

        int signupStatus;
        String signupRespBody;
        try (Response signupResp = executeAuthRequest(authClient, authTls12Client, signupReq)) {
            signupStatus = signupResp.code();
            signupRespBody = signupResp.body() != null ? signupResp.body().string() : "";
        }
        if (signupStatus == 403) {
            log.warn("[Warn] SIGNUP 命中 403，10 秒后重试一次");
            try {
                Thread.sleep(10_000L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            try (Response retryResp = executeAuthRequest(authClient, authTls12Client, signupReq)) {
                signupStatus = retryResp.code();
                signupRespBody = retryResp.body() != null ? retryResp.body().string() : "";
            }
        }
        if (signupStatus != 200) {
            return fail(logId, "SIGNUP", email, null, "提交注册表单失败: " + signupStatus + " " + signupRespBody, startAt);
        }

        registrationLogService.updateStage(logId, "REGISTER", email);
        String password = generatePassword();
        String registerBody = "{\"password\":\"" + password + "\",\"username\":\"" + email + "\"}";
        Request registerReq = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/user/register")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/create-account/password")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("openai-sentinel-token", sentinelHeader)
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(registerBody, JSON))
                .build();

        String continueUrl = "";
        String pageType = "";
        try (Response registerResp = executeAuthRequest(authClient, authTls12Client, registerReq)) {
            if (registerResp.code() != 200 || registerResp.body() == null) {
                String body = registerResp.body() != null ? registerResp.body().string() : "";
                return fail(logId, "REGISTER", email, password, "提交注册失败: " + registerResp.code() + " " + body, startAt);
            }
            JsonNode json = objectMapper.readTree(registerResp.body().string());
            continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
            JsonNode page = json.get("page");
            if (page != null && page.has("type")) {
                pageType = page.get("type").asText("");
            }
        }

        boolean needOtp = continueUrl.contains("email-verification") || continueUrl.contains("verify");
        if (!needOtp && !pageType.isEmpty()) {
            String lower = pageType.toLowerCase();
            needOtp = lower.contains("verification") || lower.contains("otp");
        }

        if (needOtp) {
            log.info("[*] 需要邮箱验证，开始等待验证码");
            if (!continueUrl.isEmpty()) {
                registrationLogService.updateStage(logId, "OTP_SEND", email);
                String otpSendUrl = continueUrl.startsWith("http") ? continueUrl : "https://auth.openai.com" + continueUrl;
                Request otpSendReq = new Request.Builder()
                        .url(otpSendUrl)
                        .header("origin", "https://auth.openai.com")
                        .header("referer", "https://auth.openai.com/create-account/password")
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("openai-sentinel-token", sentinelHeader)
                        .header("User-Agent", DEFAULT_UA)
                        .post(RequestBody.create("{}", JSON))
                        .build();
                try (Response otpResp = executeAuthRequest(authClient, authTls12Client, otpSendReq)) {
                    if (otpResp.code() != 200) {
                        log.warn("[Warn] OTP 发送失败: {}", otpResp.code());
                    }
                }
            }

            registrationLogService.updateStage(logId, "OTP_WAIT", email);
            String code = waitForOtpCode(email, mailToken, config, defaultClient, tls12Client);
            if (code == null || code.isEmpty()) {
                return fail(logId, "OTP_WAIT", email, password, "未收到 OTP", startAt);
            }

            registrationLogService.updateStage(logId, "OTP_VALIDATE", email);
            String codeBody = "{\"code\":\"" + code + "\"}";
            Request codeReq = new Request.Builder()
                    .url("https://auth.openai.com/api/accounts/email-otp/validate")
                    .header("origin", "https://auth.openai.com")
                    .header("referer", "https://auth.openai.com/email-verification")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("openai-sentinel-token", sentinelHeader)
                    .header("User-Agent", DEFAULT_UA)
                    .post(RequestBody.create(codeBody, JSON))
                    .build();
            try (Response codeResp = executeAuthRequest(authClient, authTls12Client, codeReq)) {
                if (codeResp.code() != 200) {
                    String body = codeResp.body() != null ? codeResp.body().string() : "";
                    return fail(logId, "OTP_VALIDATE", email, password, "OTP 校验失败: " + codeResp.code() + " " + body, startAt);
                }
            }
        } else {
            log.info("[*] 无需邮箱验证，跳过 OTP");
        }

        registrationLogService.updateStage(logId, "CREATE_ACCOUNT", email);
        String createAccountBody = buildRandomAccountProfileBody();
        Request createReq = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/create_account")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/about-you")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(createAccountBody, JSON))
                .build();
        String createAccountRespBody = "";
        try (Response createResp = executeAuthRequest(authClient, authTls12Client, createReq)) {
            createAccountRespBody = createResp.body() != null ? createResp.body().string() : "";
            if (createResp.code() != 200) {
                return fail(logId, "CREATE_ACCOUNT", email, password, "创建账户失败: " + createResp.code() + " " + createAccountRespBody, startAt);
            }
        }

        String createAccountPageType = "";
        try {
            JsonNode caJson = objectMapper.readTree(createAccountRespBody);
            JsonNode page = caJson.get("page");
            if (page != null && page.has("type")) {
                createAccountPageType = page.get("type").asText("");
            }
        } catch (Exception ignored) {
        }

        return finalizePostCreateFlow(
                authClient,
                authTls12Client,
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                cookieJar,
                email,
                password,
                oauth,
                sentinelHeader,
                createAccountRespBody,
                createAccountPageType,
                config,
                mailToken,
                defaultClient,
                tls12Client,
                logId,
                startAt
        );
    }

    private RegistrationResult finalizePostCreateFlow(OkHttpClient authClient,
                                                      OkHttpClient authTls12Client,
                                                      OkHttpClient authNoRedirectClient,
                                                      OkHttpClient authNoRedirectTls12Client,
                                                      OkHttpClient tokenClient,
                                                      InMemoryCookieJar cookieJar,
                                                      String email,
                                                      String password,
                                                      OAuthStart oauth,
                                                      String sentinelHeader,
                                                      String createAccountRespBody,
                                                      String createAccountPageType,
                                                      UserConfig config,
                                                      String mailToken,
                                                      OkHttpClient mailOtpClient,
                                                      OkHttpClient mailOtpTls12Client,
                                                      Long logId,
                                                      long startAt) {
        String normalizedPageType = createAccountPageType;
        if (!StringUtils.hasText(normalizedPageType)) {
            JsonNode parsed = tryParseJson(createAccountRespBody);
            JsonNode page = parsed.get("page");
            if (page != null && page.has("type")) {
                normalizedPageType = page.get("type").asText("");
            }
        }
        String continueUrl = extractContinueUrlFromText(createAccountRespBody);

        if (isAddPhoneStep(normalizedPageType, continueUrl)) {
            registrationLogService.updateStage(logId, "ADD_PHONE_SKIP", email);
            String skipContinue = trySkipAddPhoneContinue(authClient, authTls12Client, sentinelHeader);
            if (!StringUtils.hasText(skipContinue)) {
                skipContinue = tryAddPhoneAuthorizeContinue(authClient, authTls12Client);
            }
            if (StringUtils.hasText(skipContinue)) {
                continueUrl = skipContinue;
            }
        }

        if (StringUtils.hasText(continueUrl) && !isAddPhoneStep(null, continueUrl)) {
            if (isInteractiveAuthPage(continueUrl)) {
                log.info("[Info] create_account continue_url 指向交互页，先跟进会话: {}", redactUrl(continueUrl));
                followContinueForSession(authClient, authTls12Client, continueUrl);
            } else {
                String tokenFromContinue = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, continueUrl, oauth);
                if (StringUtils.hasText(tokenFromContinue)) {
                    return success(logId, "DONE", email, password, tokenFromContinue, startAt);
                }
            }
        }

        registrationLogService.updateStage(logId, "CONSENT", email);
        String consentContinue = tryConsentContinue(authClient, authTls12Client, sentinelHeader);
        if (StringUtils.hasText(consentContinue)) {
            String tokenFromConsent = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, consentContinue, oauth);
            if (StringUtils.hasText(tokenFromConsent)) {
                return success(logId, "DONE", email, password, tokenFromConsent, startAt);
            }
        }
        String tokenFromConsentPage = tryExchangeFromContinue(
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                "https://auth.openai.com/sign-in-with-chatgpt/codex/consent",
                oauth
        );
        if (StringUtils.hasText(tokenFromConsentPage)) {
            return success(logId, "DONE", email, password, tokenFromConsentPage, startAt);
        }

        String authCookie = cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com");
        if (!StringUtils.hasText(authCookie)) {
            return fail(logId, "COOKIE", email, password, "未获取到授权 Cookie", startAt);
        }

        String workspaceId = extractWorkspaceId(authCookie);
        if (!StringUtils.hasText(workspaceId)) {
            workspaceId = pickWorkspaceId(tryParseJson(createAccountRespBody));
        }
        if (!StringUtils.hasText(workspaceId)) {
            workspaceId = extractWorkspaceIdFromText(createAccountRespBody);
        }
        if (!StringUtils.hasText(workspaceId)) {
            workspaceId = fetchWorkspaceIdFromApi(authClient, authTls12Client, sentinelHeader);
        }

        registrationLogService.updateStage(logId, "WORKSPACE", email);
        WorkspaceSelectResult workspaceSelect = requestWorkspaceSelectDetailed(authClient, authTls12Client, workspaceId, sentinelHeader);
        String continueUrl2 = workspaceSelect != null ? workspaceSelect.continueUrl : null;
        if (!StringUtils.hasText(continueUrl2) && workspaceSelect != null && StringUtils.hasText(workspaceSelect.orgId)) {
            continueUrl2 = requestOrganizationSelect(authClient, authTls12Client, workspaceSelect.orgId, workspaceSelect.projectId, sentinelHeader);
        }

        if (!StringUtils.hasText(continueUrl2)) {
            WorkspaceSelectResult anyWorkspaceSelect = requestWorkspaceSelectDetailed(authClient, authTls12Client, null, sentinelHeader);
            continueUrl2 = anyWorkspaceSelect != null ? anyWorkspaceSelect.continueUrl : null;
            if (!StringUtils.hasText(continueUrl2) && anyWorkspaceSelect != null && StringUtils.hasText(anyWorkspaceSelect.orgId)) {
                continueUrl2 = requestOrganizationSelect(authClient, authTls12Client, anyWorkspaceSelect.orgId, anyWorkspaceSelect.projectId, sentinelHeader);
            }
        }

        if (!StringUtils.hasText(continueUrl2)) {
            registrationLogService.updateStage(logId, "SESSION_REUSE", email);
            log.info("[Recover] session reuse mail/otp 通道: primary={} fallback={}",
                    describeProxy(mailOtpClient),
                    describeProxy(mailOtpTls12Client));
            String tokenFromReuse = tryReuseSessionOauthExchange(
                    authClient,
                    authTls12Client,
                    authNoRedirectClient,
                    authNoRedirectTls12Client,
                    tokenClient,
                    cookieJar,
                    email,
                    password,
                    sentinelHeader,
                    config,
                    mailToken,
                    mailOtpClient,
                    mailOtpTls12Client
            );
            if (StringUtils.hasText(tokenFromReuse)) {
                return success(logId, "DONE", email, password, tokenFromReuse, startAt);
            }
            return fail(logId, "WORKSPACE", email, password, "workspace/select 响应缺少 continue_url，且 session reuse 兜底失败", startAt);
        }

        registrationLogService.updateStage(logId, "TOKEN_EXCHANGE", email);
        String tokenJson = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, continueUrl2, oauth);
        if (!StringUtils.hasText(tokenJson)) {
            registrationLogService.updateStage(logId, "SESSION_REUSE", email);
            log.info("[Recover] token exchange 失败，session reuse mail/otp 通道: primary={} fallback={}",
                    describeProxy(mailOtpClient),
                    describeProxy(mailOtpTls12Client));
            String tokenFromReuse = tryReuseSessionOauthExchange(
                    authClient,
                    authTls12Client,
                    authNoRedirectClient,
                    authNoRedirectTls12Client,
                    tokenClient,
                    cookieJar,
                    email,
                    password,
                    sentinelHeader,
                    config,
                    mailToken,
                    mailOtpClient,
                    mailOtpTls12Client
            );
            if (StringUtils.hasText(tokenFromReuse)) {
                return success(logId, "DONE", email, password, tokenFromReuse, startAt);
            }
            return fail(logId, "TOKEN_EXCHANGE", email, password, "未能获取 token，且 session reuse 兜底失败", startAt);
        }
        return success(logId, "DONE", email, password, tokenJson, startAt);
    }

    private boolean isAddPhoneStep(String pageType, String continueUrl) {
        String page = StringUtils.hasText(pageType) ? pageType.toLowerCase() : "";
        String cont = StringUtils.hasText(continueUrl) ? continueUrl.toLowerCase() : "";
        return page.contains("add_phone")
                || page.contains("add-phone")
                || cont.contains("add-phone")
                || cont.contains("add_phone");
    }

    private String trySkipAddPhoneContinue(OkHttpClient authClient,
                                           OkHttpClient authTls12Client,
                                           String sentinelHeader) {
        String[] skipUrls = new String[] {
                "https://auth.openai.com/api/accounts/skip-phone",
                "https://auth.openai.com/api/accounts/phone/skip",
                "https://auth.openai.com/api/accounts/add-phone/skip"
        };
        for (String skipUrl : skipUrls) {
            Request.Builder builder = new Request.Builder()
                    .url(skipUrl)
                    .header("origin", "https://auth.openai.com")
                    .header("referer", "https://auth.openai.com/add-phone")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("User-Agent", DEFAULT_UA);
            if (StringUtils.hasText(sentinelHeader)) {
                builder.header("openai-sentinel-token", sentinelHeader);
            }
            Request request = builder.post(RequestBody.create("{}", JSON)).build();
            try (Response response = executeWithRetry(authClient, authTls12Client, request, 1)) {
                String body = response.body() != null ? response.body().string() : "";
                if (response.code() != 200) {
                    log.warn("[Warn] add-phone skip failed: url={} code={} body={}", skipUrl, response.code(), summarizeBody(body));
                    continue;
                }
                JsonNode json = tryParseJson(body);
                String continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
                if (!StringUtils.hasText(continueUrl)) {
                    continueUrl = extractContinueUrlFromText(body);
                }
                if (StringUtils.hasText(continueUrl)) {
                    return continueUrl;
                }
            } catch (Exception e) {
                log.warn("[Warn] add-phone skip request failed: url={} err={}", skipUrl, e.getMessage());
            }
        }
        return null;
    }

    /**
     * 对齐 v4：当 skip-phone 没拿到 continue_url 时，再尝试一次 authorize/continue。
     */
    private String tryAddPhoneAuthorizeContinue(OkHttpClient authClient,
                                                OkHttpClient authTls12Client) {
        Request request = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/authorize/continue")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/add-phone")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create("{}", JSON))
                .build();
        try (Response response = executeWithRetry(authClient, authTls12Client, request, 1)) {
            String body = response.body() != null ? response.body().string() : "";
            if (response.code() != 200) {
                log.warn("[Warn] add-phone authorize/continue failed: code={} body={}",
                        response.code(), summarizeBody(body));
                return null;
            }
            JsonNode json = tryParseJson(body);
            String continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
            if (!StringUtils.hasText(continueUrl)) {
                continueUrl = extractContinueUrlFromText(body);
            }
            String pageType = "";
            JsonNode page = json.get("page");
            if (page != null && page.has("type")) {
                pageType = page.get("type").asText("");
            }
            if (!StringUtils.hasText(continueUrl)) {
                log.info("[Info] add-phone authorize/continue 返回 200 但无 continue_url: pageType={} body={}",
                        pageType, summarizeBody(body));
                return null;
            }
            log.info("[Info] add-phone authorize/continue 命中 continue_url: {} pageType={}",
                    redactUrl(continueUrl), pageType);
            return continueUrl;
        } catch (Exception e) {
            log.warn("[Warn] add-phone authorize/continue error: {}", e.getMessage());
            return null;
        }
    }

    private String tryConsentContinue(OkHttpClient authClient,
                                      OkHttpClient authTls12Client,
                                      String sentinelHeader) {
        Request.Builder builder = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/authorize/consent")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/sign-in-with-chatgpt/codex/consent")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA);
        Request request = builder.post(RequestBody.create("{}", JSON)).build();
        try (Response response = executeWithRetry(authClient, authTls12Client, request, 1)) {
            String body = response.body() != null ? response.body().string() : "";
            if (response.code() != 200) {
                log.warn("[Warn] consent request failed: code={} body={}", response.code(), summarizeBody(body));
                return null;
            }
            JsonNode json = tryParseJson(body);
            String continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
            if (!StringUtils.hasText(continueUrl)) {
                continueUrl = extractContinueUrlFromText(body);
            }
            if (!StringUtils.hasText(continueUrl)) {
                String contentType = response.header("content-type", "");
                String cookieNames = summarizeSetCookieNames(response.headers());
                log.info("[Info] consent 返回 200 但无 continue_url: contentType={} setCookie={} body={}",
                        contentType, cookieNames, summarizeBody(body));
            }
            return continueUrl;
        } catch (Exception e) {
            log.warn("[Warn] consent request error: {}", e.getMessage());
            return null;
        }
    }

    private String requestOrganizationSelect(OkHttpClient authClient,
                                             OkHttpClient authTls12Client,
                                             String orgId,
                                             String projectId,
                                             String sentinelHeader) {
        if (!StringUtils.hasText(orgId)) {
            return null;
        }
        ObjectNode body = objectMapper.createObjectNode();
        body.put("org_id", orgId);
        if (StringUtils.hasText(projectId)) {
            body.put("project_id", projectId);
        }

        Request.Builder builder = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/organization/select")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/sign-in-with-chatgpt/codex/consent")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA);
        Request request = builder.post(RequestBody.create(body.toString(), JSON)).build();
        try (Response response = executeWithRetry(authClient, authTls12Client, request, 1)) {
            String raw = response.body() != null ? response.body().string() : "";
            if (response.code() != 200) {
                log.warn("[Warn] org select failed: code={} body={}", response.code(), summarizeBody(raw));
                return null;
            }
            JsonNode json = tryParseJson(raw);
            String continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
            if (!StringUtils.hasText(continueUrl)) {
                continueUrl = extractContinueUrlFromText(raw);
            }
            return continueUrl;
        } catch (Exception e) {
            log.warn("[Warn] org select request failed: {}", e.getMessage());
            return null;
        }
    }

    private String tryExchangeFromContinue(OkHttpClient authNoRedirectClient,
                                           OkHttpClient authNoRedirectTls12Client,
                                           OkHttpClient tokenClient,
                                           String continueUrl,
                                           OAuthStart oauth) {
        if (!StringUtils.hasText(continueUrl)) {
            return null;
        }
        String normalized = normalizeAuthContinueUrl(continueUrl);
        if (!StringUtils.hasText(normalized)) {
            return null;
        }
        try {
            return followRedirectsAndExchange(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, normalized, oauth);
        } catch (Exception e) {
            log.warn("[Warn] continue_url exchange failed: url={} err={}", redactUrl(normalized), e.getMessage());
            return null;
        }
    }

    private String tryReuseSessionOauthExchange(OkHttpClient authClient,
                                                OkHttpClient authTls12Client,
                                                OkHttpClient authNoRedirectClient,
                                                OkHttpClient authNoRedirectTls12Client,
                                                OkHttpClient tokenClient,
                                                InMemoryCookieJar cookieJar,
                                                String email,
                                                String password,
                                                String sentinelHeader,
                                                UserConfig config,
                                                String mailToken,
                                                OkHttpClient mailOtpClient,
                                                OkHttpClient mailOtpTls12Client) {
        OAuthStart reuseOauth = generateOauthStart();
        Request authReq = new Request.Builder()
                .url(reuseOauth.authUrl)
                .header("User-Agent", DEFAULT_UA)
                .header("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build();

        try (Response authResp = executeAuthRequest(authClient, authTls12Client, authReq)) {
            if (authResp.body() != null) {
                authResp.body().close();
            }
        } catch (Exception e) {
            log.warn("[Warn] session reuse oauth bootstrap failed: {}", e.getMessage());
            return null;
        }

        String effectiveSentinel = sentinelHeader;
        String did = cookieJar != null ? cookieJar.getCookieValue("oai-did", "auth.openai.com") : null;
        if (StringUtils.hasText(did)) {
            try {
                String token = requestSentinelToken(authClient, authTls12Client, did);
                effectiveSentinel = buildSentinelHeader(did, token);
            } catch (Exception e) {
                log.warn("[Warn] session reuse sentinel refresh failed: {}", e.getMessage());
            }
        }

        String passwordSentinel = effectiveSentinel;
        if (StringUtils.hasText(did)) {
            try {
                String passwordToken = requestSentinelToken(authClient, authTls12Client, did, "password_verify");
                passwordSentinel = buildSentinelHeader(did, passwordToken, "password_verify");
            } catch (Exception e) {
                log.warn("[Warn] session reuse password sentinel refresh failed: {}", e.getMessage());
            }
        }

        String authCookie = cookieJar != null ? cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com") : null;
        if (StringUtils.hasText(email)) {
            String continueUrl = "";
            String pageType = "";
            String loginMethod = "";
            String[] loginBodies = new String[] {
                    "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"}}",
                    "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"screen_hint\":\"login\"}"
            };

            for (String loginBody : loginBodies) {
                Request.Builder loginBuilder = new Request.Builder()
                        .url("https://auth.openai.com/api/accounts/authorize/continue")
                        .header("origin", "https://auth.openai.com")
                        .header("referer", "https://auth.openai.com/log-in")
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("User-Agent", DEFAULT_UA);
                if (StringUtils.hasText(effectiveSentinel)) {
                    loginBuilder.header("openai-sentinel-token", effectiveSentinel);
                }
                Request loginReq = loginBuilder.post(RequestBody.create(loginBody, JSON)).build();
                try (Response loginResp = executeAuthRequest(authClient, authTls12Client, loginReq)) {
                    String body = loginResp.body() != null ? loginResp.body().string() : "";
                    if (loginResp.code() != 200) {
                        log.warn("[Warn] session reuse login recover failed: code={} body={}", loginResp.code(), summarizeBody(body));
                        continue;
                    }
                    JsonNode json = tryParseJson(body);
                    String thisContinue = json.has("continue_url") ? json.get("continue_url").asText("") : extractContinueUrlFromText(body);
                    String thisPageType = "";
                    JsonNode page = json.get("page");
                    if (page != null && page.has("type")) {
                        thisPageType = page.get("type").asText("");
                    }
                    String thisMethod = "";
                    if (json.has("method")) {
                        thisMethod = json.get("method").asText("");
                    }
                    if (StringUtils.hasText(thisContinue)) {
                        continueUrl = thisContinue;
                    }
                    if (StringUtils.hasText(thisPageType)) {
                        pageType = thisPageType;
                    }
                    if (StringUtils.hasText(thisMethod)) {
                        loginMethod = thisMethod;
                    }
                    if (StringUtils.hasText(continueUrl)) {
                        break;
                    }
                } catch (Exception e) {
                    log.warn("[Warn] session reuse login recover failed: {}", e.getMessage());
                }
            }

            if (StringUtils.hasText(continueUrl) && isInteractiveAuthPage(continueUrl)) {
                log.info("[Recover] session reuse login continue_url 指向交互页，先跟进会话: {}",
                        redactUrl(continueUrl));
                followContinueForSession(authClient, authTls12Client, continueUrl);
            }

            String pwdContinue = null;
            if (StringUtils.hasText(password)) {
                pwdContinue = tryPasswordVerify(authClient, authTls12Client, did, password, passwordSentinel);
                if (!StringUtils.hasText(pwdContinue)) {
                    pwdContinue = tryPasswordLogin(
                            authClient,
                            authTls12Client,
                            effectiveSentinel,
                            email,
                            password,
                            continueUrl,
                            loginMethod,
                            reuseOauth,
                            did,
                            passwordSentinel
                    );
                }
                if (StringUtils.hasText(pwdContinue)) {
                    boolean passwordNeedsOtp = false;
                    String lowerPwdContinue = pwdContinue.toLowerCase();
                    if (lowerPwdContinue.contains("email-verification")
                            || lowerPwdContinue.contains("otp")
                            || lowerPwdContinue.contains("verify")) {
                        passwordNeedsOtp = true;
                    }
                    if (!passwordNeedsOtp && StringUtils.hasText(pageType)) {
                        String lowerPageType = pageType.toLowerCase();
                        passwordNeedsOtp = lowerPageType.contains("email_otp_verification")
                                || lowerPageType.contains("verification")
                                || lowerPageType.contains("otp");
                    }

                    if (passwordNeedsOtp) {
                        log.info("[Recover] session reuse password stage requires OTP, continueHint={}", redactUrl(pwdContinue));
                        log.info("[Recover] session reuse OTP 拉取通道: primary={} fallback={}",
                                describeProxy(mailOtpClient),
                                describeProxy(mailOtpTls12Client));
                        String code = waitForOtpCode(email, mailToken, config, mailOtpClient, mailOtpTls12Client);
                        if (StringUtils.hasText(code)) {
                            OtpValidationResult otpResult = validateEmailOtpForSessionReuse(
                                    authClient,
                                    authTls12Client,
                                    code,
                                    did
                            );
                            if (otpResult != null && otpResult.success) {
                                if (StringUtils.hasText(otpResult.continueUrl)) {
                                    pwdContinue = otpResult.continueUrl;
                                } else {
                                    pwdContinue = "https://auth.openai.com/sign-in-with-chatgpt/codex/consent";
                                }
                            } else {
                                log.warn("[Warn] session reuse OTP validate failed after password stage");
                            }
                        } else {
                            log.warn("[Warn] session reuse OTP wait timeout after password stage");
                        }
                    }

                    String tokenFromPwd = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, pwdContinue, reuseOauth);
                    if (StringUtils.hasText(tokenFromPwd)) {
                        return tokenFromPwd;
                    }
                    // 同上：先直交换，失败后再做 follow + 二次交换
                    followContinueForSession(authClient, authTls12Client, pwdContinue);
                    tokenFromPwd = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, pwdContinue, reuseOauth);
                    if (StringUtils.hasText(tokenFromPwd)) {
                        return tokenFromPwd;
                    }
                } else {
                    log.info("[Info] session reuse password stage returned no continue_url: pageType={} continueHint={}",
                            pageType, redactUrl(continueUrl));
                }
            }

            if (!StringUtils.hasText(pwdContinue)
                    && StringUtils.hasText(continueUrl)
                    && !isInteractiveAuthPage(continueUrl)) {
                String tokenFromLoginContinue = tryExchangeFromContinue(
                        authNoRedirectClient,
                        authNoRedirectTls12Client,
                        tokenClient,
                        continueUrl,
                        reuseOauth
                );
                if (StringUtils.hasText(tokenFromLoginContinue)) {
                    return tokenFromLoginContinue;
                }
                followContinueForSession(authClient, authTls12Client, continueUrl);
                tokenFromLoginContinue = tryExchangeFromContinue(
                        authNoRedirectClient,
                        authNoRedirectTls12Client,
                        tokenClient,
                        continueUrl,
                        reuseOauth
                );
                if (StringUtils.hasText(tokenFromLoginContinue)) {
                    return tokenFromLoginContinue;
                }
            }

            authCookie = cookieJar != null ? cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com") : null;
        }

        String workspaceId = extractWorkspaceId(authCookie);
        if (!StringUtils.hasText(workspaceId)) {
            workspaceId = fetchWorkspaceIdFromApi(authClient, authTls12Client, effectiveSentinel);
        }

        WorkspaceSelectResult workspaceSelect = requestWorkspaceSelectDetailed(authClient, authTls12Client, workspaceId, effectiveSentinel);
        String continueUrl = workspaceSelect != null ? workspaceSelect.continueUrl : null;
        if (!StringUtils.hasText(continueUrl) && workspaceSelect != null && StringUtils.hasText(workspaceSelect.orgId)) {
            continueUrl = requestOrganizationSelect(authClient, authTls12Client, workspaceSelect.orgId, workspaceSelect.projectId, effectiveSentinel);
        }
        if (!StringUtils.hasText(continueUrl)) {
            WorkspaceSelectResult anyWorkspaceSelect = requestWorkspaceSelectDetailed(authClient, authTls12Client, null, effectiveSentinel);
            continueUrl = anyWorkspaceSelect != null ? anyWorkspaceSelect.continueUrl : null;
            if (!StringUtils.hasText(continueUrl) && anyWorkspaceSelect != null && StringUtils.hasText(anyWorkspaceSelect.orgId)) {
                continueUrl = requestOrganizationSelect(authClient, authTls12Client, anyWorkspaceSelect.orgId, anyWorkspaceSelect.projectId, effectiveSentinel);
            }
        }
        String tokenFromWorkspace = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, continueUrl, reuseOauth);
        if (StringUtils.hasText(tokenFromWorkspace)) {
            return tokenFromWorkspace;
        }

        String consentContinue = tryConsentContinue(authClient, authTls12Client, effectiveSentinel);
        String tokenFromConsent = tryExchangeFromContinue(authNoRedirectClient, authNoRedirectTls12Client, tokenClient, consentContinue, reuseOauth);
        if (StringUtils.hasText(tokenFromConsent)) {
            return tokenFromConsent;
        }

        return tryExchangeFromContinue(
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                "https://auth.openai.com/sign-in-with-chatgpt/codex/consent",
                reuseOauth
        );
    }

    private String tryFreshOauthExchangeAfterSessionReady(OkHttpClient authClient,
                                                          OkHttpClient authTls12Client,
                                                          OkHttpClient authNoRedirectClient,
                                                          OkHttpClient authNoRedirectTls12Client,
                                                          OkHttpClient tokenClient,
                                                          String sentinelHeader) {
        OAuthStart freshOauth = generateOauthStart();
        Request authReq = new Request.Builder()
                .url(freshOauth.authUrl)
                .header("User-Agent", DEFAULT_UA)
                .header("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build();
        try (Response authResp = executeAuthRequest(authClient, authTls12Client, authReq)) {
            if (authResp.body() != null) {
                authResp.body().close();
            }
        } catch (Exception e) {
            log.warn("[Warn] fresh oauth bootstrap failed: {}", e.getMessage());
            return null;
        }

        String token = tryExchangeFromContinue(
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                freshOauth.authUrl,
                freshOauth
        );
        if (StringUtils.hasText(token)) {
            return token;
        }

        String consentContinue = tryConsentContinue(authClient, authTls12Client, sentinelHeader);
        token = tryExchangeFromContinue(
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                consentContinue,
                freshOauth
        );
        if (StringUtils.hasText(token)) {
            return token;
        }

        return tryExchangeFromContinue(
                authNoRedirectClient,
                authNoRedirectTls12Client,
                tokenClient,
                "https://auth.openai.com/sign-in-with-chatgpt/codex/consent",
                freshOauth
        );
    }

    private String normalizeAuthContinueUrl(String continueUrl) {
        if (!StringUtils.hasText(continueUrl)) {
            return null;
        }
        String trimmed = continueUrl.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        if (trimmed.startsWith("/")) {
            return "https://auth.openai.com" + trimmed;
        }
        return "https://auth.openai.com/" + trimmed;
    }

    /**
     * 与 v4 行为对齐：登录/注册交互页面不应直接尝试 token exchange，
     * 应先完成密码/OTP/workspace/consent 等会话步骤。
     */
    private boolean isInteractiveAuthPage(String continueUrl) {
        String normalized = normalizeAuthContinueUrl(continueUrl);
        if (!StringUtils.hasText(normalized)) {
            return false;
        }
        String lower = normalized.toLowerCase();
        if (lower.contains("/api/oauth/oauth2/auth")
                || lower.contains("/oauth/authorize")
                || lower.contains("/api/accounts/consent")
                || lower.contains("/sign-in-with-chatgpt/codex/consent")) {
            return false;
        }
        return lower.contains("/log-in-or-create-account")
                || lower.contains("/log-in")
                || lower.contains("/login")
                || lower.contains("/create-account")
                || lower.contains("/add-phone")
                || lower.contains("/email-verification")
                || lower.contains("/identifier")
                || lower.contains("/password");
    }

    /**
     * 第二步：轮询接收验证码
     */
    public String waitForOtpCode(String email, UserConfig config, OkHttpClient defaultClient, OkHttpClient tls12Client) {
        return waitForOtpCode(email, null, config, defaultClient, tls12Client);
    }

    public String waitForOtpCode(String email, String mailToken, UserConfig config, OkHttpClient defaultClient, OkHttpClient tls12Client) {
        final int maxWaitSeconds = 500;
        final int pollIntervalMs = 3000;
        log.info("[*] 正在等待邮箱 {} 的验证码 (最长 {} 秒)...", email, maxWaitSeconds);
        log.info("[*] OTP 拉取通道: primary={} fallback={}", describeProxy(defaultClient), describeProxy(tls12Client));
        long deadline = System.currentTimeMillis() + (maxWaitSeconds * 1000L);
        List<HttpUrl> pollUrls = buildMailPollUrls(config, email);
        if (pollUrls.isEmpty()) {
            log.warn("[Warn] 邮箱轮询 URL 为空，无法拉取 OTP");
            return null;
        }

        while (System.currentTimeMillis() < deadline) {
            for (HttpUrl pollUrl : pollUrls) {
                Request.Builder requestBuilder = new Request.Builder()
                        .url(pollUrl)
                        .header("Accept", "application/json")
                        .header("User-Agent", DEFAULT_UA)
                        .get();
                applyMailAuthHeaders(requestBuilder, config, mailToken);
                Request request = requestBuilder.build();

                try (Response response = executeWithTlsFallback(request, defaultClient, tls12Client)) {
                    String body = response.body() != null ? response.body().string() : "";
                    if (!response.isSuccessful() || !StringUtils.hasText(body)) {
                        continue;
                    }
                    JsonNode root = objectMapper.readTree(body);
                    JsonNode messages = extractMailItems(root);
                    if (messages == null || !messages.isArray()) {
                        continue;
                    }

                    for (JsonNode mailItem : messages) {
                        String subject = mailItem.has("subject") ? mailItem.get("subject").asText() : "";
                        String raw = mailItem.has("raw") ? mailItem.get("raw").asText() : "";
                        String message = mailItem.has("message") ? mailItem.get("message").asText() : "";

                        String content = subject + "\n" + raw + "\n" + message;
                        String code = extractOtpCode(content);
                        if (StringUtils.hasText(code)) {
                            log.info("[*] 抓到验证码: {}", code);
                            return code;
                        }
                    }
                    // 该端点成功返回，先进入下一轮轮询，避免一次轮询打满所有端点
                    break;
                } catch (Exception e) {
                    log.warn("[Warn] 查询邮件异常: endpoint={} err={}", pollUrl.encodedPath(), e.getMessage());
                }
            }

            try {
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        log.warn("[Warn] OTP 拉取超时，未收到验证码");
        return null;
    }

    private List<HttpUrl> buildMailPollUrls(UserConfig config, String email) {
        List<HttpUrl> urls = new ArrayList<>();
        if (config == null || !StringUtils.hasText(config.getCfMailApiBase()) || !StringUtils.hasText(email)) {
            return urls;
        }
        String base = config.getCfMailApiBase().trim().replaceAll("/+$", "");

        HttpUrl userApi = HttpUrl.parse(base + "/api/emails");
        if (userApi != null) {
            urls.add(userApi.newBuilder()
                    .addQueryParameter("mailbox", email)
                    .addQueryParameter("limit", "20")
                    .addQueryParameter("offset", "0")
                    .build());
        }

        HttpUrl adminApi = HttpUrl.parse(base + "/api/admin/mails");
        if (adminApi != null) {
            urls.add(adminApi.newBuilder()
                    .addQueryParameter("address", email)
                    .addQueryParameter("limit", "20")
                    .addQueryParameter("offset", "0")
                    .build());
        }

        HttpUrl legacyAdminApi = HttpUrl.parse(base + "/admin/mails");
        if (legacyAdminApi != null) {
            urls.add(legacyAdminApi.newBuilder()
                    .addQueryParameter("address", email)
                    .addQueryParameter("limit", "20")
                    .addQueryParameter("offset", "0")
                    .build());
        }
        return urls;
    }

    private JsonNode extractMailItems(JsonNode root) {
        if (root == null) {
            return null;
        }
        if (root.isArray()) {
            return root;
        }
        if (root.has("results") && root.get("results").isArray()) {
            return root.get("results");
        }
        if (root.has("list") && root.get("list").isArray()) {
            return root.get("list");
        }
        return null;
    }

    /**
     * 对已存在账号执行 passwordless OTP 重新登录，尝试补回 token。
     */
    public RegistrationResult recoverTokenWithEmailOtp(UserConfig config, String email) {
        return recoverTokenWithEmailOtp(config, email, null);
    }

    public RegistrationResult recoverTokenWithEmailOtp(UserConfig config, String email, String password) {
        long startAt = System.currentTimeMillis();
        if (config == null) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("CONFIG")
                    .email(email)
                    .error("未配置有效的邮箱/接口/密码")
                    .build();
        }
        if (!StringUtils.hasText(email)) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("INPUT")
                    .email(email)
                    .error("邮箱不能为空")
                    .build();
        }

        String proxyUrl = trimToNull(config.getProxyUrl());
        OkHttpClient proxySafariClient = withProxy(safariImpersonatorClient, proxyUrl);
        OkHttpClient proxyTls12Client = withProxy(tls12Client, proxyUrl);
        OkHttpClient proxyDefaultClient = withProxy(defaultClient, proxyUrl);

        InMemoryCookieJar cookieJar = new InMemoryCookieJar();
        OkHttpClient authClient = proxySafariClient.newBuilder().cookieJar(cookieJar).build();
        OkHttpClient authTls12Client = proxyTls12Client.newBuilder().cookieJar(cookieJar).build();
        OkHttpClient authNoRedirectClient = authClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        OkHttpClient authNoRedirectTls12Client = authTls12Client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build();

        OAuthStart oauth = generateOauthStart();
        Request authReq = new Request.Builder()
                .url(oauth.authUrl)
                .header("User-Agent", DEFAULT_UA)
                .header("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build();
        try (Response resp = executeAuthRequest(authClient, authTls12Client, authReq)) {
            if (resp.body() != null) {
                resp.body().close();
            }
        } catch (Exception e) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("OAUTH_AUTHORIZE")
                    .email(email)
                    .error("OAuth 初始化失败: " + e.getMessage())
                    .build();
        }

        String did = cookieJar.getCookieValue("oai-did", "auth.openai.com");
        if (!StringUtils.hasText(did)) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("OAUTH_AUTHORIZE")
                    .email(email)
                    .error("未获取到 oai-did")
                    .build();
        }

        String sentinelHeader;
        try {
            String sentinelToken = requestSentinelToken(proxySafariClient, proxySafariClient, did);
            sentinelHeader = buildSentinelHeader(did, sentinelToken);
        } catch (Exception e) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("SENTINEL")
                    .email(email)
                    .error("Sentinel 失败: " + e.getMessage())
                    .build();
        }

        String loginBody = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"screen_hint\":\"login\"}";
        Request loginReq = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/authorize/continue")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/login")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("openai-sentinel-token", sentinelHeader)
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(loginBody, JSON))
                .build();

        String continueUrl = "";
        String pageType = "";
        String loginMethod = "";
        try (Response loginResp = executeAuthRequest(authClient, authTls12Client, loginReq)) {
            String body = loginResp.body() != null ? loginResp.body().string() : "";
            if (loginResp.code() != 200) {
                return RegistrationResult.builder()
                        .success(false)
                        .stage("LOGIN")
                        .email(email)
                        .error("登录入口失败: " + loginResp.code() + " " + body)
                        .build();
            }
            JsonNode json = tryParseJson(body);
            if (json.has("continue_url")) {
                continueUrl = json.get("continue_url").asText("");
            } else {
                continueUrl = extractContinueUrlFromText(body);
            }
            JsonNode page = json.get("page");
            if (page != null && page.has("type")) {
                pageType = page.get("type").asText("");
            }
            if (json.has("method")) {
                loginMethod = json.get("method").asText("");
            }
            String contentType = loginResp.header("content-type", "");
            log.info("[Recover] login pageType={} method={} continue_url={} contentType={} fields={}",
                    pageType, loginMethod, redactUrl(continueUrl), contentType, listJsonFields(json));
        } catch (Exception e) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("LOGIN")
                    .email(email)
                    .error("登录入口异常: " + e.getMessage())
                    .build();
        }

        boolean needOtp = continueUrl.contains("otp") || continueUrl.contains("verify");
        if (!needOtp && StringUtils.hasText(pageType)) {
            String lower = pageType.toLowerCase();
            needOtp = lower.contains("otp") || lower.contains("verification");
        }

        boolean passwordAttempted = false;
        if (StringUtils.hasText(password)) {
            String lower = StringUtils.hasText(pageType) ? pageType.toLowerCase() : "";
            if (lower.contains("password") || continueUrl.contains("password")) {
                passwordAttempted = true;
                log.info("[Recover] 登录页提示需要密码，先尝试密码登录");
                String pwdContinueUrl = tryPasswordLogin(authClient, authTls12Client, sentinelHeader, email, password, continueUrl, loginMethod, oauth);
                if (StringUtils.hasText(pwdContinueUrl)) {
                    followContinueForSession(authClient, authTls12Client, pwdContinueUrl);
                }
            }
        }

        boolean forceOtp = false;
        if (!needOtp) {
            String lower = StringUtils.hasText(pageType) ? pageType.toLowerCase() : "";
            if (!StringUtils.hasText(continueUrl)
                    || lower.contains("login")
                    || lower.contains("password")
                    || lower.contains("identifier")) {
                forceOtp = true;
                log.info("[Recover] continue_url 未指向 OTP，尝试强制走 OTP 登录");
            }
        }

        if (!needOtp && StringUtils.hasText(continueUrl)) {
            log.info("[Recover] 未标记 OTP，先跟进 continue_url 完善登录态");
            followContinueForSession(authClient, authTls12Client, continueUrl);
        }

        String authCookie = cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com");
        if (StringUtils.hasText(authCookie)) {
            log.info("[Recover] 已获取授权 Cookie，跳过 OTP");
        }

        boolean otpValidated = false;
        if (!StringUtils.hasText(authCookie) && (needOtp || forceOtp)) {
            boolean sent = sendPasswordlessOtp(authClient, authTls12Client, sentinelHeader, email, continueUrl);
            if (!sent) {
                log.warn("[Warn] Passwordless OTP 未确认发送成功，继续等待收件以兜底");
            }

            String code = waitForOtpCode(email, config, proxyDefaultClient, proxyTls12Client);
            if (!StringUtils.hasText(code)) {
                if (StringUtils.hasText(password)) {
                    log.warn("[Warn] 未收到 OTP，尝试使用密码登录兜底");
                } else {
                    return RegistrationResult.builder()
                            .success(false)
                            .stage("OTP_WAIT")
                            .email(email)
                            .error("未收到 OTP")
                            .build();
                }
            }

            if (StringUtils.hasText(code)) {
                OtpValidationResult validated = validatePasswordlessOtp(authClient, authTls12Client, sentinelHeader, email, code);
                if (validated == null || !validated.success) {
                    if (!StringUtils.hasText(password)) {
                        return RegistrationResult.builder()
                                .success(false)
                                .stage("OTP_VALIDATE")
                                .email(email)
                                .error("OTP 校验失败")
                                .build();
                    }
                } else {
                    otpValidated = true;
                    if (StringUtils.hasText(validated.continueUrl)) {
                        boolean followOk = followContinueForSession(authClient, authTls12Client, validated.continueUrl);
                        if (!followOk) {
                            log.warn("[Warn] OTP continue_url 跟进异常，仍尝试继续获取 workspace");
                        }
                    } else {
                        log.info("[Recover] OTP 校验成功但未返回 continue_url，直接进入 workspace 获取");
                    }
                }
            }
        } else if (StringUtils.hasText(continueUrl)) {
            log.info("[Recover] 未走 OTP，尝试跟进 continue_url 以完善登录态");
            followContinueForSession(authClient, authTls12Client, continueUrl);
        }

        authCookie = cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com");
        if (!StringUtils.hasText(authCookie) && StringUtils.hasText(password) && !passwordAttempted) {
            String pwdContinueUrl = tryPasswordLogin(authClient, authTls12Client, sentinelHeader, email, password, continueUrl, loginMethod, oauth);
            if (StringUtils.hasText(pwdContinueUrl)) {
                followContinueForSession(authClient, authTls12Client, pwdContinueUrl);
            }
            authCookie = cookieJar.getCookieValue("oai-client-auth-session", "auth.openai.com");
            if (StringUtils.hasText(authCookie)) {
                log.info("[Recover] 密码登录补救成功，已获取授权 Cookie");
            }
        }
        if (!StringUtils.hasText(authCookie)) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("COOKIE")
                    .email(email)
                    .error("未获取到授权 Cookie")
                    .build();
        }

        String workspaceId = extractWorkspaceId(authCookie);
        if (!StringUtils.hasText(workspaceId)) {
            workspaceId = fetchWorkspaceIdFromApi(authClient, authTls12Client, sentinelHeader);
        }
        String continueUrl2 = requestWorkspaceSelect(authClient, authTls12Client, workspaceId, sentinelHeader);
        if (!StringUtils.hasText(continueUrl2)) {
            continueUrl2 = requestWorkspaceSelect(authClient, authTls12Client, null, sentinelHeader);
        }
        if (!StringUtils.hasText(continueUrl2)) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("WORKSPACE")
                    .email(email)
                    .error("workspace/select 响应缺少 continue_url")
                    .build();
        }

        String tokenJson;
        try {
            tokenJson = followRedirectsAndExchange(authNoRedirectClient, authNoRedirectTls12Client, proxyDefaultClient, continueUrl2, oauth);
        } catch (Exception e) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("TOKEN_EXCHANGE")
                    .email(email)
                    .error("token 交换失败: " + e.getMessage())
                    .build();
        }

        if (!StringUtils.hasText(tokenJson)) {
            return RegistrationResult.builder()
                    .success(false)
                    .stage("TOKEN_EXCHANGE")
                    .email(email)
                    .error("未能获取 token")
                    .build();
        }

        return RegistrationResult.builder()
                .success(true)
                .stage("RECOVER_DONE")
                .email(email)
                .tokenJson(tokenJson)
                .build();
    }

    /**
     * 解析提取验证码
     */
    private String extractOtpCode(String content) {
        if (content == null || content.trim().isEmpty()) return null;

        String[] patterns = {
                "Your ChatGPT code is\\s*(\\d{6})",
                "ChatGPT code is\\s*(\\d{6})",
                "verification code to continue:\\s*(\\d{6})",
                "Subject:.*?(\\d{6})"
        };

        for (String regex : patterns) {
            Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(content);
            if (m.find()) {
                return m.group(1);
            }
        }

        Matcher fallback = Pattern.compile("(?<!\\d)(\\d{6})(?!\\d)").matcher(content);
        if (fallback.find()) {
            return fallback.group(1);
        }

        return null;
    }

    private OtpValidationResult validateEmailOtpForSessionReuse(OkHttpClient authClient,
                                                                OkHttpClient authTls12Client,
                                                                String code,
                                                                String did) {
        if (!StringUtils.hasText(code)) {
            return new OtpValidationResult(false, null);
        }
        Request.Builder builder = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/email-otp/validate")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/email-verification")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA);
        if (StringUtils.hasText(did)) {
            builder.header("oai-device-id", did);
        }
        Request request = builder.post(RequestBody.create("{\"code\":\"" + code + "\"}", JSON)).build();
        try (Response resp = executeAuthRequest(authClient, authTls12Client, request)) {
            String respBody = resp.body() != null ? resp.body().string() : "";
            String contentType = resp.header("content-type", "");
            String cookieNames = summarizeSetCookieNames(resp.headers());
            if (resp.code() != 200) {
                log.warn("[Warn] session reuse OTP validate failed: code={} contentType={} setCookie={} body={}",
                        resp.code(), contentType, cookieNames, summarizeBody(respBody));
                return new OtpValidationResult(false, null);
            }
            JsonNode json = tryParseJson(respBody);
            String continueUrl = "";
            if (json.has("continue_url")) {
                continueUrl = json.get("continue_url").asText("");
            } else {
                continueUrl = extractContinueUrlFromText(respBody);
            }
            log.info("[Recover] session reuse OTP validated: continue_url={} contentType={} setCookie={}",
                    redactUrl(continueUrl), contentType, cookieNames);
            return new OtpValidationResult(true, continueUrl);
        } catch (Exception e) {
            log.warn("[Warn] session reuse OTP validate error: {}", e.getMessage());
            return new OtpValidationResult(false, null);
        }
    }

    private boolean sendPasswordlessOtp(OkHttpClient authClient,
                                        OkHttpClient authTls12Client,
                                        String sentinelHeader,
                                        String email,
                                        String continueUrl) {
        String targetUrl = "";
        if (StringUtils.hasText(continueUrl)) {
            targetUrl = continueUrl.startsWith("http") ? continueUrl : "https://auth.openai.com" + continueUrl;
        }
        if (StringUtils.hasText(targetUrl)) {
            Request otpSendReq = new Request.Builder()
                    .url(targetUrl)
                    .header("origin", "https://auth.openai.com")
                    .header("referer", "https://auth.openai.com/login")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("openai-sentinel-token", sentinelHeader)
                    .header("User-Agent", DEFAULT_UA)
                    .post(RequestBody.create("{}", JSON))
                    .build();
            try (Response resp = executeAuthRequest(authClient, authTls12Client, otpSendReq)) {
                if (resp.code() == 200) {
                    return true;
                }
                String body = resp.body() != null ? resp.body().string() : "";
                log.warn("[Warn] Passwordless OTP 发送失败: {} {}", resp.code(), body);
            } catch (Exception e) {
                log.warn("[Warn] Passwordless OTP 发送异常: {}", e.getMessage());
            }
        }

        String body = "{\"email\":\"" + email + "\"}";
        Request fallbackReq = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/passwordless/send-otp")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/login")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("openai-sentinel-token", sentinelHeader)
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(body, JSON))
                .build();
        try (Response resp = executeAuthRequest(authClient, authTls12Client, fallbackReq)) {
            if (resp.code() == 200) {
                return true;
            }
            String respBody = resp.body() != null ? resp.body().string() : "";
            log.warn("[Warn] Passwordless OTP 兜底发送失败: {} {}", resp.code(), respBody);
        } catch (Exception e) {
            log.warn("[Warn] Passwordless OTP 兜底发送异常: {}", e.getMessage());
        }
        return false;
    }

    private OtpValidationResult validatePasswordlessOtp(OkHttpClient authClient,
                                                        OkHttpClient authTls12Client,
                                                        String sentinelHeader,
                                                        String email,
                                                        String code) {
        String codeBody = "{\"code\":\"" + code + "\"}";
        OtpValidationResult result = validateOtpEndpoint(authClient, authTls12Client,
                "https://auth.openai.com/api/accounts/email-otp/validate",
                "https://auth.openai.com/email-verification",
                sentinelHeader,
                codeBody);
        if (result != null && result.success) {
            return result;
        }

        String pwdBody = "{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}";
        result = validateOtpEndpoint(authClient, authTls12Client,
                "https://auth.openai.com/api/accounts/passwordless/verify",
                "https://auth.openai.com/login",
                sentinelHeader,
                pwdBody);
        if (result != null && result.success) {
            return result;
        }

        return validateOtpEndpoint(authClient, authTls12Client,
                "https://auth.openai.com/api/accounts/passwordless/verify-otp",
                "https://auth.openai.com/login",
                sentinelHeader,
                pwdBody);
    }

    private OtpValidationResult validateOtpEndpoint(OkHttpClient authClient,
                                                    OkHttpClient authTls12Client,
                                                    String url,
                                                    String referer,
                                                    String sentinelHeader,
                                                    String body) {
        Request request = new Request.Builder()
                .url(url)
                .header("origin", "https://auth.openai.com")
                .header("referer", referer)
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("openai-sentinel-token", sentinelHeader)
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(body, JSON))
                .build();
        try (Response resp = executeAuthRequest(authClient, authTls12Client, request)) {
            String respBody = resp.body() != null ? resp.body().string() : "";
            String contentType = resp.header("content-type", "");
            String cookieNames = summarizeSetCookieNames(resp.headers());
            if (resp.code() == 200) {
                String continueUrl = extractContinueUrlFromText(respBody);
                if (StringUtils.hasText(continueUrl)) {
                    log.info("[Recover] OTP validate continue_url: {}", redactUrl(continueUrl));
                } else {
                    log.info("[Recover] OTP 校验成功但未返回 continue_url: contentType={} setCookie={} body={}",
                            contentType, cookieNames, summarizeBody(respBody));
                }
                return new OtpValidationResult(true, continueUrl);
            }
            log.warn("[Warn] OTP 校验失败: {} contentType={} setCookie={} body={}",
                    resp.code(), contentType, cookieNames, summarizeBody(respBody));
        } catch (Exception e) {
            log.warn("[Warn] OTP 校验异常: {}", e.getMessage());
        }
        return new OtpValidationResult(false, null);
    }

    private RegistrationResult fail(Long logId, String stage, String email, String password, String error, long startAt) {
        long duration = System.currentTimeMillis() - startAt;
        registrationLogService.markFailed(logId, stage, error, duration, email);
        return RegistrationResult.builder()
                .success(false)
                .stage(stage)
                .email(email)
                .password(password)
                .error(error)
                .registrationLogId(logId)
                .build();
    }

    private RegistrationResult success(Long logId, String stage, String email, String password, String tokenJson, long startAt) {
        long duration = System.currentTimeMillis() - startAt;
        registrationLogService.markSuccess(logId, stage, duration, email);
        return RegistrationResult.builder()
                .success(true)
                .stage(stage)
                .email(email)
                .password(password)
                .tokenJson(tokenJson)
                .registrationLogId(logId)
                .build();
    }

    private Response executeWithTlsFallback(Request request, OkHttpClient defaultClient, OkHttpClient tls12Client) throws IOException {
        try {
            return defaultClient.newCall(request).execute();
        } catch (SSLHandshakeException e) {
            log.warn("[Warn] 默认 TLS 握手失败，尝试 TLS 1.2-only 重试", e);
            return tls12Client.newCall(request).execute();
        }
    }

    private String requestSentinelToken(OkHttpClient authClient, OkHttpClient authTls12Client, String did) throws IOException {
        return requestSentinelToken(authClient, authTls12Client, did, "authorize_continue");
    }

    private String requestSentinelToken(OkHttpClient authClient,
                                        OkHttpClient authTls12Client,
                                        String did,
                                        String flow) throws IOException {
        String effectiveFlow = StringUtils.hasText(flow) ? flow : "authorize_continue";
        String body = "{\"p\":\"\",\"id\":\"" + did + "\",\"flow\":\"" + effectiveFlow + "\"}";
        Request request = new Request.Builder()
                .url("https://sentinel.openai.com/backend-api/sentinel/req")
                .header("origin", "https://sentinel.openai.com")
                .header("referer", "https://sentinel.openai.com/backend-api/sentinel/frame.html?sv=20260219f9f6")
                .header("content-type", "text/plain;charset=UTF-8")
                .header("User-Agent", DEFAULT_UA)
                .post(RequestBody.create(body, MediaType.get("text/plain;charset=UTF-8")))
                .build();

        try (Response response = executeAuthRequest(authClient, authTls12Client, request)) {
            if (response.code() != 200 || response.body() == null) {
                String resp = response.body() != null ? response.body().string() : "";
                throw new IOException("sentinel status " + response.code() + " " + resp);
            }
            JsonNode json = objectMapper.readTree(response.body().string());
            if (!json.has("token")) {
                throw new IOException("sentinel 响应缺少 token");
            }
            return json.get("token").asText();
        }
    }

    private String buildSentinelHeader(String did, String token) {
        return buildSentinelHeader(did, token, "authorize_continue");
    }

    private String buildSentinelHeader(String did, String token, String flow) {
        String effectiveFlow = StringUtils.hasText(flow) ? flow : "authorize_continue";
        return "{\"p\": \"\", \"t\": \"\", \"c\": \"" + token + "\", \"id\": \"" + did + "\", \"flow\": \"" + effectiveFlow + "\"}";
    }

    private String followRedirectsAndExchange(OkHttpClient authClient, OkHttpClient authTls12Client, OkHttpClient tokenClient, String startUrl, OAuthStart oauth) throws IOException {
        String currentUrl = startUrl;
        log.info("[PyAlign][Step-12] OAuth continue URL: {}", currentUrl);
        for (int i = 0; i < 8; i++) {
            Request req = new Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", DEFAULT_UA)
                    .header("accept", "text/html,application/json")
                    .get()
                    .build();
            try (Response resp = executeAuthRequestWithIllegalParameterFallback(authClient, authTls12Client, req)) {
                int code = resp.code();
                String location = resp.header("Location");
                String body = resp.body() != null ? resp.body().string() : "";
                if (code >= 300 && code < 400 && StringUtils.hasText(location)) {
                    String nextUrl = resolveUrl(currentUrl, location);
                    if (nextUrl.contains("code=") && nextUrl.contains("state=")) {
                        return submitCallbackUrl(nextUrl, oauth, tokenClient);
                    }
                    log.info("[PyAlign][Step-12] Redirect {} -> {}", currentUrl, nextUrl);
                    currentUrl = nextUrl;
                    continue;
                }

                if (code >= 200 && code < 300 && StringUtils.hasText(body)) {
                    String nextUrl = extractContinueUrlFromText(body);
                    if (!StringUtils.hasText(nextUrl)) {
                        nextUrl = extractRedirectUrlFromText(body);
                    }
                    if (StringUtils.hasText(nextUrl)) {
                        String resolved = resolveUrl(currentUrl, nextUrl);
                        if (resolved.contains("code=") && resolved.contains("state=")) {
                            return submitCallbackUrl(resolved, oauth, tokenClient);
                        }
                        log.info("[PyAlign][Step-12] Continue {} -> {}", currentUrl, resolved);
                        currentUrl = resolved;
                        continue;
                    }
                }

                if (StringUtils.hasText(body)) {
                    String hint = body.length() > 300 ? body.substring(0, 300) + "..." : body;
                    log.warn("[Warn] OAuth continue no redirect: code={} body={}", code, hint);
                } else {
                    log.warn("[Warn] OAuth continue no redirect: code={}", code);
                }
                break;
            }
        }
        return null;
    }

    private Response executeAuthRequestWithIllegalParameterFallback(OkHttpClient authClient,
                                                                    OkHttpClient authTls12Client,
                                                                    Request request) throws IOException {
        try {
            return executeAuthRequest(authClient, authTls12Client, request);
        } catch (IOException ex) {
            if (!containsIllegalParameter(ex)) {
                throw ex;
            }
            log.warn("[Warn] OAuth 跳转命中 illegal_parameter，降级 HTTP/1.1 重试");
            OkHttpClient http11Client = authTls12Client.newBuilder()
                    .protocols(List.of(Protocol.HTTP_1_1))
                    .retryOnConnectionFailure(false)
                    .build();
            Request retryReq = request.newBuilder()
                    .header("connection", "close")
                    .build();
            return http11Client.newCall(retryReq).execute();
        }
    }

    private boolean containsIllegalParameter(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String msg = current.getMessage();
            if (StringUtils.hasText(msg) && msg.toLowerCase().contains("illegal_parameter")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private Response executeAuthRequest(OkHttpClient authClient, OkHttpClient authTls12Client, Request request) throws IOException {
        try {
            return authClient.newCall(request).execute();
        } catch (SSLHandshakeException e) {
            log.warn("[Warn] Auth TLS 握手失败，尝试 TLS 1.2-only 重试", e);
            return authTls12Client.newCall(request).execute();
        }
    }

    private Response executeTokenRequestWithFallback(Request request, OkHttpClient preferredClient) throws IOException {
        List<OkHttpClient> candidates = new ArrayList<>();
        if (preferredClient != null) {
            candidates.add(preferredClient);
        }
        // 对齐 v4：token 交换优先走标准栈，再回退代理栈。
        candidates.add(defaultClient);
        candidates.add(tls12Client);

        Proxy preferredProxy = preferredClient != null ? preferredClient.proxy() : null;
        if (preferredProxy != null) {
            candidates.add(withProxy(defaultClient, preferredProxy));
            candidates.add(withProxy(tls12Client, preferredProxy));
        }

        IOException lastError = null;
        for (int i = 0; i < candidates.size(); i++) {
            OkHttpClient candidate = candidates.get(i);
            String proxyInfo = describeProxy(candidate);
            try {
                log.info("[Token] oauth/token attempt={} proxy={}", i + 1, proxyInfo);
                return candidate.newCall(request).execute();
            } catch (IOException ex) {
                lastError = ex;
                log.warn("[Warn] oauth/token attempt={} 失败: proxy={} err={}", i + 1, proxyInfo, ex.getMessage());
                if (!(ex instanceof SSLHandshakeException) && !containsIllegalParameter(ex)) {
                    continue;
                }
                try {
                    OkHttpClient http11Client = candidate.newBuilder()
                            .protocols(List.of(Protocol.HTTP_1_1))
                            .retryOnConnectionFailure(false)
                            .build();
                    Request retryReq = request.newBuilder()
                            .header("connection", "close")
                            .build();
                    log.warn("[Warn] oauth/token attempt={} 命中 TLS/illegal_parameter，降级 HTTP/1.1 重试", i + 1);
                    return http11Client.newCall(retryReq).execute();
                } catch (IOException retryEx) {
                    lastError = retryEx;
                    log.warn("[Warn] oauth/token attempt={} HTTP/1.1 重试失败: proxy={} err={}",
                            i + 1, proxyInfo, retryEx.getMessage());
                }
            }
        }

        if (lastError != null) {
            throw lastError;
        }
        throw new IOException("oauth/token 交换失败");
    }

    private String describeProxy(OkHttpClient client) {
        if (client == null) {
            return "null";
        }
        Proxy proxy = client.proxy();
        if (proxy == null || proxy.address() == null) {
            return "DIRECT";
        }
        return proxy.type() + ":" + proxy.address();
    }

    private Response executeWithRetry(OkHttpClient authClient, OkHttpClient authTls12Client, Request request, int retries) throws IOException {
        IOException lastError = null;
        for (int attempt = 0; attempt <= retries; attempt++) {
            try {
                return executeAuthRequest(authClient, authTls12Client, request);
            } catch (IOException e) {
                lastError = e;
                if (attempt >= retries) {
                    break;
                }
                try {
                    Thread.sleep(2000L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        if (lastError != null) {
            throw lastError;
        }
        throw new IOException("request failed without exception");
    }

    private boolean followContinueForSession(OkHttpClient authClient, OkHttpClient authTls12Client, String continueUrl) {
        if (!StringUtils.hasText(continueUrl)) {
            return false;
        }
        String currentUrl = continueUrl.startsWith("http") ? continueUrl : "https://auth.openai.com" + continueUrl;
        log.info("[Recover] Follow continue_url start: {}", redactUrl(currentUrl));
        for (int i = 0; i < 6; i++) {
            Request req = new Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", DEFAULT_UA)
                    .header("accept", "text/html,application/json")
                    .get()
                    .build();
            try (Response resp = executeAuthRequest(authClient, authTls12Client, req)) {
                int code = resp.code();
                String location = resp.header("Location");
                String contentType = resp.header("content-type", "");
                String cookieNames = summarizeSetCookieNames(resp.headers());
                String body = resp.body() != null ? resp.body().string() : "";
                if (code >= 300 && code < 400 && StringUtils.hasText(location)) {
                    String next = resolveUrl(currentUrl, location);
                    log.info("[Recover] continue redirect {} -> {}", redactUrl(currentUrl), redactUrl(next));
                    currentUrl = next;
                    continue;
                }
                String extracted = extractContinueUrlFromText(body);
                if (StringUtils.hasText(extracted)) {
                    String next = resolveUrl(currentUrl, extracted);
                    log.info("[Recover] continue_url in body {} -> {}", redactUrl(currentUrl), redactUrl(next));
                    currentUrl = next;
                    continue;
                }
                log.info("[Recover] continue_url stop: code={} contentType={} setCookie={} body={}",
                        code, contentType, cookieNames, summarizeBody(body));
                return true;
            } catch (Exception e) {
                log.warn("[Warn] continue_url 跟进异常: {}", e.getMessage());
                return false;
            }
        }
        log.warn("[Warn] continue_url 跟进超过最大次数，停止");
        return true;
    }

    private String tryPasswordVerify(OkHttpClient authClient,
                                     OkHttpClient authTls12Client,
                                     String did,
                                     String password,
                                     String sentinelHeader) {
        if (!StringUtils.hasText(password)) {
            return null;
        }
        Request.Builder builder = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/password/verify")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/log-in/password")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA);
        if (StringUtils.hasText(sentinelHeader)) {
            builder.header("openai-sentinel-token", sentinelHeader);
        }
        if (StringUtils.hasText(did)) {
            builder.header("oai-device-id", did);
        }

        Request request = builder.post(RequestBody.create("{\"password\":\"" + password + "\"}", JSON)).build();
        try (Response resp = executeAuthRequest(authClient, authTls12Client, request)) {
            String respBody = resp.body() != null ? resp.body().string() : "";
            String contentType = resp.header("content-type", "");
            String cookieNames = summarizeSetCookieNames(resp.headers());
            if (resp.code() != 200) {
                log.warn("[Warn] password/verify failed: code={} contentType={} setCookie={} body={}",
                        resp.code(), contentType, cookieNames, summarizeBody(respBody));
                return null;
            }
            JsonNode json = tryParseJson(respBody);
            String continueUrl = json.has("continue_url")
                    ? json.get("continue_url").asText("")
                    : extractContinueUrlFromText(respBody);
            String pageType = "";
            JsonNode page = json.get("page");
            if (page != null && page.has("type")) {
                pageType = page.get("type").asText("");
            }
            log.info("[Recover] password/verify response: pageType={} continue_url={} contentType={} setCookie={}",
                    pageType, redactUrl(continueUrl), contentType, cookieNames);
            return StringUtils.hasText(continueUrl) ? continueUrl : null;
        } catch (Exception e) {
            log.warn("[Warn] password/verify error: {}", e.getMessage());
            return null;
        }
    }

    private String tryPasswordLogin(OkHttpClient authClient,
                                    OkHttpClient authTls12Client,
                                    String sentinelHeader,
                                    String email,
                                    String password,
                                    String continueUrlHint,
                                    String loginMethod,
                                    OAuthStart oauth) {
        return tryPasswordLogin(
                authClient,
                authTls12Client,
                sentinelHeader,
                email,
                password,
                continueUrlHint,
                loginMethod,
                oauth,
                null,
                null
        );
    }

    private String tryPasswordLogin(OkHttpClient authClient,
                                    OkHttpClient authTls12Client,
                                    String sentinelHeader,
                                    String email,
                                    String password,
                                    String continueUrlHint,
                                    String loginMethod,
                                    OAuthStart oauth,
                                    String did,
                                    String passwordSentinelHeader) {
        if (!StringUtils.hasText(password)) {
            return null;
        }
        String effectiveSentinel = StringUtils.hasText(passwordSentinelHeader) ? passwordSentinelHeader : sentinelHeader;
        String[] targets = new String[] {
                continueUrlHint,
                "https://auth.openai.com/api/accounts/authorize/continue",
                "https://auth.openai.com/api/accounts/login"
        };
        String bodyWithUser = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"password\":{\"value\":\"" + password + "\"},\"screen_hint\":\"login\"}";
        String bodyWithAction = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"password\":{\"value\":\"" + password + "\"},\"screen_hint\":\"login\",\"action\":\"login\"}";
        String bodySimple = "{\"password\":{\"value\":\"" + password + "\"}}";
        String bodyPlainPassword = "{\"password\":\"" + password + "\"}";
        String bodyCredentialsObject = "{\"credentials\":{\"type\":\"password\",\"value\":\"" + password + "\"}}";
        String bodyCredentialsString = "{\"credentials\":\"" + password + "\"}";
        String bodyFlatUser = "{\"username\":\"" + email + "\",\"password\":\"" + password + "\"}";
        String bodyFlatEmail = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
        String method = StringUtils.hasText(loginMethod) ? loginMethod : "password";
        String bodyWithMethod = "{\"method\":\"" + method + "\",\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"password\":{\"value\":\"" + password + "\"}}";
        String bodyWithOauth = null;
        if (oauth != null && StringUtils.hasText(oauth.state)) {
            bodyWithOauth = "{\"username\":{\"value\":\"" + email + "\",\"kind\":\"email\"},\"password\":{\"value\":\"" + password + "\"},\"screen_hint\":\"login\",\"action\":\"login\",\"client_id\":\"" + CLIENT_ID + "\",\"redirect_uri\":\"" + oauth.redirectUri + "\",\"state\":\"" + oauth.state + "\"}";
        }

        for (String target : targets) {
            if (!StringUtils.hasText(target)) {
                continue;
            }
            String url = target.startsWith("http") ? target : "https://auth.openai.com" + target;
            if (url.contains("/log-in/") && !url.contains("/api/")) {
                log.info("[Recover] 密码登录跳过非 API 页面: {}", redactUrl(url));
                continue;
            }
            boolean isAuthorizeContinue = url.contains("authorize/continue");
            boolean isLoginApi = url.contains("/api/accounts/login");
            String[] bodies;
            if (isLoginApi) {
                bodies = new String[] { bodyFlatEmail, bodyFlatUser, bodyWithUser };
            } else if (isAuthorizeContinue) {
                if (bodyWithOauth != null) {
                    bodies = new String[] {
                            bodyCredentialsObject, bodyCredentialsString,
                            bodyWithOauth, bodyWithAction, bodyWithUser, bodyWithMethod, bodySimple, bodyPlainPassword
                    };
                } else {
                    bodies = new String[] {
                            bodyCredentialsObject, bodyCredentialsString,
                            bodyWithAction, bodyWithUser, bodyWithMethod, bodySimple, bodyPlainPassword
                    };
                }
            } else {
                if (bodyWithOauth != null) {
                    bodies = new String[] {
                            bodyCredentialsObject, bodyCredentialsString,
                            bodyPlainPassword, bodySimple, bodyWithUser, bodyWithAction, bodyWithMethod, bodyWithOauth
                    };
                } else {
                    bodies = new String[] {
                            bodyCredentialsObject, bodyCredentialsString,
                            bodyPlainPassword, bodySimple, bodyWithUser, bodyWithAction, bodyWithMethod
                    };
                }
            }

            for (String body : bodies) {
                String referer = isLoginApi ? "https://auth.openai.com/log-in" : "https://auth.openai.com/log-in/password";
                Request.Builder reqBuilder = new Request.Builder()
                        .url(url)
                        .header("origin", "https://auth.openai.com")
                        .header("referer", referer)
                        .header("accept", "application/json")
                        .header("content-type", "application/json")
                        .header("User-Agent", DEFAULT_UA);
                if (StringUtils.hasText(effectiveSentinel)) {
                    reqBuilder.header("openai-sentinel-token", effectiveSentinel);
                }
                if (StringUtils.hasText(did)) {
                    reqBuilder.header("oai-device-id", did);
                }
                Request request = reqBuilder.post(RequestBody.create(body, JSON)).build();

                try (Response resp = executeAuthRequest(authClient, authTls12Client, request)) {
                    String respBody = resp.body() != null ? resp.body().string() : "";
                    String contentType = resp.header("content-type", "");
                    String cookieNames = summarizeSetCookieNames(resp.headers());
                    if (resp.code() >= 300 && resp.code() < 400) {
                        String location = resp.header("Location", "");
                        if (StringUtils.hasText(location)) {
                            String next = resolveUrl(url, location);
                            log.info("[Recover] 密码登录跳转: code={} location={} contentType={} setCookie={}",
                                    resp.code(), redactUrl(next), contentType, cookieNames);
                            return next;
                        }
                    }
                    if (resp.code() == 200) {
                        JsonNode json = tryParseJson(respBody);
                        String continueUrl = "";
                        if (json.has("continue_url")) {
                            continueUrl = json.get("continue_url").asText("");
                        } else {
                            continueUrl = extractContinueUrlFromText(respBody);
                        }
                        String pageType = "";
                        JsonNode page = json.get("page");
                        if (page != null && page.has("type")) {
                            pageType = page.get("type").asText("");
                        }
                        log.info("[Recover] 密码登录响应: code=200 pageType={} continue_url={} contentType={} setCookie={}",
                                pageType, redactUrl(continueUrl), contentType, cookieNames);
                        if (StringUtils.hasText(continueUrl)) {
                            return continueUrl;
                        }
                    } else {
                        log.warn("[Warn] 密码登录失败: code={} contentType={} setCookie={} body={}",
                                resp.code(), contentType, cookieNames, summarizeBody(respBody));
                    }
                } catch (Exception e) {
                    log.warn("[Warn] 密码登录异常: {}", e.getMessage());
                }
            }
        }
        return null;
    }

    private String submitCallbackUrl(String callbackUrl, OAuthStart oauth, OkHttpClient tokenClient) throws IOException {
        CallbackInfo info = parseCallbackUrl(callbackUrl);
        if (info.error != null && !info.error.isEmpty()) {
            throw new IOException("oauth error: " + info.error + " " + info.errorDescription);
        }
        if (info.code == null || info.code.isEmpty()) {
            throw new IOException("callback url missing code");
        }
        if (info.state == null || info.state.isEmpty()) {
            throw new IOException("callback url missing state");
        }
        if (!info.state.equals(oauth.state)) {
            throw new IOException("state mismatch");
        }

        String form = "grant_type=authorization_code"
                + "&client_id=" + urlEncode(CLIENT_ID)
                + "&code=" + urlEncode(info.code)
                + "&redirect_uri=" + urlEncode(oauth.redirectUri)
                + "&code_verifier=" + urlEncode(oauth.codeVerifier);

        RequestBody body = RequestBody.create(form, MediaType.get("application/x-www-form-urlencoded"));
        Request request = new Request.Builder()
                .url(TOKEN_URL)
                .header("Accept", "application/json")
                .post(body)
                .build();

        try (Response response = executeTokenRequestWithFallback(request, tokenClient)) {
            if (response.code() != 200 || response.body() == null) {
                String resp = response.body() != null ? response.body().string() : "";
                throw new IOException("token exchange failed: " + response.code() + " " + resp);
            }
            JsonNode json = objectMapper.readTree(response.body().string());
            return buildTokenConfig(json);
        }
    }

    private String buildTokenConfig(JsonNode json) throws IOException {
        String accessToken = json.has("access_token") ? json.get("access_token").asText("") : "";
        String refreshToken = json.has("refresh_token") ? json.get("refresh_token").asText("") : "";
        String idToken = json.has("id_token") ? json.get("id_token").asText("") : "";
        int expiresIn = json.has("expires_in") ? json.get("expires_in").asInt(0) : 0;

        JsonNode claims = jwtClaimsNoVerify(idToken);
        String email = claims.has("email") ? claims.get("email").asText("") : "";
        String accountId = "";
        JsonNode auth = claims.get("https://api.openai.com/auth");
        if (auth != null && auth.has("chatgpt_account_id")) {
            accountId = auth.get("chatgpt_account_id").asText("");
        }
        if (accountId == null || accountId.isEmpty()) {
            JsonNode accessClaims = jwtClaimsNoVerify(accessToken);
            JsonNode accessAuth = accessClaims.get("https://api.openai.com/auth");
            if (accessAuth != null && accessAuth.has("chatgpt_account_id")) {
                accountId = accessAuth.get("chatgpt_account_id").asText("");
            }
        }

        Instant now = Instant.now();
        Instant expired = now.plusSeconds(Math.max(expiresIn, 0));

        Map<String, Object> config = new java.util.LinkedHashMap<>();
        config.put("id_token", idToken);
        config.put("access_token", accessToken);
        config.put("refresh_token", refreshToken);
        config.put("account_id", accountId);
        config.put("last_refresh", DateTimeFormatter.ISO_INSTANT.format(now));
        config.put("email", email);
        config.put("type", "codex");
        config.put("expired", DateTimeFormatter.ISO_INSTANT.format(expired));

        return objectMapper.writeValueAsString(config);
    }

    public String refreshTokenJson(String refreshToken, String proxyUrl) {
        if (!StringUtils.hasText(refreshToken)) {
            return null;
        }
        OkHttpClient client = withProxy(defaultClient, proxyUrl);
        String form = "grant_type=refresh_token"
                + "&client_id=" + urlEncode(CLIENT_ID)
                + "&refresh_token=" + urlEncode(refreshToken);
        RequestBody body = RequestBody.create(form, MediaType.get("application/x-www-form-urlencoded"));
        Request request = new Request.Builder()
                .url(TOKEN_URL)
                .header("Accept", "application/json")
                .post(body)
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() != 200 || response.body() == null) {
                String resp = response.body() != null ? response.body().string() : "";
                throw new IOException("token refresh failed: " + response.code() + " " + resp);
            }
            JsonNode json = objectMapper.readTree(response.body().string());
            return buildTokenConfig(json);
        } catch (Exception e) {
            log.warn("[Warn] token 续期失败: {}", e.getMessage());
            return null;
        }
    }

    private JsonNode jwtClaimsNoVerify(String idToken) {
        if (idToken == null || idToken.split("\\.").length < 2) {
            return objectMapper.createObjectNode();
        }
        String payload = idToken.split("\\.")[1];
        String decoded = base64UrlDecode(payload);
        if (decoded == null) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(decoded);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private String extractWorkspaceId(String authCookie) {
        if (!StringUtils.hasText(authCookie)) {
            return null;
        }
        // Some cookies contain plain JSON or base64-encoded JSON, so try direct parse first.
        String workspaceId = pickWorkspaceId(tryParseJson(authCookie));
        if (StringUtils.hasText(workspaceId)) {
            return workspaceId;
        }
        String[] parts = authCookie.split("\\.");
        JsonNode first = decodeJwtSegment(parts.length > 0 ? parts[0] : "");
        workspaceId = pickWorkspaceId(first);
        if (StringUtils.hasText(workspaceId)) {
            return workspaceId;
        }
        JsonNode second = decodeJwtSegment(parts.length > 1 ? parts[1] : "");
        workspaceId = pickWorkspaceId(second);
        if (StringUtils.hasText(workspaceId)) {
            return workspaceId;
        }
        String decoded = base64UrlDecode(authCookie);
        if (StringUtils.hasText(decoded)) {
            return pickWorkspaceId(tryParseJson(decoded));
        }
        return null;
    }

    private String fetchWorkspaceIdFromApi(OkHttpClient authClient, OkHttpClient authTls12Client, String sentinelHeader) {
        String[] urls = new String[] {
                "https://auth.openai.com/api/accounts/workspaces",
                "https://auth.openai.com/api/accounts/workspace"
        };
        for (String url : urls) {
            Request.Builder builder = new Request.Builder()
                    .url(url)
                    .header("origin", "https://auth.openai.com")
                    .header("referer", "https://auth.openai.com")
                    .header("accept", "application/json")
                    .header("User-Agent", DEFAULT_UA);
            Request req = builder.get().build();
            try (Response resp = executeAuthRequest(authClient, authTls12Client, req)) {
                if (resp.code() != 200 || resp.body() == null) {
                    String body = resp.body() != null ? resp.body().string() : "";
                    String hint = summarizeBody(body);
                    String contentType = resp.header("content-type", "");
                    String location = redactUrl(resp.header("location", ""));
                    String cookieNames = summarizeSetCookieNames(resp.headers());
                    log.warn("[Warn] workspace list failed: code={} contentType={} location={} setCookie={} body={}",
                            resp.code(), contentType, location, cookieNames, hint);
                    continue;
                }
                String body = resp.body().string();
                String contentType = resp.header("content-type", "");
                String location = redactUrl(resp.header("location", ""));
                String cookieNames = summarizeSetCookieNames(resp.headers());
                try {
                    JsonNode json = objectMapper.readTree(body);
                    String id = pickWorkspaceId(json);
                    if (StringUtils.hasText(id)) {
                        return id;
                    }
                } catch (Exception parseEx) {
                    String hint = summarizeBody(body);
                    log.warn("[Warn] workspace list parse failed: {} contentType={} location={} setCookie={} body={}",
                            parseEx.getMessage(), contentType, location, cookieNames, hint);
                    String id = extractWorkspaceIdFromText(body);
                    if (StringUtils.hasText(id)) {
                        return id;
                    }
                }
            } catch (Exception e) {
                log.warn("[Warn] workspace list fetch failed: {}", e.getMessage());
            }
        }
        return null;
    }

    private String requestWorkspaceSelect(OkHttpClient authClient,
                                          OkHttpClient authTls12Client,
                                          String workspaceId,
                                          String sentinelHeader) {
        WorkspaceSelectResult result = requestWorkspaceSelectDetailed(authClient, authTls12Client, workspaceId, sentinelHeader);
        return result != null ? result.continueUrl : null;
    }

    private WorkspaceSelectResult requestWorkspaceSelectDetailed(OkHttpClient authClient,
                                                                 OkHttpClient authTls12Client,
                                                                 String workspaceId,
                                                                 String sentinelHeader) {
        String body = StringUtils.hasText(workspaceId) ? "{\"workspace_id\":\"" + workspaceId + "\"}" : "{}";
        Request.Builder builder = new Request.Builder()
                .url("https://auth.openai.com/api/accounts/workspace/select")
                .header("origin", "https://auth.openai.com")
                .header("referer", "https://auth.openai.com/sign-in-with-chatgpt/codex/consent")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("User-Agent", DEFAULT_UA);
        Request selectReq = builder.post(RequestBody.create(body, JSON)).build();

        try (Response selectResp = executeWithRetry(authClient, authTls12Client, selectReq, 2)) {
                if (selectResp.code() != 200 || selectResp.body() == null) {
                    String respBody = selectResp.body() != null ? selectResp.body().string() : "";
                    String hint = summarizeBody(respBody);
                    String contentType = selectResp.header("content-type", "");
                    String location = redactUrl(selectResp.header("location", ""));
                    String cookieNames = summarizeSetCookieNames(selectResp.headers());
                    log.warn("[Warn] workspace select failed: code={} contentType={} location={} setCookie={} body={}",
                            selectResp.code(), contentType, location, cookieNames, hint);
                    return null;
                }
                String respBody = selectResp.body().string();
                String contentType = selectResp.header("content-type", "");
                String location = redactUrl(selectResp.header("location", ""));
                String cookieNames = summarizeSetCookieNames(selectResp.headers());
                try {
                    JsonNode json = objectMapper.readTree(respBody);
                    String continueUrl = json.has("continue_url") ? json.get("continue_url").asText("") : "";
                    String orgId = null;
                    String projectId = null;
                    JsonNode orgs = json.path("data").path("orgs");
                    if (orgs.isArray() && orgs.size() > 0) {
                        JsonNode firstOrg = orgs.get(0);
                        orgId = firstOrg.path("id").asText("");
                        JsonNode projects = firstOrg.path("projects");
                        if (projects.isArray() && projects.size() > 0) {
                            projectId = projects.get(0).path("id").asText("");
                        }
                    }
                    return new WorkspaceSelectResult(continueUrl, trimToNull(orgId), trimToNull(projectId));
                } catch (Exception ex) {
                    String continueUrl = extractContinueUrlFromText(respBody);
                    if (StringUtils.hasText(continueUrl)) {
                        return new WorkspaceSelectResult(continueUrl, null, null);
                    }
                    String hint = summarizeBody(respBody);
                    log.warn("[Warn] workspace select parse failed: {} contentType={} location={} setCookie={} body={}",
                            ex.getMessage(), contentType, location, cookieNames, hint);
                }
        } catch (Exception e) {
            log.warn("[Warn] workspace select request failed: {}", e.getMessage());
        }
        return null;
    }

    private String extractContinueUrlFromText(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String[] patterns = new String[] {
                "\"continue_url\"\\s*:\\s*\"([^\"]+)\"",
                "\"redirect_to\"\\s*:\\s*\"([^\"]+)\"",
                "\"redirect_url\"\\s*:\\s*\"([^\"]+)\""
        };
        for (String pattern : patterns) {
            Matcher matcher = Pattern.compile(pattern).matcher(text);
            if (matcher.find()) {
                String value = matcher.group(1);
                if (StringUtils.hasText(value)) {
                    return value;
                }
            }
        }
        return null;
    }

    private String summarizeBody(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String compact = body.replaceAll("\\s+", " ");
        return compact.length() > 300 ? compact.substring(0, 300) + "..." : compact;
    }

    private String redactUrl(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        int idx = url.indexOf('?');
        if (idx <= 0) {
            return url;
        }
        return url.substring(0, idx) + "?...";
    }

    private String summarizeSetCookieNames(Headers headers) {
        if (headers == null) {
            return "";
        }
        java.util.List<String> cookies = headers.values("set-cookie");
        if (cookies == null || cookies.isEmpty()) {
            return "";
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String cookie : cookies) {
            if (!StringUtils.hasText(cookie)) {
                continue;
            }
            int eq = cookie.indexOf('=');
            if (eq > 0) {
                names.add(cookie.substring(0, eq));
            }
        }
        return String.join(",", names);
    }

    private String listJsonFields(JsonNode json) {
        if (json == null || json.isMissingNode()) {
            return "";
        }
        java.util.List<String> fields = new java.util.ArrayList<>();
        json.fieldNames().forEachRemaining(fields::add);
        return String.join(",", fields);
    }

    private String extractRedirectUrlFromText(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String[] patterns = new String[] {
                "location\\.href\\s*=\\s*\"([^\"]+)\"",
                "location\\.replace\\(\\s*\"([^\"]+)\"\\s*\\)",
                "window\\.location\\s*=\\s*\"([^\"]+)\"",
                "url=([^\"'>\\s]+)"
        };
        for (String pattern : patterns) {
            Matcher matcher = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(text);
            if (matcher.find()) {
                String value = matcher.group(1);
                if (StringUtils.hasText(value)) {
                    return value;
                }
            }
        }
        return null;
    }

    private String extractWorkspaceIdFromText(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String[] patterns = new String[] {
                "\"workspace_id\"\\s*:\\s*\"([^\"]+)\"",
                "\"workspaceId\"\\s*:\\s*\"([^\"]+)\"",
                "\"active_workspace_id\"\\s*:\\s*\"([^\"]+)\""
        };
        for (String pattern : patterns) {
            Matcher matcher = Pattern.compile(pattern).matcher(text);
            if (matcher.find()) {
                String value = matcher.group(1);
                if (StringUtils.hasText(value)) {
                    return value;
                }
            }
        }
        return null;
    }

    private String pickWorkspaceId(JsonNode node) {
        if (node == null) {
            return null;
        }
        String direct = pickWorkspaceIdField(node);
        if (StringUtils.hasText(direct)) {
            return direct;
        }
        if (node.has("workspaces")) {
            String fromArray = pickWorkspaceIdFromArray(node.get("workspaces"));
            if (StringUtils.hasText(fromArray)) {
                return fromArray;
            }
        }
        if (node.has("data")) {
            String fromArray = pickWorkspaceIdFromArray(node.get("data"));
            if (StringUtils.hasText(fromArray)) {
                return fromArray;
            }
        }
        if (node.isArray()) {
            return pickWorkspaceIdFromArray(node);
        }
        return null;
    }

    private String pickWorkspaceIdFromArray(JsonNode array) {
        if (array == null || !array.isArray() || array.size() == 0) {
            return null;
        }
        for (JsonNode item : array) {
            String direct = pickWorkspaceIdField(item);
            if (StringUtils.hasText(direct)) {
                return direct;
            }
            if (item != null && item.has("id")) {
                String id = item.get("id").asText("");
                if (StringUtils.hasText(id)) {
                    return id;
                }
            }
        }
        return null;
    }

    private String pickWorkspaceIdField(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.has("workspace_id")) {
            return node.get("workspace_id").asText("");
        }
        if (node.has("workspaceId")) {
            return node.get("workspaceId").asText("");
        }
        if (node.has("active_workspace_id")) {
            return node.get("active_workspace_id").asText("");
        }
        return null;
    }

    private JsonNode tryParseJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            return objectMapper.createObjectNode();
        }
        String trimmed = raw.trim();
        if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(trimmed);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private JsonNode decodeJwtSegment(String seg) {
        if (seg == null || seg.isEmpty()) {
            return objectMapper.createObjectNode();
        }
        String decoded = base64UrlDecode(seg);
        if (decoded == null) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(decoded);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private OAuthStart generateOauthStart() {
        String state = randomState();
        String verifier = pkceVerifier();
        String challenge = sha256B64UrlNoPad(verifier);

        Map<String, String> params = new HashMap<>();
        params.put("client_id", CLIENT_ID);
        params.put("response_type", "code");
        params.put("redirect_uri", DEFAULT_REDIRECT_URI);
        params.put("scope", DEFAULT_SCOPE);
        params.put("state", state);
        params.put("code_challenge", challenge);
        params.put("code_challenge_method", "S256");
        params.put("prompt", "login");
        params.put("id_token_add_organizations", "true");
        params.put("codex_cli_simplified_flow", "true");

        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) sb.append("&");
            sb.append(urlEncode(entry.getKey())).append("=").append(urlEncode(entry.getValue()));
        }
        String authUrl = AUTH_URL + "?" + sb;
        return new OAuthStart(authUrl, state, verifier, DEFAULT_REDIRECT_URI);
    }

    private static class CallbackInfo {
        private final String code;
        private final String state;
        private final String error;
        private final String errorDescription;

        private CallbackInfo(String code, String state, String error, String errorDescription) {
            this.code = code;
            this.state = state;
            this.error = error;
            this.errorDescription = errorDescription;
        }
    }

    private CallbackInfo parseCallbackUrl(String callbackUrl) {
        String candidate = callbackUrl == null ? "" : callbackUrl.trim();
        if (candidate.isEmpty()) {
            return new CallbackInfo("", "", "", "");
        }
        if (!candidate.contains("://")) {
            if (candidate.startsWith("?")) {
                candidate = "http://localhost" + candidate;
            } else if (candidate.contains("/") || candidate.contains("?") || candidate.contains("#") || candidate.contains(":")) {
                candidate = "http://" + candidate;
            } else if (candidate.contains("=")) {
                candidate = "http://localhost/?" + candidate;
            }
        }

        URI uri = URI.create(candidate);
        Map<String, String> query = parseQuery(uri.getQuery());
        Map<String, String> fragment = parseQuery(uri.getFragment());
        for (Map.Entry<String, String> entry : fragment.entrySet()) {
            String key = entry.getKey();
            if (!query.containsKey(key) || query.get(key) == null || query.get(key).isEmpty()) {
                query.put(key, entry.getValue());
            }
        }

        String code = query.getOrDefault("code", "");
        String state = query.getOrDefault("state", "");
        String error = query.getOrDefault("error", "");
        String errorDesc = query.getOrDefault("error_description", "");

        if (!code.isEmpty() && state.isEmpty() && code.contains("#")) {
            String[] parts = code.split("#", 2);
            code = parts[0];
            state = parts.length > 1 ? parts[1] : "";
        }
        if (error.isEmpty() && !errorDesc.isEmpty()) {
            error = errorDesc;
            errorDesc = "";
        }

        return new CallbackInfo(code, state, error, errorDesc);
    }

    private Map<String, String> parseQuery(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null || query.isEmpty()) {
            return result;
        }
        String[] parts = query.split("&");
        for (String part : parts) {
            if (part.isEmpty()) continue;
            String[] kv = part.split("=", 2);
            String key = urlDecode(kv[0]);
            String value = kv.length > 1 ? urlDecode(kv[1]) : "";
            result.put(key, value);
        }
        return result;
    }

    private String resolveUrl(String base, String location) {
        try {
            return URI.create(base).resolve(location).toString();
        } catch (Exception e) {
            return location;
        }
    }

    private String base64UrlDecode(String value) {
        try {
            String padded = value + "=".repeat((4 - (value.length() % 4)) % 4);
            byte[] decoded = Base64.getUrlDecoder().decode(padded);
            return new String(decoded, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private String randomState() {
        return base64UrlNoPad(randomBytes(16));
    }

    private String pkceVerifier() {
        return base64UrlNoPad(randomBytes(64));
    }

    private byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private String sha256B64UrlNoPad(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return base64UrlNoPad(hash);
        } catch (Exception e) {
            return "";
        }
    }

    private String base64UrlNoPad(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String urlDecode(String value) {
        return java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private ProxySettings parseProxySettings(String proxyUrl) {
        if (!StringUtils.hasText(proxyUrl)) {
            return null;
        }
        try {
            URI uri = URI.create(proxyUrl.trim());
            String host = uri.getHost();
            int port = uri.getPort();
            if (!StringUtils.hasText(host) || port <= 0) {
                throw new IllegalArgumentException("代理地址格式错误");
            }
            String scheme = uri.getScheme();
            Proxy.Type type;
            if ("socks".equalsIgnoreCase(scheme) || "socks5".equalsIgnoreCase(scheme)) {
                type = Proxy.Type.SOCKS;
            } else if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                type = Proxy.Type.HTTP;
            } else {
                throw new IllegalArgumentException("代理地址格式错误，仅支持 http(s):// 或 socks5://");
            }

            String username = null;
            String password = null;
            String userInfo = uri.getRawUserInfo();
            if (StringUtils.hasText(userInfo)) {
                String[] parts = userInfo.split(":", 2);
                username = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
                password = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            }
            if (type == Proxy.Type.SOCKS && StringUtils.hasText(username)) {
                throw new IllegalArgumentException("当前版本暂不支持带认证信息的 socks5 代理，请改用 http(s) 认证代理");
            }
            return new ProxySettings(new Proxy(type, new InetSocketAddress(host, port)), username, password);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            throw new IllegalArgumentException("代理地址格式错误，仅支持 http(s):// 或 socks5://");
        }
    }

    private Proxy buildProxy(String proxyUrl) {
        ProxySettings settings = parseProxySettings(proxyUrl);
        return settings != null ? settings.proxy : null;
    }

    private OkHttpClient withProxy(OkHttpClient base, String proxyUrl) {
        ProxySettings settings = parseProxySettings(proxyUrl);
        return withProxy(base, settings);
    }

    private OkHttpClient withProxy(OkHttpClient base, ProxySettings settings) {
        if (settings == null || settings.proxy == null) {
            return base;
        }
        OkHttpClient.Builder builder = base.newBuilder().proxy(settings.proxy);
        if (settings.proxy.type() == Proxy.Type.HTTP && StringUtils.hasText(settings.username)) {
            String proxyUsername = settings.username;
            String proxyPassword = settings.password != null ? settings.password : "";
            builder.proxyAuthenticator((route, response) -> {
                String credential = Credentials.basic(proxyUsername, proxyPassword, StandardCharsets.UTF_8);
                String previous = response.request().header("Proxy-Authorization");
                if (credential.equals(previous)) {
                    return null;
                }
                return response.request().newBuilder()
                        .header("Proxy-Authorization", credential)
                        .build();
            });
        }
        return builder.build();
    }

    private OkHttpClient withProxy(OkHttpClient base, Proxy proxy) {
        if (proxy == null) {
            return base;
        }
        return base.newBuilder().proxy(proxy).build();
    }

    private String redactProxyUrl(String proxyUrl) {
        if (!StringUtils.hasText(proxyUrl)) {
            return "DIRECT";
        }
        try {
            URI uri = URI.create(proxyUrl);
            String scheme = StringUtils.hasText(uri.getScheme()) ? uri.getScheme() : "http";
            String host = uri.getHost();
            int port = uri.getPort();
            if (!StringUtils.hasText(host) || port <= 0) {
                return proxyUrl;
            }
            if (StringUtils.hasText(uri.getRawUserInfo())) {
                return scheme + "://***:***@" + host + ":" + port;
            }
            return scheme + "://" + host + ":" + port;
        } catch (Exception e) {
            return proxyUrl;
        }
    }

    private OkHttpClient withV4StrictHeaders(OkHttpClient base, String browserProfile) {
        if (base == null) {
            return null;
        }
        final String normalizedProfile = StringUtils.hasText(browserProfile)
                ? browserProfile.trim().toLowerCase()
                : "safari";
        final String strictUa = "chrome".equals(normalizedProfile) ? CHROME_UA : DEFAULT_UA;

        return base.newBuilder()
                .addInterceptor(chain -> {
                    Request request = chain.request();
                    Request.Builder builder = request.newBuilder();

                    if (!StringUtils.hasText(request.header("User-Agent"))) {
                        builder.header("User-Agent", strictUa);
                    }
                    if (!StringUtils.hasText(request.header("accept-language"))) {
                        builder.header("accept-language", "zh-CN,zh;q=0.9,en;q=0.8");
                    }
                    boolean nonGetRequest = !"GET".equalsIgnoreCase(request.method());
                    if (nonGetRequest) {
                        if (!StringUtils.hasText(request.header("cache-control"))) {
                            builder.header("cache-control", "no-cache");
                        }
                        if (!StringUtils.hasText(request.header("pragma"))) {
                            builder.header("pragma", "no-cache");
                        }

                        if (!StringUtils.hasText(request.header("sec-fetch-site"))) {
                            builder.header("sec-fetch-site", "same-origin");
                        }
                        if (!StringUtils.hasText(request.header("sec-fetch-mode"))) {
                            builder.header("sec-fetch-mode", "cors");
                        }
                        if (!StringUtils.hasText(request.header("sec-fetch-dest"))) {
                            builder.header("sec-fetch-dest", "empty");
                        }

                        if ("chrome".equals(normalizedProfile)) {
                            if (!StringUtils.hasText(request.header("sec-ch-ua"))) {
                                builder.header("sec-ch-ua", "\"Chromium\";v=\"124\", \"Google Chrome\";v=\"124\", \"Not-A.Brand\";v=\"99\"");
                            }
                            if (!StringUtils.hasText(request.header("sec-ch-ua-mobile"))) {
                                builder.header("sec-ch-ua-mobile", "?0");
                            }
                            if (!StringUtils.hasText(request.header("sec-ch-ua-platform"))) {
                                builder.header("sec-ch-ua-platform", "\"macOS\"");
                            }
                        }
                    }

                    return chain.proceed(builder.build());
                })
                .build();
    }

    private String generateRandomString(int length) {
        String chars = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        Random rnd = new Random();
        for (int i = 0; i < length; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private String buildRandomAccountProfileBody() {
        String name = generateRandomName();
        String birthdate = generateRandomBirthdate();
        return "{\"name\":\"" + name + "\",\"birthdate\":\"" + birthdate + "\"}";
    }

    private String generateRandomName() {
        int len = 6 + new Random().nextInt(3); // 6-8 letters
        String letters = "abcdefghijklmnopqrstuvwxyz";
        return randomFrom(letters, len);
    }

    private String generateRandomBirthdate() {
        LocalDate latest = LocalDate.now().minusYears(21);
        LocalDate earliest = LocalDate.now().minusYears(60);
        long days = ChronoUnit.DAYS.between(earliest, latest);
        if (days <= 0) {
            return latest.toString();
        }
        long offset = ThreadLocalRandom.current().nextLong(days + 1);
        return earliest.plusDays(offset).toString();
    }

    private String generatePassword() {
        String upper = randomFrom("ABCDEFGHIJKLMNOPQRSTUVWXYZ", 2);
        String lower = randomFrom("abcdefghijklmnopqrstuvwxyz", 2);
        String digits = randomFrom("0123456789", 2);
        String specials = randomFrom("!@#$%&*", 2);
        String pool = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#$%&*";
        int restLen = 16 - 8;
        String rest = randomFrom(pool, restLen);
        String combined = upper + lower + digits + specials + rest;
        return shuffleString(combined);
    }

    private String randomFrom(String chars, int count) {
        StringBuilder sb = new StringBuilder();
        Random rnd = new Random();
        for (int i = 0; i < count; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private String shuffleString(String input) {
        char[] arr = input.toCharArray();
        Random rnd = new Random();
        for (int i = arr.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            char tmp = arr[i];
            arr[i] = arr[j];
            arr[j] = tmp;
        }
        return new String(arr);
    }
}
