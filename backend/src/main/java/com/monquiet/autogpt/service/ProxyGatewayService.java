package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import com.monquiet.autogpt.dto.ProxyGatewayRouteResult;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.entity.ProxyRequestLog;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ProxyGatewayService {

    private static final List<String> DEFAULT_CODEX_MODELS = List.of(
            "codex-mini-latest",
            "gpt-4.1",
            "gpt-4.1-mini"
    );

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProxyCredentialSelectorService proxyCredentialSelectorService;

    @Autowired
    private ProxyBillingService proxyBillingService;

    @Autowired
    private ProxyGatewayRateLimitService proxyGatewayRateLimitService;

    @Autowired
    private ProxyRequestLogService proxyRequestLogService;

    @Autowired
    private ProxyPoolRebuildService proxyPoolRebuildService;

    @Autowired(required = false)
    private List<ProviderExecutor> providerExecutors = Collections.emptyList();

    public Map<String, Object> buildModelsResponse(ProxyGatewayAuthContext authContext) {
        Set<String> modelIds = resolveModels(authContext);
        List<Map<String, Object>> data = new ArrayList<>();
        long created = Instant.now().getEpochSecond();
        for (String modelId : modelIds) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", modelId);
            item.put("object", "model");
            item.put("created", created);
            item.put("owned_by", "mmdeng-proxy");
            data.add(item);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("object", "list");
        response.put("data", data);
        return response;
    }

    public ResponseEntity<Object> proxyChatCompletions(ProxyGatewayAuthContext authContext,
                                                       JsonNode payload,
                                                       HttpServletRequest request) {
        return proxyCall(authContext, payload, request, "/v1/chat/completions", ProxyOperation.CHAT);
    }

    public ResponseEntity<Object> proxyResponses(ProxyGatewayAuthContext authContext,
                                                 JsonNode payload,
                                                 HttpServletRequest request) {
        return proxyCall(authContext, payload, request, "/v1/responses", ProxyOperation.RESPONSES);
    }

    private Set<String> resolveModels(ProxyGatewayAuthContext authContext) {
        LinkedHashSet<String> models = new LinkedHashSet<>();
        models.addAll(parseModelLimits(authContext != null ? authContext.getModelLimitsJson() : null));
        if (models.isEmpty() && supportsCodex(authContext != null ? authContext.getProviderScope() : null)) {
            models.addAll(DEFAULT_CODEX_MODELS);
        }
        if (models.isEmpty()) {
            models.add("codex-mini-latest");
        }
        return models;
    }

    private boolean supportsCodex(String providerScope) {
        if (!StringUtils.hasText(providerScope)) {
            return true;
        }
        String normalized = providerScope.trim().toLowerCase(Locale.ROOT);
        return normalized.contains("codex") || normalized.contains("openai-compatible");
    }

    private Set<String> parseModelLimits(String modelLimitsJson) {
        LinkedHashSet<String> models = new LinkedHashSet<>();
        if (!StringUtils.hasText(modelLimitsJson)) {
            return models;
        }

        String raw = modelLimitsJson.trim();
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (root.isArray()) {
                for (JsonNode node : root) {
                    if (node.isTextual() && StringUtils.hasText(node.asText())) {
                        models.add(node.asText().trim());
                    }
                }
                return models;
            }
            if (root.isObject()) {
                JsonNode allowedModels = root.get("allowedModels");
                if (allowedModels != null && allowedModels.isArray()) {
                    for (JsonNode node : allowedModels) {
                        if (node.isTextual() && StringUtils.hasText(node.asText())) {
                            models.add(node.asText().trim());
                        }
                    }
                }
                return models;
            }
        } catch (Exception ignored) {
            // Fallback to comma-separated parsing below.
        }

        for (String item : raw.split(",")) {
            if (StringUtils.hasText(item)) {
                models.add(item.trim());
            }
        }
        return models;
    }

    private ProviderExecutor resolveExecutor(String providerCode) {
        if (!StringUtils.hasText(providerCode) || providerExecutors == null) {
            return null;
        }
        for (ProviderExecutor executor : providerExecutors) {
            if (executor != null && providerCode.equalsIgnoreCase(executor.getProviderCode())) {
                return executor;
            }
        }
        return null;
    }

    private ResponseEntity<Object> proxyCall(ProxyGatewayAuthContext authContext,
                                             JsonNode payload,
                                             HttpServletRequest request,
                                             String requestPath,
                                             ProxyOperation operation) {
        if (payload == null || payload.isNull()) {
            return openAiError(HttpStatus.BAD_REQUEST, "invalid_request_error", "request body is empty");
        }
        String model = extractModel(payload);
        if (!StringUtils.hasText(model)) {
            return openAiError(HttpStatus.BAD_REQUEST, "invalid_request_error", "model is required");
        }
        boolean stream = isStream(payload);
        if (stream) {
            payload = ensureStreamUsageOption(payload);
        }
        String traceId = generateTraceId();

        ProxyGatewayRateLimitService.RateLimitLease lease = proxyGatewayRateLimitService != null
                ? proxyGatewayRateLimitService.tryAcquire(authContext)
                : ProxyGatewayRateLimitService.RateLimitLease.allowed();
        if (lease != null && !lease.isAllowed()) {
            saveRequestLog(traceId,
                    authContext,
                    null,
                    requestPath,
                    model,
                    stream,
                    null,
                    HttpStatus.TOO_MANY_REQUESTS.value(),
                    null,
                    null,
                    null,
                    null,
                    0L,
                    null,
                    lease.getFailureType(),
                    null,
                    0,
                    0,
                    request,
                    null,
                    "RATE_LIMITED");
            return openAiError(HttpStatus.TOO_MANY_REQUESTS, "rate_limit_exceeded", lease.getMessage());
        }

        List<ProxyApiKeyPoolBinding> candidates = proxyCredentialSelectorService.selectCandidates(authContext, model);
        if (candidates.isEmpty()) {
            if (authContext != null) {
                proxyPoolRebuildService.markExhausted(
                        authContext.getMerchantUserId(),
                        authContext.getProxyApiKeyId(),
                        "no_active_binding"
                );
            }
            if (lease != null) {
                lease.release(proxyGatewayRateLimitService);
            }
            return openAiError(HttpStatus.SERVICE_UNAVAILABLE, "upstream_unavailable", "no available upstream account");
        }

        ProxyBillingService.BillingSession billingSession;
        try {
            billingSession = proxyBillingService.preConsume(authContext,
                    proxyBillingService.estimatePreConsume(payload),
                    resolveRequestIp(request),
                    traceId,
                    requestPath,
                    model);
        } catch (IllegalArgumentException ex) {
            if (lease != null) {
                lease.release(proxyGatewayRateLimitService);
            }
            return openAiError(HttpStatus.FORBIDDEN, "insufficient_quota", ex.getMessage());
        }

        if (stream) {
            return proxyStream(authContext, payload, request, requestPath, operation, model, candidates, traceId, billingSession, lease);
        }
        return proxyNonStream(authContext, payload, request, requestPath, operation, model, candidates, traceId, billingSession, lease);
    }

    private ResponseEntity<Object> proxyNonStream(ProxyGatewayAuthContext authContext,
                                                  JsonNode payload,
                                                  HttpServletRequest request,
                                                  String requestPath,
                                                  ProxyOperation operation,
                                                  String model,
                                                  List<ProxyApiKeyPoolBinding> candidates,
                                                  String traceId,
                                                  ProxyBillingService.BillingSession billingSession,
                                                  ProxyGatewayRateLimitService.RateLimitLease lease) {
        long startMs = System.currentTimeMillis();
        ProviderExecutionResult lastResult = null;
        ProxyApiKeyPoolBinding usedBinding = null;
        Exception lastException = null;
        int retryCount = 0;

        try {
            for (int i = 0; i < candidates.size(); i++) {
                ProxyApiKeyPoolBinding binding = candidates.get(i);
                ProviderExecutor executor = resolveExecutor(binding.getProviderCode());
                if (executor == null) {
                    lastException = new IllegalArgumentException("unsupported provider: " + binding.getProviderCode());
                    usedBinding = binding;
                    break;
                }
                try {
                    ProxyGatewayRouteResult route = buildRoute(authContext, binding);
                    ProviderExecutionResult result = executeNonStream(executor, route, payload, request, operation);
                    lastResult = result;
                    usedBinding = binding;
                    if (result != null && result.isSuccess()) {
                        proxyCredentialSelectorService.markSuccess(binding);
                        break;
                    }
                    proxyCredentialSelectorService.markFailure(binding);
                    if (result != null && shouldRetry(result.getStatusCode()) && i < candidates.size() - 1) {
                        retryCount++;
                        continue;
                    }
                    break;
                } catch (Exception ex) {
                    lastException = ex;
                    usedBinding = binding;
                    proxyCredentialSelectorService.markFailure(binding);
                    if (i < candidates.size() - 1) {
                        retryCount++;
                        continue;
                    }
                    break;
                }
            }

            long latencyMs = System.currentTimeMillis() - startMs;
            boolean success = lastResult != null && lastResult.isSuccess();
            String providerCode = usedBinding != null ? usedBinding.getProviderCode() : null;
            ProxyBillingService.BillingRatioSnapshot ratioSnapshot = proxyBillingService.resolveRatioSnapshot(
                    authContext != null ? authContext.getMerchantUserId() : null,
                    providerCode,
                    model);
            String ratioSnapshotJson = buildRatioSnapshotJson(ratioSnapshot);
            Long settleAmount = 0L;
            if (success) {
                Long actualConsumed = proxyBillingService.calculateActualConsume(
                        lastResult != null ? lastResult.getPromptTokens() : null,
                        lastResult != null ? lastResult.getCompletionTokens() : null,
                        lastResult != null ? lastResult.getTotalTokens() : null,
                        ratioSnapshot);
                settleAmount = actualConsumed != null ? actualConsumed : billingSession.getPreConsumed();
                proxyBillingService.finalizeSuccess(authContext, billingSession,
                        settleAmount,
                        providerCode,
                        ratioSnapshotJson);
            } else {
                proxyBillingService.refund(authContext, billingSession, "upstream_failed", providerCode, ratioSnapshotJson);
                if (authContext != null) {
                    proxyPoolRebuildService.evaluateDegraded(
                            authContext.getMerchantUserId(),
                            authContext.getProxyApiKeyId(),
                            2,
                            buildFailureReason(lastResult, lastException)
                    );
                }
            }

            saveRequestLog(traceId,
                    authContext,
                    usedBinding,
                    requestPath,
                    model,
                    false,
                    lastResult != null ? lastResult.getProviderModel() : null,
                    lastResult != null ? lastResult.getStatusCode() : null,
                    lastResult != null ? lastResult.getPromptTokens() : null,
                    lastResult != null ? lastResult.getCompletionTokens() : null,
                    lastResult != null ? lastResult.getTotalTokens() : null,
                    billingSession != null ? billingSession.getSessionId() : null,
                    settleAmount,
                    ratioSnapshotJson,
                    null,
                    lastException,
                    retryCount,
                    latencyMs,
                    request,
                    billingSession,
                    success ? "SUCCESS" : "FAILED");

            if (success) {
                if (lastResult.getJsonBody() != null) {
                    return ResponseEntity.status(lastResult.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(lastResult.getJsonBody());
                }
                if (StringUtils.hasText(lastResult.getRawBody())) {
                    return ResponseEntity.status(lastResult.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(lastResult.getRawBody());
                }
                return openAiError(HttpStatus.BAD_GATEWAY, "upstream_error", "empty upstream response");
            }

            if (lastResult != null) {
                if (lastResult.getJsonBody() != null) {
                    return ResponseEntity.status(lastResult.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(lastResult.getJsonBody());
                }
                if (StringUtils.hasText(lastResult.getRawBody())) {
                    return ResponseEntity.status(lastResult.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(lastResult.getRawBody());
                }
            }

            String message = lastException != null ? lastException.getMessage() : "upstream request failed";
            return openAiError(HttpStatus.BAD_GATEWAY, "upstream_error", message);
        } finally {
            if (lease != null) {
                lease.release(proxyGatewayRateLimitService);
            }
        }
    }

    private ResponseEntity<Object> proxyStream(ProxyGatewayAuthContext authContext,
                                               JsonNode payload,
                                               HttpServletRequest request,
                                               String requestPath,
                                               ProxyOperation operation,
                                               String model,
                                               List<ProxyApiKeyPoolBinding> candidates,
                                               String traceId,
                                               ProxyBillingService.BillingSession billingSession,
                                               ProxyGatewayRateLimitService.RateLimitLease lease) {
        long startMs = System.currentTimeMillis();
        ProviderStreamResult streamResult = null;
        ProxyApiKeyPoolBinding usedBinding = null;
        Exception lastException = null;
        int retryCount = 0;

        for (int i = 0; i < candidates.size(); i++) {
            ProxyApiKeyPoolBinding binding = candidates.get(i);
            ProviderExecutor executor = resolveExecutor(binding.getProviderCode());
            if (executor == null) {
                lastException = new IllegalArgumentException("unsupported provider: " + binding.getProviderCode());
                usedBinding = binding;
                break;
            }
            try {
                ProxyGatewayRouteResult route = buildRoute(authContext, binding);
                ProviderStreamResult result = executeStream(executor, route, payload, request, operation);
                streamResult = result;
                usedBinding = binding;
                if (result != null && result.isSuccess() && result.getBodyStream() != null) {
                    proxyCredentialSelectorService.markSuccess(binding);
                    break;
                }
                proxyCredentialSelectorService.markFailure(binding);
                if (result != null && shouldRetry(result.getStatusCode()) && i < candidates.size() - 1) {
                    retryCount++;
                    continue;
                }
                break;
            } catch (Exception ex) {
                lastException = ex;
                usedBinding = binding;
                proxyCredentialSelectorService.markFailure(binding);
                if (i < candidates.size() - 1) {
                    retryCount++;
                    continue;
                }
                break;
            }
        }

        if (streamResult == null || !streamResult.isSuccess() || streamResult.getBodyStream() == null) {
            String providerCode = usedBinding != null ? usedBinding.getProviderCode() : null;
            ProxyBillingService.BillingRatioSnapshot ratioSnapshot = proxyBillingService.resolveRatioSnapshot(
                    authContext != null ? authContext.getMerchantUserId() : null,
                    providerCode,
                    model);
            String ratioSnapshotJson = buildRatioSnapshotJson(ratioSnapshot);
            proxyBillingService.refund(authContext, billingSession, "upstream_failed", providerCode, ratioSnapshotJson);
            if (authContext != null) {
                proxyPoolRebuildService.evaluateDegraded(
                        authContext.getMerchantUserId(),
                        authContext.getProxyApiKeyId(),
                        2,
                        buildFailureReason(streamResult, lastException)
                );
            }
            long latencyMs = System.currentTimeMillis() - startMs;
            saveRequestLog(traceId,
                    authContext,
                    usedBinding,
                    requestPath,
                    model,
                    true,
                    streamResult != null ? streamResult.getProviderModel() : null,
                    streamResult != null ? streamResult.getStatusCode() : null,
                    null,
                    null,
                    null,
                    billingSession != null ? billingSession.getSessionId() : null,
                    0L,
                    ratioSnapshotJson,
                    null,
                    lastException,
                    retryCount,
                    latencyMs,
                    request,
                    billingSession,
                    "FAILED");
            if (lease != null) {
                lease.release(proxyGatewayRateLimitService);
            }
            if (streamResult != null && StringUtils.hasText(streamResult.getRawBody())) {
                return ResponseEntity.status(streamResult.getStatusCode())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(streamResult.getRawBody());
            }
            String message = lastException != null ? lastException.getMessage() : "upstream request failed";
            return openAiError(HttpStatus.BAD_GATEWAY, "upstream_error", message);
        }

        ProviderStreamResult finalStreamResult = streamResult;
        ProxyApiKeyPoolBinding finalBinding = usedBinding;
        int finalRetryCount = retryCount;
        StreamUsageSnapshot usageSnapshot = new StreamUsageSnapshot();

        StreamingResponseBody body = outputStream -> {
            Exception failure = null;
            boolean success = false;
            try (ProviderStreamResult ignored = finalStreamResult;
                 BufferedReader reader = new BufferedReader(new InputStreamReader(finalStreamResult.getBodyStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    captureStreamUsage(line, usageSnapshot);
                    outputStream.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    outputStream.flush();
                }
                success = true;
            } catch (Exception ex) {
                failure = ex;
                throw ex;
            } finally {
                long latencyMs = System.currentTimeMillis() - startMs;
                String providerCode = finalBinding != null ? finalBinding.getProviderCode() : null;
                ProxyBillingService.BillingRatioSnapshot ratioSnapshot = proxyBillingService.resolveRatioSnapshot(
                        authContext != null ? authContext.getMerchantUserId() : null,
                        providerCode,
                        model);
                String ratioSnapshotJson = buildRatioSnapshotJson(ratioSnapshot);
                Long settleAmount = 0L;
                if (success) {
                    Long actualConsumed = proxyBillingService.calculateActualConsume(
                            usageSnapshot.getPromptTokens(),
                            usageSnapshot.getCompletionTokens(),
                            usageSnapshot.getTotalTokens(),
                            ratioSnapshot);
                    settleAmount = actualConsumed != null ? actualConsumed : billingSession.getPreConsumed();
                    proxyBillingService.finalizeSuccess(authContext, billingSession,
                            settleAmount,
                            providerCode,
                            ratioSnapshotJson);
                } else {
                    proxyBillingService.refund(authContext, billingSession, "stream_failed", providerCode, ratioSnapshotJson);
                    if (authContext != null) {
                        proxyPoolRebuildService.evaluateDegraded(
                                authContext.getMerchantUserId(),
                                authContext.getProxyApiKeyId(),
                                2,
                                buildFailureReason(finalStreamResult, failure)
                        );
                    }
                }
                saveRequestLog(traceId,
                        authContext,
                        finalBinding,
                        requestPath,
                        model,
                        true,
                        finalStreamResult.getProviderModel(),
                        finalStreamResult.getStatusCode(),
                        usageSnapshot.getPromptTokens(),
                        usageSnapshot.getCompletionTokens(),
                        usageSnapshot.getTotalTokens(),
                        billingSession != null ? billingSession.getSessionId() : null,
                        settleAmount,
                        ratioSnapshotJson,
                        null,
                        failure,
                        finalRetryCount,
                        latencyMs,
                        request,
                        billingSession,
                        success ? "SUCCESS" : "FAILED");
                if (lease != null) {
                    lease.release(proxyGatewayRateLimitService);
                }
            }
        };

        MediaType contentType = parseContentType(finalStreamResult.getContentType());
        return ResponseEntity.status(finalStreamResult.getStatusCode())
                .contentType(contentType != null ? contentType : MediaType.TEXT_EVENT_STREAM)
                .body(body);
    }

    private ProxyGatewayRouteResult buildRoute(ProxyGatewayAuthContext authContext, ProxyApiKeyPoolBinding binding) {
        return ProxyGatewayRouteResult.builder()
                .proxyApiKeyId(authContext != null ? authContext.getProxyApiKeyId() : null)
                .merchantUserId(authContext != null ? authContext.getMerchantUserId() : null)
                .bindingId(binding != null ? binding.getId() : null)
                .userAccountId(binding != null ? binding.getUserAccountId() : null)
                .accountTokenId(binding != null ? binding.getAccountTokenId() : null)
                .providerCode(binding != null ? binding.getProviderCode() : null)
                .bindingRole(binding != null ? binding.getBindingRole() : null)
                .build();
    }

    private String extractModel(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return null;
        }
        JsonNode modelNode = payload.get("model");
        if (modelNode == null || modelNode.isNull()) {
            return null;
        }
        String model = modelNode.asText(null);
        return StringUtils.hasText(model) ? model.trim() : null;
    }

    private boolean isStream(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return false;
        }
        JsonNode streamNode = payload.get("stream");
        return streamNode != null && streamNode.asBoolean(false);
    }

    private JsonNode ensureStreamUsageOption(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return payload;
        }
        if (!(payload instanceof ObjectNode)) {
            return payload;
        }
        ObjectNode root = (ObjectNode) payload;
        JsonNode optionsNode = root.get("stream_options");
        if (optionsNode == null || optionsNode.isNull()) {
            ObjectNode options = objectMapper.createObjectNode();
            options.put("include_usage", true);
            root.set("stream_options", options);
            return root;
        }
        if (optionsNode.isObject()) {
            ObjectNode options = (ObjectNode) optionsNode;
            if (!options.has("include_usage")) {
                options.put("include_usage", true);
            }
        }
        return root;
    }

    private boolean shouldRetry(int statusCode) {
        return statusCode == 401 || statusCode == 403 || statusCode == 429 || statusCode >= 500;
    }

    private void captureStreamUsage(String line, StreamUsageSnapshot snapshot) {
        if (!StringUtils.hasText(line) || snapshot == null) {
            return;
        }
        if (!line.startsWith("data:")) {
            return;
        }
        String data = line.substring(5).trim();
        if (!StringUtils.hasText(data) || "[DONE]".equalsIgnoreCase(data)) {
            return;
        }
        JsonNode json;
        try {
            json = objectMapper.readTree(data);
        } catch (IOException e) {
            return;
        }
        if (json == null) {
            return;
        }
        JsonNode usage = json.findValue("usage");
        if (usage == null || !usage.isObject()) {
            return;
        }
        Long prompt = parseLong(usage.get("prompt_tokens"));
        Long completion = parseLong(usage.get("completion_tokens"));
        Long total = parseLong(usage.get("total_tokens"));
        if (prompt == null && completion == null) {
            prompt = parseLong(usage.get("input_tokens"));
            completion = parseLong(usage.get("output_tokens"));
            if (total == null) {
                total = parseLong(usage.get("total_tokens"));
            }
        }
        snapshot.apply(prompt, completion, total);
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

    private String buildRatioSnapshotJson(ProxyBillingService.BillingRatioSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        ObjectNode node = objectMapper.createObjectNode();
        node.put("base_ratio", snapshot.getBaseRatio());
        node.put("model_ratio", snapshot.getModelRatio());
        node.put("completion_ratio", snapshot.getCompletionRatio());
        node.put("group_ratio", snapshot.getGroupRatio());
        node.put("prompt_ratio", snapshot.getPromptRatio());
        node.put("completion_effective_ratio", snapshot.getCompletionEffectiveRatio());
        return node.toString();
    }

    private String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String resolveRequestIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            String[] parts = forwarded.split(",");
            if (parts.length > 0 && StringUtils.hasText(parts[0])) {
                return parts[0].trim();
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private static final class StreamUsageSnapshot {
        private Long promptTokens;
        private Long completionTokens;
        private Long totalTokens;

        private void apply(Long prompt, Long completion, Long total) {
            if (prompt != null) {
                this.promptTokens = prompt;
            }
            if (completion != null) {
                this.completionTokens = completion;
            }
            if (total != null) {
                this.totalTokens = total;
            }
            if (this.totalTokens == null && this.promptTokens != null && this.completionTokens != null) {
                this.totalTokens = this.promptTokens + this.completionTokens;
            }
        }

        public Long getPromptTokens() {
            return promptTokens;
        }

        public Long getCompletionTokens() {
            return completionTokens;
        }

        public Long getTotalTokens() {
            return totalTokens;
        }
    }

    private void saveRequestLog(String traceId,
                                ProxyGatewayAuthContext authContext,
                                ProxyApiKeyPoolBinding binding,
                                String requestPath,
                                String model,
                                boolean stream,
                                String providerModel,
                                Integer httpStatusCode,
                                Long promptTokens,
                                Long completionTokens,
                                Long totalTokens,
                                Long billingSessionId,
                                Long settleAmount,
                                String ratioSnapshot,
                                String failureType,
                                Exception failure,
                                int retryCount,
                                long latencyMs,
                                HttpServletRequest request,
                                ProxyBillingService.BillingSession billingSession,
                                String requestStatus) {
        ProxyRequestLog log = new ProxyRequestLog();
        log.setTraceId(traceId);
        if (authContext != null) {
            log.setMerchantUserId(authContext.getMerchantUserId());
            log.setProxyApiKeyId(authContext.getProxyApiKeyId());
        }
        if (binding != null) {
            log.setUserAccountId(binding.getUserAccountId());
            log.setAccountTokenId(binding.getAccountTokenId());
            log.setProviderCode(binding.getProviderCode());
        }
        log.setProviderModel(providerModel);
        log.setRequestPath(requestPath);
        log.setModel(model);
        log.setIsStream(stream);
        String resolvedStatus = StringUtils.hasText(requestStatus) ? requestStatus : "FAILED";
        log.setRequestStatus(resolvedStatus);
        String resolvedFailureType = StringUtils.hasText(failureType)
                ? failureType
                : (failure != null ? failure.getClass().getSimpleName() : null);
        log.setFailureType(resolvedFailureType);
        log.setHttpStatusCode(httpStatusCode);
        log.setLatencyMs((int) latencyMs);
        log.setRetryCount(retryCount);
        log.setRequestIp(resolveRequestIp(request));
        log.setUserAgent(request != null ? request.getHeader("User-Agent") : null);
        log.setUsageInputTokens(promptTokens);
        log.setUsageOutputTokens(completionTokens);
        log.setUsageTotalTokens(totalTokens);
        boolean success = "SUCCESS".equalsIgnoreCase(resolvedStatus);
        log.setBillingAmount(success && billingSession != null ? billingSession.getPreConsumed() : 0L);
        log.setBillingSessionId(billingSessionId);
        log.setSettleAmount(settleAmount);
        log.setRatioSnapshot(ratioSnapshot);
        log.setStartedAt(LocalDateTime.now().minusNanos(latencyMs * 1_000_000));
        log.setFinishedAt(LocalDateTime.now());
        proxyRequestLogService.save(log);
    }

    private ResponseEntity<Object> openAiError(HttpStatus status, String type, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("message", message);
        error.put("type", type);
        error.put("code", type);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    private ProviderExecutionResult executeNonStream(ProviderExecutor executor,
                                                     ProxyGatewayRouteResult route,
                                                     JsonNode payload,
                                                     HttpServletRequest request,
                                                     ProxyOperation operation) throws Exception {
        if (operation == ProxyOperation.RESPONSES) {
            return executor.executeResponses(route, payload, request);
        }
        return executor.executeChatCompletions(route, payload, request);
    }

    private ProviderStreamResult executeStream(ProviderExecutor executor,
                                               ProxyGatewayRouteResult route,
                                               JsonNode payload,
                                               HttpServletRequest request,
                                               ProxyOperation operation) throws Exception {
        if (operation == ProxyOperation.RESPONSES) {
            return executor.executeResponsesStream(route, payload, request);
        }
        return executor.executeChatCompletionsStream(route, payload, request);
    }

    private MediaType parseContentType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return MediaType.parseMediaType(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String buildFailureReason(ProviderExecutionResult result, Exception failure) {
        if (result != null) {
            return "status:" + result.getStatusCode();
        }
        return failure != null ? failure.getClass().getSimpleName() : "upstream_failed";
    }

    private String buildFailureReason(ProviderStreamResult result, Exception failure) {
        if (result != null) {
            return "status:" + result.getStatusCode();
        }
        return failure != null ? failure.getClass().getSimpleName() : "upstream_failed";
    }

    private enum ProxyOperation {
        CHAT,
        RESPONSES
    }
}
