package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.monquiet.autogpt.config.ProxyGatewayConfigProperties;
import com.monquiet.autogpt.dto.ProxyGatewayRouteResult;
import com.monquiet.autogpt.dto.SyncTokenRequest;
import com.monquiet.autogpt.dto.SyncTokenResponse;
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

@Service
public class CodexProviderExecutor implements ProviderExecutor {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final String CODEX_RESPONSES_BETA = "responses=experimental";
    private static final String CODEX_ORIGINATOR = "codex_cli_rs";
    private static final String DEFAULT_CODEX_BASE_URL = "https://chatgpt.com/backend-api/codex";
    private static final String DEFAULT_CODEX_RESPONSES_PATH = "/responses";

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SyncTokenService syncTokenService;

    @Autowired
    private UserConfigService userConfigService;

    @Autowired
    private ProxyGatewayConfigProperties proxyGatewayConfigProperties;

    @Autowired
    @Qualifier("defaultOkHttpClient")
    private OkHttpClient defaultOkHttpClient;

    @Override
    public String getProviderCode() {
        return "codex";
    }

    @Override
    public ProviderExecutionResult executeChatCompletions(ProxyGatewayRouteResult route,
                                                          JsonNode payload,
                                                          jakarta.servlet.http.HttpServletRequest request) throws Exception {
        if (route == null || route.getMerchantUserId() == null || route.getUserAccountId() == null) {
            throw new IllegalArgumentException("路由信息不完整");
        }

        SyncTokenResponse tokenResponse = syncTokenService.getAccessToken(
                route.getMerchantUserId(),
                SyncTokenRequest.builder().accountId(route.getUserAccountId()).build()
        );
        String accessToken = tokenResponse != null ? tokenResponse.getAccessToken() : null;
        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("上游 token 不可用");
        }

        String bodyJson = objectMapper.writeValueAsString(payload);
        RequestBody body = RequestBody.create(bodyJson, JSON);

        String url = resolveChatCompletionsUrl();
        OkHttpClient client = withProxy(defaultOkHttpClient, userConfigService.getProxyUrl(route.getMerchantUserId()));

        Request upstreamRequest = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(body)
                .build();

