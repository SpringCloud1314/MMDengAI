package com.monquiet.autogpt.service;

import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ProxyGatewayRateLimitService {

    private static final long WINDOW_MS = 60_000L;
    private static final String FAILURE_RATE_LIMIT = "RATE_LIMIT";
    private static final String FAILURE_CONCURRENCY = "CONCURRENCY_LIMIT";

    private final Map<Long, RateLimitState> stateMap = new ConcurrentHashMap<>();

    public RateLimitLease tryAcquire(ProxyGatewayAuthContext authContext) {
        if (authContext == null || authContext.getProxyApiKeyId() == null) {
            return RateLimitLease.allowed();
        }
        Integer rateLimitPerMinute = authContext.getRateLimitPerMinute();
        Integer maxConcurrency = authContext.getMaxConcurrency();
        boolean hasRateLimit = rateLimitPerMinute != null && rateLimitPerMinute > 0;
        boolean hasConcurrency = maxConcurrency != null && maxConcurrency > 0;
        if (!hasRateLimit && !hasConcurrency) {
            return RateLimitLease.allowed();
        }
        RateLimitState state = stateMap.computeIfAbsent(authContext.getProxyApiKeyId(), key -> new RateLimitState());
        long now = System.currentTimeMillis();
        synchronized (state) {
            if (hasConcurrency && state.currentConcurrency >= maxConcurrency) {
                return RateLimitLease.denied(FAILURE_CONCURRENCY, "concurrency limit exceeded");
            }
            if (hasRateLimit) {
                if (now - state.windowStartMs >= WINDOW_MS) {
                    state.windowStartMs = now;
                    state.windowCount = 0;
                }
                if (state.windowCount >= rateLimitPerMinute) {
                    return RateLimitLease.denied(FAILURE_RATE_LIMIT, "rate limit exceeded");
                }
            }
            if (hasConcurrency) {
                state.currentConcurrency += 1;
            }
            if (hasRateLimit) {
                state.windowCount += 1;
            }
            return new RateLimitLease(authContext.getProxyApiKeyId(), hasConcurrency);
        }
    }

    public void release(Long proxyApiKeyId) {
        if (proxyApiKeyId == null) {
            return;
        }
        RateLimitState state = stateMap.get(proxyApiKeyId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            if (state.currentConcurrency > 0) {
                state.currentConcurrency -= 1;
            }
        }
    }

    public static final class RateLimitLease {
        private final boolean allowed;
        private final Long proxyApiKeyId;
        private final boolean useConcurrency;
        private final String failureType;
        private final String message;
        private boolean released;

        private RateLimitLease(Long proxyApiKeyId, boolean useConcurrency) {
            this.allowed = true;
            this.proxyApiKeyId = proxyApiKeyId;
            this.useConcurrency = useConcurrency;
            this.failureType = null;
            this.message = null;
        }

        private RateLimitLease(String failureType, String message) {
            this.allowed = false;
            this.proxyApiKeyId = null;
            this.useConcurrency = false;
            this.failureType = failureType;
            this.message = message;
        }

        public static RateLimitLease allowed() {
            return new RateLimitLease(null, false);
        }

        public static RateLimitLease denied(String failureType, String message) {
            return new RateLimitLease(failureType, message);
        }

        public boolean isAllowed() {
            return allowed;
        }

        public String getFailureType() {
            return failureType;
        }

        public String getMessage() {
            if (StringUtils.hasText(message)) {
                return message;
            }
            return "rate limit exceeded";
        }

        public void release(ProxyGatewayRateLimitService service) {
            if (!allowed || released || !useConcurrency || service == null) {
                return;
            }
            service.release(proxyApiKeyId);
            released = true;
        }
    }

    private static final class RateLimitState {
        private long windowStartMs = System.currentTimeMillis();
        private int windowCount = 0;
        private int currentConcurrency = 0;
    }
}