        try (Response response = client.newCall(upstreamRequest).execute()) {
            String rawBody = response.body() != null ? response.body().string() : "";
            return buildExecutionResult(response, rawBody);
        }
    }

    @Override
    public ProviderStreamResult executeChatCompletionsStream(ProxyGatewayRouteResult route,
                                                             JsonNode payload,
                                                             jakarta.servlet.http.HttpServletRequest request) throws Exception {
        if (route == null || route.getMerchantUserId() == null || route.getUserAccountId() == null) {
            throw new IllegalArgumentException("路由信息不完整");
        }
        SyncTokenResponse tokenResponse = syncTokenService.getAccessToken(
                route.getMerchantUserId(),
                SyncTokenRequest.builder().accountId(route.getUserAccountId()).build()
        );
        String accessToken = tokenResponse != null ? tokenResponse.getAccessToken() : null;
        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("上游 token 不可用");
        }

        String bodyJson = objectMapper.writeValueAsString(payload);
        RequestBody body = RequestBody.create(bodyJson, JSON);

        String url = resolveChatCompletionsUrl();
        OkHttpClient client = withProxy(defaultOkHttpClient, userConfigService.getProxyUrl(route.getMerchantUserId()));

        Request upstreamRequest = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .post(body)
                .build();

        Response response = client.newCall(upstreamRequest).execute();
        int status = response.code();
        String contentType = response.header("Content-Type");
        if (status < 200 || status >= 300) {
            String rawBody = response.body() != null ? response.body().string() : "";
            ProviderStreamResult result = ProviderStreamResult.builder()
                    .statusCode(status)
                    .contentType(contentType)
                    .rawBody(rawBody)
                    .build();
            response.close();
            return result;
        }
        if (response.body() == null) {
            response.close();
            return ProviderStreamResult.builder()
                    .statusCode(502)
                    .contentType(contentType)
                    .rawBody("")
                    .build();
        }
        return ProviderStreamResult.builder()
                .statusCode(status)
                .contentType(contentType)
                .bodyStream(response.body().byteStream())
                .response(response)
                .build();
    }

    @Override
    public ProviderExecutionResult executeResponses(ProxyGatewayRouteResult route,
                                                    JsonNode payload,
                                                    jakarta.servlet.http.HttpServletRequest request) throws Exception {
        if (route == null || route.getMerchantUserId() == null || route.getUserAccountId() == null) {
            throw new IllegalArgumentException("路由信息不完整");
        }

        SyncTokenResponse tokenResponse = requireCodexToken(route);
        String bodyJson = objectMapper.writeValueAsString(prepareCodexResponsesPayload(payload));
        RequestBody body = RequestBody.create(bodyJson, JSON);
        String url = resolveResponsesUrl();
        OkHttpClient client = withProxy(defaultOkHttpClient, userConfigService.getProxyUrl(route.getMerchantUserId()));
        Request upstreamRequest = buildCodexResponsesRequest(url, tokenResponse, body, false);

        try (Response response = client.newCall(upstreamRequest).execute()) {
            String rawBody = response.body() != null ? response.body().string() : "";
            return buildExecutionResult(response, rawBody);
        }
    }

    @Override
    public ProviderStreamResult executeResponsesStream(ProxyGatewayRouteResult route,
                                                       JsonNode payload,
                                                       jakarta.servlet.http.HttpServletRequest request) throws Exception {
        if (route == null || route.getMerchantUserId() == null || route.getUserAccountId() == null) {
            throw new IllegalArgumentException("路由信息不完整");
        }

        SyncTokenResponse tokenResponse = requireCodexToken(route);
        String bodyJson = objectMapper.writeValueAsString(prepareCodexResponsesPayload(payload));
        RequestBody body = RequestBody.create(bodyJson, JSON);
        String url = resolveResponsesUrl();
        OkHttpClient client = withProxy(defaultOkHttpClient, userConfigService.getProxyUrl(route.getMerchantUserId()));
        Request upstreamRequest = buildCodexResponsesRequest(url, tokenResponse, body, true);

        Response response = client.newCall(upstreamRequest).execute();
        int status = response.code();
        String contentType = response.header("Content-Type");
        if (status < 200 || status >= 300) {
            String rawBody = response.body() != null ? response.body().string() : "";
            ProviderStreamResult result = ProviderStreamResult.builder()
                    .statusCode(status)
                    .contentType(contentType)
                    .rawBody(rawBody)
                    .build();
            response.close();
            return result;
        }
        if (response.body() == null) {
            response.close();
            return ProviderStreamResult.builder()
                    .statusCode(502)
                    .contentType(contentType)
                    .rawBody("")
                    .build();
        }
        return ProviderStreamResult.builder()
                .statusCode(status)
                .contentType(contentType)
                .bodyStream(response.body().byteStream())
                .response(response)
                .build();
    }

    private String resolveChatCompletionsUrl() {
        if (proxyGatewayConfigProperties != null
                && StringUtils.hasText(proxyGatewayConfigProperties.getChatCompletionsUrl())) {
            return proxyGatewayConfigProperties.getChatCompletionsUrl().trim();
        }
        String baseUrl = proxyGatewayConfigProperties != null ? proxyGatewayConfigProperties.getBaseUrl() : null;
        if (!StringUtils.hasText(baseUrl)) {
            baseUrl = "https://api.openai.com";
        }
        baseUrl = baseUrl.trim();
        String path = proxyGatewayConfigProperties != null
                ? proxyGatewayConfigProperties.getChatCompletionsPath()
                : "/v1/chat/completions";
        if (!StringUtils.hasText(path)) {
            path = "/v1/chat/completions";
        }
        path = path.trim();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (baseUrl.endsWith(path)) {
            return baseUrl;
        }
        if (baseUrl.endsWith("/v1") && path.startsWith("/v1/")) {
            path = path.substring(3);
        }
        return baseUrl + path;
    }

    private String resolveResponsesUrl() {
        if (proxyGatewayConfigProperties != null
                && StringUtils.hasText(proxyGatewayConfigProperties.getCodexResponsesUrl())) {
            return proxyGatewayConfigProperties.getCodexResponsesUrl().trim();
        }
        String baseUrl = proxyGatewayConfigProperties != null ? proxyGatewayConfigProperties.getCodexBaseUrl() : null;
        if (!StringUtils.hasText(baseUrl)) {
            baseUrl = DEFAULT_CODEX_BASE_URL;
        }
        baseUrl = baseUrl.trim();
        String path = proxyGatewayConfigProperties != null
                ? proxyGatewayConfigProperties.getCodexResponsesPath()
                : DEFAULT_CODEX_RESPONSES_PATH;
        if (!StringUtils.hasText(path)) {
            path = DEFAULT_CODEX_RESPONSES_PATH;
        }
        path = path.trim();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (baseUrl.endsWith(path)) {
            return baseUrl;
        }
        return baseUrl + path;
    }

    private SyncTokenResponse requireCodexToken(ProxyGatewayRouteResult route) {
        SyncTokenResponse tokenResponse = syncTokenService.getAccessToken(
                route.getMerchantUserId(),
                SyncTokenRequest.builder().accountId(route.getUserAccountId()).build()
        );
        String accessToken = tokenResponse != null ? tokenResponse.getAccessToken() : null;
        if (!StringUtils.hasText(accessToken)) {
            throw new IllegalArgumentException("上游 token 不可用");
        }
        String providerAccountId = tokenResponse != null ? tokenResponse.getProviderAccountId() : null;
        if (!StringUtils.hasText(providerAccountId)) {
            throw new IllegalArgumentException("上游账号标识缺失");
        }
        return tokenResponse;
    }

    private JsonNode prepareCodexResponsesPayload(JsonNode payload) {
        if (!(payload instanceof ObjectNode root)) {
            return payload;
        }
        if (!root.has("instructions") || root.get("instructions") == null || root.get("instructions").isNull()) {
            root.put("instructions", "");
        }
        return root;
    }

    private Request buildCodexResponsesRequest(String url,
                                               SyncTokenResponse tokenResponse,
                                               RequestBody body,
                                               boolean stream) {
        Request.Builder builder = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + tokenResponse.getAccessToken())
                .header("chatgpt-account-id", tokenResponse.getProviderAccountId())
                .header("OpenAI-Beta", CODEX_RESPONSES_BETA)
                .header("originator", CODEX_ORIGINATOR)
                .header("Content-Type", "application/json")
                .header("Accept", stream ? "text/event-stream" : "application/json")
                .post(body);
        return builder.build();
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

    private JsonNode parseJsonSafely(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Long parseLong(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        try {
            return Long.parseLong(node.asText());
        } catch (Exception ignored) {
            return null;
        }
    }

    private ProviderExecutionResult buildExecutionResult(Response response, String rawBody) {
        JsonNode jsonBody = parseJsonSafely(rawBody);
        ProviderExecutionResult result = ProviderExecutionResult.builder()
                .statusCode(response.code())
                .rawBody(rawBody)
                .contentType(response.header("Content-Type"))
                .jsonBody(jsonBody)
                .build();
        if (jsonBody != null) {
            JsonNode usage = jsonBody.get("usage");
            if (usage != null && usage.isObject()) {
                Long prompt = parseLong(usage.get("prompt_tokens"));
                Long completion = parseLong(usage.get("completion_tokens"));
                Long total = parseLong(usage.get("total_tokens"));
                if (prompt == null && completion == null) {
                    prompt = parseLong(usage.get("input_tokens"));
                    completion = parseLong(usage.get("output_tokens"));
                    total = parseLong(usage.get("total_tokens"));
                }
                result.setPromptTokens(prompt);
                result.setCompletionTokens(completion);
                result.setTotalTokens(total);
            }
            if (jsonBody.has("model")) {
                result.setProviderModel(jsonBody.get("model").asText(null));
            }
        }
        return result;
    }
}
